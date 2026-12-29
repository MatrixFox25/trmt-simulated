package io.github.matrixfox25.trmtsimulated;

import io.github.matrixfox25.trmtsimulated.mixin.trmt.TrmtStepInvoker;
import milkucha.trmt.TRMTConfig;
import milkucha.trmt.erosion.BlockThresholds;
import milkucha.trmt.erosion.ErosionMapManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** The Roads More Travelled, which replaces worn blocks with its own. Only to be loaded if TRMT is installed. */
final class TrmtRoads implements RoadMod {

    @Override
    public boolean press(ServerLevel level, BlockPos ground, float steps) {
        ErosionMapManager erosion = erosionOf(level);
        float amount = amountOf(steps);
        if (erosion == null || !(amount > 0.0f)) return false;
        BlockPos above = ground.above();
        BlockState groundBefore = level.getBlockState(ground);
        BlockState coverBefore = level.getBlockState(above);
        long time = level.getGameTime();

        pressPlant(level, erosion, above, coverBefore, amount, time);
        if (TRMTConfig.get().erosion.snowEnabled) {
            TrmtStepInvoker.stepSnow(level, erosion, above, Blocks.SNOW, amount, time, null);
            // Without a layer on it, a snow block is ground like any other.
            if (!coverBefore.is(Blocks.SNOW)) TrmtStepInvoker.stepSnow(level, erosion, ground, Blocks.SNOW_BLOCK, amount, time, null);
        }
        // The layer protected the ground from this step even if the step removed it.
        if (!coverBefore.is(Blocks.SNOW) || !TRMTConfig.get().erosion.snowEnabled) {
            TrmtStepInvoker.stepGround(level, erosion, ground, amount, time);
        }
        return level.getBlockState(ground) != groundBefore || level.getBlockState(above) != coverBefore;
    }

    private static void pressPlant(ServerLevel level, ErosionMapManager erosion, BlockPos pos, BlockState plant, float amount, long time) {
        if (!TRMTConfig.get().erosion.vegetationEnabled || !BlockThresholds.isVegetation(plant.getBlock())) return;
        erosion.onStep(pos, plant.getBlock(), amount, time);
        TrmtStepInvoker.breakWornPlant(level, erosion, pos, plant);
        erosion.broadcastEntryUpdate(pos, plant.getBlock());
    }

    /** TRMT leaves out snow and ground under snow. */
    @Override
    public void pressBeside(ServerLevel level, BlockPos ground, float steps) {
        ErosionMapManager erosion = erosionOf(level);
        float amount = amountOf(steps);
        if (erosion != null && amount > 0.0f) TrmtStepInvoker.stepGround(level, erosion, ground, amount, level.getGameTime());
    }

    private static float amountOf(float steps) {
        return steps * TRMTConfig.get().erosionMultipliers.player;
    }

    /** TRMT's data for the level, or null if it keeps none; its step methods cannot deal with that themselves. */
    private static @Nullable ErosionMapManager erosionOf(ServerLevel level) {
        ErosionMapManager erosion = ErosionMapManager.get(level);
        return erosion == ErosionMapManager.get(null) ? null : erosion;
    }
}
