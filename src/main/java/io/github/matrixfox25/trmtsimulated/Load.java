package io.github.matrixfox25.trmtsimulated;

import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.util.Mth;

/** How the weight resting on a tire changes its wear. */
final class Load {

    private static final double MIN_FACTOR = 0.5, MAX_FACTOR = 3.0;

    private Load() {}

    /** Wear of each tire of a vehicle relative to {@code normalLoad}, counting in the parts connected to it by bearings and the like. */
    static double factor(ServerSubLevel vehicle) {
        double mass = 0.0;
        int tires = 0;
        for (SubLevel part : SubLevelHelper.getConnectedChain(vehicle)) {
            if (part.isRemoved() || !(part instanceof ServerSubLevel body)) continue;
            mass += body.getMassTracker().getMass();
            for (BlockEntitySubLevelActor actor : body.getPlot().getBlockEntityActors()) {
                if (actor instanceof Wheel wheel && wheel.trmtSimulated$radius() > 0.0) tires++;
            }
        }
        double load = mass / Math.max(tires, 1);
        return Mth.clamp(Math.pow(load / WearConfig.NORMAL_LOAD.get(), WearConfig.WEIGHT_INFLUENCE.get()), MIN_FACTOR, MAX_FACTOR);
    }
}
