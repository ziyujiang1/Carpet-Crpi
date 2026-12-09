package com.crpi.carpet.mixin;

import com.crpi.replaybot.record.RecordingSessions;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Passive recording observer: samples frames at the end of each player tick
 * and captures player state. Pure observation — no behaviour is executed.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerRecorderMixin {

    @Inject(method = "tick", at = @At("TAIL"))
    private void crpi$sampleRecording(CallbackInfo ci) {
        RecordingSessions.sample((ServerPlayer) (Object) this);
    }
}
