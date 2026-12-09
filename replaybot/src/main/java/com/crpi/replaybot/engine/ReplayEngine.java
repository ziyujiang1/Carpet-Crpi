package com.crpi.replaybot.engine;

import com.crpi.replaybot.event.ReplayEvent;
import com.crpi.replaybot.event.ReplayEventType;
import com.crpi.replaybot.executor.ReplayAction;
import com.crpi.replaybot.executor.ReplayActor;
import com.crpi.replaybot.record.ReplayTimeline;
import com.crpi.replaybot.tas.TasController;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Drives one fake player through a timeline. Timeline control (speed, ramp,
 * seek, reverse, step, loop) plus event resolution — all execution goes to
 * the {@link ReplayActor}.
 */
public final class ReplayEngine {
    private static final Logger LOGGER = LoggerFactory.getLogger("crpi-carpet");
    private static final int MAX_STEPS_PER_TICK = 10;
    private static final double MIN_SPEED = 0.05;
    private static final double MAX_SPEED = 10.0;

    private final ReplayActor actor;
    private final String botName;
    private final TasController tas;
    private ReplayTimeline timeline;
    private ReplayStatus status = ReplayStatus.LOADED;
    private double speed = 1.0;
    private boolean loop = true;
    private boolean reverse;
    private long tickIndex;
    private double accumulator;
    private int delayTicks;
    private double rampStart;
    private double rampEnd;
    private int rampDuration;
    private int rampElapsed;
    private long maxTick;

    public ReplayEngine(ReplayActor actor, String botName, ReplayTimeline timeline) {
        this.actor = actor;
        this.botName = botName;
        this.timeline = timeline;
        this.maxTick = timeline.durationTicks();
        this.tas = new TasController(this, actor);
        applyStartPose();
    }

    public String botName() {
        return this.botName;
    }

    public ReplayActor actor() {
        return this.actor;
    }

    public ReplayTimeline timeline() {
        return this.timeline;
    }

    public ReplayStatus status() {
        return this.status;
    }

    public double speed() {
        return this.speed;
    }

    public boolean loop() {
        return this.loop;
    }

    public boolean isReverse() {
        return this.reverse;
    }

    public long tickIndex() {
        return this.tickIndex;
    }

    public long maxTick() {
        return this.maxTick;
    }

    public int remainingDelay() {
        return Math.max(0, this.delayTicks);
    }

    public TasController tas() {
        return this.tas;
    }

    public void switchTimeline(ReplayTimeline newTimeline) {
        this.timeline = newTimeline;
        this.maxTick = newTimeline.durationTicks();
        this.tickIndex = 0;
        this.accumulator = 0;
        this.reverse = false;
        this.delayTicks = 0;
        this.rampDuration = 0;
        applyStartPose();
    }

    /** Applies the first MOVE event so the bot starts at the recording origin. */
    private void applyStartPose() {
        List<ReplayEvent> events = this.timeline.eventsAt(0);
        for (ReplayEvent event : events) {
            if (event.type() == ReplayEventType.MOVE) {
                this.actor.execute(resolve(event));
            }
        }
    }

    public void play() {
        if (this.status == ReplayStatus.RUNNING || this.status == ReplayStatus.REVERSING) {
            return;
        }
        this.status = ReplayStatus.RUNNING;
        this.delayTicks = 0;
    }

    public void playOnce() {
        this.loop = false;
        this.play();
    }

    public void pause() {
        if (this.status == ReplayStatus.RUNNING || this.status == ReplayStatus.REVERSING) {
            this.status = ReplayStatus.PAUSED;
            this.actor.reset();
        }
    }

    public void stop() {
        this.status = ReplayStatus.LOADED;
        this.tickIndex = 0;
        this.accumulator = 0;
        this.reverse = false;
        this.delayTicks = 0;
        this.actor.reset();
    }

    public void finish() {
        this.status = ReplayStatus.FINISHED;
        this.actor.reset();
    }

    public void setSpeed(double newSpeed) {
        this.speed = clampSpeed(newSpeed);
        this.rampDuration = 0;
    }

    public void setSpeedRamp(double start, double end, int durationTicks) {
        this.rampStart = clampSpeed(start);
        this.rampEnd = clampSpeed(end);
        this.rampDuration = Math.max(1, durationTicks);
        this.rampElapsed = 0;
        this.speed = this.rampStart;
    }

