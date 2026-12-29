package io.github.matrixfox25.trmtsimulated;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/** What {@link TireTracker} needs to know about a wheel. Mixed into the block entities that simulate one. */
public interface Wheel {

    /** Radius in blocks, or 0 while there is no tire. */
    double trmtSimulated$radius();

    /**
     * Centre of the wheel in the coordinates of the vehicle's plot, as the block entity's own physics uses it, or
     * null if they did not run yet. Add-ons move wheels away from their usual place.
     */
    @Nullable Vec3 trmtSimulated$hub();

    /** Horizontal axis the wheel turns around, including its steering angle, in the vehicle's own orientation. */
    Vector3d trmtSimulated$axle();

    /** Drive speed [rpm], of either sign. */
    double trmtSimulated$driveSpeed();

    /** How hard the wheel is braked, 0-1. */
    double trmtSimulated$brake();

    /** Whether the wheel touches the ground with any part of its rim, and not only with the side facing the vehicle's bottom. */
    default boolean trmtSimulated$rollsAnyWayUp() {
        return false;
    }

    /** The hub that a block entity keeps as a zero vector until its physics have run. */
    static @Nullable Vec3 hubOf(Vector3d position) {
        return position.lengthSquared() == 0.0 ? null : new Vec3(position.x, position.y, position.z);
    }
}
