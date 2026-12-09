# CRPI Minecraft 26.3 — source migration status

This document records the source-only migration pass performed on the supplied WIP archive.
No Gradle task, Java compiler, remapper, or JAR packaging task was run.

## Changes in this pass

### 1. FakePlayer inventory and player API

- Migrated player `Inventory` access from Yarn-style `getStack` / `setStack` / `removeStack` / `markDirty` / `insertStack` to the 26.3 Mojang-mapped `getItem` / `setItem` / `removeItem` / `removeItemNoUpdate` / `setChanged` / `add` API.
- Removed direct reliance on legacy offhand/equipment array indices; hand swaps, offhand drops, and savestate restoration now use `Player.getItemInHand` / `setItemInHand`. Main-inventory iteration uses `Inventory.getContainerSize`.
- Updated inventory traversal to use `getContainerSize`.
- Updated open-menu access to `ServerPlayer.containerMenu`, and close operations to `closeContainer`.
- Updated entity sneak-state calls to `setShiftKeyDown` / `isShiftKeyDown`, head yaw to `setYHeadRot`, and status-effect collection operations to the modern names.
- Updated block/world operations in the navigation placement helper to `defaultBlockState`, `canSurvive`, `setBlock`, and `Block.UPDATE_ALL`.
- Updated loaded-chunk checks and BlockPos iteration/copy calls to Mojang-mapped names.
- Corrected container scanning to use `Container`, `BuiltInRegistries`, `ChestBlock.getBlockType`, and `DoubleBlockCombiner.BlockType`.

### 2. ReplayBot mixins

- Removed the `ServerPlayerAccessor` mixin: the required close operation is now a public `ServerPlayer.closeContainer()` call.
- Updated the packet-listener recorder mixin to obtain the player through `ServerGamePacketListenerImpl.getPlayer()` rather than shadowing a field whose access is implementation-sensitive.
- Moved attack recording from a `ServerPlayer#attack` injection (the method is inherited from `Player` in 26.3) to the actual `ServerGamePacketListenerImpl#handleAttack` packet handler.
- Kept the remaining recorder hooks on 26.3 Mojang-mapped method names and packet record accessors.
- Added a new 26.3 behavior mixin for `TransportItemsBetweenContainers`; it instruments the replacement behavior's `tick`, `pickUpItems`, and `putDownItem` methods for copper-golem profiling.

### 3. Copper golem behavior migration

Minecraft 26.3 replaces the old `MoveItemsTask` / `CopperGolemBrain` path with `TransportItemsBetweenContainers` and `CopperGolemAi`.
The active mixin config no longer references the old task. The legacy sources remain under `migration-reference/` for behavior reference only.

The new behavior mixin now ports the following parts against the 26.3 behavior API: idle target-scan throttling (cancels only the behavior tick, preserving its current target/state), shorter interaction and idle-cooldown constants, configurable pickup stack size, short-lived positive path-validation caching keyed by target and the golem's current block, and a no-pathfinding branch that suppresses walk-target issuance and interacts only with a nearby visible target. Profiler hooks remain observational.

The item-to-container placement cache is now ported with a fresh 26.3 `isTargetValidToPick` validation against live block entity, search area, visited positions, unreachable positions, block type, and lock state. Continuous placement now has a guarded callback-chain adaptation; it only re-enters placement when the same target remains active and the container still has a legal slot for the held item. This is source-adapted but not runtime-verified.

## Follow-up source pass (iteration 3)

- Implemented guarded continuous placement for the 26.3 behavior callback chain: after `doReachedTargetInteraction` completes, the mixin only re-enters `INTERACTING` / `PLACE_ITEM` when the same target container remains selected, the copper golem still holds an item, and a slot-level insertion check confirms that the exact item/components can still fit. This avoids blindly forcing a stale target or looping into a full/restricted container.
- Corrected the interaction-time constant hook to target `tick()`, where 26.3's `TARGET_INTERACTION_TIME` is consumed (the previous `onReachedTarget()` target was incorrect).
- Replaced remaining confirmed Mojang-mapping API drift found in the inspected source paths: `Player.isWithinBlockInteractionRange`, `Entity.setPos`, `Entity.setDeltaMovement`, `Vec3/Entity.distanceToSqr`, `LivingEntity.getUseItem` / `stopUsingItem`, `LivingEntity.startUsingItem`, `AABB`, and `PlayerList.getPlayers`.
- Added the missing `MemoryModuleType` import used by the destination-cache validation mixin.

## Remaining verification / known limitations

