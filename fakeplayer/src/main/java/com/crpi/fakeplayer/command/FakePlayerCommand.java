package com.crpi.fakeplayer.command;

import com.crpi.fakeplayer.action.ActionResult;
import com.crpi.fakeplayer.action.impl.AttackAction;
import com.crpi.fakeplayer.action.impl.CloseGuiAction;
import com.crpi.fakeplayer.action.impl.DigAction;
import com.crpi.fakeplayer.action.impl.DropItemAction;
import com.crpi.fakeplayer.action.impl.GuiClickAction;
import com.crpi.fakeplayer.action.impl.InteractEntityAction;
import com.crpi.fakeplayer.action.impl.UseAction;
import com.crpi.fakeplayer.action.impl.UseItemAction;
import com.crpi.fakeplayer.action.impl.UseReleaseAction;
import com.crpi.fakeplayer.config.CRPIFakePlayerSettings;
import com.crpi.fakeplayer.fakeplayer.FakePlayerAdapter;
import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.crpi.fakeplayer.container.ContainerContext;
import com.crpi.fakeplayer.container.ContainerManager;
import com.crpi.fakeplayer.container.ContainerScanResult;
import com.crpi.fakeplayer.container.ContainerScanner;
import com.crpi.fakeplayer.container.ItemStackInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Debug/test entry point: {@code /crpi fp ...}.
 *
 * <p>The {@code fp} sub-command is attached to the existing {@code crpi}
 * root when CRPI Carpet is present, otherwise a standalone {@code crpi}
 * root is created so the command always works.
 */
public final class FakePlayerCommand {
    private static final Predicate<CommandSourceStack> OP =
        source -> Commands.ADMINS_CHECK.allows(source.getPermissions());

    private static final SimpleCommandExceptionType INVALID_FACE =
        new SimpleCommandExceptionType(Component.literal("Invalid face: expected up, down, north, south, east or west"));

