package com.crpi.fakeplayer.navigation;

import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Per-fake-player NavigationManager registry, ticked every server tick.
 */
public final class NavigationRegistry {
    private static final Map<UUID, NavigationManager> MANAGERS = new ConcurrentHashMap<>();

    private NavigationRegistry() {
    }

    public static NavigationManager of(FakePlayerHandle handle) {
        return MANAGERS.computeIfAbsent(handle.player().getUUID(), id -> new NavigationManager(handle));
    }

    public static void tick(MinecraftServer server) {
        for (Map.Entry<UUID, NavigationManager> entry : MANAGERS.entrySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.isRemoved()) {
                entry.getValue().stop();
                MANAGERS.remove(entry.getKey());
                continue;
            }
            entry.getValue().tick();
        }
    }

    /** Stops navigation but keeps the manager registered for API reuse. */
    public static void cancel(UUID uuid) {
        NavigationManager manager = MANAGERS.get(uuid);
        if (manager != null) {
            manager.stop();
        }
    }

    /** Stops and drops the manager for a departing bot (memory-leak guard). */
    public static void stop(UUID uuid) {
        NavigationManager manager = MANAGERS.remove(uuid);
        if (manager != null) {
            manager.stop();
        }
    }
}