- This is a source migration pass, not a verified release. No compile or runtime test was performed, by request.
- The continuous-placement callback injection is source-adapted against the documented 26.3 method/field surface, but still needs actual Mixin application and in-game validation; do not treat it as runtime-proven.
- The Minecraft/Fabric/Carpet API surface is large; source-level names and method targets were checked against 26.3 Mojang-mapped references where available, but the complete project still requires a Java 25 + Gradle 9.8.0 source build and in-game tests before release.
- In particular, the complete FakePlayer action/control/navigation surface and ReplayBot replay/savestate paths still need a compiler-driven pass for any remaining 26.3 API mismatches.
- Mixin target application and callback descriptors have not been runtime-validated. If a target signature differs in the exact Fabric Minecraft artifact, Mixin application may still fail.
- Keep the legacy 1.21.11 mixins out of the active Mixin config.

## Packaging

The deliverable ZIP contains the complete workspace, including both modules, Gradle wrapper, Carpet dependency JAR supplied in the original archive, migration references, source changes, metadata, and this status document. The presence of the supplied Carpet dependency JAR does not mean this pass built either mod.

## Follow-up source pass (iteration 4)

- Corrected the damage observer to run at `hurtServer` RETURN and dispatch only when vanilla reports successful damage. This prevents rejected/immune damage attempts from firing `onDamaged` triggers.
- Routed successful damage events to both the current ReplayBot trigger engine and the retained Carpet recorder trigger engine. The workspace exposes both command systems, so notifying only one engine left the older `/crpi` trigger surface disconnected from damage events.
- This was a source-only correction. No Gradle, Java compiler, remapper, or JAR task was run.


## Follow-up source pass (iteration 5)

### FakePlayer control/navigation review
- Corrected `setHeldItem` so OFF_HAND updates the actual offhand equipment slot instead of overwriting the selected hotbar slot.
- Kept hand swapping on the player hand API and removed the now-unused selected-slot local.
- `moveToPath` now validates and snapshots every waypoint before replacing an existing control task; invalid/unloaded waypoints no longer partially replace an active move.
- `gotoBlock`, `gotoNear`, and `gotoAny` now reject null, invalid, or unloaded targets before constructing goals; `gotoNear` also rejects negative radii.
- `follow` now rejects null, dead, cross-world targets and negative follow distances.
- `followPath` validates the full same-height waypoint request before stopping the current navigation, avoiding destructive partial failure.
- Fixed follow-goal repathing: the first plan is allowed immediately, later replans are rate-limited, and the current path is retained while waiting for the cooldown.

### ReplayBot savestate review
- Savestates now capture and restore offhand plus all four armor slots separately from the main inventory container.
- Savestate restoration now teleports to the captured exact coordinates instead of flooring to a block and using the safety-constrained public control teleport helper.
- Saved entity pose is now restored when the enum value exists in the current runtime; unknown values are ignored safely.

### Verification boundary
- These are source-level correctness fixes based on the current workspace. No Java compilation, Gradle task, remapping, Mixin application, or in-game test was run, as requested.
- Replay savestates still do not capture dimension identity, experience, attributes, ender chest, cursor stack, container contents, or a reopenable container locator; any open menu is closed during restore because the original target cannot be reconstructed from the saved data.
- Explicit `followPath` remains same-height only. Full 3D waypoint traversal is not implemented by this pass.

## Follow-up source pass (iteration 6) — requested nine-point review

### 1. ReplayBot timestamps and event synchronization
- Observer events are stamped by `ReplayRecorder.addEvent` with the recorder's current tick index instead of retaining the placeholder tick supplied by mixins.
- Event NBT is copied when queued so later mutation cannot rewrite a recorded action.
- `finish()` now flushes pending observer events that arrived after the last player-tick sample; `isEmpty()` and `eventCount()` include pending events.
- Negative event ticks are clamped to zero at the event boundary.

### 2. ReplayQueue lifecycle and playback rules
- Queue state now distinguishes the active recording from pending entries. Repeat counts decrement on the selected active entry, not the queue head.
- Weighted selection chooses among positive-weight entries; otherwise explicitly random entries are selected randomly, falling back to FIFO.
- Listing places the active entry first and reports its remaining plays. Removing/clearing an active entry stops its engine; manual stop, replay replacement, and bot disconnect now clear the active queue slot without discarding pending entries.
- Fixed `ReplayScheduler.tick`: after queue advancement, the engine is removed only if it remains FINISHED. If the queue restarted that same engine with the next recording, it stays registered.

