package com.crpi.carpet.optimization;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * Per-golem throttling, item-to-chest placement cache and target validation cache.
 *
 * throttle: while a golem hunts for an input chest with empty hands, full
 * container scans are rate-limited so a big sorting setup does not get scanned
 * on every single tick.
 *
 * placement cache: when a golem successfully places an item into a chest, the
 * (item -> chest) mapping is remembered. The next time it picks up the same
 * item it goes straight to that chest instead of scanning everything again.
 *
 * target validation cache: `canNavigateTo` runs a pathfind plus a six-sided
 * raycast every tick; a confirmed-reachable target is cached for a short
 * window so the per-tick cost drops to a map lookup.
 */
public final class ScanCache {
    private static final int CACHE_LIMIT_PER_GOLEM = 32;

    private static final Map<UUID, Long> lastScanTick = new HashMap<>();
    private static final Map<UUID, Map<ItemStack, BlockPos>> placementCache = new HashMap<>();
    private static final Map<UUID, TargetValidation> targetValidationCache = new HashMap<>();

    private static long scans = 0;
    private static long throttled = 0;
    private static long hits = 0;
    private static long misses = 0;
    private static long pathCacheHits = 0;

    private ScanCache() {
    }

    public record TargetValidation(BlockPos pos, BlockPos entityPos, boolean valid, long tick) {
    }

    public record PendingPlacement(ItemStack stack, int count, BlockPos pos) {
    }

    public static boolean shouldThrottle(Level world, UUID uuid) {
        int interval = SpeedConfig.scanThrottleTicks();
        if (interval <= 1) {
            return false;
        }
        long now = world.getGameTime();
        Long last = lastScanTick.get(uuid);
        if (last == null) {
            lastScanTick.put(uuid, now);
            return false;
        }
        if (now - last < interval) {
            throttled++;
            return true;
        }
        lastScanTick.put(uuid, now);
        return false;
    }

    public static void remember(UUID uuid, ItemStack stack, BlockPos pos) {
        if (stack.isEmpty() || pos == null) {
            return;
        }
        Map<ItemStack, BlockPos> map = placementCache.computeIfAbsent(uuid, k -> new HashMap<>());
        if (map.size() >= CACHE_LIMIT_PER_GOLEM) {
            map.clear();
        }
        map.put(stack.copyWithCount(1), pos.immutable());
    }

    public static BlockPos lookup(UUID uuid, ItemStack stack) {
        Map<ItemStack, BlockPos> map = placementCache.get(uuid);
        if (map == null) {
            misses++;
            return null;
        }
        BlockPos pos = map.get(stack.copyWithCount(1));
        if (pos != null) {
            hits++;
        } else {
            misses++;
        }
        return pos;
    }

    public static void invalidate(UUID uuid, ItemStack stack) {
        Map<ItemStack, BlockPos> map = placementCache.get(uuid);
        if (map != null && !stack.isEmpty()) {
            map.remove(stack.copyWithCount(1));
            if (map.isEmpty()) placementCache.remove(uuid);
        }
    }

    public static TargetValidation getTargetValidation(UUID uuid) {
        return targetValidationCache.get(uuid);
    }

    public static void putTargetValidation(UUID uuid, BlockPos pos, BlockPos entityPos, boolean valid, long tick) {
        targetValidationCache.put(uuid, new TargetValidation(pos.immutable(), entityPos.immutable(), valid, tick));
    }

    public static void notePathCacheHit() {
        pathCacheHits++;
    }

    public static long scans() {
        return scans;
    }

    public static long throttledScans() {
        return throttled;
    }

    public static long cacheHits() {
        return hits;
    }

    public static long cacheMisses() {
        return misses;
    }

    public static long pathCacheHits() {
        return pathCacheHits;
    }

    public static void reset() {
        lastScanTick.clear();
        placementCache.clear();
        targetValidationCache.clear();
        scans = 0;
        throttled = 0;
        hits = 0;
        misses = 0;
        pathCacheHits = 0;
    }
}
