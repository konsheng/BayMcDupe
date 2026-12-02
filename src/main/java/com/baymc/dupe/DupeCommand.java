package com.baymc.dupe;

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

final class DupeCommand implements TabExecutor {
    private final DupeSettings settings;
    private final DupeMessages messages;
    private final NamespacedKey nextUseKey;
    private final BlacklistScanner scanner;

    DupeCommand(DupeSettings settings, DupeMessages messages, NamespacedKey nextUseKey) {
        this.settings = settings;
        this.messages = messages;
        this.nextUseKey = nextUseKey;
        this.scanner = new BlacklistScanner(settings.blacklist());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.render("player-only"));
            return true;
        }
        if (!player.hasPermission("baymcdupe.use")) {
            return reject(player, "no-permission");
        }
        if (args.length > 1) {
            return reject(player, "usage");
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
            return reject(player, "invalid-copies", number("max", settings.maxCopies()));
        }

        boolean applyCooldown = settings.cooldownSeconds() > 0 && !player.hasPermission("baymcdupe.bypass.cooldown");
        var data = player.getPersistentDataContainer();
        if (applyCooldown) {
            long expiresAt = data.getOrDefault(nextUseKey, PersistentDataType.LONG, 0L);
            long now = System.currentTimeMillis();
            if (expiresAt > now) {
                return reject(player, "cooldown", number("seconds", Math.ceilDiv(expiresAt - now, 1000L)));
            }
        }

        var inventory = player.getInventory();
        ItemStack held = inventory.getItemInMainHand();
        if (held.isEmpty()) {
            return reject(player, "empty-hand");
        }
        ItemStack snapshot = held.clone();
        var result = scanner.scan(snapshot);
        if (result.unreadable()) {
            return reject(player, "container-check-failed");
        }
        if (result.blockedPath() != null) {
            return reject(player, "blacklisted", Placeholder.component("path", result.blockedPath()));
        }

        long requested = (long) copies * snapshot.getAmount();
        long added = InventoryDelivery.give(inventory, snapshot, copies);
        if (applyCooldown) {
            long nextUse = System.currentTimeMillis() + settings.cooldownSeconds() * 1000L;
            data.set(nextUseKey, PersistentDataType.LONG, nextUse);
        }

        String message = added == requested ? "success" : "success-with-overflow";
        player.sendMessage(messages.render(message, number("copies", copies), number("stack_size", snapshot.getAmount()),
                Placeholder.component("item", snapshot.effectiveName()), number("added", added),
                number("discarded", requested - added)));
        if (settings.soundsEnabled()) {
            player.playSound(settings.successSound());
        }
        return true;
    }

    private boolean reject(Player player, String message, TagResolver... replacements) {
        player.sendMessage(messages.render(message, replacements));
        if (settings.soundsEnabled()) {
            player.playSound(settings.failureSound());
        }
        return true;
    }

    private static TagResolver number(String name, long value) {
        return Placeholder.unparsed(name, Long.toString(value));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }
}
