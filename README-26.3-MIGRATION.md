# CRPI Minecraft 26.3 — source workspace

This is a **source-only WIP migration package**, not a verified release. It contains two Fabric server-side modules:

- `fakeplayer/` — CRPI-FakePlayer `0.3.1+26.3`
- `replaybot/` — CRPI Carpet / ReplayBot `0.2.0+26.3`

## Workspace and dependencies

The root Gradle project builds both subprojects. ReplayBot depends on FakePlayer through `implementation project(':fakeplayer')`. Both subprojects receive the shared Minecraft, Fabric Loader and supplied Carpet dependency from the root build.

| Component | Configured target |
|---|---|
| Minecraft | 26.3 |
| Java toolchain / release | 25 |
| Gradle wrapper | 9.6.0 |
| Fabric Loader | 0.20.1 |
| Fabric Loom | 1.19-SNAPSHOT |
| Carpet | 26.3+v260915 (supplied JAR in `libs/`) |

The root wrapper is `./gradlew` (Windows: `gradlew.bat`).

## Source work in this package

See `MIGRATION-STATUS-26.3.md` for the detailed change log. The latest source-only pass covers:

1. ReplayBot event timestamp synchronization and pending-event flush on finish.
2. ReplayQueue active-entry/repeat lifecycle and scheduler retention when advancing to the next recording.
3. ReplayTimeline tick-indexed event lookup with mutation-aware invalidation.
4. Three-dimensional explicit waypoint routing through the A* movement graph, including bounded vertical search and corrected position keys.
5. Mutual exclusion between FakePlayer ControlTask and NavigationManager movement ownership.
6. Static Mixin configuration/reference audit; target descriptors still require runtime validation.
7. Copper golem behavior adaptation against `TransportItemsBetweenContainers`.
8. Fabric metadata, Java/Loader requirements, wrapper and source metadata review.

## Verification boundary

No Gradle build, Java compilation, remapping, Mixin application, JAR packaging, dedicated-server launch, or in-game test was run in this pass. The archive is a complete source workspace, not a compiled mod release. In particular, Mixin target descriptors and the copper-golem callback/state transitions must be validated against the exact 26.3 runtime before production use.

The supplied Carpet JAR is a dependency input; it is not a build result. Java 25 and Gradle 9.6.0 are the configured target toolchain. If the local environment cannot provide them, do not treat a failed or skipped build as a successful verification.
