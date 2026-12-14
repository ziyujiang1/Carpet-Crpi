package com.crpi.carpet.optimization;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;

/**
 * Mutable per-golem metrics collected by the profiler mixins.
 */
public final class GolemStats {
    private final AtomicInteger activeTicks = new AtomicInteger();
    private final AtomicInteger pickups = new AtomicInteger();
    private final AtomicInteger places = new AtomicInteger();
    private final AtomicInteger scans = new AtomicInteger();
    private final AtomicInteger cooldowns = new AtomicInteger();
    private final AtomicInteger pathFinds = new AtomicInteger();
    private final AtomicReference<BlockPos> lastPos = new AtomicReference<>();

    public void tick(int active) {
        this.activeTicks.addAndGet(active);
    }

    public void pickup() {
        this.pickups.incrementAndGet();
    }

    public void place() {
        this.places.incrementAndGet();
    }

    public void scan() {
        this.scans.incrementAndGet();
    }

    public void cooldown() {
        this.cooldowns.incrementAndGet();
    }

    public void pathFind() {
        this.pathFinds.incrementAndGet();
    }

    public void updatePos(BlockPos pos) {
        this.lastPos.set(pos);
    }

    public int activeTicks() {
        return this.activeTicks.get();
    }

    public int pickups() {
        return this.pickups.get();
    }

    public int places() {
        return this.places.get();
    }

    public int scans() {
        return this.scans.get();
    }

    public int cooldowns() {
        return this.cooldowns.get();
    }

    public int pathFinds() {
        return this.pathFinds.get();
    }

    public BlockPos lastPos() {
        return this.lastPos.get();
    }

    public void reset() {
        this.activeTicks.set(0);
        this.pickups.set(0);
        this.places.set(0);
        this.scans.set(0);
        this.cooldowns.set(0);
        this.pathFinds.set(0);
    }

    public long totals() {
        return this.pickups.get() + this.places.get();
    }
}
