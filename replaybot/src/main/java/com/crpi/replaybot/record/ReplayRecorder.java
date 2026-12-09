package com.crpi.replaybot.record;

import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import com.crpi.replaybot.event.ReplayEvent;
import com.crpi.replaybot.event.ReplayEventType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;

/**
 * A recording session bound to one fake player. Position/look/state are
 * sampled every tick (no mixin); action events are pushed in by the passive
 * observer mixins (com.crpi.carpet.mixin.*RecorderMixin) via
 * {@link RecordingSessions#pushAction}.
 */
public final class ReplayRecorder {
    private final FakePlayerHandle handle;
    private final List<ReplayEvent> pending = new ArrayList<>();
    private final List<ReplayEvent> events = new ArrayList<>();
    private long tickIndex;

    ReplayRecorder(FakePlayerHandle handle) {
        this.handle = handle;
    }

    public FakePlayerHandle handle() {
        return this.handle;
    }

    public String playerName() {
        return this.handle.name();
    }

    public long tickIndex() {
        return this.tickIndex;
    }

    public int eventCount() {
        return this.events.size() + this.pending.size();
    }

    public boolean isEmpty() {
        return this.events.isEmpty() && this.pending.isEmpty();
    }

    /** Action events come from the observer mixins (passive capture). */
    void addEvent(ReplayEvent event) {
        if (event == null) {
            return;
        }
        // Observer mixins submit events at the instant the packet/action is
        // handled. Replace their placeholder timestamp with this recorder's
        // current server-tick index so actions align with the sampled MOVE
        // frame for the same tick. Copy NBT to prevent later mutation.
        this.pending.add(new ReplayEvent(this.tickIndex, event.type(), event.data().copy()));
    }

    /** Samples one tick: MOVE frame + any pushed action events. */
    public void sample() {
        CompoundTag move = new CompoundTag();
        move.putDouble("x", this.handle.x());
        move.putDouble("y", this.handle.y());
        move.putDouble("z", this.handle.z());
        move.putFloat("yaw", this.handle.yaw());
        move.putFloat("pitch", this.handle.pitch());
        move.putBoolean("sneak", this.handle.player().isShiftKeyDown());
        move.putBoolean("sprint", this.handle.player().isSprinting());
        move.putInt("slot", this.handle.inventory().getSelectedSlot());
        this.events.add(new ReplayEvent(this.tickIndex, ReplayEventType.MOVE, move));
        this.events.addAll(this.pending);
        this.pending.clear();
        this.tickIndex++;
    }

    public ReplayTimeline finish(String name) {
        ReplayTimeline timeline = new ReplayTimeline(
            name,
            this.handle.name(),
            String.valueOf(this.handle.gameMode().getId()));
        timeline.events.addAll(this.events);
        // Preserve actions received after the last sampling boundary.
        timeline.events.addAll(this.pending);
        this.pending.clear();
        return timeline;
    }
}
