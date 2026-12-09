package com.crpi.carpet.recorder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Event-driven triggers: binds events to recordings. When the event fires,
 * the bot's current playback is interrupted and the bound recording plays
 * once.
 *
 * Supported events:
 *   onEntityHurt           any living entity hurt within 10 blocks
 *   onDamaged              the bot itself is hurt
 *   onHealthBelow:<v>      bot health drops below <v>
 *   onPlayerNear:<v>       a player gets within <v> blocks
 *   onMobNear:<v>          a hostile mob gets within <v> blocks
 *   onInterval:<ticks>     fires every <ticks>
 */
public final class TriggerSystem {
    public record Trigger(String event, String recording) {
    }

    private static final Map<String, List<Trigger>> triggers = new HashMap<>();
    private static final Map<String, Long> lastIntervalFire = new HashMap<>();
    private static final Map<String, Long> lastFire = new HashMap<>();
    private static final long FIRE_COOLDOWN_MS = 5000; // 100 ticks

    private TriggerSystem() {
    }

    public static boolean addTrigger(String botName, String event, String recording) {
        if (!validEvent(event)) {
            return false;
        }
        triggers.computeIfAbsent(botName, k -> new ArrayList<>()).add(new Trigger(event, recording));
        return true;
    }

    public static List<Trigger> listTriggers(String botName) {
        return triggers.getOrDefault(botName, List.of());
    }

    public static boolean removeTrigger(String botName, int index) {
        List<Trigger> list = triggers.get(botName);
        if (list == null || index < 0 || index >= list.size()) {
            return false;
        }
        list.remove(index);
        return true;
    }

    public static void clearTriggers(String botName) {
        triggers.remove(botName);
        lastIntervalFire.remove(botName);
    }

    public static void shutdown() {
        triggers.clear();
        lastIntervalFire.clear();
        lastFire.clear();
    }

    public static boolean validEvent(String event) {
        if (event == null || event.isEmpty()) {
            return false;
        }
        String base = event.contains(":") ? event.substring(0, event.indexOf(':')) : event;
        return base.equals("onEntityHurt") || base.equals("onDamaged") || base.equals("onHealthBelow")
            || base.equals("onPlayerNear") || base.equals("onMobNear") || base.equals("onInterval");
    }

    /** Called when any living entity takes damage. */
    public static void onEntityHurt(Entity entity, net.minecraft.world.damagesource.DamageSource source) {
        if (triggers.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Map.Entry<String, List<Trigger>> entry : triggers.entrySet()) {
            ActionReplayer replayer = RecordingManager.getReplay(entry.getKey());
            if (replayer == null || !replayer.bot().isAlive()) {
                continue;
            }
            double dist = replayer.bot().distanceToSqr(entity);
            for (Trigger trigger : entry.getValue()) {
                boolean fire = false;
                if (trigger.event().equals("onEntityHurt")) {
                    fire = entity != replayer.bot() && dist < 100.0;
                } else if (trigger.event().equals("onDamaged")) {
                    fire = entity == replayer.bot();
                }
                if (fire && cooldownOk(entry.getKey(), trigger.event(), now)) {
                    fireTrigger(entry.getKey(), replayer, trigger);
                    break;
                }
            }
        }
    }

    private static boolean cooldownOk(String botName, String event, long now) {
        String key = botName + "|" + event;
        Long last = lastFire.get(key);
        if (last != null && now - last < FIRE_COOLDOWN_MS) {
            return false;
        }
        lastFire.put(key, now);
        return true;
    }

    /** Per-tick checks for interval/health/proximity triggers (throttled). */
    public static void tick(MinecraftServer server, long serverTick) {
        if (triggers.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Map.Entry<String, List<Trigger>> entry : triggers.entrySet()) {
            ActionReplayer replayer = RecordingManager.getReplay(entry.getKey());
            if (replayer == null || !replayer.bot().isAlive()) {
                continue;
            }
            for (Trigger trigger : entry.getValue()) {
                if (tryFire(server, replayer, trigger, serverTick, now)) {
                    break;
                }
            }
        }
    }

    private static boolean tryFire(MinecraftServer server, ActionReplayer replayer, Trigger trigger, long serverTick, long now) {
        String event = trigger.event();
        String base = event.contains(":") ? event.substring(0, event.indexOf(':')) : event;
        int arg = 0;
        if (event.contains(":")) {
            try {
                arg = Integer.parseInt(event.substring(event.indexOf(':') + 1));
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        switch (base) {
            case "onInterval" -> {
                if (arg <= 0) {
                    return false;
                }
                long last = lastIntervalFire.getOrDefault(replayer.botName(), 0L);
                if (serverTick - last >= arg) {
                    lastIntervalFire.put(replayer.botName(), serverTick);
                    fireTrigger(replayer.botName(), replayer, trigger);
                    return true;
                }
                return false;
            }
            case "onHealthBelow" -> {
                if (replayer.bot().getHealth() < arg && cooldownOk(replayer.botName(), trigger.event(), now)) {
                    fireTrigger(replayer.botName(), replayer, trigger);
                    return true;
                }
                return false;
            }
            case "onPlayerNear" -> {
                return checkProximity(server, replayer, trigger, arg, false, serverTick, now);
            }
            case "onMobNear" -> {
                return checkProximity(server, replayer, trigger, arg, true, serverTick, now);
            }
            default -> {
                return false;
            }
        }
    }

    private static boolean checkProximity(MinecraftServer server, ActionReplayer replayer, Trigger trigger, int range, boolean mobsOnly, long serverTick, long now) {
        if (serverTick % 10 != 0) {
            return false;
        }
        double rangeSq = (double) range * range;
        ServerPlayer bot = replayer.bot();
        for (net.minecraft.server.level.ServerLevel world : server.getWorlds()) {
            for (Entity entity : world.getEntitiesByType(net.minecraft.util.TypeFilter.instanceOf(Entity.class), e -> true)) {
                if (entity == bot || !entity.isAlive()) {
                    continue;
                }
                if (mobsOnly && !(entity instanceof Monster)) {
                    continue;
                }
                if (entity instanceof ServerPlayer && mobsOnly) {
                    continue;
                }
                if (bot.distanceToSqr(entity) < rangeSq && cooldownOk(replayer.botName(), trigger.event(), now)) {
                    fireTrigger(replayer.botName(), replayer, trigger);
                    return true;
                }
            }
        }
        return false;
    }

    private static void fireTrigger(String botName, ActionReplayer replayer, Trigger trigger) {
        Recording recording = RecordingManager.load(trigger.recording());
        if (recording != null && !recording.frames.isEmpty()) {
            replayer.playOnce(recording);
        }
    }
}
