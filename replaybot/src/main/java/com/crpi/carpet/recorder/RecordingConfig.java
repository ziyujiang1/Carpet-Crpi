package com.crpi.carpet.recorder;

import com.crpi.carpet.CrpiSettings;

/**
 * Live view of the recorder/replay configuration rules.
 */
public final class RecordingConfig {
    private static volatile int maxRecordDuration = 3600;
    private static volatile boolean autoSave = true;
    private static volatile boolean compression = true;
    private static volatile int maxConcurrentReplays = 5;
    private static volatile double defaultSpeed = 1.0;
    private static volatile String folder = "recordings";
    private static volatile boolean tasEnabled = true;
    private static volatile int savestateLimit = 50;
    private static volatile boolean reverseSkipContainer = true;
    private static volatile boolean defaultGodmode = false;
    private static volatile String defaultGamemode = "survival";
    private static volatile String stateConfigPath = "states";
    private static volatile String filterDefaultMode = "blacklist";
    private static volatile int filterMaxRules = 20;
    private static volatile boolean metadataEnabled = true;
    private static volatile boolean metadataIncludeStats = true;
    private static volatile boolean metadataAutoExport = false;

    private RecordingConfig() {
    }

    public static void refresh() {
        maxRecordDuration = Math.max(60, CrpiSettings.maxRecordDuration);
        autoSave = CrpiSettings.recordAutoSave;
        compression = CrpiSettings.recordCompression;
        maxConcurrentReplays = Math.max(1, CrpiSettings.maxConcurrentReplays);
        defaultSpeed = clampSpeed(CrpiSettings.defaultReplaySpeed);
        folder = CrpiSettings.recordingsFolder == null || CrpiSettings.recordingsFolder.isEmpty()
            ? "recordings"
            : CrpiSettings.recordingsFolder.replaceAll("[^\\w\\-]", "_");
        tasEnabled = CrpiSettings.tasEnable;
        savestateLimit = Math.max(1, CrpiSettings.tasSavestateLimit);
        reverseSkipContainer = CrpiSettings.tasReverseSkipContainer;
        defaultGodmode = CrpiSettings.defaultGodmode;
        defaultGamemode = CrpiSettings.defaultGamemode == null ? "survival" : CrpiSettings.defaultGamemode;
        stateConfigPath = CrpiSettings.stateConfigPath == null || CrpiSettings.stateConfigPath.isEmpty()
            ? "states"
            : CrpiSettings.stateConfigPath.replaceAll("[^\\w\\-]", "_");
        filterDefaultMode = "whitelist".equalsIgnoreCase(CrpiSettings.filterDefaultMode) ? "whitelist" : "blacklist";
        filterMaxRules = Math.max(1, CrpiSettings.filterMaxRules);
        metadataEnabled = CrpiSettings.metadataEnabled;
        metadataIncludeStats = CrpiSettings.metadataIncludeStats;
        metadataAutoExport = CrpiSettings.metadataAutoExport;
    }

    public static int maxRecordDuration() {
        return maxRecordDuration;
    }

    public static boolean autoSave() {
        return autoSave;
    }

    public static boolean compression() {
        return compression;
    }

    public static int maxConcurrentReplays() {
        return maxConcurrentReplays;
    }

    public static double defaultSpeed() {
        return defaultSpeed;
    }

    public static String folder() {
        return folder;
    }

    public static double clampSpeed(double speed) {
        return Math.max(0.05, Math.min(10.0, speed));
    }

    public static boolean tasEnabled() {
        return tasEnabled;
    }

    public static int savestateLimit() {
        return savestateLimit;
    }

    public static boolean reverseSkipContainer() {
        return reverseSkipContainer;
    }

    public static boolean defaultGodmode() {
        return defaultGodmode;
    }

    public static String defaultGamemode() {
        return defaultGamemode;
    }

    public static String stateConfigPath() {
        return stateConfigPath;
    }

    public static String filterDefaultMode() {
        return filterDefaultMode;
    }

    public static int filterMaxRules() {
        return filterMaxRules;
    }

    public static boolean metadataEnabled() {
        return metadataEnabled;
    }

    public static boolean metadataIncludeStats() {
        return metadataIncludeStats;
    }

    public static boolean metadataAutoExport() {
        return metadataAutoExport;
    }
}
