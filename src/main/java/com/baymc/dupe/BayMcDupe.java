package com.baymc.dupe;

import io.papermc.paper.plugin.configuration.PluginMeta;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bstats.bukkit.Metrics;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class BayMcDupe extends JavaPlugin {
    private static final int BSTATS_PLUGIN_ID = 35828;
    private Metrics metrics;
    private BlacklistAuditLog auditLog;

    @Override
    public void onEnable() {
        long startNanos = System.nanoTime();
        try {
            auditLog = new BlacklistAuditLog(getDataFolder().toPath(), getLogger());
            TagResolver metadata = pluginTags(getPluginMeta());
            DupeCommand executor = new DupeCommand(new NamespacedKey(this, "next-use"),
                    () -> loadCommandConfig(getDataFolder(), getLogger()::warning, metadata), auditLog::record);
            Objects.requireNonNull(getCommand("baymcdupe")).setExecutor(executor);
            Objects.requireNonNull(getCommand("dupe")).setExecutor(executor);
            metrics = new Metrics(this, BSTATS_PLUGIN_ID);
            printStartupBanner(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos), metadata);
        } catch (IllegalArgumentException error) {
            String diagnostic = "无法加载 BayMcDupe, 复制功能已停用: " + error.getMessage();
            diagnostic.lines().forEach(getLogger()::severe);
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    static TagResolver pluginTags(PluginMeta meta) {
        return TagResolver.resolver(
                Placeholder.unparsed("version", meta.getVersion()),
                Placeholder.unparsed("authors", String.join(", ", meta.getAuthors())),
                Placeholder.unparsed("website", Objects.toString(meta.getWebsite(), "")));
    }

    private void printStartupBanner(long elapsedMillis, TagResolver metadata) {
        var console = getServer().getConsoleSender();
        String border = "<dark_gray><bold><strikethrough>" + " ".repeat(40) + "</strikethrough></bold></dark_gray>";
        console.sendRichMessage(border);
        console.sendRichMessage("<aqua><bold>  " + getName() + " </bold></aqua><gray>v<version> </gray>"
                + "<dark_gray>- </dark_gray><green>Enabled</green>", metadata);
        console.sendRichMessage("<gray>  作者: </gray><white><authors></white>", metadata);
        console.sendRichMessage("<gray>  地址: </gray><aqua><website></aqua>", metadata);
        console.sendRichMessage(border);
        getLogger().info(getName() + " 已启用 (耗时 " + elapsedMillis + " ms)");
    }

    @Override
    public void onDisable() {
        if (auditLog != null) {
            auditLog.close();
            auditLog = null;
        }
        if (metrics != null) {
            metrics.shutdown();
            metrics = null;
        }
    }

    static DupeCommand.Config loadCommandConfig(File folder, Consumer<String> warn, TagResolver... metadata) {
        var config = readYaml(folder, "config.yml");
        var language = readYaml(folder, "messages.yml");
        DupeSettings settings;
        try {
            settings = DupeSettings.load(config.config(), warn);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("config.yml: " + invalid.getMessage(), invalid);
        }
        var result = new DupeCommand.Config(settings, new DupeMessages(language.config(), metadata));
        config.saveIfChanged();
        language.saveIfChanged();
        return result;
    }

    static LoadedYaml readYaml(File folder, String name) {
        try (var resource = Objects.requireNonNull(BayMcDupe.class.getResourceAsStream("/" + name))) {
            String template = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
            var defaults = new YamlConfiguration();
            defaults.loadFromString(template);
            Path file = folder.toPath().toAbsolutePath().resolve(name);
            if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
                return new LoadedYaml(file, defaults, null, template);
            }
            file = file.toRealPath();
            String original = Files.readString(file);
            var config = new YamlConfiguration();
            config.loadFromString(original);
            boolean changed = fillMissing(config, defaults);
            if (changed && !Files.isWritable(file)) {
                throw new IOException("文件不可写, 无法补齐缺失字段");
            }
            return new LoadedYaml(file, config, original, changed ? config.saveToString() : null);
        } catch (IOException | InvalidConfigurationException | RuntimeException ex) {
            throw new IllegalArgumentException(name + ": " + ex.getMessage(), ex);
        }
    }

    private static boolean fillMissing(ConfigurationSection target, ConfigurationSection defaults) {
        boolean changed = false;
        for (var entry : defaults.getValues(false).entrySet()) {
            String key = entry.getKey();
            Object fallback = entry.getValue();
            Object current = target.get(key);
            if (current == null) {
                if (fallback instanceof ConfigurationSection section) {
                    fillMissing(target.createSection(key), section);
                } else {
                    target.set(key, fallback);
                }
                changed = true;
            } else if (current instanceof ConfigurationSection section && fallback instanceof ConfigurationSection nested) {
                changed |= fillMissing(section, nested);
            }
        }
        return changed;
    }

    record LoadedYaml(Path file, YamlConfiguration config, String original, String pendingContent) {
        void saveIfChanged() {
            if (pendingContent == null) {
                return;
            }
            try {
                if (original == null) {
                    Files.createDirectories(file.getParent());
                    Files.writeString(file, pendingContent, StandardOpenOption.CREATE_NEW);
                    return;
                }
                Path temp = Files.createTempFile(file.getParent(), file.getFileName().toString(), ".tmp");
                try {
                    Files.copy(file, temp, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                    Files.writeString(temp, pendingContent);
                    if (!original.equals(Files.readString(file))) {
                        throw new IOException("文件已被修改, 请重新加载");
                    }
                    try {
                        Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    } catch (AtomicMoveNotSupportedException ignored) {
                        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                    }
                } finally {
                    Files.deleteIfExists(temp);
                }
            } catch (IOException ex) {
                throw new IllegalArgumentException(file.getFileName() + ": " + ex.getMessage(), ex);
            }
        }
    }
}
