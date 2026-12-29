package io.github.matrixfox25.trmtsimulated.mixin.trmt;

import milkucha.trmt.erosion.ErosionMapManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Opens up the static helpers that TRMT's own mixin adds to {@link ServerPlayer} for footsteps. They do not
 * depend on a player. The priority makes this apply after TRMT's mixin (default priority 1000).
 */
@Mixin(value = ServerPlayer.class, priority = 1500)
public interface TrmtStepInvoker {

    /** A step on grass, dirt, sand or leaves; TRMT ignores it where the block or its settings do not allow erosion. */
    @Invoker("trmt$stepAdjacent")
    static void stepGround(Level level, ErosionMapManager manager, BlockPos pos, float amount, long gameTime) {
        throw new AssertionError();
    }

    /** A step on a snow layer or snow block, if {@code pos} holds that {@code kind}. */
    @Invoker("trmt$stepSnowAdjacent")
    static void stepSnow(Level level, ErosionMapManager manager, BlockPos pos, Block kind, float amount, long gameTime, Entity walker) {
        throw new AssertionError();
    }

    /** Breaks a plant that has taken enough steps. */
    @Invoker("trmt$tryBreakVegetation")
    static void breakWornPlant(Level level, ErosionMapManager manager, BlockPos pos, BlockState state) {
        throw new AssertionError();
    }
}
