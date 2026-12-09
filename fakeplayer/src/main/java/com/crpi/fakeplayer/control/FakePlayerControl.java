package com.crpi.fakeplayer.control;

import com.crpi.fakeplayer.action.ActionResult;
import com.crpi.fakeplayer.container.ContainerContext;
import com.crpi.fakeplayer.container.ContainerScanResult;
import com.crpi.fakeplayer.container.ContainerScanner;
import com.crpi.fakeplayer.container.ItemStackInfo;
import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.portal.TeleportTransition;

/**
 * Per-fake-player control surface: movement, looking, state, inventory,
 * riding, commands and environment queries. Continuous operations (move /
 * look / path) run as {@link ControlTask}s driven by {@link ControlManager}
 * on the server tick — nothing blocks the server thread.
 */
public final class FakePlayerControl {
    private final FakePlayerHandle handle;
    private ControlTask task;

    public FakePlayerControl(FakePlayerHandle handle) {
        this.handle = handle;
    }

    public FakePlayerHandle handle() {
        return this.handle;
    }

    // ---- task plumbing (used by ControlManager) ----

    void tickTask(long currentTick) {
        if (this.task != null && !this.task.isFinished()) {
            this.task.tick(currentTick);
        }
    }

    private void startTask(ControlTask newTask) {
        // ControlTask and NavigationManager both write movement/rotation.
        // Keep one movement owner per fake player across both registries.
        com.crpi.fakeplayer.navigation.NavigationRegistry.cancel(handle.player().getUUID());
        if (this.task != null && !this.task.isFinished()) {
            this.task.cancel();
        }
        this.task = newTask;
    }

    public boolean hasActiveTask() {
        return this.task != null && !this.task.isFinished();
    }

    /** Cancels any running movement/look task (teleport does this). */
    public void clearTask() {
        if (this.task != null && !this.task.isFinished()) {
            this.task.cancel();
        }
        this.task = null;
    }

    private ActionResult taskResultOrPass() {
        if (this.task != null && this.task.isFinished()) {
            return this.task.result();
        }
        return ActionResult.PASS;
    }

    // ---- P0 ----

    /** Moves to a block. Returns PASS while moving, SUCCESS on arrival. */
    public ActionResult moveTo(BlockPos target, double speed) {
        if (target == null || speed <= 0) {
            return ActionResult.FAIL;
        }
        if (!handle().world().hasChunkAt(target)) {
            return ActionResult.INVALID_TARGET;
        }
        startTask(new MoveTask(handle, List.of(target.immutable()), speed));
        return ActionResult.PASS;
    }

    /** Turns toward a block centre. Returns PASS while turning, then SUCCESS. */
    public ActionResult lookAt(BlockPos target) {
        if (target == null || !handle().world().hasChunkAt(target)) {
            return ActionResult.FAIL;
        }
        return lookAt(new Vec3(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5));
    }

    /** Turns toward an entity's bounding-box centre. */
    public ActionResult lookAt(Entity target) {
        if (target == null || !target.isAlive() || target.level() != handle().world()) {
            return ActionResult.FAIL;
        }
        return lookAt(target.getBoundingBox().getCenter());
    }

    private ActionResult lookAt(Vec3 point) {
        double[] facing = LookTask.facingToward(handle, point);
        startTask(new LookTask(handle, facing[0], facing[1]));
        return ActionResult.PASS;
    }

    public ActionResult sneak(boolean on) {
        handle().player().setShiftKeyDown(on);
        return ActionResult.SUCCESS;
    }

    public ActionResult sprint(boolean on) {
        handle().player().setSprinting(on);
        return ActionResult.SUCCESS;
    }

    public ActionResult jump() {
        handle().player().jump();
        return ActionResult.SUCCESS;
    }

    public ItemStackSnapshot getHeldItem(InteractionHand hand) {
        ItemStack stack = handle().player().getItemInHand(hand);
        if (stack.isEmpty()) {
            return new ItemStackSnapshot(Identifier.of("minecraft", "air"), 0);
        }
        return new ItemStackSnapshot(BuiltInRegistries.ITEM.getId(stack.getItem()), stack.getCount());
    }

    public ActionResult swapHands() {
        ItemStack mainStack = handle().player().getItemInHand(InteractionHand.MAIN_HAND);
        ItemStack offStack = handle().player().getItemInHand(InteractionHand.OFF_HAND);
        handle().player().setItemInHand(InteractionHand.MAIN_HAND, offStack);
        handle().player().setItemInHand(InteractionHand.OFF_HAND, mainStack);
        return ActionResult.SUCCESS;
    }

