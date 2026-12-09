package com.crpi.replaybot.event;

import net.minecraft.nbt.CompoundTag;

/**
 * One recorded event on the timeline: the tick it happened, its type and a
 * free-form NBT payload. Deliberately NOT a concrete action class — the
 * executor parses the payload into a {@code ReplayAction} at playback time.
 */
public final class ReplayEvent {
    private final long tick;
    private final ReplayEventType type;
    private final CompoundTag data;

    public ReplayEvent(long tick, ReplayEventType type, CompoundTag data) {
        this.tick = Math.max(0L, tick);
        this.type = type;
        this.data = data == null ? new CompoundTag() : data;
    }

    public long tick() {
        return this.tick;
    }

    public ReplayEventType type() {
        return this.type;
    }

    public CompoundTag data() {
        return this.data;
    }

    public static ReplayEvent fromNbt(CompoundTag tag) {
        long tick = tag.getLong("t", 0);
        ReplayEventType type = ReplayEventType.parse(tag.getString("ty", ""));
        if (type == null) {
            return null;
        }
        return new ReplayEvent(tick, type, tag.getCompoundOrEmpty("data"));
    }

    public CompoundTag toNbt() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("t", this.tick);
        tag.putString("ty", this.type.name());
        tag.put("data", this.data);
        return tag;
    }

    @Override
    public String toString() {
        return "ReplayEvent{tick=" + this.tick + ", type=" + this.type + "}";
    }
}
