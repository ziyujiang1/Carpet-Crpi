package com.crpi.carpet.mixin;

import com.crpi.carpet.optimization.GolemProfiler;
import com.crpi.carpet.optimization.ScanCache;
import com.crpi.carpet.optimization.SpeedConfig;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Source-only 26.3 adaptation of the former copper-golem sorter optimizations.
 * All state decisions remain in vanilla's TransportItemsBetweenContainers;
 * injections only shorten constants, throttle idle target scans, and reuse
 * very short-lived positive path validations.
 */
@Mixin(TransportItemsBetweenContainers.class)
public abstract class TransportItemsBetweenContainersMixin {
    @Shadow @Nullable private TransportItemsBetweenContainers.TransportItemTarget target;
    @Shadow private TransportItemsBetweenContainers.TransportItemState state;
    @Shadow @Nullable private TransportItemsBetweenContainers.ContainerInteractionState interactionState;
    @Shadow private int ticksSinceReachingTarget;

    @Unique
    private Map<UUID, ScanCache.PendingPlacement> crpi$pendingPlacements;

    @Invoker("onReachedTarget")
    protected abstract void crpi$invokeOnReachedTarget(TransportItemsBetweenContainers.TransportItemTarget target, Level level, PathfinderMob body);

    @Invoker("getCenterPos")
    protected abstract Vec3 crpi$invokeGetCenterPos(PathfinderMob body);

    @Invoker("isWithinTargetDistance")
    protected abstract boolean crpi$invokeIsWithinTargetDistance(double distance, TransportItemsBetweenContainers.TransportItemTarget target, Level level, PathfinderMob body, Vec3 fromPos);

    @Invoker("canSeeAnyTargetSide")
    protected abstract boolean crpi$invokeCanSeeAnyTargetSide(TransportItemsBetweenContainers.TransportItemTarget target, Level level, PathfinderMob body, Vec3 eyePosition);

    @Invoker("getTargetSearchArea")
    protected abstract AABB crpi$invokeGetTargetSearchArea(PathfinderMob body);

    @Invoker("isTargetValidToPick")
    protected abstract @Nullable TransportItemsBetweenContainers.TransportItemTarget crpi$invokeIsTargetValidToPick(
            PathfinderMob body, Level level, BlockEntity blockEntity, Set<GlobalPos> visitedPositions,
            Set<GlobalPos> unreachablePositions, AABB targetBlockSearchArea);

    @Invoker("markVisitedBlockPosAsUnreachable")
    protected abstract void crpi$markTargetUnreachable(PathfinderMob body, Level level, net.minecraft.core.BlockPos pos);

    @Invoker("stopTargetingCurrentTarget")
    protected abstract void crpi$stopTargetingCurrentTarget(PathfinderMob body);

    @Invoker("setInteractionState")
    protected abstract void crpi$setInteractionState(TransportItemsBetweenContainers.ContainerInteractionState state);

    @Invoker("setTransportingState")
    protected abstract void crpi$setTransportingState(TransportItemsBetweenContainers.TransportItemState state);

    /** Reuse a previously successful destination, but revalidate it against 26.3's live target rules and memories. */
    @Inject(method = "getTransportTarget", at = @At("HEAD"), cancellable = true)
    private void crpi$usePlacementCache(ServerLevel level, PathfinderMob body,
            CallbackInfoReturnable<Optional<TransportItemsBetweenContainers.TransportItemTarget>> cir) {
        if (!SpeedConfig.isEnabled() || !(body instanceof CopperGolem) || body.getMainHandItem().isEmpty()) return;
        ItemStack held = body.getMainHandItem();
        net.minecraft.core.BlockPos cachedPos = ScanCache.lookup(body.getUUID(), held);
        if (cachedPos == null) return;
        BlockEntity blockEntity = level.getBlockEntity(cachedPos);
        if (blockEntity == null) {
            ScanCache.invalidate(body.getUUID(), held);
            return;
        }
        Set<GlobalPos> visited = body.getBrain().getMemory(MemoryModuleType.VISITED_BLOCK_POSITIONS).orElse(Set.of());
        Set<GlobalPos> unreachable = body.getBrain().getMemory(MemoryModuleType.UNREACHABLE_TRANSPORT_BLOCK_POSITIONS).orElse(Set.of());
        TransportItemsBetweenContainers.TransportItemTarget cachedTarget = this.crpi$invokeIsTargetValidToPick(
                body, level, blockEntity, visited, unreachable, this.crpi$invokeGetTargetSearchArea(body));
        if (cachedTarget != null) {
            cir.setReturnValue(Optional.of(cachedTarget));
        } else {
            ScanCache.invalidate(body.getUUID(), held);
        }
    }

