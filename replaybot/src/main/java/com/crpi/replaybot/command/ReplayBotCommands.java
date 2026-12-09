package com.crpi.replaybot.command;

import com.crpi.replaybot.engine.ReplayEngine;
import com.crpi.replaybot.engine.ReplayScheduler;
import com.crpi.replaybot.engine.ReplayStatus;
import com.crpi.replaybot.queue.ReplayQueue;
import com.crpi.replaybot.record.RecordingSessions;
import com.crpi.replaybot.record.ReplayTimeline;
import com.crpi.replaybot.state.BotStateController;
import com.crpi.replaybot.trigger.TriggerSystem;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;
import static com.mojang.brigadier.arguments.StringArgumentType.word;
import static com.mojang.brigadier.arguments.StringArgumentType.string;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg;
import static com.mojang.brigadier.arguments.BoolArgumentType.bool;
import static com.mojang.brigadier.arguments.LongArgumentType.longArg;

/**
 * /crpi rb command tree. Commands only touch the Replay API
 * (RecordingSessions / ReplayScheduler / ReplayEngine / TriggerSystem /
 * ReplayQueue / BotStateController); never Minecraft internals.
 */
public final class ReplayBotCommands {
    private static final Predicate<CommandSourceStack> OP =
        source -> Commands.ADMINS_CHECK.allows(source.getPermissions());

    private ReplayBotCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> rb = literal("rb").requires(OP);

        rb.then(recordNode());
        rb.then(fileNode());
        rb.then(playNode());
        rb.then(pauseNode());
        rb.then(stopNode());
        rb.then(seekNode());
        rb.then(speedNode());
        rb.then(reverseNode());
        rb.then(loopNode());
        rb.then(statusNode());
        rb.then(stepNode());
        rb.then(stepBackNode());
        rb.then(saveNode());
        rb.then(loadNode());
        rb.then(statesNode());
        rb.then(triggerNode());
        rb.then(queueNode());
        rb.then(stateNode());

