package io.github.matrixfox25.trmtsimulated;

import net.neoforged.neoforge.common.ModConfigSpec;

/** {@code config/trmt_simulated-common.toml}. Which blocks erode, and how fast, stays in TRMT's {@code trmt.json}. */
public final class WearConfig {

    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.DoubleValue EROSION_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue SIDE_SPREAD;

    public static final ModConfigSpec.BooleanValue SCRAPING_ENABLED;
    public static final ModConfigSpec.DoubleValue SCRAPING_MULTIPLIER;

    public static final ModConfigSpec.BooleanValue IMPACTS_ENABLED;
    public static final ModConfigSpec.DoubleValue IMPACT_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue IMPACT_MIN_SPEED;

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

        builder.push("scraping");
        SCRAPING_ENABLED = builder
                .comment("Whether simulated objects wear the ground they slide over, such as a dragged hull.")
                .define("enabled", true);
        SCRAPING_MULTIPLIER = builder
                .comment("Wear for each block of distance slid over a ground block, relative to one player footstep.",
                        "Objects that press down with less than their full weight wear it less.")
                .defineInRange("erosionMultiplier", 1.0, 0.0, 100.0);
        builder.pop();

        builder.push("impacts");
        IMPACTS_ENABLED = builder
                .comment("Whether simulated objects wear the ground where they hit it hard.")
                .define("enabled", true);
        IMPACT_MULTIPLIER = builder
                .comment("Wear on each block hit at minSpeed, relative to one player footstep. Faster hits wear up to five times as much.")
                .defineInRange("erosionMultiplier", 4.0, 0.0, 100.0);
        IMPACT_MIN_SPEED = builder
                .comment("Slowest impact that wears the ground, in blocks per second.")
                .defineInRange("minSpeed", 6.0, 0.5, 100.0);
        builder.pop();
        SPEC = builder.build();
    }

    private WearConfig() {}
}
