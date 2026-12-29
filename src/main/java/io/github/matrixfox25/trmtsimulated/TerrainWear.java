package io.github.matrixfox25.trmtsimulated;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds the ground at a point of contact and hands it to the installed {@link RoadMod}s as so many footsteps. What
 * those do to the block is entirely up to them, so tracks and footpaths are the same thing: they add up, sync, save
 * and recover together. If both mods are installed each gets the step, just like a real footstep.
 */
public final class TerrainWear {

    static final String TRMT = "trmt";
    /** TRMT: Reimagined. */
    static final String TRMTR = "trmtgtnh";

    private static final List<RoadMod> ROAD_MODS = findRoadMods();

    private TerrainWear() {}

    private static List<RoadMod> findRoadMods() {
        List<RoadMod> mods = new ArrayList<>();
        if (ModList.get().isLoaded(TRMT)) mods.add(new TrmtRoads());
        if (ModList.get().isLoaded(TRMTR)) mods.add(new TrmtrRoads());
        return List.copyOf(mods);
    }

    /** Whether there is a mod installed that can wear the ground. */
    static boolean isPossible() {
        return !ROAD_MODS.isEmpty();
    }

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

    /**
     * Wears the ground block at {@code ground} and whatever grows or lies on it, as if a player had walked over it
     * {@code steps} times. Returns whether that changed how anything looks.
     */
    static boolean press(ServerLevel level, BlockPos ground, float steps) {
        boolean changed = false;
        for (RoadMod mod : ROAD_MODS) changed |= mod.press(level, ground, steps);
        return changed;
    }

    /** The same for a block next to the one that was touched, if it lies open. */
    static void pressBeside(ServerLevel level, BlockPos ground, float steps) {
        if (!level.isLoaded(ground) || !isOpenGround(level, ground)) return;
        for (RoadMod mod : ROAD_MODS) mod.pressBeside(level, ground, steps);
    }
}