    /** Snapshot a candidate destination before vanilla mutates the held stack. */
    @Inject(method = "putDownItem", at = @At("HEAD"))
    private void crpi$capturePlacementCandidate(PathfinderMob body, Container container, CallbackInfo ci) {
        if (SpeedConfig.isEnabled() && body instanceof CopperGolem && this.target != null && !body.getMainHandItem().isEmpty()) {
            ItemStack held = body.getMainHandItem();
            if (this.crpi$pendingPlacements == null) {
                this.crpi$pendingPlacements = new HashMap<>();
            }
            this.crpi$pendingPlacements.put(body.getUUID(), new ScanCache.PendingPlacement(held.copy(), held.getCount(), this.target.pos()));
        }
    }

    /** Cache only when the hand stack was actually reduced by vanilla insertion. */
    @Inject(method = "putDownItem", at = @At("TAIL"))
    private void crpi$rememberSuccessfulPlacement(PathfinderMob body, Container container, CallbackInfo ci) {
        if (this.crpi$pendingPlacements == null) return;
        ScanCache.PendingPlacement pending = this.crpi$pendingPlacements.remove(body.getUUID());
        if (pending == null || !(body instanceof CopperGolem)) return;
        ItemStack remaining = body.getMainHandItem();
        if (remaining.isEmpty() || remaining.getCount() < pending.count()) {
            ScanCache.remember(body.getUUID(), pending.stack(), pending.pos());
        }
    }

