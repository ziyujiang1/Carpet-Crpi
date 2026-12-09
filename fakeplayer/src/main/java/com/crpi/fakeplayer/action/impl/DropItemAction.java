package com.crpi.fakeplayer.action.impl;

import com.crpi.fakeplayer.action.Action;
import com.crpi.fakeplayer.action.ActionType;
import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import net.minecraft.world.InteractionHand;

/**
 * Drops an item through the vanilla player drop path
 * ({@code ServerPlayer.dropItem}).
 */
public final class DropItemAction extends Action {
    private final InteractionHand hand;
    private final boolean entireStack;

    public DropItemAction(FakePlayerHandle handle, long currentTick, InteractionHand hand, boolean entireStack) {
        super(ActionType.DROP_ITEM, handle, currentTick);
        this.hand = hand;
        this.entireStack = entireStack;
    }

    public InteractionHand hand() {
        return this.hand;
    }

    public boolean entireStack() {
        return this.entireStack;
    }
}
