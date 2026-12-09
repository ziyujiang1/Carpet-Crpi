# CRPI-ReplayBot 重构架构

> 基于 CRPI-FakePlayer 0.3.0 前置。ReplayBot 只负责录制/回放/TAS/时间轴/Seek/Reverse/Queue/Trigger/State；
> 攻击/挖掘/容器/移动/寻路实现全部委托给 CRPI-FakePlayer。

## 1. 分层与依赖

```text
CRPI-ReplayBot
    ↓ 只调用这四个入口
FakePlayerHandle / FakePlayerActions / FakePlayerControl / NavigationManager
    ↓
CRPI-FakePlayer
    ↓
Minecraft（1.21.11 + Carpet 1.4.194）
```

ReplayBot 禁止直接操作：

- `ServerPlayerEntity.attack()` / `interactionManager` / `ScreenHandler` / `actionPack`
- Carpet 内部实现（`EntityPlayerMPFake` 内部字段、`CarpetServer.settingsManager` 读写）
- 执行层 Mixin

保留的例外（**被动观察**，不修改世界）：

- 3 个录制 Mixin（`ServerPlayerRecorderMixin` / `ServerPlayerInteractionManagerRecorderMixin` / `ServerPlayNetworkHandlerRecorderMixin`）：录制时**捕获**玩家动作事件，是录制的必要前提，不执行任何行为
- `LivingEntityDamageMixin`：触发 onDamaged/onEntityHurt 触发器用
- 铜傀儡优化 Mixin（独立功能，与 Replay 无关）

## 2. 包结构

```text
com.crpi.replaybot/
├── ReplayBot.java                 # 核心 hub：init/tick/shutdown，持有各子系统
├── event/
│   ├── ReplayEventType.java       # 17 种事件类型
│   └── ReplayEvent.java           # (tick, type, CompoundTag data)
├── record/
│   ├── ReplayTimeline.java        # 事件序列 + 元数据（录制产物）
│   ├── ReplayRecorder.java        # 每 tick 采样 MOVE/LOOK + 接收 Mixin 推送的动作事件
│   └── RecordingSessions.java     # 多玩家录制会话管理（start/stop/cancel/status）
├── format/
│   ├── ReplayFile.java            # .rec v2 读写（header/meta/events/兼容层）
│   └── LegacyReader.java          # 旧 .rec v1 / .json 兼容读（复用 com.crpi.carpet.recorder.Recording*）
├── engine/
│   ├── ReplayEngine.java          # 单 bot 回放状态机：速度/循环/Seek/Reverse/Ramp/Step
│   ├── ReplayScheduler.java       # 每 tick 驱动所有 engine + trigger + queue
│   └── ReplayStatus.java          # LOADED/RUNNING/PAUSED/REVERSING/FINISHED
├── executor/
│   ├── ReplayAction.java          # 已解析的单个动作（目标/参数就绪）
│   ├── ReplayActor.java           # 接口：execute(ReplayAction)/navigation()/handle()
│   └── FakePlayerReplayActor.java # 实现：100% 走 CRPI-FakePlayer
├── tas/
│   ├── PlayerStateSnapshot.java   # 位置/旋转/生命/食物/背包/游戏模式/效果/姿态/潜行/冲刺/容器
│   └── TasController.java         # step/stepback/seek/reverse/save/load/states
├── trigger/
│   └── TriggerSystem.java         # onPlayerNear/onMobNear/onDamaged/onHealthBelow/onInterval
├── queue/
│   └── ReplayQueue.java           # add/remove/clear/repeat/random/weighted/start
├── state/
│   └── BotStateController.java    # god/gamemode/reset/apply（走 FakePlayerControl）
└── command/
    └── ReplayBotCommands.java     # /crpi rb 命令树
```

保留的旧包（数据格式 + 独立功能）：

```text
com.crpi.carpet.recorder.Recording / RecordingJson / ActionEvent / RecordingFrame /
                        RecordingMetadata / RecordingFilter / RecordingConfig  # 旧 .rec 数据格式（LegacyReader 用）
com.crpi.carpet.optimization.*    # 铜傀儡优化（与 Replay 无关）
com.crpi.carpet.mixin.*           # 观察 Mixin + 铜傀儡 Mixin
```

