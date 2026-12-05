package com.baymc.dupe;

import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class InventoryDeliveryTest {
    @Test
    void offersIndependentStacksToTheServerAndPreservesTheSnapshot() {
        Stack original = new Stack("named pearl", 6, 16);
        var amounts = new ArrayList<Integer>();
        var inventory = inventoryAdding(item -> {
            assertNotSame(original, item);
            assertTrue(original.isSimilar(item));
            amounts.add(item.getAmount());
            item.setAmount(0);
            return null;
        });

        assertEquals(36, InventoryDelivery.give(inventory, original, 36));
        assertEquals(List.of(16, 16, 4), amounts);
        assertEquals(6, original.getAmount());
    }

    @Test
    void stopsAtFirstLeftoverEvenWhenTheRequestExceedsAnInteger() {
        Stack original = new Stack("stone", 32, 64);
        var amounts = new ArrayList<Integer>();
        var inventory = inventoryAdding(item -> {
            amounts.add(item.getAmount());
            assertTrue(amounts.size() <= 2);
            return amounts.size() == 1 ? null : item.asQuantity(12);
        });

        long requested = (long) Integer.MAX_VALUE * original.getAmount();
        assertEquals(116, InventoryDelivery.give(inventory, original, requested));
        assertEquals(List.of(64, 64), amounts);
        assertEquals(32, original.getAmount());
    }

    @Test
    void fullInventoryAcceptsNothing() {
        Stack original = new Stack("stone", 32, 64);
        assertEquals(0, InventoryDelivery.give(inventoryAdding(item -> item), original, 32));
    }

    @Test
    void offersEachUnstackableItemAsADistinctCopy() {
        Stack original = new Stack("damaged sword", 1, 1);
        var received = new ArrayList<ItemStack>();
        var inventory = inventoryAdding(item -> {
            received.add(item);
            return null;
        });
        assertEquals(2, InventoryDelivery.give(inventory, original, 2));
        assertEquals(2, received.size());
        assertNotSame(received.getFirst(), received.getLast());
        for (ItemStack item : received) {
            assertNotSame(original, item);
            assertTrue(original.isSimilar(item));
            assertEquals(1, item.getAmount());
        }
    }

    private static PlayerInventory inventoryAdding(Function<ItemStack, ItemStack> add) {
        return (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                new Class<?>[]{PlayerInventory.class}, (proxy, method, args) -> {
                    assertEquals("addItem", method.getName());
                    ItemStack[] items = (ItemStack[]) args[0];
                    assertEquals(1, items.length);
                    var leftovers = new HashMap<Integer, ItemStack>();
                    ItemStack remaining = add.apply(items[0]);
                    if (remaining != null) {
                        leftovers.put(0, remaining);
                    }
                    return leftovers;
                });
    }

    private static final class Stack extends ItemStack {
        private final String identity;
        private final int limit;
        private int amount;

        private Stack(String identity, int amount, int limit) {
            this.identity = identity;
            this.amount = amount;
            this.limit = limit;
        }

        @Override public int getAmount() { return amount; }
        @Override public void setAmount(int amount) { this.amount = amount; }
        @Override public int getMaxStackSize() { return limit; }
        @Override public boolean isEmpty() { return amount == 0; }
        @Override public boolean isSimilar(ItemStack other) {
            return other instanceof Stack stack && identity.equals(stack.identity) && limit == stack.limit;
        }
        @Override public Stack clone() { return new Stack(identity, amount, limit); }
    }
}
