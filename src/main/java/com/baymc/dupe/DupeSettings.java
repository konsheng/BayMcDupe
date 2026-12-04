package com.baymc.dupe;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

record DupeSettings(int maxCopies, int cooldownSeconds, Set<NamespacedKey> blacklist,
                    boolean soundsEnabled, Sound successSound, Sound failureSound) {
    static DupeSettings load(ConfigurationSection config, Consumer<String> warn) {
        int maxCopies = readInteger(config, "max-copies-per-command", 1);
        int cooldown = readInteger(config, "cooldown-seconds", 0);
        Set<NamespacedKey> blacklist = readBlacklist(config, warn);
        if (!config.isBoolean("sounds.enabled")) {
            throw new IllegalArgumentException("sounds.enabled 必须为 true 或 false");
        }
        return new DupeSettings(maxCopies, cooldown, blacklist, config.getBoolean("sounds.enabled"),
                readSound(config, "sounds.success"), readSound(config, "sounds.failure"));
    }

    private static Set<NamespacedKey> readBlacklist(ConfigurationSection config, Consumer<String> warn) {
        if (!(config.get("blacklist") instanceof List<?> entries)) {
            throw new IllegalArgumentException("blacklist 必须是物品 ID 列表");
        }
        if (entries.isEmpty()) {
            return Set.of();
        }
        var items = RegistryAccess.registryAccess().getRegistry(RegistryKey.ITEM);
        return parseBlacklist(entries, key -> items.get(key) != null, warn);
    }

    static Set<NamespacedKey> parseBlacklist(List<?> entries, Predicate<NamespacedKey> registered, Consumer<String> warn) {
        Set<NamespacedKey> blacklist = new HashSet<>();
        for (Object entry : entries) {
            NamespacedKey key = parseItemKey(entry);
            if (key == null || !registered.test(key)) {
                warn.accept("config.yml: 已跳过 blacklist 中的无效物品 ID: " + entry);
                continue;
            }
            blacklist.add(key);
        }
        return Set.copyOf(blacklist);
    }

    private static NamespacedKey parseItemKey(Object entry) {
        if (!(entry instanceof String id)) {
            return null;
        }
        try {
            return NamespacedKey.fromString(id);
        } catch (IllegalArgumentException invalidId) {
            // 省略命名空间的 ID 补全后可能超过长度上限
            return null;
        }
    }

    private static int readInteger(ConfigurationSection config, String path, int minimum) {
        if (!config.isInt(path) || config.getInt(path) < minimum) {
            throw new IllegalArgumentException(path + " 必须是大于或等于 " + minimum + " 的整数");
        }
        return config.getInt(path);
    }

    private static float readSoundNumber(ConfigurationSection config, String path) {
        if (config.get(path) instanceof Number number) {
            float value = number.floatValue();
            if (Float.isFinite(value) && value >= 0) {
                return value;
            }
        }
        throw new IllegalArgumentException(path + " 必须是有限的非负数");
    }

    private static Sound readSound(ConfigurationSection config, String path) {
        String idPath = path + ".id";
        if (!(config.get(idPath) instanceof String id) || id.isBlank() || !Key.parseable(id)) {
            throw new IllegalArgumentException(idPath + " 包含无效音效 ID: " + config.get(idPath));
        }
        return Sound.sound(Key.key(id), Sound.Source.PLAYER,
                readSoundNumber(config, path + ".volume"), readSoundNumber(config, path + ".pitch"));
    }
}
