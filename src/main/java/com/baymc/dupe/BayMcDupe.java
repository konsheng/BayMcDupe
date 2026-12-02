package com.baymc.dupe;

import org.bstats.bukkit.Metrics;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

public final class BayMcDupe extends JavaPlugin {
    private static final int BSTATS_PLUGIN_ID = 35828;
    private Metrics metrics;

    @Override
    public void onEnable() {
        try {
            saveDefaultConfig();
            if (!new File(getDataFolder(), "messages.yml").exists()) {
                saveResource("messages.yml", false);
            }
            DupeCommand executor = new DupeCommand(new NamespacedKey(this, "next-use"), this::loadCommandConfig);
            Objects.requireNonNull(getCommand("baymcdupe")).setExecutor(executor);
            metrics = new Metrics(this, BSTATS_PLUGIN_ID);
        } catch (IllegalArgumentException error) {
            getLogger().severe("无法加载 BayMcDupe, 复制功能已停用: " + error.getMessage());
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    @Override
    public void onDisable() {
        if (metrics != null) {
            metrics.shutdown();
            metrics = null;
        }
    }

    private DupeCommand.Config loadCommandConfig() {
        var config = loadYaml(getDataFolder(), "config.yml");
        DupeSettings settings;
        try {
            settings = DupeSettings.load(config);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("config.yml: " + invalid.getMessage(), invalid);
        }
        return new DupeCommand.Config(settings, new DupeMessages(loadYaml(getDataFolder(), "messages.yml")));
    }

    static YamlConfiguration loadYaml(File folder, String name) {
        var resource = BayMcDupe.class.getResourceAsStream("/" + name);
        try (var reader = new InputStreamReader(Objects.requireNonNull(resource), StandardCharsets.UTF_8)) {
            var defaults = new YamlConfiguration();
            defaults.load(reader);
            var yaml = new YamlConfiguration();
            yaml.setDefaults(defaults);
            yaml.load(new File(folder, name));
            return yaml;
        } catch (IOException | InvalidConfigurationException invalid) {
            throw new IllegalArgumentException(name + ": " + invalid.getMessage(), invalid);
        }
    }
}
