package com.crpi.replaybot.queue;

import com.crpi.replaybot.engine.ReplayEngine;
import com.crpi.replaybot.engine.ReplayScheduler;
import com.crpi.replaybot.record.RecordingSessions;
import com.crpi.replaybot.record.ReplayTimeline;
import net.minecraft.server.MinecraftServer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Sequential playback queue per bot. The selected entry is tracked separately
 * from pending entries so weighted/random selection and repeat counts apply to
 * the actual active recording rather than accidentally decrementing the head.
 * All calls are expected on the server thread.
 */
public final class ReplayQueue {
    public record Entry(String recording, int times, boolean random, double weight) {
        public Entry {
            if (recording == null || recording.isBlank()) {
                throw new IllegalArgumentException("recording must not be blank");
            }
            if (times < 1) {
                throw new IllegalArgumentException("times must be at least 1");
            }
            if (!Double.isFinite(weight) || weight < 0) {
                throw new IllegalArgumentException("weight must be finite and non-negative");
            }
        }
    }

    private static final Map<String, QueueState> QUEUES = new HashMap<>();
    private static final Random RANDOM = new Random();

    private ReplayQueue() {
    }

    private static final class QueueState {
        private final ArrayDeque<Entry> pending = new ArrayDeque<>();
        private Entry active;
        private int remaining;
    }

    public static boolean add(String botName, String recording, int times, boolean random, double weight) {
        if (botName == null || botName.isBlank() || times < 1
            || !Double.isFinite(weight) || weight < 0 || RecordingSessions.load(recording) == null) {
            return false;
        }
        state(botName).pending.addLast(new Entry(recording, times, random, weight));
        return true;
    }

    /** Returns pending entries, followed by the currently active entry. */
    public static List<Entry> list(String botName) {
        QueueState state = QUEUES.get(key(botName));
        if (state == null) {
            return List.of();
        }
        List<Entry> result = new ArrayList<>(state.pending);
        if (state.active != null) {
            result.add(0, new Entry(state.active.recording(), state.remaining,
                state.active.random(), state.active.weight()));
        }
        return result;
    }

    public static boolean remove(String botName, int index) {
        QueueState state = QUEUES.get(key(botName));
        if (state == null || index < 0) {
            return false;
        }
        if (state.active != null) {
            if (index == 0) {
                state.active = null;
                state.remaining = 0;
                ReplayEngine engine = ReplayScheduler.get(botName);
                if (engine != null) {
                    engine.stop();
                }
                prune(botName, state);
                if (QUEUES.containsKey(key(botName))) {
                    start(botName);
                }
                return true;
            }
            index--;
        }
        if (index >= state.pending.size()) {
            return false;
        }
        List<Entry> entries = new ArrayList<>(state.pending);
        entries.remove(index);
        state.pending.clear();
        state.pending.addAll(entries);
        prune(botName, state);
        return true;
    }

    public static void clear(String botName) {
        QueueState state = QUEUES.remove(key(botName));
        if (state != null && state.active != null) {
            ReplayEngine engine = ReplayScheduler.get(botName);
            if (engine != null) {
                engine.stop();
            }
        }
    }

    public static void clearAll() {
        QUEUES.clear();
    }

    /**
     * Starts a queue from a command context. If the bot has no registered replay
     * engine (for example after a manual stop), create one from the selected
     * recording instead of requiring an unrelated playback to exist first.
     */
    public static boolean start(String botName, MinecraftServer server) {
        if (botName == null || botName.isBlank() || server == null) {
            return false;
        }
        QueueState state = QUEUES.get(key(botName));
        if (state == null || state.active != null || state.pending.isEmpty()) {
            return false;
        }
        if (ReplayScheduler.get(botName) != null) {
            return start(botName);
        }
        Entry selected = pick(state.pending);
        if (selected == null) {
            return false;
        }
        ReplayTimeline timeline = RecordingSessions.load(selected.recording());
        if (timeline == null || timeline.isEmpty()) {
            removePending(state.pending, selected);
            prune(botName, state);
            return start(botName, server);
        }
        ReplayEngine engine = ReplayScheduler.play(server, botName, selected.recording());
        if (engine == null) {
            return false;
        }
        removePending(state.pending, selected);
        state.active = selected;
        state.remaining = selected.times();
        engine.playOnce();
        return true;
    }

