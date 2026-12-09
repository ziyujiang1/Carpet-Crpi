package com.crpi.carpet.recorder;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;

/**
 * Selective recording filter: action-type rules, a region and a time window.
 * Blacklist mode drops matching actions, whitelist mode only keeps matching ones.
 */
public final class RecordingFilter {
    public enum Mode {
        BLACKLIST,
        WHITELIST
    }

    public record Rule(String type, String value) {
    }

    private Mode mode;
    private final List<Rule> rules = new ArrayList<>();
    private AABB region;
    private int windowStart = -1;
    private int windowEnd = -1;

    public RecordingFilter() {
        this.mode = "whitelist".equalsIgnoreCase(RecordingConfig.filterDefaultMode()) ? Mode.WHITELIST : Mode.BLACKLIST;
    }

    public Mode mode() {
        return this.mode;
    }

    public void setMode(Mode mode) {
        this.mode = mode;
    }

    public List<Rule> rules() {
        return this.rules;
    }

    public int ruleCount() {
        return this.rules.size();
    }

    public boolean addRule(String type, String value) {
        if (this.rules.size() >= RecordingConfig.filterMaxRules()) {
            return false;
        }
        this.rules.add(new Rule(type, value));
        return true;
    }

    public boolean removeRule(int index) {
        if (index < 0 || index >= this.rules.size()) {
            return false;
        }
        this.rules.remove(index);
        return true;
    }

    public void clear() {
        this.rules.clear();
        this.region = null;
        this.windowStart = -1;
        this.windowEnd = -1;
    }

    public void setRegion(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        this.region = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    public void setTimeWindow(int startTick, int endTick) {
        this.windowStart = startTick;
        this.windowEnd = endTick;
    }

    public boolean allows(ActionEvent action, int tick, double x, double y, double z) {
        if (this.windowStart >= 0 && tick < this.windowStart) {
            return false;
        }
        if (this.windowEnd >= 0 && tick > this.windowEnd) {
            return false;
        }
        if (this.region != null && !this.region.contains(x, y, z)) {
            return false;
        }
        String category = categorize(action.type());
        boolean match = this.rules.isEmpty() || this.rules.stream().anyMatch(r -> r.type().equals("action") && r.value().equals(category));
        return this.mode == Mode.WHITELIST ? match : !match;
    }

    /** Action categories used by the filters. */
    public static String categorize(ActionType type) {
        return switch (type) {
            case DIG, USE, USE_ITEM, USE_RELEASE, INTERACT_ENTITY -> "interaction";
            case ATTACK -> "combat";
            case GUI_CLICK, CLOSE_GUI -> "container";
            case DROP_ITEM -> "inventory";
        };
    }

    public static boolean validCategory(String category) {
        return category.equals("movement") || category.equals("look") || category.equals("combat")
            || category.equals("interaction") || category.equals("inventory") || category.equals("container");
    }
}
