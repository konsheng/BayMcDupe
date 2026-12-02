package com.baymc.dupe;

import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class InventoryDeliveryTest {
    private final ItemStack[] slots = new ItemStack[9];
    private final PlayerInventory inventory = (PlayerInventory) Proxy.newProxyInstance(
        PlayerInventory.class.getClassLoader(), new Class<?>[]{PlayerInventory.class},
        (proxy, method, args) -> switch (method.getName()) {
            case "getItem" -> slots[(int) args[0]];
            case "setItem" -> slots[(int) args[0]] = (ItemStack) args[1];
            case "getMaxStackSize" -> 64;
            default -> throw new AssertionError(method);
        });

    @Test
    void fillsMatchingHotbarStacksBeforeEmptyHotbarSlots() {
        Stack original = new Stack("stone", 32, 64);
        slots[4] = original;

        assertEquals(96, InventoryDelivery.give(inventory, original, 3));
        assertEquals(64, slots[4].getAmount());
        assertEquals(64, slots[0].getAmount());
        assertNull(slots[1]);
        assertEquals(32, original.getAmount());
    }

    @Test
    void mergesOnlyMatchingStacksAndHonoursItemStackLimit() {
        Stack original = new Stack("named pearl", 6, 16);
        slots[3] = original;
        slots[5] = new Stack("plain pearl", 2, 16);
        slots[7] = original.asQuantity(12);

        assertEquals(36, InventoryDelivery.give(inventory, original, 6));
        assertEquals(16, slots[3].getAmount());
        assertEquals(16, slots[7].getAmount());
        assertEquals(2, slots[5].getAmount());
        assertEquals(16, slots[0].getAmount());
        assertEquals(6, slots[1].getAmount());
        assertTrue(original.isSimilar(slots[1]));
    }

    @Test
    void discardsPartialAndCompleteOverflowWhenHotbarFillsUp() {
        Stack original = new Stack("stone", 32, 64);
        Arrays.fill(slots, new Stack("dirt", 64, 64));
        slots[8] = original;

        assertEquals(32, InventoryDelivery.give(inventory, original, 8));
        assertEquals(64, slots[8].getAmount());
        assertEquals(0, InventoryDelivery.give(inventory, original, 1));
        assertEquals(64, slots[8].getAmount());
        assertEquals(32, original.getAmount());
    }

    @Test
    void fillsUnstackableItemsAsIndependentClones() {
        Stack original = new Stack("damaged sword", 1, 1);
        slots[0] = original;
        assertEquals(2, InventoryDelivery.give(inventory, original, 2));
        assertNotSame(original, slots[1]);
        assertNotSame(slots[1], slots[2]);
        assertTrue(original.isSimilar(slots[2]));
        assertEquals(1, slots[2].getAmount());
    }

    @Test
    void handlesLargeRequestsWithinHotbarCapacity() {
        Stack original = new Stack("stone", 64, 64);
        slots[0] = original;
        assertEquals(8 * 64, InventoryDelivery.give(inventory, original, Integer.MAX_VALUE));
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
