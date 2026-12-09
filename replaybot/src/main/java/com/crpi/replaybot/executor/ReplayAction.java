package com.crpi.replaybot.executor;

import com.crpi.replaybot.event.ReplayEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * A parsed, ready-to-execute action. The engine/executor resolves raw
 * {@link ReplayEvent} payloads into one of these; the {@link ReplayActor}
 * then maps each field group onto the CRPI-FakePlayer API.
 */
public final class ReplayAction {
    public enum Kind {
        MOVE, LOOK, ATTACK, DIG, USE, USE_ITEM, USE_RELEASE, INTERACT_ENTITY,
        GUI_CLICK, CLOSE_GUI, DROP_ITEM, JUMP, SNEAK, SPRINT,
        NAVIGATION, INVENTORY_CHANGE, CHAT, COMMAND, NONE
    }

    public Kind kind = Kind.NONE;

    // MOVE / LOOK
    public double x;
    public double y;
    public double z;
    public float yaw;
    public float pitch;

    // ATTACK / INTERACT_ENTITY
    public Entity entity;
    public double entityX;
    public double entityY;
    public double entityZ;

    // DIG / USE / NAVIGATION
    public BlockPos pos;
    public Direction dir;
    public int navMode;   // 0 goto, 1 gotoNear, 2 follow, 3 stop
    public int navRadius;

    // USE_ITEM / USE_RELEASE / DROP_ITEM / INTERACT_ENTITY
    public InteractionHand hand;
    public long useTicks;
    public boolean dropAll;

    // GUI_CLICK
    public int slot;
    public int button;
    public ClickType slotAction;

    // SNEAK / SPRINT
    public boolean on;

    // INVENTORY_CHANGE
    public String itemId;
    public int count;

    // CHAT / COMMAND
    public String text;

    public static ReplayAction move(double x, double y, double z, float yaw, float pitch) {
        ReplayAction action = new ReplayAction();
        action.kind = Kind.MOVE;
        action.x = x;
        action.y = y;
        action.z = z;
        action.yaw = yaw;
        action.pitch = pitch;
        return action;
    }

    public static ReplayAction look(float yaw, float pitch) {
        ReplayAction action = new ReplayAction();
        action.kind = Kind.LOOK;
        action.yaw = yaw;
        action.pitch = pitch;
        return action;
    }

    public static ReplayAction attack(Entity target) {
        ReplayAction action = new ReplayAction();
        action.kind = Kind.ATTACK;
        action.entity = target;
        return action;
    }

    public static ReplayAction block(Kind kind, BlockPos pos, Direction dir) {
        ReplayAction action = new ReplayAction();
        action.kind = kind;
        action.pos = pos;
        action.dir = dir;
        return action;
    }

    public static ReplayAction interactEntity(Entity target, InteractionHand hand) {
        ReplayAction action = new ReplayAction();
        action.kind = Kind.INTERACT_ENTITY;
        action.entity = target;
        action.hand = hand;
        return action;
    }

    public static ReplayAction guiClick(int slot, int button, ClickType slotAction) {
        ReplayAction action = new ReplayAction();
        action.kind = Kind.GUI_CLICK;
        action.slot = slot;
        action.button = button;
        action.slotAction = slotAction;
        return action;
    }

    public static ReplayAction simple(Kind kind) {
        ReplayAction action = new ReplayAction();
        action.kind = kind;
        return action;
    }

    public static ReplayAction textAction(Kind kind, String text) {
        ReplayAction action = new ReplayAction();
        action.kind = kind;
        action.text = text;
        return action;
    }
}
