package io.github.wethands.trmtsimulated;

import milkucha.trmt.TRMTBlocks;
import milkucha.trmt.TRMTConfig;
import milkucha.trmt.block.ErodedDirtBlock;
import milkucha.trmt.block.ErodedGrassBlock;
import milkucha.trmt.block.ErodedSandBlock;
import milkucha.trmt.erosion.BlockThresholds;
import milkucha.trmt.erosion.ChunkErosionMap;
import milkucha.trmt.erosion.ErosionEntry;
import milkucha.trmt.erosion.ErosionMapManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.jetbrains.annotations.Nullable;

/**
 * Adds wear to a block through TRMT's own erosion data, thresholds, toggles and blocks, so tire tracks and
 * footpaths are the same thing: they add up, sync, save and recover together.
 *
 * <p>TRMT's stage changes live in private methods of its player and mob mixins, so {@link #nextStage} follows
 * the same chain here:
 * <pre>
 * grass_block -> eroded_grass_block (0-4) -> eroded_dirt (0-3) -> eroded_coarse_dirt
 * dirt        -> eroded_dirt (1-3)        -> eroded_coarse_dirt
 * sand        -> eroded_sand (0-4)
 * snow_block  -> snow (7 layers) -> ... -> nothing
 * </pre>
 */
public final class TerrainWear {

    private static final int LAST_GRASS_STAGE = 4;
    private static final int LAST_DIRT_STAGE = 3;
    private static final int LAST_SAND_STAGE = 4;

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

    /** Wears the ground block at {@code ground} and whatever grows or lies on it. Returns whether a block changed. */
    static boolean press(ServerLevel level, BlockPos ground, float amount) {
        TRMTConfig.ErosionToggles toggles = TRMTConfig.get().erosion;
        BlockPos above = ground.above();
        Block cover = level.getBlockState(above).getBlock();
        boolean changed = false;
        if (toggles.vegetationEnabled && BlockThresholds.isVegetation(cover)) {
            changed = wear(level, above, amount);
        }
        if (toggles.snowEnabled && cover == Blocks.SNOW) {
            return wear(level, above, amount); // a snow layer protects the ground below it
        }
        if (isErodibleGround(level.getBlockState(ground), toggles)) {
            changed |= wear(level, ground, amount);
        }
        return changed;
    }

    /** Partial wear on a block next to the tire. Plants and snow, and ground under snow, are left alone. */
    static void pressBeside(ServerLevel level, BlockPos ground, float amount) {
        if (!level.isLoaded(ground) || !isOpenGround(level, ground)) return;
        TRMTConfig.ErosionToggles toggles = TRMTConfig.get().erosion;
        BlockState state = level.getBlockState(ground);
        if (state.is(Blocks.SNOW_BLOCK)) return;
        if (toggles.snowEnabled && level.getBlockState(ground.above()).is(Blocks.SNOW)) return;
        if (isErodibleGround(state, toggles)) {
            wear(level, ground, amount);
        }
    }

    private static boolean isErodibleGround(BlockState state, TRMTConfig.ErosionToggles toggles) {
        if (BlockThresholds.isPermanentStage(state)) return false;
        return (toggles.grassEnabled && (state.is(Blocks.GRASS_BLOCK) || state.is(TRMTBlocks.ERODED_GRASS_BLOCK.get())))
                || (toggles.dirtEnabled && (state.is(Blocks.DIRT) || state.is(TRMTBlocks.ERODED_DIRT.get()) || state.is(TRMTBlocks.ERODED_COARSE_DIRT.get())))
                || (toggles.sandEnabled && (state.is(Blocks.SAND) || state.is(TRMTBlocks.ERODED_SAND.get())))
                || (toggles.leavesEnabled && BlockThresholds.isLeaves(state.getBlock()))
                || (toggles.snowEnabled && state.is(Blocks.SNOW_BLOCK));
    }

    /** Records wear on the block at {@code pos} and moves it to its next stage once it has had enough. Returns whether it did. */
    private static boolean wear(ServerLevel level, BlockPos pos, float amount) {
        ErosionMapManager manager = ErosionMapManager.get(level);
        BlockState state = level.getBlockState(pos);
        manager.onStep(pos, state.getBlock(), amount, level.getGameTime());

        ChunkErosionMap chunk = manager.getChunkMap(new ChunkPos(pos));
        ErosionEntry entry = chunk == null ? null : chunk.getEntry(pos);
        if (entry == null) return false;
        if (entry.getWalkedOnCount() >= entry.getThreshold()) {
            nextStage(level, manager, pos, state);
        }
        manager.broadcastEntryUpdate(pos, state.getBlock());
        return level.getBlockState(pos) != state;
    }

