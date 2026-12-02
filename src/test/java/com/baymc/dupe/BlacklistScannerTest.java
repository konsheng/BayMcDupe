package com.baymc.dupe;

import org.bukkit.block.BrushableBlock;
import org.bukkit.inventory.ItemStack;
import org.bukkit.loot.LootTable;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.*;

class BlacklistScannerTest {
    @Test
    void includesTheItemStoredInABrushableSnapshot() {
        ItemStack hidden = stack(false);
        var contents = BlacklistScanner.snapshotContents(brushable(null, hidden));

        assertEquals(1, contents.size());
        assertSame(hidden, contents.getFirst());
        assertTrue(BlacklistScanner.snapshotContents(brushable(null, stack(true))).isEmpty());
    }

    @Test
    void rejectsUnresolvedLootBeforeReadingTheHiddenItem() {
        LootTable table = (LootTable) Proxy.newProxyInstance(LootTable.class.getClassLoader(),
                new Class<?>[]{LootTable.class}, (proxy, method, args) -> { throw new AssertionError(method); });
        assertThrows(IllegalStateException.class, () -> BlacklistScanner.snapshotContents(brushable(table, null)));
    }

    private static BrushableBlock brushable(LootTable loot, ItemStack hidden) {
        return (BrushableBlock) Proxy.newProxyInstance(BrushableBlock.class.getClassLoader(),
                new Class<?>[]{BrushableBlock.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getLootTable" -> loot;
                    case "getItem" -> {
                        if (loot != null) throw new AssertionError("Unresolved loot must not be opened");
                        yield hidden;
                    }
                    default -> throw new AssertionError(method);
                });
    }

    private static ItemStack stack(boolean empty) {
        return new ItemStack() {
            @Override public boolean isEmpty() { return empty; }
        };
    }
}
