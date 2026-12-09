package com.crpi.carpet.mixin;

import java.util.Set;
import net.minecraft.entity.ai.brain.task.MoveItemsTask;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.Container;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(MoveItemsTask.class)
public interface MoveItemsTaskAccessor {
    @Accessor("interactionTicks")
    int crpi$getInteractionTicks();

    @Accessor("interactionTicks")
    void crpi$setInteractionTicks(int ticks);

    @Accessor("navigationState")
    void crpi$setNavigationState(MoveItemsTask.NavigationState state);

    @Accessor("targetStorage")
    MoveItemsTask.Storage crpi$getTargetStorage();

    @Invoker("canInsert")
    static boolean crpi$canInsert(PathAwareEntity entity, Inventory inventory) {
        throw new AssertionError();
    }

    @Invoker("getVisitedPositions")
    static Set<GlobalPos> crpi$getVisitedPositions(PathAwareEntity entity) {
        throw new AssertionError();
    }

    @Invoker("isWithinRange")
    boolean crpi$isWithinRange(double range, MoveItemsTask.Storage storage, World world, PathAwareEntity entity, net.minecraft.world.phys.Vec3 pos);

    @Invoker("atCenterY")
    net.minecraft.world.phys.Vec3 crpi$atCenterY(PathAwareEntity entity);

    @Invoker("transitionToInteracting")
    void crpi$transitionToInteracting(MoveItemsTask.Storage storage, PathAwareEntity entity);

    @Invoker("isVisible")
    boolean crpi$isVisible(MoveItemsTask.Storage storage, World world, PathAwareEntity entity, net.minecraft.world.phys.Vec3 pos);
}
