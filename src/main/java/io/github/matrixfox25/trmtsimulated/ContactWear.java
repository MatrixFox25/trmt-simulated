package io.github.matrixfox25.trmtsimulated;

import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import it.unimi.dsi.fastutil.ints.Int2DoubleMap;
import it.unimi.dsi.fastutil.ints.Int2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Wears terrain where the blocks of a simulated object hit it or scrape over it. One instance per level.
 *
 * <p>Runs on the contacts Sable reads from its physics engine once per tick for impact sounds, so nothing is
 * detected twice. They say which objects touch the terrain, at what height and how hard, but not everywhere they
 * touch it: on flat ground Sable only creates contacts along the edges of an object, and it passes on at most
 * {@value #MAX_CONTACTS} per tick and level. {@link #fillFootprint} finds the blocks in between and
 * {@link #findMissingContacts} the ones that did not fit.
 *
 * <p>All wear per tick is bounded: by those contacts, {@link #MAX_COLUMNS_PER_TICK} and {@link #MAX_CHANGES_PER_TICK}.
 */
public final class ContactWear {

    /**
     * Layout of one contact: body ids a and b, force between the bodies [N], then for a and b each the outward
     * normal and the contact point. Points are relative to the body's centre of mass, for terrain to the world.
     */
    private static final int STRIDE = 15;
    private static final int FORCE = 2, NORMAL_A = 3, NORMAL_B = 6, POINT_A = 9, POINT_B = 12;
    private static final int TERRAIN = -1;

    /** Sable's limit for the contacts it passes on. */
    private static final int MAX_CONTACTS = 100;
    /** Ground columns looked at under all objects together, and under one of them. */
    private static final int MAX_COLUMNS_PER_TICK = 512, MAX_COLUMNS_PER_OBJECT = 128;
    /** Terrain heights tracked per object; one on uneven ground beyond that relies on its contacts alone. */
    private static final int MAX_SURFACES = 4;
    /** Changing blocks is the expensive part; once this many changed in a tick, further wear in that tick is dropped. */
    private static final int MAX_CHANGES_PER_TICK = 64;

    /** Blocks/tick an object has to slide at least; less is trembling. */
    private static final double MIN_SLIDE = 0.025;
    /** Blocks/tick beyond which a movement is a teleport. */
    private static final double MAX_SLIDE = 8.0;
    /** Blocks/tick an object on level ground moves up or down at most, and its distance to the ground. */
    private static final double MAX_LEVEL_DRIFT = 0.05;
    /** Contact force per mass [m/s²] at which an object presses down with its full weight. */
    private static final double FULL_PRESSURE = 10.0;

    /** An impact wears blocks for this many ticks, so that a large object can come down and is not cut off by the limits. */
    private static final int IMPACT_TICKS = 6;
    /** The force has to be gone for this long before there can be another impact; constant pressure is none. */
    private static final int IMPACT_COOLDOWN = 10;
    /** Wear grows with impact speed up to this multiple of the wear at minimum speed. */
    private static final double MAX_IMPACT_SCALE = 5.0;
    /** Footsteps passed on in one go. TRMT moves a block by at most one stage each time, however large the step. */
    private static final double MAX_STEPS_AT_ONCE = 2.0;

    private static final double SURFACE_DEPTH = 0.25;
    private static final double BORDER = 0.1;
    private static final Vector3dc UP = new Vector3d(0.0, 1.0, 0.0);

    private static boolean active;

    private final Int2ObjectMap<TouchingObject> objects = new Int2ObjectOpenHashMap<>();
    /** Vertical movement of every object in the latest three ticks, newest first [blocks]. */
    private final Int2ObjectMap<double[]> falls = new Int2ObjectOpenHashMap<>();
    /** Blocks scraped in this tick. */
    private final LongSet scraped = new LongOpenHashSet();
    private double scrapeAmount;
    private double impactAmount;
    private int changes;

    private static final class TouchingObject {
        final ServerSubLevel body;
        long lastContact = Long.MIN_VALUE;

        // This tick
        double pressure;
        boolean sliding;
        /** Height of the surfaces the object stands on, by the y of their blocks. */
        final Int2DoubleMap surfaces = new Int2DoubleOpenHashMap();

        // Latest impact
        double impactSpeed;
        long impactStart = Long.MIN_VALUE / 2;
        long lastHardContact = Long.MIN_VALUE / 2;
        /** Blocks already worn by it. */
        final LongSet struck = new LongOpenHashSet();

        TouchingObject(ServerSubLevel body) {
            this.body = body;
        }

        void startTick(long now) {
            lastContact = now;
            pressure = 0.0;
            sliding = false;
            surfaces.clear();
        }

        void hit(long now, double speed) {
            if (now - lastHardContact > IMPACT_COOLDOWN) {
                impactStart = now;
                impactSpeed = 0.0;
                struck.clear();
            }
            impactSpeed = Math.max(impactSpeed, speed);
            lastHardContact = now;
        }

        boolean isImpact(long now) {
            return now - impactStart < IMPACT_TICKS;
        }
    }

    /** Whether Sable has delivered contacts since the game started, i.e. the hook into its physics engine works. */
    static boolean isActive() {
        return active;
    }

    /** @param bodies the objects by their id in {@code contacts} */
    public void process(ServerLevel level, Int2ObjectMap<ServerSubLevel> bodies, double[] contacts) {
        active = true;
        long now = level.getGameTime();
        objects.values().removeIf(object -> object.body.isRemoved() || now - object.lastContact > IMPACT_COOLDOWN);
        recordFalls(bodies);
        if (contacts.length == 0) return;

        scrapeAmount = WearConfig.SCRAPING_ENABLED.get() ? WearConfig.SCRAPING_MULTIPLIER.get() : 0.0;
        impactAmount = WearConfig.IMPACTS_ENABLED.get() ? WearConfig.IMPACT_MULTIPLIER.get() : 0.0;
        if (scrapeAmount <= 0.0 && impactAmount <= 0.0) return;

        measure(level, bodies, contacts, now);

        scraped.clear();
        changes = 0;
        Vector3d point = new Vector3d(), normal = new Vector3d();
        for (int i = 0; i + STRIDE <= contacts.length; i += STRIDE) {
            TouchingObject object = touchingObject(contacts, i);
            if (object == null) continue;
            boolean terrainIsA = (int) contacts[i] == TERRAIN;
            read(contacts, i + (terrainIsA ? POINT_A : POINT_B), point);
            read(contacts, i + (terrainIsA ? NORMAL_A : NORMAL_B), normal);
            BlockPos touched = touchedBlock(level, object.body, point, normal);
            if (normal.y > 0.5 && object.surfaces.size() < MAX_SURFACES) object.surfaces.put(touched.getY(), point.y);
            wear(level, object, touched, point, normal, 1.0, now);
        }
        if (contacts.length >= MAX_CONTACTS * STRIDE) findMissingContacts(bodies, now);
        fillFootprints(level, now);
    }

    /** Remembers how far each object moved up or down in this tick and the two before. */
    private void recordFalls(Int2ObjectMap<ServerSubLevel> bodies) {
        if (falls.size() > bodies.size()) falls.keySet().retainAll(bodies.keySet());
        for (Int2ObjectMap.Entry<ServerSubLevel> entry : bodies.int2ObjectEntrySet()) {
            double[] fall = falls.computeIfAbsent(entry.getIntKey(), id -> new double[3]);
            fall[2] = fall[1];
            fall[1] = fall[0];
            fall[0] = entry.getValue().logicalPose().position().y() - entry.getValue().lastPose().position().y();
        }
    }

    /**
     * A few small objects are enough to fill up Sable's list, and other contacts are then missing from it. On level
     * ground those objects can be found by their motion: they slide without moving up or down, or were falling
     * until just now. {@link #fillFootprint} finds out whether there is ground at their underside.
     */
    private void findMissingContacts(Int2ObjectMap<ServerSubLevel> bodies, long now) {
        double minSpeed = WearConfig.IMPACT_MIN_SPEED.get();
        Vector3d point = new Vector3d();
        for (Int2ObjectMap.Entry<ServerSubLevel> entry : bodies.int2ObjectEntrySet()) {
            ServerSubLevel body = entry.getValue();
            TouchingObject object = objects.get(entry.getIntKey());
            if (body.isRemoved()) continue;
            double[] fall = falls.get(entry.getIntKey());
            // Stopped or pushed back up after falling. That can take two ticks.
            double fallSpeed = -Math.min(fall[1], fall[2]) * 20.0;
            boolean landed = fall[0] > -MAX_LEVEL_DRIFT && fallSpeed >= minSpeed && fallSpeed < MAX_SLIDE * 20.0;
            if (object != null && object.lastContact == now) {
                // Its contacts are known, but the one with the force of the impact may have been left out.
                if (landed) object.hit(now, fallSpeed);
                continue;
            }
            Vector3dc position = body.logicalPose().position();
            double underside = body.boundingBox().minY() + fall[0]; // the bounding box is one tick behind
            boolean sliding = Math.abs(fall[0]) <= MAX_LEVEL_DRIFT
                    && slideDistance(body, point.set(position.x(), underside, position.z()), UP) >= MIN_SLIDE;
            if (!landed && !sliding && (object == null || !object.isImpact(now))) continue;

            if (object == null) objects.put(entry.getIntKey(), object = new TouchingObject(body));
            object.startTick(now);
            object.pressure = 1.0;
            object.sliding = sliding;
            object.surfaces.put(Mth.floor(underside - MAX_LEVEL_DRIFT), underside);
            if (landed) object.hit(now, fallSpeed);
        }
    }

    /** Works out how hard each object presses on or hits the terrain in this tick. */
    private void measure(ServerLevel level, Int2ObjectMap<ServerSubLevel> bodies, double[] contacts, long now) {
        double timeStep = 1.0 / 20.0 / SubLevelPhysicsSystem.require(level).getConfig().substepsPerTick;
        double minSpeed = WearConfig.IMPACT_MIN_SPEED.get();
        for (int i = 0; i + STRIDE <= contacts.length; i += STRIDE) {
            int id = objectId(contacts, i);
            ServerSubLevel body = id == TERRAIN ? null : bodies.get(id);
            if (body == null || body.isRemoved()) continue;
            TouchingObject object = objects.computeIfAbsent(id, key -> new TouchingObject(body));
            if (object.lastContact != now) object.startTick(now);
            double acceleration = contacts[i + FORCE] / body.getMassTracker().getMass();
            object.pressure = Math.max(object.pressure, Math.min(acceleration / FULL_PRESSURE, 1.0));
            // The speed this contact takes out of the object within one physics step.
            double speed = acceleration * timeStep;
            if (speed < minSpeed) continue;
            object.hit(now, speed);
        }
    }

    private void fillFootprints(ServerLevel level, long now) {
        int count = 0;
        for (TouchingObject object : objects.values()) {
            if (hasFootprint(object, now)) count++;
        }
        if (count == 0) return;
        int columns = Math.min(MAX_COLUMNS_PER_OBJECT, Math.max(MAX_COLUMNS_PER_TICK / count, 1));
        int left = MAX_COLUMNS_PER_TICK;
        for (TouchingObject object : objects.values()) {
            if (!hasFootprint(object, now)) continue;
            fillFootprint(level, object, columns, now);
            left -= columns;
            if (left <= 0) return;
        }
    }

    private static boolean hasFootprint(TouchingObject object, long now) {
        return object.lastContact == now && !object.surfaces.isEmpty() && (object.sliding || object.isImpact(now));
    }

    /**
     * Wears the ground below the object at the heights it is known to touch, where one of its blocks is right on
     * top. An object covering more than {@code budget} columns gets a random sample each tick with accordingly
     * more wear, which evens out while it slides.
     */
    private void fillFootprint(ServerLevel level, TouchingObject object, int budget, long now) {
        // The bounding box is one tick behind.
        BoundingBox3dc bounds = object.body.boundingBox();
        Vector3d moved = object.body.logicalPose().position().sub(object.body.lastPose().position(), new Vector3d());
        int minX = Mth.floor(bounds.minX() + moved.x), minZ = Mth.floor(bounds.minZ() + moved.z);
        int sizeX = Mth.floor(bounds.maxX() + moved.x) - minX + 1, sizeZ = Mth.floor(bounds.maxZ() + moved.z) - minZ + 1;
        long area = (long) sizeX * sizeZ;
        boolean all = area <= budget;
        int samples = all ? (int) area : budget;
        double weight = (double) area / samples;

        Vector3d point = new Vector3d();
        for (int i = 0; i < samples; i++) {
            int x = minX + (all ? i % sizeX : level.random.nextInt(sizeX));
            int z = minZ + (all ? i / sizeX : level.random.nextInt(sizeZ));
            for (Int2DoubleMap.Entry surface : object.surfaces.int2DoubleEntrySet()) {
                point.set(x + 0.5, surface.getDoubleValue(), z + 0.5);
                if (!isUnder(level, object.body.logicalPose(), point.x, point.y, point.z)) continue;
                wear(level, object, new BlockPos(x, surface.getIntKey(), z), point, UP, weight, now);
            }
        }
    }

    /** Wears the terrain block {@code touched}, touched at {@code point}, by this tick's impact or sliding. */
    private void wear(ServerLevel level, TouchingObject object, BlockPos touched, Vector3dc point, Vector3dc normal, double weight, long now) {
        if (changes >= MAX_CHANGES_PER_TICK) return;
        if (impactAmount > 0.0 && object.isImpact(now) && object.struck.add(touched.asLong())) {
            strike(level, touched, impactAmount * Math.min(object.impactSpeed / WearConfig.IMPACT_MIN_SPEED.get(), MAX_IMPACT_SCALE));
            return;
        }
        if (scrapeAmount <= 0.0 || normal.y() <= 0.5) return;
        double distance = slideDistance(object.body, point, normal);
        if (distance < MIN_SLIDE || distance > MAX_SLIDE) return;
        object.sliding = true;
        if (!scraped.add(touched.asLong())) return;
        BlockPos ground = TerrainWear.groundAt(level, touched);
        // Sliding across a whole block at full weight equals one footstep.
        double amount = scrapeAmount * Math.min(distance, 1.0) * object.pressure * weight;
        if (ground != null && TerrainWear.press(level, ground, (float) amount)) changes++;
    }

    /** A hard hit can take a block through several stages at once. */
    private void strike(ServerLevel level, BlockPos touched, double amount) {
        for (double left = amount; left > 0.0 && changes < MAX_CHANGES_PER_TICK; left -= MAX_STEPS_AT_ONCE) {
            BlockPos ground = TerrainWear.groundAt(level, touched);
            if (ground == null) return;
            if (TerrainWear.press(level, ground, (float) Math.min(left, MAX_STEPS_AT_ONCE))) changes++;
        }
    }

    /**
     * The terrain block at a contact point. Contacts lie on the object's edges, and for an object aligned with the
     * world those are exactly on the border between blocks; then it is the block on the side the object is on.
     */
    private static BlockPos touchedBlock(ServerLevel level, ServerSubLevel body, Vector3dc point, Vector3dc normal) {
        if (normal.y() > 0.5) {
            for (int side = 0; side < 4; side++) {
                double x = point.x() + ((side & 1) == 0 ? BORDER : -BORDER);
                double z = point.z() + ((side & 2) == 0 ? BORDER : -BORDER);
                // A contact from an earlier physics step of this tick may already lie behind the object.
                if (isUnder(level, body.logicalPose(), x, point.y(), z) || isUnder(level, body.lastPose(), x, point.y(), z)) {
                    return BlockPos.containing(x, point.y() - SURFACE_DEPTH, z);
                }
            }
        }
        return BlockPos.containing(
                point.x() - normal.x() * SURFACE_DEPTH,
                point.y() - normal.y() * SURFACE_DEPTH,
                point.z() - normal.z() * SURFACE_DEPTH);
    }

    /** Whether an object at {@code pose} has a block right above the given point on the terrain's surface. */
    private static boolean isUnder(ServerLevel level, Pose3dc pose, double x, double y, double z) {
        Vector3d local = pose.transformPositionInverse(new Vector3d(x, y + SURFACE_DEPTH, z));
        return !level.getBlockState(BlockPos.containing(local.x, local.y, local.z)).isAir();
    }

    /** How far the part of the body at {@code point} moved along the surface in this tick; about 0 where it rolls. */
    private static double slideDistance(ServerSubLevel body, Vector3dc point, Vector3dc normal) {
        Pose3dc now = body.logicalPose(), last = body.lastPose();
        Vector3d before = now.orientation().transformInverse(point.sub(now.position(), new Vector3d()));
        last.orientation().transform(before).add(last.position());
        Vector3d moved = point.sub(before, before);
        return moved.fma(-moved.dot(normal), normal).length();
    }

    private @Nullable TouchingObject touchingObject(double[] contacts, int i) {
        return objects.get(objectId(contacts, i));
    }

    /** Id of the object in contact {@code i} if its other side is terrain, else {@link #TERRAIN}. */
    private static int objectId(double[] contacts, int i) {
        int a = (int) contacts[i], b = (int) contacts[i + 1];
        return a == TERRAIN ? b : b == TERRAIN ? a : TERRAIN;
    }

    private static void read(double[] contacts, int i, Vector3d dest) {
        dest.set(contacts[i], contacts[i + 1], contacts[i + 2]);
    }
}
