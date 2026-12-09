package com.crpi.fakeplayer.action.executor;

import com.crpi.fakeplayer.action.ActionExecutor;
import com.crpi.fakeplayer.action.ActionResult;
import com.crpi.fakeplayer.action.impl.DropItemAction;
import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import net.minecraft.world.item.ItemStack;

/**
 * DROP_ITEM via the vanilla {@code ServerPlayer.dropItem} path.
 * Supports main/off hand and single/entire stack.
 */
public final class DropItemExecutor implements ActionExecutor<DropItemAction> {
    @Override
    public ActionResult execute(DropItemAction action, FakePlayerHandle handle) {
        net.minecraft.world.InteractionHand hand = action.hand();
        ItemStack stack = handle.player().getItemInHand(hand);
        if (stack.isEmpty()) {
            return ActionResult.INVALID_STATE;
        }
        ItemStack dropped;
        if (hand == net.minecraft.world.InteractionHand.OFF_HAND) {
            dropped = action.entireStack() ? stack.copy() : stack.copyWithCount(1);
            if (action.entireStack()) {
                handle.player().setItemInHand(hand, ItemStack.EMPTY);
            } else {
                stack.shrink(1);
            }
        } else {
            dropped = action.entireStack()
                ? handle.inventory().removeItemNoUpdate(handle.inventory().getSelectedSlot())
                : handle.inventory().removeItem(handle.inventory().getSelectedSlot(), 1);
        }
        if (dropped.isEmpty()) {
            return ActionResult.FAIL;
        }
        handle.player().drop(dropped, false, net.minecraft.util.Prediction.PREDICTED);
        return ActionResult.SUCCESS;
    }
}
