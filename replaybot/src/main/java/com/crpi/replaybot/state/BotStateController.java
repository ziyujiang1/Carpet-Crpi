package com.crpi.replaybot.state;

import com.crpi.fakeplayer.fakeplayer.FakePlayerAdapter;
import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameType;

/**
 * Fake player state control: godmode / gamemode / reset — everything routed
 * through FakePlayerControl (setGameMode) and the public handle surface.
 */
public final class BotStateController {
    private static final Map<String, Boolean> GODMODE = new HashMap<>();

    private BotStateController() {
    }

    public static boolean god(MinecraftServer server, String botName, boolean on) {
        FakePlayerHandle handle = FakePlayerAdapter.resolve(server, botName);
        if (handle == null) {
            return false;
        }
        handle.player().setInvulnerable(on);
        GODMODE.put(botName, on);
        return true;
    }

    public static boolean isGod(String botName) {
        return GODMODE.getOrDefault(botName, false);
    }

    public static boolean gamemode(MinecraftServer server, String botName, String mode) {
        FakePlayerHandle handle = FakePlayerAdapter.resolve(server, botName);
        if (handle == null) {
            return false;
        }
        GameType gameMode = parse(mode);
        if (gameMode == null) {
            return false;
        }
        handle.control().setGameMode(gameMode);
        return true;
    }

    public static boolean reset(MinecraftServer server, String botName) {
        FakePlayerHandle handle = FakePlayerAdapter.resolve(server, botName);
        if (handle == null) {
            return false;
        }
        handle.player().setInvulnerable(false);
        GODMODE.remove(botName);
        handle.control().setGameMode(GameType.SURVIVAL);
        handle.control().setHealth(handle.player().getMaxHealth());
        handle.control().setFoodLevel(20);
        handle.player().setDeltaMovement(0, 0, 0);
        return true;
    }

    public static GameType parse(String mode) {
        return switch (mode.toLowerCase(java.util.Locale.ROOT)) {
            case "survival", "0" -> GameType.SURVIVAL;
            case "creative", "1" -> GameType.CREATIVE;
            case "adventure", "2" -> GameType.ADVENTURE;
            case "spectator", "3" -> GameType.SPECTATOR;
            default -> null;
        };
    }

    public static void shutdown() {
        GODMODE.clear();
    }
}