    public ActionResult teleportTo(BlockPos target) {
        if (target == null) {
            return ActionResult.FAIL;
        }
        ServerLevel world = handle().world();
        if (!world.hasChunkAt(target)) {
            return ActionResult.INVALID_TARGET;
        }
        if (!isSafeStanding(world, target)) {
            return ActionResult.INVALID_TARGET;
        }
        clearTask();
        com.crpi.fakeplayer.navigation.NavigationRegistry.cancel(handle().player().getUUID());
        if (handle().player().hasVehicle()) {
            handle().player().stopRiding();
        }
        handle().player().teleportTo(new TeleportTransition(
            world,
            new Vec3(target.getX() + 0.5, target.getY(), target.getZ() + 0.5),
            Vec3.ZERO,
            handle().yaw(),
            handle().pitch(),
            TeleportTransition.NO_OP
        ));
        return ActionResult.SUCCESS;
    }

    private static boolean isSafeStanding(ServerLevel world, BlockPos pos) {
        return world.getBlockState(pos).isAir()
            && world.getBlockState(pos.up()).isAir()
            && !world.getBlockState(pos.down()).isAir();
    }

    // ---- P1 ----

    /** Moves through waypoints sequentially. */
    public ActionResult moveToPath(List<BlockPos> waypoints, double speed) {
        if (waypoints == null || waypoints.isEmpty() || speed <= 0) {
            return ActionResult.FAIL;
        }
        List<BlockPos> copy = new ArrayList<>(waypoints.size());
        for (BlockPos waypoint : waypoints) {
            if (waypoint == null || !handle().world().hasChunkAt(waypoint)) {
                return ActionResult.INVALID_TARGET;
            }
            copy.add(waypoint.immutable());
        }
        startTask(new MoveTask(handle, copy, speed));
        return ActionResult.PASS;
    }

    public ActionResult setHeldItem(InteractionHand hand, ItemStack stack) {
        if (stack == null) {
            return ActionResult.FAIL;
        }
        handle().player().setItemInHand(hand, stack.copy());
        handle().inventory().setChanged();
        return ActionResult.SUCCESS;
    }

    /** Enhanced USE: fully parameterised block interaction with a hand. */
    public ActionResult useItemOn(BlockPos pos, Direction side, InteractionHand hand) {
        if (pos == null || side == null || hand == null || !handle().world().hasChunkAt(pos)) {
            return ActionResult.FAIL;
        }
        if (!handle().player().isWithinBlockInteractionRange(pos, 1.0)) {
            return ActionResult.OUT_OF_RANGE;
        }
        BlockHitResult hit = new BlockHitResult(pos.toCenterPos(), side, pos, false);
        net.minecraft.world.InteractionResult vanilla = handle().player().gameMode.useItemOn(
            handle().player(),
            handle().world(),
            handle().player().getItemInHand(hand),
            hand,
            hit
        );
        return vanilla == net.minecraft.world.InteractionResult.FAIL ? ActionResult.FAIL : ActionResult.SUCCESS;
    }

    public ActionResult mount(Entity vehicle) {
        if (vehicle == null || !vehicle.isAlive() || vehicle.level() != handle().world()) {
            return ActionResult.INVALID_TARGET;
        }
        if (handle().player().hasVehicle()) {
            return ActionResult.INVALID_STATE;
        }
        return handle().player().startRiding(vehicle, true, true) ? ActionResult.SUCCESS : ActionResult.FAIL;
    }

    public ActionResult dismount() {
        if (!handle().player().hasVehicle()) {
            return ActionResult.INVALID_STATE;
        }
        handle().player().stopRiding();
        return ActionResult.SUCCESS;
    }

