package com.baymc.dupe;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DupeReloadTest {
    private static final NamespacedKey NEXT_USE = new NamespacedKey("baymcdupe", "next-use");
    private static final Command ROOT = commandNamed("baymcdupe");
    private static final Command DUPE = commandNamed("dupe");
    private final List<Component> replies = new ArrayList<>();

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

        var messages = replies.stream().map(PlainTextComponentSerializer.plainText()::serialize).toList();
        assertEquals(List.of("Hello", "Commands\n\nCustom help\n"), messages);
    }

    @Test
    void readsEditedConfigurationAndLanguageFiles(@TempDir Path folder) throws IOException {
        Path config = folder.resolve("config.yml");
        Path language = folder.resolve("messages.yml");
        Files.writeString(config, "max-copies-per-command: 3\n");
        Files.writeString(language, "reload-success: 'before'\n");
        assertEquals(3, BayMcDupe.readYaml(folder.toFile(), "config.yml").config().getInt("max-copies-per-command"));
        var previous = new DupeMessages(BayMcDupe.readYaml(folder.toFile(), "messages.yml").config());
        assertEquals(Component.text("before"), previous.render("reload-success"));

        Files.writeString(config, "max-copies-per-command: 5\n");
        Files.writeString(language, "prefix: 'new '\nreload-success: '<prefix>ready'\n");
        assertEquals(5, BayMcDupe.readYaml(folder.toFile(), "config.yml").config().getInt("max-copies-per-command"));
        var updated = new DupeMessages(BayMcDupe.readYaml(folder.toFile(), "messages.yml").config());
        assertEquals(Component.text("new ready"), updated.render("reload-success").compact());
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

        var loaded = BayMcDupe.loadCommandConfig(folder.toFile());
        assertEquals(3, loaded.settings().maxCopies());
        assertTrue(loaded.settings().blacklist().isEmpty());
        assertEquals("First\n", PlainTextComponentSerializer.plainText().serialize(loaded.messages().render("root-usage")));
        assertEquals(Component.text("Only here"), loaded.messages().render("custom-notice").compact());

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
        BayMcDupe.loadCommandConfig(folder.toFile());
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

        var loaded = BayMcDupe.loadCommandConfig(folder.toFile());
        assertEquals(6, loaded.settings().maxCopies());
        assertFalse(loaded.settings().soundsEnabled());
        assertEquals("custom:kept", loaded.settings().successSound().name().asString());
        byte[] first = Files.readAllBytes(config);
        BayMcDupe.loadCommandConfig(folder.toFile());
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
            var error = assertThrows(IllegalArgumentException.class, () -> BayMcDupe.loadCommandConfig(folder.toFile()));
            assertTrue(error.getMessage().contains("messages.yml"));
            assertArrayEquals(configBefore, Files.readAllBytes(config));
            assertEquals(invalid, Files.readString(language));
        }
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
            var error = assertThrows(IllegalArgumentException.class, () -> BayMcDupe.loadCommandConfig(folder.toFile()));
            assertTrue(error.getMessage().contains("messages.yml"));
            try (var files = Files.list(folder)) {
                assertEquals(Set.of(config, language), Set.copyOf(files.toList()));
            }
            assertEquals("blacklist: []\n", Files.readString(config));
        } finally {
            Files.setAttribute(language, "dos:readonly", false);
        }
        BayMcDupe.loadCommandConfig(folder.toFile());
        byte[] complete = Files.readAllBytes(language);
        Files.setAttribute(language, "dos:readonly", true);
        try {
            BayMcDupe.loadCommandConfig(folder.toFile());
            assertArrayEquals(complete, Files.readAllBytes(language));
        } finally {
            Files.setAttribute(language, "dos:readonly", false);
        }
    }

    @Test
    void reportsInvalidOrMissingFilesByName(@TempDir Path folder) throws IOException {
        Files.writeString(folder.resolve("config.yml"), "blacklist: [\n");
        for (String name : List.of("config.yml", "messages.yml")) {
            var error = assertThrows(IllegalArgumentException.class, () -> BayMcDupe.readYaml(folder.toFile(), name));
            assertTrue(error.getMessage().contains(name));
        }
    }

    @Test
    void failedReloadKeepsSettingsAndLanguageAndCanBeRetried() {
        var attempts = new AtomicInteger();
        var command = command(() -> switch (attempts.incrementAndGet()) {
            case 1 -> config("Old", 8);
            case 2 -> throw new IllegalArgumentException("bad <red>id</red>");
            case 3 -> config("New", 12);
            default -> throw new AssertionError("Unexpected reload");
        });
        var admin = sender(CommandSender.class, Set.of("baymcdupe.reload"));
        var player = sender(Player.class, Set.of("baymcdupe.dupe"));

        assertTrue(command.onCommand(admin, ROOT, "baymcdupe:baymcdupe", new String[]{"reload"}));
        assertLastReply("Old failed: bad <red>id</red>");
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
        var admin = sender(CommandSender.class, Set.of("baymcdupe.reload"));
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

    private CommandSender sender(Class<? extends CommandSender> type, Set<String> permissions) {
        return (CommandSender) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> switch (method.getName()) {
                    case "hasPermission" -> permissions.contains(args[0]);
                    case "getPersistentDataContainer" -> activeCooldown();
                    case "sendMessage" -> {
                        replies.add((Component) args[0]);
                        yield null;
                    }
                    default -> throw new AssertionError(method);
                });
    }

    private static PersistentDataContainer activeCooldown() {
        return (PersistentDataContainer) Proxy.newProxyInstance(PersistentDataContainer.class.getClassLoader(),
                new Class<?>[]{PersistentDataContainer.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("getOrDefault")) throw new AssertionError(method);
                    assertEquals(NEXT_USE, args[0]);
                    return System.currentTimeMillis() + 60_000L;
                });
    }

    private void assertLastReply(String expected) {
        assertEquals(Component.text(expected), replies.getLast().compact());
    }
}