    public static double clampSpeed(double value) {
        return Math.max(MIN_SPEED, Math.min(MAX_SPEED, value));
    }

    public void setLoop(boolean loop) {
        this.loop = loop;
    }

    public void seek(long tick) {
        this.tickIndex = Math.max(0, Math.min(tick, this.maxTick));
        this.accumulator = 0;
    }

    /** Pauses and advances n ticks (frame advance). */
    public void step(int n) {
        this.status = ReplayStatus.PAUSED;
        this.reverse = false;
        for (int i = 0; i < n && this.tickIndex <= this.maxTick; i++) {
            this.applyTick(this.tickIndex);
            this.tickIndex++;
        }
    }

    /** Pauses and steps back n ticks (position/look only). */
    public void stepBack(int n) {
        this.status = ReplayStatus.PAUSED;
        this.reverse = false;
        this.tickIndex = Math.max(0, this.tickIndex - Math.max(1, n));
    }

    /** Starts reverse playback from the given tick (or current position). */
    public void reverse(long fromTick) {
        if (fromTick >= 0) {
            this.tickIndex = Math.max(0, Math.min(fromTick, this.maxTick));
        }
        this.reverse = true;
        this.delayTicks = 0;
        this.status = ReplayStatus.REVERSING;
    }

    /** Per-tick drive, called by the scheduler. */
    public void tick() {
        if (this.status != ReplayStatus.RUNNING && this.status != ReplayStatus.REVERSING) {
            return;
        }
        if (this.delayTicks > 0) {
            this.delayTicks--;
            return;
        }
        if (this.rampDuration > 0) {
            this.rampElapsed++;
            double t = Math.min(1.0, this.rampElapsed / (double) this.rampDuration);
            this.speed = clampSpeed(this.rampStart + (this.rampEnd - this.rampStart) * t);
            if (this.rampElapsed >= this.rampDuration) {
                this.rampDuration = 0;
            }
        }
        if (this.reverse) {
            this.tickReverse();
            return;
        }
        this.accumulator += this.speed;
        int steps = 0;
        while (this.accumulator >= 1.0
            && (this.status == ReplayStatus.RUNNING)
            && steps < MAX_STEPS_PER_TICK) {
            this.applyTick(this.tickIndex);
            this.tickIndex++;
            this.accumulator -= 1.0;
            steps++;
            if (this.tickIndex > this.maxTick) {
                if (this.loop) {
                    this.tickIndex = 0;
                } else {
                    this.finish();
                    return;
                }
            }
        }
    }

    private void tickReverse() {
        this.applyPoseOnly(this.tickIndex);
        this.tickIndex--;
        if (this.tickIndex < 0) {
            this.tickIndex = 0;
            this.reverse = false;
            this.status = ReplayStatus.PAUSED;
        }
    }

    /** Applies every event at {@code tick} (full playback). */
    private void applyTick(long tick) {
        for (ReplayEvent event : this.timeline.eventsAt(tick)) {
            this.actor.execute(resolve(event));
        }
    }

    /** Reverse: position/look only, actions skipped. */
    private void applyPoseOnly(long tick) {
        for (ReplayEvent event : this.timeline.eventsAt(tick)) {
            if (event.type() == ReplayEventType.MOVE || event.type() == ReplayEventType.LOOK) {
                this.actor.execute(resolve(event));
            }
        }
    }

