package com.crpi.carpet.recorder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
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
 * Manages recording sessions, replay sessions and the recordings folder.
 * Files are compressed NBT (.rec); legacy .json recordings are still readable.
 */
public final class RecordingManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("crpi-carpet");
    private static final Map<UUID, ActionRecorder> recorders = new HashMap<>();
    private static final Map<String, ActionReplayer> replays = new HashMap<>();
    private static ExecutorService ioWorker;
    private static Path recordingsDir;

    private RecordingManager() {
    }

    public static void init(Path worldDir) {
        Path folder = worldDir.resolve(RecordingConfig.folder());
        if (!folder.equals(recordingsDir)) {
            recordingsDir = folder;
            try {
                Files.createDirectories(recordingsDir);
            } catch (IOException e) {
                LOGGER.error("[CRPI] Failed to create recordings directory", e);
            }
        }
        if (ioWorker == null || ioWorker.isShutdown()) {
            ioWorker = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "CRPI-Recordings");
                t.setDaemon(true);
                return t;
            });
        }
    }

    public static Path recordingsDir() {
        return recordingsDir;
    }

    // ---- recording sessions ----

    public static boolean startRecording(ServerPlayer player) {
        if (recorders.containsKey(player.getUUID())) {
            return false;
        }
        recorders.put(player.getUUID(), new ActionRecorder(player));
        return true;
    }

    public static boolean isRecording(ServerPlayer player) {
        return recorders.containsKey(player.getUUID());
    }

    public static ActionRecorder recorderOf(ServerPlayer player) {
        return recorders.get(player.getUUID());
    }

    public static int recordingFrames(ServerPlayer player) {
        ActionRecorder recorder = recorders.get(player.getUUID());
        return recorder == null ? 0 : recorder.frameCount();
    }

    public static List<String> activeRecordings() {
        List<String> names = new ArrayList<>();
        for (ActionRecorder recorder : recorders.values()) {
            names.add(recorder.playerName() + " (" + recorder.frameCount() + " ticks)");
        }
        names.sort(Comparator.naturalOrder());
        return names;
    }

    /** Stops recording, optionally saving. Returns the recording or null if no session. */
    public static Recording stopRecording(ServerPlayer player, boolean save) {
        ActionRecorder recorder = recorders.remove(player.getUUID());
        if (recorder == null) {
            return null;
        }
        if (recorder.isEmpty()) {
            return new Recording("empty", player.getGameProfile().name(), "survival", List.of());
        }
        String name = defaultName(player);
        Recording recording = recorder.finish(name);
        if (save) {
            save(recording);
        }
        return recording;
    }

    public static boolean cancelRecording(ServerPlayer player) {
        return recorders.remove(player.getUUID()) != null;
    }

    public static int stopAllRecordings(boolean save) {
        int count = 0;
        for (ActionRecorder recorder : new ArrayList<>(recorders.values())) {
            if (recorder.isEmpty()) {
                recorders.remove(recorder.playerUuid());
                continue;
            }
            String name = defaultName(recorder.player());
            Recording recording = recorder.finish(name);
            if (save) {
                save(recording);
            }
            recorders.remove(recorder.playerUuid());
            count++;
        }
        return count;
    }

    private static String defaultName(ServerPlayer player) {
        return sanitize(player.getGameProfile().name() + "_" + System.currentTimeMillis());
    }

    public static void recordAction(ServerPlayer player, ActionEvent event) {
        ActionRecorder recorder = recorders.get(player.getUUID());
        if (recorder != null) {
            recorder.addAction(event);
        }
    }

    public static void sample(ServerPlayer player) {
        ActionRecorder recorder = recorders.get(player.getUUID());
        if (recorder != null) {
            recorder.sample();
        }
    }

    // ---- files ----

    public static void save(Recording recording) {
        Path file = fileOf(recording.name);
        Runnable task = () -> {
            recording.writeToFile(file, RecordingConfig.compression());
            if (RecordingConfig.metadataAutoExport() && recording.meta != null) {
                try {
                    java.nio.file.Path metaFile = file.resolveSibling(file.getFileName().toString().replaceAll("\\.(rec|json)$", "") + ".meta.json");
                    java.nio.file.Files.writeString(metaFile, recording.meta.toJson(), java.nio.charset.StandardCharsets.UTF_8);
                } catch (java.io.IOException e) {
                    LOGGER.error("[CRPI] Failed to auto-export metadata for '{}'", recording.name, e);
                }
            }
        };
        if (ioWorker == null) {
            task.run();
            return;
        }
        ioWorker.execute(task);
    }

    public static Recording load(String name) {
        Path file = fileOf(name);
        if (!Files.exists(file)) {
            return null;
        }
        if (file.toString().endsWith(".json")) {
            try {
                return Recording.readLegacyJson(Files.readString(file, java.nio.charset.StandardCharsets.UTF_8));
            } catch (IOException e) {
                LOGGER.error("[CRPI] Failed to load legacy recording '{}'", name, e);
                return null;
            }
        }
        return Recording.readFromNbt(file);
    }

    private static Path fileOf(String name) {
        String safe = sanitize(name);
        if (safe.endsWith(".json")) {
            return recordingsDir.resolve(safe);
        }
        if (!safe.endsWith(".rec")) {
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
        } catch (IOException e) {
            LOGGER.error("[CRPI] Failed to list recordings", e);
        }
        names.sort(Comparator.naturalOrder());
        return names;
    }

    public static long fileSize(String name) {
        try {
            return Files.size(fileOf(name));
        } catch (IOException e) {
            return -1;
        }
    }

    public static boolean deleteRecording(String name) {
        try {
            return Files.deleteIfExists(fileOf(name));
        } catch (IOException e) {
            LOGGER.error("[CRPI] Failed to delete recording '{}'", name, e);
            return false;
        }
    }

    public static boolean renameRecording(String oldName, String newName) {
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
        } catch (IOException e) {
            LOGGER.error("[CRPI] Failed to rename recording '{}'", oldName, e);
            return false;
        }
    }

    private static String sanitize(String name) {
        return name.replaceAll("[^\\w\\-.]", "_");
    }

    // ---- replay sessions ----

    public static boolean loadReplay(ServerPlayer bot, String recordingName) {
        if (replays.containsKey(bot.getGameProfile().name())) {
            return false;
        }
        Recording recording = load(recordingName);
        if (recording == null) {
            return false;
        }
        if (replays.size() >= RecordingConfig.maxConcurrentReplays()) {
            return false;
        }
        replays.put(bot.getGameProfile().name(), new ActionReplayer(bot, bot.getGameProfile().name(), recording));
        return true;
    }

    public static ActionReplayer getReplay(String botName) {
        ActionReplayer direct = replays.get(botName);
        if (direct != null) {
            return direct;
        }
        for (Map.Entry<String, ActionReplayer> e : replays.entrySet()) {
            if (e.getKey().equalsIgnoreCase(botName)) {
                return e.getValue();
            }
        }
        return null;
    }

    public static boolean stopReplay(String botName) {
        for (Iterator<Map.Entry<String, ActionReplayer>> it = replays.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, ActionReplayer> e = it.next();
            if (e.getKey().equalsIgnoreCase(botName)) {
                it.remove();
                return true;
            }
        }
        return false;
    }

    public static List<String> listReplays() {
        List<String> names = new ArrayList<>(replays.keySet());
        names.sort(Comparator.naturalOrder());
        return names;
    }

    public static void tick(MinecraftServer server) {
        enforceMaxDuration(server);
        if (replays.isEmpty()) {
            return;
        }
        for (ActionReplayer replayer : replays.values()) {
            replayer.tick();
        }
        TriggerSystem.tick(server, server.getTicks());
    }

    /** Auto-stops and saves recordings that exceeded maxRecordDuration. */
    private static void enforceMaxDuration(MinecraftServer server) {
        if (recorders.isEmpty()) {
            return;
        }
        int maxFrames = RecordingConfig.maxRecordDuration() * 20;
        recorders.entrySet().removeIf(entry -> {
            ActionRecorder recorder = entry.getValue();
            if (recorder.frameCount() < maxFrames) {
                return false;
            }
            Recording recording = recorder.finish(defaultName(recorder.player()));
            if (RecordingConfig.autoSave()) {
                save(recording);
            }
            String message = "\u00a77[CRPI] \u00a7f" + recorder.playerName()
                + "\u00a77 录制已达最大时长，已自动停止" + (RecordingConfig.autoSave() ? "并保存" : "") + "\u00a7r";
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
                player.sendMessage(net.minecraft.network.chat.Component.literal(message), false);
            }
            return true;
        });
    }

    // ---- playback queue (sequential segments, nested loops via times) ----

    public record QueueEntry(String recording, int times) {
    }

    private static final Map<String, java.util.ArrayDeque<QueueEntry>> queues = new HashMap<>();

    public static boolean queueAdd(String botName, String recording, int times) {
        if (times < 1) {
            return false;
        }
        if (RecordingManager.load(recording) == null) {
            return false;
        }
        queues.computeIfAbsent(botName, k -> new java.util.ArrayDeque<>()).addLast(new QueueEntry(recording, times));
        return true;
    }

    public static List<QueueEntry> queueList(String botName) {
        java.util.ArrayDeque<QueueEntry> queue = queues.get(botName);
        return queue == null ? List.of() : new ArrayList<>(queue);
    }

    public static boolean queueRemove(String botName, int index) {
        java.util.ArrayDeque<QueueEntry> queue = queues.get(botName);
        if (queue == null || index < 0 || index >= queue.size()) {
            return false;
        }
        List<QueueEntry> list = new ArrayList<>(queue);
        list.remove(index);
        queues.put(botName, new java.util.ArrayDeque<>(list));
        return true;
    }

    public static void queueClear(String botName) {
        queues.remove(botName);
    }

    /** Starts executing the queue: loads the first entry and plays it once. */
    public static boolean queueStart(String botName) {
        ActionReplayer replayer = replays.get(botName);
        java.util.ArrayDeque<QueueEntry> queue = queues.get(botName);
        if (replayer == null || queue == null || queue.isEmpty()) {
            return false;
        }
        QueueEntry first = queue.peekFirst();
        Recording recording = load(first.recording());
        if (recording == null) {
            return false;
        }
        replayer.playOnce(recording);
        return true;
    }

    /** Called when a non-looping playback finishes naturally. */
    public static void onReplayFinished(String botName) {
        ActionReplayer replayer = replays.get(botName);
        if (replayer == null) {
            return;
        }
        java.util.ArrayDeque<QueueEntry> queue = queues.get(botName);
        if (queue == null || queue.isEmpty()) {
            return;
        }
        QueueEntry current = queue.peekFirst();
        if (current.times() > 1) {
            // nested loop: replace the head with (times - 1) and replay the same segment
            queue.pollFirst();
            queue.addFirst(new QueueEntry(current.recording(), current.times() - 1));
            Recording recording = load(current.recording());
            if (recording != null) {
                replayer.playOnce(recording);
            }
            return;
        }
        queue.pollFirst();
        if (queue.isEmpty()) {
            return;
        }
        QueueEntry next = queue.peekFirst();
        Recording recording = load(next.recording());
        if (recording != null) {
            replayer.playOnce(recording);
        }
    }

    public static void shutdown() {
        recorders.clear();
        for (ActionReplayer replayer : replays.values()) {
            replayer.stop();
        }
        replays.clear();
        queues.clear();
        TriggerSystem.shutdown();
        BotStateManager.shutdown();
        if (ioWorker != null) {
            ioWorker.shutdown();
            ioWorker = null;
        }
    }
}
