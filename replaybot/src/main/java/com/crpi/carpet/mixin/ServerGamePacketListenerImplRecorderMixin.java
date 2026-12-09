package com.crpi.carpet.mixin;

import com.crpi.replaybot.event.ReplayEvent;
import com.crpi.replaybot.event.ReplayEventType;
import com.crpi.replaybot.record.RecordingSessions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Passive recording observer: container clicks, held-use releases, item
 * drops, entity interactions and container closing. Pure observation.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerImplRecorderMixin {
    private ServerPlayer crpi$player() {
        return ((ServerGamePacketListenerImpl) (Object) this).getPlayer();
    }

    @Inject(method = "handleContainerClick", at = @At("HEAD"))
    private void crpi$recordGuiClick(ServerboundContainerClickPacket packet, CallbackInfo ci) {
        CompoundTag data = new CompoundTag();
        data.putInt("s", packet.slotNum());
        data.putInt("b", packet.buttonNum());
        data.putString("at", packet.containerInput() == null ? "" : packet.containerInput().toString());
        RecordingSessions.pushAction(crpi$player(), new ReplayEvent(0, ReplayEventType.GUI_CLICK, data));
    }

    @Inject(method = "handlePlayerAction", at = @At("HEAD"))
    private void crpi$recordPlayerAction(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        if (packet.getAction() == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM) {
            RecordingSessions.pushAction(crpi$player(),
                new ReplayEvent(0, ReplayEventType.USE_RELEASE, new CompoundTag()));
        } else if (packet.getAction() == ServerboundPlayerActionPacket.Action.DROP_ITEM) {
            RecordingSessions.pushAction(crpi$player(),
                new ReplayEvent(0, ReplayEventType.DROP_ITEM, new CompoundTag()));
        }
    }


    @Inject(method = "handleAttack", at = @At("HEAD"))
    private void crpi$recordAttack(ServerboundAttackPacket packet, CallbackInfo ci) {
        net.minecraft.world.entity.Entity target = crpi$player().level().getEntity(packet.entityId());
        if (target != null) {
            CompoundTag data = new CompoundTag();
            data.putDouble("ex", target.getX());
            data.putDouble("ey", target.getY());
            data.putDouble("ez", target.getZ());
            RecordingSessions.pushAction(crpi$player(), new ReplayEvent(0, ReplayEventType.ATTACK, data));
        }
    }

    @Inject(method = "handleInteract", at = @At("HEAD"))
    private void crpi$recordInteractEntity(net.minecraft.network.protocol.game.ServerboundInteractPacket packet, CallbackInfo ci) {
        net.minecraft.world.entity.Entity target = crpi$player().level().getEntity(packet.entityId());
        if (target != null) {
            CompoundTag data = new CompoundTag();
            data.putDouble("ex", target.getX());
            data.putDouble("ey", target.getY());
            data.putDouble("ez", target.getZ());
            RecordingSessions.pushAction(crpi$player(), new ReplayEvent(0, ReplayEventType.INTERACT_ENTITY, data));
        }
    }

    @Inject(method = "handleContainerClose", at = @At("HEAD"))
    private void crpi$recordCloseGui(ServerboundContainerClosePacket packet, CallbackInfo ci) {
        RecordingSessions.pushAction(crpi$player(),
            new ReplayEvent(0, ReplayEventType.CLOSE_GUI, new CompoundTag()));
    }
}
