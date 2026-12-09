package com.crpi.carpet.recorder;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.portal.TeleportTransition;

/**
 * Drives a fake player through a recording frame by frame, with
 * pause / speed / loop / seek / delayed start support.
 */
public final class ActionReplayer {
    public enum State {
        LOADED,
        RUNNING,
        PAUSED
    }

    private static final int MAX_ACTIONS_PER_TICK = 32;
    private static final int MAX_STEPS_PER_TICK = 10;

    private final ServerPlayer bot;
    private final String botName;
    private Recording recording;
    private State state = State.LOADED;
    private double speed = 1.0;
    private boolean loop = true;
    private int index = 0;
    private int delayTicks = 0;
    private double accumulator = 0;
    private boolean reverse = false;
    private double rampStart;
    private double rampEnd;
    private int rampDuration;
    private int rampElapsed;
    private final java.util.Map<String, Savestate> savestates = new java.util.LinkedHashMap<>();

    ActionReplayer(ServerPlayer bot, String botName, Recording recording) {
        this.bot = bot;
        this.botName = botName;
        this.recording = recording;
        this.speed = RecordingConfig.defaultSpeed();
        applyModeAndTeleport();
    }

    private void applyModeAndTeleport() {
        BotStateManager.BotState state = BotStateManager.getState(this.botName);
        net.minecraft.world.level.GameType mode = net.minecraft.world.level.GameType.byId(this.recording.gameMode);
        if (state == null || state.lockedMode == null) {
            if (mode != null && this.bot.gameMode.getGameModeForPlayer() != mode) {
                this.bot.changeGameMode(mode);
            }
        }
        RecordingFrame first = this.recording.frames.get(0);
        ServerLevel world = (net.minecraft.server.level.ServerLevel) this.bot.level();
        this.bot.teleportTo(new TeleportTransition(
            world,
            new Vec3(first.x(), first.y(), first.z()),
            Vec3.ZERO,
            first.yaw(),
            first.pitch(),
            TeleportTransition.NO_OP
        ));
    }

    public String botName() {
        return this.botName;
    }

    public ServerPlayer bot() {
        return this.bot;
    }

    public String currentRecording() {
        return this.recording.name;
    }

    /** Switches to a different recording (position/look reset to its first frame). */
    public void switchRecording(Recording newRecording) {
        this.recording = newRecording;
        this.index = 0;
        this.accumulator = 0;
        this.delayTicks = 0;
        this.reverse = false;
        this.rampDuration = 0;
        applyModeAndTeleport();
    }

    /** Plays a recording exactly once, interrupting anything currently playing. */
    public void playOnce(Recording newRecording) {
        switchRecording(newRecording);
        this.loop = false;
        this.state = State.RUNNING;
    }

    public State state() {
        return this.state;
    }

    public double speed() {
        return this.speed;
    }

    public boolean loop() {
        return this.loop;
    }

    public int tickIndex() {
        return this.index;
    }

    public int totalTicks() {
        return this.recording.frames.size();
    }

    public int remainingDelay() {
        return Math.max(0, this.delayTicks);
    }

    public void start(int delay) {
        if (this.state == State.RUNNING) {
            return;
        }
        this.delayTicks = Math.max(0, delay);
        this.state = State.RUNNING;
    }

    public void pause() {
        if (this.state == State.RUNNING) {
            this.state = State.PAUSED;
        } else if (this.state == State.PAUSED) {
            this.state = State.RUNNING;
        }
    }

    public void stop() {
        this.state = State.LOADED;
        this.index = 0;
        this.accumulator = 0;
        this.delayTicks = 0;
        this.reverse = false;
    }

    public void setSpeed(double speed) {
        this.speed = RecordingConfig.clampSpeed(speed);
        this.rampDuration = 0;
    }

    /** Gradually changes the speed from start to end over durationTicks. */
    public void setSpeedRamp(double start, double end, int durationTicks) {
        this.speed = RecordingConfig.clampSpeed(start);
        this.rampStart = RecordingConfig.clampSpeed(start);
        this.rampEnd = RecordingConfig.clampSpeed(end);
        this.rampDuration = Math.max(1, durationTicks);
        this.rampElapsed = 0;
    }

    public void setLoop(boolean loop) {
        this.loop = loop;
    }

    public void seek(int tick) {
        this.index = Math.max(0, Math.min(tick, this.recording.frames.size() - 1));
        this.accumulator = 0;
    }

    /** Pauses and advances n ticks (frame advance). */
    public void step(int n) {
        this.state = State.PAUSED;
        this.reverse = false;
        for (int i = 0; i < n && this.index < this.recording.frames.size(); i++) {
            this.advance();
        }
    }

    /** Pauses and steps back n ticks (position/look only). */
    public void stepBack(int n) {
        this.state = State.PAUSED;
        this.reverse = false;
        this.index = Math.max(0, this.index - Math.max(1, n));
    }

    /** Starts reverse playback from the given tick (or current position if < 0). */
    public void reverse(int fromTick) {
        if (fromTick >= 0) {
            this.index = Math.max(0, Math.min(fromTick, this.recording.frames.size() - 1));
        }
        this.reverse = true;
        this.delayTicks = 0;
        this.state = State.RUNNING;
    }

    public boolean isReverse() {
        return this.reverse;
    }

    // ---- savestates ----