## 3. 执行链（回放一个事件）

```text
ReplayScheduler.tick(server)
    → ReplayEngine.advance()                    # 时间轴推进（speed/ramp/accumulator）
        → 帧应用：MOVE/LOOK → FakePlayerHandle 位置/朝向
        → ReplayEvent → ReplayAction 解析
    → FakePlayerReplayActor.execute(action)
        → ATTACK       → FakePlayerActions.of(bot).attack(entity).execute()
        → DIG          → FakePlayerActions.of(bot).dig(pos, dir).execute()
        → USE          → FakePlayerActions.of(bot).use(pos, dir).execute()
        → USE_ITEM     → FakePlayerActions.of(bot).useItem(hand).execute()
        → USE_RELEASE  → FakePlayerActions.of(bot).useRelease(hand, ticks).execute()
        → INTERACT     → FakePlayerActions.of(bot).interact(entity, hand).execute()
        → GUI_CLICK    → FakePlayerActions.of(bot).clickSlot(slot, btn, type).execute()
        → CLOSE_GUI    → FakePlayerActions.of(bot).closeGui().execute()
        → DROP_ITEM    → FakePlayerActions.of(bot).drop(hand, all).execute()
        → JUMP         → bot.control().jump()
        → SNEAK/SPRINT → bot.control().sneak/sprint(on)
        → NAVIGATION   → bot.navigation().gotoBlock/gotoNear/follow
        → CHAT         → bot.control().sendChatMessage(msg)
        → COMMAND      → bot.control().executeCommand(cmd)
        → INVENTORY    → bot.control().setHeldItem/giveItem（或 handle.inventory() 恢复）
```

## 4. ReplayEngine 状态机

```text
                    play/trigger
 LOADED ────────────────────────────────→ RUNNING ←─────────┐
    ↑                                       │ │  │            │
    │ stop() / 播完(loop=false)             │ │  └─ reverse() │
    │                                       │ │               │
    │                            pause()    │ │  seek/step    │
    └─ FINISHED ←── 播完 ←───────── PAUSED ←┘ └───────────────┤
                (自动)              ↑  step()/stepback()      │
                                   └──────────────────────────┘
                                   REVERSING（reverse=true 时 RUNNING 变体）
```

- 速度：`speed`（0.05-10.0）+ `ramp(start,end,duration)` 线性渐变
- 帧推进：`accumulator += speed`，`accumulator >= 1` 时 `advance()`（每 tick 上限 10 步）
- Reverse：仅回放 MOVE/LOOK（位置朝向倒带），动作跳过；`reverseSkipContainer` 时跳过容器事件
- Step/StepBack：强制 PAUSED 后前进/后退 n 帧
- Seek：直接跳 tick（钳制到 [0, size-1]）
- Loop：播完回起点（LOOP=true）或 FINISHED 并触发 Queue 下一个

## 5. .rec v2 文件格式

```
NBT root:
  header: { format:"crpi-replay-v2", version:2, created:long, author:string,
            botName:string, gameMode:string, durationTicks:int, eventCount:int }
  meta:   { ... }                       # 可选（复用 RecordingMetadata 结构）
  events: [ { t:int, ty:string, data:{...} }, ... ]   # ReplayEvent 列表
  savestates: [ { name, tick, ... } ]   # 可选：导出的 savestate
  compatibility: { source:"crpi-replaybot", sourceVersion:string, fakePlayer:"0.3.0" }
```

事件 data 键（CompoundTag）：

| 类型 | data 键 |
|---|---|
| MOVE | x(double) y z yaw(float) pitch |
| LOOK | yaw pitch |
| ATTACK / INTERACT_ENTITY | ex ey ez（实体坐标） |
| DIG / USE | x y z（BlockPos int）+ d（方向名） |
| GUI_CLICK | s(int slot) b(int button) at(动作名) |
| USE_RELEASE | ticks(int) hand(string) |
| JUMP / CLOSE_GUI | 无 |
| SNEAK / SPRINT | on(boolean) |
| DROP_ITEM | hand(string) all(boolean) |
| NAVIGATION | mode(goto/gotoNear/gotoAny/follow/followPath/stop) + x y z / near / target |
| INVENTORY_CHANGE | slot(int) item(string) count(int) |
| CHAT | msg(string) |
| COMMAND | cmd(string) |

