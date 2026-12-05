package com.baymc.dupe;

import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

final class DupeCommand implements TabExecutor {
    private static final String DUPE_PERMISSION = "baymcdupe.dupe";
    private static final String RELOAD_PERMISSION = "baymcdupe.reload";
    private static final Pattern COOLDOWN_PERMISSION = Pattern.compile("baymcdupe\\.cooldown\\.([0-9]+)");
    private static final String BYPASS_COOLDOWN_PERMISSION = "baymcdupe.bypass.cooldown";
    private static final String BYPASS_BLACKLIST_PERMISSION = "baymcdupe.bypass.blacklist";
    private final NamespacedKey nextUseKey;
    private final Supplier<Config> loader;
    private final Consumer<String> audit;
    private volatile Config active;

    DupeCommand(NamespacedKey nextUseKey, Supplier<Config> loader, Consumer<String> audit) {
        this.nextUseKey = nextUseKey;
        this.loader = loader;
        this.audit = audit;
        this.active = loader.get();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if ("dupe".equals(command.getName())) {
            return copy(sender, args);
        }
        if (args.length == 0) {
            active.messages().send(sender, "root-hint");
            return true;
        }
        if (args.length == 1 && "help".equalsIgnoreCase(args[0])) {
            active.messages().send(sender, "root-usage");
            return true;
        }
        return switch (args[0].toLowerCase(Locale.ROOT)) {
            case "dupe" -> copy(sender, Arrays.copyOfRange(args, 1, args.length));
            case "reload" -> reload(sender, args);
            default -> active.reject(sender, "root-hint");
        };
    }

    private boolean copy(CommandSender sender, String[] args) {
        Config config = active;
        DupeSettings settings = config.settings();
        if (!(sender instanceof Player player)) {
            return config.reject(sender, "player-only");
        }
        if (!player.hasPermission(DUPE_PERMISSION)) {
            return config.reject(player, "no-permission");
        }
        if (args.length > 1) {
            return config.reject(player, "copy-usage");
        }
        int copies = 1;
        if (args.length == 1) {
            try {
                copies = Integer.parseInt(args[0]);
            } catch (NumberFormatException invalid) {
                copies = 0;
            }
        }
        if (copies < 1 || copies > settings.maxCopies()) {
            return config.reject(player, "invalid-copies", number("max", settings.maxCopies()));
        }

        boolean applyCooldown = settings.cooldownSeconds() > 0 && !player.hasPermission(BYPASS_COOLDOWN_PERMISSION);
        var data = player.getPersistentDataContainer();
        if (applyCooldown) {
            long expiresAt = data.getOrDefault(nextUseKey, PersistentDataType.LONG, 0L);
            long now = System.currentTimeMillis();
            if (expiresAt > now) {
                long remainingSeconds = Math.ceilDiv(expiresAt - now, 1000L);
                return config.reject(player, "cooldown",
                        Placeholder.unparsed("remaining", formatRemainingTime(remainingSeconds)));
            }
        }

        var inventory = player.getInventory();
        ItemStack held = inventory.getItemInMainHand();
        if (held.isEmpty()) {
            return config.reject(player, "empty-hand");
        }
        ItemStack snapshot = held.clone();
        boolean bypassBlacklist = player.hasPermission(BYPASS_BLACKLIST_PERMISSION);
        var result = config.scanner().scan(snapshot, settings.blacklist(), bypassBlacklist);
        if (result.unreadable()) {
            return config.reject(player, "container-check-failed");
        }
        if (result.blockedPath() != null && !bypassBlacklist) {
            auditBlacklist(player, copies, snapshot.getAmount(), result.blockedIdPath(), 0);
            return config.reject(player, "blacklisted", Placeholder.component("path", result.blockedPath()));
        }

        int cooldownSeconds = applyCooldown ? cooldownSeconds(player, settings.cooldownSeconds()) : 0;
        long requested = (long) copies * snapshot.getAmount();
        long added = InventoryDelivery.give(inventory, snapshot, requested);
        if (added == 0) {
            return config.reject(player, "hotbar-full");
        }
        if (cooldownSeconds > 0) {
            long nextUse = System.currentTimeMillis() + cooldownSeconds * 1000L;
            data.set(nextUseKey, PersistentDataType.LONG, nextUse);
        }
        if (result.blockedPath() != null) {
            auditBlacklist(player, copies, snapshot.getAmount(), result.blockedIdPath(), added);
        }

        String message = added == requested ? "success" : "success-with-overflow";
        return config.reply(player, settings.successSound(), message,
                number("copies", copies), number("stack_size", snapshot.getAmount()),
                Placeholder.component("item", snapshot.effectiveName()), number("added", added),
                number("discarded", requested - added));
    }

