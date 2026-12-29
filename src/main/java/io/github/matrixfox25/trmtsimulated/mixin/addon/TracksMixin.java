package io.github.matrixfox25.trmtsimulated.mixin.addon;

import dev.qwxon.tracks.content.blocks.sable_track.SableTrackBlock;
import dev.qwxon.tracks.content.blocks.sable_track.SableTrackBlockEntity;
import dev.qwxon.tracks.content.blocks.sable_track.SableTrackPart;
import io.github.matrixfox25.trmtsimulated.TireTracker;
import io.github.matrixfox25.trmtsimulated.Wheel;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Create: Tracks. Every wheel inside a belt wears the ground like a tire of its own. */
@Pseudo
@Mixin(SableTrackBlockEntity.class)
public abstract class TracksMixin implements Wheel {

    @Shadow
    @Final
    private Vector3d queuedForcePos;

    @Unique
    private final TireTracker trmtSimulated$tracker = new TireTracker();

    @Inject(method = "tick", at = @At("HEAD"))
    private void trmtSimulated$wearGround(CallbackInfo ci) {
        SableTrackBlockEntity track = trmtSimulated$self();
        if (track.getLevel() instanceof ServerLevel level) trmtSimulated$tracker.tick(level, track);
    }

    @Unique
    private SableTrackBlockEntity trmtSimulated$self() {
        return (SableTrackBlockEntity) (Object) this;
    }

    @Unique
    private Direction trmtSimulated$facing() {
        return trmtSimulated$self().getBlockState().getValue(SableTrackBlock.HORIZONTAL_FACING);
    }

    @Override
    public double trmtSimulated$radius() {
        SableTrackPart part = trmtSimulated$self().effectivePart();
        return part.appliesPhysics() ? part.radius() : 0.0;
    }

    @Override
    public Vec3 trmtSimulated$hub() {
        return Wheel.hubOf(queuedForcePos);
    }

    @Override
    public Vector3d trmtSimulated$axle() {
        Vec3i facing = trmtSimulated$facing().getNormal();
        return new Vector3d(facing.getX(), 0.0, facing.getZ());
    }

    /** The belt passes the speed of its drive wheels on to all others. */
    @Override
    public double trmtSimulated$driveSpeed() {
        return trmtSimulated$self().getSharedTrackSpeed(trmtSimulated$facing());
    }

    @Override
    public double trmtSimulated$brake() {
        SableTrackBlockEntity track = trmtSimulated$self();
        return track.getLevel().getSignal(track.getBlockPos().above(), Direction.DOWN) / 15.0;
    }
}
