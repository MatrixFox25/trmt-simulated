package io.github.matrixfox25.trmtsimulated;

import com.trmtgtnh.api.TrmtrApi;
import com.trmtgtnh.api.Wear;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/**
 * TRMT: Reimagined, which keeps wear apart from the blocks and has an API for other mods. Snow, plants and protected
 * ground are all taken care of behind it. Only to be loaded if that mod is installed.
 */
final class TrmtrRoads implements RoadMod {

    /** Its default for {@code multipliers.player}. The API works with plain amounts and does not tell the setting. */
    private static final float FOOTSTEP = 0.5f;

    @Override
    public boolean press(ServerLevel level, BlockPos ground, float steps) {
        BlockPos above = ground.above();
        BlockState groundBefore = level.getBlockState(ground);
        BlockState coverBefore = level.getBlockState(above);
        int stepBefore = stepAt(level, ground);
        pressBeside(level, ground, steps);
        return stepAt(level, ground) != stepBefore || level.getBlockState(ground) != groundBefore || level.getBlockState(above) != coverBefore;
    }

    @Override
    public void pressBeside(ServerLevel level, BlockPos ground, float steps) {
        TrmtrApi.get().actions().wear(level, ground.getX(), ground.getY(), ground.getZ(), steps * FOOTSTEP);
    }

    private static int stepAt(ServerLevel level, BlockPos ground) {
        Wear wear = TrmtrApi.get().queries().wearAt(level, ground.getX(), ground.getY(), ground.getZ());
        return wear == null ? -1 : wear.step();
    }
}
