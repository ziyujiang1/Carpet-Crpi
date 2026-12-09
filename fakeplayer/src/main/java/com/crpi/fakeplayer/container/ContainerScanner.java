package com.crpi.fakeplayer.container;

import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoubleBlockCombiner;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.LootableContainerBlockEntity;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;

/**
 * Scans the loaded chunks around a fake player for containers and returns a
 * read-only inventory summary for each.
 *
 * <p>Read-only by design: no GUI is opened, no block entity is modified, no
 * chunk is loaded. Containers are detected through the vanilla
 * {@link Container} interface, so standard mod containers are picked up
 * automatically.
 */
public final class ContainerScanner {
    private ContainerScanner() {
    }

    /**
     * Scans a cube of {@code radius} blocks around the fake player.
     *
     * @param handle the fake player
     * @param radius scan radius in blocks (already clamped by the caller)
     * @return one result per container found (double chests reported once)
     */
    public static List<ContainerScanResult> scan(FakePlayerHandle handle, int radius) {
        ServerLevel world = handle.world();
        BlockPos center = handle.player().blockPosition();
        List<ContainerScanResult> results = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(center.add(-radius, -radius, -radius), center.add(radius, radius, radius))) {
            // never load chunks for scanning; only inspect loaded ones
            if (!world.hasChunkAt(pos)) {
                continue;
            }
            BlockEntity blockEntity = world.getBlockEntity(pos);
            if (!(blockEntity instanceof Container inventory)) {
                continue;
            }
            BlockState state = world.getBlockState(pos);
            // double chests: report the primary half only, its inventory already
            // covers both halves
            if (state.getBlock() instanceof ChestBlock
                && ChestBlock.getBlockType(state) == DoubleBlockCombiner.BlockType.SECOND) {
                continue;
            }
            boolean canOpen = canOpen(handle, blockEntity, pos);
            List<ItemStackInfo> items = collectItems(inventory);
            results.add(new ContainerScanResult(pos.immutable(), BuiltInRegistries.BLOCK.getId(state.getBlock()), canOpen, items));
        }
        return results;
    }

    /**
     * Best-effort vanilla "could this player open this container right now":
     * block entity alive, within the player's interaction range, and unlocked
     * (for lockable containers). Line-of-sight occlusion is NOT simulated;
     * see the feature docs for the exact limitation.
     */
    private static boolean canOpen(FakePlayerHandle handle, BlockEntity blockEntity, BlockPos pos) {
        if (blockEntity.isRemoved()) {
            return false;
        }
        if (!handle.player().isWithinBlockInteractionRange(pos, 1.0)) {
            return false;
        }
        if (blockEntity instanceof LootableContainerBlockEntity lockable) {
            return lockable.checkUnlocked(handle.player());
        }
        return true;
    }

    /** Merges the container contents by item identifier, skipping empty slots. */
    private static List<ItemStackInfo> collectItems(Container inventory) {
        Map<Identifier, Integer> merged = new LinkedHashMap<>();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            Identifier id = BuiltInRegistries.ITEM.getId(stack.getItem());
            merged.merge(id, stack.getCount(), Integer::sum);
        }
        List<ItemStackInfo> items = new ArrayList<>(merged.size());
        for (Map.Entry<Identifier, Integer> entry : merged.entrySet()) {
            items.add(new ItemStackInfo(entry.getKey(), entry.getValue()));
        }
        return items;
    }
}
