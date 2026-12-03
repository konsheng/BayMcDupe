package com.baymc.dupe;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bstats.bukkit.Metrics;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;

public final class BayMcDupe extends JavaPlugin {
    private static final int BSTATS_PLUGIN_ID = 35828;
    private Metrics metrics;
    private BlacklistAuditLog auditLog;

    @Override
    public void onEnable() {
        try {
            saveDefaultConfig();
            if (!new File(getDataFolder(), "messages.yml").exists()) {
                saveResource("messages.yml", false);
            }
            auditLog = new BlacklistAuditLog(getDataFolder().toPath(), getLogger());
            DupeCommand executor = new DupeCommand(new NamespacedKey(this, "next-use"),
                    () -> loadCommandConfig(getDataFolder()), auditLog::record);
            Objects.requireNonNull(getCommand("baymcdupe")).setExecutor(executor);
            Objects.requireNonNull(getCommand("dupe")).setExecutor(executor);
            metrics = new Metrics(this, BSTATS_PLUGIN_ID);
            printStartupBanner();
        } catch (IllegalArgumentException error) {
            String diagnostic = "无法加载 BayMcDupe, 复制功能已停用: " + error.getMessage();
            diagnostic.lines().forEach(getLogger()::severe);
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    private void printStartupBanner() {
        var meta = getPluginMeta();
        var serializer = LegacyComponentSerializer.legacyAmpersand();
        var border = serializer.deserialize("&8&l&m" + " ".repeat(40) + "&r");
        var title = serializer.deserialize("&b&l  " + meta.getName() + " &7v" + meta.getVersion() + " &8- &aEnabled");
        var console = getServer().getConsoleSender();
        console.sendMessage(border);
        console.sendMessage(title);
        console.sendMessage(serializer.deserialize("&7  作者: &f" + String.join(", ", meta.getAuthors())));
        console.sendMessage(serializer.deserialize("&7  地址: &b" + meta.getWebsite()));
        console.sendMessage(border);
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

    static DupeCommand.Config loadCommandConfig(File folder) {
        var config = readYaml(folder, "config.yml");
        var language = readYaml(folder, "messages.yml");
        DupeSettings settings;
        try {
            settings = DupeSettings.load(config.config());
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("config.yml: " + invalid.getMessage(), invalid);
        }
        var result = new DupeCommand.Config(settings, new DupeMessages(language.config()));
        config.saveIfChanged();
        language.saveIfChanged();
        return result;
    }

    static LoadedYaml readYaml(File folder, String name) {
        try (var reader = new InputStreamReader(
                Objects.requireNonNull(BayMcDupe.class.getResourceAsStream("/" + name)), StandardCharsets.UTF_8)) {
            var defaults = new YamlConfiguration();
            defaults.load(reader);
            Path file = folder.toPath().resolve(name).toRealPath();
            String original = Files.readString(file);
            var config = new YamlConfiguration();
            config.loadFromString(original);
            boolean changed = fillMissing(config, defaults);
            if (changed && !Files.isWritable(file)) {
                throw new IOException("文件不可写, 无法补齐缺失字段");
            }
            return new LoadedYaml(file, config, original, changed);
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

    record LoadedYaml(Path file, YamlConfiguration config, String original, boolean changed) {
        void saveIfChanged() {
            if (!changed) {
                return;
            }
            try {
                Path temp = Files.createTempFile(file.getParent(), file.getFileName().toString(), ".tmp");
                try {
                    Files.copy(file, temp, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                    config.save(temp.toFile());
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