    public boolean saveState(String name) {
        if (this.savestates.size() >= RecordingConfig.savestateLimit()) {
            return false;
        }
        this.savestates.put(name, new Savestate(name, this.bot, this.index));
        return true;
    }

    public boolean loadState(String name) {
        Savestate savestate = this.savestates.get(name);
        if (savestate == null) {
            return false;
        }
        savestate.restore(this.bot, this);
        return true;
    }

    public boolean deleteState(String name) {
        return this.savestates.remove(name) != null;
    }

    public java.util.List<String> listStates() {
        return new java.util.ArrayList<>(this.savestates.keySet());
    }

    public void tick() {
        if (this.state != State.RUNNING) {
            return;
        }
        if (this.delayTicks > 0) {
            this.delayTicks--;
            return;
        }
        if (this.rampDuration > 0) {
            this.rampElapsed++;
            double t = Math.min(1.0, this.rampElapsed / (double) this.rampDuration);
            this.speed = RecordingConfig.clampSpeed(this.rampStart + (this.rampEnd - this.rampStart) * t);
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
        while (this.accumulator >= 1.0 && this.state == State.RUNNING && steps < MAX_STEPS_PER_TICK) {
            this.advance();
            this.accumulator -= 1.0;
            steps++;
        }
    }

    private void tickReverse() {
        RecordingFrame f = this.recording.frames.get(this.index);
        // reverse applies position/look only; actions are skipped
        this.bot.setPos(f.x(), f.y(), f.z());
        this.bot.setYRot(f.yaw());
        this.bot.setXRot(f.pitch());
        this.bot.setYHeadRot(f.yaw());
        this.bot.setDeltaMovement(0, 0, 0);
        this.index--;
        if (this.index < 0) {
            this.index = 0;
            this.reverse = false;
            this.state = State.PAUSED;
        }
    }

    private void advance() {
        RecordingFrame f = this.recording.frames.get(this.index);
        this.bot.setPos(f.x(), f.y(), f.z());
        this.bot.setYRot(f.yaw());
        this.bot.setXRot(f.pitch());
        this.bot.setYHeadRot(f.yaw());
        this.bot.setShiftKeyDown(f.sneak());
        this.bot.setSprinting(f.sprint());
        Inventory inventory = this.bot.getInventory();
        if (inventory.getSelectedSlot() != f.slot()) {
            inventory.setSelectedSlot(f.slot());
        }
        this.bot.setDeltaMovement(0, 0, 0);
        int count = 0;
        for (ActionEvent action : f.actions()) {
            if (count++ >= MAX_ACTIONS_PER_TICK) {
                break;
            }
            this.replay(action);
        }
        this.index++;
        if (this.index >= this.recording.frames.size()) {
            if (this.loop) {
                this.index = 0;
                this.bot.closeContainer();
            } else {
                this.stop();
                RecordingManager.onReplayFinished(this.botName);
            }
        }
    }

    private void replay(ActionEvent action) {
        if (!this.bot.isAlive()) {
            return;
        }
        ServerLevel world = (net.minecraft.server.level.ServerLevel) this.bot.level();
        try {
            switch (action.type()) {
                case DIG -> this.bot.gameMode.handleBlockBreakAction(
                    action.pos(),
                    ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                    action.dir(),
                    world.getHeight(),
                    0
                );
                case USE -> this.bot.gameMode.useItemOn(
                    this.bot,
                    world,
                    this.bot.getMainHandItem(),
                    InteractionHand.MAIN_HAND,
                    new BlockHitResult(
                        action.pos().toCenterPos(),
                        action.dir(),
                        action.pos(),
                        false
                    )
                );
                case USE_ITEM -> this.bot.gameMode.useItem(
                    this.bot,
                    world,
                    this.bot.getMainHandItem(),
                    InteractionHand.MAIN_HAND
                );
                case ATTACK -> {
                    Entity target = this.nearestEntity(action.entityX(), action.entityY(), action.entityZ());
                    if (target != null) {
                        this.bot.attack(target);
                    }
                }
                case INTERACT_ENTITY -> {
                    Entity target = this.nearestEntity(action.entityX(), action.entityY(), action.entityZ());
                    if (target != null) {
                        this.bot.interact(target, InteractionHand.MAIN_HAND);
                    }
                }
                case GUI_CLICK -> {
                    net.minecraft.world.inventory.AbstractContainerMenu handler = this.bot.containerMenu;
                    if (handler != null
                        && action.actionType() != null
                        && !(handler instanceof net.minecraft.world.inventory.InventoryMenu)) {
                        handler.onSlotClick(action.slot(), action.button(), action.actionType(), this.bot);
                    }
                }
                case USE_RELEASE -> this.bot.stopUsingItem();
                case CLOSE_GUI -> this.bot.closeContainer();
                case DROP_ITEM -> this.bot.dropItem(this.bot.getMainHandItem(), false);
            }
        } catch (Exception ignored) {
            // replaying against a changed world may fail; keep looping
        }
    }

    private Entity nearestEntity(double x, double y, double z) {
        ServerLevel world = (net.minecraft.server.level.ServerLevel) this.bot.level();
        Entity best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity entity : world.getEntitiesByType(net.minecraft.util.TypeFilter.instanceOf(Entity.class), e -> true)) {
            if (entity == this.bot || !entity.isAlive()) {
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
}
