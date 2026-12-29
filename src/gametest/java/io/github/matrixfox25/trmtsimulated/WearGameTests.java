package io.github.matrixfox25.trmtsimulated;

import com.trmtgtnh.api.Wear;
import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlock;
import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import milkucha.trmt.TRMTBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Drives, drags and drops real simulated objects on a 9x40 track.
 *
 * <p>The gametest server puts test structures up to 15 million blocks out, where the 32-bit positions of Sable's
 * physics engine are a whole block apart and nothing can move smoothly. So the test structure is only a
 * placeholder and every test gets its own {@link Track} near the world origin; positions are track-relative.
 */
@GameTestHolder(TrmtSimulated.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WearGameTests {

    static final int GROUND_Y = 1;
    static final int LENGTH = 40;
    static final int CENTER = 4;
    private static final int CHUNK_SETTLE_TICKS = 20;
    /** Columns under the left and right wheels. */
    static final int[] RUTS = {2, 6};
    /** Rows crossed by both axles in every pass. */
    static final int FIRST_ROW = 12, LAST_ROW = 26;

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void onePassWearsBothRuts(GameTestHelper helper) {
        Track track = new Track(helper, 0);
        Vehicle car = setUp(track, Blocks.GRASS_BLOCK);
        start(track, car, 3)
                .thenIdle(20)
                .thenExecuteFor(100, () -> car.drive(8, 31))
                .thenExecute(() -> {
                    for (int z = FIRST_ROW; z <= LAST_ROW; z++) {
                        // Two axles at one footstep (0.5 in both road mods) each, adjusted for the car's weight.
                        for (int x : RUTS) assertWear(track, x, z, car.weightFactor());
                        for (int x : new int[]{0, 1, 3, 4, 5, 7, 8}) assertWear(track, x, z, 0.0f);
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void fastVehicleLeavesNoGaps(GameTestHelper helper) {
        Track track = new Track(helper, 1);
        Vehicle car = setUp(track, Blocks.GRASS_BLOCK);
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
        Vehicle car = setUp(track, Blocks.GRASS_BLOCK);
        for (int z = 0; z < LENGTH; z++) track.setBlock(RUTS[0], GROUND_Y + 1, z, Blocks.SHORT_GRASS);
        var sequence = start(track, car, 3).thenIdle(20);
        for (int pass = 0; pass < 6; pass++) {
            boolean forward = pass % 2 == 0;
            sequence = sequence.thenExecuteFor(90, () -> car.drive(forward ? 10 : -10, forward ? 31 : 7));
        }
        sequence.thenExecute(() -> {
                    for (int z = FIRST_ROW; z <= LAST_ROW; z++) {
                        for (int x : RUTS) assertMarked(track, x, z);
                        // TRMT: Reimagined leaves plants standing until the ground under them sinks.
                        if (Roads.HAS_TRMT) track.assertBlockPresent(Blocks.AIR, RUTS[0], GROUND_Y + 1, z);
                        track.assertBlockPresent(Blocks.GRASS_BLOCK, CENTER, GROUND_Y, z);
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void parkedVehicleWearsNothing(GameTestHelper helper) {
        Track track = new Track(helper, 3);
        Vehicle car = setUp(track, Blocks.GRASS_BLOCK);
        start(track, car, 3).thenIdle(100).thenExecute(() -> {
            // Settled on its suspension, within reach of the ground but not lying on it.
            helper.assertTrue(car.y() > 2.5 && car.y() < 3.5, "vehicle is not standing: y=" + car.y());
            assertUntouched(track);
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void flyingVehicleWearsNothing(GameTestHelper helper) {
        Track track = new Track(helper, 4);
        Vehicle car = setUp(track, Blocks.GRASS_BLOCK);
        start(track, car, 5).thenExecuteFor(100, () -> car.fly(8, 31)).thenExecute(() -> {
            helper.assertTrue(car.z() > 25, "vehicle did not move: z=" + car.z());
            assertUntouched(track);
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300, batch = "side_spread")
    public static void sideSpreadWearsNeighbours(GameTestHelper helper) {
        Track track = new Track(helper, 5);
        WearConfig.SIDE_SPREAD.set(0.5);
        Vehicle car = setUp(track, Blocks.GRASS_BLOCK);
        start(track, car, 3)
                .thenIdle(20)
                .thenExecuteFor(100, () -> car.drive(8, 31))
                .thenExecute(() -> {
                    WearConfig.SIDE_SPREAD.set(0.0);
                    for (int z = FIRST_ROW; z <= LAST_ROW; z++) {
                        for (int x : RUTS) assertWear(track, x, z, car.weightFactor());
                        for (int x : new int[]{1, 3, 5, 7}) assertWear(track, x, z, 0.5f * car.weightFactor());
                        for (int x : new int[]{0, 4, 8}) assertWear(track, x, z, 0.0f);
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void loadedVehicleWearsMore(GameTestHelper helper) {
        Track track = new Track(helper, 12);
        Vehicle car = setUp(track, Blocks.GRASS_BLOCK);
        spawn(track, () -> car.spawnCar(3, 5, 2, false, Blocks.AIR))
                .thenIdle(20)
                .thenExecuteFor(100, () -> car.drive(8, 31))
                .thenExecute(() -> {
                    helper.assertTrue(car.weightFactor() > 1.1f, "car is too light: " + car.weightFactor());
                    for (int z = FIRST_ROW; z <= LAST_ROW; z++) {
                        for (int x : RUTS) assertWear(track, x, z, car.weightFactor());
                    }
                })
                .thenSucceed();
    }

    /** Each axle wears a block once for entering it and once more for the block of distance it slipped over it. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void brakedTiresWearMore(GameTestHelper helper) {
        Track track = new Track(helper, 13);
        Vehicle car = setUp(track, Blocks.GRASS_BLOCK);
        spawn(track, () -> car.spawnCar(3, 5, 0, false, Blocks.REDSTONE_BLOCK))
                .thenIdle(20)
                .thenExecuteFor(100, () -> car.drive(8, 31))
                .thenExecute(() -> assertSlipTrail(track, car, RUTS))
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void skiddingTiresWearMore(GameTestHelper helper) {
        Track track = new Track(helper, 14);
        Vehicle car = setUp(track, Blocks.GRASS_BLOCK);
        spawn(track, () -> car.spawnCar(3, 6, 0, true, Blocks.AIR))
                .thenIdle(20)
                .thenExecuteFor(100, () -> car.drive(8, 30))
                .thenExecute(() -> assertSlipTrail(track, car, CENTER - 1, CENTER + 1))
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void stuckTiresDigIn(GameTestHelper helper) {
        Track track = new Track(helper, 15);
        Vehicle car = setUp(track, Blocks.GRASS_BLOCK);
        // Boxed in, so it can go neither way.
        for (int x = 0; x < 9; x++) {
            for (int y = 2; y < 6; y++) {
                track.setBlock(x, y, 4, Blocks.OBSIDIAN);
                track.setBlock(x, y, 9, Blocks.OBSIDIAN);
            }
        }
        spawn(track, () -> car.spawnPoweredCar(3, 5, 64, false))
                .thenIdle(200)
                .thenExecute(() -> {
                    // The front left and rear right tires are driven.
                    helper.assertTrue(isWorn(track, RUTS[0], 5) && isWorn(track, RUTS[1], 8), "driven tires did not dig in");
                    for (int x : new int[]{0, 1, 3, 4, 5, 7, 8}) {
                        for (int z = 0; z < LENGTH; z++) assertPristine(track, x, z);
                    }
                    // The others are only nudged a little while the car settles.
                    helper.assertTrue(wearAt(track, RUTS[1], 5) < 0.1f && wearAt(track, RUTS[0], 8) < 0.1f, "undriven tires dug in");
                    track.assertBlockPresent(Blocks.GRASS_BLOCK, RUTS[1], GROUND_Y, 5);
                    track.assertBlockPresent(Blocks.GRASS_BLOCK, RUTS[0], GROUND_Y, 8);
                })
                .thenSucceed();
    }

    /** Drives in circles at full lock under its own power, which is not a skid. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void turningIsNotSlipping(GameTestHelper helper) {
        Track track = new Track(helper, 18);
        for (int x = -32; x < 48; x += 16) {
            for (int z = -16; z < 48; z += 16) track.level().setChunkForced(track.origin().getX() + x >> 4, z >> 4, true);
        }
        for (BlockPos pos : BlockPos.betweenClosed(-28, GROUND_Y, -10, 24, GROUND_Y, 40)) {
            track.setBlock(pos.below(), Blocks.STONE);
            track.setBlock(pos, Blocks.GRASS_BLOCK);
            Roads.clear(track.level(), track.absolutePos(pos));
        }
        Vehicle car = new Vehicle(track);
        spawn(track, () -> car.spawnPoweredCar(3, 10, 128, true))
                .thenIdle(120)
                .thenExecute(() -> {
                    int worn = 0;
                    for (BlockPos pos : BlockPos.betweenClosed(-28, GROUND_Y, -10, 24, GROUND_Y, 40)) {
                        float passes = wearAt(track, pos.getX(), pos.getZ()) / (0.5f * car.weightFactor());
                        if (passes == 0.0f || !track.getBlockState(pos).is(Blocks.GRASS_BLOCK)) continue;
                        worn++;
                        helper.assertTrue(Math.abs(passes - Math.round(passes)) < 1.0E-3, "slip at " + pos.toShortString() + ": " + passes + " passes");
                    }
                    helper.assertTrue(worn > 30, "vehicle did not drive: " + worn + " blocks worn");
                })
                .thenSucceed();
    }

    /** Presses single blocks until they stop changing and compares the stages with TRMT's documented chain. */
    @GameTest(template = "empty")
    public static void groundFollowsTrmtStages(GameTestHelper helper) {
        if (!Roads.HAS_TRMT || Roads.HAS_TRMTR) {
            helper.succeed();
            return;
        }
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
        helper.assertValueEqual(stagesOf(track, 6, Blocks.SNOW_BLOCK), List.of("snow/0"), "snow block chain");

        // A snow layer shields the ground until it is gone.
        BlockPos ground = new BlockPos(5, GROUND_Y, 5);
        track.setBlock(ground, Blocks.GRASS_BLOCK);
        track.setBlock(ground.above(), Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 3));
        for (int i = 0; i < 100 && track.getBlockState(ground.above()).is(Blocks.SNOW); i++) {
            track.assertBlockPresent(Blocks.GRASS_BLOCK, ground);
            TerrainWear.press(track.level(), track.absolutePos(ground), 1.0f);
        }
        track.assertBlockPresent(Blocks.AIR, ground.above());
        assertWear(track, 5, 5, 0.0f);
        helper.succeed();
    }

    /** TRMT: Reimagined wears more kinds of ground, never replaces it, and has its own rules for snow and cover. */
    @GameTest(template = "empty")
    public static void groundFollowsReimaginedRules(GameTestHelper helper) {
        Track track = new Track(helper, 19);
        prepareGround(track, Blocks.STONE.defaultBlockState());
        if (!Roads.HAS_TRMTR || Roads.HAS_TRMT) {
            helper.succeed();
            return;
        }
        List<Block> grounds = List.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.SAND, Blocks.GRAVEL, Blocks.STONE);
        for (int x = 0; x < grounds.size(); x++) {
            BlockPos ground = new BlockPos(x, GROUND_Y, 5);
            track.setBlock(ground, grounds.get(x));
            int steps = 0;
            while (!TerrainWear.press(track.level(), track.absolutePos(ground), 1.0f)) helper.assertTrue(++steps < 100, "no change after 100 steps");
            helper.assertTrue(Roads.trmtrWearAt(track.level(), track.absolutePos(ground)) != null, grounds.get(x) + " did not wear");
            track.assertBlockPresent(grounds.get(x), ground);
        }
        Block unworn = Blocks.IRON_BLOCK;
        BlockPos metal = new BlockPos(6, GROUND_Y, 5);
        track.setBlock(metal, unworn);
        helper.assertFalse(TerrainWear.press(track.level(), track.absolutePos(metal), 100.0f), unworn + " wore");

        // A snow layer shields the ground until it is gone.
        BlockPos ground = new BlockPos(7, GROUND_Y, 5);
        track.setBlock(ground, Blocks.GRASS_BLOCK);
        track.setBlock(ground.above(), Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 3));
        for (int i = 0; i < 1000 && track.getBlockState(ground.above()).is(Blocks.SNOW); i++) {
            TerrainWear.press(track.level(), track.absolutePos(ground), 1.0f);
            helper.assertTrue(Roads.trmtrWearAt(track.level(), track.absolutePos(ground)) == null, "ground under snow wore");
        }
        track.assertBlockPresent(Blocks.AIR, ground.above());
        helper.succeed();
    }

    /** Ruts in TRMT: Reimagined really get deeper, by up to half a block. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void sunkenRutsKeepWearing(GameTestHelper helper) {
        if (!Roads.HAS_TRMTR || Roads.HAS_TRMT) {
            helper.succeed();
            return;
        }
        Track track = new Track(helper, 21);
        Vehicle car = setUp(track, Blocks.DIRT);
        for (int x : RUTS) {
            for (int z = 0; z < LENGTH; z++) {
                BlockPos ground = track.absolutePos(new BlockPos(x, GROUND_Y, z));
                Wear wear = null;
                for (int i = 0; i < 300 && (wear == null || wear.sinkPixels() < 4); i++) {
                    TerrainWear.press(track.level(), ground, 10.0f);
                    wear = Roads.trmtrWearAt(track.level(), ground);
                }
                helper.assertTrue(wear != null && wear.sinkPixels() >= 4, "ground did not sink");
                Roads.Listener.WORN.remove(ground.asLong());
            }
        }
        start(track, car, 3)
                .thenIdle(20)
                .thenExecuteFor(100, () -> car.drive(8, 31))
                .thenExecute(() -> {
                    helper.assertTrue(track.level().getBlockState(track.absolutePos(new BlockPos(RUTS[0], GROUND_Y, 20)))
                            .getCollisionShape(track.level(), track.absolutePos(new BlockPos(RUTS[0], GROUND_Y, 20))).max(Direction.Axis.Y) < 1.0, "rut is not sunken");
                    for (int z = FIRST_ROW; z <= LAST_ROW; z++) {
                        for (int x : RUTS) assertWear(track, x, z, car.weightFactor());
                    }
                })
                .thenSucceed();
    }

    /** With both mods installed each gets every step, as it does from someone walking. */
    @GameTest(template = "empty")
    public static void bothRoadModsGetTheStep(GameTestHelper helper) {
        Track track = new Track(helper, 20);
        prepareGround(track, Blocks.GRASS_BLOCK.defaultBlockState());
        if (Roads.HAS_TRMT && Roads.HAS_TRMTR) {
            BlockPos ground = track.absolutePos(new BlockPos(CENTER, GROUND_Y, 5));
            TerrainWear.press(track.level(), ground, 1.0f);
            helper.assertValueEqual(Roads.wearAt(track.level(), ground), 0.5f, "TRMT's wear");
            helper.assertValueEqual(Roads.Listener.WORN.get(ground.asLong()), 0.5f, "TRMT: Reimagined's wear");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void hardImpactScarsTheGround(GameTestHelper helper) {
        Track track = new Track(helper, 7);
        Vehicle box = setUp(track, Blocks.GRASS_BLOCK);
        // Falls 10 blocks and lands at about 15 blocks/s.
        spawn(track, () -> box.spawnBox(3, 12, 10, 3, 3, 3))
                .thenIdle(100)
                .thenExecute(() -> {
                    for (int x = 0; x < 9; x++) {
                        for (int z = 0; z < LENGTH; z++) {
                            if (x >= 3 && x <= 5 && z >= 10 && z <= 12) assertMarked(track, x, z);
                            else assertPristine(track, x, z);
                        }
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void gentleLandingAndRestingWearNothing(GameTestHelper helper) {
        Track track = new Track(helper, 8);
        Vehicle box = setUp(track, Blocks.GRASS_BLOCK);
        spawn(track, () -> box.spawnBox(3, 3, 10, 3, 3, 3))
                .thenIdle(150)
                .thenExecute(() -> {
                    helper.assertTrue(box.y() < 3.6, "box did not land: y=" + box.y());
                    assertUntouched(track);
                })
                .thenSucceed();
    }

    // With many objects around, each gets only a random sample of its footprint worn per tick. Hence the batch.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "dragging")
    public static void draggedHullWearsItsWholeWidth(GameTestHelper helper) {
        Track track = new Track(helper, 9);
        Vehicle hull = setUp(track, Blocks.GRASS_BLOCK);
        spawn(track, () -> hull.spawnBox(1, 2, 3, 7, 1, 5))
                .thenIdle(20)
                .thenExecuteFor(150, () -> hull.drive(5, 31))
                .thenExecute(() -> assertTrail(track, 1, 2, 3, 4, 5, 6, 7))
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300, batch = "dragging")
    public static void sledWearsOnlyUnderItsRunners(GameTestHelper helper) {
        Track track = new Track(helper, 10);
        Vehicle sled = setUp(track, Blocks.GRASS_BLOCK);
        spawn(track, () -> sled.spawnSled(1, 2, 3, 7, 5))
                .thenIdle(20)
                .thenExecuteFor(150, () -> sled.drive(5, 31))
                .thenExecute(() -> assertTrail(track, 1, 7))
                .thenSucceed();
    }

    /** Together these cause more contacts than Sable passes on in a tick; none may be left out. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void manyObjectsAllLeaveMarks(GameTestHelper helper) {
        Track track = new Track(helper, 11);
        prepareGround(track, Blocks.GRASS_BLOCK.defaultBlockState());
        List<Vehicle> boxes = new ArrayList<>();
        Vehicle falling = new Vehicle(track);
        spawn(track, () -> {
                    for (int z = 0; z < 5; z++) {
                        Vehicle box = new Vehicle(track);
                        box.spawnBox(3, 2, z * 7, 3, 1, 3);
                        boxes.add(box);
                    }
                    // Lands while the others are sliding.
                    falling.spawnBox(3, 12, 36, 3, 3, 3);
                })
                .thenIdle(20)
                .thenExecuteFor(60, () -> {
                    for (int i = 0; i < boxes.size(); i++) boxes.get(i).drive(4, i * 7 + 5.5);
                })
                .thenExecute(() -> {
                    for (int i = 0; i < boxes.size(); i++) {
                        for (int x = 3; x <= 5; x++) helper.assertTrue(wearAt(track, x, i * 7 + 4) > 0.5f, "object " + i + " left no trail");
                    }
                    for (int x = 3; x <= 5; x++) assertMarked(track, x, 37);
                })
                .thenSucceed();
    }

    // -- set-up ----------------------------------------------------------------

    private static List<String> stagesOf(Track track, int x, Block start) {
        BlockPos pos = new BlockPos(x, GROUND_Y, 5);
        track.setBlock(pos, start);
        List<String> stages = new ArrayList<>();
        BlockState last = track.getBlockState(pos);
        for (int i = 0; i < 1000; i++) {
            TerrainWear.press(track.level(), track.absolutePos(pos), 1.0f);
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

    /** Lays the ground; the returned car is assembled by {@link Vehicle#spawnCar} during the sequence. */
    static Vehicle setUp(Track track, Block ground) {
        prepareGround(track, ground.defaultBlockState());
        return new Vehicle(track);
    }

    /** Sable unloads vehicles in chunks that are not ticking yet, so give the test's chunks a moment first. */
    static GameTestSequence spawn(Track track, Runnable spawn) {
        return track.helper().startSequence().thenExecuteAfter(CHUNK_SETTLE_TICKS, spawn);
    }

    private static GameTestSequence start(Track track, Vehicle car, int chassisY) {
        return spawn(track, () -> car.spawnCar(chassisY, 5));
    }

    static void prepareGround(Track track, BlockState ground) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < LENGTH; z++) {
                track.setBlock(x, GROUND_Y - 1, z, Blocks.STONE);
                track.setBlock(new BlockPos(x, GROUND_Y, z), ground);
                Roads.clear(track.level(), track.absolutePos(new BlockPos(x, GROUND_Y, z)));
                Roads.clear(track.level(), track.absolutePos(new BlockPos(x, GROUND_Y + 1, z)));
            }
        }
    }

    static float wearAt(Track track, int x, int z) {
        return Roads.wearAt(track.level(), track.absolutePos(new BlockPos(x, GROUND_Y, z)));
    }

    static void assertWear(Track track, int x, int z, float expected) {
        float wear = wearAt(track, x, z);
        track.helper().assertTrue(Math.abs(wear - expected) < 1.0E-4, "wear at " + x + "," + z + " is " + wear + ", expected " + expected);
    }

    private static void assertMarked(Track track, int x, int z) {
        track.helper().assertTrue(Roads.isMarked(track.level(), track.absolutePos(new BlockPos(x, GROUND_Y, z))), "no mark at " + x + "," + z + ": " + wearAt(track, x, z));
    }

    private static void assertPristine(Track track, int x, int z) {
        track.assertBlockPresent(Blocks.GRASS_BLOCK, x, GROUND_Y, z);
        assertWear(track, x, z, 0.0f);
    }

    /** Exactly the columns at {@code trail} are worn. */
    private static void assertTrail(Track track, int... trail) {
        for (int z = FIRST_ROW; z <= LAST_ROW; z++) {
            for (int x = 0; x < 9; x++) {
                int column = x;
                if (IntStream.of(trail).noneMatch(i -> i == column)) {
                    assertPristine(track, x, z);
                } else if (track.getBlockState(new BlockPos(x, GROUND_Y, z)).is(Blocks.GRASS_BLOCK)) {
                    track.helper().assertTrue(wearAt(track, x, z) >= 1.0f, "too little wear at " + x + "," + z + ": " + wearAt(track, x, z));
                }
            }
        }
    }

    static boolean isWorn(Track track, int x, int z) {
        return wearAt(track, x, z) > 0.0f || !track.getBlockState(new BlockPos(x, GROUND_Y, z)).is(Blocks.GRASS_BLOCK);
    }

    private static void assertSlipTrail(Track track, Vehicle car, int... trail) {
        float rolling = car.weightFactor();
        for (int z = FIRST_ROW; z <= LAST_ROW; z++) {
            for (int x : trail) {
                if (!track.getBlockState(new BlockPos(x, GROUND_Y, z)).is(Blocks.GRASS_BLOCK)) continue;
                float wear = wearAt(track, x, z);
                // The slip is worn in steps of one tick's movement, so it is not spread perfectly evenly.
                track.helper().assertTrue(wear > 1.5f * rolling && wear < 2.5f * rolling, "wear at " + x + "," + z + " is " + wear + ", rolling " + rolling);
            }
        }
    }

    private static void assertUntouched(Track track) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < LENGTH; z++) assertWear(track, x, z, 0.0f);
        }
    }

    record Track(GameTestHelper helper, ServerLevel level, BlockPos origin) {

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

    /** A simulated object, held at a steady speed by setting its velocity every tick. */
    static final class Vehicle {

        private final Track track;
        private ServerSubLevel body;
        private RigidBodyHandle handle;

        Vehicle(Track track) {
            this.track = track;
        }

        /** A solid iron box whose lowest corner is at the given position. */
        void spawnBox(int x, int y, int z, int width, int height, int length) {
            List<BlockPos> blocks = new ArrayList<>();
            for (BlockPos pos : BlockPos.betweenClosed(x, y, z, x + width - 1, y + height - 1, z + length - 1)) {
                track.setBlock(pos, Blocks.IRON_BLOCK);
                blocks.add(track.absolutePos(pos));
            }
            assemble(blocks, blocks.getFirst());
        }

        /** An iron deck on two one-block-wide runners. */
        void spawnSled(int x, int y, int z, int width, int length) {
            List<BlockPos> blocks = new ArrayList<>();
            for (BlockPos pos : BlockPos.betweenClosed(x, y, z, x + width - 1, y + 1, z + length - 1)) {
                if (pos.getY() == y && pos.getX() != x && pos.getX() != x + width - 1) continue;
                track.setBlock(pos, Blocks.IRON_BLOCK);
                blocks.add(track.absolutePos(pos));
            }
            assemble(blocks, blocks.getFirst());
        }

        /** A 3x4 iron chassis with a tire at each corner. */
        void spawnCar(int y, int z) {
            spawnCar(y, z, 0, false, Blocks.AIR);
        }

        /**
         * @param cargo    layers of iron on top of the chassis
         * @param sideways fits the wheels across the direction of travel
         * @param onMounts block on top of each wheel mount
         */
        void spawnCar(int y, int z, int cargo, boolean sideways, Block onMounts) {
            List<BlockPos> blocks = new ArrayList<>();
            for (BlockPos pos : BlockPos.betweenClosed(CENTER - 1, y, z, CENTER + 1, y + Math.max(cargo, 1), z + 3)) {
                boolean corner = pos.getX() != CENTER && (pos.getZ() == z || pos.getZ() == z + 3);
                if (pos.getY() > y) {
                    if (corner && onMounts != Blocks.AIR) track.setBlock(pos, onMounts);
                    else if (cargo > 0) track.setBlock(pos, Blocks.IRON_BLOCK);
                    else continue;
                } else if (corner) {
                    placeWheel(pos, sideways ? (pos.getZ() == z ? Direction.NORTH : Direction.SOUTH)
                            : (pos.getX() < CENTER ? Direction.WEST : Direction.EAST));
                } else {
                    track.setBlock(pos, Blocks.IRON_BLOCK);
                }
                blocks.add(track.absolutePos(pos));
            }
            assemble(blocks, track.absolutePos(new BlockPos(CENTER, y, z + 1)));
        }

        /** The same car with a creative motor on the front left and one on the rear right wheel. */
        void spawnPoweredCar(int y, int z, int speed, boolean steered) {
            List<BlockPos> blocks = new ArrayList<>();
            for (BlockPos pos : BlockPos.betweenClosed(CENTER - 1, y, z, CENTER + 1, y, z + 3)) {
                if (pos.getX() != CENTER && (pos.getZ() == z || pos.getZ() == z + 3)) {
                    placeWheel(pos, pos.getX() < CENTER ? Direction.WEST : Direction.EAST);
                } else if (pos.getX() == CENTER && (pos.getZ() == z || pos.getZ() == z + 3)) {
                    placeMotor(pos, pos.getZ() == z ? Direction.WEST : Direction.EAST, pos.getZ() == z ? speed : -speed);
                } else {
                    track.setBlock(pos, Blocks.IRON_BLOCK);
                }
                blocks.add(track.absolutePos(pos));
            }
            if (steered) {
                // Redstone signals from opposite sides turn the wheels at z + 3 the same way.
                BlockPos ahead = new BlockPos(CENTER + 1, y, z + 4);
                track.setBlock(new BlockPos(CENTER - 1, y, z + 2), Blocks.REDSTONE_BLOCK);
                track.setBlock(ahead, Blocks.REDSTONE_BLOCK);
                blocks.add(track.absolutePos(ahead));
            }
            assemble(blocks, track.absolutePos(new BlockPos(CENTER, y, z + 1)));
        }

        void placeWheel(BlockPos pos, Direction facing) {
            Block mountBlock = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("offroad", "wheel_mount"));
            ItemStack tire = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("offroad", "tire")));
            track.helper().assertTrue(!tire.isEmpty(), "offroad:tire is not registered");
            track.setBlock(pos, mountBlock.defaultBlockState().setValue(WheelMountBlock.HORIZONTAL_FACING, facing));
            ((WheelMountBlockEntity) track.level().getBlockEntity(track.absolutePos(pos))).getInventory().setItem(0, tire);
        }

        void placeMotor(BlockPos pos, Direction shaft, int speed) {
            Block motor = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", "creative_motor"));
            track.setBlock(pos, motor.defaultBlockState().setValue(BlockStateProperties.FACING, shaft));
            BlockEntity entity = track.level().getBlockEntity(track.absolutePos(pos));
            CompoundTag tag = entity.saveWithoutMetadata(track.level().registryAccess());
            tag.putInt("ScrollValue", speed);
            entity.loadWithComponents(tag, track.level().registryAccess());
        }

        /** The expected effect of the car's weight with the default settings. */
        float weightFactor() {
            return weightFactor(4);
        }

        float weightFactor(int wheels) {
            return (float) Math.clamp(Math.sqrt(body.getMassTracker().getMass() / wheels / 20.0), 0.5, 3.0);
        }

        Iterable<BlockEntitySubLevelActor> actors() {
            return body.getPlot().getBlockEntityActors();
        }

        void assemble(List<BlockPos> blocks, BlockPos anchor) {
            BlockPos min = blocks.getFirst(), max = blocks.getLast();
            body = SubLevelAssemblyHelper.assembleBlocks(track.level(), anchor, blocks,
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
