package com.crpi.carpet.recorder;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;

/**
 * A recording session: samples one player every tick, applies the optional
 * filter and buffers actions pushed by the recorder mixins. Collects
 * start/end snapshots for metadata.
 */
public final class ActionRecorder {
    private final ServerPlayer player;
    private final List<RecordingFrame> frames = new ArrayList<>();
    private final List<ActionEvent> pendingActions = new ArrayList<>();
    private final RecordingFilter filter;
    private final Snapshot startSnapshot;

    ActionRecorder(ServerPlayer player) {
        this.player = player;
        this.filter = new RecordingFilter();
        this.startSnapshot = Snapshot.capture(player);
    }

    public RecordingFilter filter() {
        return this.filter;
    }

    public void addAction(ActionEvent event) {
        if (!this.filter.allows(event, this.frames.size(), this.player.getX(), this.player.getY(), this.player.getZ())) {
            return;
        }
        this.pendingActions.add(event);
    }

    /** Called at the end of the player's tick while recording. */
    public void sample() {
        List<ActionEvent> actions = new ArrayList<>(this.pendingActions);
        this.pendingActions.clear();
        this.frames.add(new RecordingFrame(
            this.player.getX(),
            this.player.getY(),
            this.player.getZ(),
            this.player.getYRot(),
            this.player.getXRot(),
            this.player.isShiftKeyDown(),
            this.player.isSprinting(),
            this.player.getInventory().getSelectedSlot(),
            actions
        ));
    }

    public boolean isEmpty() {
        return this.frames.isEmpty();
    }

    public int frameCount() {
        return this.frames.size();
    }

    public String playerName() {
        return this.player.getGameProfile().name();
    }

    public UUID playerUuid() {
        return this.player.getUUID();
    }

    public ServerPlayer player() {
        return this.player;
    }

    public Recording finish(String name) {
        Snapshot endSnapshot = Snapshot.capture(this.player);
        RecordingMetadata meta = RecordingConfig.metadataEnabled()
            ? RecordingMetadata.capture(this.player, this.frames, this.startSnapshot, endSnapshot)
            : null;
        return new Recording(name, this.player.getGameProfile().name(),
            this.player.gameMode.getGameModeForPlayer().getId(), this.frames, meta);
    }

    /** Lightweight player snapshot for metadata. */
    public record Snapshot(float health, int hunger, String position, List<String> equipment) {
        static Snapshot capture(ServerPlayer player) {
            List<String> equipment = new ArrayList<>();
            Inventory inv = player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack stack = inv.getItem(i);
                if (!stack.isEmpty()) {
                    equipment.add(stack.getItem().toString() + "x" + stack.getCount());
                }
            }
            String dim = player.level().dimension().location().toString();
            return new Snapshot(
                player.getHealth(),
                player.getFoodData().getFoodLevel(),
                dim + ":" + (int) player.getX() + "," + (int) player.getY() + "," + (int) player.getZ(),
                equipment
            );
        }
    }
}
