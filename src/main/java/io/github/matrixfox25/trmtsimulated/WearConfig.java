package io.github.matrixfox25.trmtsimulated;

import net.neoforged.neoforge.common.ModConfigSpec;

/** {@code config/trmt_simulated-common.toml}. Which blocks erode, and how fast, is up to the installed {@link RoadMod}. */
public final class WearConfig {

    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.DoubleValue EROSION_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue SIDE_SPREAD;
    public static final ModConfigSpec.DoubleValue SLIP_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue WEIGHT_INFLUENCE;
    public static final ModConfigSpec.DoubleValue NORMAL_LOAD;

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
                        "With TRMT, erosionMultipliers.player in trmt.json scales this too. TRMT: Reimagined does not share its multipliers.player, so its default of 0.5 is used.",
                        "Every tire counts: a car with a front and a rear axle wears each rut twice per pass.")
                .defineInRange("erosionMultiplier", 1.0, 0.0, 100.0);
        SIDE_SPREAD = builder
                .comment("Share of that wear also given to the blocks left and right of the tire.",
                        "0 leaves two separate ruts; higher values blur them into one wide path (footsteps use 0.5).")
                .defineInRange("sideSpread", 0.0, 0.0, 1.0);
        SLIP_MULTIPLIER = builder
                .comment("Additional wear for each block of distance a tire slips instead of rolling, relative to erosionMultiplier.",
                        "Tires slip when they skid sideways, when they are braked, and when they are driven but the vehicle is stuck.",
                        "0 turns this off.")
                .defineInRange("slipMultiplier", 1.0, 0.0, 100.0);
        WEIGHT_INFLUENCE = builder
                .comment("How much the load on a tire matters: 0 = not at all, 0.5 = four times the load wears twice as much, 1 = in proportion.",
                        "The result is limited to between half and three times the wear at normalLoad.")
                .defineInRange("weightInfluence", 0.5, 0.0, 1.0);
        NORMAL_LOAD = builder
                .comment("Mass per tire that wears the ground at the normal rate. The load is the vehicle's mass divided by its number of tires.",
                        "In Sable most blocks have a mass of 1, wood 0.5, stone 2 and metal blocks 4.")
                .defineInRange("normalLoad", 20.0, 0.1, 100000.0);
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
