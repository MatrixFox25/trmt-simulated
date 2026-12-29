package io.github.matrixfox25.trmtsimulated.mixin.addon;

import dev.lopyluna.create_lnl.content.blocks.wheel.WheelBE;
import dev.lopyluna.create_lnl.content.blocks.wheel.WheelBlock;
import io.github.matrixfox25.trmtsimulated.TireTracker;
import io.github.matrixfox25.trmtsimulated.Wheel;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Create: Lift n' Load, whose tires can be placed as blocks and roll without a wheel mount. */
@Pseudo
@Mixin(WheelBE.class)
public abstract class LiftNLoadWheelMixin implements Wheel {

    @Unique
    private final TireTracker trmtSimulated$tracker = new TireTracker();

    @Inject(method = "tick", at = @At("HEAD"))
    private void trmtSimulated$wearGround(CallbackInfo ci) {
        WheelBE wheel = trmtSimulated$self();
        if (wheel.getLevel() instanceof ServerLevel level) trmtSimulated$tracker.tick(level, wheel);
    }

    @Unique
    private WheelBE trmtSimulated$self() {
        return (WheelBE) (Object) this;
    }

    @Override
    public double trmtSimulated$radius() {
        return trmtSimulated$self().getRadius();
    }

    @Override
    public Vec3 trmtSimulated$hub() {
        return trmtSimulated$self().getBlockPos().getCenter();
    }

    @Override
    public Vector3d trmtSimulated$axle() {
        Direction.Axis axis = trmtSimulated$self().getBlockState().getValue(WheelBlock.AXIS);
        return new Vector3d(axis.choose(1, 0, 0), axis.choose(0, 1, 0), axis.choose(0, 0, 1));
    }

    @Override
    public double trmtSimulated$driveSpeed() {
        return trmtSimulated$self().getSpeed();
    }

    @Override
    public double trmtSimulated$brake() {
        WheelBE wheel = trmtSimulated$self();
        return wheel.getLevel().getSignal(wheel.getBlockPos().above(), Direction.DOWN) / 15.0;
    }

    @Override
    public boolean trmtSimulated$rollsAnyWayUp() {
        return true;
    }
}
