package io.github.matrixfox25.trmtsimulated;

import dev.letitwalk.demo.StandaloneWalkers;
import dev.letitwalk.walker.WalkerAssembler;
import dev.qwxon.tracks.content.blocks.sable_track.SableTrackBlockEntity;
import dev.qwxon.tracks.mixin_interface.WheelMountOffsetAccess;
import io.github.matrixfox25.trmtsimulated.WearGameTests.Track;
import io.github.matrixfox25.trmtsimulated.WearGameTests.Vehicle;
import milkucha.trmt.erosion.ErosionMapManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import static io.github.matrixfox25.trmtsimulated.WearGameTests.*;

/**
 * The supported add-ons, with {@code -PwithAddons}. Without them these tests have nothing to do and pass.
 *
 * <p>They run in batches of their own, as all objects in a level share the 100 contacts Sable passes on per tick.
 */
@GameTestHolder(TrmtSimulated.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AddonGameTests {

    private static boolean missing(GameTestHelper helper, String mod) {
        if (ModList.get().isLoaded(mod)) return false;
        helper.succeed();
        return true;
    }

    @GameTest(template = "empty", timeoutTicks = 300, batch = "addons")
    public static void beltsWearTheGround(GameTestHelper helper) {
        if (missing(helper, "tracks")) return;
        Track track = new Track(helper, 22);
        Vehicle tank = setUp(track, Blocks.GRASS_BLOCK);
        spawn(track, () -> spawnHull(tank, track, pos -> {
            if (pos.getX() == CENTER) track.setBlock(pos, Blocks.IRON_BLOCK);
            else placeBelt(track, pos, "suspension_track");
        }))
                .thenIdle(20)
                .thenExecuteFor(100, () -> tank.drive(8, 31))
                .thenExecute(() -> assertRuts(track, 4 * 0.5f * tank.weightFactor(8), RUTS))
                .thenSucceed();
    }

    /** The belt hands the speed of its drive wheel to the wheels that are not driven themselves. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "addons")
    public static void stuckBeltsDigIn(GameTestHelper helper) {
        if (missing(helper, "tracks")) return;
        Track track = new Track(helper, 23);
        Vehicle tank = setUp(track, Blocks.GRASS_BLOCK);
        // Blocks the hull only: belts climb onto whatever is right in front of them.
        for (int y = 2; y < 6; y++) {
            track.setBlock(CENTER, y, 4, Blocks.OBSIDIAN);
            track.setBlock(CENTER, y, 9, Blocks.OBSIDIAN);
        }
        spawn(track, () -> spawnHull(tank, track, pos -> {
            if (pos.getX() != CENTER) placeBelt(track, pos, pos.getX() < CENTER && pos.getZ() == 5 ? "track_drive_wheel" : "suspension_track");
            else if (pos.getZ() == 5) tank.placeMotor(pos, Direction.WEST, 64);
            else track.setBlock(pos, Blocks.IRON_BLOCK);
        }))
                .thenIdle(150)
                .thenExecute(() -> {
                    for (int z = 5; z <= 8; z++) {
                        helper.assertTrue(isWorn(track, RUTS[0], z), "driven belt did not dig in at " + z);
                        helper.assertTrue(wearAt(track, RUTS[1], z) < 0.1f, "belt at rest dug in at " + z);
                    }
                })
                .thenSucceed();
    }

    /** Create: Tracks lets players move the wheels of ordinary mounts; here one block outwards. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "addons")
    public static void movedWheelsWearWhereTheyAre(GameTestHelper helper) {
        if (missing(helper, "tracks")) return;
        Track track = new Track(helper, 24);
        Vehicle car = setUp(track, Blocks.GRASS_BLOCK);
        spawn(track, () -> {
            car.spawnCar(3, 5);
            car.actors().forEach(actor -> {
                if (actor instanceof WheelMountOffsetAccess mount) mount.tracks$adjustLongitudinalOffset(8);
            });
        })
                .thenIdle(20)
                .thenExecuteFor(100, () -> car.drive(8, 31))
                .thenExecute(() -> assertRuts(track, 2 * 0.5f * car.weightFactor(4), 1, 7))
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300, batch = "addons")
    public static void placedTiresWearTheGround(GameTestHelper helper) {
        if (missing(helper, "create_lnl")) return;
        Track track = new Track(helper, 25);
        Vehicle car = setUp(track, Blocks.GRASS_BLOCK);
        BlockState wheel = block("create_lnl:wheel").setValue(BlockStateProperties.AXIS, Direction.Axis.X);
        spawn(track, () -> spawnHull(car, track, pos -> track.setBlock(pos,
                pos.getX() != CENTER && (pos.getZ() == 5 || pos.getZ() == 8) ? wheel : Blocks.IRON_BLOCK.defaultBlockState())))
                .thenIdle(20)
                .thenExecuteFor(100, () -> car.drive(8, 31))
                .thenExecute(() -> assertRuts(track, 2 * 0.5f * car.weightFactor(4), CENTER - 1, CENTER + 1))
                .thenSucceed();
    }

    /** Feet are physical objects, so {@link ContactWear} already takes care of them. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "walkers")
    public static void walkersLeaveFootprints(GameTestHelper helper) {
        if (missing(helper, "let_it_walk")) return;
        Track track = new Track(helper, 28);
        spawnWalker(track, true).thenIdle(280).thenExecute(() -> {
            // The outer legs are 6 blocks from the middle; the rows they start on do not count.
            int left = 0, right = 0;
            for (int z = 6; z <= 24; z++) {
                boolean leftRow = false, rightRow = false;
                for (int x = CENTER - 9; x <= CENTER + 9; x++) {
                    if (!isWorn(track, x, z)) continue;
                    helper.assertTrue(Math.abs(x - CENTER) >= 3, "wear under the hull at " + x + "," + z);
                    if (x < CENTER) leftRow = true;
                    else rightRow = true;
                }
                if (leftRow) left++;
                if (rightRow) right++;
            }
            helper.assertTrue(left >= 6 && right >= 6, "too few footprints: " + left + " left, " + right + " right");
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 500, batch = "walkers")
    public static void standingWalkerDoesNotDigIn(GameTestHelper helper) {
        if (missing(helper, "let_it_walk")) return;
        Track track = new Track(helper, 31);
        float[] settled = new float[1];
        spawnWalker(track, false)
                .thenIdle(120)
                .thenExecute(() -> settled[0] = totalWear(track))
                .thenIdle(200)
                .thenExecute(() -> {
                    float added = totalWear(track) - settled[0];
                    helper.assertTrue(Math.abs(added) < 0.5f, "standing for 10 seconds caused wear: " + added);
                })
                .thenSucceed();
    }

    // -- set-up ----------------------------------------------------------------

    /** Let it Walk!'s own six-legged demo walker on a meadow; with {@code walking} it heads along the track. */
    private static GameTestSequence spawnWalker(Track track, boolean walking) {
        for (int x = -32; x < 48; x += 16) {
            for (int z = -32; z < 96; z += 16) track.level().setChunkForced(track.origin().getX() + x >> 4, z >> 4, true);
        }
        ErosionMapManager manager = ErosionMapManager.get(track.level());
        for (BlockPos pos : BlockPos.betweenClosed(-14, GROUND_Y, -14, 22, GROUND_Y, 60)) {
            track.setBlock(pos.below(), Blocks.STONE);
            track.setBlock(pos, Blocks.GRASS_BLOCK);
            manager.removeEntry(track.absolutePos(pos));
        }
        return spawn(track, () -> WalkerAssembler.assemble(track.level(), StandaloneWalkers.placeSpider(track.level(),
                track.absolutePos(new BlockPos(CENTER, GROUND_Y + 1, 0)), Direction.SOUTH, walking)));
    }

    private static float totalWear(Track track) {
        float total = 0.0f;
        for (int x = -14; x <= 22; x++) {
            for (int z = -14; z <= 60; z++) total += track.getBlockState(new BlockPos(x, GROUND_Y, z)).is(Blocks.GRASS_BLOCK) ? wearAt(track, x, z) : 100.0f;
        }
        return total;
    }

    /** A wheel inside a belt of Create: Tracks; the item in the mount decides which one. */
    private static void placeBelt(Track track, BlockPos pos, String part) {
        track.setBlock(pos, block("tracks:track_mount").setValue(BlockStateProperties.HORIZONTAL_FACING, pos.getX() < CENTER ? Direction.WEST : Direction.EAST));
        ((SableTrackBlockEntity) track.level().getBlockEntity(track.absolutePos(pos)))
                .setHeldItem(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("tracks", part))));
    }

    private static BlockState block(String id) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id)).orElseThrow().defaultBlockState();
    }

    /** One layer of 3x4 blocks. */
    private static void spawnHull(Vehicle vehicle, Track track, Consumer<BlockPos> place) {
        List<BlockPos> blocks = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(CENTER - 1, 3, 5, CENTER + 1, 3, 8)) {
            place.accept(pos);
            blocks.add(track.absolutePos(pos));
        }
        vehicle.assemble(blocks, track.absolutePos(new BlockPos(CENTER, 3, 6)));
    }

    /** Exactly the given columns are worn, by exactly this much unless the grass already gave way. */
    private static void assertRuts(Track track, float expected, int... ruts) {
        for (int z = FIRST_ROW; z <= LAST_ROW; z++) {
            for (int x = 0; x < 9; x++) {
                int column = x;
                if (IntStream.of(ruts).noneMatch(rut -> rut == column)) assertWear(track, x, z, 0.0f);
                else if (track.getBlockState(new BlockPos(x, GROUND_Y, z)).is(Blocks.GRASS_BLOCK)) assertWear(track, x, z, expected);
            }
        }
    }
}
