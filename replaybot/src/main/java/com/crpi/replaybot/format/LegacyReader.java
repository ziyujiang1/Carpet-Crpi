package com.crpi.replaybot.format;

import com.crpi.replaybot.event.ReplayEvent;
import com.crpi.replaybot.event.ReplayEventType;
import com.crpi.replaybot.record.ReplayTimeline;
import com.crpi.carpet.recorder.ActionEvent;
import com.crpi.carpet.recorder.Recording;
import com.crpi.carpet.recorder.RecordingFrame;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.Direction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads old recordings (v1 .rec / legacy .json) and converts them into the
 * v2 timeline model. Frame positions become MOVE events; old ActionEvents
 * map onto their ReplayEventType counterparts.
 */
public final class LegacyReader {
    private static final Logger LOGGER = LoggerFactory.getLogger("crpi-carpet");

    private LegacyReader() {
    }

    public static ReplayTimeline read(Path path) {
        try {
            if (path.toString().endsWith(".json")) {
                String json = Files.readString(path, java.nio.charset.StandardCharsets.UTF_8);
                return convert(Recording.readLegacyJson(json));
            }
            return convert(Recording.readFromNbt(path));
        } catch (Exception e) {
            LOGGER.error("[CRPI] Legacy read failed '{}'", path.getFileName(), e);
            return null;
        }
    }

    public static ReplayTimeline convert(Recording recording) {
        if (recording == null || recording.frames.isEmpty()) {
            return null;
        }
        ReplayTimeline timeline = new ReplayTimeline(recording.name, recording.author, recording.gameMode);
        timeline.created = recording.created;
        for (int tick = 0; tick < recording.frames.size(); tick++) {
            RecordingFrame frame = recording.frames.get(tick);
            CompoundTag move = new CompoundTag();
            move.putDouble("x", frame.x());
            move.putDouble("y", frame.y());
            move.putDouble("z", frame.z());
            move.putFloat("yaw", frame.yaw());
            move.putFloat("pitch", frame.pitch());
            move.putBoolean("sneak", frame.sneak());
            move.putBoolean("sprint", frame.sprint());
            move.putInt("slot", frame.slot());
            timeline.events.add(new ReplayEvent(tick, ReplayEventType.MOVE, move));
            for (ActionEvent action : frame.actions()) {
                ReplayEvent event = convertAction(tick, action);
                if (event != null) {
                    timeline.events.add(event);
                }
            }
        }
        return timeline;
    }

    private static ReplayEvent convertAction(long tick, ActionEvent action) {
        CompoundTag data = new CompoundTag();
        ReplayEventType type = switch (action.type()) {
            case ATTACK -> {
                data.putDouble("ex", action.entityX());
                data.putDouble("ey", action.entityY());
                data.putDouble("ez", action.entityZ());
                yield ReplayEventType.ATTACK;
            }
            case INTERACT_ENTITY -> {
                data.putDouble("ex", action.entityX());
                data.putDouble("ey", action.entityY());
                data.putDouble("ez", action.entityZ());
                yield ReplayEventType.INTERACT_ENTITY;
            }
            case DIG -> {
                putBlock(data, action);
                yield ReplayEventType.DIG;
            }
            case USE -> {
                putBlock(data, action);
                yield ReplayEventType.USE;
            }
            case USE_ITEM -> ReplayEventType.USE_ITEM;
            case GUI_CLICK -> {
                data.putInt("s", action.slot());
                data.putInt("b", action.button());
                data.putString("at", action.actionType() == null ? "" : action.actionType().name());
                yield ReplayEventType.GUI_CLICK;
            }
            case USE_RELEASE -> ReplayEventType.USE_RELEASE;
            case CLOSE_GUI -> ReplayEventType.CLOSE_GUI;
            case DROP_ITEM -> ReplayEventType.DROP_ITEM;
            default -> null;
        };
        return type == null ? null : new ReplayEvent(tick, type, data);
    }

    private static void putBlock(CompoundTag data, ActionEvent action) {
        if (action.pos() != null) {
            data.putInt("x", action.pos().getX());
            data.putInt("y", action.pos().getY());
            data.putInt("z", action.pos().getZ());
        }
        if (action.dir() != null && action.dir() != Direction.UP) {
            data.putString("d", action.dir().name());
        }
    }
}
