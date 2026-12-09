package com.crpi.replaybot.format;

import com.crpi.replaybot.event.ReplayEvent;
import com.crpi.replaybot.record.ReplayTimeline;
import java.nio.file.Path;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * .rec v2 persistence: header / events / compatibility block. Old v1 files
 * are handed to {@link LegacyReader} first.
 */
public final class ReplayFile {
    private static final Logger LOGGER = LoggerFactory.getLogger("crpi-carpet");
    public static final String FORMAT = "crpi-replay-v2";
    public static final int VERSION = 2;

    private ReplayFile() {
    }

    public static CompoundTag toNbt(ReplayTimeline timeline) {
        CompoundTag root = new CompoundTag();
        CompoundTag header = new CompoundTag();
        header.putString("format", FORMAT);
        header.putInt("version", VERSION);
        header.putLong("created", timeline.created);
        header.putString("author", timeline.author == null ? "unknown" : timeline.author);
        header.putString("botName", timeline.name);
        header.putString("gameMode", timeline.gameMode == null ? "survival" : timeline.gameMode);
        header.putLong("durationTicks", timeline.durationTicks());
        header.putInt("eventCount", timeline.size());
        root.put("header", header);

        ListTag events = new ListTag();
        for (ReplayEvent event : timeline.events) {
            events.add(event.toNbt());
        }
        root.put("events", events);

        CompoundTag compat = new CompoundTag();
        compat.putString("source", "crpi-replaybot");
        compat.putString("sourceVersion", "0.2.0+26.3");
        compat.putString("fakePlayer", "0.3.1+26.3");
        root.put("compatibility", compat);
        return root;
    }

    public static ReplayTimeline fromNbt(CompoundTag root) {
        CompoundTag header = root.getCompoundOrEmpty("header");
        if (!FORMAT.equals(header.getString("format", ""))) {
            return null;
        }
        ReplayTimeline timeline = new ReplayTimeline(
            header.getString("botName", "recording"),
            header.getString("author", "unknown"),
            header.getString("gameMode", "survival")
        );
        timeline.created = header.getLong("created", System.currentTimeMillis());
        ListTag eventList = root.getListOrEmpty("events");
        for (Tag element : eventList) {
            ReplayEvent event = ReplayEvent.fromNbt((CompoundTag) element);
            if (event != null) {
                timeline.events.add(event);
            }
        }
        return timeline;
    }

    public static boolean write(ReplayTimeline timeline, Path path, boolean compressed) {
        try {
            if (compressed) {
                NbtIo.writeCompressed(toNbt(timeline), path);
            } else {
                NbtIo.write(toNbt(timeline), path);
            }
            return true;
        } catch (Exception e) {
            LOGGER.error("[CRPI] Failed to write replay '{}'", timeline.name, e);
            return false;
        }
    }

    public static ReplayTimeline read(Path path) {
        try {
            CompoundTag root = NbtIo.readCompressed(path, NbtAccounter.ofUnlimitedBytes());
            ReplayTimeline timeline = fromNbt(root);
            if (timeline != null) {
                return timeline;
            }
            // v1 or legacy format
            return LegacyReader.read(path);
        } catch (Exception e) {
            LOGGER.error("[CRPI] Failed to read replay '{}'", path.getFileName(), e);
            return LegacyReader.read(path);
        }
    }
}
