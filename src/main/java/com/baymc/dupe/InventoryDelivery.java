package com.baymc.dupe;

import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

final class InventoryDelivery {
    private InventoryDelivery() {}

    static long give(PlayerInventory inventory, ItemStack snapshot, long requested) {
        int stackLimit = snapshot.getMaxStackSize();
        long added = 0;
        while (added < requested) {
            int amount = (int) Math.min(requested - added, stackLimit);
            ItemStack leftover = inventory.addItem(snapshot.asQuantity(amount)).get(0);
            if (leftover != null) {
                return added + amount - leftover.getAmount();
            }
            added += amount;
        }
        return added;
    }
}
