package com.crpi.coppergolem.optimization;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

/**
 * Global profiler: tracks per-golem metrics, samples server TPS and feeds the
 * auto mode of the copperGolemSorterSpeed rule.
 *
 * Metric collection is gated by {@link #setEnabled(boolean)} (rule
 * copperGolemProfiler or /crpi profile on|off); when disabled the record
 * methods are cheap volatile reads. TPS sampling always runs because the
 * "auto" speed mode depends on it.
 */
public final class GolemProfiler {
    private static final Map<UUID, GolemStats> stats = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> firstSeenTick = new ConcurrentHashMap<>();
    private static long serverTicks = 0;
    private static float currentTps = 20.0F;
    private static long lastTpsSampleNanos = 0L;
    private static volatile boolean enabled = false;

    private GolemProfiler() {
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static GolemStats getOrCreate(UUID uuid) {
        return stats.computeIfAbsent(uuid, k -> {
            firstSeenTick.put(k, serverTicks);
            return new GolemStats();
        });
    }

    @Nullable
    public static GolemStats get(UUID uuid) {
        return stats.get(uuid);
    }

    public static void recordPickup(Entity entity) {
        if (!enabled) {
            return;
        }
        getOrCreate(entity.getUUID()).pickup();
    }

    public static void recordPlace(Entity entity) {
        if (!enabled) {
            return;
        }
        getOrCreate(entity.getUUID()).place();
    }

    public static void recordScan(Entity entity) {
        if (!enabled) {
            return;
        }
        getOrCreate(entity.getUUID()).scan();
    }

    public static void recordCooldown(Entity entity) {
        if (!enabled) {
            return;
        }
        getOrCreate(entity.getUUID()).cooldown();
    }

    public static void recordPathFind(Entity entity) {
        if (!enabled) {
            return;
        }
        getOrCreate(entity.getUUID()).pathFind();
    }

    public static void tick(Entity entity) {
        if (!enabled) {
            return;
        }
        GolemStats golemStats = getOrCreate(entity.getUUID());
        golemStats.tick(1);
        golemStats.updatePos(entity.blockPosition());
    }

    /** Runs every server tick; TPS sampling always active (auto mode depends on it). */
    public static void tick(MinecraftServer server) {
        serverTicks++;
        if (serverTicks % 20 == 0) {
            long now = System.nanoTime();
            if (lastTpsSampleNanos != 0L) {
                long elapsedNanos = now - lastTpsSampleNanos;
                // onTick() runs once per server tick. Measure the elapsed wall time
                // for this 20-tick window instead of calling the removed legacy API.
                currentTps = elapsedNanos > 0L
                        ? Math.min(20.0F, 20_000_000_000.0F / elapsedNanos)
                        : 20.0F;
                SpeedConfig.updateTps(currentTps);
            }
            lastTpsSampleNanos = now;
        }
    }

    public static Map<UUID, GolemStats> stats() {
        return stats;
    }

    public static long serverTicks() {
        return serverTicks;
    }

    public static long uptimeTicks(UUID uuid) {
        Long first = firstSeenTick.get(uuid);
        return first == null ? 0 : Math.max(1, serverTicks - first);
    }

    public static float currentTps() {
        return currentTps;
    }

    public static void reset() {
        stats.clear();
        firstSeenTick.clear();
        serverTicks = 0;
        currentTps = 20.0F;
        lastTpsSampleNanos = 0L;
        SpeedConfig.updateTps(20.0F);
        ScanCache.reset();
    }

    public static void resetStats() {
        stats.clear();
        firstSeenTick.clear();
        ScanCache.reset();
    }
}