        dispatcher.register(literal("crpi").then(rb));
    }

    // ---- record ----

    private static LiteralArgumentBuilder<CommandSourceStack> recordNode() {
        LiteralArgumentBuilder<CommandSourceStack> record = literal("record");
        record.then(literal("start")
            .then(argument("player", word())
                .executes(ReplayBotCommands::recordStart)));
        record.then(literal("stop")
            .then(argument("player", word())
                .executes(ReplayBotCommands::recordStop)));
        record.then(literal("cancel")
            .then(argument("player", word())
                .executes(ReplayBotCommands::recordCancel)));
        record.then(literal("status")
            .executes(ReplayBotCommands::recordStatus));
        return record;
    }

    private static int recordStart(CommandContext<CommandSourceStack> ctx) {
        String player = ctx.getArgument("player", String.class);
        boolean ok = RecordingSessions.start(ctx.getSource().getServer(), player);
        send(ctx, ok ? "recording started: " + player : "failed to start (not a fake player or already recording)");
        return ok ? 1 : 0;
    }

    private static int recordStop(CommandContext<CommandSourceStack> ctx) {
        String player = ctx.getArgument("player", String.class);
        ReplayTimeline timeline = RecordingSessions.stop(player, true);
        send(ctx, timeline == null
            ? "no active recording for " + player
            : "saved " + timeline.name + " (" + timeline.size() + " events)");
        return 1;
    }

    private static int recordCancel(CommandContext<CommandSourceStack> ctx) {
        String player = ctx.getArgument("player", String.class);
        send(ctx, RecordingSessions.cancel(player) ? "recording cancelled: " + player : "no active recording for " + player);
        return 1;
    }

    private static int recordStatus(CommandContext<CommandSourceStack> ctx) {
        List<String> active = RecordingSessions.activeRecordings();
        send(ctx, active.isEmpty() ? "no active recordings" : "recordings: " + String.join(", ", active));
        return 1;
    }

    // ---- file ----

    private static LiteralArgumentBuilder<CommandSourceStack> fileNode() {
        LiteralArgumentBuilder<CommandSourceStack> file = literal("file");
        file.then(literal("list").executes(ReplayBotCommands::fileList));
        file.then(literal("info")
            .then(argument("file", word())
                .executes(ReplayBotCommands::fileInfo)));
        file.then(literal("export")
            .then(argument("file", word())
                .executes(ReplayBotCommands::fileExport)));
        file.then(literal("rename")
            .then(argument("old", word())
                .then(argument("new", word())
                    .executes(ReplayBotCommands::fileRename))));
        file.then(literal("delete")
            .then(argument("file", word())
                .executes(ReplayBotCommands::fileDelete)));
        return file;
    }

    private static int fileList(CommandContext<CommandSourceStack> ctx) {
        List<String> files = RecordingSessions.listRecordings();
        send(ctx, files.isEmpty() ? "no recordings" : "recordings (" + files.size() + "): " + String.join(", ", files));
        return 1;
    }

    private static int fileInfo(CommandContext<CommandSourceStack> ctx) {
        String name = ctx.getArgument("file", String.class);
        ReplayTimeline timeline = RecordingSessions.load(name);
        if (timeline == null) {
            send(ctx, "file not found: " + name);
            return 0;
        }
        send(ctx, name + " author=" + timeline.author + " gamemode=" + timeline.gameMode
            + " events=" + timeline.size() + " duration=" + timeline.durationTicks() + " ticks"
            + " size=" + RecordingSessions.fileSize(name) + " bytes");
        return 1;
    }

    private static int fileExport(CommandContext<CommandSourceStack> ctx) {
        String name = ctx.getArgument("file", String.class);
        ReplayTimeline timeline = RecordingSessions.load(name);
        if (timeline == null) {
            send(ctx, "file not found: " + name);
            return 0;
        }
        var nbt = com.crpi.replaybot.format.ReplayFile.toNbt(timeline);
        send(ctx, "export " + name + ": header format=" + nbt.getCompoundOrEmpty("header").getString("format")
            + " version=" + nbt.getCompoundOrEmpty("header").getInt("version"));
        return 1;
    }

    private static int fileRename(CommandContext<CommandSourceStack> ctx) {
        String oldName = ctx.getArgument("old", String.class);
        String newName = ctx.getArgument("new", String.class);
        send(ctx, RecordingSessions.rename(oldName, newName) ? "renamed" : "rename failed");
        return 1;
    }

    private static int fileDelete(CommandContext<CommandSourceStack> ctx) {
        String name = ctx.getArgument("file", String.class);
        send(ctx, RecordingSessions.delete(name) ? "deleted: " + name : "delete failed");
        return 1;
    }

    // ---- play / pause / stop ----

    private static LiteralArgumentBuilder<CommandSourceStack> playNode() {
        LiteralArgumentBuilder<CommandSourceStack> play = literal("play");
        play.then(argument("bot", word())
            .then(argument("file", word())
                .executes(ReplayBotCommands::play)));
        return play;
    }

    private static int play(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        String file = ctx.getArgument("file", String.class);
        ReplayEngine engine = ReplayScheduler.play(ctx.getSource().getServer(), bot, file);
        send(ctx, engine == null ? "play failed (bot offline / file missing / limit)" : "playing " + file + " on " + bot);
        return engine == null ? 0 : 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> pauseNode() {
        LiteralArgumentBuilder<CommandSourceStack> pause = literal("pause");
        pause.then(argument("bot", word()).executes(ReplayBotCommands::pause));
        return pause;
    }

    private static int pause(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        ReplayEngine engine = ReplayScheduler.get(bot);
        if (engine == null) {
            send(ctx, "no replay for " + bot);
            return 0;
        }
        engine.pause();
        send(ctx, "paused " + bot + " at tick " + engine.tickIndex());
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> stopNode() {
        LiteralArgumentBuilder<CommandSourceStack> stop = literal("stop");
        stop.then(argument("bot", word()).executes(ReplayBotCommands::stop));
        return stop;
    }

    private static int stop(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        send(ctx, ReplayScheduler.stop(bot) ? "stopped " + bot : "no replay for " + bot);
        return 1;
    }

    // ---- seek / speed / reverse / loop / status ----

    private static LiteralArgumentBuilder<CommandSourceStack> seekNode() {
        LiteralArgumentBuilder<CommandSourceStack> seek = literal("seek");
        seek.then(argument("bot", word())
            .then(argument("tick", longArg(0))
                .executes(ReplayBotCommands::seek)));
        return seek;
    }

    private static int seek(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        long tick = ctx.getArgument("tick", Long.class);
        ReplayEngine engine = ReplayScheduler.get(bot);
        if (engine == null) {
            send(ctx, "no replay for " + bot);
            return 0;
        }
        engine.seek(tick);
        send(ctx, "seeked " + bot + " to tick " + engine.tickIndex() + "/" + engine.maxTick());
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> speedNode() {
        LiteralArgumentBuilder<CommandSourceStack> speed = literal("speed");
        speed.then(argument("bot", word())
            .then(argument("speed", doubleArg(0.05, 10.0))
                .executes(ReplayBotCommands::speed)
                .then(literal("ramp")
                    .then(argument("to", doubleArg(0.05, 10.0))
                        .then(argument("ticks", integer(1))
                            .executes(ReplayBotCommands::speedRamp))))));
        return speed;
    }

    private static int speed(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        double speed = ctx.getArgument("speed", Double.class);
        ReplayEngine engine = ReplayScheduler.get(bot);
        if (engine == null) {
            send(ctx, "no replay for " + bot);
            return 0;
        }
        engine.setSpeed(speed);
        send(ctx, "speed " + bot + " = " + engine.speed());
        return 1;
    }

    private static int speedRamp(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        double start = ctx.getArgument("speed", Double.class);
        double to = ctx.getArgument("to", Double.class);
        int ticks = ctx.getArgument("ticks", Integer.class);
        ReplayEngine engine = ReplayScheduler.get(bot);
        if (engine == null) {
            send(ctx, "no replay for " + bot);
            return 0;
        }
        engine.setSpeedRamp(start, to, ticks);
        send(ctx, "speed ramp " + bot + " " + start + " -> " + to + " over " + ticks + " ticks");
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> reverseNode() {
        LiteralArgumentBuilder<CommandSourceStack> reverse = literal("reverse");
        reverse.then(argument("bot", word())
            .executes(ReplayBotCommands::reverse)
            .then(argument("fromTick", longArg(0))
                .executes(ReplayBotCommands::reverseFrom)));
        return reverse;
    }

    private static int reverse(CommandContext<CommandSourceStack> ctx) {
        return reverseTo(ctx, -1);
    }

    private static int reverseFrom(CommandContext<CommandSourceStack> ctx) {
        return reverseTo(ctx, ctx.getArgument("fromTick", Long.class));
    }

    private static int reverseTo(CommandContext<CommandSourceStack> ctx, long fromTick) {
        String bot = ctx.getArgument("bot", String.class);
        ReplayEngine engine = ReplayScheduler.get(bot);
        if (engine == null) {
            send(ctx, "no replay for " + bot);
            return 0;
        }
        engine.reverse(fromTick);
        send(ctx, "reversing " + bot + " from tick " + engine.tickIndex());
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> loopNode() {
        LiteralArgumentBuilder<CommandSourceStack> loop = literal("loop");
        loop.then(argument("bot", word())
            .then(argument("on", bool())
                .executes(ReplayBotCommands::loop)));
        return loop;
    }

    private static int loop(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        boolean on = ctx.getArgument("on", Boolean.class);
        ReplayEngine engine = ReplayScheduler.get(bot);
        if (engine == null) {
            send(ctx, "no replay for " + bot);
            return 0;
        }
        engine.setLoop(on);
        send(ctx, "loop " + bot + " = " + on);
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> statusNode() {
        LiteralArgumentBuilder<CommandSourceStack> status = literal("status");
        status.then(argument("bot", word()).executes(ReplayBotCommands::status));
        return status;
    }

    private static int status(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        ReplayEngine engine = ReplayScheduler.get(bot);
        if (engine == null) {
            send(ctx, "no replay for " + bot);
            return 0;
        }
        send(ctx, bot + " status=" + engine.status() + " tick=" + engine.tickIndex() + "/" + engine.maxTick()
            + " speed=" + engine.speed() + " loop=" + engine.loop() + " reverse=" + engine.isReverse());
        return 1;
    }

    // ---- TAS: step / stepback / save / load / states ----

    private static LiteralArgumentBuilder<CommandSourceStack> stepNode() {
        LiteralArgumentBuilder<CommandSourceStack> step = literal("step");
        step.then(argument("bot", word())
            .executes(ReplayBotCommands::step)
            .then(argument("ticks", integer(1))
                .executes(ReplayBotCommands::stepN)));
        return step;
    }

    private static int step(CommandContext<CommandSourceStack> ctx) {
        return stepTo(ctx, 1);
    }

    private static int stepN(CommandContext<CommandSourceStack> ctx) {
        return stepTo(ctx, ctx.getArgument("ticks", Integer.class));
    }

    private static int stepTo(CommandContext<CommandSourceStack> ctx, int n) {
        String bot = ctx.getArgument("bot", String.class);
        ReplayEngine engine = ReplayScheduler.get(bot);
        if (engine == null) {
            send(ctx, "no replay for " + bot);
            return 0;
        }
        engine.step(n);
        send(ctx, "stepped " + bot + " -> tick " + engine.tickIndex());
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> stepBackNode() {
        LiteralArgumentBuilder<CommandSourceStack> stepback = literal("stepback");
        stepback.then(argument("bot", word())
            .executes(ReplayBotCommands::stepBack)
            .then(argument("ticks", integer(1))
                .executes(ReplayBotCommands::stepBackN)));
        return stepback;
    }

    private static int stepBack(CommandContext<CommandSourceStack> ctx) {
        return stepBackTo(ctx, 1);
    }

    private static int stepBackN(CommandContext<CommandSourceStack> ctx) {
        return stepBackTo(ctx, ctx.getArgument("ticks", Integer.class));
    }

    private static int stepBackTo(CommandContext<CommandSourceStack> ctx, int n) {
        String bot = ctx.getArgument("bot", String.class);
        ReplayEngine engine = ReplayScheduler.get(bot);
        if (engine == null) {
            send(ctx, "no replay for " + bot);
            return 0;
        }
        engine.stepBack(n);
        send(ctx, "stepped back " + bot + " -> tick " + engine.tickIndex());
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> saveNode() {
        LiteralArgumentBuilder<CommandSourceStack> save = literal("save");
        save.then(argument("bot", word())
            .then(argument("state", word())
                .executes(ReplayBotCommands::save)));
        return save;
    }

    private static int save(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        String state = ctx.getArgument("state", String.class);
        ReplayEngine engine = ReplayScheduler.get(bot);
        if (engine == null) {
            send(ctx, "no replay for " + bot);
            return 0;
        }
        send(ctx, engine.tas().save(state) ? "saved state " + state : "save failed (limit reached)");
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> loadNode() {
        LiteralArgumentBuilder<CommandSourceStack> load = literal("load");
        load.then(argument("bot", word())
            .then(argument("state", word())
                .executes(ReplayBotCommands::load)));
        return load;
    }

    private static int load(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        String state = ctx.getArgument("state", String.class);
        ReplayEngine engine = ReplayScheduler.get(bot);
        if (engine == null) {
            send(ctx, "no replay for " + bot);
            return 0;
        }
        send(ctx, engine.tas().load(state) ? "loaded state " + state : "state not found: " + state);
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> statesNode() {
        LiteralArgumentBuilder<CommandSourceStack> states = literal("states");
        states.then(argument("bot", word()).executes(ReplayBotCommands::states));
        return states;
    }

    private static int states(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        ReplayEngine engine = ReplayScheduler.get(bot);
        if (engine == null) {
            send(ctx, "no replay for " + bot);
            return 0;
        }
        List<String> states = engine.tas().listStates();
        send(ctx, states.isEmpty() ? "no savestates for " + bot : "savestates: " + String.join(", ", states));
        return 1;
    }

    // ---- trigger ----

    private static LiteralArgumentBuilder<CommandSourceStack> triggerNode() {
        LiteralArgumentBuilder<CommandSourceStack> trigger = literal("trigger");
        // single unambiguous branch: <bot> <event> <value> <recording>.
        // value-less events (onDamaged) pass 0 and it is ignored.
        trigger.then(literal("add")
            .then(argument("bot", word())
                .then(argument("event", word())
                    .then(argument("value", integer(0))
                        .then(argument("recording", word())
                            .executes(ReplayBotCommands::triggerAdd))))));
        trigger.then(literal("remove")
            .then(argument("bot", word())
                .then(argument("index", integer(0))
                    .executes(ReplayBotCommands::triggerRemove))));
        trigger.then(literal("list")
            .then(argument("bot", word())
                .executes(ReplayBotCommands::triggerList)));
        trigger.then(literal("clear")
            .then(argument("bot", word())
                .executes(ReplayBotCommands::triggerClear)));
        return trigger;
    }

    private static int triggerAdd(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        String base = ctx.getArgument("event", String.class);
        int value = ctx.getArgument("value", Integer.class);
        String recording = ctx.getArgument("recording", String.class);
        String event = base.equals("onDamaged") ? base : base + ":" + value;
        boolean ok = TriggerSystem.add(bot, event, recording);
        send(ctx, ok ? "trigger added: " + bot + " " + event + " -> " + recording : "invalid event: " + event);
        return ok ? 1 : 0;
    }

    private static int triggerRemove(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        int index = ctx.getArgument("index", Integer.class);
        send(ctx, TriggerSystem.remove(bot, index) ? "trigger removed" : "remove failed");
        return 1;
    }

    private static int triggerList(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        List<TriggerSystem.Trigger> triggers = TriggerSystem.list(bot);
        send(ctx, triggers.isEmpty()
            ? "no triggers for " + bot
            : "triggers: " + String.join(", ", triggers.stream().map(t -> t.event() + "->" + t.recording()).toList()));
        return 1;
    }

    private static int triggerClear(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        TriggerSystem.clear(bot);
        send(ctx, "triggers cleared: " + bot);
        return 1;
    }

    // ---- queue ----

    private static LiteralArgumentBuilder<CommandSourceStack> queueNode() {
        LiteralArgumentBuilder<CommandSourceStack> queue = literal("queue");
        queue.then(literal("add")
            .then(argument("bot", word())
                .then(argument("recording", word())
                    .executes(ReplayBotCommands::queueAdd)
                    .then(argument("times", integer(1))
                        .executes(ReplayBotCommands::queueAddTimes)))));
        queue.then(literal("repeat")
            .then(argument("bot", word())
                .then(argument("recording", word())
                    .then(argument("times", integer(1))
                        .executes(ReplayBotCommands::queueAddTimes)))));
        queue.then(literal("random")
            .then(argument("bot", word())
                .then(argument("recording", word())
                    .executes(ReplayBotCommands::queueAddRandom))));
        queue.then(literal("weighted")
            .then(argument("bot", word())
                .then(argument("recording", word())
                    .then(argument("weight", doubleArg(0.01, 1000.0))
                        .executes(ReplayBotCommands::queueAddWeighted)))));
        queue.then(literal("remove")
            .then(argument("bot", word())
                .then(argument("index", integer(0))
                    .executes(ReplayBotCommands::queueRemove))));
        queue.then(literal("clear")
            .then(argument("bot", word())
                .executes(ReplayBotCommands::queueClear)));
        queue.then(literal("start")
            .then(argument("bot", word())
                .executes(ReplayBotCommands::queueStart)));
        queue.then(literal("list")
            .then(argument("bot", word())
                .executes(ReplayBotCommands::queueList)));
        return queue;
    }

    private static int queueAdd(CommandContext<CommandSourceStack> ctx) {
        return queueAdd(ctx, 1, false, 0);
    }

    private static int queueAddTimes(CommandContext<CommandSourceStack> ctx) {
        return queueAdd(ctx, ctx.getArgument("times", Integer.class), false, 0);
    }

    private static int queueAddRandom(CommandContext<CommandSourceStack> ctx) {
        return queueAdd(ctx, 1, true, 0);
    }

    private static int queueAddWeighted(CommandContext<CommandSourceStack> ctx) {
        return queueAdd(ctx, 1, false, ctx.getArgument("weight", Double.class));
    }

    private static int queueAdd(CommandContext<CommandSourceStack> ctx, int times, boolean random, double weight) {
        String bot = ctx.getArgument("bot", String.class);
        String recording = ctx.getArgument("recording", String.class);
        boolean ok = ReplayQueue.add(bot, recording, times, random, weight);
        send(ctx, ok ? "queued: " + recording + " x" + times + (random ? " random" : "") + (weight > 0 ? " w=" + weight : "")
            : "queue add failed (file missing)");
        return ok ? 1 : 0;
    }

    private static int queueRemove(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        int index = ctx.getArgument("index", Integer.class);
        send(ctx, ReplayQueue.remove(bot, index) ? "queue entry removed" : "remove failed");
        return 1;
    }

    private static int queueClear(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        ReplayQueue.clear(bot);
        send(ctx, "queue cleared: " + bot);
        return 1;
    }

    private static int queueStart(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        send(ctx, ReplayQueue.start(bot, ctx.getSource().getServer())
            ? "queue started: " + bot : "queue start failed (empty, invalid recording, or bot unavailable)");
        return 1;
    }

    private static int queueList(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        List<ReplayQueue.Entry> entries = ReplayQueue.list(bot);
        send(ctx, entries.isEmpty()
            ? "queue empty: " + bot
            : "queue: " + String.join(", ", entries.stream().map(e -> e.recording() + " x" + e.times()).toList()));
        return 1;
    }

    // ---- state ----

    private static LiteralArgumentBuilder<CommandSourceStack> stateNode() {
        LiteralArgumentBuilder<CommandSourceStack> state = literal("state");
        state.then(literal("reset")
            .then(argument("bot", word())
                .executes(ReplayBotCommands::stateReset)));
        state.then(literal("god")
            .then(argument("bot", word())
                .then(argument("on", bool())
                    .executes(ReplayBotCommands::stateGod))));
        state.then(literal("gamemode")
            .then(argument("bot", word())
                .then(argument("mode", word())
                    .executes(ReplayBotCommands::stateGamemode))));
        return state;
    }

    private static int stateReset(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        send(ctx, BotStateController.reset(ctx.getSource().getServer(), bot) ? "state reset: " + bot : "bot offline");
        return 1;
    }

    private static int stateGod(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        boolean on = ctx.getArgument("on", Boolean.class);
        send(ctx, BotStateController.god(ctx.getSource().getServer(), bot, on) ? "god " + bot + " = " + on : "bot offline");
        return 1;
    }

    private static int stateGamemode(CommandContext<CommandSourceStack> ctx) {
        String bot = ctx.getArgument("bot", String.class);
        String mode = ctx.getArgument("mode", String.class);
        send(ctx, BotStateController.gamemode(ctx.getSource().getServer(), bot, mode)
            ? "gamemode " + bot + " = " + mode : "invalid mode or bot offline");
        return 1;
    }

    private static void send(CommandContext<CommandSourceStack> ctx, String message) {
        ctx.getSource().sendFeedback(() -> Component.literal("[CRPI] " + message), false);
    }
}
