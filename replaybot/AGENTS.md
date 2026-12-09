# AGENTS.md

Fabric Carpet extension (Minecraft **1.21.11**, Carpet **1.4.194**). Two feature areas: (1) copper golem sorter optimization, (2) action recorder / replayer / TAS for Carpet fake players (record, replay, queue, event triggers, savestates, bot state control). Server-side only, no client code.

## Build & verify

- **Always set JDK 21 explicitly** — default `java` on this machine is Zulu 26 and breaks the toolchain:
  `$env:JAVA_HOME = "C:\Program Files\Zulu\zulu-21"; .\gradlew.bat build`
- javac output is GBK-garbled in the console; filter errors with `Select-String "\.java:|error:|BUILD"`.
- Do **not** write Java files via PowerShell `Set-Content` — it adds a UTF-8 BOM that breaks javac (`非法字符: '\ufeff'`). Use the write/edit tools, or `.NET WriteAllLines(..., UTF8Encoding($false))`.
- `gradlew build` can report **UP-TO-DATE while the jar is stale** (incremental cache trap — cost a full debug session). Use `clean build --no-daemon` and verify the jar's LastWriteTime actually changed.
- To inspect 1.21.11 sources: `gradlew genSources` → `.gradle/loom-cache/minecraftMaven/net/minecraft/minecraft-merged-*/...-sources.jar`. Intermediary class names come from `javap` on that jar.

## Runtime testing (established workflow)

