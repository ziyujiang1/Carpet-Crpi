package com.crpi.coppergolem;

import carpet.api.settings.Rule;
import carpet.api.settings.RuleCategory;

public final class CrpiSettings {
    @Rule(categories = {RuleCategory.OPTIMIZATION, RuleCategory.CREATIVE, CrpiReference.CATEGORY_COPPER_GOLEM}, options = {"0", "1", "2", "4", "8", "16", "32", "auto"})
    public static String copperGolemSorterSpeed = "0";

    @Rule(categories = {RuleCategory.COMMAND, RuleCategory.CREATIVE, CrpiReference.CATEGORY_COPPER_GOLEM})
    public static boolean copperGolemProfiler = false;

    @Rule(categories = {RuleCategory.OPTIMIZATION, RuleCategory.CREATIVE, CrpiReference.CATEGORY_COPPER_GOLEM})
    public static boolean copperGolemNoPathfinding = false;
}
