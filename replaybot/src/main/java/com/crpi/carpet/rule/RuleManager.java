package com.crpi.carpet.rule;

import carpet.api.settings.CarpetRule;
import com.crpi.carpet.CrpiReference;
import com.crpi.carpet.CrpiSettings;
import com.crpi.carpet.optimization.GolemProfiler;
import com.crpi.carpet.optimization.SpeedConfig;
import com.crpi.carpet.recorder.RecordingConfig;
import net.minecraft.commands.CommandSourceStack;

public final class RuleManager {
    private RuleManager() {
    }

    public static void init() {
        SpeedConfig.set(CrpiSettings.copperGolemSorterSpeed);
        SpeedConfig.setNoPathfinding(CrpiSettings.copperGolemNoPathfinding);
        GolemProfiler.setEnabled(CrpiSettings.copperGolemProfiler);
        RecordingConfig.refresh();
    }

    public static void onRuleChanged(CommandSourceStack source, CarpetRule<?> rule, String userInput) {
        String name = rule.name();
        if (CrpiReference.RULE_COPPER_GOLEM_SORTER_SPEED.equals(name)) {
            SpeedConfig.set(String.valueOf(rule.value()));
        } else if (CrpiReference.RULE_COPPER_GOLEM_PROFILER.equals(name)) {
            GolemProfiler.setEnabled(Boolean.parseBoolean(String.valueOf(rule.value())));
        } else if (CrpiReference.RULE_COPPER_GOLEM_NO_PATHFINDING.equals(name)) {
            SpeedConfig.setNoPathfinding(Boolean.parseBoolean(String.valueOf(rule.value())));
        } else if (CrpiReference.RULE_MAX_RECORD_DURATION.equals(name)
            || CrpiReference.RULE_RECORD_AUTO_SAVE.equals(name)
            || CrpiReference.RULE_RECORD_COMPRESSION.equals(name)
            || CrpiReference.RULE_MAX_CONCURRENT_REPLAYS.equals(name)
            || CrpiReference.RULE_DEFAULT_REPLAY_SPEED.equals(name)
            || CrpiReference.RULE_RECORDINGS_FOLDER.equals(name)
            || CrpiReference.RULE_TAS_ENABLE.equals(name)
            || CrpiReference.RULE_TAS_SAVESTATE_LIMIT.equals(name)
            || CrpiReference.RULE_TAS_REVERSE_SKIP_CONTAINER.equals(name)
            || CrpiReference.RULE_DEFAULT_GODMODE.equals(name)
            || CrpiReference.RULE_DEFAULT_GAMEMODE.equals(name)
            || CrpiReference.RULE_STATE_CONFIG_PATH.equals(name)
            || CrpiReference.RULE_FILTER_DEFAULT_MODE.equals(name)
            || CrpiReference.RULE_FILTER_MAX_RULES.equals(name)
            || CrpiReference.RULE_METADATA_ENABLED.equals(name)
            || CrpiReference.RULE_METADATA_INCLUDE_STATS.equals(name)
            || CrpiReference.RULE_METADATA_AUTO_EXPORT.equals(name)) {
            RecordingConfig.refresh();
        }
    }
}
