package com.crpi.fakeplayer.action.impl;

import com.crpi.fakeplayer.action.Action;
import com.crpi.fakeplayer.action.ActionType;
import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import net.minecraft.world.InteractionHand;

/**
 * Uses the item in the given hand through the vanilla
 * {@code ServerPlayerGameMode.interactItem} path.
 */
public final class UseItemAction extends Action {
    private final InteractionHand hand;

    public UseItemAction(FakePlayerHandle handle, long currentTick, InteractionHand hand) {
        super(ActionType.USE_ITEM, handle, currentTick);
        this.hand = hand;
    }

    public InteractionHand hand() {
        return this.hand;
    }
}
