package com.baymc.dupe;

import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlacklistAuditTest {
    private static final DateTimeFormatter LOG_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);

    @Test
    void bothCopyCommandsAppendOnlyBlacklistRejectionsAcrossRestarts(@TempDir Path folder) throws IOException {
        var uuid = UUID.fromString("07f3717c-7132-4c9f-b691-f0eec447aec9");
        var replies = new ArrayList<Component>();
        var entries = new ArrayList<String>();
        var logger = captureLogs(entries);
        Path logFile = folder.resolve("logs/blacklist-audit.log");

        var barrier = Component.translatable("block.minecraft.barrier");
        var nested = Component.translatable("block.minecraft.shulker_box").append(Component.text(" > ")).append(barrier);
        var scans = new ArrayDeque<>(List.of(
                new BlacklistScanner.ScanResult(barrier, "minecraft:barrier", false),
                new BlacklistScanner.ScanResult(nested, "minecraft:shulker_box > minecraft:barrier", false),
                new BlacklistScanner.ScanResult(null, null, true)));
        var blocked = Set.of(NamespacedKey.minecraft("barrier"), NamespacedKey.minecraft("bedrock"));
        var settings = new DupeSettings(8, 0, blocked, false, null, null);
        var yaml = new YamlConfiguration();
        yaml.set("blacklisted", "<path>");
        yaml.set("invalid-copies", "invalid quantity");
        yaml.set("container-check-failed", "unreadable container");
        var config = new DupeCommand.Config(settings, new DupeMessages(yaml), (item, blacklist, continueAfterMatch) -> {
            assertEquals(blocked, blacklist);
            assertFalse(continueAfterMatch);
            return scans.removeFirst();
        });
        var nextUse = NamespacedKey.minecraft("next-use");
        var direct = command("dupe");
        var root = command("baymcdupe");

        var beforeWrite = LocalDateTime.now().withNano(0);
        try (var audit = new BlacklistAuditLog(folder, logger)) {
            var executor = new DupeCommand(nextUse, () -> config, audit::record);
            executor.onCommand(player(uuid, replies, 64), direct, "dupe", new String[0]);
        }
        var afterWrite = LocalDateTime.now().withNano(0);
        var firstRun = Files.readAllLines(logFile);
        assertEquals(1, firstRun.size());
        var writtenAt = parseTimestamp(firstRun.getFirst());
        assertTrue(!writtenAt.isBefore(beforeWrite) && !writtenAt.isAfter(afterWrite),
                () -> "Expected local timestamp between " + beforeWrite + " and " + afterWrite + ", got " + writtenAt);

        try (var audit = new BlacklistAuditLog(folder, logger)) {
            var executor = new DupeCommand(nextUse, () -> config, audit::record);
            var player = player(uuid, replies, 1);
            executor.onCommand(player, root, "baymcdupe", new String[]{"dupe", "3"});
            executor.onCommand(player, root, "baymcdupe", new String[]{"dupe", "99"});
            executor.onCommand(player, direct, "dupe", new String[0]);
        }

        String prefix = "[黑名单审计] player=Alex uuid=" + uuid;
        var expected = List.of(prefix + " copies=1 stack_size=64 result=拒绝 added=0 path=minecraft:barrier",
                prefix + " copies=3 stack_size=1 result=拒绝 added=0 path=minecraft:shulker_box > minecraft:barrier");
        assertEquals(expected, entries);
        var lines = Files.readAllLines(logFile);
        assertEquals(firstRun.getFirst(), lines.getFirst());
        assertEquals(expected, lines.stream().map(BlacklistAuditTest::messageAfterTimestamp).toList());
        assertEquals(List.of(barrier, nested, Component.text("invalid quantity"), Component.text("unreadable container")),
                replies.stream().map(Component::compact).toList());
        assertTrue(scans.isEmpty());
    }

    @Test
    void concurrentHitsEachProduceOneIntactLine(@TempDir Path folder) throws IOException {
        var entries = Collections.synchronizedList(new ArrayList<String>());
        var messages = IntStream.range(0, 32).mapToObj(i -> "[黑名单审计] player=Player" + i).toList();
        try (var audit = new BlacklistAuditLog(folder, captureLogs(entries))) {
            messages.parallelStream().forEach(audit::record);
        }
        var expected = messages.stream().sorted().toList();
        assertEquals(expected, entries.stream().sorted().toList());
        var lines = Files.readAllLines(folder.resolve("logs/blacklist-audit.log"));
        assertEquals(expected, lines.stream().map(BlacklistAuditTest::messageAfterTimestamp).sorted().toList());
    }

    @Test
    void reportsFileErrorsAlongsideTheServerAuditEntry(@TempDir Path folder) throws IOException {
        Files.createFile(folder.resolve("logs"));
        var entries = new ArrayList<String>();
        String message = "[黑名单审计] player=Alex";
        try (var audit = new BlacklistAuditLog(folder, captureLogs(entries))) {
            audit.record(message);
        }
        assertEquals(message, entries.getFirst());
        assertTrue(entries.getLast().contains("无法写入黑名单审计文件"));
        assertTrue(entries.getLast().contains("blacklist-audit.log"));
    }

    private static LocalDateTime parseTimestamp(String line) {
        assertTrue(line.length() >= 22, line);
        assertEquals('[', line.charAt(0), line);
        assertEquals("] ", line.substring(20, 22), line);
        return LocalDateTime.parse(line.substring(1, 20), LOG_TIME);
    }

    private static String messageAfterTimestamp(String line) {
        parseTimestamp(line);
        return line.substring(22);
    }

    private static Logger captureLogs(List<String> entries) {
        return new Logger(null, null) {
            @Override public void log(LogRecord record) { entries.add(record.getMessage()); }
        };
    }

    private static Command command(String name) {
        return new Command(name) {
            @Override public boolean execute(CommandSender sender, String label, String[] args) {
                throw new AssertionError("Command used only for routing");
            }
        };
    }

    private static Player player(UUID uuid, List<Component> replies, int stackSize) {
        var held = new ItemStack() {
            @Override public boolean isEmpty() { return false; }
            @Override public int getAmount() { return stackSize; }
            @Override public ItemStack clone() { return this; }
        };
        var inventory = (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                new Class<?>[]{PlayerInventory.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getItemInMainHand" -> held;
                    default -> throw new AssertionError(method);
                });
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "hasPermission" -> "baymcdupe.dupe".equals(args[0]);
                    case "getPersistentDataContainer" -> null;
                    case "getInventory" -> inventory;
                    case "getName" -> "Alex";
                    case "getUniqueId" -> uuid;
                    case "sendMessage" -> {
                        replies.add((Component) args[0]);
                        yield null;
                    }
                    default -> throw new AssertionError(method);
                });
    }
}
