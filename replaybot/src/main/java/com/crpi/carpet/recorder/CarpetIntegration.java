package com.crpi.carpet.recorder;

import carpet.CarpetServer;
import carpet.api.settings.CarpetRule;
import carpet.patches.EntityPlayerMPFake;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Deep integration with Carpet's fake player system: checks Carpet rules and
 * counts fake players. Everything goes through Carpet-generated bots only.
 */
public final class CarpetIntegration {
    private CarpetIntegration() {
    }

    /** Returns the Carpet rule value as string, or null if the rule does not exist. */
    private static String ruleValue(String ruleName) {
        if (CarpetServer.settingsManager == null) {
            return null;
        }
        CarpetRule<?> rule = CarpetServer.settingsManager.getCarpetRule(ruleName);
        return rule == null ? null : String.valueOf(rule.value());
    }

    /** Whether the /player command is available (commandPlayer rule).
     *  Only "false" disables it; "ops" (default) and "true" mean available. */
    public static boolean playerCommandEnabled() {
        String value = ruleValue("commandPlayer");
        if (value == null) {
            return true;
        }
        return !"false".equalsIgnoreCase(value);
    }

    /** Whether fake players tick like real players (fakePlayerTicksLikeRealPlayer rule). */
    public static boolean fakePlayersTickLikeReal() {
        String value = ruleValue("fakePlayerTicksLikeRealPlayer");
        return value != null && Boolean.parseBoolean(value);
    }

    /** Number of currently online fake players. */
    public static int fakePlayerCount(MinecraftServer server) {
        int count = 0;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player instanceof EntityPlayerMPFake) {
                count++;
            }
        }
        return count;
    }

    /** Returns the max fake players limit (maxFakePlayers rule) or -1 if unlimited. */
    public static int maxFakePlayers() {
        String value = ruleValue("maxFakePlayers");
        if (value == null) {
            return -1;
        }
        try {
            int parsed = Integer.parseInt(value);
            return parsed == -1 ? -1 : Math.max(0, parsed);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static boolean canSpawnMoreFakes(MinecraftServer server) {
        int max = maxFakePlayers();
        return max < 0 || fakePlayerCount(server) < max;
    }

    public static boolean isFake(ServerPlayer player) {
        return player instanceof EntityPlayerMPFake;
    }
}
