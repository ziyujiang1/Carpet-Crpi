package com.crpi.carpet.mixin;

import com.crpi.replaybot.event.ReplayEvent;
import com.crpi.replaybot.event.ReplayEventType;
import com.crpi.replaybot.record.RecordingSessions;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Passive recording observer: captures mining, block interactions and item
 * use. Pure observation — no behaviour is executed.
 */
@Mixin(ServerPlayerGameMode.class)
public abstract class ServerPlayerGameModeRecorderMixin {
    @Shadow
    @Final
    protected ServerPlayer player;

    @Inject(method = "handleBlockBreakAction", at = @At("HEAD"))
    private void crpi$recordDig(BlockPos pos, ServerboundPlayerActionPacket.Action action, Direction direction, int maxBuildHeight, int sequence, CallbackInfo ci) {
        if (action == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK) {
            CompoundTag data = new CompoundTag();
            data.putInt("x", pos.getX());
            data.putInt("y", pos.getY());
            data.putInt("z", pos.getZ());
            data.putString("d", direction == null ? "UP" : direction.name());
            RecordingSessions.pushAction(this.player, new ReplayEvent(0, ReplayEventType.DIG, data));
        }
    }

    @Inject(method = "useItemOn", at = @At("HEAD"))
    private void crpi$recordUse(ServerPlayer player, Level world, ItemStack stack, InteractionHand hand, BlockHitResult hitResult, CallbackInfoReturnable<InteractionResult> cir) {
        CompoundTag data = new CompoundTag();
        BlockPos pos = hitResult.getBlockPos();
        data.putInt("x", pos.getX());
        data.putInt("y", pos.getY());
        data.putInt("z", pos.getZ());
        data.putString("d", hitResult.getSide() == null ? "UP" : hitResult.getSide().name());
        RecordingSessions.pushAction(player, new ReplayEvent(0, ReplayEventType.USE, data));
    }

    @Inject(method = "useItem", at = @At("HEAD"))
    private void crpi$recordUseItem(ServerPlayer player, Level world, ItemStack stack, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        CompoundTag data = new CompoundTag();
        data.putString("hand", hand.name());
        RecordingSessions.pushAction(player, new ReplayEvent(0, ReplayEventType.USE_ITEM, data));
    }
}