    /** Resolves a raw event into an executable action. */
    private ReplayAction resolve(ReplayEvent event) {
        var d = event.data();
        switch (event.type()) {
            case MOVE -> {
                return ReplayAction.move(
                    d.getDouble("x", 0), d.getDouble("y", 0), d.getDouble("z", 0),
                    d.getFloat("yaw", 0), d.getFloat("pitch", 0));
            }
            case LOOK -> {
                return ReplayAction.look(d.getFloat("yaw", 0), d.getFloat("pitch", 0));
            }
            case ATTACK -> {
                Entity target = nearestEntity(d.getDouble("ex", 0), d.getDouble("ey", 0), d.getDouble("ez", 0));
                return target == null ? ReplayAction.simple(ReplayAction.Kind.NONE) : ReplayAction.attack(target);
            }
            case INTERACT_ENTITY -> {
                Entity target = nearestEntity(d.getDouble("ex", 0), d.getDouble("ey", 0), d.getDouble("ez", 0));
                return target == null
                    ? ReplayAction.simple(ReplayAction.Kind.NONE)
                    : ReplayAction.interactEntity(target, parseHand(d.getString("hand", "MAIN_HAND")));
            }
            case DIG -> {
                return ReplayAction.block(ReplayAction.Kind.DIG, posOf(d), parseDir(d.getString("d", "UP")));
            }
            case USE -> {
                return ReplayAction.block(ReplayAction.Kind.USE, posOf(d), parseDir(d.getString("d", "UP")));
            }
            case USE_ITEM -> {
                ReplayAction action = ReplayAction.simple(ReplayAction.Kind.USE_ITEM);
                action.hand = parseHand(d.getString("hand", "MAIN_HAND"));
                return action;
            }
            case USE_RELEASE -> {
                ReplayAction action = ReplayAction.simple(ReplayAction.Kind.USE_RELEASE);
                action.hand = parseHand(d.getString("hand", "MAIN_HAND"));
                action.useTicks = d.getLong("ticks", 20);
                return action;
            }
            case GUI_CLICK -> {
                ClickType slotAction = null;
                try {
                    slotAction = ClickType.valueOf(d.getString("at", "PICKUP"));
                } catch (IllegalArgumentException ignored) {
                }
                return ReplayAction.guiClick(d.getInt("s", 0), d.getInt("b", 0), slotAction);
            }
            case CLOSE_GUI -> {
                return ReplayAction.simple(ReplayAction.Kind.CLOSE_GUI);
            }
            case DROP_ITEM -> {
                ReplayAction action = ReplayAction.simple(ReplayAction.Kind.DROP_ITEM);
                action.hand = parseHand(d.getString("hand", "MAIN_HAND"));
                action.dropAll = d.getBoolean("all", false);
                return action;
            }
            case JUMP -> {
                return ReplayAction.simple(ReplayAction.Kind.JUMP);
            }
            case SNEAK -> {
                ReplayAction action = ReplayAction.simple(ReplayAction.Kind.SNEAK);
                action.on = d.getBoolean("on", true);
                return action;
            }
            case SPRINT -> {
                ReplayAction action = ReplayAction.simple(ReplayAction.Kind.SPRINT);
                action.on = d.getBoolean("on", true);
                return action;
            }
            case NAVIGATION -> {
                ReplayAction action = ReplayAction.simple(ReplayAction.Kind.NAVIGATION);
                action.navMode = d.getInt("mode", 0);
                action.pos = posOf(d);
                action.navRadius = d.getInt("near", 2);
                return action;
            }
            case INVENTORY_CHANGE -> {
                ReplayAction action = ReplayAction.simple(ReplayAction.Kind.INVENTORY_CHANGE);
                action.itemId = d.getString("item", "");
                action.count = d.getInt("count", 1);
                return action;
            }
            case CHAT -> {
                return ReplayAction.textAction(ReplayAction.Kind.CHAT, d.getString("msg", ""));
            }
            case COMMAND -> {
                return ReplayAction.textAction(ReplayAction.Kind.COMMAND, d.getString("cmd", ""));
            }
            default -> {
                return ReplayAction.simple(ReplayAction.Kind.NONE);
            }
        }
    }

    private Entity nearestEntity(double x, double y, double z) {
        var world = this.actor.handle().world();
        Entity best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity entity : world.getEntitiesByType(net.minecraft.util.TypeFilter.instanceOf(Entity.class), e -> true)) {
            if (entity == this.actor.handle().player() || !entity.isAlive()) {
                continue;
            }
            double dx = entity.getX() - x;
            double dy = entity.getY() - y;
            double dz = entity.getZ() - z;
            double dist = dx * dx + dy * dy + dz * dz;
            if (dist < bestDist) {
                bestDist = dist;
                best = entity;
            }
        }
        return bestDist < 4.0 ? best : null;
    }

    private static BlockPos posOf(net.minecraft.nbt.CompoundTag d) {
        return new BlockPos(d.getInt("x", 0), d.getInt("y", 0), d.getInt("z", 0));
    }

    private static Direction parseDir(String name) {
        for (Direction dir : Direction.values()) {
            if (dir.name().equalsIgnoreCase(name)) {
                return dir;
            }
        }
        return Direction.UP;
    }

    private static InteractionHand parseHand(String name) {
        return "OFF_HAND".equalsIgnoreCase(name) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }
}