    @Unique
    private static boolean crpi$canInsert(Container container, ItemStack stack) {
        if (stack.isEmpty()) return false;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (!container.canPlaceItem(slot, stack)) continue;
            ItemStack existing = container.getItem(slot);
            if (existing.isEmpty()) return true;
            if (ItemStack.isSameItemSameComponents(existing, stack)
                    && existing.getCount() < Math.min(existing.getMaxStackSize(), container.getMaxStackSize(existing))) {
                return true;
            }
        }
        return false;
    }

    /** Keep vanilla state intact while rate-limiting expensive chest discovery. */
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void crpi$throttleIdleTargetScan(ServerLevel level, PathfinderMob body, long timestamp, CallbackInfo ci) {
        if (SpeedConfig.isEnabled() && body instanceof CopperGolem && this.target == null
                && body.getMainHandItem().isEmpty()
                && ScanCache.shouldThrottle(level, body.getUUID())) {
            ci.cancel();
        }
    }

    /** Vanilla checks TARGET_INTERACTION_TIME from tick(), not onReachedTarget(). */
    @ModifyConstant(method = "tick", constant = @Constant(intValue = 60))
    private int crpi$interactionTime(int original) {
        return SpeedConfig.isEnabled() ? SpeedConfig.effectiveInteractionTicks() : original;
    }

    /**
     * Re-enter PLACE_ITEM only after vanilla has completed its callback chain.
     * This keeps the current destination when the same container can still
     * accept the remaining hand stack; otherwise vanilla's state transition is
     * left untouched.
     */
    @Inject(method = "doReachedTargetInteraction", at = @At("TAIL"))
    private void crpi$continuePlacingIntoSameContainer(
            PathfinderMob body, Container container,
            BiConsumer<PathfinderMob, Container> onPickupSuccess,
            BiConsumer<PathfinderMob, Container> onPickupFailure,
            BiConsumer<PathfinderMob, Container> onPlaceSuccess,
            BiConsumer<PathfinderMob, Container> onPlaceFailure,
            CallbackInfo ci) {
        if (!SpeedConfig.continuousPlacement() || !(body instanceof CopperGolem)
                || this.target == null || this.target.container() != container
                || body.getMainHandItem().isEmpty()) {
            return;
        }
        ItemStack remaining = body.getMainHandItem();
        if (!crpi$canInsert(container, remaining)) return;

        this.crpi$setTransportingState(TransportItemsBetweenContainers.TransportItemState.INTERACTING);
        this.crpi$setInteractionState(TransportItemsBetweenContainers.ContainerInteractionState.PLACE_ITEM);
        this.ticksSinceReachingTarget = 0;
    }

    /** Vanilla applies a 140-tick idle cooldown when no matching chest is found. */
    @ModifyConstant(method = "enterCooldownAfterNoMatchingTargetFound", constant = @Constant(intValue = 140))
    private int crpi$idleCooldown(int original) {
        return SpeedConfig.isEnabled() ? SpeedConfig.effectiveCooldownTicks() : original;
    }

    /** Vanilla transfers at most 16 items per pickup. */
    @ModifyConstant(method = "pickupItemFromContainer", constant = @Constant(intValue = 16))
    private static int crpi$pickupStackLimit(int original) {
        return SpeedConfig.isEnabled() ? SpeedConfig.effectiveMaxStack() : original;
    }

    /**
     * Cache only successful path validations, and only while the golem remains
     * in the same block. This deliberately conservative key avoids reusing a
     * path result after movement or target changes.
     */
    @Inject(method = "hasValidTravellingPath", at = @At("HEAD"), cancellable = true)
    private void crpi$useRecentPathValidation(Level level, TransportItemsBetweenContainers.TransportItemTarget target,
                                               PathfinderMob body, CallbackInfoReturnable<Boolean> cir) {
        if (!SpeedConfig.isEnabled() || !(body instanceof CopperGolem)) return;
        ScanCache.TargetValidation cached = ScanCache.getTargetValidation(body.getUUID());
        if (cached == null || !cached.valid()) return;
        long age = level.getGameTime() - cached.tick();
        int lifetime = Math.max(1, 20 / SpeedConfig.multiplier());
        if (age >= 0 && age < lifetime && cached.pos().equals(target.pos())
                && cached.entityPos().equals(body.blockPosition())) {
            ScanCache.notePathCacheHit();
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "hasValidTravellingPath", at = @At("RETURN"))
    private void crpi$rememberPathValidation(Level level, TransportItemsBetweenContainers.TransportItemTarget target,
                                              PathfinderMob body, CallbackInfoReturnable<Boolean> cir) {
        if (SpeedConfig.isEnabled() && body instanceof CopperGolem && cir.getReturnValueZ()) {
            ScanCache.putTargetValidation(body.getUUID(), target.pos(), body.blockPosition(), true, level.getGameTime());
        }
    }

    /**
     * No-pathfinding mode: never issue a walk target. Interact only with a chest
     * that is already within the legacy 2-block envelope and visible from at
     * least one side (or physically touching it).
     */
    @Inject(method = "hasValidTravellingPath", at = @At("HEAD"), cancellable = true, order = 900)
    private void crpi$skipPathfinding(Level level, TransportItemsBetweenContainers.TransportItemTarget target,
                                      PathfinderMob body, CallbackInfoReturnable<Boolean> cir) {
        if (SpeedConfig.noPathfinding() && body instanceof CopperGolem) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "onTravelToTarget", at = @At("HEAD"), cancellable = true)
    private void crpi$noPathfindingTravel(TransportItemsBetweenContainers.TransportItemTarget target, Level level,
                                          PathfinderMob body, CallbackInfo ci) {
        if (!SpeedConfig.noPathfinding() || !(body instanceof CopperGolem)) return;
        Vec3 center = this.crpi$invokeGetCenterPos(body);
        boolean touching = this.crpi$invokeIsWithinTargetDistance(0.5, target, level, body, center);
        boolean inRangeAndVisible = this.crpi$invokeIsWithinTargetDistance(2.0, target, level, body, center)
                && this.crpi$invokeCanSeeAnyTargetSide(target, level, body, center);
        if (touching || inRangeAndVisible) {
            this.state = TransportItemsBetweenContainers.TransportItemState.INTERACTING;
            this.interactionState = body.getMainHandItem().isEmpty()
                    ? TransportItemsBetweenContainers.ContainerInteractionState.PICKUP_ITEM
                    : TransportItemsBetweenContainers.ContainerInteractionState.PLACE_ITEM;
            this.crpi$invokeOnReachedTarget(target, level, body);
        } else {
            this.crpi$markTargetUnreachable(body, level, target.pos());
            this.crpi$stopTargetingCurrentTarget(body);
        }
        ci.cancel();
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void crpi$profileTransportTick(ServerLevel level, PathfinderMob body, long timestamp, CallbackInfo ci) {
        if (body instanceof CopperGolem) GolemProfiler.tick(body);
    }

    @Inject(method = "pickUpItems", at = @At("HEAD"))
    private void crpi$profilePickup(PathfinderMob body, Container container, CallbackInfo ci) {
        if (body instanceof CopperGolem) GolemProfiler.recordPickup(body);
    }

    @Inject(method = "putDownItem", at = @At("HEAD"))
    private void crpi$profilePlacement(PathfinderMob body, Container container, CallbackInfo ci) {
        if (body instanceof CopperGolem) GolemProfiler.recordPlace(body);
    }
}
