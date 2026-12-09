package com.crpi.fakeplayer.action.executor;

import com.crpi.fakeplayer.action.ActionExecutor;
import com.crpi.fakeplayer.action.ActionResult;
import com.crpi.fakeplayer.action.impl.CloseGuiAction;
import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * CLOSE_GUI via the vanilla {@code closeContainer()} path, so
 * {@code AbstractContainerMenu.onClosed} runs normally. No-op when the player has
 * no container open (only the default inventory screen).
 */
public final class CloseGuiExecutor implements ActionExecutor<CloseGuiAction> {
    @Override
    public ActionResult execute(CloseGuiAction action, FakePlayerHandle handle) {
        AbstractContainerMenu handler = handle.containerMenu();
        if (handler == null || handler instanceof InventoryMenu) {
            return ActionResult.INVALID_STATE;
        }
        handle.player().closeContainer();
        return ActionResult.SUCCESS;
    }
}
