package com.crpi.carpet.recorder;

import net.minecraft.world.level.Level;

import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * A lightweight savestate: playback tick + fake player position/look/held
 * item. Level state is not snapshotted (lightweight mode).
 */
public final class Savestate {
    public final String name;
    public final int tick;
    public final double x;
    public final double y;
    public final double z;
    public final float yaw;
    public final float pitch;
    public final int selectedSlot;
    public final ItemStack mainHand;
    public final ItemStack offHand;

    public Savestate(String name, ServerPlayer player, int tick) {
        this.name = name;
        this.tick = tick;
        this.x = player.getX();
        this.y = player.getY();
        this.z = player.getZ();
        this.yaw = player.getYRot();
        this.pitch = player.getXRot();
        this.selectedSlot = player.getInventory().getSelectedSlot();
        this.mainHand = player.getMainHandItem().copy();
        this.offHand = player.getOffhandItem().copy();
    }

    public void restore(ServerPlayer player, ActionReplayer replayer) {
        replayer.seek(this.tick);
        player.setPos(this.x, this.y, this.z);
        player.setYRot(this.yaw);
        player.setXRot(this.pitch);
        player.setYHeadRot(this.yaw);
        player.getInventory().setSelectedSlot(this.selectedSlot);
        player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, this.offHand);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, this.mainHand);
    }
}
