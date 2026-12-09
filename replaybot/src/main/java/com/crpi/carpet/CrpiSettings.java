package com.crpi.carpet;

import carpet.api.settings.Rule;
import carpet.api.settings.RuleCategory;

public class CrpiSettings {
    @Rule(
        categories = {RuleCategory.OPTIMIZATION, RuleCategory.CREATIVE, CrpiReference.CATEGORY_COPPER_GOLEM},
        options = {"0", "1", "2", "4", "8", "16", "32", "auto"}
    )
    public static String copperGolemSorterSpeed = "0";

    @Rule(
        categories = {RuleCategory.COMMAND, RuleCategory.CREATIVE, CrpiReference.CATEGORY_COPPER_GOLEM}
    )
    public static boolean copperGolemProfiler = false;

    @Rule(
        categories = {RuleCategory.OPTIMIZATION, RuleCategory.CREATIVE, CrpiReference.CATEGORY_COPPER_GOLEM}
    )
    public static boolean copperGolemNoPathfinding = false;

    @Rule(
        categories = {RuleCategory.SURVIVAL, RuleCategory.FEATURE, CrpiReference.CATEGORY_RECORDER}
    )
    public static int maxRecordDuration = 3600;

    @Rule(
        categories = {RuleCategory.SURVIVAL, RuleCategory.FEATURE, CrpiReference.CATEGORY_RECORDER}
    )
    public static boolean recordAutoSave = true;

    @Rule(
        categories = {RuleCategory.SURVIVAL, RuleCategory.FEATURE, CrpiReference.CATEGORY_RECORDER}
    )
    public static boolean recordCompression = true;

    @Rule(
        categories = {RuleCategory.SURVIVAL, RuleCategory.FEATURE, CrpiReference.CATEGORY_RECORDER}
    )
    public static int maxConcurrentReplays = 5;

    @Rule(
        categories = {RuleCategory.SURVIVAL, RuleCategory.FEATURE, CrpiReference.CATEGORY_RECORDER}
    )
    public static double defaultReplaySpeed = 1.0;

    @Rule(
        categories = {RuleCategory.SURVIVAL, RuleCategory.FEATURE, CrpiReference.CATEGORY_RECORDER}
    )
    public static String recordingsFolder = "recordings";

    @Rule(
        categories = {RuleCategory.SURVIVAL, RuleCategory.FEATURE, CrpiReference.CATEGORY_RECORDER}
    )
    public static boolean tasEnable = true;

    @Rule(
        categories = {RuleCategory.SURVIVAL, RuleCategory.FEATURE, CrpiReference.CATEGORY_RECORDER}
    )
    public static int tasSavestateLimit = 50;

    @Rule(
        categories = {RuleCategory.SURVIVAL, RuleCategory.FEATURE, CrpiReference.CATEGORY_RECORDER}
    )
    public static boolean tasReverseSkipContainer = true;

    @Rule(
        categories = {RuleCategory.SURVIVAL, RuleCategory.FEATURE, CrpiReference.CATEGORY_RECORDER}
    )
    public static boolean defaultGodmode = false;

    @Rule(
        categories = {RuleCategory.SURVIVAL, RuleCategory.FEATURE, CrpiReference.CATEGORY_RECORDER},
        options = {"survival", "creative", "adventure", "spectator"}
    )
    public static String defaultGamemode = "survival";

    @Rule(
        categories = {RuleCategory.SURVIVAL, RuleCategory.FEATURE, CrpiReference.CATEGORY_RECORDER}
    )
    public static String stateConfigPath = "states";

    @Rule(
        categories = {RuleCategory.SURVIVAL, RuleCategory.FEATURE, CrpiReference.CATEGORY_RECORDER},
        options = {"blacklist", "whitelist"}
    )
    public static String filterDefaultMode = "blacklist";

    @Rule(
        categories = {RuleCategory.SURVIVAL, RuleCategory.FEATURE, CrpiReference.CATEGORY_RECORDER}
    )
    public static int filterMaxRules = 20;

    @Rule(
        categories = {RuleCategory.SURVIVAL, RuleCategory.FEATURE, CrpiReference.CATEGORY_RECORDER}
    )
    public static boolean metadataEnabled = true;

    @Rule(
        categories = {RuleCategory.SURVIVAL, RuleCategory.FEATURE, CrpiReference.CATEGORY_RECORDER}
    )
    public static boolean metadataIncludeStats = true;

    @Rule(
        categories = {RuleCategory.SURVIVAL, RuleCategory.FEATURE, CrpiReference.CATEGORY_RECORDER}
    )
    public static boolean metadataAutoExport = false;
}
