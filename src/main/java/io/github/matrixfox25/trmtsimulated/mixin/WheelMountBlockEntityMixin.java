package io.github.matrixfox25.trmtsimulated.mixin;

import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity;
import io.github.matrixfox25.trmtsimulated.TireTracker;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gives every wheel mount a {@link TireTracker} and runs it once per server tick. */
@Mixin(WheelMountBlockEntity.class)
public abstract class WheelMountBlockEntityMixin {

    @Shadow
    protected abstract double getChasingYaw();

    @Unique
    private final TireTracker trmtSimulated$tracker = new TireTracker();

    @Inject(method = "tick", at = @At("HEAD"))
    private void trmtSimulated$wearGround(CallbackInfo ci) {
        WheelMountBlockEntity mount = (WheelMountBlockEntity) (Object) this;
        if (mount.getLevel() instanceof ServerLevel level) {
            trmtSimulated$tracker.tick(level, mount, getChasingYaw());
        }
    }
}
