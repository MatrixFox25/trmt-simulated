package io.github.matrixfox25.trmtsimulated;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModLoadingException;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Bridges The Roads More Travelled, or TRMT: Reimagined, and Create Aeronautics: tires, scraping hulls and hard
 * impacts wear the ground the way walkers do. {@link TireTracker} and {@link ContactWear} find out which blocks
 * are affected, {@link TerrainWear} does the wear.
 */
@Mod(TrmtSimulated.MOD_ID)
public final class TrmtSimulated {

    public static final String MOD_ID = "trmt_simulated";

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int HOOK_CHECK_TICK = 100;

    public TrmtSimulated(IEventBus modBus, ModContainer container) {
        // The loader cannot express "one or the other".
        if (!TerrainWear.isPossible()) {
            throw new ModLoadingException(ModLoadingIssue.error(
                    "TRMT: Simulated needs The Roads More Travelled or TRMT: Reimagined. Install one of them."));
        }
        container.registerConfig(ModConfig.Type.COMMON, WearConfig.SPEC);
        NeoForge.EVENT_BUS.addListener(TrmtSimulated::checkContactHook);
    }

    /** The hook behind {@link ContactWear} is optional; say so if a Sable update broke it. */
    private static void checkContactHook(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() == HOOK_CHECK_TICK && !ContactWear.isActive()
                && (WearConfig.SCRAPING_ENABLED.get() || WearConfig.IMPACTS_ENABLED.get())) {
            LOGGER.warn("No contact data from Sable's physics engine: scraping and impacts will not wear the ground. "
                    + "Unless physics is paused, this version of Sable is probably not supported. Tires are not affected.");
        }
    }
}
