package com.crpi.replaybot.executor;

import com.crpi.fakeplayer.CRPIFakePlayerMod;
import com.crpi.fakeplayer.action.Action;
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
import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import com.crpi.fakeplayer.navigation.NavigationManager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * ReplayActor implementation over CRPI-FakePlayer. Every action translates
 * into a FakePlayerActions / FakePlayerControl / NavigationManager call —
 * no Minecraft internals, no Carpet internals, no mixins.
 */
public final class FakePlayerReplayActor implements ReplayActor {
    private static final Logger LOGGER = LoggerFactory.getLogger("crpi-carpet");

    private final FakePlayerHandle handle;

    public FakePlayerReplayActor(FakePlayerHandle handle) {
        this.handle = handle;
    }

    @Override
    public FakePlayerHandle handle() {
        return this.handle;
    }

    @Override
    public NavigationManager navigation() {
        return this.handle.navigation();
    }

    @Override
    public void reset() {
        this.handle.control().clearTask();
        this.handle.navigation().stop();
    }

    @Override
    public void execute(ReplayAction action) {
        if (!this.handle.isOnline() || !this.handle.player().isAlive()) {
            return;
        }
        try {
            switch (action.kind) {
                case MOVE -> applyPose(action);
                case LOOK -> applyLook(action);
                case ATTACK -> run(new AttackAction(this.handle, tick(), action.entity));
                case DIG -> run(new DigAction(this.handle, tick(), action.pos, action.dir));
                case USE -> run(new UseAction(this.handle, tick(), action.pos, action.dir));
                case USE_ITEM -> run(new UseItemAction(this.handle, tick(), action.hand));
                case USE_RELEASE -> run(new UseReleaseAction(this.handle, tick(), action.hand, action.useTicks));
                case INTERACT_ENTITY -> run(new InteractEntityAction(this.handle, tick(), action.entity, action.hand));
                case GUI_CLICK -> run(new GuiClickAction(this.handle, tick(), action.slot, action.button, action.slotAction));
                case CLOSE_GUI -> run(new CloseGuiAction(this.handle, tick()));
                case DROP_ITEM -> run(new DropItemAction(this.handle, tick(), action.hand, action.dropAll));
                case JUMP -> this.handle.control().jump();
                case SNEAK -> this.handle.control().sneak(action.on);
                case SPRINT -> this.handle.control().sprint(action.on);
                case NAVIGATION -> applyNavigation(action);
                case INVENTORY_CHANGE -> applyInventoryChange(action);
                case CHAT -> this.handle.control().sendChatMessage(action.text);
                case COMMAND -> this.handle.control().executeCommand(action.text);
                case NONE -> {
                }
            }
        } catch (Exception e) {
            LOGGER.debug("[CRPI] replay action {} failed: {}", action.kind, e.toString());
        }
    }

    private long tick() {
        return this.handle.world().getServer().getTicks();
    }

    private void run(Action action) {
        ActionResult result = CRPIFakePlayerMod.scheduler().runNow(action);
        if (result == ActionResult.RETRY || result == ActionResult.PASS) {
            // continuous actions (DIG/USE_RELEASE) run on the shared scheduler;
            // the replay engine keeps polling the world for completion
        }
    }

    private void applyPose(ReplayAction action) {
        this.handle.player().setPos(action.x, action.y, action.z);
        this.handle.player().setYRot(action.yaw);
        this.handle.player().setXRot(action.pitch);
        this.handle.player().setYHeadRot(action.yaw);
        this.handle.player().setDeltaMovement(0, 0, 0);
    }

    private void applyLook(ReplayAction action) {
        this.handle.player().setYRot(action.yaw);
        this.handle.player().setXRot(action.pitch);
        this.handle.player().setYHeadRot(action.yaw);
    }

    private void applyNavigation(ReplayAction action) {
        switch (action.navMode) {
            case 1 -> this.handle.navigation().gotoNear(action.pos, action.navRadius);
            case 2 -> this.handle.navigation().follow(action.entity, action.navRadius);
            case 3 -> this.handle.navigation().stop();
            default -> this.handle.navigation().gotoBlock(action.pos);
        }
    }

    private void applyInventoryChange(ReplayAction action) {
        if (action.itemId == null || action.itemId.isEmpty()) {
            return;
        }
        Identifier id = Identifier.tryParse(action.itemId);
        if (id == null) {
            return;
        }
        var item = BuiltInRegistries.ITEM.get(id);
        if (item == Items.AIR) {
            return;
        }
        ItemStack stack = new ItemStack(item, Math.max(1, action.count));
        this.handle.control().giveItem(stack);
    }

    @Override
    public String toString() {
        return "FakePlayerReplayActor{" + this.handle.name() + "}";
    }
}
