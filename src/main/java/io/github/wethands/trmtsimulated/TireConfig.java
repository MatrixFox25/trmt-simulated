package io.github.wethands.trmtsimulated;

import net.neoforged.neoforge.common.ModConfigSpec;

/** {@code config/trmt_simulated-common.toml}. Which blocks erode, and how fast, stays in TRMT's {@code trmt.json}. */
public final class TireConfig {

    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.DoubleValue EROSION_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue SIDE_SPREAD;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("tires");
        ENABLED = builder
                .comment("Whether tires on moving vehicles wear the ground.")
                .define("enabled", true);
        EROSION_MULTIPLIER = builder
                .comment("Wear per block for each tire that rolls over it, relative to one player footstep.",
                        "Multiplied with erosionMultipliers.player from TRMT's trmt.json.",
                        "Every tire counts: a car with a front and a rear axle wears each rut twice per pass.")
                .defineInRange("erosionMultiplier", 1.0, 0.0, 100.0);
        SIDE_SPREAD = builder
                .comment("Share of that wear also given to the blocks left and right of the tire.",
                        "0 leaves two separate ruts; higher values blur them into one wide path (TRMT uses 0.5 for footsteps).")
                .defineInRange("sideSpread", 0.0, 0.0, 1.0);
        builder.pop();
        SPEC = builder.build();
    }

    private TireConfig() {}
}
