package io.github.matrixfox25.trmtsimulated;

import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlock;
import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity;
import dev.ryanhcode.offroad.content.components.TireLike;
import dev.ryanhcode.offroad.index.OffroadDataComponents;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import milkucha.trmt.TRMTConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * Follows where one wheel mount's tire touches the ground and wears each block column the tire rolls into.
 *
 * <p>As with TRMT's walkers, a column is worn when it is entered, not for every tick spent on it, so wear
 * depends on the number of passes and not on speed. A parked vehicle wears nothing, and one fast enough to
 * cross several blocks in a tick still wears all of them. Slipping adds to that by distance, see {@link #slip}.
 *
 * <p>Every Offroad tire is at most one block wide, whatever its radius, so a tire covers one column at a time.
 */
public final class TireTracker {

    /** Suspension travel below the tire, as in {@code WheelMountBlockEntity.MAX_ALLOWED_EXTENSION}. */
    private static final double SUSPENSION_TRAVEL = 0.65;

    /**
     * The contact point has to move this far before it is looked at again, so a parked vehicle trembling on
     * its suspension across a block border does not keep "entering" the two blocks.
     */
    private static final double MIN_TRAVEL = 0.25;

    /** A larger jump between two ticks (160 blocks/s) is a teleport: nothing in between was driven over. */
    private static final double MAX_TRAVEL = 8.0;

    /** Sampling distance along the path between two contact points. */
    private static final double TRACE_STEP = 0.25;

    /**
     * Sideways movement, relative to the forward movement, up to which a tire is not skidding. Offroad's tires
     * drift by up to 0.4 in an ordinary turn at full lock.
     */
    private static final double MAX_DRIFT = 0.5;
    /** Movement [blocks/tick] below which a driven vehicle is stuck. Pushing against a wall, it still jitters by 0.0002. */
    private static final double STUCK_SPEED = 0.002;
    /** Slip [blocks/tick] that is ignored, so that a vehicle settling on its suspension leaves no marks. */
    private static final double MIN_SLIP = 0.01;

    /** Limits for the effect of the load on a tire. */
    private static final double MIN_WEIGHT_FACTOR = 0.5, MAX_WEIGHT_FACTOR = 3.0;
    private static final int WEIGHT_UPDATE_TICKS = 40;

    /** Last contact point that was processed; null until the tire first touches the ground. */
    private @Nullable Vec3 lastContact;
    /** Column of {@link #lastContact} ({@link ChunkPos#asLong(int, int)} of block x/z). */
    private long lastColumn;
    /** Whether the tire has left the ground since {@link #lastContact}. */
    private boolean lifted;

    private double weightFactor = 1.0;
    private int weightAge = WEIGHT_UPDATE_TICKS;

    /** @param steering the mount's current steering angle [rad] */
    public void tick(ServerLevel level, WheelMountBlockEntity mount, double steering) {
        double amount = WearConfig.ENABLED.get()
                ? WearConfig.EROSION_MULTIPLIER.get() * TRMTConfig.get().erosionMultipliers.player
                : 0.0;
        TireLike tire = mount.getHeldItem().get(OffroadDataComponents.TIRE);
        if (!(amount > 0.0 && tire != null && Sable.HELPER.getContaining(mount) instanceof ServerSubLevel vehicle)) {
            lastContact = null;
            return;
        }

        Vec3 contact = findContact(level, mount, vehicle, tire.radius());
        if (contact == null) {
            lifted = true;
            return;
        }

        if (lastContact == null) {
            // Just assembled, loaded or fitted with a tire: it is standing here, it did not drive here.
            moveTo(contact);
            return;
        }

        if (++weightAge >= WEIGHT_UPDATE_TICKS) {
            weightAge = 0;
            weightFactor = weightFactor(vehicle);
        }
        amount *= weightFactor;
        slip(level, mount, vehicle, tire.radius(), steering, contact, amount * WearConfig.SLIP_MULTIPLIER.get());

        double dx = contact.x - lastContact.x;
        double dz = contact.z - lastContact.z;
        double travel = Math.sqrt(dx * dx + dz * dz);
        if (travel < MIN_TRAVEL) return;

        // Coming back down after a jump only marks the landing spot.
        boolean rolled = !lifted && travel <= MAX_TRAVEL;
        Vec3 from = rolled ? lastContact : contact;
        int steps = rolled ? Mth.ceil(travel / TRACE_STEP) : 1;
        Direction heading = Direction.getNearest(dx, 0.0, dz);
        long column = lastColumn;
        for (int i = 1; i <= steps; i++) {
            Vec3 point = from.lerp(contact, (double) i / steps);
            long next = columnOf(point);
            if (next == column) continue;
            column = next;
            wear(level, point, heading, (float) amount);
        }
        moveTo(contact);
    }

    /** Wear relative to {@code normalLoad} for the mass resting on each of the vehicle's tires. */
    private static double weightFactor(ServerSubLevel vehicle) {
        int tires = 0;
        for (BlockEntitySubLevelActor actor : vehicle.getPlot().getBlockEntityActors()) {
            if (actor instanceof WheelMountBlockEntity mount && mount.getHeldItem().has(OffroadDataComponents.TIRE)) tires++;
        }
        double load = vehicle.getMassTracker().getMass() / Math.max(tires, 1);
        return Mth.clamp(Math.pow(load / WearConfig.NORMAL_LOAD.get(), WearConfig.WEIGHT_INFLUENCE.get()), MIN_WEIGHT_FACTOR, MAX_WEIGHT_FACTOR);
    }

    /**
     * Wears the ground by the distance the tire slipped over it in this tick: sideways when it skids, forwards as
     * far as it is braked, and by its drive speed when it is driven but the vehicle does not move.
     *
     * <p>Drive speed says nothing about a vehicle that does move. Offroad pushes it with a force that grows with
     * the drive speed, and lets its tires roll as fast as the vehicle ends up going.
     */
    private static void slip(ServerLevel level, WheelMountBlockEntity mount, ServerSubLevel vehicle, double radius,
                             double steering, Vec3 contact, double amount) {
        if (amount <= 0.0) return;
        Pose3dc pose = vehicle.logicalPose();
        Vec3 moved = contact.subtract(vehicle.lastPose().transformPosition(pose.transformPositionInverse(contact)));
        double distance = moved.horizontalDistance();
        if (distance > MAX_TRAVEL) return;

        Vec3i facing = mount.getBlockState().getValue(WheelMountBlock.HORIZONTAL_FACING).getNormal();
        Vector3d axle = pose.orientation().transform(new Vector3d(facing.getX(), 0.0, facing.getZ()).rotateY(steering));
        axle.y = 0.0;
        if (axle.lengthSquared() < 0.25) return; // lying on its side
        axle.normalize();
        double sideways = Math.abs(moved.x * axle.x + moved.z * axle.z);
        double forward = Math.abs(moved.x * axle.z - moved.z * axle.x);
        double brake = level.getSignal(mount.getBlockPos().above(), Direction.UP) / 15.0;

        double slipped = brake * forward + Math.max(sideways - MAX_DRIFT * forward, 0.0);
        if (distance < STUCK_SPEED) {
            slipped += (1.0 - brake) * Math.abs(mount.getSpeed()) * Mth.TWO_PI / 60.0 / 20.0 * radius;
        }
        if (slipped < MIN_SLIP) return;

        int points = Math.max(Mth.ceil(distance), 1);
        for (int i = 0; i < points; i++) {
            Vec3 point = contact.subtract(moved.scale((double) i / points));
            BlockPos ground = TerrainWear.findGround(level, blockBelow(point));
            if (ground != null) TerrainWear.press(level, ground, (float) (amount * slipped / points));
        }
    }

    private void moveTo(Vec3 contact) {
        lastContact = contact;
        lastColumn = columnOf(contact);
        lifted = false;
    }

    private static long columnOf(Vec3 point) {
        return ChunkPos.asLong(Mth.floor(point.x), Mth.floor(point.z));
    }

    /** The contact point lies on the top face of the ground block, or inside its cell if the block is sunken. */
    private static BlockPos blockBelow(Vec3 point) {
        return BlockPos.containing(point.x, point.y - 1.0E-3, point.z);
    }

    private static void wear(ServerLevel level, Vec3 point, Direction heading, float amount) {
        BlockPos ground = TerrainWear.findGround(level, blockBelow(point));
        if (ground == null) return;
        TerrainWear.press(level, ground, amount);

        float side = (float) (amount * WearConfig.SIDE_SPREAD.get());
        if (side > 0.0f) {
            TerrainWear.pressBeside(level, ground.relative(heading.getClockWise()), side);
            TerrainWear.pressBeside(level, ground.relative(heading.getCounterClockWise()), side);
        }
    }

    /**
     * World position where the tire touches the terrain, or null while it is in the air, rests against the
     * side of a block, or stands on another vehicle. Same ray as Offroad's suspension: from the hub, down
     * along the vehicle's own vertical axis.
     */
    private static @Nullable Vec3 findContact(ServerLevel level, WheelMountBlockEntity mount, SubLevel vehicle, double radius) {
        Direction facing = mount.getBlockState().getValue(WheelMountBlock.HORIZONTAL_FACING);
        Vec3 hub = mount.getBlockPos().relative(facing).getCenter();
        Pose3dc pose = vehicle.logicalPose();
        Vec3 from = pose.transformPosition(hub);
        Vec3 to = pose.transformPosition(hub.subtract(0.0, radius + SUSPENSION_TRAVEL, 0.0));

        ClipContext context = new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty());
        ((ClipContextExtension) context).sable$setIgnoredSubLevel(vehicle);
        BlockHitResult hit = level.clip(context);

        if (hit.getType() == HitResult.Type.MISS || hit.getDirection() != Direction.UP) return null;
        if (Sable.HELPER.getContaining(level, hit.getBlockPos()) != null) return null;
        return hit.getLocation();
    }
}
