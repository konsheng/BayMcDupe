package com.baymc.dupe;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DupeReloadTest {
    private static final NamespacedKey NEXT_USE = new NamespacedKey("baymcdupe", "next-use");
    private final List<Component> replies = new ArrayList<>();

    @Test
    void readsEditedFilesAndSuppliesMissingMessagesFromJarDefaults(@TempDir Path folder) throws IOException {
        Path config = folder.resolve("config.yml");
        Path language = folder.resolve("messages.yml");
        Files.writeString(config, "max-copies-per-command: 3\n");
        Files.writeString(language, "prefix: 'old '\n");
        assertEquals(3, BayMcDupe.loadYaml(folder.toFile(), "config.yml").getInt("max-copies-per-command"));
        var previous = new DupeMessages(BayMcDupe.loadYaml(folder.toFile(), "messages.yml"));
        String fallback = PlainTextComponentSerializer.plainText().serialize(previous.render("reload-success"));
        assertTrue(fallback.startsWith("old "));
        assertTrue(fallback.length() > "old ".length());

        Files.writeString(config, "max-copies-per-command: 5\n");
        Files.writeString(language, "prefix: 'new '\nreload-success: '<prefix>ready'\n");
        assertEquals(5, BayMcDupe.loadYaml(folder.toFile(), "config.yml").getInt("max-copies-per-command"));
        var updated = new DupeMessages(BayMcDupe.loadYaml(folder.toFile(), "messages.yml"));
        assertEquals(Component.text("new ready"), updated.render("reload-success").compact());
    }

    @Test
    void reportsInvalidOrMissingFilesByName(@TempDir Path folder) throws IOException {
        Files.writeString(folder.resolve("config.yml"), "blacklist: [\n");
        for (String name : List.of("config.yml", "messages.yml")) {
            var error = assertThrows(IllegalArgumentException.class, () -> BayMcDupe.loadYaml(folder.toFile(), name));
            assertTrue(error.getMessage().contains(name));
        }
    }

    @Test
    void failedReloadKeepsSettingsAndLanguageAndCanBeRetried() {
        var attempts = new AtomicInteger();
        var command = new DupeCommand(NEXT_USE, () -> switch (attempts.incrementAndGet()) {
            case 1 -> config("Old", 8);
            case 2 -> throw new IllegalArgumentException("bad <red>id</red>");
            case 3 -> config("New", 12);
            default -> throw new AssertionError("Unexpected reload");
        });
        var admin = sender(CommandSender.class, Set.of("baymcdupe.reload"));
        var player = sender(Player.class, Set.of("baymcdupe.use"));

        assertTrue(command.onCommand(admin, null, "dupe", new String[]{"reload"}));
        assertLastReply("Old failed: bad <red>id</red>");
        command.onCommand(player, null, "baymcdupe", new String[]{"99"});
        assertLastReply("Old max 8");

        assertTrue(command.onCommand(admin, null, "baymcdupe", new String[]{"RELOAD"}));
        assertLastReply("New loaded");
        command.onCommand(player, null, "dupe", new String[]{"99"});
        assertLastReply("New max 12");
        assertEquals(3, attempts.get());
    }

    @Test
    void deniesUnauthorizedReloadAndRejectsExtraArgumentsWithoutLoading() {
        var loads = new AtomicInteger();
        var command = new DupeCommand(NEXT_USE, () -> {
            loads.incrementAndGet();
            return config("Old", 8);
        });
        var user = sender(CommandSender.class, Set.of("baymcdupe.use"));
        var admin = sender(CommandSender.class, Set.of("baymcdupe.reload"));

        command.onCommand(user, null, "dupe", new String[]{"reload"});
        assertLastReply("Old denied");
        command.onCommand(admin, null, "dupe", new String[]{"reload", "extra"});
        assertLastReply("Old usage");
        assertEquals(1, loads.get());
    }

    @Test
    void suggestsReloadOnlyForPermittedSendersAndMatchingFirstArgument() {
        var command = new DupeCommand(NEXT_USE, () -> config("Current", 8));
        var admin = sender(CommandSender.class, Set.of("baymcdupe.reload"));
        var user = sender(CommandSender.class, Set.of("baymcdupe.use"));

        assertEquals(List.of("reload"), command.onTabComplete(admin, null, "dupe", new String[]{"ReL"}));
        assertEquals(List.of(), command.onTabComplete(admin, null, "dupe", new String[]{"2"}));
        assertEquals(List.of(), command.onTabComplete(admin, null, "dupe", new String[]{"reload", ""}));
        assertEquals(List.of(), command.onTabComplete(user, null, "baymcdupe", new String[]{""}));
    }

    private static DupeCommand.Config config(String version, int maxCopies) {
        var defaults = new YamlConfiguration();
        defaults.set("prefix", version + " ");
        defaults.set("reload-success", "<prefix>loaded");
        defaults.set("reload-failed", "<prefix>failed: <reason>");
        defaults.set("reload-usage", "<prefix>usage");
        defaults.set("no-permission", "<prefix>denied");
        defaults.set("invalid-copies", "<prefix>max <max>");
        var yaml = new YamlConfiguration();
        yaml.setDefaults(defaults);
        var settings = new DupeSettings(maxCopies, 30, Set.of(), false, null, null);
        return new DupeCommand.Config(settings, new DupeMessages(yaml));
    }

    private CommandSender sender(Class<? extends CommandSender> type, Set<String> permissions) {
        return (CommandSender) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> switch (method.getName()) {
                    case "hasPermission" -> permissions.contains(args[0]);
                    case "sendMessage" -> {
                        replies.add((Component) args[0]);
                        yield null;
                    }
                    default -> throw new AssertionError(method);
                });
    }

    private void assertLastReply(String expected) {
        assertEquals(Component.text(expected), replies.getLast().compact());
    }
}
