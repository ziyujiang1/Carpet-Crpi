package com.crpi.coppergolem.optimization;

import com.crpi.coppergolem.CrpiReference;

/**
 * Holds the currently active speed multiplier derived from the
 * copperGolemSorterSpeed rule and computes all effective optimization values.
 *
 * multiplier == 0 means vanilla behaviour (all mixin injections bail out).
 * multiplier >= 1 speeds up the golem's sorting pipeline.
 * "auto" dynamically derives the multiplier from the server TPS.
 */
public final class SpeedConfig {
    private static final int MAX_MULTIPLIER = 32;
    private static final int MAX_STACK = 64;

    private static volatile int multiplier = 0;
    private static volatile boolean auto = false;
    private static volatile float lastTps = 20.0F;
    private static volatile float tpsEma = 20.0F;
    private static volatile boolean noPathfinding = false;

    private SpeedConfig() {
    }

    public static boolean noPathfinding() {
        return noPathfinding;
    }

    public static synchronized void setNoPathfinding(boolean enabled) {
        noPathfinding = enabled;
    }

    public static synchronized void set(String value) {
        if ("auto".equals(value)) {
            auto = true;
            multiplier = autoMultiplier(tpsEma);
            return;
        }
        auto = false;
        try {
            int parsed = Integer.parseInt(value);
            multiplier = parsed <= 0 ? 0 : Math.min(parsed, MAX_MULTIPLIER);
        } catch (NumberFormatException e) {
            multiplier = 0;
        }
    }

    public static boolean isEnabled() {
        return multiplier > 0;
    }

    public static boolean isAuto() {
        return auto;
    }

    public static int multiplier() {
        return multiplier;
    }

    /** Re-evaluates the multiplier when in auto mode; called once per second with smoothed TPS. */
    public static synchronized void updateTps(float tps) {
        tpsEma = tpsEma * 0.7F + tps * 0.3F;
        lastTps = tpsEma;
        if (auto) {
            multiplier = autoMultiplier(tpsEma);
        }
    }

    public static float lastTps() {
        return lastTps;
    }

    private static int autoMultiplier(float tps) {
        if (tps >= 19.5F) return 8;
        if (tps >= 19.0F) return 4;
        if (tps >= 18.0F) return 2;
        return 1;
    }

    /** How many ticks a chest interaction (open/examine/close) takes. */
    public static int effectiveInteractionTicks() {
        if (!isEnabled()) return CrpiReference.VANILLA_INTERACTION_TICKS;
        return Math.max(1, (int) Math.ceil(CrpiReference.VANILLA_INTERACTION_TICKS / (double) multiplier));
    }

    /** How many ticks the "give up" cooldown lasts after failing to find a container. */
    public static int effectiveCooldownTicks() {
        if (!isEnabled()) return CrpiReference.VANILLA_COOLDOWN_TICKS;
        return Math.max(1, (int) Math.ceil(CrpiReference.VANILLA_COOLDOWN_TICKS / (double) multiplier));
    }

    /** How many items are taken from a copper chest at once. */
    public static int effectiveMaxStack() {
        if (!isEnabled()) return CrpiReference.VANILLA_MAX_STACK;
        return Math.min(MAX_STACK, Math.max(CrpiReference.VANILLA_MAX_STACK, CrpiReference.VANILLA_MAX_STACK * multiplier));
    }

    /** Minimum ticks between two full container scans while hunting for an input chest. */
    public static int scanThrottleTicks() {
        if (!isEnabled()) return 0;
        return Math.max(1, 10 / multiplier);
    }

    /** Whether the golem may immediately keep placing into the same chest without re-travelling. */
    public static boolean continuousPlacement() {
        return isEnabled();
    }
}
