package com.crpi.fakeplayer.control;

import com.crpi.fakeplayer.fakeplayer.FakePlayerRegistry;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Drives every {@link FakePlayerControl} task once per server tick.
 */
public final class ControlManager {
    private static final Map<UUID, FakePlayerControl> CONTROLS = new ConcurrentHashMap<>();

    private ControlManager() {
    }

    public static FakePlayerControl of(com.crpi.fakeplayer.fakeplayer.FakePlayerHandle handle) {
        return CONTROLS.computeIfAbsent(handle.player().getUUID(), id -> new FakePlayerControl(handle));
    }

    public static void tick(MinecraftServer server) {
        long tick = server.getTicks();
        for (Map.Entry<UUID, FakePlayerControl> entry : CONTROLS.entrySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.isRemoved()) {
                entry.getValue().clearTask();
                CONTROLS.remove(entry.getKey());
                continue;
            }
            entry.getValue().tickTask(tick);
        }
    }

    /** Cancels the current task but keeps the manager registered for reuse. */
    public static void cancel(UUID uuid) {
        FakePlayerControl control = CONTROLS.get(uuid);
        if (control != null) {
            control.clearTask();
        }
    }

    /** Releases all state when the fake player is removed. */
    public static void release(UUID uuid) {
        FakePlayerControl control = CONTROLS.remove(uuid);
        if (control != null) {
            control.clearTask();
        }
    }
}
