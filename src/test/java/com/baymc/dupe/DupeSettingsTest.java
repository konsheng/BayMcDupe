package com.baymc.dupe;

import net.kyori.adventure.sound.Sound;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DupeSettingsTest {
    @TempDir
    Path folder;

    @Test
    void usesDefaultCooldownAndPreservesExistingSettings() throws IOException {
        var defaults = read("");
        assertEquals(600, DupeSettings.load(defaults, Assertions::fail).cooldownSeconds());
        assertFalse(defaults.contains("short-cooldown-seconds"));

        var existing = read("cooldown-seconds: 45\nshort-cooldown-seconds: 20\n");
        assertEquals(45, DupeSettings.load(existing, Assertions::fail).cooldownSeconds());
        assertEquals(0, DupeSettings.load(read("cooldown-seconds: 0\n"), Assertions::fail).cooldownSeconds());
    }

    @Test
    void retainsRegisteredItemsAndWarnsForEachInvalidBlacklistEntry() {
        var registered = Set.of(NamespacedKey.minecraft("bedrock"), NamespacedKey.minecraft("barrier"));
        var warnings = new ArrayList<String>();
        var entries = List.of("minecraft:bedrock", "bad id", "minecraft:missing", 17, "a".repeat(32_767),
                "minecraft:barrier", "minecraft:bedrock");
        assertEquals(registered, DupeSettings.parseBlacklist(entries, registered::contains, warnings::add));
        assertEquals(4, warnings.size());
        for (var value : List.of("bad id", "minecraft:missing", "17")) {
            assertTrue(warnings.stream().anyMatch(message -> message.contains("config.yml") && message.contains(value)),
                    () -> "Missing warning for " + value);
        }
    }

    @Test
    void entirelyInvalidBlacklistRemainsEmpty() {
        var warnings = new ArrayList<String>();
        var result = DupeSettings.parseBlacklist(List.of("bad id", "custom:unknown"), key -> false, warnings::add);
        assertTrue(result.isEmpty());
        assertEquals(2, warnings.size());
    }

    @Test
    void acceptsAnExplicitEmptyBlacklistButRejectsOtherYamlTypes() throws IOException {
        var config = read("");
        assertTrue(DupeSettings.load(config, Assertions::fail).blacklist().isEmpty());
        config.set("blacklist", "minecraft:barrier");
        var error = assertThrows(IllegalArgumentException.class, () -> DupeSettings.load(config, Assertions::fail));
        assertTrue(error.getMessage().contains("blacklist"));
    }

    @Test
    void readsIndependentVolumeAndPitchEvenWhenPlaybackIsDisabled() throws IOException {
        var config = read("""
                sounds:
                  enabled: false
                  success: {id: 'custom:copied', volume: 0.25, pitch: 1.5}
                  failure: {id: 'custom:rejected', volume: 0.75, pitch: 0.5}
                """);
        var settings = DupeSettings.load(config, Assertions::fail);
        assertFalse(settings.soundsEnabled());
        assertSound(settings.successSound(), "custom:copied", 0.25f, 1.5f);
        assertSound(settings.failureSound(), "custom:rejected", 0.75f, 0.5f);

        config.set("sounds.failure.id", "invalid id");
        assertThrows(IllegalArgumentException.class, () -> DupeSettings.load(config, Assertions::fail));
        config.set("sounds.failure.id", "custom:rejected");
        config.set("sounds.success.volume", -1);
        assertThrows(IllegalArgumentException.class, () -> DupeSettings.load(config, Assertions::fail));
        config.set("sounds.success.volume", 1);
        config.set("sounds.failure.pitch", "invalid");
        assertThrows(IllegalArgumentException.class, () -> DupeSettings.load(config, Assertions::fail));
    }

    @Test
    void rejectsFlatSoundDefinitions() throws IOException {
        var error = assertThrows(IllegalArgumentException.class, () -> DupeSettings.load(read("""
                sounds:
                  enabled: true
                  success: custom:copied
                  failure: custom:rejected
                  volume: 0.5
                  pitch: 1.75
                """), Assertions::fail));
        assertTrue(error.getMessage().contains("sounds.success"));
    }

    @Test
    void fillsMissingSoundOptionsFromCurrentDefaultsIgnoringSharedKeys() throws IOException {
        var defaults = DupeSettings.load(read(""), Assertions::fail);
        var config = read("""
                sounds:
                  enabled: false
                  volume: 0.125
                  pitch: 1.75
                  success: {id: 'custom:copied', volume: 0.75}
                  failure: {id: 'custom:rejected', pitch: 0.5}
                """);
        var settings = DupeSettings.load(config, Assertions::fail);
        assertSound(settings.successSound(), "custom:copied", 0.75f, defaults.successSound().pitch());
        assertSound(settings.failureSound(), "custom:rejected", defaults.failureSound().volume(), 0.5f);
    }

    private YamlConfiguration read(String options) throws IOException {
        Files.writeString(folder.resolve("config.yml"), """
                max-copies-per-command: 4
                blacklist: []
                """ + options);
        return BayMcDupe.readYaml(folder.toFile(), "config.yml").config();
    }

    private static void assertSound(Sound sound, String id, float volume, float pitch) {
        assertEquals(id, sound.name().asString());
        assertEquals(volume, sound.volume());
        assertEquals(pitch, sound.pitch());
    }
}