- Test server: **D:\AiPEX\Survival** (MCDR-managed Fabric server, port 31000, RCON 31001, password `1234`). Do not use D:\AiPEX\technology (void world — bots fall out).
- Start: `cmd /c "powershell -ExecutionPolicy Bypass -File C:\Users\Administrator\AppData\Local\Temp\opencode\mcdr-run-survival.ps1"` (polls `server\logs\latest.log` for "Done ("). Stop: RCON `stop` (graceful) or `Stop-Process java` + delete `world\session.lock` before restart.
- Send commands via a PowerShell RCON client (see `rcon-*.ps1` in the same temp dir). Console output is GBK-garbled — judge by `Unknown/Incorrect` vs `[CRPI]` prefix, not by readable text.
- `/player bot1 spawn` is async — sleep ~5 s before follow-up commands, or you get "假人不在线".
- Recordings land in `world/recordings/` as `<Name>_<epochMillis>.rec`.
- Deploy = copy `build\libs\crpi-carpet-0.2.0.jar` → `D:\AiPEX\Survival\server\mods\`, kill java, restart. After mods were moved out for base-server testing, ensure the jar is back in mods before testing (98 mods loaded = jar present).

## Carpet extension rules (all hard-won, all required)

- **No `"carpet"` entrypoint in fabric.mod.json** — Carpet 1.4.194 ignores it. Implement `ModInitializer` and call `CarpetServer.manageExtension(this)` in `onInitialize()`.
- New-API `@Rule` (`carpet.api.settings.Rule`) **must not declare `validators`** — `ParsedRule` throws `IllegalArgumentException("Can't use legacy validators with new rules!")`. Use `options` + implicit strict whitelist.
- Language keys are mandatory (missing `.desc` = NPE at startup): `crpi-carpet.rule.<name>.name` / `.desc` / `.extra.0`, categories `crpi-carpet.category.<cat>`. Carpet does **not** auto-read extension lang files: implement `canHasTranslations(lang)` returning `Translations.getTranslationFromResourcePath("assets/crpi-carpet/lang/" + lang + ".json")`.
- Register rule observers via `SettingsManager.registerRuleObserver` in a static block; cache the `SettingsManager` singleton (`extensionSettingsManager()` is called repeatedly). Server load replays `.conf` values through observers for free.
- `registerCommands` overload Carpet calls: `(CommandDispatcher<ServerCommandSource>, CommandRegistryAccess)` (yarn; mojang `CommandBuildContext`). Extension rules are set via **`/crpi-carpet <rule> <value>`**, not `/carpet`.

## Command tree: Brigadier builder pitfalls (cost a full debug session)

- **Never chain `.then()` branches across a long fluent expression.** One missing `)` silently re-parents every following literal to the wrong node (step/stepback/reverse/save/loadstate ended up under `speed <bot>` — still compiles). Build each sub-command and attach it to a named builder variable, then `return builder;`.
- `.then(literal("x"))` alone on a line followed by `.executes(...)` on the next line attaches executes to the **parent**, not `x`. Write `.then(literal("x").executes(...))` in one chain.
- Runtime diagnostics: `help <cmd>` (RCON) prints the real runtime tree; `javap -c` shows the compiled tree. If they disagree, the server is running a different jar than the one you're inspecting. `Incorrect argument for command` = parse left unconsumed input; `Unknown or incomplete command` = literal/argument not matched.
- `StringArgumentType.string()` stops at `:` (not in the unquoted-char set). Never use a custom ArgumentType to work around this - see "Custom ArgumentType" section below; use word() + optional integer() and normalize internally.
- Player-name-keyed maps (replays, queues, triggers) must look up case-insensitively (`equalsIgnoreCase`) — fake players keep original case (`Bot1` vs `bot1`).

## Mixin discipline (two past crash bugs)

- **Static target method ⇒ static handler method.** An instance handler on a static target (`extractStack`) fails mixin apply → whole class fails to load → mob breaks.
- Verify every injection target after remap: constant-pool names in the built jar must exist in `minecraft-merged-intermediary-*/...jar` (path under `.gradle/caches/fabric-loom/minecraftMaven/`).
- Lambda methods keep `method_XXXXX` names in both yarn and intermediary — targetable directly (used for `CopperGolemBrain`'s `method_72485`).
- Shared state between mixins: `@Unique` field in a class mixin + `@Accessor` interface mixin; `(Accessor)(Object)entity` works at runtime.

## 1.21.11 API notes (verified in this codebase)

- `ServerCommandSource.hasPermissionLevel` gone → `CommandManager.ADMINS_CHECK.allows(source.getPermissions())`.
- `GameProfile` is a record: `name()` / `id()`; `ServerPlayerEntity.isGliding()`, `getEntityWorld()`.
- `NbtCompound`: `getInt(key, default)` / `getListOrEmpty` / `getCompoundOrEmpty`; `NbtElement.asString().orElse("")`; `GameMode.byId(String)`.
- Inventory: `getSelectedSlot()` / `setSelectedSlot(int)`; `TypeFilter.instanceOf(...)`; `Scoreboard.addScoreHolderToTeam`; saves via `WorldSavePath.ROOT` + `MinecraftServer.getSavePath`.
- Copper golem hooks (intermediary `class_11568` = MoveItemsTask, `class_11574` = CopperGolemBrain):
  `tick` = `method_72399`, `tickInteracting` = `method_72416`, `cooldown` = `method_72449`, `extractStack` = `method_72426`, `findStorage` = `method_74957`, `canNavigateTo` = `method_74958`, `takeStack` = `method_72437`, `placeStack` = `method_72441`, `resetVisitedPositions` = `method_72403`, `invalidateTargetStorage` = `method_72434`; fields `interactionTicks` = `field_61244`, `navigationState` = `field_61242`, `targetStorage` = `field_61241`.

## Architecture

- `CrpiCarpetExtension` — entry point (ModInitializer + CarpetExtension), wires ticks/server lifecycle.
- `CrpiSettings` — all 20 `@Rule`s (3 copper-golem: `copperGolemSorterSpeed`/`copperGolemProfiler`/`copperGolemNoPathfinding`; 17 recorder/replayer/TAS rules). `CrpiReference` — ids/categories. `rule/RuleManager` — observer logic.
- `optimization/` — `MoveItemsTaskMixin` (speed-up hooks), `ScanCache`, `GolemProfiler` + `GolemStats` (`/crpi profile`), `SpeedConfig`.
- `recorder/` — recording/replay engine: `ActionRecorder`/`ActionReplayer`/`RecordingManager` (replays, queues, triggers hub), `BotStateManager` (godmode/gamemode/glow per fake player), `TriggerSystem` (event → recording, `onInterval:200` style), `Savestate`, `RecordingFilter`, `RecordingMetadata`, `CarpetIntegration` (fake-player API via Carpet internals), `RecordingJson` (legacy `.json` read compat).
- `command/CrpiCommands` — `/crpi` family: `record|file|replay|state|trigger|queue|profile|help` (register via `CrpiCommands.register(dispatcher)`).
- `mixin/` — 3 recorder mixins (`ServerPlayerRecorderMixin`, `ServerPlayerInteractionManagerRecorderMixin`, `ServerPlayNetworkHandlerRecorderMixin`) + 2 golem mixins + `LivingEntityDamageMixin` + accessors.

## Versions

- `gradle.properties`: yarn `1.21.11+build.6`, loader `0.19.3`, carpet `1.4.194` (Modrinth maven). No Fabric API. Bump `mod_version` (now 0.2.0) when features land.
- Carpet source reference in-repo: `fabric-carpet-1.4.194/`.

## Custom ArgumentType: DO NOT use (breaks vanilla clients)

- A custom Brigadier ArgumentType must be registered in Registries.COMMAND_ARGUMENT_TYPE (private ArgumentTypes.register, needs @Invoker mixin) or EVERY real player join fails with "Unrecognized argument type" (fake players never get the command tree, so RCON testing won't catch it).
- Even with the serializer registered, the entry lives in a BUILTIN registry, so the client must have the same entry -> the mod can no longer be server-only. Decision: avoid custom argument types entirely.
- Pattern for values with special chars (used for trigger events): vanilla word() + optional integer() args, normalize internally (onInterval 200 -> "onInterval:200"). Keep old colon strings in data files valid (TriggerSystem.validEvent splits on ':').
- fabric.mod.json is environment "server" - clients without the mod must be able to join, so the command tree may only contain vanilla argument types.
