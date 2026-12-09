package com.crpi.replaybot.trigger;

import com.crpi.replaybot.engine.ReplayEngine;
import com.crpi.replaybot.engine.ReplayScheduler;
import com.crpi.replaybot.record.RecordingSessions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Event-driven triggers bound to a bot: when the event fires, the bot's
 * current playback is interrupted and the bound recording plays once.
 *
 * Events: onPlayerNear:<r> / onMobNear:<r> / onDamaged / onHealthBelow:<v> /
 * onInterval:<ticks>
 */
public final class TriggerSystem {
    public record Trigger(String event, String recording) {
    }

    private static final Map<String, List<Trigger>> TRIGGERS = new HashMap<>();
    private static final Map<String, Long> LAST_INTERVAL = new HashMap<>();
    private static final Map<String, Long> LAST_FIRE = new HashMap<>();
    private static final long FIRE_COOLDOWN_MS = 5000;

    private TriggerSystem() {
    }

    public static boolean add(String botName, String event, String recording) {
        if (!validEvent(event)) {
            return false;
        }
        TRIGGERS.computeIfAbsent(botName, k -> new ArrayList<>()).add(new Trigger(event, recording));
        return true;
    }

    public static List<Trigger> list(String botName) {
        return TRIGGERS.getOrDefault(botName, List.of());
    }

    public static boolean remove(String botName, int index) {
        List<Trigger> list = TRIGGERS.get(botName);
        if (list == null || index < 0 || index >= list.size()) {
            return false;
        }
        list.remove(index);
        return true;
    }

    public static void clear(String botName) {
        TRIGGERS.remove(botName);
        LAST_INTERVAL.remove(botName);
    }

    public static void shutdown() {
        TRIGGERS.clear();
        LAST_INTERVAL.clear();
        LAST_FIRE.clear();
    }

    public static boolean validEvent(String event) {
        if (event == null || event.isEmpty()) {
            return false;
        }
        String base = event.contains(":") ? event.substring(0, event.indexOf(':')) : event;
        return base.equals("onPlayerNear") || base.equals("onMobNear") || base.equals("onDamaged")
            || base.equals("onHealthBelow") || base.equals("onInterval");
    }

    /** Called by the damage observer mixin. */
    public static void onEntityHurt(Entity entity) {
        if (TRIGGERS.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Map.Entry<String, List<Trigger>> entry : TRIGGERS.entrySet()) {
            ReplayEngine engine = ReplayScheduler.get(entry.getKey());
            if (engine == null || !engine.actor().handle().player().isAlive()) {
                continue;
            }
            var bot = engine.actor().handle().player();
            double dist = bot.distanceToSqr(entity);
            for (Trigger trigger : entry.getValue()) {
                boolean fire = false;
                if (trigger.event().equals("onDamaged")) {
                    fire = entity == bot;
                }
                if (fire && cooldownOk(entry.getKey(), trigger.event(), now)) {
                    fireTrigger(entry.getKey(), engine, trigger);
                    break;
                }
            }
        }
    }

    private static boolean cooldownOk(String botName, String event, long now) {
        String key = botName + "|" + event;
        Long last = LAST_FIRE.get(key);
        if (last != null && now - last < FIRE_COOLDOWN_MS) {
            return false;
        }
        LAST_FIRE.put(key, now);
        return true;
    }

    public static void tick(MinecraftServer server) {
        if (TRIGGERS.isEmpty()) {
            return;
        }
        long tick = server.getTicks();
        long now = System.currentTimeMillis();
        for (Map.Entry<String, List<Trigger>> entry : TRIGGERS.entrySet()) {
            ReplayEngine engine = ReplayScheduler.get(entry.getKey());
            if (engine == null || !engine.actor().handle().player().isAlive()) {
                continue;
            }
            for (Trigger trigger : entry.getValue()) {
                if (tryFire(server, engine, trigger, tick, now)) {
                    break;
                }
            }
        }
    }

    private static boolean tryFire(MinecraftServer server, ReplayEngine engine, Trigger trigger, long tick, long now) {
        String event = trigger.event();
        String base = event.contains(":") ? event.substring(0, event.indexOf(':')) : event;
        int arg = 0;
        if (event.contains(":")) {
            try {
                arg = Integer.parseInt(event.substring(event.indexOf(':') + 1));
            } catch (NumberFormatException e) {
                return false;
            }
        }
        switch (base) {
            case "onInterval" -> {
                if (arg <= 0) {
                    return false;
                }
                long last = LAST_INTERVAL.getOrDefault(engine.botName(), 0L);
                if (tick - last >= arg) {
                    LAST_INTERVAL.put(engine.botName(), tick);
                    fireTrigger(engine.botName(), engine, trigger);
                    return true;
                }
                return false;
            }
            case "onHealthBelow" -> {
                if (engine.actor().handle().player().getHealth() < arg
                    && cooldownOk(engine.botName(), event, now)) {
                    fireTrigger(engine.botName(), engine, trigger);
                    return true;
                }
                return false;
            }
            case "onPlayerNear" -> {
                return checkProximity(server, engine, trigger, arg, false, tick, now);
            }
            case "onMobNear" -> {
                return checkProximity(server, engine, trigger, arg, true, tick, now);
            }
            default -> {
                return false;
            }
        }
    }

    private static boolean checkProximity(MinecraftServer server, ReplayEngine engine, Trigger trigger,
                                          int range, boolean mobsOnly, long tick, long now) {
        if (tick % 10 != 0) {
            return false;
        }
        double rangeSq = (double) range * range;
        var bot = engine.actor().handle().player();
        for (var world : server.getWorlds()) {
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
                if (bot.distanceToSqr(entity) < rangeSq
                    && cooldownOk(engine.botName(), trigger.event(), now)) {
                    fireTrigger(engine.botName(), engine, trigger);
                    return true;
                }
            }
        }
        return false;
    }

    private static void fireTrigger(String botName, ReplayEngine engine, Trigger trigger) {
        var timeline = RecordingSessions.load(trigger.recording());
        if (timeline != null && !timeline.isEmpty()) {
            engine.switchTimeline(timeline);
            engine.playOnce();
        }
    }
}