    private static void nextStage(ServerLevel level, ErosionMapManager manager, BlockPos pos, BlockState state) {
        TRMTConfig.ErosionThresholds thresholds = TRMTConfig.get().erosionThresholds;
        Block block = state.getBlock();

        if (BlockThresholds.isVegetation(block)) {
            crushPlant(level, pos, state, thresholds.vegetation.dropChance);
            manager.removeEntry(pos);
        } else if (state.is(Blocks.SNOW)) {
            int layers = state.getValue(SnowLayerBlock.LAYERS);
            if (layers > 1) {
                level.setBlock(pos, state.setValue(SnowLayerBlock.LAYERS, layers - 1), Block.UPDATE_ALL);
            } else {
                level.destroyBlock(pos, roll(level, thresholds.snow.dropChance));
            }
            manager.removeEntry(pos);
        } else if (state.is(Blocks.SNOW_BLOCK)) {
            level.setBlock(pos, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 7), Block.UPDATE_ALL);
            manager.removeEntry(pos);
        } else if (BlockThresholds.isLeaves(block)) {
            level.destroyBlock(pos, roll(level, thresholds.leaves.dropChance));
            manager.removeEntry(pos);
        } else {
            BlockState eroded = erodeGround(level, pos, state);
            if (eroded == null) return;
            if (eroded != state) level.setBlock(pos, eroded, Block.UPDATE_ALL);
            // Starts the new stage's progress and its recovery timer.
            manager.removeEntry(pos);
            manager.writeCooldownEntry(pos, eroded.getBlock(), level.getGameTime());
        }
    }

    /** Next state of worn grass, dirt or sand; {@code state} itself if fully worn, null if it cannot erode here. */
    private static @Nullable BlockState erodeGround(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.is(Blocks.SAND) || state.is(TRMTBlocks.ERODED_SAND.get())) {
            if (!BlockThresholds.canSandErodeFurther(level, pos)) return null;
            if (state.is(Blocks.SAND)) {
                return TRMTBlocks.ERODED_SAND.get().defaultBlockState()
                        .setValue(ErodedSandBlock.FACING, facingAt(pos))
                        .setValue(ErodedSandBlock.STAGE, 0);
            }
            int stage = state.getValue(ErodedSandBlock.STAGE);
            return stage < LAST_SAND_STAGE ? state.setValue(ErodedSandBlock.STAGE, stage + 1) : state;
        }

        if (level.getBlockState(pos.above()).is(Blocks.WATER)) return null;

        if (state.is(Blocks.GRASS_BLOCK)) {
            return TRMTBlocks.ERODED_GRASS_BLOCK.get().defaultBlockState()
                    .setValue(ErodedGrassBlock.FACING, facingAt(pos))
                    .setValue(ErodedGrassBlock.STAGE, 0)
                    .setValue(ErodedGrassBlock.SNOWY, ErodedGrassBlock.snowyAt(level, pos));
        }
        if (state.is(TRMTBlocks.ERODED_GRASS_BLOCK.get())) {
            int stage = state.getValue(ErodedGrassBlock.STAGE);
            if (stage < LAST_GRASS_STAGE) return state.setValue(ErodedGrassBlock.STAGE, stage + 1);
            return TRMTBlocks.ERODED_DIRT.get().defaultBlockState()
                    .setValue(ErodedDirtBlock.FACING, state.getValue(ErodedGrassBlock.FACING));
        }
        if (state.is(Blocks.DIRT)) {
            return TRMTBlocks.ERODED_DIRT.get().defaultBlockState()
                    .setValue(ErodedDirtBlock.FACING, facingAt(pos))
                    .setValue(ErodedDirtBlock.STAGE, 1)
                    .setValue(ErodedDirtBlock.FROM_DIRT, true);
        }
        if (state.is(TRMTBlocks.ERODED_DIRT.get())) {
            int stage = state.getValue(ErodedDirtBlock.STAGE);
            if (stage < LAST_DIRT_STAGE) return state.setValue(ErodedDirtBlock.STAGE, stage + 1);
            return TRMTBlocks.ERODED_COARSE_DIRT.get().defaultBlockState()
                    .setValue(ErodedDirtBlock.FACING, state.getValue(ErodedDirtBlock.FACING))
                    .setValue(ErodedDirtBlock.FROM_DIRT, state.getValue(ErodedDirtBlock.FROM_DIRT));
        }
        return null; // eroded_coarse_dirt is the end of the chain; onStep has refreshed its recovery timer
    }

    private static void crushPlant(ServerLevel level, BlockPos pos, BlockState state, float dropChance) {
        if (state.getBlock() instanceof DoublePlantBlock && state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.LOWER) {
            BlockPos upper = pos.above();
            if (level.getBlockState(upper).is(state.getBlock())) level.removeBlock(upper, false);
            if (state.is(Blocks.TALL_GRASS)) {
                level.setBlock(pos, Blocks.SHORT_GRASS.defaultBlockState(), Block.UPDATE_ALL);
                return;
            }
        }
        level.destroyBlock(pos, roll(level, dropChance));
    }

    private static boolean roll(ServerLevel level, float chance) {
        return level.random.nextFloat() < chance;
    }

    /** The texture rotation TRMT gives an eroded block at this position. */
    private static Direction facingAt(BlockPos pos) {
        return switch (BlockThresholds.posRotation(pos)) {
            case 1 -> Direction.WEST;
            case 2 -> Direction.NORTH;
            case 3 -> Direction.EAST;
            default -> Direction.SOUTH;
        };
    }
}