## 6. 命令树 /crpi rb（≤4 层）

```text
/crpi rb record start <player>            stop <player>   cancel <player>   status
/crpi rb file list [page]                 info <file>      export <file>     rename <old> <new>   delete <file>
/crpi rb play <bot> <file>                pause <bot>      stop <bot>
/crpi rb seek <bot> <tick>                speed <bot> <speed> [ramp <to> <ticks>]
/crpi rb reverse <bot> [fromTick]         loop <bot> true|false
/crpi rb status <bot>
/crpi rb step <bot> [ticks]               stepback <bot> [ticks]
/crpi rb save <bot> <state>               load <bot> <state>        states <bot>
/crpi rb trigger add <bot> <event> [value] <recording>     remove <bot> <index>    list <bot>    clear <bot>
/crpi rb queue add <bot> <recording> [times|random|weighted]   remove <bot> <index>   clear <bot>   start <bot>   list <bot>
/crpi rb state apply <bot> <json-file>    reset <bot>   god <bot> true|false   gamemode <bot> <mode>
```

命令 → ReplayManager（ReplayBot hub）→ ReplayEngine/Executor → ReplayActor → CRPI-FakePlayer。命令层绝不触碰 Minecraft 实现。

## 7. API 设计（供其它 Mod）

```java
// 录制
ReplayRecorder r = RecordingSessions.start(server, botName);      // 开始录制
ReplayTimeline timeline = RecordingSessions.stop(botName, true);  // 停止并保存

// 回放
ReplayEngine engine = ReplayScheduler.play(server, botName, "file.rec");
engine.pause(); engine.seek(100); engine.setSpeed(2.0); engine.reverse(200);
engine.step(3); engine.stepBack(1); engine.setLoop(true);

// TAS
TasController tas = engine.tas();
tas.save("checkpoint1"); tas.load("checkpoint1"); tas.listStates();

// 触发器 / 队列
TriggerSystem.add(botName, "onHealthBelow:10", "flee.rec");
ReplayQueue.add(botName, "task1.rec", 2);
ReplayQueue.start(botName);

// 状态
BotStateController.god(botName, true);
BotStateController.gamemode(botName, "creative");

// 直接通过 FakePlayer 句柄操作（ReplayActor 接口）
FakePlayerHandle bot = FakePlayerAdapter.resolve(server, "bot1");
ReplayActor actor = new FakePlayerReplayActor(bot);
actor.execute(ReplayAction.attack(targetEntity));
```

## 8. 迁移方案

| 旧 | 新 |
|---|---|
| `com.crpi.carpet.recorder.ActionReplayer`（直接操作 interactionManager/attack/teleport） | `ReplayEngine` + `FakePlayerReplayActor`（全部走 FakePlayer） |
| `RecordingManager`（录制/回放/队列/触发混合体） | `RecordingSessions`（录制）+ `ReplayScheduler`（回放驱动）+ `ReplayQueue` + `TriggerSystem` 各司其职 |
| `CarpetIntegration`（读 Carpet rules/内部类） | `FakePlayerAdapter.resolve`（非假人返回 null）+ 环境查询走 `handle.world()` |
| `Savestate`（位置/朝向/手持） | `PlayerStateSnapshot`（全字段）+ 恢复走 Control API + `handle.inventory()` |
| `/crpi record|replay|queue|trigger|state|file` | `/crpi rb ...`（`/crpi profile|help` 保留） |
| 旧 .rec v1 / .json | `LegacyReader` 兼容读，新文件写 v2 |

## 9. 已知限制（重构后）

- 录制动作事件仍需观察 Mixin（被动捕获）；执行层零 Mixin
- 背包全量恢复依赖 `FakePlayerHandle.inventory()`（公开 API），状态效果恢复依赖 `handle.player()`（FakePlayer 未提供完整效果 API 前标注 TODO）
- 容器恢复：savestate 记录打开的容器，恢复时先 closeGui 再按需重开（Phase 2）
- Navigation 事件回放：录制时记录导航目标；回放用当前世界重新寻路（世界可能已变化）
