package io.github.matrixfox25.trmtsimulated;

import io.github.matrixfox25.trmtsimulated.mixin.TrmtStepInvoker;
import milkucha.trmt.TRMTConfig;
import milkucha.trmt.erosion.BlockThresholds;
import milkucha.trmt.erosion.ErosionMapManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the ground at a point of contact and hands it to TRMT as a step of the given size. What the step does to
 * the block is entirely up to TRMT, so tracks and footpaths are the same thing: they add up, sync, save and
 * recover together.
 */
public final class TerrainWear {

    private TerrainWear() {}

    /**
     * The block a tire at {@code pos} rolls on. Normally {@code pos} itself; one block up or down when the
     * path between two contact points crosses a step in the terrain. Null if there is no such block.
     */
    static @Nullable BlockPos findGround(ServerLevel level, BlockPos pos) {
        BlockPos ground = groundAt(level, pos);
        if (ground == null) ground = groundAt(level, pos.above());
        if (ground == null) ground = groundAt(level, pos.below());
        return ground;
    }

    /** The ground block when something touches {@code pos}: the block below a snow layer, null for a covered block. */
    static @Nullable BlockPos groundAt(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) return null;
        if (level.getBlockState(pos).is(Blocks.SNOW)) return pos.below();
        return isOpenGround(level, pos) ? pos : null;
    }

    private static boolean isOpenGround(ServerLevel level, BlockPos pos) {
        BlockPos above = pos.above();
        BlockState aboveState = level.getBlockState(above);
        return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && (aboveState.is(Blocks.SNOW) || aboveState.getCollisionShape(level, above).isEmpty());
    }

    /** One step on the ground block at {@code ground} and whatever grows or lies on it. Returns whether a block changed. */
    static boolean press(ServerLevel level, BlockPos ground, float amount) {
        ErosionMapManager erosion = erosionOf(level);
        if (erosion == null) return false;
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

    /** Partial wear on a ground block next to the tire. TRMT leaves out snow and ground under snow. */
    static void pressBeside(ServerLevel level, BlockPos ground, float amount) {
        if (!level.isLoaded(ground) || !isOpenGround(level, ground)) return;
        ErosionMapManager erosion = erosionOf(level);
        if (erosion != null) TrmtStepInvoker.stepGround(level, erosion, ground, amount, level.getGameTime());
    }

    /** TRMT's data for the level, or null if it keeps none; its step methods cannot deal with that themselves. */
    private static @Nullable ErosionMapManager erosionOf(ServerLevel level) {
        ErosionMapManager erosion = ErosionMapManager.get(level);
        return erosion == ErosionMapManager.get(null) ? null : erosion;
    }
}
