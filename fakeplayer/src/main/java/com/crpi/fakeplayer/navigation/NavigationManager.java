package com.crpi.fakeplayer.navigation;

import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import com.crpi.fakeplayer.navigation.cost.CostModel;
import com.crpi.fakeplayer.navigation.cost.Favoring;
import com.crpi.fakeplayer.navigation.executor.PathExecutor;
import com.crpi.fakeplayer.navigation.goal.Goal;
import com.crpi.fakeplayer.navigation.goal.GoalBlock;
import com.crpi.fakeplayer.navigation.goal.GoalNear;
import com.crpi.fakeplayer.navigation.movement.Movement;
import com.crpi.fakeplayer.navigation.movement.controller.FakePlayerMovementController;
import com.crpi.fakeplayer.navigation.path.Path;
import com.crpi.fakeplayer.navigation.path.PathNode;
import com.crpi.fakeplayer.navigation.pathfinding.AStarPathFinder;
import com.crpi.fakeplayer.navigation.pathfinding.PathCalculationResult;
import com.crpi.fakeplayer.navigation.world.NavigationWorld;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Per-fake-player navigation entry point. Coordinates goal → A* → path
 * execution → completion/repath. All world interaction happens on the
 * server thread via the tick driver.
 */
public final class NavigationManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("CRPI-FakePlayer");
    private static final int MAX_NODES = 1000;
    private static final int MAX_REPATHES = 3;
    private static final int REPATH_COOLDOWN_TICKS = 20;

    public enum NavigationStatus {
        IDLE, CALCULATING, RUNNING, SUCCESS, FAILED, STUCK, CANCELLED
    }

    private final FakePlayerHandle handle;
    private final NavigationWorld world;
    private final FakePlayerMovementController controller;
    private final PathExecutor executor;
    private final CostModel costModel = new CostModel();
    private final Favoring favoring = new Favoring();
    private final AStarPathFinder pathFinder = new AStarPathFinder(this.costModel, this.favoring);

    private NavigationProfile profile = NavigationProfile.NORMAL;
    private Goal goal;
    private NavigationStatus status = NavigationStatus.IDLE;
    private int repaths;
    private long lastRepathTick;
    private boolean hasRepathed;
    private boolean invalidated;
    private BlockPos lastFollowPos;

    public NavigationManager(FakePlayerHandle handle) {
        this.handle = handle;
        this.world = new NavigationWorld(handle.world());
        this.controller = new FakePlayerMovementController(handle);
        this.executor = new PathExecutor(handle, this.controller, this.world);
    }

    public FakePlayerHandle handle() {
        return this.handle;
    }

    public NavigationProfile profile() {
        return this.profile;
    }

    public void setProfile(NavigationProfile profile) {
        this.profile = profile;
        this.world.setProfile(profile);
    }

    public CostModel costModel() {
        return this.costModel;
    }

    public Favoring favoring() {
        return this.favoring;
    }

    public Goal goal() {
        return this.goal;
    }

    public Path currentPath() {
        return this.executor.path();
    }

    public NavigationStatus status() {
        return this.status;
    }

    public int repaths() {
        return this.repaths;
    }

    public boolean isNavigating() {
        return this.status == NavigationStatus.CALCULATING || this.status == NavigationStatus.RUNNING;
    }

    public boolean isFinished() {
        return this.status == NavigationStatus.SUCCESS || this.status == NavigationStatus.FAILED
            || this.status == NavigationStatus.CANCELLED;
    }

    // ---- public API ----

    public boolean gotoBlock(BlockPos target) {
        if (target == null || !this.handle.world().hasChunkAt(target)) {
            return false;
        }
        return start(new GoalBlock(target.immutable()));
    }

    public boolean gotoNear(BlockPos target, int radius) {
        if (target == null || radius < 0 || !this.handle.world().hasChunkAt(target)) {
            return false;
        }
        return start(new GoalNear(target.immutable(), radius));
    }

    /** Navigates to whichever of the given targets is reachable first. */
    public boolean gotoAny(BlockPos... targets) {
        if (targets == null || targets.length == 0) {
            return false;
        }
        Goal[] goals = new Goal[targets.length];
        for (int i = 0; i < targets.length; i++) {
            if (targets[i] == null || !this.handle.world().hasChunkAt(targets[i])) {
                return false;
            }
            goals[i] = new GoalBlock(targets[i].immutable());
        }
        return start(new com.crpi.fakeplayer.navigation.goal.GoalComposite(
            com.crpi.fakeplayer.navigation.goal.GoalComposite.Mode.ANY_OF, goals));
    }

    public void follow(Entity entity) {
        follow(entity, 2);
    }

    /** Follows an entity, keeping within {@code distance} blocks. */
    public void follow(Entity entity, int distance) {
        if (entity == null || !entity.isAlive() || entity.level() != this.handle.world() || distance < 0) {
            com.crpi.fakeplayer.control.ControlManager.cancel(this.handle.player().getUUID());
            this.stop();
            this.status = NavigationStatus.FAILED;
            return;
        }
        start(new com.crpi.fakeplayer.navigation.goal.GoalFollow(entity, distance));
    }

    /**
     * Executes explicit waypoints in order. Each segment is planned by the
     * same 3D movement graph as gotoBlock, so vertical transitions use the
     * configured ascend/descend/fall/parkour rules instead of assuming a flat
     * path.
     */
    public boolean followPath(java.util.List<BlockPos> waypoints) {
        if (waypoints == null || waypoints.isEmpty()) {
            return false;
        }
        java.util.List<BlockPos> targets = new java.util.ArrayList<>(waypoints.size());
        for (BlockPos waypoint : waypoints) {
            if (waypoint == null || !this.handle.world().hasChunkAt(waypoint)) {
                return false;
            }
            targets.add(waypoint.immutable());
        }

        // Navigation and ControlTask used to run from separate registries and
        // could overwrite each other's position/rotation every server tick.
        BlockPos current = this.handle.player().blockPosition();
        java.util.List<Movement> movements = new java.util.ArrayList<>();
        double totalCost = 0.0;
        AStarPathFinder segmentFinder = new AStarPathFinder(this.costModel, new Favoring());
        for (BlockPos target : targets) {
            if (current.equals(target)) {
                continue;
            }
            GoalBlock segmentGoal = new GoalBlock(target);
            PathCalculationResult segment = segmentFinder.findPath(
                this.world,
                new PathNode(current.getX(), current.getY(), current.getZ(), 0, 0, null, null),
                segmentGoal,
                MAX_NODES,
                this.profile.maxSearchRadius,
                this.profile.maxCalculationBudgetNanos
            );
            if (segment.status() != PathCalculationResult.Status.COMPLETE || segment.path() == null) {
                return false;
            }
            movements.addAll(segment.path().movements());
            totalCost += segment.path().totalCost();
            current = target;
        }

        // Commit only after every 3D segment has a complete route. An invalid
        // or unreachable request therefore does not destroy the active route.
        com.crpi.fakeplayer.control.ControlManager.cancel(this.handle.player().getUUID());
        this.executor.stop();
        this.repaths = 0;
        this.hasRepathed = false;
        this.invalidated = false;
        this.favoring.clear();
        this.goal = null;
        if (movements.isEmpty()) {
            this.status = NavigationStatus.SUCCESS;
            return true;
        }
        long tick = this.handle.world().getServer().getTicks();
        this.executor.start(new Path(movements, null, totalCost, tick));
        this.status = NavigationStatus.RUNNING;
        return true;
    }

    public void stop() {
        this.executor.stop();
        this.goal = null;
        this.status = NavigationStatus.CANCELLED;
    }

    public void pause() {
        // release the in-flight movement's resources (e.g. mining session) too
        this.executor.stop();
        if (this.status == NavigationStatus.RUNNING || this.status == NavigationStatus.CALCULATING) {
            this.status = NavigationStatus.CANCELLED;
        }
    }

    public void resume() {
        if (this.goal != null) {
            this.repath();
        }
    }

    public boolean repath() {
        if (this.goal == null) {
            return false;
        }
        long now = this.handle.world().getServer().getTicks();
        if (this.hasRepathed && now - this.lastRepathTick < REPATH_COOLDOWN_TICKS) {
            return false;
        }
        this.lastRepathTick = now;
        this.hasRepathed = true;
        if (this.repaths >= MAX_REPATHES) {
            this.executor.stop();
            this.status = NavigationStatus.FAILED;
            return false;
        }
        this.repaths++;
        this.status = NavigationStatus.CALCULATING;
        PathCalculationResult result = calculate();
        if (result.hasPath()) {
            this.executor.start(result.path());
            this.status = NavigationStatus.RUNNING;
            return true;
        }
        this.executor.stop();
        this.status = NavigationStatus.FAILED;
        return false;
    }

    /** Drives navigation once per server tick. */
    public void tick() {
        // continuous following: the goal stays alive even after a previous
        // SUCCESS — if the target wanders off, resume the chase
        if (this.goal instanceof com.crpi.fakeplayer.navigation.goal.GoalFollow followGoal) {
            if (!followGoal.target().isAlive()) {
                if (this.status != NavigationStatus.FAILED) {
                    this.executor.stop();
                    this.status = NavigationStatus.FAILED;
                }
                return;
            }
            if (followGoal.isReached(this.handle.x(), this.handle.y(), this.handle.z())) {
                if (this.status == NavigationStatus.RUNNING || this.status == NavigationStatus.CALCULATING) {
                    this.executor.stop();
                    this.status = NavigationStatus.SUCCESS;
                    LOGGER.info("navigation followed player={} target={} repaths={}",
                        this.handle.name(), followGoal.target().getName().getString(), this.repaths);
                }
                return;
            }
            BlockPos targetPos = followGoal.target().getBlockPos();
            if (this.status == NavigationStatus.SUCCESS
                || this.lastFollowPos == null
                || Math.abs(targetPos.getX() - this.lastFollowPos.getX()) > 1
                || Math.abs(targetPos.getY() - this.lastFollowPos.getY()) > 1
                || Math.abs(targetPos.getZ() - this.lastFollowPos.getZ()) > 1) {
                long now = this.handle.world().getServer().getTicks();
                // Keep executing the old path until a throttled re-plan is allowed.
                if (this.hasRepathed && now - this.lastRepathTick < REPATH_COOLDOWN_TICKS) {
                    return;
                }
                this.lastFollowPos = targetPos.immutable();
                this.executor.stop();
                // following is a continuous task: re-planning is expected and
                // must not exhaust the failure budget
                this.repaths = 0;
                this.repath();
                return;
            }
            // target steady: fall through and keep executing the current path
        }
        if (this.status != NavigationStatus.RUNNING) {
            return;
        }
        if (!this.handle.isOnline()) {
            this.executor.stop();
            this.status = NavigationStatus.FAILED;
            return;
        }
        // the world changed under the planned path: re-plan with a penalty on
        // the current position so a different route is chosen
        if (!this.invalidated && this.executor.isCurrentMovementBlocked()) {
            this.invalidated = true;
            this.favoring.favor(this.handle.player().blockPosition(), 1000.0);
            LOGGER.info("navigation path invalidated player={} at={} favor size={}",
                this.handle.name(), this.handle.player().blockPosition(), this.favoring.size());
            this.executor.stop();
            this.repath();
            return;
        }
        if (this.executor.isStuck()) {
            this.status = NavigationStatus.STUCK;
            this.favoring.favor(this.handle.player().blockPosition(), 500.0);
            if (!this.repath()) {
                this.status = NavigationStatus.FAILED;
            }
            return;
        }
        boolean finished = this.executor.tick();
        if (finished) {
            this.executor.stop();
            this.status = NavigationStatus.SUCCESS;
            LOGGER.info("navigation finished player={} goal={} repaths={}",
                this.handle.name(), this.goal, this.repaths);
        }
    }

    private boolean start(Goal newGoal) {
        com.crpi.fakeplayer.control.ControlManager.cancel(this.handle.player().getUUID());
        this.executor.stop();
        this.goal = newGoal;
        this.repaths = 0;
        this.hasRepathed = false;
        this.invalidated = false;
        this.favoring.clear();
        this.lastFollowPos = null;
        BlockPos startPos = this.handle.player().blockPosition();
        boolean alreadyThere = newGoal instanceof com.crpi.fakeplayer.navigation.goal.GoalFollow followGoal
            ? followGoal.isReached(this.handle.x(), this.handle.y(), this.handle.z())
            : newGoal.isInGoal(startPos.getX(), startPos.getY(), startPos.getZ());
        if (alreadyThere) {
            // already at the goal
            this.status = NavigationStatus.SUCCESS;
            return true;
        }
        this.status = NavigationStatus.CALCULATING;
        PathCalculationResult result = calculate();
        if (result.hasPath()) {
            this.executor.start(result.path());
            this.status = NavigationStatus.RUNNING;
            return true;
        }
        this.status = NavigationStatus.FAILED;
        return false;
    }

    private PathCalculationResult calculate() {
        BlockPos startPos = this.handle.player().blockPosition();
        PathNode start = new PathNode(startPos.getX(), startPos.getY(), startPos.getZ(), 0, 0, null, null);
        return this.pathFinder.findPath(
            this.world,
            start,
            this.goal,
            MAX_NODES,
            this.profile.maxSearchRadius,
            this.profile.maxCalculationBudgetNanos
        );
    }
}