    private void auditBlacklist(Player player, int copies, int stackSize, String path, long added) {
        String outcome = added > 0 ? "放行" : "拒绝";
        audit.accept("[黑名单审计] player=" + player.getName() + " uuid=" + player.getUniqueId()
                + " copies=" + copies + " stack_size=" + stackSize
                + " result=" + outcome + " added=" + added + " path=" + path);
    }

    private static int cooldownSeconds(Player player, int defaultSeconds) {
        int shortest = -1;
        var matcher = COOLDOWN_PERMISSION.matcher("");
        for (var permission : player.getEffectivePermissions()) {
            if (!permission.getValue() || !matcher.reset(permission.getPermission()).matches()) {
                continue;
            }
            try {
                int seconds = Integer.parseInt(matcher.group(1));
                if (shortest < 0 || seconds < shortest) {
                    shortest = seconds;
                }
            } catch (NumberFormatException ignored) {
                // 忽略超出整数范围的秒数
            }
        }
        return shortest < 0 ? defaultSeconds : shortest;
    }

    private synchronized boolean reload(CommandSender sender, String[] args) {
        if (!sender.hasPermission(RELOAD_PERMISSION)) {
            return active.reject(sender, "no-permission");
        }
        if (args.length != 1) {
            return active.reject(sender, "reload-usage");
        }
        try {
            active = loader.get();
        } catch (IllegalArgumentException invalid) {
            return active.reject(sender, "reload-failed", Placeholder.unparsed("reason", invalid.getMessage()));
        }
        return active.reply(sender, active.settings().successSound(), "reload-success");
    }

    static String formatRemainingTime(long seconds) {
        if (seconds < 60) {
            return seconds + "秒";
        }
        if (seconds % 3600 == 0) {
            return seconds / 3600 + "小时";
        }
        long totalMinutes = seconds / 60;
        String hours = totalMinutes >= 60 ? totalMinutes / 60 + "小时" : "";
        long remainingSeconds = seconds % 60;
        return hours + totalMinutes % 60 + "分" + (remainingSeconds == 0 ? "" : remainingSeconds + "秒");
    }

    private static TagResolver number(String name, long value) {
        return Placeholder.unparsed(name, Long.toString(value));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if ("dupe".equals(command.getName())) {
            return args.length == 1 ? suggestCopies(sender, args[0]) : List.of();
        }
        if (args.length == 2 && "dupe".equalsIgnoreCase(args[0])) {
            return suggestCopies(sender, args[1]);
        }
        if (args.length != 1) {
            return List.of();
        }
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> suggestions = new ArrayList<>(3);
        if ("help".startsWith(prefix)) {
            suggestions.add("help");
        }
        if ("dupe".startsWith(prefix) && sender.hasPermission(DUPE_PERMISSION)) {
            suggestions.add("dupe");
        }
        if ("reload".startsWith(prefix) && sender.hasPermission(RELOAD_PERMISSION)) {
            suggestions.add("reload");
        }
        return suggestions;
    }

    private List<String> suggestCopies(CommandSender sender, String prefix) {
        if (!sender.hasPermission(DUPE_PERMISSION)) {
            return List.of();
        }
        return IntStream.rangeClosed(1, Math.min(8, active.settings().maxCopies()))
                .mapToObj(Integer::toString)
                .filter(value -> value.startsWith(prefix))
                .toList();
    }

    @FunctionalInterface
    interface ItemScanner {
        BlacklistScanner.ScanResult scan(ItemStack source, Set<NamespacedKey> blacklist, boolean continueAfterMatch);
    }

    record Config(DupeSettings settings, DupeMessages messages, ItemScanner scanner) {
        Config(DupeSettings settings, DupeMessages messages) {
            this(settings, messages, BlacklistScanner::scan);
        }

        private boolean reject(CommandSender sender, String message, TagResolver... replacements) {
            return reply(sender, settings.failureSound(), message, replacements);
        }

        private boolean reply(CommandSender sender, Sound sound, String message, TagResolver... replacements) {
            messages.send(sender, message, replacements);
            if (settings.soundsEnabled() && sender instanceof Player player) {
                player.playSound(sound);
            }
            return true;
        }
    }
}
