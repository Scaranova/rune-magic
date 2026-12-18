package com.runemagic;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server settings (world/serverconfig/runemagic-server.toml). */
public final class Config {

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue MAX_DAMAGE_PER_CAST;
    public static final ModConfigSpec.DoubleValue PVP_DAMAGE_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue PVP_DAMAGE_CAP;
    public static final ModConfigSpec.IntValue CAST_COOLDOWN_TICKS;
    public static final ModConfigSpec.IntValue ROOT_WINDOW_SECONDS;
    public static final ModConfigSpec.BooleanValue CINEMATICS_WHILE_PVP_TAGGED;
    public static final ModConfigSpec.IntValue CINEMATIC_PVP_TAG_SECONDS;
    public static final ModConfigSpec.IntValue DEPLOYER_COOLDOWN_TICKS;
    public static final ModConfigSpec.BooleanValue DEPLOYER_TARGETS_PLAYERS;
    public static final ModConfigSpec.DoubleValue TRAP_VISIBLE_RANGE;
    public static final ModConfigSpec.BooleanValue UPLIFT_PLAYER_HEIGHT_CAP;
    public static final ModConfigSpec.BooleanValue DISPLACEMENT_FALL_UNDER_CAPS;

    /** How far from a spell others feel it on screen, per size: small, medium, massive, set piece. */
    public static final ModConfigSpec.DoubleValue[] EFFECT_REACH;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        MAX_DAMAGE_PER_CAST = b.comment("Server-wide ceiling on what one cast deals to one target (HP). Each wand has its own, lower cap (damage_cap).")
                .defineInRange("maxDamagePerCast", 1000.0, 0.0, 1000.0);
        PVP_DAMAGE_MULTIPLIER = b.comment("Multiplier on spell damage when a player hits a player. 0 disables spell damage in PvP.")
                .defineInRange("pvpDamageMultiplier", 0.6, 0.0, 10.0);
        PVP_DAMAGE_CAP = b.comment("Most damage one cast deals to one player (HP), after the PvP multiplier.")
                .defineInRange("pvpDamageCap", 12.0, 0.0, 1000.0);
        CAST_COOLDOWN_TICKS = b.comment("Wand cooldown after a cast, in ticks.")
                .defineInRange("castCooldownTicks", 10, 0, 1200);
        ROOT_WINDOW_SECONDS = b.comment("Diminishing roots: within this many seconds of a root, the next lasts half and the one after is cancelled.")
                .defineInRange("rootWindowSeconds", 10, 0, 600);
        CINEMATICS_WHILE_PVP_TAGGED = b.comment("Allow spell cinematics for a caster who recently dealt damage to or took damage from another player.")
                .define("cinematicsWhilePvpTagged", false);
        CINEMATIC_PVP_TAG_SECONDS = b.comment("How long damage dealt to or taken from another player keeps a caster PvP-tagged, in seconds.")
                .defineInRange("cinematicPvpTagSeconds", 10, 0, 600);
        DEPLOYER_COOLDOWN_TICKS = b.comment("Least ticks between two casts of the same Deployer (Create), whatever its speed.")
                .defineInRange("deployerCooldownTicks", 20, 1, 1200);
        DEPLOYER_TARGETS_PLAYERS = b.comment("Whether spells cast by Deployers can hit players. Off by default: no unattended PvP turrets.")
                .define("deployerTargetsPlayers", false);
        TRAP_VISIBLE_RANGE = b.comment("Players the trap's owner could harm see a live trap only within this many blocks, and only as a faint ring. The owner and allies see the full glyph.")
                .defineInRange("trapVisibleRange", 8.0, 0.0, 96.0);
        UPLIFT_PLAYER_HEIGHT_CAP = b.comment("Cap how high Uplift launches a player (the fall is then at most 4 blocks). Off by default: players are launched like mobs and face the whole fall.")
                .define("upliftPlayerHeightCap", false);
        DISPLACEMENT_FALL_UNDER_CAPS = b.comment("Charge the fall after a spell displacement to the cast's damage ledger (wand cap, PvP multiplier, PvP cap) instead of vanilla fall damage. Off by default.")
                .define("displacementFallUnderCaps", false);
        EFFECT_REACH = new ModConfigSpec.DoubleValue[]{
                reach(b, "effectReachSmall", 8), reach(b, "effectReachMedium", 16),
                reach(b, "effectReachMassive", 32), reach(b, "effectReachSetPiece", 48)};
        SPEC = b.build();
    }

    private static ModConfigSpec.DoubleValue reach(ModConfigSpec.Builder b, String name, double blocks) {
        return b.comment("Players a spell of this size does not hit still see its screen filters and camera shake within this many blocks, weaker with distance. Players it hits, launches or heals get them in full at any distance.")
                .defineInRange(name, blocks, 0.0, 96.0);
    }

    private Config() {
    }
}
