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

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

final class DupeCommand implements TabExecutor {
    private static final String RELOAD_PERMISSION = "baymcdupe.reload";
    private final NamespacedKey nextUseKey;
    private final Supplier<Config> loader;
    private volatile Config active;

    DupeCommand(NamespacedKey nextUseKey, Supplier<Config> loader) {
        this.nextUseKey = nextUseKey;
        this.loader = loader;
        this.active = loader.get();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && "reload".equalsIgnoreCase(args[0])) {
            return reload(sender, args);
        }
        Config config = active;
        DupeSettings settings = config.settings();
        if (!(sender instanceof Player player)) {
            return config.reject(sender, "player-only");
        }
        if (!player.hasPermission("baymcdupe.use")) {
            return config.reject(player, "no-permission");
        }
        if (args.length > 1) {
            return config.reject(player, "usage");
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

        boolean applyCooldown = settings.cooldownSeconds() > 0 && !player.hasPermission("baymcdupe.bypass.cooldown");
        var data = player.getPersistentDataContainer();
        if (applyCooldown) {
            long expiresAt = data.getOrDefault(nextUseKey, PersistentDataType.LONG, 0L);
            long now = System.currentTimeMillis();
            if (expiresAt > now) {
                return config.reject(player, "cooldown", number("seconds", Math.ceilDiv(expiresAt - now, 1000L)));
            }
        }

        var inventory = player.getInventory();
        ItemStack held = inventory.getItemInMainHand();
        if (held.isEmpty()) {
            return config.reject(player, "empty-hand");
        }
        ItemStack snapshot = held.clone();
        var result = config.scanner().scan(snapshot);
        if (result.unreadable()) {
            return config.reject(player, "container-check-failed");
        }
        if (result.blockedPath() != null) {
            return config.reject(player, "blacklisted", Placeholder.component("path", result.blockedPath()));
        }

        long requested = (long) copies * snapshot.getAmount();
        long added = InventoryDelivery.give(inventory, snapshot, copies);
        if (applyCooldown) {
            long nextUse = System.currentTimeMillis() + settings.cooldownSeconds() * 1000L;
            data.set(nextUseKey, PersistentDataType.LONG, nextUse);
        }

        String message = added == requested ? "success" : "success-with-overflow";
        return config.reply(player, settings.successSound(), message,
                number("copies", copies), number("stack_size", snapshot.getAmount()),
                Placeholder.component("item", snapshot.effectiveName()), number("added", added),
                number("discarded", requested - added));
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

    private static TagResolver number(String name, long value) {
        return Placeholder.unparsed(name, Long.toString(value));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && "reload".startsWith(args[0].toLowerCase(Locale.ROOT))
                && sender.hasPermission(RELOAD_PERMISSION)) {
            return List.of("reload");
        }
        return List.of();
    }

    record Config(DupeSettings settings, DupeMessages messages, BlacklistScanner scanner) {
        Config(DupeSettings settings, DupeMessages messages) {
            this(settings, messages, new BlacklistScanner(settings.blacklist()));
        }

        private boolean reject(CommandSender sender, String message, TagResolver... replacements) {
            return reply(sender, settings.failureSound(), message, replacements);
        }

        private boolean reply(CommandSender sender, Sound sound, String message, TagResolver... replacements) {
            sender.sendMessage(messages.render(message, replacements));
            if (settings.soundsEnabled() && sender instanceof Player player) {
                player.playSound(sound);
            }
            return true;
        }
    }
}
