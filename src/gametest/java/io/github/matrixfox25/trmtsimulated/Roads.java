package io.github.matrixfox25.trmtsimulated;

import com.trmtgtnh.api.Registrar;
import com.trmtgtnh.api.TrmtrApi;
import com.trmtgtnh.api.TrmtrPlugin;
import com.trmtgtnh.api.Wear;
import com.trmtgtnh.api.WearContext;
import com.trmtgtnh.api.WearListener;
import it.unimi.dsi.fastutil.longs.Long2FloatMap;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import milkucha.trmt.TRMTBlocks;
import milkucha.trmt.erosion.ChunkErosionMap;
import milkucha.trmt.erosion.ErosionEntry;
import milkucha.trmt.erosion.ErosionMapManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

/** What the installed {@link RoadMod} knows about a block. With both installed, this is about TRMT. */
public final class Roads {

    static final boolean HAS_TRMT = ModList.get().isLoaded(TerrainWear.TRMT);
    static final boolean HAS_TRMTR = ModList.get().isLoaded(TerrainWear.TRMTR);

    private Roads() {}

    /** Wear on the block since {@link #clear}; TRMT starts over when the block reaches its next stage. */
    static float wearAt(ServerLevel level, BlockPos pos) {
        if (!HAS_TRMT) return Listener.WORN.get(pos.asLong());
        ChunkErosionMap map = ErosionMapManager.get(level).getChunkMap(new ChunkPos(pos));
        ErosionEntry entry = map == null ? null : map.getEntry(pos);
        return entry == null ? 0.0f : entry.getWalkedOnCount();
    }

    /** Whether grass at {@code pos} has taken enough for TRMT to show it; TRMT: Reimagined needs several times as much. */
    static boolean isMarked(ServerLevel level, BlockPos pos) {
        return HAS_TRMT ? level.getBlockState(pos).is(TRMTBlocks.ERODED_GRASS_BLOCK.get()) : wearAt(level, pos) >= 2.0f;
    }

    static @Nullable Wear trmtrWearAt(ServerLevel level, BlockPos pos) {
        return TrmtrApi.get().queries().wearAt(level, pos.getX(), pos.getY(), pos.getZ());
    }

    static void clear(ServerLevel level, BlockPos pos) {
        if (HAS_TRMT) ErosionMapManager.get(level).removeEntry(pos);
        if (HAS_TRMTR) {
            TrmtrApi.get().actions().forget(level, pos.getX(), pos.getY(), pos.getZ());
            Listener.WORN.remove(pos.asLong());
        }
    }

    /** Named in {@code assets/trmt_simulated/trmtr/plugin.json}; adds up all wear this mod causes. */
    public static final class Listener implements TrmtrPlugin, WearListener {

        static final Long2FloatMap WORN = new Long2FloatOpenHashMap();

        @Override
        public void register(Registrar registrar) {
            registrar.wearListener(this);
        }

        @Override
        public float beforeWear(WearContext context, float amount) {
            if (context.cause() == WearContext.Cause.API) WORN.mergeFloat(BlockPos.asLong(context.x(), context.y(), context.z()), amount, Float::sum);
            return amount;
        }
    }
}
