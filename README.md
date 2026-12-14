# Carpet Crpi addition 0.1.0+26.3

**Minecraft 26.3 铜傀儡分拣优化附属模组**

Carpet Crpi addition 是一个面向 Minecraft 26.3 的 Fabric / Carpet 附属模组，主要针对原版铜傀儡的物品分拣行为进行优化。

本模组通过调整铜傀儡的容器交互速度、物品搬运数量、目标缓存和连续放置逻辑，减少分拣过程中的等待时间与重复计算，提高铜傀儡自动分拣系统的运行效率。

## 一、主要功能

### 1. 铜傀儡分拣速度优化
- 支持多档分拣速度倍率。
- 缩短铜傀儡与容器交互所需的等待时间。
- 缩短找不到匹配容器后的冷却时间。
- 增加单次从容器中取出物品的数量，上限为 64 个。
- 支持自动速度模式，根据服务器 TPS 动态调整倍率。

### 2. 物品目标缓存
- 记录铜傀儡成功放置物品的目标容器。
- 下次搬运相同物品时，优先尝试使用已记录的目标。
- 对缓存目标重新进行有效性检查，避免盲目使用失效位置。

### 3. 连续放置优化
- 当铜傀儡手中仍有物品，且当前容器仍能接收这些物品时，允许继续向同一容器放置。
- 减少重复移动和重新寻找容器的过程。

### 4. 寻路验证缓存
- 缓存短时间内成功的路径验证结果。
- 在铜傀儡和目标位置没有发生变化时，复用有效的验证结果。
- 减少重复路径检查带来的计算开销。

### 5. 无寻路模式
- 可关闭铜傀儡的常规寻路过程。
- 铜傀儡只会尝试与附近可见或紧贴的目标容器交互。
- 适用于经过专门布局的紧凑型分拣结构。

### 6. 性能分析器
- 记录铜傀儡的活动 Tick。
- 记录物品拾取、放置、扫描、冷却和寻路次数。
- 采样服务器 TPS，为自动速度模式提供数据。
- 支持开启、关闭和重置统计数据。

## 二、Carpet 规则使用方法

在游戏聊天框中使用 `/carpet` 命令设置规则。

### 1. 分拣速度

规则名称：

`copperGolemSorterSpeed`

可选参数：

| 参数 | 效果 |
|---|---|
| `0` | 原版速度，不启用优化 |
| `1` | 1 倍优化倍率 |
| `2` | 2 倍优化倍率 |
| `4` | 4 倍优化倍率 |
| `8` | 8 倍优化倍率 |
| `16` | 16 倍优化倍率 |
| `32` | 32 倍优化倍率 |
| `auto` | 根据服务器 TPS 自动调整 |

使用示例：

```mcfunction
/carpet copperGolemSorterSpeed 8
```

设置为 8 倍优化。

```mcfunction
/carpet copperGolemSorterSpeed auto
```

开启自动速度模式。

自动模式的倍率调整规则：

- TPS ≥ 19.5：8 倍
- TPS ≥ 19.0：4 倍
- TPS ≥ 18.0：2 倍
- TPS < 18.0：1 倍

### 2. 性能分析器

规则名称：

`copperGolemProfiler`

开启：

```mcfunction
/carpet copperGolemProfiler true
```

关闭：

```mcfunction
/carpet copperGolemProfiler false
```

该规则用于控制铜傀儡性能统计数据的采集。

### 3. 无寻路模式

规则名称：

`copperGolemNoPathfinding`

开启：

```mcfunction
/carpet copperGolemNoPathfinding true
```

关闭：

```mcfunction
/carpet copperGolemNoPathfinding false
```

开启后，铜傀儡不会正常寻路前往远处的容器，只会尝试与距离较近且满足可见性条件的容器交互。

**注意：** 无寻路模式需要配合合理的容器布局使用，不适合所有分拣结构。

## 三、专用命令

本模组提供 `/crpigolem` 命令。

### 开启 / 关闭性能分析器

```mcfunction
/crpigolem profile
```

每执行一次切换一次性能分析器状态。

### 重置性能统计数据

```mcfunction
/crpigolem profile reset
```

清空已记录的铜傀儡统计数据及相关缓存。

注意：当前版本提供统计数据采集、开关和重置功能，但尚未提供用于直接显示完整统计报表的专用命令。

## 四、推荐配置

**普通生存环境：**

```mcfunction
/carpet copperGolemSorterSpeed 4
/carpet copperGolemNoPathfinding false
```

**高效率分拣结构：**

```mcfunction
/carpet copperGolemSorterSpeed 8
/carpet copperGolemNoPathfinding false
```

**紧凑型固定布局：**

```mcfunction
/carpet copperGolemSorterSpeed 8
/carpet copperGolemNoPathfinding true
```

**自动调节模式：**

```mcfunction
/carpet copperGolemSorterSpeed auto
```

以上为推荐起始配置，实际效果取决于服务器性能和分拣结构布局。

## 五、安装要求

- Minecraft：26.3
- Java：25 或更高版本
- Fabric Loader：0.20.1 或更高版本
- Fabric Carpet：26.3 或更高版本

本模组为服务端运行的 Carpet 附属模组，需要在服务器或单人游戏对应的服务端环境中安装 Fabric Loader、Fabric Carpet 和本模组。

不需要安装 CRPI-FakePlayer 或 ReplayBot。

## 六、版本信息

- 模组名称：Carpet Crpi addition
- 模组版本：0.1.0+26.3
- 游戏版本：Minecraft 26.3
- 模组加载器：Fabric
- 依赖：Fabric Carpet
- 开源协议：MIT

**项目地址：**  
https://github.com/ziyujiang1/Carpet-Crpi-Addition

