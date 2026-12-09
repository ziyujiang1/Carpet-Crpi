package com.crpi.fakeplayer.fakeplayer;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;

/**
 * Thin handle over a Carpet fake player (a regular {@link ServerPlayer}).
 * Executors interact with the world only through this handle so the backing
 * player source (Carpet today, anything else later) stays swappable.
 */
public final class FakePlayerHandle {
    private final ServerPlayer player;

    FakePlayerHandle(ServerPlayer player) {
        this.player = player;
    }

    public ServerPlayer player() {
        return this.player;
    }

    public String name() {
        return this.player.getGameProfile().name();
    }

    public ServerLevel world() {
        return (ServerLevel) this.player.level();
    }

    public Inventory inventory() {
        return this.player.getInventory();
    }

    public AbstractContainerMenu containerMenu() {
        return this.player.containerMenu;
    }

    public GameType gameMode() {
        return this.player.gameMode.getGameModeForPlayer();
    }

    public double x() {
        return this.player.getX();
    }

    public double y() {
        return this.player.getY();
    }

    public double z() {
        return this.player.getZ();
    }

    public float yaw() {
        return this.player.getYRot();
    }

    public float pitch() {
        return this.player.getXRot();
    }

    public InteractionHand mainHand() {
        return InteractionHand.MAIN_HAND;
    }

    public boolean isOnline() {
        return !this.player.isRemoved();
    }

    /** The control surface (movement, looking, inventory, commands, ...). */
    public com.crpi.fakeplayer.control.FakePlayerControl control() {
        return com.crpi.fakeplayer.control.ControlManager.of(this);
    }

    /** The navigation engine (A* pathfinding + physics-based execution). */
    public com.crpi.fakeplayer.navigation.NavigationManager navigation() {
        return com.crpi.fakeplayer.navigation.NavigationRegistry.of(this);
    }
}
