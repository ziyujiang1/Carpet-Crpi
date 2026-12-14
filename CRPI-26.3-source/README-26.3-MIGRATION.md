# CRPI Copper Golem — Minecraft 26.3

This source workspace contains only the copper-golem sorter optimization module (`coppergolem/`). FakePlayer, ReplayBot, recorder/TAS functionality, their mixins, source trees, and their project dependencies have been removed.

## Build configuration
- Minecraft 26.3
- Java 25
- Gradle wrapper 9.8.0
- Fabric Loader 0.20.1
- Fabric Loom 1.19-SNAPSHOT (Minecraft 26.1+ non-obfuscated plugin)
- Fabric Carpet 26.3 (resolved automatically from the Modrinth Maven repository)

The module depends only on Fabric Loader, Minecraft and Carpet. It does not depend on CRPI-FakePlayer or any bot/replay mod.

## Copper golem features retained
- Copper golem `TransportItemsBetweenContainers` behavior mixin.
- Configurable sorter speed (`copperGolemSorterSpeed`), profiler (`copperGolemProfiler`) and no-pathfinding mode (`copperGolemNoPathfinding`).
- Item-to-container placement cache, short-lived positive target validation cache, continuous-placement guard and profiler metrics.

## Dependency resolution

For Minecraft 26.1 and newer, the module uses standard Gradle `implementation` configurations for Fabric Loader and Carpet, following Fabric Loom's non-obfuscated workflow.

Carpet is declared as a normal Fabric mod dependency using its published Modrinth Maven coordinate (`maven.modrinth:TQTTVgYE:yt9oDFOj`). Gradle downloads it automatically; no manually supplied JAR or `libs/` directory is needed. The built mod still requires Carpet to be installed in the game. No FakePlayer, ReplayBot, or other CRPI prerequisite mod is required.

## Verification

Source and build configuration were reviewed. A full Gradle build, Mixin application and in-game test have not been completed in this environment; validate with Java 25 before release.
