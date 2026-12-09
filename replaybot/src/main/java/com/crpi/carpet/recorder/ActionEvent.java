package com.crpi.carpet.recorder;

import net.minecraft.world.inventory.ClickType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * A single recorded action performed in one tick.
 */
public record ActionEvent(
    ActionType type,
    BlockPos pos,
    Direction dir,
    double entityX,
    double entityY,
    double entityZ,
    int slot,
    int button,
    ClickType actionType
) {
    public static ActionEvent blockAction(ActionType type, BlockPos pos, Direction dir) {
        return new ActionEvent(type, pos, dir, 0, 0, 0, 0, 0, null);
    }

    public static ActionEvent entityAction(double x, double y, double z) {
        return new ActionEvent(ActionType.ATTACK, null, null, x, y, z, 0, 0, null);
    }

    public static ActionEvent interactAction(double x, double y, double z) {
        return new ActionEvent(ActionType.INTERACT_ENTITY, null, null, x, y, z, 0, 0, null);
    }

    public static ActionEvent guiAction(int slot, int button, ClickType actionType) {
        return new ActionEvent(ActionType.GUI_CLICK, null, null, 0, 0, 0, slot, button, actionType);
    }

    public static ActionEvent simpleAction(ActionType type) {
        return new ActionEvent(type, null, null, 0, 0, 0, 0, 0, null);
    }
}
