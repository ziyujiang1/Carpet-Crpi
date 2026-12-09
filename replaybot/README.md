# CRPI Carpet

> **26.3 source-port status:** this repository is a Java 25 / Minecraft 26.3 source migration. The current archive has not been compiled or runtime-tested; consult `MIGRATION-STATUS-26.3.md` in the workspace before treating it as a release.
[![Minecraft](https://img.shields.io/badge/Minecraft-26.3-62B47A?style=flat-square)]()
[![Carpet](https://img.shields.io/badge/Carpet-26.3+v260915-4A90D9?style=flat-square)]()
[![Mod Loader](https://img.shields.io/badge/Loader-Fabric-8b6b9c?style=flat-square)]()
[![License](https://img.shields.io/badge/License-MIT-yellow?style=flat-square)]()
[![Version](https://img.shields.io/badge/Version-0.2.0+26.3-orange?style=flat-square)]()

CRPI Carpet 是一个 Fabric Carpet 扩展模组，包含两个功能模块：**铜傀儡分类优化**与**假人录制 / 回放 / TAS 工具（ReplayBot）**。纯服务端实现，**客户端无需安装**（`environment: "server"`）。

## 架构：ReplayBot 基于 CRPI-FakePlayer

```text
CRPI-ReplayBot（录制/回放/TAS/时间轴/Seek/Reverse/Queue/Trigger/State）
    ↓ 只调用
FakePlayerHandle / FakePlayerActions / FakePlayerControl / NavigationManager
    ↓
CRPI-FakePlayer（攻击/挖掘/容器/移动/寻路实现）
    ↓
Minecraft
```

- ReplayBot **不实现**任何行为：攻击/挖掘/容器/移动/寻路全部委托 CRPI-FakePlayer（依赖 `crpi-fakeplayer >= 0.3.1`）
- 执行层零 Mixin；仅保留被动**录制观察** Mixin（捕获玩家动作事件）与铜傀儡 Mixin
- 详见 [docs/REPLAYBOT-ARCHITECTURE.md](docs/REPLAYBOT-ARCHITECTURE.md)（包结构/状态机/.rec v2 格式/迁移方案）

## 功能特性

### 铜傀儡分类优化

- 分级加速（`copperGolemSorterSpeed`）：交互频率、冷却时间、扫描节流、目标缓存、堆叠倍率多档可调，支持 `auto` 按服务器 TPS 自适应
- 站桩模式（`copperGolemNoPathfinding`）：禁用寻路，仅与 3 格内箱子交互，适合固定分类器
- 性能分析（`/crpi profile`）：每个铜傀儡的拾取 / 放置 / 扫描 / 冷却统计，可运行时开关

### ReplayBot：录制 / 回放 / TAS

- 录制 / 回放 Carpet 假人的全部动作（挖掘、放置、攻击、容器操作等，17 种 ReplayEvent 类型）
- 播放控制：暂停、调速（0.05x–10x）、速度渐变（ramp）、循环、Seek 跳转
- TAS 工具：逐帧步进 / 回退、倒放、全字段存档点（PlayerStateSnapshot）
- 播放队列：顺序 / 重复 / 随机 / 加权
- 事件触发器：onPlayerNear / onMobNear / onDamaged / onHealthBelow / onInterval
- 假人状态控制：无敌、游戏模式、重置
- `.rec v2` 文件格式 + 旧 `.rec v1` / `.json` 兼容读取

## 环境要求

| 依赖 | 版本 |
|---|---|
| Minecraft | 26.3 |
| Fabric Loader | 0.20.1 |
| Carpet Mod | 26.3+v260915 |
| CRPI-FakePlayer | >= 0.3.1+26.3 |
| Java | 25 |

## 安装

1. 下载 `crpi-carpet-0.2.0+26.3.jar` 与 `crpi-fakeplayer-0.3.1+26.3.jar`（见 Releases）
2. 都放入服务器 `mods/` 目录
3. 启动服务器，输入 `/crpi-carpet list`，能列出 20 条规则即安装成功

## 快速上手

```mcfunction
/player bot1 spawn
/crpi rb record start bot1
/crpi rb record stop bot1
/crpi rb play bot1 Bot1_<时间戳>.rec
/crpi rb status bot1
```

队列连播与事件触发：

```mcfunction
/crpi rb queue add bot1 patrol.rec 3
/crpi rb queue start bot1

/crpi rb trigger add bot1 onPlayerNear 10 welcome.rec
/crpi rb state god bot1 true
```

## 规则

扩展规则通过 `/crpi-carpet <规则名> <值>` 设置（注意不是 `/carpet`）。

### 铜傀儡（3 条）

| 规则 | 默认值 | 说明 |
|---|---|---|
| `copperGolemSorterSpeed` | `0` | 分级加速；`0` 为原版，`auto` 按 TPS 自适应（1-8 档） |
| `copperGolemProfiler` | `false` | 每傀儡指标收集，可运行时切换 |
| `copperGolemNoPathfinding` | `false` | 禁用寻路，站桩交互 3 格内箱子 |

### 录制 / 回放（17 条）

| 规则 | 默认值 | 说明 |
|---|---|---|
| `maxRecordDuration` | `3600` | 单次录制最大时长（秒） |
| `recordAutoSave` | `true` | 停止录制时自动保存 |
| `recordCompression` | `true` | 以压缩 NBT 写入 `.rec` |
| `recordingsFolder` | `recordings` | 录制目录（相对世界目录） |
| `maxConcurrentReplays` | `5` | 并发回放上限 |
| `defaultReplaySpeed` | `1.0` | 默认播放倍率（0.1x–5.0x） |
| `tasEnable` | `true` | 逐帧 / 存档点 / 倒放等 TAS 控制开关 |
| `tasSavestateLimit` | `50` | 每个假人的存档点上限 |
| `tasReverseSkipContainer` | `true` | 倒放时跳过容器操作 |
| `defaultGodmode` | `false` | 假人默认免疫伤害 |
| `defaultGamemode` | `survival` | 假人默认游戏模式 |
| `stateConfigPath` | `states` | 假人状态配置目录 |
| `filterDefaultMode` | `blacklist` | 录制过滤默认模式 |
| `filterMaxRules` | `20` | 每会话过滤规则上限 |
| `metadataEnabled` | `true` | 录制内嵌元数据 |
| `metadataIncludeStats` | `true` | 元数据含动作统计 |
| `metadataAutoExport` | `false` | 录制停止时自动导出元数据 |

## 命令一览

```
/crpi record start|stop|stopall|cancel|status|filter ...
/crpi file list|info|compare|export|delete|rename ...
/crpi replay load|start|pause|stop|speed|step|stepback|reverse|save|loadstate|states|loop|seek|status ...
/crpi state godmode|invisible|collision|gamemode|glowing|apply|reset ...
/crpi trigger <假人> add|list|remove|clear ...
/crpi queue <假人> add|list|remove|clear|start ...
/crpi profile [on|off|reset]
```

完整的规则说明、命令参考、触发事件类型与典型工作流见 [docs/功能文档.md](docs/功能文档.md)。

## 说明

- 回放仅支持 Carpet 假人（`/player` 命令生成），依赖 Carpet 的 `commandPlayer` 规则
- 所有 `/crpi` 命令需要 OP 权限
- 命令反馈与帮助文本目前为中文
- 不要在虚空世界中测试假人，假人会坠落出世界

## 构建

需要 JDK 25（更高版本可能导致编译失败）：

```
gradlew.bat build
```

产物输出至 `build/libs/`。发布新版本前请更新 `gradle.properties` 中的 `mod_version`。

## 许可证

本项目基于 [MIT 许可证](LICENSE) 开源。
