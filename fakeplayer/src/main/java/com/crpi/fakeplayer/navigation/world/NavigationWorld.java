package com.crpi.fakeplayer.navigation.world;

import net.minecraft.world.level.Level;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;

/**
 * Level data abstraction for the navigation engine. A* never touches the
 * ServerLevel directly; all block queries go through here so the engine can
 * later run on snapshots (async pathfinding) without changes.
 *
 * <p>Phase 1: synchronous, loaded-chunks-only view.
 */
public final class NavigationWorld {
    private final ServerLevel world;
    private com.crpi.fakeplayer.navigation.NavigationProfile profile = com.crpi.fakeplayer.navigation.NavigationProfile.NORMAL;

    public NavigationWorld(ServerLevel world) {
        this.world = world;
    }

    public ServerLevel world() {
        return this.world;
    }

    public com.crpi.fakeplayer.navigation.NavigationProfile profile() {
        return this.profile;
    }

    public void setProfile(com.crpi.fakeplayer.navigation.NavigationProfile profile) {
        this.profile = profile;
    }

    public boolean isLoaded(BlockPos pos) {
        return this.world.hasChunkAt(pos);
    }

    public BlockState state(BlockPos pos) {
        return this.world.getBlockState(pos);
    }

    /** Solid for collision purposes (uses the real block movement check). */
    public boolean isSolid(BlockPos pos) {
        return this.state(pos).blocksMovement();
    }

    /** Passable for the player body (feet/head), including fluid check. */
    public boolean isPassable(BlockPos pos) {
        BlockState state = this.state(pos);
        return !state.blocksMovement() && state.getFluidState().isEmpty();
    }

    /** Can a player stand with feet at {@code pos}. */
    public boolean canStandAt(BlockPos pos) {
        return this.isSolid(pos.down())
            && this.isPassable(pos)
            && this.isPassable(pos.up());
    }

    /** Dangerous blocks: lava or fire (Phase 1 minimal set). */
    public boolean isDangerous(BlockPos pos) {
        BlockState state = this.state(pos);
        return state.isOf(Blocks.LAVA) || state.isOf(Blocks.FIRE);
    }
}
