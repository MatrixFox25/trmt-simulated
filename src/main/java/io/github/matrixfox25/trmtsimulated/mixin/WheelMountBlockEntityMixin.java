package io.github.matrixfox25.trmtsimulated.mixin;

import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlock;
import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity;
import dev.ryanhcode.offroad.content.components.TireLike;
import dev.ryanhcode.offroad.index.OffroadDataComponents;
import io.github.matrixfox25.trmtsimulated.TireTracker;
import io.github.matrixfox25.trmtsimulated.Wheel;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Drives a {@link TireTracker} from the wheel mount's own server tick. */
@Mixin(WheelMountBlockEntity.class)
public abstract class WheelMountBlockEntityMixin implements Wheel {

    /** Where the suspension acts, which is the centre of the wheel. Add-ons that move the wheel change this too. */
    @Shadow
    @Final
    private Vector3d queuedForcePos;

    @Shadow
    protected abstract double getChasingYaw();

    @Unique
    private final TireTracker trmtSimulated$tracker = new TireTracker();

    @Inject(method = "tick", at = @At("HEAD"))
    private void trmtSimulated$wearGround(CallbackInfo ci) {
        WheelMountBlockEntity mount = trmtSimulated$self();
        if (mount.getLevel() instanceof ServerLevel level) trmtSimulated$tracker.tick(level, mount);
    }

    @Unique
    private WheelMountBlockEntity trmtSimulated$self() {
        return (WheelMountBlockEntity) (Object) this;
    }

    @Override
    public double trmtSimulated$radius() {
        TireLike tire = trmtSimulated$self().getHeldItem().get(OffroadDataComponents.TIRE);
        return tire == null ? 0.0 : tire.radius();
    }

    @Override
    public Vec3 trmtSimulated$hub() {
        return Wheel.hubOf(queuedForcePos);
    }

    @Override
    public Vector3d trmtSimulated$axle() {
        Vec3i facing = trmtSimulated$self().getBlockState().getValue(WheelMountBlock.HORIZONTAL_FACING).getNormal();
        return new Vector3d(facing.getX(), 0.0, facing.getZ()).rotateY(getChasingYaw());
    }

    @Override
    public double trmtSimulated$driveSpeed() {
        return trmtSimulated$self().getSpeed();
    }

    @Override
    public double trmtSimulated$brake() {
        WheelMountBlockEntity mount = trmtSimulated$self();
        return mount.getLevel().getSignal(mount.getBlockPos().above(), Direction.UP) / 15.0;
    }
}
