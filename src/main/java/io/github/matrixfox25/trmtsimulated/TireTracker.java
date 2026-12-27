package io.github.matrixfox25.trmtsimulated;

import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlock;
import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity;
import dev.ryanhcode.offroad.content.components.TireLike;
import dev.ryanhcode.offroad.index.OffroadDataComponents;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.sublevel.SubLevel;
import milkucha.trmt.TRMTConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

/**
 * Follows where one wheel mount's tire touches the ground and wears each block column the tire rolls into.
 *
 * <p>As with TRMT's walkers, a column is worn when it is entered, not for every tick spent on it, so wear
 * depends on the number of passes and not on speed. A parked vehicle wears nothing, and one fast enough to
 * cross several blocks in a tick still wears all of them.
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

    /** Last contact point that was processed; null until the tire first touches the ground. */
    private @Nullable Vec3 lastContact;
    /** Column of {@link #lastContact} ({@link ChunkPos#asLong(int, int)} of block x/z). */
    private long lastColumn;
    /** Whether the tire has left the ground since {@link #lastContact}. */
    private boolean lifted;

    public void tick(ServerLevel level, WheelMountBlockEntity mount) {
        double amount = WearConfig.ENABLED.get()
                ? WearConfig.EROSION_MULTIPLIER.get() * TRMTConfig.get().erosionMultipliers.player
                : 0.0;
        TireLike tire = mount.getHeldItem().get(OffroadDataComponents.TIRE);
        SubLevel vehicle = amount > 0.0 && tire != null ? Sable.HELPER.getContaining(mount) : null;
        if (vehicle == null) {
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

    private void moveTo(Vec3 contact) {
        lastContact = contact;
        lastColumn = columnOf(contact);
        lifted = false;
    }

    private static long columnOf(Vec3 point) {
        return ChunkPos.asLong(Mth.floor(point.x), Mth.floor(point.z));
    }

    private static void wear(ServerLevel level, Vec3 point, Direction heading, float amount) {
        // The contact point lies on the top face of the ground block (or inside its cell if the block is sunken).
        BlockPos ground = TerrainWear.findGround(level, BlockPos.containing(point.x, point.y - 1.0E-3, point.z));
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
