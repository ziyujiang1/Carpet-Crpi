package com.crpi.carpet.mixin;

import com.crpi.carpet.optimization.SpeedConfig;
import net.minecraft.world.entity.animal.coppergolem.CopperGolemAi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(CopperGolemBrain.class)
public abstract class CopperGolemBrainMixin {
    /**
     * Keep the interaction callback's closing step (onClose + target reset)
     * in sync with the shortened interaction window. Without this the chest
     * would never be closed and the golem would keep staring at it.
     */
    @ModifyConstant(method = "method_72485", constant = @Constant(intValue = 60))
    private static int crpi$closeInteractionTicks(int original) {
        return SpeedConfig.isEnabled() ? SpeedConfig.effectiveInteractionTicks() : original;
    }
}
