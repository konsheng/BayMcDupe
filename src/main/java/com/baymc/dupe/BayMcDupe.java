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
            DupeSettings settings = DupeSettings.load(loadYaml("config.yml"));
            DupeMessages messages = new DupeMessages(loadYaml("messages.yml"));
            DupeCommand executor = new DupeCommand(settings, messages, new NamespacedKey(this, "next-use"));
            Objects.requireNonNull(getCommand("baymcdupe")).setExecutor(executor);
            metrics = new Metrics(this, BSTATS_PLUGIN_ID);
        } catch (IOException | InvalidConfigurationException | IllegalArgumentException error) {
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

    private YamlConfiguration loadYaml(String name) throws IOException, InvalidConfigurationException {
        File file = new File(getDataFolder(), name);
        if (!file.exists()) {
            saveResource(name, false);
        }
        var yaml = new YamlConfiguration();
        try (var reader = new InputStreamReader(Objects.requireNonNull(getResource(name)), StandardCharsets.UTF_8)) {
            var defaults = new YamlConfiguration();
            defaults.load(reader);
            yaml.setDefaults(defaults);
        }
        yaml.load(file);
        return yaml;
    }
}
