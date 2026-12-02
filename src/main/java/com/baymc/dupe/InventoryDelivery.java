package com.baymc.dupe;

import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

final class InventoryDelivery {
    private static final int HOTBAR_SIZE = 9;

    private InventoryDelivery() {}

    static long give(PlayerInventory inventory, ItemStack originalSnapshot, int copies) {
        long requested = (long) originalSnapshot.getAmount() * copies;
        int stackLimit = Math.min(originalSnapshot.getMaxStackSize(), inventory.getMaxStackSize());
        long remaining = requested;

        for (int slot = 0; slot < HOTBAR_SIZE && remaining > 0; slot++) {
            ItemStack current = inventory.getItem(slot);
            if (current == null || current.isEmpty() || current.getAmount() >= stackLimit
                    || !originalSnapshot.isSimilar(current)) {
                continue;
            }
            int added = (int) Math.min(remaining, stackLimit - current.getAmount());
            inventory.setItem(slot, current.asQuantity(current.getAmount() + added));
            remaining -= added;
        }

        for (int slot = 0; slot < HOTBAR_SIZE && remaining > 0; slot++) {
            ItemStack current = inventory.getItem(slot);
            if (current == null || current.isEmpty()) {
                int added = (int) Math.min(remaining, stackLimit);
                inventory.setItem(slot, originalSnapshot.asQuantity(added));
                remaining -= added;
            }
        }
        return requested - remaining;
    }
}
