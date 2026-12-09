package com.crpi.fakeplayer.container;

import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.server.level.ServerPlayer;

/**
 * A snapshot of the container a fake player currently has open, resolved
 * on demand from the player's live {@code containerMenu}. No extra
 * state is kept: the AbstractContainerMenu itself is the source of truth, so mod
 * containers work as long as they use the standard handler flow.
 *
 * @param syncId    handler sync id
 * @param handler   the live handler (never {@code null})
 * @param slotCount number of slots
 */
public record ContainerContext(int syncId, AbstractContainerMenu handler, int slotCount) {

    /**
     * Resolves the current container of a fake player.
     *
     * @return the context, or {@code null} when no container is open
     *         (default inventory screen does not count)
     */
    public static ContainerContext of(FakePlayerHandle handle) {
        AbstractContainerMenu handler = handle.containerMenu();
        if (handler == null || handler instanceof InventoryMenu) {
            return null;
        }
        return new ContainerContext(handler.syncId, handler, handler.slots.size());
    }

    public boolean isOpen(ServerPlayer player) {
        return player.containerMenu == this.handler && this.handler.stillValid(player);
    }

    /** True when the given slot index is within this container. */
    public boolean isValidSlot(int slot) {
        return slot >= 0 && slot < this.slotCount;
    }
}
