package com.crpi.carpet.command;

import com.crpi.carpet.CrpiSettings;
import com.crpi.carpet.optimization.GolemProfiler;
import com.crpi.carpet.optimization.GolemStats;
import com.crpi.carpet.optimization.ScanCache;
import com.crpi.carpet.optimization.SpeedConfig;
import com.crpi.carpet.recorder.ActionReplayer;
import com.crpi.carpet.recorder.BotStateManager;
import com.crpi.carpet.recorder.CarpetIntegration;
import com.crpi.carpet.recorder.Recording;
import com.crpi.carpet.recorder.RecordingConfig;
import com.crpi.carpet.recorder.RecordingFilter;
import com.crpi.carpet.recorder.RecordingManager;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.text.DecimalFormat;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;

public final class CrpiCommands {
    private static final DecimalFormat FMT = new DecimalFormat("0.00");
    private static final java.util.function.Predicate<CommandSourceStack> OP =
        source -> net.minecraft.commands.Commands.ADMINS_CHECK.allows(source.getPermissions());

    private CrpiCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        // Replay/record commands moved to /crpi rb (com.crpi.replaybot.command.ReplayBotCommands).
        // /crpi keeps profile (copper golem) and help.
        dispatcher.register(
            net.minecraft.commands.Commands.literal("crpi")
                .then(net.minecraft.commands.Commands.literal("help").executes(CrpiCommands::help))
                .then(registerProfile())
        );
    }

    // ---- trigger (event-driven playback) ----

    private static LiteralArgumentBuilder<CommandSourceStack> registerTrigger() {
        return net.minecraft.commands.Commands.literal("trigger").requires(OP)
            .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                .suggests(CrpiCommands::suggestPlayers)
                .then(net.minecraft.commands.Commands.literal("add")
                    .then(net.minecraft.commands.Commands.argument("event", StringArgumentType.word())
                        .suggests((c, b) -> {
                            for (String event : new String[]{"onEntityHurt", "onDamaged", "onHealthBelow", "onPlayerNear", "onMobNear", "onInterval"}) {
                                b.suggest(event);
                            }
                            return b.buildFuture();
                        })
                        .then(net.minecraft.commands.Commands.argument("recording", StringArgumentType.word())
                            .suggests(CrpiCommands::suggestRecordings)
                            .executes(ctx -> triggerAdd(ctx, -1)))
                        .then(net.minecraft.commands.Commands.argument("value", IntegerArgumentType.integer(0))
                            .then(net.minecraft.commands.Commands.argument("recording", StringArgumentType.word())
                                .suggests(CrpiCommands::suggestRecordings)
                                .executes(ctx -> triggerAdd(ctx, IntegerArgumentType.getInteger(ctx, "value")))))))
                .then(net.minecraft.commands.Commands.literal("list")
                    .executes(ctx -> {
                        ServerPlayer bot = requireBot(ctx);
                        if (bot == null) {
                            return 0;
                        }
                        List<com.crpi.carpet.recorder.TriggerSystem.Trigger> list =
                            com.crpi.carpet.recorder.TriggerSystem.listTriggers(bot.getGameProfile().name());
                        if (list.isEmpty()) {
                            send(ctx, "\u00a77[CRPI] \u00a7f" + bot.getGameProfile().name() + "\u00a77 暂无触发器\u00a7r");
                        } else {
                            StringBuilder sb = new StringBuilder("\u00a77[CRPI] \u00a7f" + bot.getGameProfile().name() + "\u00a77 触发器:\u00a7r\n");
                            for (int i = 0; i < list.size(); i++) {
                                sb.append("\u00a77  #").append(i).append(" \u00a7f").append(list.get(i).event())
                                    .append("\u00a77 \u2192 \u00a7f").append(list.get(i).recording()).append("\u00a7r\n");
                            }
                            send(ctx, sb.toString());
                        }
                        return 1;
                    }))
                .then(net.minecraft.commands.Commands.literal("remove")
                    .then(net.minecraft.commands.Commands.argument("index", IntegerArgumentType.integer(0))
                        .executes(ctx -> {
                            ServerPlayer bot = requireBot(ctx);
                            if (bot == null) {
                                return 0;
                            }
                            int index = IntegerArgumentType.getInteger(ctx, "index");
                            send(ctx, com.crpi.carpet.recorder.TriggerSystem.removeTrigger(bot.getGameProfile().name(), index)
                                ? "\u00a77[CRPI] 已移除触发器 #" + index + "\u00a7r"
                                : "\u00a7c无效的触发器序号: " + index + "\u00a7r");
                            return 1;
                        })))
                .then(net.minecraft.commands.Commands.literal("clear")
                    .executes(ctx -> {
                        ServerPlayer bot = requireBot(ctx);
                        if (bot == null) {
                            return 0;
                        }
                        com.crpi.carpet.recorder.TriggerSystem.clearTriggers(bot.getGameProfile().name());
                        send(ctx, "\u00a77[CRPI] \u00a7f" + bot.getGameProfile().name() + "\u00a77 触发器已清空\u00a7r");
                        return 1;
                    })));
    }

    // ---- queue (sequential playback) ----

    private static LiteralArgumentBuilder<CommandSourceStack> registerQueue() {
        return net.minecraft.commands.Commands.literal("queue").requires(OP)
            .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                .suggests(CrpiCommands::suggestPlayers)
                .then(net.minecraft.commands.Commands.literal("add")
                    .then(net.minecraft.commands.Commands.argument("recording", StringArgumentType.word())
                        .suggests(CrpiCommands::suggestRecordings)
                        .executes(ctx -> queueAdd(ctx, 1))
                        .then(net.minecraft.commands.Commands.argument("times", IntegerArgumentType.integer(1))
                            .executes(ctx -> queueAdd(ctx, IntegerArgumentType.getInteger(ctx, "times"))))))
                .then(net.minecraft.commands.Commands.literal("list")
                    .executes(ctx -> queueList(ctx)))
                .then(net.minecraft.commands.Commands.literal("remove")
                    .then(net.minecraft.commands.Commands.argument("index", IntegerArgumentType.integer(0))
                        .executes(ctx -> queueRemove(ctx))))
                .then(net.minecraft.commands.Commands.literal("clear")
                    .executes(ctx -> queueClear(ctx)))
                .then(net.minecraft.commands.Commands.literal("start")
                    .executes(ctx -> queueStartCmd(ctx))));
    }

    private static int queueRemove(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer bot = requireBot(ctx);
        if (bot == null) {
            return 0;
        }
        int index = IntegerArgumentType.getInteger(ctx, "index");
        send(ctx, RecordingManager.queueRemove(bot.getGameProfile().name(), index)
            ? "\u00a77[CRPI] 已移除队列项 #" + index + "\u00a7r"
            : "\u00a7c无效的队列序号: " + index + "\u00a7r");
        return 1;
    }

    private static int queueClear(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer bot = requireBot(ctx);
        if (bot == null) {
            return 0;
        }
        RecordingManager.queueClear(bot.getGameProfile().name());
        send(ctx, "\u00a77[CRPI] \u00a7f" + bot.getGameProfile().name() + "\u00a77 队列已清空\u00a7r");
        return 1;
    }


    private static int queueAdd(CommandContext<CommandSourceStack> ctx, int times) {
        ServerPlayer bot = requireBot(ctx);
        if (bot == null) {
            return 0;
        }
        String recording = StringArgumentType.getString(ctx, "recording");
        send(ctx, RecordingManager.queueAdd(bot.getGameProfile().name(), recording, times)
            ? "\u00a77[CRPI] \u00a7f" + recording + "\u00a77 \u00d7" + times + "\u00a77 已加入队列\u00a7r"
            : "\u00a7c加入队列失败（录制不存在？）\u00a7r");
        return 1;
    }

    private static int queueList(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer bot = requireBot(ctx);
        if (bot == null) {
            return 0;
        }
        List<RecordingManager.QueueEntry> queue = RecordingManager.queueList(bot.getGameProfile().name());
        if (queue.isEmpty()) {
            send(ctx, "\u00a77[CRPI] \u00a7f" + bot.getGameProfile().name() + "\u00a77 队列为空\u00a7r");
        } else {
            StringBuilder sb = new StringBuilder("\u00a77[CRPI] \u00a7f" + bot.getGameProfile().name() + "\u00a77 播放队列:\u00a7r\n");
            for (int i = 0; i < queue.size(); i++) {
                sb.append("\u00a77  #").append(i).append(" \u00a7f").append(queue.get(i).recording())
                    .append("\u00a77 \u00d7").append(queue.get(i).times()).append("\u00a7r\n");
            }
            send(ctx, sb.toString());
        }
        return 1;
    }

    private static int triggerAdd(CommandContext<CommandSourceStack> ctx, int value) {
        ServerPlayer bot = requireBot(ctx);
        if (bot == null) {
            return 0;
        }
        String event = StringArgumentType.getString(ctx, "event");
        if (value >= 0 && (event.equals("onHealthBelow") || event.equals("onPlayerNear")
            || event.equals("onMobNear") || event.equals("onInterval"))) {
            event = event + ":" + value;
        }
        String recording = StringArgumentType.getString(ctx, "recording");
        if (!com.crpi.carpet.recorder.TriggerSystem.validEvent(event)) {
            send(ctx, "\u00a7c无效的事件: " + event
                + "（可选: onEntityHurt/onDamaged/onHealthBelow <值>/onPlayerNear <距离>/onMobNear <距离>/onInterval <tick>）\u00a7r");
            return 0;
        }
        if (com.crpi.carpet.recorder.TriggerSystem.addTrigger(bot.getGameProfile().name(), event, recording)) {
            send(ctx, "\u00a77[CRPI] \u00a7f" + bot.getGameProfile().name() + "\u00a77 已绑定触发器: \u00a7f" + event + " \u2192 " + recording + "\u00a7r");
        } else {
            send(ctx, "\u00a7c绑定失败（录制不存在？）\u00a7r");
        }
        return 1;
    }

    private static int queueStartCmd(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer bot = requireBot(ctx);
        if (bot == null) {
            return 0;
        }
        String name = bot.getGameProfile().name();
        if (RecordingManager.getReplay(name) == null) {
            List<RecordingManager.QueueEntry> queue = RecordingManager.queueList(name);
            if (queue.isEmpty()) {
                send(ctx, "\u00a7c启动失败：队列为空\u00a7r");
                return 0;
            }
            if (!RecordingManager.loadReplay(bot, queue.get(0).recording())) {
                send(ctx, "\u00a7c启动失败：队列首项录制无效\u00a7r");
                return 0;
            }
        }
        send(ctx, RecordingManager.queueStart(name)
            ? "\u00a77[CRPI] \u00a7f" + name + "\u00a77 开始执行播放队列\u00a7r"
            : "\u00a7c启动失败（队列为空 / 录制无效）\u00a7r");
        return 1;
    }

    private static int help(CommandContext<CommandSourceStack> ctx) {
        StringBuilder sb = new StringBuilder("\n\u00a7e=== CRPI Carpet 指令帮助 ===\u00a7r\n");
        sb.append("\u00a77[录制]\u00a7r\n");
        sb.append("\u00a77  /crpi record start [玩家]\u00a77 - 开始录制（默认自己）\u00a7r\n");
        sb.append("\u00a77  /crpi record stop [玩家]\u00a77 - 停止并保存录制\u00a7r\n");
        sb.append("\u00a77  /crpi record stopall\u00a77 - 停止所有录制并保存\u00a7r\n");
        sb.append("\u00a77  /crpi record cancel <玩家>\u00a77 - 取消录制不保存\u00a7r\n");
        sb.append("\u00a77  /crpi record status\u00a77 - 查看录制状态\u00a7r\n");
        sb.append("\u00a77  /crpi record filter <玩家> ...\u00a77 - 选择性录制过滤器\u00a7r\n");
        sb.append("\u00a77[文件]\u00a7r\n");
        sb.append("\u00a77  /crpi file list [页数]\u00a77 - 列出录制文件\u00a7r\n");
        sb.append("\u00a77  /crpi file info <文件> [--json]\u00a77 - 查看录制详情/元数据\u00a7r\n");
        sb.append("\u00a77  /crpi file compare <文件1> <文件2>\u00a77 - 对比两个录制\u00a7r\n");
        sb.append("\u00a77  /crpi file export <文件> --metadata|--stats\u00a77 - 导出元数据/统计\u00a7r\n");
        sb.append("\u00a77  /crpi file delete|rename ...\u00a77 - 删除/重命名录制\u00a7r\n");
        sb.append("\u00a77[重放]\u00a7r\n");
        sb.append("\u00a77  /crpi replay load <文件> <假人>\u00a77 - 加载录制到假人\u00a7r\n");
        sb.append("\u00a77  /crpi replay start <假人> [延迟Tick]\u00a77 - 开始重放\u00a7r\n");
        sb.append("\u00a77  /crpi replay pause|stop <假人>\u00a77 - 暂停/停止\u00a7r\n");
        sb.append("\u00a77  /crpi replay speed <假人> <倍率> [ramp ...]\u00a77 - 变速/渐变\u00a7r\n");
        sb.append("\u00a77  /crpi replay step|stepback <假人> [步数]\u00a77 - 逐帧播放\u00a7r\n");
        sb.append("\u00a77  /crpi replay reverse <假人> [from <Tick>]\u00a77 - 倒放\u00a7r\n");
        sb.append("\u00a77  /crpi replay save|loadstate|states <假人> ...\u00a77 - 存档点\u00a7r\n");
        sb.append("\u00a77  /crpi replay loop|seek|status ...\u00a77 - 循环/跳转/状态\u00a7r\n");
        sb.append("\u00a77[状态]\u00a7r\n");
        sb.append("\u00a77  /crpi state godmode|invisible|collision <假人> <true|false>\u00a77 - 假人状态\u00a7r\n");
        sb.append("\u00a77  /crpi state gamemode <假人> <模式>\u00a77 - 锁定游戏模式\u00a7r\n");
        sb.append("\u00a77  /crpi state glowing <假人> <颜色>\u00a77 - 发光轮廓\u00a7r\n");
        sb.append("\u00a77  /crpi state apply|reset <假人> ...\u00a77 - 批量配置/重置\u00a7r\n");
        sb.append("\u00a77[铜傀儡]\u00a7r\n");
        sb.append("\u00a77  /crpi profile [on|off|reset]\u00a77 - 铜傀儡性能分析\u00a7r\n");
        send(ctx, sb.toString());
        return 1;
    }

    // ---- profile ----

    private static LiteralArgumentBuilder<CommandSourceStack> registerProfile() {
        return net.minecraft.commands.Commands.literal("profile")
            .executes(CrpiCommands::profile)
            .then(net.minecraft.commands.Commands.literal("on").requires(OP).executes(ctx -> setEnabled(ctx, true)))
            .then(net.minecraft.commands.Commands.literal("off").requires(OP).executes(ctx -> setEnabled(ctx, false)))
            .then(net.minecraft.commands.Commands.literal("reset").requires(OP).executes(CrpiCommands::reset));
    }

    private static int setEnabled(CommandContext<CommandSourceStack> context, boolean enabled) {
        GolemProfiler.setEnabled(enabled);
        send(context, enabled
            ? "\u00a77[CRPI] 性能分析已开启（\u00a7f/crpi profile\u00a77 查看报告）\u00a7r"
            : "\u00a77[CRPI] 性能分析已关闭，指标收集零开销\u00a7r");
        return 1;
    }

    private static int profile(CommandContext<CommandSourceStack> context) {
        StringBuilder sb = new StringBuilder();
        sb.append("\n\u00a7e=== CRPI Carpet \u2014 铜傀儡性能分析 ===\u00a7r\n");
        if (!GolemProfiler.isEnabled()) {
            sb.append("\u00a77分析器当前\u00a7c关闭\u00a77（规则 copperGolemProfiler=false）\n");
            sb.append("\u00a77使用 \u00a7f/crpi profile on\u00a77 开启\u00a7r\n");
        }
        String ruleValue = CrpiSettings.copperGolemSorterSpeed;
        String mode = SpeedConfig.isEnabled()
            ? "\u00a7a已启用\u00a77（倍率 \u00a7b" + SpeedConfig.multiplier() + "\u00a77" + (SpeedConfig.isAuto() ? "，auto 随 TPS 调整" : "") + "）"
            : "\u00a77已关闭（原版行为）";
        sb.append("\u00a77规则 \u00a7fcopperGolemSorterSpeed\u00a77: \u00a7f").append(ruleValue).append("\u00a77 \u2192 ").append(mode).append("\u00a7r\n");
        sb.append("\u00a77TPS: \u00a7f").append(FMT.format(GolemProfiler.currentTps()))
            .append("\u00a77 | 交互: \u00a7f").append(SpeedConfig.effectiveInteractionTicks())
            .append("\u00a77 tick | 冷却: \u00a7f").append(SpeedConfig.effectiveCooldownTicks())
            .append("\u00a77 tick | 一次拿取: \u00a7f").append(SpeedConfig.effectiveMaxStack()).append("\u00a7r\n");
        long scans = ScanCache.scans();
        long throttled = ScanCache.throttledScans();
        long hits = ScanCache.cacheHits();
        long misses = ScanCache.cacheMisses();
        long cacheTotal = hits + misses;
        double hitRate = cacheTotal > 0 ? 100.0 * hits / cacheTotal : 0.0;
        long scanTotal = scans + throttled;
        sb.append("\u00a77容器扫描: \u00a7f").append(scanTotal)
            .append("\u00a77 次（节流 \u00a7f").append(throttled)
            .append("\u00a77，\u00a7f").append(FMT.format(scanTotal > 0 ? 100.0 * throttled / scanTotal : 0.0)).append("%\u00a77）\n");
        sb.append("\u00a77分类缓存命中率: \u00a7f").append(FMT.format(hitRate)).append("%\u00a77（").append(hits).append("/").append(cacheTotal).append("）")
            .append("\u00a77 | 路径缓存命中: \u00a7f").append(ScanCache.pathCacheHits()).append("\u00a7r\n");
        long totalPlaces = 0;
        long totalPickups = 0;
        long totalCooldowns = 0;
        long totalPathFinds = 0;
        StringBuilder golemLines = new StringBuilder();
        List<Map.Entry<UUID, GolemStats>> sorted = new java.util.ArrayList<>(GolemProfiler.stats().entrySet());
        sorted.sort(Comparator.comparingLong(e -> -e.getValue().places()));
        for (Map.Entry<UUID, GolemStats> entry : sorted) {
            GolemStats s = entry.getValue();
            if (s.places() == 0 && s.pickups() == 0) {
                continue;
            }
            totalPlaces += s.places();
            totalPickups += s.pickups();
            totalCooldowns += s.cooldowns();
            totalPathFinds += s.pathFinds();
            long uptime = GolemProfiler.uptimeTicks(entry.getKey());
            double itemsPerMin = 1200.0 * s.places() / uptime;
            golemLines.append("\u00a77  \u00a7f").append(shortUuid(entry.getKey()))
                .append("\u00a77 @ \u00a7f").append(s.lastPos() == null ? "?" : s.lastPos().toShortString())
                .append("\u00a77 | 拾取 \u00a7f").append(s.pickups())
                .append("\u00a77 放置 \u00a7f").append(s.places())
                .append("\u00a77 扫描 \u00a7f").append(s.scans())
                .append("\u00a77 冷却 \u00a7f").append(s.cooldowns())
                .append("\u00a77 寻路 \u00a7f").append(s.pathFinds())
                .append("\u00a77 | \u00a7f").append(FMT.format(itemsPerMin)).append("\u00a77 物品/分\n");
        }
        sb.append("\u00a77汇总: 放置 \u00a7f").append(totalPlaces)
            .append("\u00a77，拾取 \u00a7f").append(totalPickups)
            .append("\u00a77，冷却 \u00a7f").append(totalCooldowns)
            .append("\u00a77，寻路 \u00a7f").append(totalPathFinds).append("\u00a7r\n");
        sb.append(golemLines.length() > 0 ? "\u00a77各铜傀儡:\u00a7r\n" + golemLines : "\u00a77暂无铜傀儡活动记录\u00a7r\n");
        send(context, sb.toString());
        return 1;
    }

    private static int reset(CommandContext<CommandSourceStack> context) {
        GolemProfiler.resetStats();
        send(context, "\u00a77[CRPI] 性能分析计数已清零\u00a7r");
        return 1;
    }

    private static String shortUuid(UUID uuid) {
        String s = uuid.toString();
        return s.substring(0, 8) + "\u2026";
    }

    // ---- record ----

    private static LiteralArgumentBuilder<CommandSourceStack> registerRecord() {
        return net.minecraft.commands.Commands.literal("record")
            .then(net.minecraft.commands.Commands.literal("start")
                .executes(ctx -> startRecording(ctx, null))
                .then(net.minecraft.commands.Commands.argument("player", StringArgumentType.word())
                    .requires(OP)
                    .suggests(CrpiCommands::suggestPlayers)
                    .executes(ctx -> startRecording(ctx, StringArgumentType.getString(ctx, "player")))))
            .then(net.minecraft.commands.Commands.literal("stop")
                .executes(ctx -> stopRecording(ctx, null))
                .then(net.minecraft.commands.Commands.argument("player", StringArgumentType.word())
                    .suggests(CrpiCommands::suggestRecordingPlayers)
                    .executes(ctx -> stopRecording(ctx, StringArgumentType.getString(ctx, "player")))))
            .then(net.minecraft.commands.Commands.literal("stopall").requires(OP)
                .executes(ctx -> {
                    int count = RecordingManager.stopAllRecordings(true);
                    send(ctx, count > 0
                        ? "\u00a77[CRPI] 已停止并保存 \u00a7f" + count + "\u00a77 个录制\u00a7r"
                        : "\u00a77[CRPI] 当前没有录制中的会话\u00a7r");
                    return 1;
                }))
            .then(net.minecraft.commands.Commands.literal("cancel").requires(OP)
                .then(net.minecraft.commands.Commands.argument("player", StringArgumentType.word())
                    .suggests(CrpiCommands::suggestRecordingPlayers)
                    .executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "player");
                        ServerPlayer target = ctx.getSource().getServer().getPlayerList().getPlayer(name);
                        if (target == null || !RecordingManager.cancelRecording(target)) {
                            send(ctx, "\u00a7c" + name + " 没有录制中的会话\u00a7r");
                            return 0;
                        }
                        send(ctx, "\u00a77[CRPI] 已取消 \u00a7f" + name + "\u00a77 的录制\u00a7r");
                        return 1;
                    })))
            .then(net.minecraft.commands.Commands.literal("status")
                .executes(ctx -> {
                    List<String> active = RecordingManager.activeRecordings();
                    if (active.isEmpty()) {
                        send(ctx, "\u00a77[CRPI] 当前没有录制中的会话\u00a7r");
                    } else {
                        send(ctx, "\u00a77[CRPI] 录制中: \u00a7f" + String.join("\u00a77, \u00a7f", active) + "\u00a7r");
                    }
                    return 1;
                }))
            .then(registerFilter());
    }

    private static LiteralArgumentBuilder<CommandSourceStack> registerFilter() {
        return net.minecraft.commands.Commands.literal("filter").requires(OP)
            .then(net.minecraft.commands.Commands.argument("player", StringArgumentType.word())
                .suggests(CrpiCommands::suggestRecordingPlayers)
                .then(net.minecraft.commands.Commands.literal("list")
                    .executes(CrpiCommands::filterList))
                .then(net.minecraft.commands.Commands.literal("clear")
                    .executes(ctx -> {
                        com.crpi.carpet.recorder.ActionRecorder recorder = requireRecorder(ctx);
                        if (recorder == null) {
                            return 0;
                        }
                        recorder.filter().clear();
                        send(ctx, "\u00a77[CRPI] 已清除 \u00a7f" + recorder.playerName() + "\u00a77 的全部过滤规则\u00a7r");
                        return 1;
                    }))
                .then(net.minecraft.commands.Commands.literal("mode")
                    .then(net.minecraft.commands.Commands.argument("mode", StringArgumentType.word())
                        .suggests((c, b) -> {
                            b.suggest("blacklist");
                            b.suggest("whitelist");
                            return b.buildFuture();
                        })
                        .executes(ctx -> {
                            com.crpi.carpet.recorder.ActionRecorder recorder = requireRecorder(ctx);
                            if (recorder == null) {
                                return 0;
                            }
                            String mode = StringArgumentType.getString(ctx, "mode");
                            recorder.filter().setMode("whitelist".equals(mode)
                                ? RecordingFilter.Mode.WHITELIST
                                : RecordingFilter.Mode.BLACKLIST);
                            send(ctx, "\u00a77[CRPI] \u00a7f" + recorder.playerName() + "\u00a77 过滤模式: \u00a7f" + mode + "\u00a7r");
                            return 1;
                        })))
                .then(net.minecraft.commands.Commands.literal("add")
                    .then(net.minecraft.commands.Commands.argument("type", StringArgumentType.word())
                        .suggests((c, b) -> {
                            for (String t : new String[]{"action", "region", "window"}) {
                                b.suggest(t);
                            }
                            return b.buildFuture();
                        })
                        .then(net.minecraft.commands.Commands.argument("value", StringArgumentType.greedyString())
                            .executes(CrpiCommands::filterAdd))))
                .then(net.minecraft.commands.Commands.literal("remove")
                    .then(net.minecraft.commands.Commands.argument("index", IntegerArgumentType.integer(0))
                        .executes(ctx -> {
                            com.crpi.carpet.recorder.ActionRecorder recorder = requireRecorder(ctx);
                            if (recorder == null) {
                                return 0;
                            }
                            int index = IntegerArgumentType.getInteger(ctx, "index");
                            send(ctx, recorder.filter().removeRule(index)
                                ? "\u00a77[CRPI] 已移除规则 #" + index + "\u00a7r"
                                : "\u00a7c无效的规则序号: " + index + "\u00a7r");
                            return 1;
                        }))));
    }

    private static com.crpi.carpet.recorder.ActionRecorder requireRecorder(CommandContext<CommandSourceStack> ctx) {
        String playerName = StringArgumentType.getString(ctx, "player");
        ServerPlayer target = ctx.getSource().getServer().getPlayerList().getPlayer(playerName);
        if (target == null || !RecordingManager.isRecording(target)) {
            send(ctx, "\u00a7c" + playerName + " 没有录制中的会话\u00a7r");
            return null;
        }
        return RecordingManager.recorderOf(target);
    }

    private static int filterList(CommandContext<CommandSourceStack> ctx) {
        com.crpi.carpet.recorder.ActionRecorder recorder = requireRecorder(ctx);
        if (recorder == null) {
            return 0;
        }
        RecordingFilter filter = recorder.filter();
        StringBuilder sb = new StringBuilder("\u00a77[CRPI] \u00a7f" + recorder.playerName() + "\u00a77 过滤规则（模式: \u00a7f"
            + (filter.mode() == RecordingFilter.Mode.WHITELIST ? "白名单\u00a7r" : "黑名单\u00a7r") + "\u00a77）\u00a7r\n");
        if (filter.ruleCount() == 0) {
            sb.append("\u00a77  （无规则）\u00a7r\n");
        }
        for (int i = 0; i < filter.ruleCount(); i++) {
            var rule = filter.rules().get(i);
            sb.append("\u00a77  #").append(i).append(" \u00a7f").append(rule.type()).append("\u00a77: \u00a7f").append(rule.value()).append("\u00a7r\n");
        }
        send(ctx, sb.toString());
        return 1;
    }

    private static int filterAdd(CommandContext<CommandSourceStack> ctx) {
        com.crpi.carpet.recorder.ActionRecorder recorder = requireRecorder(ctx);
        if (recorder == null) {
            return 0;
        }
        String type = StringArgumentType.getString(ctx, "type");
        String value = StringArgumentType.getString(ctx, "value");
        RecordingFilter filter = recorder.filter();
        switch (type) {
            case "action" -> {
                if (!RecordingFilter.validCategory(value)) {
                    send(ctx, "\u00a7c无效的动作类别: " + value + "（可选: movement/look/combat/interaction/inventory/container）\u00a7r");
                    return 0;
                }
                if (!filter.addRule("action", value)) {
                    send(ctx, "\u00a7c规则数量已达上限（filterMaxRules=" + RecordingConfig.filterMaxRules() + "）\u00a7r");
                    return 0;
                }
                send(ctx, "\u00a77[CRPI] 已添加动作过滤: \u00a7f" + value + "\u00a7r");
            }
            case "region" -> {
                String[] parts = value.split("[~,\\s]+");
                if (parts.length < 6) {
                    send(ctx, "\u00a7c区域格式: minX~maxX,minY~maxY,minZ~maxZ（如 -100~100,0~64,-100~100）\u00a7r");
                    return 0;
                }
                try {
                    double minX = Double.parseDouble(parts[0]);
                    double maxX = Double.parseDouble(parts[1]);
                    double minY = Double.parseDouble(parts[2]);
                    double maxY = Double.parseDouble(parts[3]);
                    double minZ = Double.parseDouble(parts[4]);
                    double maxZ = Double.parseDouble(parts[5]);
                    filter.setRegion(Math.min(minX, maxX), Math.min(minY, maxY), Math.min(minZ, maxZ),
                        Math.max(minX, maxX), Math.max(minY, maxY), Math.max(minZ, maxZ));
                    send(ctx, "\u00a77[CRPI] 已设置录制区域: " + value + "\u00a7r");
                } catch (NumberFormatException e) {
                    send(ctx, "\u00a7c无效的区域数值\u00a7r");
                    return 0;
                }
            }
            case "window" -> {
                String[] parts = value.split("[~,\\s]+");
                if (parts.length < 2) {
                    send(ctx, "\u00a7c时间窗口格式: startTick~endTick（如 200~1200，录制相对 tick）\u00a7r");
                    return 0;
                }
                try {
                    filter.setTimeWindow(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
                    send(ctx, "\u00a77[CRPI] 已设置时间窗口: " + value + "\u00a7r");
                } catch (NumberFormatException e) {
                    send(ctx, "\u00a7c无效的时间窗口数值\u00a7r");
                    return 0;
                }
            }
            default -> {
                send(ctx, "\u00a7c无效的过滤类型: " + type + "（可选: action/region/window）\u00a7r");
                return 0;
            }
        }
        return 1;
    }

    private static int startRecording(CommandContext<CommandSourceStack> ctx, String playerName) {
        ServerPlayer target = resolvePlayer(ctx, playerName);
        if (target == null) {
            send(ctx, "\u00a7c找不到玩家: " + playerName + "\u00a7r");
            return 0;
        }
        if (RecordingManager.startRecording(target)) {
            send(ctx, "\u00a77[CRPI] 开始录制 \u00a7f" + target.getGameProfile().name() + "\u00a77（最长 "
                + RecordingConfig.maxRecordDuration() + " 秒）\u00a7r");
        } else {
            send(ctx, "\u00a7c" + target.getGameProfile().name() + " 已在录制中\u00a7r");
        }
        return 1;
    }

    private static int stopRecording(CommandContext<CommandSourceStack> ctx, String playerName) {
        ServerPlayer target = resolvePlayer(ctx, playerName);
        if (target == null) {
            send(ctx, "\u00a7c找不到玩家: " + playerName + "\u00a7r");
            return 0;
        }
        Recording recording = RecordingManager.stopRecording(target, RecordingConfig.autoSave());
        if (recording == null) {
            send(ctx, "\u00a7c" + target.getGameProfile().name() + " 没有录制中的会话\u00a7r");
        } else if (recording.frames.isEmpty()) {
            send(ctx, "\u00a7c录制为空，未保存\u00a7r");
        } else {
            String saved = RecordingConfig.autoSave()
                ? "\u00a77，已保存为 \u00a7f" + recording.name + ".rec\u00a7r"
                : "\u00a77（未保存，recordAutoSave=false）\u00a7r";
            send(ctx, "\u00a77[CRPI] 录制完成: \u00a7f" + target.getGameProfile().name()
                + "\u00a77，共 \u00a7f" + recording.frames.size() + "\u00a77 tick（" + recording.frames.size() / 20 + " 秒）" + saved);
        }
        return 1;
    }

    private static ServerPlayer resolvePlayer(CommandContext<CommandSourceStack> ctx, String playerName) {
        if (playerName == null) {
            try {
                return ctx.getSource().getPlayerOrThrow();
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                return null;
            }
        }
        return ctx.getSource().getServer().getPlayerList().getPlayer(playerName);
    }

    // ---- file ----

    private static LiteralArgumentBuilder<CommandSourceStack> registerFile() {
        return net.minecraft.commands.Commands.literal("file").requires(OP)
            .then(net.minecraft.commands.Commands.literal("list")
                .executes(ctx -> listFiles(ctx, 1))
                .then(net.minecraft.commands.Commands.argument("page", IntegerArgumentType.integer(1))
                    .executes(ctx -> listFiles(ctx, IntegerArgumentType.getInteger(ctx, "page")))))
            .then(net.minecraft.commands.Commands.literal("delete")
                .then(net.minecraft.commands.Commands.argument("name", StringArgumentType.word())
                    .suggests(CrpiCommands::suggestRecordings)
                    .executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        send(ctx, RecordingManager.deleteRecording(name)
                            ? "\u00a77[CRPI] 已删除 \u00a7f" + name + "\u00a7r"
                            : "\u00a7c录制不存在: " + name + "\u00a7r");
                        return 1;
                    })))
            .then(net.minecraft.commands.Commands.literal("info")
                .then(net.minecraft.commands.Commands.argument("name", StringArgumentType.word())
                    .suggests(CrpiCommands::suggestRecordings)
                    .executes(ctx -> fileInfo(ctx, false))
                    .then(net.minecraft.commands.Commands.literal("--json")
                        .executes(ctx -> fileInfo(ctx, true)))))
            .then(net.minecraft.commands.Commands.literal("compare")
                .then(net.minecraft.commands.Commands.argument("file1", StringArgumentType.word())
                    .suggests(CrpiCommands::suggestRecordings)
                    .then(net.minecraft.commands.Commands.argument("file2", StringArgumentType.word())
                        .suggests(CrpiCommands::suggestRecordings)
                        .executes(CrpiCommands::fileCompare))))
            .then(net.minecraft.commands.Commands.literal("export")
                .then(net.minecraft.commands.Commands.argument("name", StringArgumentType.word())
                    .suggests(CrpiCommands::suggestRecordings)
                    .then(net.minecraft.commands.Commands.literal("--metadata")
                        .executes(ctx -> fileExport(ctx, true)))
                    .then(net.minecraft.commands.Commands.literal("--stats")
                        .executes(ctx -> fileExport(ctx, false)))))
            .then(net.minecraft.commands.Commands.literal("rename")
                .then(net.minecraft.commands.Commands.argument("old", StringArgumentType.word())
                    .suggests(CrpiCommands::suggestRecordings)
                    .then(net.minecraft.commands.Commands.argument("new", StringArgumentType.word())
                        .executes(ctx -> {
                            String oldName = StringArgumentType.getString(ctx, "old");
                            String newName = StringArgumentType.getString(ctx, "new");
                            send(ctx, RecordingManager.renameRecording(oldName, newName)
                                ? "\u00a77[CRPI] 已重命名 \u00a7f" + oldName + "\u00a77 \u2192 \u00a7f" + newName + "\u00a7r"
                                : "\u00a7c重命名失败（源文件不存在？）\u00a7r");
                            return 1;
                        }))));
    }

    private static int listFiles(CommandContext<CommandSourceStack> ctx, int page) {
        List<String> files = RecordingManager.listRecordings();
        if (files.isEmpty()) {
            send(ctx, "\u00a77[CRPI] 暂无录制文件（目录: " + RecordingManager.recordingsDir() + "）\u00a7r");
            return 1;
        }
        int pageSize = 10;
        int totalPages = (files.size() + pageSize - 1) / pageSize;
        if (page > totalPages) {
            page = totalPages;
        }
        StringBuilder sb = new StringBuilder("\u00a77[CRPI] 录制文件（第 " + page + "/" + totalPages + " 页）\u00a7r\n");
        int start = (page - 1) * pageSize;
        for (int i = start; i < Math.min(files.size(), start + pageSize); i++) {
            String file = files.get(i);
            long size = RecordingManager.fileSize(file);
            String sizeText = size < 0 ? "?" : size < 1024 ? size + " B" : String.format("%.1f KB", size / 1024.0);
            sb.append("\u00a77  \u00a7f").append(file).append("\u00a78 (").append(sizeText).append(")\u00a7r\n");
        }
        send(ctx, sb.toString());
        return 1;
    }

    private static int fileInfo(CommandContext<CommandSourceStack> ctx, boolean asJson) {
        String name = StringArgumentType.getString(ctx, "name");
        Recording recording = RecordingManager.load(name);
        if (recording == null) {
            send(ctx, "\u00a7c录制不存在或无法读取: " + name + "\u00a7r");
            return 0;
        }
        if (asJson) {
            String metaJson = recording.meta != null ? recording.meta.toJson() : "{}";
            send(ctx, "\u00a77[CRPI] \u00a7f" + name + "\u00a77 元数据:\u00a7r\n" + metaJson);
            return 1;
        }
        long size = RecordingManager.fileSize(name);
        String sizeText = size < 0 ? "?" : size < 1024 ? size + " B"
            : size < 1048576 ? String.format("%.1f KB", size / 1024.0)
            : String.format("%.1f MB", size / 1048576.0);
        StringBuilder sb = new StringBuilder("\u00a77[CRPI] \u00a7f" + name + "\u00a7r\n");
        sb.append("\u00a77  录制者: \u00a7f").append(recording.author).append("\u00a7r\n");
        sb.append("\u00a77  时长: \u00a7f").append(recording.frames.size() / 20).append("\u00a77 秒（").append(recording.frames.size()).append(" tick）\u00a7r\n");
        sb.append("\u00a77  游戏模式: \u00a7f").append(recording.gameMode).append("\u00a7r\n");
        sb.append("\u00a77  创建时间: \u00a7f").append(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new java.util.Date(recording.created))).append("\u00a7r\n");
        sb.append("\u00a77  文件大小: \u00a7f").append(sizeText).append("\u00a7r\n");
        if (recording.meta != null) {
            com.crpi.carpet.recorder.RecordingMetadata meta = recording.meta;
            sb.append("\u00a77  模组版本: \u00a7f").append(meta.modVersion).append("\u00a77 | 游戏版本: \u00a7f").append(meta.minecraftVersion).append("\u00a7r\n");
            sb.append("\u00a77  录制时间: \u00a7f").append(meta.recordedAt).append("\u00a7r\n");
            sb.append("\u00a77  起始: \u00a7f").append(String.format("%.1f", meta.startHealth)).append("\u00a77 HP / \u00a7f").append(meta.startHunger).append("\u00a77 饥饿 @ \u00a7f").append(meta.startPosition).append("\u00a7r\n");
            sb.append("\u00a77  结束: \u00a7f").append(String.format("%.1f", meta.endHealth)).append("\u00a77 HP / \u00a7f").append(meta.endHunger).append("\u00a77 饥饿 @ \u00a7f").append(meta.endPosition).append("\u00a7r\n");
            sb.append("\u00a77  动作总数: \u00a7f").append(meta.totalActions).append("\u00a77 | 统计: \u00a7f").append(meta.actionBreakdown.isEmpty() ? "-" : meta.actionBreakdown).append("\u00a7r\n");
        } else {
            sb.append("\u00a77  元数据: \u00a7c未启用（metadataEnabled=false 时录制的旧文件）\u00a7r\n");
        }
        send(ctx, sb.toString());
        return 1;
    }

    private static int fileCompare(CommandContext<CommandSourceStack> ctx) {
        String file1 = StringArgumentType.getString(ctx, "file1");
        String file2 = StringArgumentType.getString(ctx, "file2");
        Recording r1 = RecordingManager.load(file1);
        Recording r2 = RecordingManager.load(file2);
        if (r1 == null || r2 == null) {
            send(ctx, "\u00a7c录制不存在或无法读取\u00a7r");
            return 0;
        }
        StringBuilder sb = new StringBuilder("\u00a77[CRPI] 对比 \u00a7f" + file1 + "\u00a77 \u2194 \u00a7f" + file2 + "\u00a7r\n");
        sb.append("\u00a77  时长: \u00a7f").append(r1.frames.size()).append("\u00a77 vs \u00a7f").append(r2.frames.size())
            .append(r1.frames.size() == r2.frames.size() ? "\u00a7a（相同）\u00a7r\n" : "\u00a7c（不同）\u00a7r\n");
        sb.append("\u00a77  录制者: \u00a7f").append(r1.author).append("\u00a77 vs \u00a7f").append(r2.author).append("\u00a7r\n");
        sb.append("\u00a77  游戏模式: \u00a7f").append(r1.gameMode).append("\u00a77 vs \u00a7f").append(r2.gameMode).append("\u00a7r\n");
        if (r1.meta != null && r2.meta != null) {
            sb.append("\u00a77  起始位置: \u00a7f").append(r1.meta.startPosition).append("\u00a77 vs \u00a7f").append(r2.meta.startPosition).append("\u00a7r\n");
            sb.append("\u00a77  动作总数: \u00a7f").append(r1.meta.totalActions).append("\u00a77 vs \u00a7f").append(r2.meta.totalActions).append("\u00a7r\n");
        } else {
            sb.append("\u00a77  元数据: 一侧缺失（旧格式录制）\u00a7r\n");
        }
        send(ctx, sb.toString());
        return 1;
    }

    private static int fileExport(CommandContext<CommandSourceStack> ctx, boolean metadataOnly) {
        String name = StringArgumentType.getString(ctx, "name");
        Recording recording = RecordingManager.load(name);
        if (recording == null) {
            send(ctx, "\u00a7c录制不存在或无法读取: " + name + "\u00a7r");
            return 0;
        }
        try {
            java.nio.file.Path dir = RecordingManager.recordingsDir();
            if (metadataOnly) {
                String metaJson = recording.meta != null ? recording.meta.toJson() : "{}";
                java.nio.file.Path out = dir.resolve(name.replaceAll("[^\\w\\-.]", "_") + ".meta.json");
                java.nio.file.Files.writeString(out, metaJson, java.nio.charset.StandardCharsets.UTF_8);
                send(ctx, "\u00a77[CRPI] 元数据已导出: \u00a7f" + out.getFileName() + "\u00a7r");
            } else {
                StringBuilder sb = new StringBuilder("{\"name\":\"" + name + "\"")
                    .append(",\"ticks\":").append(recording.frames.size())
                    .append(",\"actions\":[");
                boolean first = true;
                long total = 0;
                for (com.crpi.carpet.recorder.RecordingFrame frame : recording.frames) {
                    for (com.crpi.carpet.recorder.ActionEvent action : frame.actions()) {
                        if (!first) {
                            sb.append(",");
                        }
                        first = false;
                        sb.append("\"").append(action.type().name()).append("\"");
                        total++;
                    }
                }
                sb.append("],\"totalActions\":").append(total).append("}");
                java.nio.file.Path out = dir.resolve(name.replaceAll("[^\\w\\-.]", "_") + ".stats.json");
                java.nio.file.Files.writeString(out, sb.toString(), java.nio.charset.StandardCharsets.UTF_8);
                send(ctx, "\u00a77[CRPI] 统计报告已导出: \u00a7f" + out.getFileName() + "\u00a77（动作序列 + 总数 " + total + "）\u00a7r");
            }
            return 1;
        } catch (java.io.IOException e) {
            send(ctx, "\u00a7c导出失败: " + e.getMessage() + "\u00a7r");
            return 0;
        }
    }

    // ---- replay ----

    private static LiteralArgumentBuilder<CommandSourceStack> registerReplay() {
        LiteralArgumentBuilder<CommandSourceStack> replay = net.minecraft.commands.Commands.literal("replay").requires(OP);

        replay.then(net.minecraft.commands.Commands.literal("load")
            .then(net.minecraft.commands.Commands.argument("file", StringArgumentType.word())
                .suggests(CrpiCommands::suggestRecordings)
                .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                    .suggests(CrpiCommands::suggestPlayers)
                    .executes(CrpiCommands::loadReplay))));

        replay.then(net.minecraft.commands.Commands.literal("start")
            .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                .suggests(CrpiCommands::suggestBots)
                .executes(ctx -> startReplay(ctx, 0))
                .then(net.minecraft.commands.Commands.argument("delay", IntegerArgumentType.integer(0))
                    .executes(ctx -> startReplay(ctx, IntegerArgumentType.getInteger(ctx, "delay"))))));

        replay.then(net.minecraft.commands.Commands.literal("pause")
            .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                .suggests(CrpiCommands::suggestBots)
                .executes(ctx -> {
                    ActionReplayer replayer = RecordingManager.getReplay(StringArgumentType.getString(ctx, "bot"));
                    if (replayer == null) {
                        send(ctx, "\u00a7c该假人没有加载录制\u00a7r");
                        return 0;
                    }
                    replayer.pause();
                    send(ctx, "\u00a77[CRPI] \u00a7f" + replayer.botName() + "\u00a77 "
                        + (replayer.state() == ActionReplayer.State.RUNNING ? "已继续" : "已暂停") + "（tick " + replayer.tickIndex() + "）\u00a7r");
                    return 1;
                })));

        replay.then(net.minecraft.commands.Commands.literal("stop")
            .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                .suggests(CrpiCommands::suggestBots)
                .executes(ctx -> {
                    String bot = StringArgumentType.getString(ctx, "bot");
                    send(ctx, RecordingManager.stopReplay(bot)
                        ? "\u00a77[CRPI] 已停止 \u00a7f" + bot + "\u00a77 的回放（假人保留）\u00a7r"
                        : "\u00a7c" + bot + " 没有进行中的回放\u00a7r");
                    return 1;
                })));

        replay.then(net.minecraft.commands.Commands.literal("speed")
            .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                .suggests(CrpiCommands::suggestBots)
                .then(net.minecraft.commands.Commands.argument("speed", DoubleArgumentType.doubleArg(0.05, 10.0))
                    .executes(ctx -> {
                        ActionReplayer replayer = requireReplay(ctx);
                        if (replayer == null) {
                            return 0;
                        }
                        replayer.setSpeed(DoubleArgumentType.getDouble(ctx, "speed"));
                        send(ctx, "\u00a77[CRPI] \u00a7f" + replayer.botName() + "\u00a77 播放速度: \u00a7f" + FMT.format(replayer.speed()) + "x\u00a7r");
                        return 1;
                    })
                    .then(net.minecraft.commands.Commands.literal("ramp")
                        .then(net.minecraft.commands.Commands.argument("start", DoubleArgumentType.doubleArg(0.05, 10.0))
                            .then(net.minecraft.commands.Commands.argument("end", DoubleArgumentType.doubleArg(0.05, 10.0))
                                .then(net.minecraft.commands.Commands.argument("duration", IntegerArgumentType.integer(1))
                                    .executes(ctx -> {
                                        ActionReplayer replayer = requireReplay(ctx);
                                        if (replayer == null) {
                                            return 0;
                                        }
                                        if (!tasAllowed(ctx)) {
                                            return 0;
                                        }
                                        replayer.setSpeedRamp(
                                            DoubleArgumentType.getDouble(ctx, "start"),
                                            DoubleArgumentType.getDouble(ctx, "end"),
                                            IntegerArgumentType.getInteger(ctx, "duration")
                                        );
                                        send(ctx, "\u00a77[CRPI] \u00a7f" + replayer.botName() + "\u00a77 速度渐变: "
                                            + FMT.format(DoubleArgumentType.getDouble(ctx, "start")) + "x \u2192 "
                                            + FMT.format(DoubleArgumentType.getDouble(ctx, "end")) + "x（"
                                            + IntegerArgumentType.getInteger(ctx, "duration") + " tick）\u00a7r");
                                        return 1;
                                    }))))))));

        replay.then(net.minecraft.commands.Commands.literal("step")
            .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                .suggests(CrpiCommands::suggestBots)
                .executes(ctx -> stepReplay(ctx, 1))
                .then(net.minecraft.commands.Commands.argument("count", IntegerArgumentType.integer(1))
                    .executes(ctx -> stepReplay(ctx, IntegerArgumentType.getInteger(ctx, "count"))))));

        replay.then(net.minecraft.commands.Commands.literal("stepback")
            .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                .suggests(CrpiCommands::suggestBots)
                .executes(ctx -> stepbackReplay(ctx, 1))
                .then(net.minecraft.commands.Commands.argument("count", IntegerArgumentType.integer(1))
                    .executes(ctx -> stepbackReplay(ctx, IntegerArgumentType.getInteger(ctx, "count"))))));

        replay.then(net.minecraft.commands.Commands.literal("reverse")
            .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                .suggests(CrpiCommands::suggestBots)
                .executes(ctx -> reverseReplay(ctx, -1))
                .then(net.minecraft.commands.Commands.literal("from")
                    .then(net.minecraft.commands.Commands.argument("tick", IntegerArgumentType.integer(0))
                        .executes(ctx -> reverseReplay(ctx, IntegerArgumentType.getInteger(ctx, "tick")))))));

        replay.then(net.minecraft.commands.Commands.literal("save")
            .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                .suggests(CrpiCommands::suggestBots)
                .then(net.minecraft.commands.Commands.argument("name", StringArgumentType.word())
                    .executes(ctx -> {
                        ActionReplayer replayer = requireReplay(ctx);
                        if (replayer == null) {
                            return 0;
                        }
                        String name = StringArgumentType.getString(ctx, "name");
                        if (!tasAllowed(ctx)) {
                            return 0;
                        }
                        if (replayer.saveState(name)) {
                            send(ctx, "\u00a77[CRPI] 存档点已保存: \u00a7f" + replayer.botName() + "#" + name + "\u00a77（tick " + replayer.tickIndex() + "）\u00a7r");
                        } else {
                            send(ctx, "\u00a7c存档失败（数量已达上限 " + RecordingConfig.savestateLimit() + "）\u00a7r");
                        }
                        return 1;
                    }))));

        replay.then(net.minecraft.commands.Commands.literal("loadstate")
            .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                .suggests(CrpiCommands::suggestBots)
                .then(net.minecraft.commands.Commands.argument("name", StringArgumentType.word())
                    .suggests(CrpiCommands::suggestSavestates)
                    .executes(ctx -> {
                        ActionReplayer replayer = requireReplay(ctx);
                        if (replayer == null) {
                            return 0;
                        }
                        String name = StringArgumentType.getString(ctx, "name");
                        if (!tasAllowed(ctx)) {
                            return 0;
                        }
                        send(ctx, replayer.loadState(name)
                            ? "\u00a77[CRPI] 已读档 \u00a7f" + replayer.botName() + "#" + name + "\u00a77（tick " + replayer.tickIndex() + "）\u00a7r"
                            : "\u00a7c存档不存在: " + name + "\u00a7r");
                        return 1;
                    }))));

        replay.then(net.minecraft.commands.Commands.literal("states")
            .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                .suggests(CrpiCommands::suggestBots)
                .executes(ctx -> {
                    ActionReplayer replayer = requireReplay(ctx);
                    if (replayer == null) {
                        return 0;
                    }
                    if (!tasAllowed(ctx)) {
                        return 0;
                    }
                    List<String> names = replayer.listStates();
                    send(ctx, names.isEmpty()
                        ? "\u00a77[CRPI] \u00a7f" + replayer.botName() + "\u00a77 暂无存档点\u00a7r"
                        : "\u00a77[CRPI] \u00a7f" + replayer.botName() + "\u00a77 存档点: \u00a7f" + String.join("\u00a77, \u00a7f", names) + "\u00a7r");
                    return 1;
                })
                .then(net.minecraft.commands.Commands.literal("delete")
                    .then(net.minecraft.commands.Commands.argument("name", StringArgumentType.word())
                        .suggests(CrpiCommands::suggestSavestates)
                        .executes(ctx -> {
                            ActionReplayer replayer = requireReplay(ctx);
                            if (replayer == null) {
                                return 0;
                            }
                            String name = StringArgumentType.getString(ctx, "name");
                            if (!tasAllowed(ctx)) {
                                return 0;
                            }
                            send(ctx, replayer.deleteState(name)
                                ? "\u00a77[CRPI] 已删除存档点 \u00a7f" + name + "\u00a7r"
                                : "\u00a7c存档不存在: " + name + "\u00a7r");
                            return 1;
                        })))));

        replay.then(net.minecraft.commands.Commands.literal("loop")
            .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                .suggests(CrpiCommands::suggestBots)
                .then(net.minecraft.commands.Commands.argument("value", BoolArgumentType.bool())
                    .executes(ctx -> {
                        ActionReplayer replayer = requireReplay(ctx);
                        if (replayer == null) {
                            return 0;
                        }
                        replayer.setLoop(BoolArgumentType.getBool(ctx, "value"));
                        send(ctx, "\u00a77[CRPI] \u00a7f" + replayer.botName() + "\u00a77 循环播放: " + (replayer.loop() ? "\u00a7a开\u00a7r" : "\u00a7c关\u00a7r"));
                        return 1;
                    }))));

        replay.then(net.minecraft.commands.Commands.literal("seek")
            .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                .suggests(CrpiCommands::suggestBots)
                .then(net.minecraft.commands.Commands.argument("tick", IntegerArgumentType.integer(0))
                    .executes(ctx -> {
                        ActionReplayer replayer = requireReplay(ctx);
                        if (replayer == null) {
                            return 0;
                        }
                        replayer.seek(IntegerArgumentType.getInteger(ctx, "tick"));
                        send(ctx, "\u00a77[CRPI] \u00a7f" + replayer.botName() + "\u00a77 已跳转到 tick \u00a7f" + replayer.tickIndex() + "\u00a7r");
                        return 1;
                    }))));

        replay.then(net.minecraft.commands.Commands.literal("status")
            .executes(ctx -> replayStatus(ctx, null))
            .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                .suggests(CrpiCommands::suggestBots)
                .executes(ctx -> replayStatus(ctx, StringArgumentType.getString(ctx, "bot")))));

        return replay;
    }

    private static ActionReplayer requireReplay(CommandContext<CommandSourceStack> ctx) {
        ActionReplayer replayer = RecordingManager.getReplay(StringArgumentType.getString(ctx, "bot"));
        if (replayer == null) {
            send(ctx, "\u00a7c该假人没有加载录制\u00a7r");
        }
        return replayer;
    }

    private static boolean tasAllowed(CommandContext<CommandSourceStack> ctx) {
        if (!RecordingConfig.tasEnabled()) {
            send(ctx, "\u00a7cTAS 控制已禁用（规则 tasEnable=false）\u00a7r");
            return false;
        }
        return true;
    }

    private static int stepReplay(CommandContext<CommandSourceStack> ctx, int count) {
        if (!tasAllowed(ctx)) {
            return 0;
        }
        ActionReplayer replayer = requireReplay(ctx);
        if (replayer == null) {
            return 0;
        }
        replayer.step(count);
        send(ctx, "\u00a77[CRPI] \u00a7f" + replayer.botName() + "\u00a77 前进 \u00a7f" + count + "\u00a77 tick \u2192 \u00a7f" + replayer.tickIndex() + "/" + replayer.totalTicks() + "\u00a77（已暂停）\u00a7r");
        return 1;
    }

    private static int stepbackReplay(CommandContext<CommandSourceStack> ctx, int count) {
        if (!tasAllowed(ctx)) {
            return 0;
        }
        ActionReplayer replayer = requireReplay(ctx);
        if (replayer == null) {
            return 0;
        }
        replayer.stepBack(count);
        send(ctx, "\u00a77[CRPI] \u00a7f" + replayer.botName() + "\u00a77 回退 \u00a7f" + count + "\u00a77 tick \u2192 \u00a7f" + replayer.tickIndex() + "/" + replayer.totalTicks() + "\u00a7r");
        return 1;
    }

    private static int reverseReplay(CommandContext<CommandSourceStack> ctx, int fromTick) {
        if (!tasAllowed(ctx)) {
            return 0;
        }
        ActionReplayer replayer = requireReplay(ctx);
        if (replayer == null) {
            return 0;
        }
        replayer.reverse(fromTick);
        send(ctx, "\u00a77[CRPI] \u00a7f" + replayer.botName() + "\u00a77 开始倒放"
            + (fromTick >= 0 ? "（从 tick " + fromTick + "）" : "")
            + "，仅回放位置与视角\u00a7r");
        return 1;
    }

    private static int loadReplay(CommandContext<CommandSourceStack> ctx) {
        String file = StringArgumentType.getString(ctx, "file");
        String botName = StringArgumentType.getString(ctx, "bot");
        ServerPlayer bot = ctx.getSource().getServer().getPlayerList().getPlayer(botName);
        if (bot == null) {
            send(ctx, "\u00a7c假人不在线: " + botName + "（先用 \u00a7f/player " + botName + " spawn\u00a77 生成）\u00a7r");
            return 0;
        }
        if (!CarpetIntegration.isFake(bot)) {
            send(ctx, "\u00a7c" + botName + " 不是假人，重放仅支持 Carpet 假人\u00a7r");
            return 0;
        }
        if (!CarpetIntegration.playerCommandEnabled()) {
            send(ctx, "\u00a7cCarpet 规则 commandPlayer 已禁用，重放功能不可用\u00a7r");
            return 0;
        }
        if (RecordingManager.loadReplay(bot, file)) {
            Recording recording = RecordingManager.load(file);
            send(ctx, "\u00a77[CRPI] \u00a7f" + botName + "\u00a77 已加载 \u00a7f" + file
                + "\u00a77（" + recording.frames.size() / 20 + " 秒）— /crpi replay start " + botName + "\u00a7r");
        } else {
            send(ctx, "\u00a7c加载失败：录制不存在、假人已加载其它录制，或超出并发上限（maxConcurrentReplays="
                + RecordingConfig.maxConcurrentReplays() + "）\u00a7r");
        }
        return 1;
    }

    private static int startReplay(CommandContext<CommandSourceStack> ctx, int delay) {
        String botName = StringArgumentType.getString(ctx, "bot");
        ActionReplayer replayer = RecordingManager.getReplay(botName);
        if (replayer == null) {
            send(ctx, "\u00a7c" + botName + " 未加载录制，先执行 /crpi replay load\u00a7r");
            return 0;
        }
        replayer.start(delay);
        send(ctx, "\u00a77[CRPI] \u00a7f" + botName + "\u00a77 开始重放" + (delay > 0 ? "（延迟 " + delay + " tick）" : "") + "\u00a7r");
        return 1;
    }

    private static int replayStatus(CommandContext<CommandSourceStack> ctx, String botName) {
        if (botName != null) {
            ActionReplayer replayer = RecordingManager.getReplay(botName);
            if (replayer == null) {
                send(ctx, "\u00a7c" + botName + " 未加载录制\u00a7r");
                return 0;
            }
            send(ctx, "\u00a77[CRPI] \u00a7f" + botName + "\u00a77: " + stateText(replayer)
                + "\u00a77 | tick \u00a7f" + replayer.tickIndex() + "/" + replayer.totalTicks()
                + "\u00a77 | 速度 \u00a7f" + FMT.format(replayer.speed()) + "x"
                + "\u00a77 | 循环 " + (replayer.loop() ? "\u00a7a开\u00a7r" : "\u00a7c关\u00a7r")
                + (replayer.remainingDelay() > 0 ? "\u00a77 | 延迟 \u00a7f" + replayer.remainingDelay() + "\u00a77 tick\u00a7r" : "\u00a7r"));
            return 1;
        }
        List<String> names = RecordingManager.listReplays();
        if (names.isEmpty()) {
            send(ctx, "\u00a77[CRPI] 无进行中的重放\u00a7r");
            return 1;
        }
        StringBuilder sb = new StringBuilder("\u00a77[CRPI] 重放列表:\u00a7r\n");
        for (String name : names) {
            ActionReplayer replayer = RecordingManager.getReplay(name);
            sb.append("\u00a77  \u00a7f").append(name).append("\u00a77 - ").append(stateText(replayer))
                .append("\u00a77 (tick ").append(replayer.tickIndex()).append("/").append(replayer.totalTicks()).append(")\u00a7r\n");
        }
        send(ctx, sb.toString());
        return 1;
    }

    private static String stateText(ActionReplayer replayer) {
        return switch (replayer.state()) {
            case RUNNING -> "\u00a7a播放中\u00a7r";
            case PAUSED -> "\u00a7e已暂停\u00a7r";
            case LOADED -> "\u00a77已加载\u00a7r";
        };
    }

    private static CompletableFuture<Suggestions> suggestSavestates(CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        ActionReplayer replayer = RecordingManager.getReplay(StringArgumentType.getString(ctx, "bot"));
        if (replayer != null) {
            for (String name : replayer.listStates()) {
                builder.suggest(name);
            }
        }
        return builder.buildFuture();
    }

    // ---- state ----

    private static LiteralArgumentBuilder<CommandSourceStack> registerState() {
        return net.minecraft.commands.Commands.literal("state").requires(OP)
            .then(stateBool("godmode", (s, v) -> s.godmode = v))
            .then(stateBool("invulnerable", (s, v) -> s.godmode = v))
            .then(stateBool("collision", (s, v) -> s.noClip = !v))
            .then(stateBool("invisible", (s, v) -> s.invisible = v))
            .then(net.minecraft.commands.Commands.literal("gamemode")
                .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                    .suggests(CrpiCommands::suggestPlayers)
                    .then(net.minecraft.commands.Commands.argument("mode", StringArgumentType.word())
                        .suggests((c, b) -> {
                            b.suggest("survival");
                            b.suggest("creative");
                            b.suggest("adventure");
                            b.suggest("spectator");
                            b.suggest("none");
                            return b.buildFuture();
                        })
                        .executes(ctx -> {
                            ServerPlayer bot = requireBot(ctx);
                            if (bot == null) {
                                return 0;
                            }
                            String mode = StringArgumentType.getString(ctx, "mode");
                            BotStateManager.BotState state = currentState(bot);
                            if (mode.equals("none")) {
                                state.lockedMode = null;
                            } else {
                                state.lockedMode = net.minecraft.world.level.GameType.byId(mode);
                                if (state.lockedMode == null) {
                                    send(ctx, "\u00a7c无效的游戏模式: " + mode + "\u00a7r");
                                    return 0;
                                }
                            }
                            BotStateManager.apply(ctx.getSource().getServer(), bot, state);
                            send(ctx, "\u00a77[CRPI] \u00a7f" + bot.getGameProfile().name() + "\u00a77 游戏模式锁定: \u00a7f" + mode + "\u00a7r");
                            return 1;
                        }))))
            .then(net.minecraft.commands.Commands.literal("glowing")
                .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                    .suggests(CrpiCommands::suggestPlayers)
                    .then(net.minecraft.commands.Commands.argument("color", StringArgumentType.word())
                        .suggests((c, b) -> {
                            for (String color : new String[]{"red", "gold", "yellow", "green", "aqua", "blue", "light_purple", "white", "false"}) {
                                b.suggest(color);
                            }
                            return b.buildFuture();
                        })
                        .executes(ctx -> {
                            ServerPlayer bot = requireBot(ctx);
                            if (bot == null) {
                                return 0;
                            }
                            String color = StringArgumentType.getString(ctx, "color");
                            BotStateManager.BotState state = currentState(bot);
                            state.glowColor = color.equals("false") ? null : color;
                            BotStateManager.apply(ctx.getSource().getServer(), bot, state);
                            send(ctx, "\u00a77[CRPI] \u00a7f" + bot.getGameProfile().name() + "\u00a77 发光: " + (state.glowColor == null ? "\u00a7c关\u00a7r" : "\u00a7f" + state.glowColor + "\u00a7r"));
                            return 1;
                        }))))
            .then(net.minecraft.commands.Commands.literal("reset")
                .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                    .suggests(CrpiCommands::suggestPlayers)
                    .executes(ctx -> {
                        ServerPlayer bot = requireBot(ctx);
                        if (bot == null) {
                            return 0;
                        }
                        BotStateManager.reset(ctx.getSource().getServer(), bot);
                        send(ctx, "\u00a77[CRPI] \u00a7f" + bot.getGameProfile().name() + "\u00a77 状态已重置\u00a7r");
                        return 1;
                    })))
            .then(net.minecraft.commands.Commands.literal("apply")
                .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                    .suggests(CrpiCommands::suggestPlayers)
                    .then(net.minecraft.commands.Commands.argument("config", StringArgumentType.word())
                        .suggests(CrpiCommands::suggestStateConfigs)
                        .executes(ctx -> {
                            ServerPlayer bot = requireBot(ctx);
                            if (bot == null) {
                                return 0;
                            }
                            String config = StringArgumentType.getString(ctx, "config");
                            java.nio.file.Path file = BotStateManager.stateConfigDir(
                                ctx.getSource().getServer().getSavePath(net.minecraft.world.level.storage.LevelResource.ROOT))
                                .resolve(config.replaceAll("[^\\w\\-]", "_") + ".json");
                            send(ctx, BotStateManager.applyConfig(ctx.getSource().getServer(), bot, file)
                                ? "\u00a77[CRPI] \u00a7f" + bot.getGameProfile().name() + "\u00a77 已应用配置 \u00a7f" + config + "\u00a7r"
                                : "\u00a7c配置不存在或无效: " + file + "\u00a7r");
                            return 1;
                        }))));
    }

    @FunctionalInterface
    private interface StateSetter {
        void set(BotStateManager.BotState state, boolean value);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> stateBool(String name, StateSetter setter) {
        return net.minecraft.commands.Commands.literal(name)
            .then(net.minecraft.commands.Commands.argument("bot", StringArgumentType.word())
                .suggests(CrpiCommands::suggestPlayers)
                .then(net.minecraft.commands.Commands.argument("value", BoolArgumentType.bool())
                    .executes(ctx -> {
                        ServerPlayer bot = requireBot(ctx);
                        if (bot == null) {
                            return 0;
                        }
                        boolean value = BoolArgumentType.getBool(ctx, "value");
                        BotStateManager.BotState state = currentState(bot);
                        setter.set(state, value);
                        BotStateManager.apply(ctx.getSource().getServer(), bot, state);
                        send(ctx, "\u00a77[CRPI] \u00a7f" + bot.getGameProfile().name() + "\u00a77 " + name + ": " + (value ? "\u00a7a开\u00a7r" : "\u00a7c关\u00a7r"));
                        return 1;
                    })));
    }

    private static ServerPlayer requireBot(CommandContext<CommandSourceStack> ctx) {
        String botName = StringArgumentType.getString(ctx, "bot");
        ServerPlayer bot = ctx.getSource().getServer().getPlayerList().getPlayer(botName);
        if (bot == null) {
            send(ctx, "\u00a7c假人不在线: " + botName + "\u00a7r");
            return null;
        }
        if (!CarpetIntegration.isFake(bot)) {
            send(ctx, "\u00a7c" + botName + " 不是假人，状态管理仅支持 Carpet 假人\u00a7r");
            return null;
        }
        return bot;
    }

    private static BotStateManager.BotState currentState(ServerPlayer bot) {
        BotStateManager.BotState state = BotStateManager.getState(bot.getGameProfile().name());
        if (state == null) {
            state = new BotStateManager.BotState(RecordingConfig.defaultGodmode(), false, false, null, null);
        }
        return state;
    }

    private static CompletableFuture<Suggestions> suggestStateConfigs(CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        java.nio.file.Path dir = BotStateManager.stateConfigDir(
            ctx.getSource().getServer().getSavePath(net.minecraft.world.level.storage.LevelResource.ROOT));
        if (java.nio.file.Files.isDirectory(dir)) {
            try (var stream = java.nio.file.Files.list(dir)) {
                stream.filter(p -> p.toString().endsWith(".json"))
                    .forEach(p -> builder.suggest(p.getFileName().toString().replace(".json", "")));
            } catch (java.io.IOException ignored) {
            }
        }
        return builder.buildFuture();
    }

    // ---- suggestions ----

    private static CompletableFuture<Suggestions> suggestRecordings(CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        for (String name : RecordingManager.listRecordings()) {
            builder.suggest(name);
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestPlayers(CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        for (ServerPlayer player : ctx.getSource().getServer().getPlayerList().getPlayers()) {
            builder.suggest(player.getGameProfile().name());
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestBots(CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        for (String name : RecordingManager.listReplays()) {
            builder.suggest(name);
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestRecordingPlayers(CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        for (String entry : RecordingManager.activeRecordings()) {
            String name = entry.substring(0, entry.indexOf(' '));
            builder.suggest(name);
        }
        return builder.buildFuture();
    }

    private static void send(CommandContext<CommandSourceStack> ctx, String message) {
        ctx.getSource().sendMessage(Component.literal(message));
    }
}
