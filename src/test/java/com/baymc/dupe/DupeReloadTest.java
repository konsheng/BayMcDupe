package com.baymc.dupe;

import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.InvalidDescriptionException;
import org.bukkit.plugin.PluginDescriptionFile;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DupeReloadTest {
    private static final NamespacedKey NEXT_USE = new NamespacedKey("baymcdupe", "next-use");
    private static final Command ROOT = commandNamed("baymcdupe");
    private static final Command DUPE = commandNamed("dupe");
    private final List<Component> replies = new ArrayList<>();
    private final List<Sound> sounds = new ArrayList<>();

    @Test
    void rootAndHelpDisplayTheBundledNameWithPluginMetadata(@TempDir Path folder) throws IOException, InvalidDescriptionException {
        var meta = new PluginDescriptionFile(new StringReader("""
                name: DemoPlugin
                version: 2.7.4
                main: example.DemoPlugin
                authors: ['<red>Owner', Maintainer]
                website: https://example.org/demo
                """));
        Files.writeString(folder.resolve("config.yml"), "blacklist: []\n");
        Files.createFile(folder.resolve("messages.yml"));
        var config = BayMcDupe.loadCommandConfig(folder.toFile(), Assertions::fail, BayMcDupe.pluginTags(meta));
        var command = command(() -> config);
        var viewer = sender(CommandSender.class, Set.of());
        command.onCommand(viewer, ROOT, "baymcdupe", new String[0]);

        assertEquals(List.of("BayMcDupe (v2.7.4)", "- 作者: <red>Owner, Maintainer",
                "- 地址: https://example.org/demo", "- 使用 /baymcdupe help 查看帮助"), plainLines(replies));
        var styled = replies.stream().map(LegacyComponentSerializer.legacyAmpersand()::serialize).toList();
        assertTrue(styled.get(0).contains("&b&lBayMcDupe"));
        assertTrue(styled.get(0).contains("&7(v2.7.4)"));
        assertTrue(styled.get(1).contains("&f<red>Owner, Maintainer"));
        assertTrue(styled.get(2).contains("&bhttps://example.org/demo"));
        assertTrue(styled.get(3).contains("&b/baymcdupe help"));

        replies.clear();
        command.onCommand(viewer, ROOT, "baymcdupe", new String[]{"help"});
        assertEquals("BayMcDupe 帮助 (v2.7.4)", plainLines(replies).getFirst());
    }

    @Test
    void rootAndHelpDisplayTheMessagesConfiguredByTheServer(@TempDir Path folder) throws IOException {
        Files.writeString(folder.resolve("messages.yml"), """
                root-hint: 'Hello'
                root-usage:
                  - 'Commands'
                  - ''
                  - 'Custom help'
                  - ''
                """);
        var yaml = BayMcDupe.readYaml(folder.toFile(), "messages.yml").config();
        var settings = new DupeSettings(8, 30, Set.of(), false, null, null);
        var command = command(() -> new DupeCommand.Config(settings, new DupeMessages(yaml)));
        var viewer = sender(Player.class, Set.of());
        command.onCommand(viewer, ROOT, "baymcdupe", new String[0]);
        command.onCommand(viewer, ROOT, "baymcdupe", new String[]{"help"});

        assertEquals(List.of("Hello", "Commands", "", "Custom help", ""), plainLines(replies));
    }

    @Test
    void sendsEachHintHelpAndRejectionLineSeparately(@TempDir Path folder) throws IOException {
        Files.writeString(folder.resolve("config.yml"), "blacklist: []\nsounds:\n  enabled: true\n");
        Files.writeString(folder.resolve("messages.yml"), """
                root-hint: ['Hint', 'Use help']
                root-usage: ['Help', 'Copy', 'Reload']
                player-only: ['First', 'Second']
                """);
        var config = BayMcDupe.loadCommandConfig(folder.toFile(), Assertions::fail);
        var command = command(() -> config);
        var player = sender(Player.class, Set.of());

        command.onCommand(player, ROOT, "baymcdupe", new String[0]);
        var hint = List.copyOf(replies);
        assertEquals(List.of("Hint", "Use help"), plainLines(hint));
        replies.clear();
        command.onCommand(player, ROOT, "baymcdupe", new String[]{"help"});
        assertEquals(List.of("Help", "Copy", "Reload"), plainLines(replies));
        assertTrue(sounds.isEmpty());

        replies.clear();
        command.onCommand(player, ROOT, "baymcdupe", new String[]{"unknown"});
        assertEquals(hint, replies);
        assertEquals(List.of(config.settings().failureSound()), sounds);

        replies.clear();
        var console = sender(CommandSender.class, Set.of());
        command.onCommand(console, DUPE, "dupe", new String[0]);
        assertEquals(List.of("First", "Second"), plainLines(replies));
    }

    @Test
    void readsEditedConfigurationAndLanguageFiles(@TempDir Path folder) throws IOException {
        Path config = folder.resolve("config.yml");
        Path language = folder.resolve("messages.yml");
        Files.writeString(config, "max-copies-per-command: 3\n");
        Files.writeString(language, "reload-success: 'before'\n");
        assertEquals(3, BayMcDupe.readYaml(folder.toFile(), "config.yml").config().getInt("max-copies-per-command"));
        var previous = new DupeMessages(BayMcDupe.readYaml(folder.toFile(), "messages.yml").config());
        assertEquals(List.of("before"), plainLines(previous.renderLines("reload-success")));

        Files.writeString(config, "max-copies-per-command: 5\n");
        Files.writeString(language, "prefix: 'new '\nreload-success: '<prefix>ready'\n");
        assertEquals(5, BayMcDupe.readYaml(folder.toFile(), "config.yml").config().getInt("max-copies-per-command"));
        var updated = new DupeMessages(BayMcDupe.readYaml(folder.toFile(), "messages.yml").config());
        assertEquals(List.of("new ready"), plainLines(updated.renderLines("reload-success")));
    }

    @Test
    void persistsOnlyMissingFieldsAndCanLoadTheResultAgain(@TempDir Path folder) throws IOException {
        Path config = folder.resolve("config.yml");
        Path language = folder.resolve("messages.yml");
        Files.writeString(config, """
                blacklist: []
                max-copies-per-command: 3
                sounds:
                  enabled: false
                  success:
                    id: custom:copied
                    volume: 0.25
                custom-key: keep
                """);
        Files.writeString(language, """
                prefix: ''
                root-usage:
                  - 'First'
                  - ''
                custom-notice: 'Only here'
                """);

        var loaded = BayMcDupe.loadCommandConfig(folder.toFile(), Assertions::fail);
        assertEquals(3, loaded.settings().maxCopies());
        assertTrue(loaded.settings().blacklist().isEmpty());
        assertEquals(List.of("First", ""), plainLines(loaded.messages().renderLines("root-usage")));
        assertEquals(List.of("Only here"), plainLines(loaded.messages().renderLines("custom-notice")));

        var savedConfig = YamlConfiguration.loadConfiguration(config.toFile());
        assertTrue(savedConfig.isList("blacklist"));
        assertEquals(List.of(), savedConfig.getList("blacklist"));
        assertEquals("custom:copied", savedConfig.getString("sounds.success.id"));
        assertEquals(0.25, savedConfig.getDouble("sounds.success.volume"));
        assertTrue(savedConfig.contains("sounds.success.pitch", true));
        assertTrue(savedConfig.contains("sounds.failure.id", true));
        assertEquals("keep", savedConfig.getString("custom-key"));
        var savedLanguage = YamlConfiguration.loadConfiguration(language.toFile());
        assertEquals("", savedLanguage.get("prefix"));
        assertEquals(List.of("First", ""), savedLanguage.get("root-usage"));
        assertEquals("Only here", savedLanguage.get("custom-notice"));
        try (var reader = new InputStreamReader(getClass().getResourceAsStream("/messages.yml"), StandardCharsets.UTF_8)) {
            var packaged = YamlConfiguration.loadConfiguration(reader);
            assertTrue(savedLanguage.contains("reload-success", true));
            assertEquals(packaged.get("reload-success"), savedLanguage.get("reload-success"));
        }

        byte[] configOnce = Files.readAllBytes(config);
        byte[] languageOnce = Files.readAllBytes(language);
        BayMcDupe.loadCommandConfig(folder.toFile(), Assertions::fail);
        assertArrayEquals(configOnce, Files.readAllBytes(config));
        assertArrayEquals(languageOnce, Files.readAllBytes(language));
    }

    @Test
    void writesMissingBlacklistFromTheBundledTemplate(@TempDir Path folder) throws IOException {
        Path path = folder.resolve("config.yml");
        Files.writeString(path, "cooldown-seconds: 0\n");
        var defaults = BayMcDupe.readYaml(folder.toFile(), "config.yml");
        defaults.saveIfChanged();
        var saved = YamlConfiguration.loadConfiguration(path.toFile());
        try (var reader = new InputStreamReader(getClass().getResourceAsStream("/config.yml"), StandardCharsets.UTF_8)) {
            var template = YamlConfiguration.loadConfiguration(reader);
            assertTrue(saved.isList("blacklist"));
            assertEquals(template.getList("blacklist"), saved.getList("blacklist"));
        }
        assertEquals(0, saved.getInt("cooldown-seconds", -1));
    }

    @Test
    void keepsDottedSettingsAndInheritedValues(@TempDir Path folder) throws IOException {
        Path config = folder.resolve("config.yml");
        Path language = folder.resolve("messages.yml");
        Files.writeString(config, """
                general: &general
                  max-copies-per-command: 6
                  blacklist: []
                <<: *general
                sounds.enabled: false
                sounds.success.id: custom:kept
                """);
        Files.createFile(language);

        var loaded = BayMcDupe.loadCommandConfig(folder.toFile(), Assertions::fail);
        assertEquals(6, loaded.settings().maxCopies());
        assertFalse(loaded.settings().soundsEnabled());
        assertEquals("custom:kept", loaded.settings().successSound().name().asString());
        byte[] first = Files.readAllBytes(config);
        BayMcDupe.loadCommandConfig(folder.toFile(), Assertions::fail);
        assertArrayEquals(first, Files.readAllBytes(config));
    }

    @Test
    void invalidLanguageDoesNotWritePendingChangesToEitherFile(@TempDir Path folder) throws IOException {
        Path config = folder.resolve("config.yml");
        Path language = folder.resolve("messages.yml");
        Files.writeString(config, "blacklist: []\n");
        byte[] configBefore = Files.readAllBytes(config);

        for (String invalid : List.of("root-hint: [\n", "root-hint:\n  <<: 3\n")) {
            Files.writeString(language, invalid);
            var error = assertThrows(IllegalArgumentException.class, () -> BayMcDupe.loadCommandConfig(folder.toFile(), Assertions::fail));
            assertTrue(error.getMessage().contains("messages.yml"));
            assertArrayEquals(configBefore, Files.readAllBytes(config));
            assertEquals(invalid, Files.readString(language));
        }

        Files.delete(config);
        assertThrows(IllegalArgumentException.class, () -> BayMcDupe.loadCommandConfig(folder.toFile(), Assertions::fail));
        assertFalse(Files.exists(config));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void readOnlyLanguageCanBeLoadedButCannotBeBackfilled(@TempDir Path folder) throws IOException {
        Path config = folder.resolve("config.yml");
        Path language = folder.resolve("messages.yml");
        Files.writeString(config, "blacklist: []\n");
        Files.writeString(language, "prefix: ''\n");
        Files.setAttribute(language, "dos:readonly", true);
        try {
            var error = assertThrows(IllegalArgumentException.class, () -> BayMcDupe.loadCommandConfig(folder.toFile(), Assertions::fail));
            assertTrue(error.getMessage().contains("messages.yml"));
            try (var files = Files.list(folder)) {
                assertEquals(Set.of(config, language), Set.copyOf(files.toList()));
            }
            assertEquals("blacklist: []\n", Files.readString(config));
        } finally {
            Files.setAttribute(language, "dos:readonly", false);
        }
        BayMcDupe.loadCommandConfig(folder.toFile(), Assertions::fail);
        byte[] complete = Files.readAllBytes(language);
        Files.setAttribute(language, "dos:readonly", true);
        try {
            BayMcDupe.loadCommandConfig(folder.toFile(), Assertions::fail);
            assertArrayEquals(complete, Files.readAllBytes(language));
        } finally {
            Files.setAttribute(language, "dos:readonly", false);
        }
    }

    @Test
    void reportsInvalidYamlAndDirectoriesByName(@TempDir Path folder) throws IOException {
        Files.writeString(folder.resolve("config.yml"), "blacklist: [\n");
        Files.createDirectory(folder.resolve("messages.yml"));
        for (String name : List.of("config.yml", "messages.yml")) {
            var error = assertThrows(IllegalArgumentException.class, () -> BayMcDupe.readYaml(folder.toFile(), name));
            assertTrue(error.getMessage().contains(name));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"config.yml", "messages.yml"})
    void missingFileIsSavedFromTheBundledBytes(String name, @TempDir Path folder) throws IOException {
        Path data = folder.resolve("BayMcDupe");
        Path file = data.resolve(name);
        var pending = BayMcDupe.readYaml(data.toFile(), name);
        assertFalse(Files.exists(file));
        pending.saveIfChanged();
        try (var template = BayMcDupe.class.getResourceAsStream("/" + name)) {
            assertArrayEquals(template.readAllBytes(), Files.readAllBytes(file));
        }
    }

    @Test
    void missingFileCreatedDuringReloadIsPreserved(@TempDir Path folder) throws IOException {
        Path language = folder.resolve("messages.yml");
        var pending = BayMcDupe.readYaml(folder.toFile(), "messages.yml");
        String custom = "reload-success: 'Local change'\n";
        Files.writeString(language, custom);

        assertThrows(IllegalArgumentException.class, pending::saveIfChanged);
        assertEquals(custom, Files.readString(language));
    }

    @Test
    void reloadRestoresDeletedLanguageAndUsesItsMessages(@TempDir Path folder) throws IOException {
        Path config = folder.resolve("config.yml");
        Path language = folder.resolve("messages.yml");
        Files.writeString(config, "blacklist: []\nmax-copies-per-command: 3\n");
        Files.writeString(language, "player-only: 'Custom'\n");
        var command = command(() -> BayMcDupe.loadCommandConfig(folder.toFile(), Assertions::fail));
        var admin = sender(ConsoleCommandSender.class, Set.of("baymcdupe.reload"));
        byte[] originalConfig = Files.readAllBytes(config);
        command.onCommand(admin, DUPE, "dupe", new String[0]);
        Files.delete(language);
        command.onCommand(admin, ROOT, "baymcdupe", new String[]{"reload"});
        command.onCommand(admin, DUPE, "dupe", new String[0]);

        assertEquals(List.of("Custom", "BayMcDupe » 已重载配置和语言文件", "BayMcDupe » 只有玩家可以使用此命令"),
                plainLines(replies));
        assertArrayEquals(originalConfig, Files.readAllBytes(config));
        try (var template = BayMcDupe.class.getResourceAsStream("/messages.yml")) {
            assertArrayEquals(template.readAllBytes(), Files.readAllBytes(language));
        }
    }

    @Test
    void failedReloadKeepsSettingsAndLanguageAndCanBeRetried() {
        var attempts = new AtomicInteger();
        var command = command(() -> switch (attempts.incrementAndGet()) {
            case 1 -> config("Old", 8);
            case 2 -> throw new IllegalArgumentException("bad <red>id</red>\n  at line 2");
            case 3 -> config("New", 12);
            default -> throw new AssertionError("Unexpected reload");
        });
        var admin = sender(CommandSender.class, Set.of("baymcdupe.reload"));
        var player = sender(Player.class, Set.of("baymcdupe.dupe"));

        assertTrue(command.onCommand(admin, ROOT, "baymcdupe:baymcdupe", new String[]{"reload"}));
        assertEquals(List.of("Old failed: bad <red>id</red>", "  at line 2"), plainLines(replies));
        command.onCommand(player, ROOT, "baymcdupe", new String[]{"dupe", "99"});
        assertLastReply("Old max 8");

        assertTrue(command.onCommand(admin, ROOT, "baymcdupe", new String[]{"RELOAD"}));
        assertLastReply("New loaded");
        command.onCommand(player, DUPE, "dupe", new String[]{"99"});
        assertLastReply("New max 12");
        assertEquals(3, attempts.get());
    }

    @Test
    void deniesUnauthorizedReloadAndRejectsExtraArgumentsWithoutLoading() {
        var loads = new AtomicInteger();
        var command = command(() -> {
            loads.incrementAndGet();
            return config("Old", 8);
        });
        var user = sender(CommandSender.class, Set.of("baymcdupe.dupe"));
        var admin = sender(CommandSender.class, Set.of("baymcdupe.reload"));

        command.onCommand(user, ROOT, "baymcdupe", new String[]{"reload"});
        assertLastReply("Old denied");
        command.onCommand(admin, ROOT, "baymcdupe", new String[]{"reload", "extra"});
        assertLastReply("Old usage");
        assertEquals(1, loads.get());
    }

    @Test
    void directDupeCannotReloadEvenWithBothPermissions() {
        var loads = new AtomicInteger();
        var command = command(() -> {
            loads.incrementAndGet();
            return config("Current", 8);
        });
        var permissions = Set.of("baymcdupe.dupe", "baymcdupe.reload");
        var adminPlayer = sender(Player.class, permissions);
        var console = sender(CommandSender.class, permissions);
        command.onCommand(adminPlayer, DUPE, "baymcdupe:dupe", new String[]{"reload"});
        assertLastReply("Current max 8");
        command.onCommand(adminPlayer, DUPE, "dupe", new String[]{"reload", "extra"});
        assertLastReply("Current copy usage");
        command.onCommand(console, DUPE, "dupe", new String[]{"reload"});
        assertLastReply("Current player only");
        assertEquals(1, loads.get());
    }

    @Test
    void rootShowsAHintUnlessHelpIsRequestedExplicitly() {
        var command = command(() -> config("Current", 8));
        var player = sender(Player.class, Set.of());
        var console = sender(CommandSender.class, Set.of());
        for (CommandSender viewer : List.of(player, console)) {
            for (String[] args : List.of(new String[0], new String[]{"1"}, new String[]{"other"}, new String[]{"help", "extra"})) {
                command.onCommand(viewer, ROOT, "baymcdupe", args);
                assertLastReply("Current hint");
            }
            command.onCommand(viewer, ROOT, "baymcdupe:baymcdupe", new String[]{"HeLp"});
            assertLastReply("Current root usage");
        }
        var copyUser = sender(Player.class, Set.of("baymcdupe.dupe"));
        command.onCommand(copyUser, DUPE, "dupe", new String[]{"help"});
        assertLastReply("Current max 8");
    }

    @Test
    void bothCopyFormsShareTheLimitAndPlayerCooldown() {
        var command = command(() -> config("Current", 1));
        var player = sender(Player.class, Set.of("baymcdupe.dupe"));
        for (String[] args : List.of(new String[0], new String[]{"1"})) {
            command.onCommand(player, DUPE, "dupe", args);
            assertLastReply("Current cooldown");
        }
        for (String[] args : List.of(new String[]{"DUPE"}, new String[]{"dupe", "1"})) {
            command.onCommand(player, ROOT, "baymcdupe", args);
            assertLastReply("Current cooldown");
        }
        command.onCommand(player, DUPE, "dupe", new String[]{"2"});
        assertLastReply("Current max 1");
        command.onCommand(player, ROOT, "baymcdupe", new String[]{"dupe", "2"});
        assertLastReply("Current max 1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"dupe", "baymcdupe"})
    void blacklistBypassPreservesChecksAndDoesNotAuditOrdinaryItems(String name) {
        var settings = new DupeSettings(2, 60, Set.of(NamespacedKey.minecraft("barrier")), false, null, null);
        var yaml = new YamlConfiguration();
        yaml.set("invalid-copies", "too many");
        yaml.set("container-check-failed", "unreadable");
        yaml.set("success", "copied <added>");
        yaml.set("cooldown", "cooldown");
        var scans = new ArrayDeque<>(List.of(new BlacklistScanner.ScanResult(null, null, true),
                new BlacklistScanner.ScanResult(null, null, false)));
        var config = new DupeCommand.Config(settings, new DupeMessages(yaml), (item, blacklist, continueAfterMatch) -> {
            assertEquals(settings.blacklist(), blacklist);
            assertTrue(continueAfterMatch);
            return scans.removeFirst();
        });
        var audit = new ArrayList<String>();
        var executor = new DupeCommand(NEXT_USE, () -> config, audit::add);
        var nextUse = new AtomicLong();
        var permissions = Map.of("baymcdupe.dupe", true, "baymcdupe.bypass.blacklist", true);
        var player = (Player) sender(Player.class, permissions, nextUse);
        var entry = commandNamed(name);
        String[] args = name.equals("dupe") ? new String[]{"3"} : new String[]{"dupe", "3"};
        executor.onCommand(player, entry, name, args);
        args[args.length - 1] = "2";
        executor.onCommand(player, entry, name, args);
        assertNull(player.getInventory().getItem(1));
        assertEquals(0L, nextUse.get());

        executor.onCommand(player, entry, name, args);
        assertEquals(1, player.getInventory().getItem(1).getAmount());
        assertEquals(1, player.getInventory().getItem(2).getAmount());
        executor.onCommand(player, entry, name, args);
        assertEquals(List.of("too many", "unreadable", "copied 2", "cooldown"), plainLines(replies));
        assertTrue(scans.isEmpty());
        assertTrue(audit.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"dupe", "baymcdupe"})
    void blacklistBypassAuditsOnlyTheAmountDelivered(String name) {
        var settings = new DupeSettings(2, 0, Set.of(NamespacedKey.minecraft("barrier")), false, null, null);
        var yaml = new YamlConfiguration();
        yaml.set("hotbar-full", "full");
        yaml.set("success-with-overflow", "copied <added>, discarded <discarded>");
        String path = "minecraft:shulker_box > minecraft:barrier";
        var nestedHit = new BlacklistScanner.ScanResult(Component.text(path), path, false);
        var config = new DupeCommand.Config(settings, new DupeMessages(yaml), (item, blacklist, continueAfterMatch) -> {
            assertEquals(settings.blacklist(), blacklist);
            assertTrue(continueAfterMatch);
            return nestedHit;
        });
        var audit = new ArrayList<String>();
        var executor = new DupeCommand(NEXT_USE, () -> config, audit::add);
        var player = (Player) sender(Player.class, Set.of("baymcdupe.dupe", "baymcdupe.bypass.blacklist"));
        var inventory = player.getInventory();
        for (int slot = 1; slot < 9; slot++) {
            inventory.setItem(slot, inventory.getItemInMainHand());
        }
        var entry = commandNamed(name);
        String[] args = name.equals("dupe") ? new String[]{"2"} : new String[]{"dupe", "2"};
        executor.onCommand(player, entry, name, args);
        assertLastReply("full");
        assertTrue(audit.isEmpty());

        inventory.setItem(8, null);
        executor.onCommand(player, entry, name, args);
        assertLastReply("copied 1, discarded 1");
        assertEquals(1, inventory.getItem(8).getAmount());
        assertEquals(List.of("[黑名单审计] player=Alex uuid=" + player.getUniqueId()
                + " copies=2 stack_size=1 result=放行 added=1 path=" + path), audit);
    }

    @ParameterizedTest
    @CsvSource({"1, 1秒", "59, 59秒", "60, 1分", "61, 1分1秒", "120, 2分", "125, 2分5秒", "3599, 59分59秒",
            "3600, 1小时", "3601, 1小时0分1秒", "3660, 1小时1分", "3661, 1小时1分1秒", "86400, 24小时",
            "2147483647, 596523小时14分7秒"})
    void formatsRemainingCooldownInHoursMinutesAndSeconds(long seconds, String expected) {
        assertEquals(expected, DupeCommand.formatRemainingTime(seconds));
    }

    @Test
    void rendersRemainingTimeInTheBundledCooldownMessage(@TempDir Path folder) throws IOException {
        Files.writeString(folder.resolve("config.yml"), "blacklist: []\ncooldown-seconds: 600\n");
        var command = command(() -> BayMcDupe.loadCommandConfig(folder.toFile(), Assertions::fail));
        long deadline = System.currentTimeMillis() + 3_661_500L;
        var player = sender(Player.class, Map.of("baymcdupe.dupe", true), new AtomicLong(deadline));

        long before = System.currentTimeMillis();
        command.onCommand(player, DUPE, "dupe", new String[0]);
        long after = System.currentTimeMillis();
        var actual = plainLines(replies);
        assertTrue(possibleRemainingTimes(deadline, before, after)
                .map(remaining -> "BayMcDupe » 复制冷却中, 请在 " + remaining + " 后再试")
                .anyMatch(message -> actual.equals(List.of(message))), actual::toString);
    }

    @ParameterizedTest
    @MethodSource("cooldownPermissions")
    void successfulCopySetsOneDeadlineForBothCommands(int ordinary, Map<String, Boolean> suffixes, int expectedSeconds) {
        var permissions = new HashMap<>(Map.of("baymcdupe.dupe", true, "other.cooldown.1", true));
        suffixes.forEach((suffix, granted) -> permissions.put("baymcdupe.cooldown." + suffix, granted));
        var nextUse = new AtomicLong();
        var player = sender(Player.class, permissions, nextUse);
        var command = cooldownCommand(ordinary);

        long beforeCopy = System.currentTimeMillis();
        command.onCommand(player, DUPE, "dupe", new String[0]);
        assertLastReply("copied");
        long deadline = nextUse.get();
        long duration = expectedSeconds * 1000L;
        assertTrue(deadline >= beforeCopy + duration && deadline <= System.currentTimeMillis() + duration);

        permissions.put("baymcdupe.cooldown.0", true);
        long beforeRetry = System.currentTimeMillis();
        command.onCommand(player, ROOT, "baymcdupe", new String[]{"dupe"});
        long afterRetry = System.currentTimeMillis();
        String remaining = PlainTextComponentSerializer.plainText().serialize(replies.getLast());
        assertTrue(possibleRemainingTimes(deadline, beforeRetry, afterRetry).anyMatch(remaining::equals), remaining);
        assertEquals(deadline, nextUse.get());
    }

    private static Stream<String> possibleRemainingTimes(long deadline, long before, long after) {
        return LongStream.rangeClosed(Math.ceilDiv(deadline - after, 1000L), Math.ceilDiv(deadline - before, 1000L))
                .mapToObj(DupeCommand::formatRemainingTime);
    }

    private static Stream<Arguments> cooldownPermissions() {
        return Stream.of(
                Arguments.of(600, Map.of(), 600),
                Arguments.of(600, Map.of("90", true, "20", true, "5", false), 20),
                Arguments.of(600, Map.of("1200", true), 1200),
                Arguments.of(600, Map.of("2147483647", true), Integer.MAX_VALUE),
                Arguments.of(45, Map.of("10", false, "short", true, "*", true, "-1", true,
                        "+3", true, "1.5", true, "2147483648", true, "", true), 45));
    }

    @Test
    void zeroSecondPermissionAllowsImmediateRepeat() {
        var nextUse = new AtomicLong();
        var permissions = Map.of("baymcdupe.dupe", true, "baymcdupe.cooldown.0", true, "baymcdupe.cooldown.20", true);
        var player = sender(Player.class, permissions, nextUse);
        var command = cooldownCommand(600);
        command.onCommand(player, ROOT, "baymcdupe", new String[]{"dupe"});
        command.onCommand(player, DUPE, "dupe", new String[0]);
        assertEquals(List.of(Component.text("copied"), Component.text("copied")),
                replies.stream().map(Component::compact).toList());
        assertEquals(0L, nextUse.get());
    }

    @Test
    void fullHotbarCanRetryImmediatelyAfterFreeingOneSlot() {
        var nextUse = new AtomicLong(1L);
        var player = (Player) sender(Player.class, Map.of("baymcdupe.dupe", true), nextUse);
        var inventory = player.getInventory();
        for (int slot = 1; slot < 9; slot++) {
            inventory.setItem(slot, inventory.getItemInMainHand());
        }
        var command = cooldownCommand(30);
        command.onCommand(player, DUPE, "dupe", new String[]{"3"});
        assertLastReply("hotbar full");
        assertEquals(1L, nextUse.get());

        inventory.setItem(8, null);
        long beforeRetry = System.currentTimeMillis();
        command.onCommand(player, ROOT, "baymcdupe", new String[]{"dupe", "3"});
        assertLastReply("added 1, discarded 2");
        assertEquals(1, inventory.getItem(8).getAmount());
        assertTrue(nextUse.get() >= beforeRetry + 30_000L && nextUse.get() <= System.currentTimeMillis() + 30_000L);
    }

    @ParameterizedTest
    @CsvSource({"600, true", "0, false"})
    void bypassOrDisabledCooldownIgnoresAnExistingDeadline(int ordinary, boolean bypass) {
        var permissions = Map.of("baymcdupe.dupe", true, "baymcdupe.cooldown.20", true,
                "baymcdupe.bypass.cooldown", bypass);
        long stored = System.currentTimeMillis() + 86_400_000L;
        var nextUse = new AtomicLong(stored);
        var player = sender(Player.class, permissions, nextUse);

        cooldownCommand(ordinary).onCommand(player, ROOT, "baymcdupe", new String[]{"dupe"});
        assertLastReply("copied");
        assertEquals(stored, nextUse.get());
    }

    @Test
    void oldUsePermissionAloneDoesNotGrantCopies() {
        var command = command(() -> config("Current", 8));
        var player = sender(Player.class, Set.of("baymcdupe.use"));
        command.onCommand(player, DUPE, "dupe", new String[0]);
        assertLastReply("Current denied");
        command.onCommand(player, ROOT, "baymcdupe", new String[]{"dupe"});
        assertLastReply("Current denied");
    }

    @Test
    void onlyRootSuggestsSubcommandsWithTheSendersPermission() {
        var command = command(() -> config("Current", 8));
        var admin = sender(ConsoleCommandSender.class, Set.of("baymcdupe.reload"));
        var user = sender(Player.class, Set.of("baymcdupe.dupe"));
        var viewer = sender(Player.class, Set.of());

        assertEquals(List.of("help"), command.onTabComplete(viewer, ROOT, "baymcdupe", new String[]{""}));
        assertEquals(List.of("help"), command.onTabComplete(admin, ROOT, "baymcdupe", new String[]{"HeL"}));
        assertEquals(List.of(), command.onTabComplete(user, DUPE, "dupe", new String[]{"HeL"}));
        assertEquals(List.of("reload"), command.onTabComplete(admin, ROOT, "baymcdupe", new String[]{"ReL"}));
        assertEquals(List.of("dupe"), command.onTabComplete(user, ROOT, "baymcdupe", new String[]{"Du"}));
        assertEquals(List.of(), command.onTabComplete(user, ROOT, "baymcdupe", new String[]{"re"}));
        assertEquals(List.of(), command.onTabComplete(admin, ROOT, "baymcdupe", new String[]{"du"}));
        assertEquals(List.of(), command.onTabComplete(admin, ROOT, "baymcdupe", new String[]{"reload", ""}));
        assertEquals(List.of(), command.onTabComplete(admin, DUPE, "baymcdupe:dupe", new String[]{""}));
        assertEquals(List.of(), command.onTabComplete(admin, DUPE, "dupe", new String[]{"re"}));
    }

    @Test
    void consoleCanCompleteDupeButOnlyPlayersCanExecuteIt() {
        var command = command(() -> config("Current", 8));
        var console = sender(ConsoleCommandSender.class, Set.of("baymcdupe.dupe", "baymcdupe.reload"));

        assertEquals(List.of("help", "dupe", "reload"),
                command.onTabComplete(console, ROOT, "baymcdupe", new String[]{""}));
        assertEquals(List.of("dupe"), command.onTabComplete(console, ROOT, "baymcdupe", new String[]{"Du"}));
        assertTrue(command.onCommand(console, ROOT, "baymcdupe", new String[]{"dupe"}));
        assertLastReply("Current player only");
    }

    @ParameterizedTest
    @ValueSource(strings = {"dupe", "baymcdupe"})
    void suggestsPermittedCopyCountsOnlyInTheQuantityArgument(String name) {
        var entry = commandNamed(name);
        var command = command(() -> config("Current", 12));
        var limited = command(() -> config("Current", 3));
        var player = sender(Player.class, Set.of("baymcdupe.dupe"));
        var console = sender(ConsoleCommandSender.class, Set.of("baymcdupe.dupe"));
        var viewer = sender(Player.class, Set.of());
        String[] args = name.equals("dupe") ? new String[]{""} : new String[]{"DuPe", ""};
        var expected = List.of("1", "2", "3", "4", "5", "6", "7", "8");

        assertEquals(expected, command.onTabComplete(player, entry, name, args));
        assertEquals(expected, command.onTabComplete(console, entry, name, args));
        assertEquals(List.of(), command.onTabComplete(viewer, entry, name, args));
        assertEquals(List.of("1", "2", "3"), limited.onTabComplete(player, entry, name, args));
        args[args.length - 1] = "2";
        assertEquals(List.of("2"), command.onTabComplete(player, entry, name, args));
        args[args.length - 1] = "4";
        assertEquals(List.of(), limited.onTabComplete(player, entry, name, args));
        String[] extra = name.equals("dupe") ? new String[]{"2", ""} : new String[]{"dupe", "2", ""};
        assertEquals(List.of(), command.onTabComplete(player, entry, name, extra));
    }

    private static DupeCommand command(Supplier<DupeCommand.Config> loader) {
        return new DupeCommand(NEXT_USE, loader, Logger.getAnonymousLogger()::info);
    }

    private static Command commandNamed(String name) {
        return new Command(name) {
            @Override
            public boolean execute(CommandSender sender, String label, String[] args) {
                throw new AssertionError("Command used only for routing");
            }
        };
    }

    private static DupeCommand.Config config(String version, int maxCopies) {
        var yaml = new YamlConfiguration();
        yaml.set("prefix", version + " ");
        yaml.set("reload-success", "<prefix>loaded");
        yaml.set("reload-failed", "<prefix>failed: <reason>");
        yaml.set("reload-usage", "<prefix>usage");
        yaml.set("no-permission", "<prefix>denied");
        yaml.set("invalid-copies", "<prefix>max <max>");
        yaml.set("root-hint", "<prefix>hint");
        yaml.set("root-usage", "<prefix>root usage");
        yaml.set("copy-usage", "<prefix>copy usage");
        yaml.set("player-only", "<prefix>player only");
        yaml.set("cooldown", "<prefix>cooldown");
        var settings = new DupeSettings(maxCopies, 30, Set.of(), false, null, null);
        return new DupeCommand.Config(settings, new DupeMessages(yaml));
    }

    private static DupeCommand cooldownCommand(int ordinary) {
        var settings = new DupeSettings(8, ordinary, Set.of(), false, null, null);
        var yaml = new YamlConfiguration();
        yaml.set("hotbar-full", "hotbar full");
        yaml.set("success", "copied");
        yaml.set("success-with-overflow", "added <added>, discarded <discarded>");
        yaml.set("cooldown", "<remaining>");
        var config = new DupeCommand.Config(settings, new DupeMessages(yaml),
                (item, blacklist, continueAfterMatch) -> new BlacklistScanner.ScanResult(null, null, false));
        return command(() -> config);
    }

    private CommandSender sender(Class<? extends CommandSender> type, Set<String> permissions) {
        var values = new HashMap<String, Boolean>();
        permissions.forEach(permission -> values.put(permission, true));
        return sender(type, values, new AtomicLong(System.currentTimeMillis() + 60_000L));
    }

    private CommandSender sender(Class<? extends CommandSender> type, Map<String, Boolean> permissions, AtomicLong nextUse) {
        var inventory = copyInventory();
        return (CommandSender) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> switch (method.getName()) {
                    case "hasPermission" -> permissions.getOrDefault(args[0], false);
                    case "getName" -> "Alex";
                    case "getUniqueId" -> new UUID(0, 1);
                    case "getEffectivePermissions" -> {
                        var effective = new HashSet<PermissionAttachmentInfo>();
                        permissions.forEach((node, granted) ->
                                effective.add(new PermissionAttachmentInfo((CommandSender) proxy, node, null, granted)));
                        yield effective;
                    }
                    case "getPersistentDataContainer" -> cooldownData(nextUse);
                    case "getInventory" -> inventory;
                    case "sendMessage" -> {
                        replies.add((Component) args[0]);
                        yield null;
                    }
                    case "playSound" -> {
                        sounds.add((Sound) args[0]);
                        yield null;
                    }
                    default -> throw new AssertionError(method);
                });
    }

    private static PersistentDataContainer cooldownData(AtomicLong nextUse) {
        return (PersistentDataContainer) Proxy.newProxyInstance(PersistentDataContainer.class.getClassLoader(),
                new Class<?>[]{PersistentDataContainer.class}, (proxy, method, args) -> {
                    assertEquals(NEXT_USE, args[0]);
                    assertEquals(PersistentDataType.LONG, args[1]);
                    return switch (method.getName()) {
                        case "getOrDefault" -> nextUse.get();
                        case "set" -> {
                            nextUse.set((long) args[2]);
                            yield null;
                        }
                        default -> throw new AssertionError(method);
                    };
                });
    }

    private static PlayerInventory copyInventory() {
        var held = new ItemStack() {
            @Override public boolean isEmpty() { return false; }
            @Override public int getAmount() { return 1; }
            @Override public int getMaxStackSize() { return 1; }
            @Override public Component effectiveName() { return Component.text("item"); }
            @Override public ItemStack clone() { return this; }
            @Override public ItemStack asQuantity(int amount) { assertEquals(1, amount); return this; }
        };
        ItemStack[] slots = new ItemStack[9];
        slots[0] = held;
        return (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                new Class<?>[]{PlayerInventory.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getItemInMainHand" -> slots[0];
                    case "getItem" -> slots[(int) args[0]];
                    case "setItem" -> slots[(int) args[0]] = (ItemStack) args[1];
                    case "getMaxStackSize" -> 64;
                    default -> throw new AssertionError(method);
                });
    }

    private static List<String> plainLines(List<Component> messages) {
        return messages.stream().map(PlainTextComponentSerializer.plainText()::serialize).toList();
    }

    private void assertLastReply(String expected) {
        assertEquals(Component.text(expected), replies.getLast().compact());
    }
}
