package com.crpi.replaybot.record;

import com.crpi.fakeplayer.fakeplayer.FakePlayerAdapter;
import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import com.crpi.replaybot.event.ReplayEvent;
import com.crpi.replaybot.format.ReplayFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Recording session hub: start/stop/cancel/status per fake player, per-tick
 * sampling and the recordings folder (world/recordings/). Files are .rec v2.
 * Lookup is done exclusively through CRPI-FakePlayer's FakePlayerAdapter.
 */
public final class RecordingSessions {
    private static final Logger LOGGER = LoggerFactory.getLogger("crpi-carpet");
    private static final Map<UUID, ReplayRecorder> SESSIONS = new HashMap<>();
    private static ExecutorService ioWorker;
    private static Path recordingsDir;
    private static int maxRecordSeconds = 3600;
    private static boolean autoSave = true;
    private static boolean compression = true;

    private RecordingSessions() {
    }

    public static void init(Path worldDir) {
        Path folder = worldDir.resolve("recordings");
        if (!folder.equals(recordingsDir)) {
            recordingsDir = folder;
            try {
                Files.createDirectories(recordingsDir);
            } catch (Exception e) {
                LOGGER.error("[CRPI] recordings dir failed", e);
            }
        }
        if (ioWorker == null || ioWorker.isShutdown()) {
            ioWorker = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "CRPI-Replay-IO");
                t.setDaemon(true);
                return t;
            });
        }
    }

    public static void configure(int maxSeconds, boolean save, boolean compressed) {
        maxRecordSeconds = Math.max(60, maxSeconds);
        autoSave = save;
        compression = compressed;
    }

    public static Path recordingsDir() {
        return recordingsDir;
    }

    // ---- sessions ----

    public static boolean start(MinecraftServer server, String playerName) {
        FakePlayerHandle handle = FakePlayerAdapter.resolve(server, playerName);
        if (handle == null || SESSIONS.containsKey(handle.player().getUUID())) {
            return false;
        }
        // recording and playback are mutually exclusive per bot: an active
        // playback would keep overwriting the recorded positions
        com.crpi.replaybot.engine.ReplayScheduler.stop(playerName);
        SESSIONS.put(handle.player().getUUID(), new ReplayRecorder(handle));
        return true;
    }

    public static boolean isRecording(ServerPlayer player) {
        return SESSIONS.containsKey(player.getUUID());
    }

    public static ReplayRecorder recorderOf(ServerPlayer player) {
        return SESSIONS.get(player.getUUID());
    }

    /** Action events pushed by the passive observer mixins. */
    public static void pushAction(ServerPlayer player, ReplayEvent event) {
        ReplayRecorder recorder = SESSIONS.get(player.getUUID());
        if (recorder != null) {
            recorder.addEvent(event);
        }
    }

    public static void sample(ServerPlayer player) {
        ReplayRecorder recorder = SESSIONS.get(player.getUUID());
        if (recorder != null) {
            recorder.sample();
        }
    }

    public static ReplayTimeline stop(String playerName, boolean save) {
        for (Map.Entry<UUID, ReplayRecorder> entry : new ArrayList<>(SESSIONS.entrySet())) {
            ReplayRecorder recorder = entry.getValue();
            if (!recorder.playerName().equalsIgnoreCase(playerName)) {
                continue;
            }
            SESSIONS.remove(entry.getKey());
            if (recorder.isEmpty()) {
                return new ReplayTimeline("empty", playerName, "survival");
            }
            String name = sanitize(playerName + "_" + System.currentTimeMillis());
            ReplayTimeline timeline = recorder.finish(name);
            if (save) {
                save(timeline);
            }
            return timeline;
        }
        return null;
    }

    public static boolean cancel(String playerName) {
        for (Map.Entry<UUID, ReplayRecorder> entry : new ArrayList<>(SESSIONS.entrySet())) {
            if (entry.getValue().playerName().equalsIgnoreCase(playerName)) {
                SESSIONS.remove(entry.getKey());
                return true;
            }
        }
        return false;
    }

    public static List<String> activeRecordings() {
        List<String> names = new ArrayList<>();
        for (ReplayRecorder recorder : SESSIONS.values()) {
            names.add(recorder.playerName() + " (" + recorder.tickIndex() + " ticks)");
        }
        names.sort(Comparator.naturalOrder());
        return names;
    }

    public static int stopAll(boolean save) {
        int count = 0;
        for (ReplayRecorder recorder : new ArrayList<>(SESSIONS.values())) {
            if (!recorder.isEmpty()) {
                ReplayTimeline timeline = recorder.finish(sanitize(recorder.playerName() + "_" + System.currentTimeMillis()));
                if (save) {
                    save(timeline);
                }
                count++;
            }
        }
        SESSIONS.clear();
        return count;
    }

    // ---- files ----

    public static void save(ReplayTimeline timeline) {
        Path file = fileOf(timeline.name);
        Runnable task = () -> ReplayFile.write(timeline, file, compression);
        if (ioWorker == null) {
            task.run();
            return;
        }
        ioWorker.execute(task);
    }

    public static ReplayTimeline load(String name) {
        Path file = fileOf(name);
        if (!Files.exists(file)) {
            return null;
        }
        return ReplayFile.read(file);
    }

    private static Path fileOf(String name) {
        String safe = sanitize(name);
        if (!safe.endsWith(".rec") && !safe.endsWith(".json")) {
            safe = safe + ".rec";
        }
        return recordingsDir.resolve(safe);
    }

    public static List<String> listRecordings() {
        List<String> names = new ArrayList<>();
        if (recordingsDir == null || !Files.isDirectory(recordingsDir)) {
            return names;
        }
        try (var stream = Files.list(recordingsDir)) {
            stream.filter(p -> p.toString().endsWith(".rec") || p.toString().endsWith(".json"))
                .forEach(p -> names.add(p.getFileName().toString()));
        } catch (Exception e) {
            LOGGER.error("[CRPI] list recordings failed", e);
        }
        names.sort(Comparator.naturalOrder());
        return names;
    }

    public static boolean delete(String name) {
        try {
            return Files.deleteIfExists(fileOf(name));
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean rename(String oldName, String newName) {
        Path oldFile = fileOf(oldName);
        if (!Files.exists(oldFile)) {
            return false;
        }
        String safe = sanitize(newName);
        if (!safe.endsWith(".rec")) {
            safe = safe + ".rec";
        }
        try {
            Files.move(oldFile, oldFile.resolveSibling(safe));
            return true;
        } catch (Exception e) {
            LOGGER.error("[CRPI] rename failed", e);
            return false;
        }
    }

    public static long fileSize(String name) {
        try {
            return Files.size(fileOf(name));
        } catch (Exception e) {
            return -1;
        }
    }

    public static String sanitize(String name) {
        return name.replaceAll("[^\\w\\-.]", "_");
    }

    public static void shutdown() {
        SESSIONS.clear();
        if (ioWorker != null) {
            ioWorker.shutdown();
            ioWorker = null;
        }
    }
}
