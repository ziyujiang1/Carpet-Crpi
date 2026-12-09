package com.crpi.replaybot.engine;

import com.crpi.fakeplayer.fakeplayer.FakePlayerAdapter;
import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import com.crpi.replaybot.executor.FakePlayerReplayActor;
import com.crpi.replaybot.executor.ReplayActor;
import com.crpi.replaybot.record.RecordingSessions;
import com.crpi.replaybot.record.ReplayTimeline;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Drives all replay engines every server tick and owns the engine registry
 * (one per bot). Lookup is case-insensitive (fake players keep their case).
 */
public final class ReplayScheduler {
    private static final Logger LOGGER = LoggerFactory.getLogger("crpi-carpet");
    private static final Map<String, ReplayEngine> ENGINES = new HashMap<>();
    private static int maxConcurrentReplays = 5;

    private ReplayScheduler() {
    }

    public static void configure(int max) {
        maxConcurrentReplays = Math.max(1, max);
    }

    public static ReplayEngine play(MinecraftServer server, String botName, String recordingName) {
        ReplayEngine existing = get(botName);
        if (existing != null) {
            com.crpi.replaybot.queue.ReplayQueue.onReplayStopped(existing.botName());
            existing.stop();
            ENGINES.remove(existing.botName());
        }
        if (ENGINES.size() >= maxConcurrentReplays) {
            return null;
        }
        FakePlayerHandle handle = FakePlayerAdapter.resolve(server, botName);
        if (handle == null) {
            return null;
        }
        ReplayTimeline timeline = RecordingSessions.load(recordingName);
        if (timeline == null || timeline.isEmpty()) {
            return null;
        }
        ReplayActor actor = new FakePlayerReplayActor(handle);
        ReplayEngine engine = new ReplayEngine(actor, botName, timeline);
        ENGINES.put(botName, engine);
        engine.play();
        return engine;
    }

    public static ReplayEngine get(String botName) {
        ReplayEngine direct = ENGINES.get(botName);
        if (direct != null) {
            return direct;
        }
        for (Map.Entry<String, ReplayEngine> entry : ENGINES.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(botName)) {
                return entry.getValue();
            }
        }
        return null;
    }

    public static boolean stop(String botName) {
        ReplayEngine engine = get(botName);
        if (engine == null) {
            return false;
        }
        com.crpi.replaybot.queue.ReplayQueue.onReplayStopped(engine.botName());
        engine.stop();
        ENGINES.remove(engine.botName());
        return true;
    }

    public static List<String> listEngines() {
        List<String> names = new ArrayList<>(ENGINES.keySet());
        names.sort(String::compareToIgnoreCase);
        return names;
    }

    /** Called when a non-looping playback finishes naturally (queue advance). */
    public static void onFinished(String botName) {
        com.crpi.replaybot.queue.ReplayQueue.onReplayFinished(botName);
    }

    public static void tick(MinecraftServer server) {
        // Recording frames are sampled exclusively by ServerPlayerRecorderMixin
        // at the tail of each player tick. Sampling here as well would record
        // duplicate MOVE frames and advance the replay clock twice per tick.
        Iterator<Map.Entry<String, ReplayEngine>> it = ENGINES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, ReplayEngine> entry = it.next();
            ReplayEngine engine = entry.getValue();
            if (!engine.actor().handle().isOnline()) {
                com.crpi.replaybot.queue.ReplayQueue.onReplayStopped(engine.botName());
                engine.stop();
                it.remove();
                continue;
            }
            if (engine.status() == ReplayStatus.FINISHED) {
                try {
                    onFinished(engine.botName());
                } catch (RuntimeException exception) {
                    recoverAfterFailure(it, engine, exception, "queue advancement");
                    continue;
                }
                // Queue advancement may switch this same engine to its next
                // recording. Remove it only when no queue entry restarted it.
                if (engine.status() == ReplayStatus.FINISHED) {
                    it.remove();
                }
                continue;
            }
            try {
                engine.tick();
            } catch (RuntimeException exception) {
                recoverAfterFailure(it, engine, exception, "playback tick");
            }
        }
        com.crpi.replaybot.trigger.TriggerSystem.tick(server);
    }

    private static void recoverAfterFailure(
        Iterator<Map.Entry<String, ReplayEngine>> iterator,
        ReplayEngine engine,
        RuntimeException failure,
        String phase
    ) {
        LOGGER.error("[CRPI] replay {} failed bot={}; dropping current queue entry", phase, engine.botName(), failure);
        try {
            engine.stop();
        } catch (RuntimeException stopException) {
            failure.addSuppressed(stopException);
            LOGGER.error("[CRPI] replay cleanup failed bot={}", engine.botName(), stopException);
        }
        try {
            // Keep the engine registered only if the queue successfully
            // switched it to another recording; otherwise release it.
            if (!com.crpi.replaybot.queue.ReplayQueue.onReplayFailed(engine.botName())) {
                iterator.remove();
            }
        } catch (RuntimeException queueException) {
            failure.addSuppressed(queueException);
            LOGGER.error("[CRPI] replay queue recovery failed bot={}", engine.botName(), queueException);
            com.crpi.replaybot.queue.ReplayQueue.onReplayStopped(engine.botName());
            iterator.remove();
        }
    }

    public static void shutdown() {
        for (ReplayEngine engine : ENGINES.values()) {
            engine.stop();
        }
        ENGINES.clear();
        com.crpi.replaybot.trigger.TriggerSystem.shutdown();
        com.crpi.replaybot.queue.ReplayQueue.clearAll();
    }
}
