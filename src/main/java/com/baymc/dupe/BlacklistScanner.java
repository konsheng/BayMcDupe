package com.baymc.dupe;

import io.papermc.paper.block.TileStateInventoryHolder;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;
import org.bukkit.block.BlockState;
import org.bukkit.block.BlockType;
import org.bukkit.block.BrushableBlock;
import org.bukkit.block.Campfire;
import org.bukkit.block.data.Brushable;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.loot.Lootable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

final class BlacklistScanner {
    private static final int MAX_DEPTH = 16;
    private static final int MAX_ENTRIES = 4096;
    private static final ScanResult ALLOWED = new ScanResult(null, false);
    private static final ScanResult UNREADABLE = new ScanResult(null, true);
    private static final Component PATH_SEPARATOR = Component.text(" > ");

    private final Set<NamespacedKey> blocked;

    BlacklistScanner(Set<NamespacedKey> blocked) {
        this.blocked = Set.copyOf(blocked);
    }

    ScanResult scan(ItemStack source) {
        try {
            return new Inspection().visit(source, 0);
        } catch (RuntimeException ex) {
            return UNREADABLE;
        }
    }

    record ScanResult(Component blockedPath, boolean unreadable) {}

    private final class Inspection {
        private int entries;

        private ScanResult visit(ItemStack item, int depth) {
            if (++entries > MAX_ENTRIES) {
                return UNREADABLE;
            }
            if (item == null || item.isEmpty()) {
                return ALLOWED;
            }
            if (depth > MAX_DEPTH) {
                return UNREADABLE;
            }
            if (blocked.contains(item.getType().getKey())) {
                return new ScanResult(Component.translatable(item.getType()), false);
            }
            if (item.hasData(DataComponentTypes.CONTAINER_LOOT)) {
                return UNREADABLE;
            }

            for (List<ItemStack> group : contents(item)) {
                for (ItemStack child : group) {
                    ScanResult result = visit(child, depth + 1);
                    if (result.unreadable()) {
                        return result;
                    }
                    if (result.blockedPath() != null) {
                        Component path = Component.empty().append(Component.translatable(item.getType()))
                                .append(PATH_SEPARATOR).append(result.blockedPath());
                        return new ScanResult(path, false);
                    }
                }
            }
            return ALLOWED;
        }
    }

    private static List<List<ItemStack>> contents(ItemStack item) {
        List<List<ItemStack>> groups = new ArrayList<>();
        var container = item.getData(DataComponentTypes.CONTAINER);
        if (container != null) {
            groups.add(container.contents());
        }
        BlockType block = item.getType().asBlockType();
        // 考古方块的隐藏物品与通用容器组件分别存储
        if (block != null && item.hasItemMeta()
                && (container == null || Brushable.class.isAssignableFrom(block.getBlockDataClass()))
                && item.getItemMeta() instanceof BlockStateMeta meta && meta.hasBlockState()) {
            groups.add(snapshotContents(meta.getBlockState()));
        }
        var bundle = item.getData(DataComponentTypes.BUNDLE_CONTENTS);
        if (bundle != null) {
            groups.add(bundle.contents());
        }
        var crossbow = item.getData(DataComponentTypes.CHARGED_PROJECTILES);
        if (crossbow != null) {
            groups.add(crossbow.projectiles());
        }
        return groups;
    }

    static List<ItemStack> snapshotContents(BlockState state) {
        if (state instanceof Lootable lootable && lootable.getLootTable() != null) {
            throw new IllegalStateException("Container has unresolved loot");
        }
        if (state instanceof TileStateInventoryHolder holder) {
            return Arrays.asList(holder.getSnapshotInventory().getContents());
        }
        if (state instanceof BrushableBlock brushable) {
            ItemStack hidden = brushable.getItem();
            return hidden.isEmpty() ? List.of() : List.of(hidden);
        }
        if (state instanceof Campfire campfire) {
            List<ItemStack> cooking = new ArrayList<>(campfire.getSize());
            for (int slot = 0; slot < campfire.getSize(); slot++) {
                cooking.add(campfire.getItem(slot));
            }
            return cooking;
        }
        return List.of();
    }
}