    /** Starts the next selected entry; does not restart an already active queue. */
    public static boolean start(String botName) {
        if (botName == null || botName.isBlank()) {
            return false;
        }
        QueueState state = QUEUES.get(key(botName));
        if (state == null || state.active != null || state.pending.isEmpty()) {
            return false;
        }
        ReplayEngine engine = ReplayScheduler.get(botName);
        if (engine == null) {
            return false;
        }
        Entry selected = pick(state.pending);
        if (selected == null) {
            return false;
        }
        ReplayTimeline timeline = RecordingSessions.load(selected.recording());
        if (timeline == null) {
            removePending(state.pending, selected);
            prune(botName, state);
            return start(botName);
        }
        removePending(state.pending, selected);
        state.active = selected;
        state.remaining = selected.times();
        engine.switchTimeline(timeline);
        engine.playOnce();
        return true;
    }

    private static Entry pick(ArrayDeque<Entry> queue) {
        if (queue.isEmpty()) {
            return null;
        }
        List<Entry> entries = new ArrayList<>(queue);
        double totalWeight = entries.stream().mapToDouble(Entry::weight).sum();
        if (totalWeight > 0) {
            double roll = RANDOM.nextDouble() * totalWeight;
            for (Entry entry : entries) {
                if (entry.weight() <= 0) {
                    continue;
                }
                roll -= entry.weight();
                if (roll < 0) {
                    return entry;
                }
            }
        }
        List<Entry> randomEntries = entries.stream().filter(Entry::random).toList();
        if (!randomEntries.isEmpty()) {
            return randomEntries.get(RANDOM.nextInt(randomEntries.size()));
        }
        return entries.get(0);
    }

    private static void removePending(ArrayDeque<Entry> queue, Entry selected) {
        queue.removeFirstOccurrence(selected);
    }


    /** Called when playback is stopped or replaced outside normal queue completion. */
    public static void onReplayStopped(String botName) {
        QueueState state = QUEUES.get(key(botName));
        if (state == null) {
            return;
        }
        state.active = null;
        state.remaining = 0;
        prune(botName, state);
    }

    /**
     * Drops the failed active entry and advances to the next pending entry.
     * Returns true when another entry was successfully started.
     */
    public static boolean onReplayFailed(String botName) {
        QueueState state = QUEUES.get(key(botName));
        if (state == null) {
            return false;
        }
        state.active = null;
        state.remaining = 0;
        prune(botName, state);
        return start(botName);
    }

    /** Called only when the active non-looping playback finishes naturally. */
    public static void onReplayFinished(String botName) {
        QueueState state = QUEUES.get(key(botName));
        if (state == null || state.active == null) {
            return;
        }
        if (state.remaining > 1) {
            state.remaining--;
            ReplayEngine engine = ReplayScheduler.get(botName);
            ReplayTimeline timeline = RecordingSessions.load(state.active.recording());
            if (engine != null && timeline != null) {
                engine.switchTimeline(timeline);
                engine.playOnce();
                return;
            }
        }
        state.active = null;
        state.remaining = 0;
        prune(botName, state);
        start(botName);
    }

    private static QueueState state(String botName) {
        return QUEUES.computeIfAbsent(key(botName), ignored -> new QueueState());
    }

    private static String key(String botName) {
        return botName == null ? "" : botName.toLowerCase(java.util.Locale.ROOT);
    }

    private static void prune(String botName, QueueState state) {
        if (state.active == null && state.pending.isEmpty()) {
            QUEUES.remove(key(botName), state);
        }
    }
}
