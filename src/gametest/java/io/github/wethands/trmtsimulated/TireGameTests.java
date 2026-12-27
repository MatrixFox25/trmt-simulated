package io.github.wethands.trmtsimulated;

import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlock;
import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import milkucha.trmt.TRMTBlocks;
import milkucha.trmt.erosion.ChunkErosionMap;
import milkucha.trmt.erosion.ErosionEntry;
import milkucha.trmt.erosion.ErosionMapManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Drives a real four-wheeled Offroad vehicle along z over a 9x40 track.
 *
 * <p>The gametest server puts test structures up to 15 million blocks out, where the 32-bit positions of Sable's
 * physics engine are a whole block apart and nothing can move smoothly. So the test structure is only a
 * placeholder and every test gets its own {@link Track} near the world origin; positions are track-relative.
 */
@GameTestHolder(TrmtSimulated.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TireGameTests {

    private static final int GROUND_Y = 1;
    private static final int LENGTH = 40;
    private static final int CENTER = 4;
    private static final int CHUNK_SETTLE_TICKS = 20;
    /** Columns under the left and right wheels. */
    private static final int[] RUTS = {2, 6};
    /** Rows crossed by both axles in every pass. */
    private static final int FIRST_ROW = 12, LAST_ROW = 26;

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void onePassWearsBothRuts(GameTestHelper helper) {
        Track track = new Track(helper, 0);
        Car car = setUp(track, Blocks.GRASS_BLOCK);
        start(track, car, 3)
                .thenIdle(20)
                .thenExecuteFor(100, () -> car.drive(8, 31))
                .thenExecute(() -> {
                    for (int z = FIRST_ROW; z <= LAST_ROW; z++) {
                        // Two axles at one footstep (TRMT's player multiplier, 0.5) each.
                        for (int x : RUTS) assertWear(track, x, z, 1.0f);
                        for (int x : new int[]{0, 1, 3, 4, 5, 7, 8}) assertWear(track, x, z, 0.0f);
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void fastVehicleLeavesNoGaps(GameTestHelper helper) {
        Track track = new Track(helper, 1);
        Car car = setUp(track, Blocks.GRASS_BLOCK);
        start(track, car, 3)
                .thenIdle(20)
                .thenExecuteFor(40, () -> car.drive(50, 28))
                .thenExecute(() -> {
                    for (int z = FIRST_ROW; z <= LAST_ROW; z++) {
                        for (int x : RUTS) helper.assertTrue(wearAt(track, x, z) > 0, "gap in the rut at " + x + "," + z);
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void repeatedPassesLeaveAPath(GameTestHelper helper) {
        Track track = new Track(helper, 2);
        Car car = setUp(track, Blocks.GRASS_BLOCK);
        for (int z = 0; z < LENGTH; z++) track.setBlock(RUTS[0], GROUND_Y + 1, z, Blocks.SHORT_GRASS);
        var sequence = start(track, car, 3).thenIdle(20);
        for (int pass = 0; pass < 6; pass++) {
            boolean forward = pass % 2 == 0;
            sequence = sequence.thenExecuteFor(90, () -> car.drive(forward ? 10 : -10, forward ? 31 : 7));
        }
        sequence.thenExecute(() -> {
                    for (int z = FIRST_ROW; z <= LAST_ROW; z++) {
                        for (int x : RUTS) track.assertBlockPresent(TRMTBlocks.ERODED_GRASS_BLOCK.get(), x, GROUND_Y, z);
                        track.assertBlockPresent(Blocks.AIR, RUTS[0], GROUND_Y + 1, z);
                        track.assertBlockPresent(Blocks.GRASS_BLOCK, CENTER, GROUND_Y, z);
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void parkedVehicleWearsNothing(GameTestHelper helper) {
        Track track = new Track(helper, 3);
        Car car = setUp(track, Blocks.GRASS_BLOCK);
        start(track, car, 3).thenIdle(100).thenExecute(() -> {
            // Settled on its suspension, within reach of the ground but not lying on it.
            helper.assertTrue(car.y() > 2.5 && car.y() < 3.5, "vehicle is not standing: y=" + car.y());
            assertUntouched(track);
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void flyingVehicleWearsNothing(GameTestHelper helper) {
        Track track = new Track(helper, 4);
        Car car = setUp(track, Blocks.GRASS_BLOCK);
        start(track, car, 5).thenExecuteFor(100, () -> car.fly(8, 31)).thenExecute(() -> {
            helper.assertTrue(car.z() > 25, "vehicle did not move: z=" + car.z());
            assertUntouched(track);
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300, batch = "side_spread")
    public static void sideSpreadWearsNeighbours(GameTestHelper helper) {
        Track track = new Track(helper, 5);
        TireConfig.SIDE_SPREAD.set(0.5);
        Car car = setUp(track, Blocks.GRASS_BLOCK);
        start(track, car, 3)
                .thenIdle(20)
                .thenExecuteFor(100, () -> car.drive(8, 31))
                .thenExecute(() -> {
                    TireConfig.SIDE_SPREAD.set(0.0);
                    for (int z = FIRST_ROW; z <= LAST_ROW; z++) {
                        for (int x : RUTS) assertWear(track, x, z, 1.0f);
                        for (int x : new int[]{1, 3, 5, 7}) assertWear(track, x, z, 0.5f);
                        for (int x : new int[]{0, 4, 8}) assertWear(track, x, z, 0.0f);
                    }
                })
                .thenSucceed();
    }

    /** Presses single blocks until they stop changing and compares the stages with TRMT's documented chain. */
    @GameTest(template = "empty")
    public static void groundFollowsTrmtStages(GameTestHelper helper) {
        Track track = new Track(helper, 6);
        prepareGround(track, Blocks.STONE.defaultBlockState());
        List<String> dirt = List.of("eroded_dirt/1", "eroded_dirt/2", "eroded_dirt/3", "eroded_coarse_dirt/0");
        List<String> grass = new ArrayList<>(List.of("eroded_grass_block/0", "eroded_grass_block/1", "eroded_grass_block/2",
                "eroded_grass_block/3", "eroded_grass_block/4", "eroded_dirt/0"));
        grass.addAll(dirt);
        List<String> sand = List.of("eroded_sand/0", "eroded_sand/1", "eroded_sand/2", "eroded_sand/3", "eroded_sand/4");

        helper.assertValueEqual(stagesOf(track, 1, Blocks.GRASS_BLOCK), grass, "grass chain");
        helper.assertValueEqual(stagesOf(track, 2, Blocks.DIRT), dirt, "dirt chain");
        helper.assertValueEqual(stagesOf(track, 3, Blocks.SAND), sand, "sand chain");
        helper.assertValueEqual(stagesOf(track, 4, Blocks.STONE), List.of(), "stone chain");

        // A snow layer shields the ground until it is gone.
        BlockPos ground = new BlockPos(5, GROUND_Y, 5);
        track.setBlock(ground, Blocks.GRASS_BLOCK);
        track.setBlock(ground.above(), Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 3));
        for (int i = 0; i < 100 && track.getBlockState(ground.above()).is(Blocks.SNOW); i++) {
            track.assertBlockPresent(Blocks.GRASS_BLOCK, ground);
            TerrainWear.press(track.level(), track.absolutePos(ground), 0.5f);
        }
        track.assertBlockPresent(Blocks.AIR, ground.above());
        assertWear(track, 5, 5, 0.0f);
        helper.succeed();
    }

    // -- set-up ----------------------------------------------------------------

    private static List<String> stagesOf(Track track, int x, Block start) {
        BlockPos pos = new BlockPos(x, GROUND_Y, 5);
        track.setBlock(pos, start);
        List<String> stages = new ArrayList<>();
        BlockState last = track.getBlockState(pos);
        for (int i = 0; i < 1000; i++) {
            TerrainWear.press(track.level(), track.absolutePos(pos), 0.5f);
            BlockState state = track.getBlockState(pos);
            if (state == last) continue;
            last = state;
            int stage = state.getProperties().stream().filter(p -> p.getName().equals("stage"))
                    .map(p -> (Integer) state.getValue(p)).findFirst().orElse(0);
            if (state.is(TRMTBlocks.ERODED_COARSE_DIRT.get())) stage = 0;
            stages.add(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath() + "/" + stage);
        }
        return stages;
    }

    /** Lays the ground; the returned car is assembled by {@link Car#spawn} during the sequence. */
    private static Car setUp(Track track, Block ground) {
        prepareGround(track, ground.defaultBlockState());
        return new Car(track);
    }

    /** Sable unloads vehicles in chunks that are not ticking yet, so give the test's chunks a moment first. */
    private static GameTestSequence start(Track track, Car car, int chassisY) {
        return track.helper().startSequence()
                .thenExecuteAfter(CHUNK_SETTLE_TICKS, () -> car.spawn(chassisY, 5));
    }

    private static void prepareGround(Track track, BlockState ground) {
        ErosionMapManager manager = ErosionMapManager.get(track.level());
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < LENGTH; z++) {
                track.setBlock(x, GROUND_Y - 1, z, Blocks.STONE);
                track.setBlock(new BlockPos(x, GROUND_Y, z), ground);
                manager.removeEntry(track.absolutePos(new BlockPos(x, GROUND_Y, z)));
                manager.removeEntry(track.absolutePos(new BlockPos(x, GROUND_Y + 1, z)));
            }
        }
    }

    private static float wearAt(Track track, int x, int z) {
        BlockPos pos = track.absolutePos(new BlockPos(x, GROUND_Y, z));
        ChunkErosionMap map = ErosionMapManager.get(track.level()).getChunkMap(new ChunkPos(pos));
        ErosionEntry entry = map == null ? null : map.getEntry(pos);
        return entry == null ? 0.0f : entry.getWalkedOnCount();
    }

    private static void assertWear(Track track, int x, int z, float expected) {
        float wear = wearAt(track, x, z);
        track.helper().assertTrue(Math.abs(wear - expected) < 1.0E-4, "wear at " + x + "," + z + " is " + wear + ", expected " + expected);
    }

    private static void assertUntouched(Track track) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < LENGTH; z++) assertWear(track, x, z, 0.0f);
        }
    }

    private record Track(GameTestHelper helper, ServerLevel level, BlockPos origin) {

        Track(GameTestHelper helper, int lane) {
            this(helper, helper.getLevel(), new BlockPos(lane * 48, 0, 0));
            // A margin of one chunk, as Sable needs the chunks around a vehicle too.
            for (int x = (origin.getX() >> 4) - 1; x <= (origin.getX() >> 4) + 1; x++) {
                for (int z = -1; z <= (LENGTH >> 4) + 1; z++) level.setChunkForced(x, z, true);
            }
        }

        BlockPos absolutePos(BlockPos pos) {
            return origin.offset(pos);
        }

        BlockState getBlockState(BlockPos pos) {
            return level.getBlockState(absolutePos(pos));
        }

        void setBlock(BlockPos pos, BlockState state) {
            level.setBlock(absolutePos(pos), state, Block.UPDATE_ALL);
        }

        void setBlock(BlockPos pos, Block block) {
            setBlock(pos, block.defaultBlockState());
        }

        void setBlock(int x, int y, int z, Block block) {
            setBlock(new BlockPos(x, y, z), block);
        }

        void assertBlockPresent(Block block, BlockPos pos) {
            BlockState state = getBlockState(pos);
            helper.assertTrue(state.is(block), "expected " + block + " at " + pos.toShortString() + ", got " + state);
        }

        void assertBlockPresent(Block block, int x, int y, int z) {
            assertBlockPresent(block, new BlockPos(x, y, z));
        }
    }

    /** A 3x4 iron chassis with a tire at each corner, held at a steady speed by setting its velocity every tick. */
    private static final class Car {

        private final Track track;
        private ServerSubLevel body;
        private RigidBodyHandle handle;

        Car(Track track) {
            this.track = track;
        }

        void spawn(int y, int z) {
            ServerLevel level = track.level();
            Block mountBlock = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("offroad", "wheel_mount"));
            ItemStack tire = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("offroad", "tire")));
            track.helper().assertTrue(!tire.isEmpty(), "offroad:tire is not registered");

            List<BlockPos> blocks = new ArrayList<>();
            for (int x = CENTER - 1; x <= CENTER + 1; x++) {
                for (int dz = 0; dz < 4; dz++) {
                    BlockPos pos = new BlockPos(x, y, z + dz);
                    if (x != CENTER && (dz == 0 || dz == 3)) {
                        track.setBlock(pos, mountBlock.defaultBlockState()
                                .setValue(WheelMountBlock.HORIZONTAL_FACING, x < CENTER ? Direction.WEST : Direction.EAST));
                        WheelMountBlockEntity mount = (WheelMountBlockEntity) level.getBlockEntity(track.absolutePos(pos));
                        mount.getInventory().setItem(0, tire.copy());
                    } else {
                        track.setBlock(pos, Blocks.IRON_BLOCK);
                    }
                    blocks.add(track.absolutePos(pos));
                }
            }
            BlockPos min = blocks.getFirst(), max = blocks.getLast();
            body = SubLevelAssemblyHelper.assembleBlocks(level, blocks.get(5), blocks,
                    new BoundingBox3i(min.getX(), min.getY(), min.getZ(), max.getX(), max.getY(), max.getZ()));
            handle = RigidBodyHandle.of(body);
        }

        double y() {
            track.helper().assertFalse(body.isRemoved(), "vehicle was removed");
            return body.logicalPose().position().y() - track.absolutePos(BlockPos.ZERO).getY();
        }

        double z() {
            track.helper().assertFalse(body.isRemoved(), "vehicle was removed");
            return body.logicalPose().position().z() - track.absolutePos(BlockPos.ZERO).getZ();
        }

        /** Drives along z at {@code speed} blocks/s until the vehicle's centre reaches {@code stopZ}, then holds still. */
        void drive(double speed, double stopZ) {
            steer(speed, stopZ, handle.getLinearVelocity(new Vector3d()).y);
        }

        void fly(double speed, double stopZ) {
            steer(speed, stopZ, 0.0);
        }

        private void steer(double speed, double stopZ, double velocityY) {
            boolean arrived = speed > 0 ? z() >= stopZ : z() <= stopZ;
            Vector3d target = new Vector3d(0.0, velocityY, arrived ? 0.0 : speed);
            Vector3d spin = handle.getAngularVelocity(new Vector3d());
            handle.addLinearAndAngularVelocity(target.sub(handle.getLinearVelocity(new Vector3d())), new Vector3d(0.0, -spin.y, 0.0));
        }
    }
}
