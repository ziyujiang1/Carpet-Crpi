package com.crpi.carpet.mixin;

import com.crpi.carpet.optimization.GolemProfiler;
import com.crpi.carpet.optimization.ScanCache;
import com.crpi.carpet.optimization.SpeedConfig;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.entity.ai.brain.task.MoveItemsTask;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.coppergolem.CopperGolem;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MoveItemsTask.class)
public abstract class MoveItemsTaskMixin {
    @Shadow
    protected abstract void resetVisitedPositions(PathAwareEntity entity);

    @Shadow
    protected abstract void invalidateTargetStorage(PathAwareEntity entity);

    private static boolean crpi$isCopperGolem(PathAwareEntity entity) {
        return entity instanceof CopperGolemEntity;
    }

    /** 1. Chest examination (open/examine/close) is shortened from 60 ticks. */
    @ModifyConstant(method = "tickInteracting", constant = @Constant(intValue = 60))
    private int crpi$interactionTicksThreshold(int original) {
        return SpeedConfig.isEnabled() ? SpeedConfig.effectiveInteractionTicks() : original;
    }

    /** 2. Give-up cooldown after failing to find a container is shortened from 140 ticks. */
    @ModifyConstant(method = "cooldown", constant = @Constant(intValue = 140))
    private int crpi$cooldownTicks(int original) {
        return SpeedConfig.isEnabled() ? SpeedConfig.effectiveCooldownTicks() : original;
    }

    /** 3. More items are taken from a copper chest per interaction (16 -> up to 64). */
    @ModifyConstant(method = "extractStack", constant = @Constant(intValue = 16))
    private static int crpi$maxStackSize(int original) {
        return SpeedConfig.isEnabled() ? SpeedConfig.effectiveMaxStack() : original;
    }

