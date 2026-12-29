package io.github.matrixfox25.trmtsimulated;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** A mod in which walking wears the ground. It decides what a step does; this mod only tells it where there was one. */
interface RoadMod {

    /**
     * Wears the ground block at {@code ground} and whatever grows or lies on it, as if a player had walked over it
     * {@code steps} times. Returns whether that changed how anything looks.
     */
    boolean press(ServerLevel level, BlockPos ground, float steps);

    /** The same for a block next to the one that was touched. */
    void pressBeside(ServerLevel level, BlockPos ground, float steps);
}
