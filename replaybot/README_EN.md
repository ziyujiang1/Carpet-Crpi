# CRPI Carpet

> **26.3 source-port status:** this repository is a Java 25 / Minecraft 26.3 source migration. The current archive has not been compiled or runtime-tested; consult `MIGRATION-STATUS-26.3.md` in the workspace before treating it as a release.
[![Minecraft](https://img.shields.io/badge/Minecraft-26.3-62B47A?style=flat-square)]()
[![Carpet](https://img.shields.io/badge/Carpet-26.3+v260915-4A90D9?style=flat-square)]()
[![Mod Loader](https://img.shields.io/badge/Loader-Fabric-8b6b9c?style=flat-square)]()
[![License](https://img.shields.io/badge/License-MIT-yellow?style=flat-square)]()
[![Version](https://img.shields.io/badge/Version-0.2.0+26.3-orange?style=flat-square)]()

CRPI Carpet is a Fabric Carpet extension that provides two modules: **copper golem sorter optimization** and **action recording / replay / TAS tools for Carpet fake players**. It is fully server-side (`environment: "server"`); **no client installation is required**.

## Features

### Copper Golem Sorter Optimization

- Tiered speed-up (`copperGolemSorterSpeed`): adjustable interaction frequency, cooldown, scan throttling, target caching and stack multiplier, with an `auto` mode that adapts to server TPS
- Stationary mode (`copperGolemNoPathfinding`): disables pathfinding entirely; golems only interact with containers within 3 blocks, ideal for fixed-position sorters
- Profiling (`/crpi profile`): per-golem pickup / placement / scan / cooldown statistics, toggleable at runtime

### Action Recording & Replay

- Record and replay every action of a Carpet fake player (mining, placing, attacking, container interactions, etc.)
- Playback controls: pause, speed (0.05x–10x), speed ramps, looping, seeking
- TAS tooling: frame stepping / stepping back, reverse playback, savestates
- Play queues: play multiple recordings back-to-back with repeat counts
- Event triggers: auto-play recordings on player proximity, health thresholds, damage taken, or timers
- Fake player state control: godmode, invisibility, locked gamemode, glowing outlines, with persistence
- Selective recording filters and recording metadata

## Requirements

| Dependency | Version |
|---|---|
| Minecraft | 26.3 |
| Fabric Loader | 0.20.1 |
| Carpet Mod | 26.3+v260915 |
| Java | 25 |

## Installation

1. Download `crpi-carpet-0.2.0+26.3.jar` from Releases
2. Place it into the server's `mods/` directory
3. Start the server and run `/crpi-carpet list` — all 20 rules should be listed

## Quick Start

```mcfunction
/player bot1 spawn
/crpi record start bot1
/crpi record stop bot1
/crpi replay load Bot1_<timestamp>.rec bot1
/crpi replay start bot1
```

Play queues and event triggers:

```mcfunction
/crpi queue bot1 add patrol.rec 3
/crpi queue bot1 start

/crpi trigger bot1 add onPlayerNear 10 welcome.rec
/crpi state godmode bot1 true
```

## Rules

Extension rules are set with `/crpi-carpet <rule> <value>` (note: not `/carpet`).

### Copper Golem (3 rules)

| Rule | Default | Description |
|---|---|---|
| `copperGolemSorterSpeed` | `0` | Tiered speed-up; `0` is vanilla, `auto` adapts to TPS (tiers 1-8) |
| `copperGolemProfiler` | `false` | Per-golem metrics collection, toggleable at runtime |
| `copperGolemNoPathfinding` | `false` | Disable pathfinding; interact only with containers within 3 blocks |

### Recording / Replay (17 rules)

| Rule | Default | Description |
|---|---|---|
| `maxRecordDuration` | `3600` | Maximum recording duration in seconds |
| `recordAutoSave` | `true` | Auto-save when recording stops |
| `recordCompression` | `true` | Write compressed NBT (`.rec`) |
| `recordingsFolder` | `recordings` | Recording directory (relative to world folder) |
| `maxConcurrentReplays` | `5` | Maximum concurrent replays |
| `defaultReplaySpeed` | `1.0` | Default playback speed (0.1x–5.0x) |
| `tasEnable` | `true` | Master switch for TAS controls (stepping, savestates, reverse) |
| `tasSavestateLimit` | `50` | Maximum savestates per fake player |
| `tasReverseSkipContainer` | `true` | Skip container interactions during reverse playback |
| `defaultGodmode` | `false` | Fake players are invulnerable by default |
| `defaultGamemode` | `survival` | Default gamemode for fake players |
| `stateConfigPath` | `states` | Fake player state config directory |
| `filterDefaultMode` | `blacklist` | Default recording filter mode |
| `filterMaxRules` | `20` | Maximum filter rules per recording session |
| `metadataEnabled` | `true` | Embed metadata in recordings |
| `metadataIncludeStats` | `true` | Include action statistics in metadata |
| `metadataAutoExport` | `false` | Auto-export metadata when recording stops |

## Commands

```
/crpi record start|stop|stopall|cancel|status|filter ...
/crpi file list|info|compare|export|delete|rename ...
/crpi replay load|start|pause|stop|speed|step|stepback|reverse|save|loadstate|states|loop|seek|status ...
/crpi state godmode|invisible|collision|gamemode|glowing|apply|reset ...
/crpi trigger <bot> add|list|remove|clear ...
/crpi queue <bot> add|list|remove|clear|start ...
/crpi profile [on|off|reset]
```

Full rule details, command reference, trigger event types and example workflows are documented in [docs/功能文档.md](docs/功能文档.md) (Chinese).

## Notes

- Replay only works with Carpet fake players (spawned via `/player`) and requires Carpet's `commandPlayer` rule
- All `/crpi` commands require OP permission
- Command feedback and help text are currently in Chinese
- Do not test fake players in void worlds — they will fall out of the world

## Building

JDK 25 is required (newer JDKs may fail the build):

```
gradlew.bat build
```

The output jar is written to `build/libs/`. Remember to bump `mod_version` in `gradle.properties` before publishing a release.

## License

This project is open-sourced under the [MIT License](LICENSE).