    /** 4. Throttle full container scans while hunting for an input chest with empty hands. */
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void crpi$throttleScan(ServerLevel world, PathAwareEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!SpeedConfig.isEnabled() || !crpi$isCopperGolem(entity)) {
            return;
        }
        MoveItemsTaskAccessor self = (MoveItemsTaskAccessor) (Object) this;
        if (self.crpi$getTargetStorage() == null && entity.getMainHandStack().isEmpty() && ScanCache.shouldThrottle(world, entity.getUuid())) {
            cir.setReturnValue(true);
        }
    }

    /** 5. Count container scans. */
    @Inject(method = "findStorage", at = @At("HEAD"))
    private void crpi$countScan(ServerLevel world, PathAwareEntity entity, CallbackInfoReturnable<Optional<MoveItemsTask.Storage>> cir) {
        if (crpi$isCopperGolem(entity)) {
            GolemProfiler.recordScan(entity);
        }
    }

    /** 6. Item -> chest placement cache: skip the scan when the golem picks up a known item. */
    @Inject(method = "findStorage", at = @At("TAIL"), cancellable = true)
    private void crpi$placementCache(ServerLevel world, PathAwareEntity entity, CallbackInfoReturnable<Optional<MoveItemsTask.Storage>> cir) {
        if (!SpeedConfig.isEnabled() || !crpi$isCopperGolem(entity) || entity.getMainHandStack().isEmpty()) {
            return;
        }
        UUID uuid = entity.getUuid();
        Optional<MoveItemsTask.Storage> found = cir.getReturnValue();
        if (found.isPresent()) {
            ScanCache.remember(uuid, entity.getMainHandStack(), found.get().pos());
            return;
        }
        BlockPos cached = ScanCache.lookup(uuid, entity.getMainHandStack());
        if (cached == null) {
            return;
        }
        Set<GlobalPos> visited = MoveItemsTaskAccessor.crpi$getVisitedPositions(entity);
        GlobalPos global = new GlobalPos(world.getRegistryKey(), cached);
        if (visited.contains(global) || entity.getBrain().getOptionalRegisteredMemory(MemoryModuleType.UNREACHABLE_TRANSPORT_BLOCK_POSITIONS).map(s -> s.contains(global)).orElse(false)) {
            return;
        }
        MoveItemsTask.Storage storage = MoveItemsTask.Storage.forContainer(cached, world);
        if (storage != null) {
            cir.setReturnValue(Optional.of(storage));
        }
    }

    /** 7. Continuous placement: keep placing into the same chest without re-travelling. */
    @Inject(method = "tickInteracting", at = @At("TAIL"))
    private void crpi$continuousPlacement(MoveItemsTask.Storage storage, World world, PathAwareEntity entity, CallbackInfo ci) {
        if (!SpeedConfig.isEnabled() || !crpi$isCopperGolem(entity)) {
            return;
        }
        GolemProfiler.tick(entity);
        MoveItemsTaskAccessor self = (MoveItemsTaskAccessor) (Object) this;
        int ticks = self.crpi$getInteractionTicks();
        if (ticks != 0) {
            return;
        }
        if (!entity.getMainHandStack().isEmpty()
            && self.crpi$getTargetStorage() != null
            && MoveItemsTaskAccessor.crpi$canInsert(entity, storage.inventory())) {
            self.crpi$setNavigationState(MoveItemsTask.NavigationState.INTERACTING);
            self.crpi$setInteractionTicks(SpeedConfig.effectiveInteractionTicks() - 1);
        }
    }

    /** 8. Profiler: count item pickups. */
    @Inject(method = "takeStack", at = @At("HEAD"))
    private void crpi$countPickup(PathAwareEntity entity, Inventory inventory, CallbackInfo ci) {
        if (crpi$isCopperGolem(entity)) {
            GolemProfiler.recordPickup(entity);
        }
    }

    /** 9. Profiler: count item placements. */
    @Inject(method = "placeStack", at = @At("HEAD"))
    private void crpi$countPlace(PathAwareEntity entity, Inventory inventory, CallbackInfo ci) {
        if (crpi$isCopperGolem(entity)) {
            GolemProfiler.recordPlace(entity);
        }
    }

    /** 10. Profiler: count give-up cooldowns. */
    @Inject(method = "cooldown", at = @At("HEAD"))
    private void crpi$countCooldown(PathAwareEntity entity, CallbackInfo ci) {
        if (crpi$isCopperGolem(entity)) {
            GolemProfiler.recordCooldown(entity);
        }
    }

    /** 11. Profiler: count pathfinding computations. */
    @Inject(method = "canNavigateTo", at = @At("HEAD"))
    private void crpi$countPathFind(World world, MoveItemsTask.Storage storage, PathAwareEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (crpi$isCopperGolem(entity)) {
            GolemProfiler.recordPathFind(entity);
        }
    }

    /** 12. Skip the per-tick pathfind + raycast for a recently confirmed-reachable target. */
    @Inject(method = "canNavigateTo", at = @At("HEAD"), cancellable = true)
    private void crpi$cachedCanNavigateTo(World world, MoveItemsTask.Storage storage, PathAwareEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!SpeedConfig.isEnabled() || SpeedConfig.noPathfinding() || !crpi$isCopperGolem(entity)) {
            return;
        }
        int interval = Math.max(1, 20 / SpeedConfig.multiplier());
        long now = world.getTime();
        ScanCache.TargetValidation cached = ScanCache.getTargetValidation(entity.getUuid());
        if (cached != null && cached.valid() && cached.pos().equals(storage.pos()) && now - cached.tick() < interval) {
            ScanCache.notePathCacheHit();
            cir.setReturnValue(true);
        }
    }

    /** 13. Cache only confirmed-reachable targets; failures get rechecked (they are marked unreachable anyway). */
    @Inject(method = "canNavigateTo", at = @At("TAIL"))
    private void crpi$cacheCanNavigateTo(World world, MoveItemsTask.Storage storage, PathAwareEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!SpeedConfig.isEnabled() || !crpi$isCopperGolem(entity)) {
            return;
        }
        if (cir.getReturnValueZ()) {
            ScanCache.putTargetValidation(entity.getUuid(), storage.pos(), true, world.getTime());
        }
    }

    /** 14. No-pathfinding mode: skip the pathfind but keep reachability sane.
     *  A chest is a valid target when the golem touches it (within 0.5, so walls
     *  still block) OR has line of sight to it (so nearby unobstructed chests
     *  work even from 2 blocks away, without the golem walking).
     *  Range is 2.0 on purpose: it must match tickInteracting's keep-range,
     *  otherwise the golem oscillates between TRAVELLING and INTERACTING and
     *  never completes an interaction. */
    @Inject(method = "canNavigateTo", at = @At("HEAD"), cancellable = true)
    private void crpi$noPathfindingCanNavigate(World world, MoveItemsTask.Storage storage, PathAwareEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (SpeedConfig.noPathfinding() && crpi$isCopperGolem(entity)) {
            MoveItemsTaskAccessor self = (MoveItemsTaskAccessor) (Object) this;
            net.minecraft.world.phys.Vec3 pos = self.crpi$atCenterY(entity);
            if (!self.crpi$isWithinRange(2.0, storage, world, entity, pos)) {
                cir.setReturnValue(false);
                return;
            }
            boolean touching = self.crpi$isWithinRange(0.5, storage, world, entity, pos);
            boolean visible = self.crpi$isVisible(storage, world, entity, pos);
            cir.setReturnValue(touching || visible);
        }
    }

    /** 15. No-pathfinding mode: never walk; interact with chests within reach, drop far targets.
     *  Uses 2.0 to match tickInteracting's keep-range (see comment on #14). */
    @Inject(method = "tickTravelling", at = @At("HEAD"), cancellable = true)
    private void crpi$noPathfindingTravelling(MoveItemsTask.Storage storage, World world, PathAwareEntity entity, CallbackInfo ci) {
        if (!SpeedConfig.noPathfinding() || !crpi$isCopperGolem(entity)) {
            return;
        }
        MoveItemsTaskAccessor self = (MoveItemsTaskAccessor) (Object) this;
        if (self.crpi$isWithinRange(2.0, storage, world, entity, self.crpi$atCenterY(entity))) {
            self.crpi$transitionToInteracting(storage, entity);
        } else {
            this.invalidateTargetStorage(entity);
        }
        ci.cancel();
    }
}