### 3. ReplayTimeline query optimization
- Added a lazily built tick-to-events index. `eventsAt(tick)` now performs indexed lookup rather than scanning the full event list on every playback tick.
- The public mutable `events` list remains compatible with existing readers/writers; add/set/remove/clear and iterator/sub-list mutations invalidate the index.
- Event order within an identical tick remains insertion order; duration is cached with the same invalidation lifecycle.

### 4. FakePlayer three-dimensional pathfinding
- `NavigationManager.followPath` now plans each explicit waypoint segment through A* rather than constructing same-height traverse-only movements. Vertical travel uses the existing ascend/descend/fall/parkour movement graph and the configured profile.
- Segment requests are validated and fully planned before replacing the current route; failed segment planning leaves the existing route intact.
- A* search radius now bounds vertical displacement as well as X/Z displacement.
- Replaced the collision-prone polynomial position key with a packed coordinate key shared by `PathNode` and `Favoring`. This also fixes the previous mismatch where `Favoring` generated a different key and its penalties were never found by `PathNode.hash()`.

### 5. FakePlayer control-task conflicts
- `ControlTask` movement/look requests now stop and release an existing `NavigationManager` before taking control.
- A* navigation requests release the per-player `ControlManager` task before taking control.
- Teleport cancels both control tasks and navigation. This prevents two independent tick registries from writing movement/rotation for the same fake player in one server tick.

### 6. Mixin static review
- Parsed all JSON resources and verified that all five active Mixin class names resolve to source files in the configured package.
- Confirmed the active config contains only the current recorder/damage/copper-golem mixins; legacy 1.21.11 mixins remain outside the active source set.
- Reviewed injection groups, cancellation paths, shadows/invokers, and constant hooks for obvious source-level inconsistencies. This is not a substitute for Mixin application: target descriptors, field visibility, injection counts, and callback ordering still need validation against the exact 26.3 runtime.

### 7. Copper golem final source adaptation
- Kept the 26.3 `TransportItemsBetweenContainers` replacement active and clarified the migration-reference note so it no longer incorrectly claims that the behavior port is absent.
- Existing scan throttling, placement-target live validation, short-lived positive path cache, interaction/cooldown constants, pickup sizing, no-pathfinding branch, guarded continuous placement, and profiler hooks remain source-adapted.
- No in-game behavior or performance claim is marked as verified.

### 8. Dependencies and metadata
- Added explicit Java `>=25` metadata and aligned the declared Fabric Loader minimum with the configured `0.20.1` baseline in both mods.
- Confirmed the supplied Carpet JAR declares mod id `carpet`, version `26.3+v260915`, Minecraft `>=26.3`, Fabric Loader `>=0.19.5`, and Java `>=25`.
- Replaced the inherited hard-coded `1.21.11` recording metadata value with `SharedConstants.getCurrentVersion().name()`.
- Updated `.rec` compatibility metadata to the current module versions and refreshed the primary module READMEs/build requirements for 26.3 / Java 25.
- Set the root Gradle wrapper script executable for Unix environments.

### 9. Packaging and verification
- Revalidated all 9 JSON files, 130 Java source files, the five active Mixin references, root wrapper files, and the configured Java/Gradle target values. Static validation reported zero JSON/metadata/reference errors.
- No compilation or Gradle task was run, honoring the source-only/no-compile constraint. The ZIP is therefore a source deliverable, not a verified binary release.


## Follow-up source pass (iteration 7) — replay lifecycle regression fixes

- Removed the second recorder sampling loop from `ReplayScheduler.tick`. The active `ServerPlayerRecorderMixin` already samples at the tail of each player tick; retaining both paths generated duplicate MOVE frames and advanced the replay timeline twice per server tick.
- Added a server-aware `ReplayQueue.start(botName, server)` entry point and wired the queue-start command to it. A queue can now create its own replay engine when no engine exists, including after a manual stop; the existing engine-reuse path remains in place for automatic queue advancement.
- Kept all changes source-only. No Gradle task, compiler, remapper, Mixin application, or in-game test was run.
- Hardened A* open-set handling: when a better route supersedes a queued node at the same coordinate, the stale higher-cost entry is now discarded when popped instead of consuming expansion/time budget.
- Removed the copper-golem mixin instance-field initializer and made its per-instance placement map lazy-initialized from the injection handler, avoiding reliance on mixin constructor initialization being merged into the target class.
- Added replay tick exception containment: a runtime failure stops and cleans up the failed engine, drops the failed active queue entry, and advances to the next pending entry when possible instead of escaping the scheduler tick.
