package io.github.wethands.trmtsimulated;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

/**
 * Bridges The Roads More Travelled and Create Aeronautics: tires on moving vehicles wear the ground
 * the way TRMT's walkers do. See {@link TireTracker} for when a tire counts as passing over a block
 * and {@link TerrainWear} for what that does to the block.
 */
@Mod(TrmtSimulated.MOD_ID)
public final class TrmtSimulated {

    public static final String MOD_ID = "trmt_simulated";

    public TrmtSimulated(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, TireConfig.SPEC);
    }
}
