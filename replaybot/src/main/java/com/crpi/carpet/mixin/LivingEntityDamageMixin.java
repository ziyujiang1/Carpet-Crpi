package com.crpi.carpet.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Dispatches damage triggers only after vanilla accepted the damage.
 * The active ReplayBot trigger engine is the sole recipient; the legacy
 * Carpet recorder trigger engine is no longer part of the server tick lifecycle.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityDamageMixin {
    @Inject(method = "hurtServer", at = @At("RETURN"))
    private void crpi$onDamage(ServerLevel world, DamageSource source, float amount,
                               CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ()) {
            return;
        }
        LivingEntity entity = (LivingEntity) (Object) this;
        com.crpi.replaybot.trigger.TriggerSystem.onEntityHurt(entity);
    }
}
