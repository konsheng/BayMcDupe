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
    private static final ScanResult ALLOWED = new ScanResult(null, null, false);
    private static final ScanResult UNREADABLE = new ScanResult(null, null, true);
    private static final String PATH_SEPARATOR = " > ";

    private BlacklistScanner() {}

    static ScanResult scan(ItemStack source, Set<NamespacedKey> blocked, boolean continueAfterMatch) {
        try {
            return new Inspection(blocked, continueAfterMatch).visit(source, 0);
        } catch (RuntimeException ex) {
            return UNREADABLE;
        }
    }

    record ScanResult(Component blockedPath, String blockedIdPath, boolean unreadable) {}

    private static final class Inspection {
        private final Set<NamespacedKey> blocked;
        private final boolean continueAfterMatch;
        private boolean foundMatch;
        private int entries;

        Inspection(Set<NamespacedKey> blocked, boolean continueAfterMatch) {
            this.blocked = blocked;
            this.continueAfterMatch = continueAfterMatch;
        }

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
            var type = item.getType();
            NamespacedKey id = type.getKey();
            ScanResult firstMatch = ALLOWED;
            if (!foundMatch && blocked.contains(id)) {
                foundMatch = true;
                firstMatch = new ScanResult(Component.translatable(type), id.toString(), false);
                if (!continueAfterMatch) {
                    return firstMatch;
                }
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
                        Component path = Component.empty().append(Component.translatable(type))
                                .append(Component.text(PATH_SEPARATOR)).append(result.blockedPath());
                        firstMatch = new ScanResult(path, id + PATH_SEPARATOR + result.blockedIdPath(), false);
                        if (!continueAfterMatch) {
                            return firstMatch;
                        }
                    }
                }
            }
            return firstMatch;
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
