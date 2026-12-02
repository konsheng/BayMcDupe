package com.baymc.dupe;

import net.kyori.adventure.sound.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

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
        assertEquals(600, DupeSettings.load(defaults).cooldownSeconds());
        assertFalse(defaults.contains("short-cooldown-seconds"));

        var existing = read("cooldown-seconds: 45\nshort-cooldown-seconds: 20\n");
        assertEquals(45, DupeSettings.load(existing).cooldownSeconds());
        assertEquals(0, DupeSettings.load(read("cooldown-seconds: 0\n")).cooldownSeconds());
    }

    @Test
    void readsIndependentVolumeAndPitchEvenWhenPlaybackIsDisabled() throws IOException {
        var config = read("""
                sounds:
                  enabled: false
                  success: {id: 'custom:copied', volume: 0.25, pitch: 1.5}
                  failure: {id: 'custom:rejected', volume: 0.75, pitch: 0.5}
                """);
        var settings = DupeSettings.load(config);
        assertFalse(settings.soundsEnabled());
        assertSound(settings.successSound(), "custom:copied", 0.25f, 1.5f);
        assertSound(settings.failureSound(), "custom:rejected", 0.75f, 0.5f);

        config.set("sounds.failure.id", "invalid id");
        assertThrows(IllegalArgumentException.class, () -> DupeSettings.load(config));
        config.set("sounds.failure.id", "custom:rejected");
        config.set("sounds.success.volume", -1);
        assertThrows(IllegalArgumentException.class, () -> DupeSettings.load(config));
        config.set("sounds.success.volume", 1);
        config.set("sounds.failure.pitch", "invalid");
        assertThrows(IllegalArgumentException.class, () -> DupeSettings.load(config));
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
                """)));
        assertTrue(error.getMessage().contains("sounds.success"));
    }

    @Test
    void fillsMissingSoundOptionsFromCurrentDefaultsIgnoringSharedKeys() throws IOException {
        var defaults = DupeSettings.load(read(""));
        var config = read("""
                sounds:
                  enabled: false
                  volume: 0.125
                  pitch: 1.75
                  success: {id: 'custom:copied', volume: 0.75}
                  failure: {id: 'custom:rejected', pitch: 0.5}
                """);
        var settings = DupeSettings.load(config);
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
