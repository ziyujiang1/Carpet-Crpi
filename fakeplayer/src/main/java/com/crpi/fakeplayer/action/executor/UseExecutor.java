package com.crpi.fakeplayer.action.executor;

import com.crpi.fakeplayer.action.ActionExecutor;
import com.crpi.fakeplayer.action.ActionResult;
import com.crpi.fakeplayer.action.impl.UseAction;
import com.crpi.fakeplayer.config.CRPIFakePlayerSettings;
import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;

/**
 * USE via the vanilla {@code interactBlock} path with a fully parameterised
 * {@link BlockHitResult}. Covers placement, containers, doors, buttons,
 * levers and any mod block using the standard interaction flow.
 */
public final class UseExecutor implements ActionExecutor<UseAction> {
    private static final double REACH_SQ = 6.0 * 6.0;

    @Override
    public ActionResult execute(UseAction action, FakePlayerHandle handle) {
        if (!CRPIFakePlayerSettings.fakePlayerInteraction) {
            return ActionResult.NO_PERMISSION;
        }
        BlockPos pos = action.pos();
        if (!handle.world().hasChunkAt(pos)) {
            return ActionResult.INVALID_TARGET;
        }
        double dx = pos.getX() + 0.5 - handle.x();
        double dy = pos.getY() + 0.5 - handle.y() - 1.62;
        double dz = pos.getZ() + 0.5 - handle.z();
        if (dx * dx + dy * dy + dz * dz > REACH_SQ) {
            return ActionResult.OUT_OF_RANGE;
        }
        BlockHitResult hit = new BlockHitResult(pos.toCenterPos(), action.direction(), pos, false);
        net.minecraft.world.InteractionResult vanilla = handle.player().gameMode.useItemOn(
            handle.player(),
            handle.world(),
            handle.player().getMainHandItem(),
            InteractionHand.MAIN_HAND,
            hit
        );
        return vanilla == net.minecraft.world.InteractionResult.FAIL ? ActionResult.FAIL : ActionResult.SUCCESS;
    }
}
