package com.crpi.replaybot.tas;

import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.GameType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.portal.TeleportTransition;

/**
 * Full player-state snapshot for TAS savestates: position, rotation, health,
 * food, inventory, game mode, effects, pose, sneaking, sprinting and the
 * open container. Captured and restored through the FakePlayerHandle
 * (public API) and FakePlayerControl.
 */
public final class PlayerStateSnapshot {
    public final String name;
    public final long tick;
    public final double x;
    public final double y;
    public final double z;
    public final float yaw;
    public final float pitch;
    public final float health;
    public final int food;
    public final GameType gameMode;
    public final boolean sneaking;
    public final boolean sprinting;
    public final String pose;
    public final int selectedSlot;
    public final java.util.List<ItemStack> inventory;
    public final java.util.List<ItemStack> armor;
    public final ItemStack offhand;
    public final java.util.List<CompoundTag> effects;
    public final String container; // "" = none

    public PlayerStateSnapshot(String name, FakePlayerHandle handle, long tick) {
        var player = handle.player();
        this.name = name;
        this.tick = tick;
        this.x = player.getX();
        this.y = player.getY();
        this.z = player.getZ();
        this.yaw = player.getYRot();
        this.pitch = player.getXRot();
        this.health = player.getHealth();
        this.food = player.getFoodData().getFoodLevel();
        this.gameMode = handle.gameMode();
        this.sneaking = player.isShiftKeyDown();
        this.sprinting = player.isSprinting();
        this.pose = player.getPose().name();
        this.selectedSlot = handle.inventory().getSelectedSlot();
        this.inventory = new java.util.ArrayList<>();
        for (int i = 0; i < handle.inventory().getContainerSize(); i++) {
            this.inventory.add(handle.inventory().getItem(i).copy());
        }
        this.armor = new java.util.ArrayList<>(4);
        this.armor.add(player.getItemBySlot(EquipmentSlot.FEET).copy());
        this.armor.add(player.getItemBySlot(EquipmentSlot.LEGS).copy());
        this.armor.add(player.getItemBySlot(EquipmentSlot.CHEST).copy());
        this.armor.add(player.getItemBySlot(EquipmentSlot.HEAD).copy());
        this.offhand = player.getItemInHand(InteractionHand.OFF_HAND).copy();
        this.effects = new java.util.ArrayList<>();
        for (MobEffectInstance effect : player.getActiveEffects()) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("id", net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.getId(effect.getEffectType().value()));
            tag.putInt("amp", effect.getAmplifier());
            tag.putInt("dur", effect.getDuration());
            this.effects.add(tag);
        }
        this.container = player.containerMenu == null
            || player.containerMenu instanceof net.minecraft.world.inventory.InventoryMenu
            ? ""
            : player.containerMenu.getClass().getName();
    }

    /** Restores everything the FakePlayer API can express. */
    public void restore(FakePlayerHandle handle) {
        var player = handle.player();
        player.teleportTo(new TeleportTransition(
            handle.world(),
            new Vec3(this.x, this.y, this.z),
            Vec3.ZERO,
            this.yaw,
            this.pitch,
            TeleportTransition.NO_OP
        ));
        player.setYRot(this.yaw);
        player.setXRot(this.pitch);
        player.setYHeadRot(this.yaw);
        handle.control().setHealth(this.health);
        handle.control().setFoodLevel(this.food);
        if (this.gameMode != null) {
            handle.control().setGameMode(this.gameMode);
        }
        handle.control().sneak(this.sneaking);
        handle.control().sprint(this.sprinting);
        handle.inventory().setSelectedSlot(this.selectedSlot);
        for (int i = 0; i < this.inventory.size() && i < handle.inventory().getContainerSize(); i++) {
            handle.inventory().setItem(i, this.inventory.get(i).copy());
        }
        player.setItemInHand(InteractionHand.OFF_HAND, this.offhand.copy());
        if (this.armor.size() >= 4) {
            player.setItemSlot(EquipmentSlot.FEET, this.armor.get(0).copy());
            player.setItemSlot(EquipmentSlot.LEGS, this.armor.get(1).copy());
            player.setItemSlot(EquipmentSlot.CHEST, this.armor.get(2).copy());
            player.setItemSlot(EquipmentSlot.HEAD, this.armor.get(3).copy());
        }
        handle.inventory().setChanged();
        if (this.pose != null) {
            try {
                player.setPose(Pose.valueOf(this.pose));
            } catch (IllegalArgumentException ignored) {
                // Ignore pose names unknown to this Minecraft version.
            }
        }
        player.getActiveEffects().forEach(effect ->
            player.removeEffect(effect.getEffectType()));
        for (CompoundTag tag : this.effects) {
            var entry = net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.get(tag.getInt("id", 0));
            entry.ifPresent(holder -> player.addEffect(new MobEffectInstance(
                holder, tag.getInt("dur", 0), tag.getInt("amp", 0))));

        }
        if (!(player.containerMenu instanceof net.minecraft.world.inventory.InventoryMenu)) {
            // The snapshot stores only the menu class, not a block/entity locator
            // or its contents. Never leave a potentially unrelated menu open.
            player.closeContainer();
        }
    }

    @Override
    public String toString() {
        return "PlayerStateSnapshot{" + this.name + " tick=" + this.tick
            + " pos=" + (int) this.x + "," + (int) this.y + "," + (int) this.z + "}";
    }
}
