package com.crpi.carpet.recorder;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A recorded action sequence with metadata, serialized as compressed NBT
 * (.rec files). Legacy .json recordings can still be read.
 */
public final class Recording {
    private static final Logger LOGGER = LoggerFactory.getLogger("crpi-carpet");
    private static final int VERSION = 2;

    public final String name;
    public final String author;
    public final long created;
    public final String gameMode;
    public final List<RecordingFrame> frames;
    public final RecordingMetadata meta;

    public Recording(String name, String author, String gameMode, List<RecordingFrame> frames) {
        this(name, author, System.currentTimeMillis(), gameMode, frames, null);
    }

    public Recording(String name, String author, String gameMode, List<RecordingFrame> frames, RecordingMetadata meta) {
        this(name, author, System.currentTimeMillis(), gameMode, frames, meta);
    }

    Recording(String name, String author, long created, String gameMode, List<RecordingFrame> frames) {
        this(name, author, created, gameMode, frames, null);
    }

    Recording(String name, String author, long created, String gameMode, List<RecordingFrame> frames, RecordingMetadata meta) {
        this.name = name;
        this.author = author;
        this.created = created;
        this.gameMode = gameMode;
        this.frames = frames;
        this.meta = meta;
    }

    // ---- NBT serialization (primary format, .rec) ----

    public CompoundTag toNbt() {
        CompoundTag root = new CompoundTag();
        root.putString("name", this.name);
        root.putString("author", this.author);
        root.putLong("created", this.created);
        root.putString("mode", this.gameMode);
        root.putInt("version", VERSION);
        ListTag frameList = new ListTag();
        for (RecordingFrame f : this.frames) {
            CompoundTag fn = new CompoundTag();
            fn.putDouble("x", f.x());
            fn.putDouble("y", f.y());
            fn.putDouble("z", f.z());
            fn.putFloat("yaw", f.yaw());
            fn.putFloat("pitch", f.pitch());
            fn.putBoolean("sn", f.sneak());
            fn.putBoolean("sp", f.sprint());
            fn.putInt("s", f.slot());
            ListTag actionList = new ListTag();
            for (ActionEvent a : f.actions()) {
                actionList.add(actionToNbt(a));
            }
            fn.put("a", actionList);
            frameList.add(fn);
        }
        root.put("frames", frameList);
        if (this.meta != null) {
            root.put("meta", this.meta.toNbt());
        }
        return root;
    }

    private static CompoundTag actionToNbt(ActionEvent a) {
        CompoundTag an = new CompoundTag();
        an.putString("t", a.type().name());
        if (a.pos() != null) {
            an.putInt("x", a.pos().getX());
            an.putInt("y", a.pos().getY());
            an.putInt("z", a.pos().getZ());
        }
        if (a.dir() != null) {
            an.putString("d", a.dir().name());
        }
        if (a.type() == ActionType.ATTACK || a.type() == ActionType.INTERACT_ENTITY) {
            an.putDouble("ex", a.entityX());
            an.putDouble("ey", a.entityY());
            an.putDouble("ez", a.entityZ());
        }
        if (a.type() == ActionType.GUI_CLICK) {
            an.putInt("s", a.slot());
            an.putInt("b", a.button());
            if (a.actionType() != null) {
                an.putString("at", a.actionType().name());
            }
        }
        return an;
    }

    public void writeToFile(java.nio.file.Path path, boolean compressed) {
        try {
            if (compressed) {
                NbtIo.writeCompressed(toNbt(), path);
            } else {
                NbtIo.write(toNbt(), path);
            }
        } catch (Exception e) {
            LOGGER.error("[CRPI] Failed to write recording '{}'", this.name, e);
        }
    }

    public static Recording readFromNbt(java.nio.file.Path path) {
        try {
            CompoundTag root = NbtIo.readCompressed(path, NbtAccounter.ofUnlimitedBytes());
            return fromNbt(root);
        } catch (Exception e) {
            LOGGER.error("[CRPI] Failed to read recording '{}'", path.getFileName(), e);
            return null;
        }
    }

    public static Recording fromNbt(CompoundTag root) {
        String name = root.getString("name", "recording");
        String author = root.getString("author", "unknown");
        long created = root.getLong("created", 0);
        String mode = root.getString("mode", "survival");
        ListTag frameList = root.getListOrEmpty("frames");
        if (frameList.isEmpty()) {
            return null;
        }
        List<RecordingFrame> frames = new ArrayList<>();
        for (Tag element : frameList) {
            CompoundTag fn = (CompoundTag) element;
            List<ActionEvent> actions = new ArrayList<>();
            ListTag actionList = fn.getListOrEmpty("a");
            for (Tag ae : actionList) {
                ActionEvent action = actionFromNbt((CompoundTag) ae);
                if (action != null) {
                    actions.add(action);
                }
            }
            frames.add(new RecordingFrame(
                fn.getDouble("x", 0), fn.getDouble("y", 0), fn.getDouble("z", 0),
                fn.getFloat("yaw", 0), fn.getFloat("pitch", 0),
                fn.getBoolean("sn", false), fn.getBoolean("sp", false),
                fn.getInt("s", 0),
                actions
            ));
        }
        return new Recording(name, author, created, mode, frames, RecordingMetadata.fromNbt(root.getCompoundOrEmpty("meta")));
    }

    private static ActionEvent actionFromNbt(CompoundTag an) {
        String t = an.getString("t", "");
        ActionType type;
        try {
            type = ActionType.valueOf(t);
        } catch (IllegalArgumentException e) {
            return null;
        }
        switch (type) {
            case ATTACK -> {
                return ActionEvent.entityAction(an.getDouble("ex", 0), an.getDouble("ey", 0), an.getDouble("ez", 0));
            }
            case INTERACT_ENTITY -> {
                return ActionEvent.interactAction(an.getDouble("ex", 0), an.getDouble("ey", 0), an.getDouble("ez", 0));
            }
            case GUI_CLICK -> {
                ClickType slotAction = null;
                String at = an.getString("at", "");
                try {
                    slotAction = ClickType.valueOf(at);
                } catch (IllegalArgumentException ignored) {
                }
                return ActionEvent.guiAction(an.getInt("s", 0), an.getInt("b", 0), slotAction);
            }
            case USE_RELEASE, CLOSE_GUI, DROP_ITEM -> {
                return ActionEvent.simpleAction(type);
            }
            default -> {
                BlockPos pos = new BlockPos(an.getInt("x", 0), an.getInt("y", 0), an.getInt("z", 0));
                Direction dir = parseDir(an.getString("d", ""));
                return ActionEvent.blockAction(type, pos, dir);
            }
        }
    }

    private static Direction parseDir(String name) {
        for (Direction dir : Direction.values()) {
            if (dir.name().equalsIgnoreCase(name)) {
                return dir;
            }
        }
        return Direction.UP;
    }

    // ---- legacy JSON support (old .json files) ----

    public String toLegacyJson() {
        return RecordingJson.toJson(this);
    }

    public static Recording readLegacyJson(String json) {
        return RecordingJson.fromJson(json);
    }
}