    private FakePlayerCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        CommandNode<CommandSourceStack> existing = dispatcher.getRoot().getChild("crpi");
        if (existing == null) {
            dispatcher.register(Commands.literal("crpi").then(buildFp()));
        } else {
            ((LiteralCommandNode<CommandSourceStack>) existing).addChild(buildFp());
        }
    }

    private static LiteralCommandNode<CommandSourceStack> buildFp() {
        com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> fp =
            Commands.literal("fp").requires(OP);

        fp.then(Commands.literal("list")
            .executes(FakePlayerCommand::list));

        fp.then(Commands.literal("info")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .executes(FakePlayerCommand::info)));

        fp.then(Commands.literal("attack")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.argument("target", EntityArgument.entity())
                    .executes(FakePlayerCommand::attack))));

        fp.then(Commands.literal("drop")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.literal("off").executes(ctx -> drop(ctx, InteractionHand.OFF_HAND, false)))
                .then(Commands.literal("all").executes(ctx -> drop(ctx, InteractionHand.MAIN_HAND, true)))
                .executes(ctx -> drop(ctx, InteractionHand.MAIN_HAND, false))));

        fp.then(Commands.literal("close")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .executes(FakePlayerCommand::closeGui)));

        fp.then(Commands.literal("useitem")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.literal("off").executes(ctx -> useItem(ctx, InteractionHand.OFF_HAND)))
                .executes(ctx -> useItem(ctx, InteractionHand.MAIN_HAND))));

        fp.then(Commands.literal("dig")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                    .then(Commands.argument("face", StringArgumentType.word())
                        .suggests((c, b) -> {
                            for (String f : new String[]{"up", "down", "north", "south", "east", "west"}) {
                                b.suggest(f);
                            }
                            return b.buildFuture();
                        })
                        .executes(ctx -> dig(ctx, face(ctx))))
                    .executes(ctx -> dig(ctx, Direction.UP)))));

        fp.then(Commands.literal("use")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                    .then(Commands.argument("face", StringArgumentType.word())
                        .suggests((c, b) -> {
                            for (String f : new String[]{"up", "down", "north", "south", "east", "west"}) {
                                b.suggest(f);
                            }
                            return b.buildFuture();
                        })
                        .executes(ctx -> useBlock(ctx, face(ctx))))
                    .executes(ctx -> useBlock(ctx, Direction.UP)))));

        fp.then(Commands.literal("interact")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.argument("target", EntityArgument.entity())
                    .then(Commands.literal("off").executes(ctx -> interact(ctx, InteractionHand.OFF_HAND)))
                    .executes(ctx -> interact(ctx, InteractionHand.MAIN_HAND)))));

        fp.then(Commands.literal("userelease")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.literal("off")
                    .then(Commands.argument("duration", IntegerArgumentType.integer(1))
                        .executes(ctx -> useRelease(ctx, InteractionHand.OFF_HAND)))
                    .executes(ctx -> useRelease(ctx, InteractionHand.OFF_HAND, 20)))
                .then(Commands.argument("duration", IntegerArgumentType.integer(1))
                    .executes(ctx -> useRelease(ctx, InteractionHand.MAIN_HAND)))
                .executes(ctx -> useRelease(ctx, InteractionHand.MAIN_HAND, 20))));

        fp.then(Commands.literal("scancontainers")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.argument("radius", IntegerArgumentType.integer(1))
                    .executes(FakePlayerCommand::scanContainers))));

        fp.then(Commands.literal("move")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                    .then(Commands.argument("speed", DoubleArgumentType.doubleArg(0.1, 20.0))
                        .executes(FakePlayerCommand::moveTo))
                    .executes(ctx -> moveTo(ctx, 4.3)))));

        fp.then(Commands.literal("lookat")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                    .executes(FakePlayerCommand::lookAt))));

        fp.then(Commands.literal("jump")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .executes(FakePlayerCommand::jump)));

        fp.then(Commands.literal("teleport")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                    .executes(FakePlayerCommand::teleportTo))));

        fp.then(Commands.literal("sneak")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.literal("off").executes(ctx -> sneak(ctx, false)))
                .executes(ctx -> sneak(ctx, true))));

        fp.then(Commands.literal("sprint")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.literal("off").executes(ctx -> sprint(ctx, false)))
                .executes(ctx -> sprint(ctx, true))));

        fp.then(Commands.literal("swap")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .executes(FakePlayerCommand::swap)));

        fp.then(Commands.literal("exec")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.argument("command", StringArgumentType.greedyString())
                    .executes(FakePlayerCommand::exec))));

        fp.then(Commands.literal("goto")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                    .then(Commands.literal("near")
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1))
                            .executes(FakePlayerCommand::gotoNear)))
                    .executes(FakePlayerCommand::gotoBlock))));

        fp.then(Commands.literal("gotoany")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.argument("first", BlockPosArgument.blockPos())
                    .then(Commands.argument("second", BlockPosArgument.blockPos())
                        .executes(FakePlayerCommand::gotoAny)))));

        fp.then(Commands.literal("follow")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.argument("target", EntityArgument.entity())
                    .executes(FakePlayerCommand::follow))));

        fp.then(Commands.literal("followpath")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .then(Commands.argument("waypoints", StringArgumentType.greedyString())
                    .executes(FakePlayerCommand::followPath))));

        fp.then(Commands.literal("navstop")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .executes(FakePlayerCommand::navStop)));

        fp.then(Commands.literal("navstatus")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
                .executes(FakePlayerCommand::navStatus)));

        fp.then(Commands.literal("gui")
            .then(Commands.literal("info")
                .then(Commands.argument("player", GameProfileArgument.gameProfile())
                    .executes(FakePlayerCommand::guiInfo)))
            .then(Commands.literal("list")
                .then(Commands.argument("player", GameProfileArgument.gameProfile())
                    .executes(FakePlayerCommand::guiList)))
            .then(Commands.literal("close")
                .then(Commands.argument("player", GameProfileArgument.gameProfile())
                    .executes(FakePlayerCommand::closeGui)))
            .then(Commands.literal("click")
                .then(Commands.argument("player", GameProfileArgument.gameProfile())
                    .then(Commands.argument("slot", IntegerArgumentType.integer(0))
                        .then(Commands.argument("button", IntegerArgumentType.integer(0))
                            .then(Commands.argument("action", StringArgumentType.word())
                                .suggests((c, b) -> {
                                    for (String a : new String[]{"pickup", "quick_move", "swap", "clone", "throw", "pickup_all"}) {
                                        b.suggest(a);
                                    }
                                    return b.buildFuture();
                                })
                                .executes(FakePlayerCommand::guiClick)))))));

        return fp.build();
    }

    private static FakePlayerHandle handle(CommandContext<CommandSourceStack> ctx, String playerArg) {
        String name;
        try {
            name = GameProfileArgument.getProfileArgument(ctx, playerArg).iterator().next().name();
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            return null;
        }
        FakePlayerHandle handle = FakePlayerAdapter.resolve(ctx.getSource().getServer(), name);
        if (handle == null) {
            ctx.getSource().sendError(Component.literal("Fake player not online: " + name));
        }
        return handle;
    }

    private static void send(CommandContext<CommandSourceStack> ctx, String message) {
        ctx.getSource().sendFeedback(() -> Component.literal(message), false);
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        var players = ctx.getSource().getServer().getPlayerList().getPlayers().stream()
            .filter(FakePlayerAdapter::isFakePlayer)
            .map(p -> p.getGameProfile().name())
            .toList();
        send(ctx, players.isEmpty() ? "[CRPI-FakePlayer] No fake players online" : "[CRPI-FakePlayer] Fake players: " + String.join(", ", players));
        return 1;
    }

    private static int info(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        send(ctx, "[CRPI-FakePlayer] " + h.name()
            + " pos=" + (int) h.x() + "," + (int) h.y() + "," + (int) h.z()
            + " dim=" + h.world().dimension().getValue()
            + " gamemode=" + h.gameMode().getId()
            + " screen=" + (h.containerMenu() == null ? "none" : h.containerMenu().getClass().getSimpleName()));
        return 1;
    }

    private static int attack(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        Entity target;
        try {
            target = EntityArgument.getEntity(ctx, "target");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            return 0;
        }
        ActionResult result = com.crpi.fakeplayer.CRPIFakePlayerMod.scheduler()
            .runNow(new AttackAction(h, ctx.getSource().getServer().getTicks(), target));
        send(ctx, "[CRPI-FakePlayer] attack " + h.name() + " -> " + target.getName().getString() + " : " + result);
        return 1;
    }

    private static int drop(CommandContext<CommandSourceStack> ctx, InteractionHand hand, boolean entireStack) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        ActionResult result = com.crpi.fakeplayer.CRPIFakePlayerMod.scheduler()
            .runNow(new DropItemAction(h, ctx.getSource().getServer().getTicks(), hand, entireStack));
        send(ctx, "[CRPI-FakePlayer] drop " + h.name() + " hand=" + hand + " all=" + entireStack + " : " + result);
        return 1;
    }

    private static int closeGui(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        ActionResult result = com.crpi.fakeplayer.CRPIFakePlayerMod.scheduler()
            .runNow(new CloseGuiAction(h, ctx.getSource().getServer().getTicks()));
        send(ctx, "[CRPI-FakePlayer] close " + h.name() + " : " + result);
        return 1;
    }

    private static int useItem(CommandContext<CommandSourceStack> ctx, InteractionHand hand) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        ActionResult result = com.crpi.fakeplayer.CRPIFakePlayerMod.scheduler()
            .runNow(new UseItemAction(h, ctx.getSource().getServer().getTicks(), hand));
        send(ctx, "[CRPI-FakePlayer] useitem " + h.name() + " hand=" + hand + " : " + result);
        return 1;
    }

    private static int dig(CommandContext<CommandSourceStack> ctx, Direction face) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        BlockPos pos = BlockPosArgument.getBlockPos(ctx, "pos");
        DigAction action = new DigAction(h, ctx.getSource().getServer().getTicks(), pos, face);
        ActionResult result = com.crpi.fakeplayer.CRPIFakePlayerMod.scheduler().runNow(action);
        send(ctx, "[CRPI-FakePlayer] dig " + h.name() + " " + pos + " face=" + face + " : "
            + (result == ActionResult.PASS ? action.state().name() : result.name()));
        return 1;
    }

    private static int useBlock(CommandContext<CommandSourceStack> ctx, Direction face) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        BlockPos pos = BlockPosArgument.getBlockPos(ctx, "pos");
        ActionResult result = com.crpi.fakeplayer.CRPIFakePlayerMod.scheduler()
            .runNow(new UseAction(h, ctx.getSource().getServer().getTicks(), pos, face));
        send(ctx, "[CRPI-FakePlayer] use " + h.name() + " " + pos + " face=" + face + " : " + result);
        return 1;
    }

    private static int useRelease(CommandContext<CommandSourceStack> ctx, InteractionHand hand) {
        return useRelease(ctx, hand, IntegerArgumentType.getInteger(ctx, "duration"));
    }

    private static int useRelease(CommandContext<CommandSourceStack> ctx, InteractionHand hand, int duration) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        UseReleaseAction action = new UseReleaseAction(h, ctx.getSource().getServer().getTicks(), hand, duration);
        ActionResult result = com.crpi.fakeplayer.CRPIFakePlayerMod.scheduler().runNow(action);
        send(ctx, "[CRPI-FakePlayer] userelease " + h.name() + " hand=" + hand + " duration=" + duration + " : "
            + (result == ActionResult.PASS ? action.state().name() : result.name()));
        return 1;
    }

    private static int scanContainers(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        int radius = IntegerArgumentType.getInteger(ctx, "radius");
        if (radius > CRPIFakePlayerSettings.maxContainerScanRadius) {
            send(ctx, "[CRPI-FakePlayer] Invalid radius (max " + CRPIFakePlayerSettings.maxContainerScanRadius + ")");
            return 0;
        }
        List<ContainerScanResult> results = ContainerScanner.scan(h, radius);
        if (results.isEmpty()) {
            send(ctx, "[CRPI-FakePlayer] No containers found.");
            return 1;
        }
        StringBuilder sb = new StringBuilder("[CRPI-FakePlayer] Found ").append(results.size()).append(" containers.");
        for (int i = 0; i < results.size(); i++) {
            ContainerScanResult r = results.get(i);
            sb.append("\n[").append(i + 1).append("] ")
                .append(r.pos().getX()).append(" ").append(r.pos().getY()).append(" ").append(r.pos().getZ())
                .append(" type=").append(r.blockId())
                .append(" canOpen=").append(r.canOpen());
            if (!r.items().isEmpty()) {
                sb.append(" items:");
                for (ItemStackInfo item : r.items()) {
                    sb.append("\n  ").append(item.itemId()).append(" x").append(item.count());
                }
            }
        }
        send(ctx, sb.toString());
        return 1;
    }

    private static int moveTo(CommandContext<CommandSourceStack> ctx) {
        return moveTo(ctx, DoubleArgumentType.getDouble(ctx, "speed"));
    }

    private static int moveTo(CommandContext<CommandSourceStack> ctx, double speed) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        ActionResult result = h.control().moveTo(BlockPosArgument.getBlockPos(ctx, "pos"), speed);
        send(ctx, "[CRPI-FakePlayer] move " + h.name() + " : " + result);
        return 1;
    }

    private static int lookAt(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        ActionResult result = h.control().lookAt(BlockPosArgument.getBlockPos(ctx, "pos"));
        send(ctx, "[CRPI-FakePlayer] lookat " + h.name() + " : " + result);
        return 1;
    }

    private static int jump(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        send(ctx, "[CRPI-FakePlayer] jump " + h.name() + " : " + h.control().jump());
        return 1;
    }

    private static int teleportTo(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        ActionResult result = h.control().teleportTo(BlockPosArgument.getBlockPos(ctx, "pos"));
        send(ctx, "[CRPI-FakePlayer] teleport " + h.name() + " : " + result);
        return 1;
    }

    private static int sneak(CommandContext<CommandSourceStack> ctx, boolean on) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        send(ctx, "[CRPI-FakePlayer] sneak " + h.name() + "=" + on + " : " + h.control().sneak(on));
        return 1;
    }

    private static int sprint(CommandContext<CommandSourceStack> ctx, boolean on) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        send(ctx, "[CRPI-FakePlayer] sprint " + h.name() + "=" + on + " : " + h.control().sprint(on));
        return 1;
    }

    private static int swap(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        send(ctx, "[CRPI-FakePlayer] swap " + h.name() + " : " + h.control().swapHands());
        return 1;
    }

    private static int exec(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        String command = StringArgumentType.getString(ctx, "command");
        ActionResult result = h.control().executeCommand(command);
        send(ctx, "[CRPI-FakePlayer] exec " + h.name() + " : " + result);
        return 1;
    }

    private static int gotoBlock(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        boolean ok = h.navigation().gotoBlock(BlockPosArgument.getBlockPos(ctx, "pos"));
        send(ctx, "[CRPI-FakePlayer] goto " + h.name() + " : " + (ok ? "RUNNING" : "FAILED"));
        return 1;
    }

    private static int gotoNear(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        boolean ok = h.navigation().gotoNear(BlockPosArgument.getBlockPos(ctx, "pos"), IntegerArgumentType.getInteger(ctx, "radius"));
        send(ctx, "[CRPI-FakePlayer] gotoNear " + h.name() + " : " + (ok ? "RUNNING" : "FAILED"));
        return 1;
    }

    private static int gotoAny(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        boolean ok = h.navigation().gotoAny(
            BlockPosArgument.getBlockPos(ctx, "first"),
            BlockPosArgument.getBlockPos(ctx, "second"));
        send(ctx, "[CRPI-FakePlayer] gotoAny " + h.name() + " : " + (ok ? "RUNNING" : "FAILED"));
        return 1;
    }

    private static int follow(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        Entity target = EntityArgument.getEntity(ctx, "target");
        h.navigation().follow(target, 2);
        send(ctx, "[CRPI-FakePlayer] follow " + h.name() + " -> " + target.getName().getString());
        return 1;
    }

    private static int followPath(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        String raw = StringArgumentType.getString(ctx, "waypoints");
        List<BlockPos> path = new ArrayList<>();
        int y = h.player().getBlockY();
        for (String part : raw.trim().split("\\s+")) {
            String[] pair = part.split(",");
            if (pair.length == 2) {
                try {
                    path.add(new BlockPos(Integer.parseInt(pair[0].trim()), y, Integer.parseInt(pair[1].trim())));
                } catch (NumberFormatException e) {
                    // skip malformed fragments
                }
            }
        }
        if (path.isEmpty()) {
            send(ctx, "[CRPI-FakePlayer] followpath needs \"x,z x,z ...\" pairs");
            return 0;
        }
        boolean ok = h.navigation().followPath(path);
        send(ctx, "[CRPI-FakePlayer] followpath " + h.name() + " : " + (ok ? "RUNNING (" + path.size() + " waypoints)" : "FAILED"));
        return 1;
    }

    private static int navStop(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        h.navigation().stop();
        send(ctx, "[CRPI-FakePlayer] navstop " + h.name());
        return 1;
    }

    private static int navStatus(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        var nav = h.navigation();
        send(ctx, "[CRPI-FakePlayer] nav " + h.name()
            + " status=" + nav.status()
            + " repaths=" + nav.repaths()
            + " goal=" + nav.goal());
        return 1;
    }

    private static int guiInfo(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        ContainerContext context = ContainerContext.of(h);
        if (context == null) {
            send(ctx, "[CRPI-FakePlayer] " + h.name() + " has no container open");
            return 1;
        }
        send(ctx, "[CRPI-FakePlayer] " + h.name()
            + " container=" + context.handler().getClass().getSimpleName()
            + " syncId=" + context.syncId()
            + " slots=" + context.slotCount());
        return 1;
    }

    private static int guiList(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        List<String> lines = ContainerManager.describeContents(h);
        if (lines.isEmpty()) {
            send(ctx, "[CRPI-FakePlayer] " + h.name() + " no container open or container is empty");
            return 1;
        }
        send(ctx, "[CRPI-FakePlayer] " + h.name() + " contents: " + String.join(", ", lines));
        return 1;
    }

    private static int guiClick(CommandContext<CommandSourceStack> ctx) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        int slot = IntegerArgumentType.getInteger(ctx, "slot");
        int button = IntegerArgumentType.getInteger(ctx, "button");
        ClickType type = switch (StringArgumentType.getString(ctx, "action")) {
            case "quick_move" -> ClickType.QUICK_MOVE;
            case "swap" -> ClickType.SWAP;
            case "clone" -> ClickType.CLONE;
            case "throw" -> ClickType.THROW;
            case "pickup_all" -> ClickType.PICKUP_ALL;
            default -> ClickType.PICKUP;
        };
        GuiClickAction action = new GuiClickAction(h, ctx.getSource().getServer().getTicks(), slot, button, type);
        ActionResult result = com.crpi.fakeplayer.CRPIFakePlayerMod.scheduler().runNow(action);
        send(ctx, "[CRPI-FakePlayer] gui click " + h.name() + " slot=" + slot + " button=" + button + " action=" + type + " : " + result);
        return 1;
    }

    private static Direction face(CommandContext<CommandSourceStack> ctx)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return direction(ctx, "face");
    }

    private static int interact(CommandContext<CommandSourceStack> ctx, InteractionHand hand) {
        FakePlayerHandle h = handle(ctx, "player");
        if (h == null) {
            return 0;
        }
        Entity target;
        try {
            target = EntityArgument.getEntity(ctx, "target");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            return 0;
        }
        ActionResult result = com.crpi.fakeplayer.CRPIFakePlayerMod.scheduler()
            .runNow(new InteractEntityAction(h, ctx.getSource().getServer().getTicks(), target, hand));
        send(ctx, "[CRPI-FakePlayer] interact " + h.name() + " -> " + target.getName().getString() + " : " + result);
        return 1;
    }

    private static Direction direction(CommandContext<CommandSourceStack> ctx, String arg) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return switch (StringArgumentType.getString(ctx, arg)) {
            case "up" -> Direction.UP;
            case "down" -> Direction.DOWN;
            case "north" -> Direction.NORTH;
            case "south" -> Direction.SOUTH;
            case "east" -> Direction.EAST;
            case "west" -> Direction.WEST;
            default -> throw INVALID_FACE.create();
        };
    }
}
