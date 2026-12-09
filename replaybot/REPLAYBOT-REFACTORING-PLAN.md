# 目标

请作为一名资深 Minecraft Fabric / Carpet / Bot 框架架构师，帮助我重构 **CRPI-ReplayBot**。

已有项目：

- **CRPI-FakePlayer**
  - Minecraft 1.21.11
  - Carpet 1.4.194
  - Fabric
  - 纯服务端
  - 无新线程
  - 无 Mixin
  - 所有行为运行于主线程 Tick

CRPI-FakePlayer 已经提供：

## Action API

```java
attack()
dig()
use()
useItem()
interact()
clickSlot()
closeGui()
drop()
useRelease()
```

---

## Control API

```java
moveTo()
lookAt()
jump()
sneak()
sprint()
teleportTo()

getHeldItem()
setHeldItem()
giveItem()

mount()
dismount()

setHealth()
setFoodLevel()
setGameMode()

executeCommand()
sendChatMessage()
```

---

## Navigation API

```java
gotoBlock()
gotoNear()
gotoAny()
follow()
followPath()

pause()
resume()
stop()
repath()
```

特点：

- A* 寻路
- Carpet Action Pack 原生物理
- 8 种 Movement
- 自动重规划
- 卡住检测
- 20ms 预算
- 不加载区块

---

# 重构目标

将：

```text
CRPI-ReplayBot
    ↓
直接操作 Minecraft / Carpet
```

改为：

```text
CRPI-ReplayBot
    ↓
CRPI-FakePlayer API
    ↓
Minecraft
```

ReplayBot 不允许：

```text
ServerPlayerEntity.attack()
ScreenHandler
ActionPack
MiningSession
Carpet 内部实现
Mixin
```

ReplayBot 只允许调用：

```java
FakePlayerHandle
FakePlayerActions
FakePlayerControl
NavigationManager
```

---

# ReplayBot 新职责

ReplayBot 只负责：

```text
录制
回放
TAS
时间轴
Seek
Reverse
Queue
Trigger
State
```

ReplayBot 不负责：

```text
攻击实现
挖掘实现
容器实现
移动实现
寻路实现
```

全部交给：

```text
CRPI-FakePlayer
```

---

# Replay 数据结构

不要直接序列化：

```java
AttackAction
DigAction
UseAction
```

而使用：

```java
ReplayEvent
```

例如：

```java
public class ReplayEvent {

    long tick;

    ReplayEventType type;

    CompoundTag data;
}
```

---

ReplayEventType：

```java
MOVE
LOOK

ATTACK
DIG
USE
USE_ITEM
USE_RELEASE

INTERACT_ENTITY

GUI_CLICK
CLOSE_GUI

DROP_ITEM

JUMP
SNEAK
SPRINT

NAVIGATION

INVENTORY_CHANGE
CHAT
COMMAND
```

---

# Replay 执行层

设计：

```text
ReplayEngine
    ↓
ReplayScheduler
    ↓
ReplayExecutor
    ↓
ReplayActor
    ↓
CRPI-FakePlayer
```

接口：

```java
public interface ReplayActor {

    ActionResult execute(ReplayAction action);

    NavigationManager navigation();

    FakePlayerHandle handle();
}
```

实现：

```java
FakePlayerReplayActor
```

---

# TAS 模式

支持：

```text
pause
resume

step
stepback

seek

reverse

speed

speed ramp

loop

savestate
loadstate
```

---

# Savestate

建议新增：

```java
PlayerStateSnapshot
```

包含：

```text
Position
Rotation
Health
Food
Inventory
GameMode
Effects
Pose
Sneaking
Sprinting
Container
```

---

# 重点任务

请帮助我设计：

---

## 1. ReplayBot 新架构

输出：

```text
包结构
类图
模块关系
依赖关系
```

---

## 2. Replay 文件格式

设计：

```text
.rec v2
ReplayEvent
Metadata
Savestate
Compatibility
```

---

## 3. Replay Engine

设计：

```text
Timeline
Scheduler
Executor
Queue
Reverse
Seek
Loop
```

---

## 4. TAS 系统

设计：

```text
Step
StepBack
Reverse
Savestate
Interpolation
```

---

## 5. Trigger 系统

支持：

```text
onPlayerNear
onMobNear
onDamage
onHealthBelow
onInterval
```

---

## 6. Queue 系统

支持：

```text
add
remove
clear
repeat
random
weighted
```

---

# 命令系统重构

当前：

```text
/crpi replay
/crpi record
/crpi queue
/crpi trigger
/crpi state
```

重构为：

```text
/crpi rb
```

---

设计完整命令树：

---

## 录制 

```text
/crpi rb record start <player>
/crpi rb record stop <player>
/crpi rb record cancel <player>
/crpi rb record status
```

---

## 文件

```text
/crpi rb file list
/crpi rb file info <file>
/crpi rb file export <file>
/crpi rb file rename
/crpi rb file delete
```

---

## 回放

```text
/crpi rb play <bot>
/crpi rb pause <bot>
/crpi rb stop <bot>

 /crpi rb seek <bot> <tick>

 /crpi rb speed <bot> <speed>

 /crpi rb reverse <bot>

 /crpi rb loop <bot> true|false

 /crpi rb status <bot>
```

---

## TAS

```text
/crpi rb step <bot> [tick]

/crpi rb stepback <bot> [tick]

/crpi rb save <bot> <state>

 /crpi rb load <bot> <state>

 /crpi rb states <bot>
```

---

## Trigger

```text
/crpi rb trigger add
/crpi rb trigger remove
/crpi rb trigger list
/crpi rb trigger clear
```

---

## Queue

```text
/crpi rb queue add
/crpi rb queue remove
/crpi rb queue clear
/crpi rb queue start
```

---

## State

```text
/crpi rb state apply
/crpi rb state reset
/crpi rb state god
/crpi rb state gamemode
```

---

# 命令设计原则

1. 全部挂载：

```text
/crpi rb
```

2. 命令树层级不超过：

```text
4层
```

3. 补全友好

4. Brigadier 类型安全

5. 命令只调用：

```text
Replay API
```

禁止：

```text
命令 → Minecraft实现
```

应为：

```text
Command
    ↓
ReplayManager
    ↓
ReplayEngine
    ↓
ReplayActor
    ↓
FakePlayer
```

---

请输出：

- 完整架构
- 类设计
- 包结构
- 命令树
- 状态机
- Replay 数据格式
- 迁移方案
- API 设计
- 示例代码

目标：

构建：

```text
CRPI-FakePlayer
    ↓
CRPI-ReplayBot
    ↓
未来 AI / TAS / Builder / PVP 系统
```
