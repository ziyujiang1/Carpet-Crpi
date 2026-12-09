package com.crpi.carpet.recorder;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;

/**
 * Rich metadata attached to a recording (mod/game version, player info,
 * start/end snapshots, action statistics).
 */
public final class RecordingMetadata {
    public final String modVersion;
    public final String minecraftVersion;
    public final String recordedAt;
    public final String playerName;
    public final String playerUuid;
    public final float startHealth;
    public final float endHealth;
    public final int startHunger;
    public final int endHunger;
    public final String startPosition;
    public final String endPosition;
    public final List<String> startEquip;
    public final List<String> endEquip;
    public final long totalActions;
    public final Map<String, Long> actionBreakdown;

    public RecordingMetadata(
        String modVersion, String minecraftVersion, String recordedAt,
        String playerName, String playerUuid,
        float startHealth, float endHealth, int startHunger, int endHunger,
        String startPosition, String endPosition,
        List<String> startEquip, List<String> endEquip,
        long totalActions, Map<String, Long> actionBreakdown
    ) {
        this.modVersion = modVersion;
        this.minecraftVersion = minecraftVersion;
        this.recordedAt = recordedAt;
        this.playerName = playerName;
        this.playerUuid = playerUuid;
        this.startHealth = startHealth;
        this.endHealth = endHealth;
        this.startHunger = startHunger;
        this.endHunger = endHunger;
        this.startPosition = startPosition;
        this.endPosition = endPosition;
        this.startEquip = startEquip;
        this.endEquip = endEquip;
        this.totalActions = totalActions;
        this.actionBreakdown = actionBreakdown;
    }

    public static RecordingMetadata capture(
        ServerPlayer player, List<RecordingFrame> frames,
        ActionRecorder.Snapshot start, ActionRecorder.Snapshot end
    ) {
        Map<String, Long> breakdown = new LinkedHashMap<>();
        long total = 0;
        if (RecordingConfig.metadataIncludeStats()) {
            for (RecordingFrame frame : frames) {
                for (ActionEvent action : frame.actions()) {
                    breakdown.merge(action.type().name(), 1L, Long::sum);
                    total++;
                }
            }
        }
        return new RecordingMetadata(
            com.crpi.carpet.CrpiReference.VERSION,
            SharedConstants.getCurrentVersion().name(),
            java.time.Instant.now().toString(),
            player.getGameProfile().name(),
            player.getUUID().toString(),
            start.health(), end.health(),
            start.hunger(), end.hunger(),
            start.position(), end.position(),
            start.equipment(), end.equipment(),
            total, breakdown
        );
    }

    public CompoundTag toNbt() {
        CompoundTag nbt = new CompoundTag();
        nbt.putString("modVersion", this.modVersion);
        nbt.putString("minecraftVersion", this.minecraftVersion);
        nbt.putString("recordedAt", this.recordedAt);
        nbt.putString("playerName", this.playerName);
        nbt.putString("playerUuid", this.playerUuid);
        nbt.putFloat("startHealth", this.startHealth);
        nbt.putFloat("endHealth", this.endHealth);
        nbt.putInt("startHunger", this.startHunger);
        nbt.putInt("endHunger", this.endHunger);
        nbt.putString("startPosition", this.startPosition);
        nbt.putString("endPosition", this.endPosition);
        nbt.put("startEquip", stringList(this.startEquip));
        nbt.put("endEquip", stringList(this.endEquip));
        nbt.putLong("totalActions", this.totalActions);
        CompoundTag breakdown = new CompoundTag();
        for (Map.Entry<String, Long> entry : this.actionBreakdown.entrySet()) {
            breakdown.putLong(entry.getKey(), entry.getValue());
        }
        nbt.put("actionBreakdown", breakdown);
        return nbt;
    }

    public static RecordingMetadata fromNbt(CompoundTag nbt) {
        if (nbt == null || nbt.isEmpty()) {
            return null;
        }
        Map<String, Long> breakdown = new LinkedHashMap<>();
        CompoundTag breakdownNbt = nbt.getCompoundOrEmpty("actionBreakdown");
        for (String key : breakdownNbt.getKeys()) {
            breakdown.put(key, breakdownNbt.getLong(key, 0));
        }
        return new RecordingMetadata(
            nbt.getString("modVersion", ""),
            nbt.getString("minecraftVersion", ""),
            nbt.getString("recordedAt", ""),
            nbt.getString("playerName", ""),
            nbt.getString("playerUuid", ""),
            nbt.getFloat("startHealth", 0),
            nbt.getFloat("endHealth", 0),
            nbt.getInt("startHunger", 0),
            nbt.getInt("endHunger", 0),
            nbt.getString("startPosition", ""),
            nbt.getString("endPosition", ""),
            stringList(nbt.getListOrEmpty("startEquip")),
            stringList(nbt.getListOrEmpty("endEquip")),
            nbt.getLong("totalActions", 0),
            breakdown
        );
    }

    private static ListTag stringList(List<String> values) {
        ListTag list = new ListTag();
        for (String value : values) {
            list.add(net.minecraft.nbt.StringTag.of(value));
        }
        return list;
    }

    private static List<String> stringList(ListTag list) {
        List<String> result = new java.util.ArrayList<>();
        for (Tag element : list) {
            result.add(element.asString().orElse(""));
        }
        return result;
    }

    public String toJson() {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"modVersion\":").append(jsonQuote(this.modVersion));
        sb.append(",\"minecraftVersion\":").append(jsonQuote(this.minecraftVersion));
        sb.append(",\"recordedAt\":").append(jsonQuote(this.recordedAt));
        sb.append(",\"playerName\":").append(jsonQuote(this.playerName));
        sb.append(",\"playerUuid\":").append(jsonQuote(this.playerUuid));
        sb.append(",\"startHealth\":").append(this.startHealth);
        sb.append(",\"endHealth\":").append(this.endHealth);
        sb.append(",\"startHunger\":").append(this.startHunger);
        sb.append(",\"endHunger\":").append(this.endHunger);
        sb.append(",\"startPosition\":").append(jsonQuote(this.startPosition));
        sb.append(",\"endPosition\":").append(jsonQuote(this.endPosition));
        sb.append(",\"startEquip\":").append(jsonList(this.startEquip));
        sb.append(",\"endEquip\":").append(jsonList(this.endEquip));
        sb.append(",\"totalActions\":").append(this.totalActions);
        sb.append(",\"actionBreakdown\":{");
        boolean first = true;
        for (Map.Entry<String, Long> entry : this.actionBreakdown.entrySet()) {
            if (!first) {
                sb.append(",");
            }
            first = false;
            sb.append(jsonQuote(entry.getKey())).append(":").append(entry.getValue());
        }
        return sb.append("}}").toString();
    }

    private static String jsonList(List<String> values) {
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (String value : values) {
            if (!first) {
                sb.append(",");
            }
            first = false;
            sb.append(jsonQuote(value));
        }
        return sb.append("]").toString();
    }

    private static String jsonQuote(String value) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '"' || c == '\\') {
                sb.append('\\');
            }
            sb.append(c);
        }
        return sb.append("\"").toString();
    }
}
