# Migration reference sources

This folder preserves legacy source files from the 1.21.11 implementation for behavioral comparison only. They are intentionally outside active source sets and must not be added to the 26.3 Mixin configuration unchanged.

The old copper-golem `MoveItemsTask` / `CopperGolemBrain` implementation was replaced in Minecraft 26.3 by `TransportItemsBetweenContainers` and `CopperGolemAi`. The active 26.3 source now contains a replacement mixin for scan throttling, validated placement-target caching, short-lived positive path-validation caching, interaction/cooldown timing, pickup stack sizing, no-pathfinding behavior, continuous placement guarding, and profiling hooks.

The replacement is **source-adapted but not runtime-verified**. Keep these legacy files as reference material; do not interpret this directory as the active implementation or as evidence that the new mixin has been applied successfully.
