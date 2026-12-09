# CRPI Minecraft 26.3 修复记录

## 本轮处理范围

本轮以 `CRPI-Minecraft-26.3-source-with-release-workflow(1).zip` 为源码基准，优先修复此前 GitHub Actions 日志中 `:fakeplayer:compileJava` 阶段暴露的 Minecraft 26.3 API 迁移问题。

### FakePlayer API 迁移

- GUI 容器点击类型由 `ClickType` 迁移到 `ContainerInput`，并改用 `AbstractContainerMenu.clicked(...)`。
- 方块坐标 API 迁移到 `BlockPos.offset/above/below/containing`。
- 服务器 tick 计数统一改为 `MinecraftServer.getTickCount()`。
- 方块碰撞检测改用 `BlockState.getCollisionShape(...)`；挖掘硬度/进度改用 `getDestroySpeed(...)` / `getDestroyProgress(...)`。
- 玩家跳跃、乘骑、传送、经验、命令源和游戏模式调用改为 26.3 对应 API。
- ItemStack 的比较、堆叠增长/缩减和物品名称读取调用已迁移。
- 注册表 ID 获取由整数 raw ID 改为 `Registry.getKey(...)` 返回的 `Identifier`。
- 命令权限检查迁移到 `Commands.hasPermission(Commands.LEVEL_ADMINS)`。
- 容器扫描的锁检查迁移到 `RandomizableContainerBlockEntity.canOpen(...)`。

### 构建工具版本对齐

- Gradle Wrapper：9.6.0 -> 9.8.0
- Fabric Loom：1.19-SNAPSHOT -> 1.19.7

该版本对齐依据是仓库最近一次 Actions 构建日志中实际初始化成功的工具链。

## 验证状态

- 已对源码做旧 API 名称残留扫描。
- 已检查 Mixin JSON 和 `fabric.mod.json` 的 JSON 格式。
- 已检查补丁文本的空白/尾随空格问题。
- **未完成真实 Java 编译验证**：当前执行环境只有 Java 21，而项目要求 Java 25；Gradle 9.8.0 Wrapper 需要从 `services.gradle.org` 下载，但当前环境 DNS/网络不可用。
- 因 FakePlayer 尚未在 Java 25 + Gradle 9.8.0 环境重新编译，本轮不能宣称整个工程已经构建成功。
- ReplayBot 的 Java 编译与 Mixin 注入验证尚待 FakePlayer 编译通过后进行；本轮未擅自改写未经构建日志确认的 ReplayBot 注入点。

## 重要说明

源码中没有删除 FakePlayer 或 ReplayBot 的功能模块，也没有通过跳过任务、排除源文件或关闭 Mixin 检查来规避编译错误。
