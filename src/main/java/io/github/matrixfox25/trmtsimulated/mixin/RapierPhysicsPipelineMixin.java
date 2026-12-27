package io.github.matrixfox25.trmtsimulated.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ryanhcode.sable.physics.impl.rapier.RapierPhysicsPipeline;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.matrixfox25.trmtsimulated.ContactWear;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lets {@link ContactWear} see the contacts Sable reads for its impact sounds; reading them again would find
 * nothing, as reading clears them. This is Sable's internal code, so this mixin lives in a config of its own
 * that is allowed to fail: without it only scraping and impacts stop working.
 */
@Mixin(RapierPhysicsPipeline.class)
public abstract class RapierPhysicsPipelineMixin {

    @Shadow @Final private ServerLevel level;
    @Shadow @Final private Int2ObjectMap<ServerSubLevel> activeSubLevels;

    @Unique
    private final ContactWear trmtSimulated$contactWear = new ContactWear();

    @ModifyExpressionValue(method = "processCollisionEffects", at = @At(value = "INVOKE",
            target = "Ldev/ryanhcode/sable/physics/impl/rapier/Rapier3D;clearCollisions(J)[D"))
    private double[] trmtSimulated$wearTerrain(double[] contacts) {
        trmtSimulated$contactWear.process(level, activeSubLevels, contacts);
        return contacts;
    }
}