    /** Inserts an item following vanilla stacking rules (no overwriting). */
    public ActionResult giveItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return ActionResult.FAIL;
        }
        Inventory inventory = handle().inventory();
        ItemStack rest = stack.copy();
        // try merging into existing stacks first (main inventory = slots 0-35), then empty slots
        for (int i = 0; i < inventory.getContainerSize() && !rest.isEmpty(); i++) {
            ItemStack existing = inventory.getItem(i);
            if (ItemStack.areItemsAndComponentsEqual(existing, rest)) {
                int space = existing.getMaxCount() - existing.getCount();
                int moved = Math.min(space, rest.getCount());
                if (moved > 0) {
                    existing.increment(moved);
                    rest.decrement(moved);
                }
            }
        }
        if (rest.isEmpty()) {
            inventory.setChanged();
            return ActionResult.SUCCESS;
        }
        if (inventory.add(rest)) {
            inventory.setChanged();
            return ActionResult.SUCCESS;
        }
        return ActionResult.FAIL;
    }

    public ActionResult setHealth(double health) {
        double max = handle().player().getMaxHealth();
        if (health < 0 || health > max) {
            return ActionResult.INVALID_TARGET;
        }
        handle().player().setHealth((float) health);
        return ActionResult.SUCCESS;
    }

    public ActionResult setFoodLevel(int level) {
        if (level < 0 || level > 20) {
            return ActionResult.INVALID_TARGET;
        }
        FoodData hunger = handle().player().getFoodData();
        hunger.setFoodLevel(level);
        if (level == 20) {
            hunger.setSaturationLevel(5.0F);
        }
        return ActionResult.SUCCESS;
    }

    public ActionResult addExperience(int amount) {
        if (amount <= 0) {
            return ActionResult.INVALID_TARGET;
        }
        handle().player().addExperience(amount);
        return ActionResult.SUCCESS;
    }

    /** Runs a command AS the fake player (position/world/permission of the bot). */
    public ActionResult executeCommand(String command) {
        if (command == null || command.isBlank()) {
            return ActionResult.FAIL;
        }
        CommandSourceStack source = handle().player().getCommandSource();
        handle().world().getServer().getCommands().parseAndExecute(source, command);
        return ActionResult.SUCCESS;
    }

    // ---- P2 ----

    public ActionResult playSound(SoundEvent event) {
        if (event == null) {
            return ActionResult.FAIL;
        }
        handle().player().playSound(event, 1.0F, 1.0F);
        return ActionResult.SUCCESS;
    }

    public ActionResult setGameMode(GameType mode) {
        if (mode == null) {
            return ActionResult.FAIL;
        }
        handle().player().changeGameMode(mode);
        return ActionResult.SUCCESS;
    }

    /** Broadcasts a chat line from the fake player. */
    public ActionResult sendChatMessage(String message) {
        if (message == null || message.isBlank()) {
            return ActionResult.FAIL;
        }
        Component text = Component.literal("<" + handle().name() + "> " + message);
        handle().world().getServer().getPlayerList().broadcastSystemMessage(text, false);
        return ActionResult.SUCCESS;
    }

    /** Alias of {@link #mount} keeping the required method name. */
    public ActionResult startRiding(Entity vehicle, boolean forceControl) {
        return mount(vehicle);
    }

    /** Snapshot of the player's currently open container, or null. */
    public ContainerInfo getContainerInfo() {
        ContainerContext context = ContainerContext.of(handle);
        if (context == null) {
            return null;
        }
        AbstractContainerMenu handler = context.handler();
        List<ItemStackSnapshot> items = new ArrayList<>();
        for (int i = 0; i < handler.slots.size(); i++) {
            ItemStack stack = handler.slots.get(i).getItem();
            if (!stack.isEmpty()) {
                items.add(new ItemStackSnapshot(BuiltInRegistries.ITEM.getId(stack.getItem()), stack.getCount()));
            }
        }
        return new ContainerInfo(handle().player().blockPosition(), "screen", true, items);
    }

    /**
     * Straight-line movement toward a target. No obstacle avoidance yet;
     * a real pathfinder is planned.
     */
    public ActionResult pathfindTo(BlockPos target, double speed) {
        return moveTo(target, speed);
    }

    /** Environment: read-only container scan around the fake player. */
    public List<ContainerInfo> getNearbyContainers(double radius) {
        if (radius <= 0) {
            return List.of();
        }
        int clamped = (int) Math.min(radius, com.crpi.fakeplayer.config.CRPIFakePlayerSettings.maxContainerScanRadius);
        List<ContainerScanResult> results = ContainerScanner.scan(handle, clamped);
        List<ContainerInfo> info = new ArrayList<>(results.size());
        for (ContainerScanResult r : results) {
            List<ItemStackSnapshot> items = new ArrayList<>(r.items().size());
            for (ItemStackInfo item : r.items()) {
                items.add(new ItemStackSnapshot(item.itemId(), item.count()));
            }
            info.add(new ContainerInfo(r.pos(), r.blockId().toString(), r.canOpen(), items));
        }
        return info;
    }
}
