package com.runemagic.client;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Client settings (config/runemagic-client.toml); docs/VFX.md sections 10 and 12. */
public final class ClientConfig {

    public enum VfxQuality {
        /** Everything. */
        FULL,
        /** Half the particles, no after-layers (smoke, steam, dust). */
        REDUCED,
        /** Gameplay tells only: rings, arcs, crusts, cogs, plates, marks. */
        MINIMAL
    }

    /** The camera of a massive spell (docs/VFX-PASS2.md section 8). */
    public enum CinematicIntensity {
        /** Whip pans, slow beats, rides and rolls. */
        FULL,
        /** The same framing with gentle moves only. */
        CALM,
        OFF
    }

    /** Post-processing over the world (docs/VFX-PASS2.md section 9). */
    public enum ScreenFilters {
        OFF,
        /** Colour and overlays only, faint: nothing bends, glows or smears. */
        SUBTLE,
        FULL
    }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue SPELL_CINEMATICS;
    public static final ModConfigSpec.EnumValue<CinematicIntensity> CINEMATIC_INTENSITY;
    public static final ModConfigSpec.EnumValue<ScreenFilters> SCREEN_FILTERS;
    public static final ModConfigSpec.BooleanValue REDUCE_FLASHING;
    public static final ModConfigSpec.EnumValue<VfxQuality> VFX_QUALITY;
    public static final ModConfigSpec.IntValue SCREEN_SHAKE;
    public static final ModConfigSpec.BooleanValue FLASHES;
    public static final ModConfigSpec.BooleanValue CAST_GLYPHS;
    public static final ModConfigSpec.DoubleValue OTHERS_MULTIPLIER;
    public static final ModConfigSpec.IntValue PARTICLE_CAP;
    public static final ModConfigSpec.BooleanValue TRANSLUCENT_ONLY;
    public static final ModConfigSpec.BooleanValue SPECTACLE_SKY;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        SPELL_CINEMATICS = b.comment("Play a short camera move when you cast a massive spell with a brass-class wand. Skip it with Esc or a movement key.")
                .define("spellCinematics", true);
        CINEMATIC_INTENSITY = b.comment("How lively that camera is: FULL, CALM (no whip pans, rolls, slow motion or rides), or OFF.")
                .defineEnum("cinematicIntensity", CinematicIntensity.FULL);
        b.push("effects");
        VFX_QUALITY = b.comment("Spell effects: FULL, REDUCED (half the particles, no smoke or steam), or MINIMAL (only what",
                        "you need to play: rings, arcs, crusts, silence cogs, shield plates, reaction marks).")
                .defineEnum("vfxQuality", VfxQuality.FULL);
        SCREEN_SHAKE = b.comment("Camera shake, in percent: the tremble of a charge, the kick of a release, the rumble of a hit.",
                        "Only the view moves, never your aim. A spell that hits or heals you shakes your view, a hostile one too;",
                        "0 turns it all off.")
                .defineInRange("screenShake", 60, 0, 100);
        SCREEN_FILTERS = b.comment("Screen effects of big spells: OFF, SUBTLE (faint colours and overlays, nothing bends or glows), or FULL.",
                        "Vanilla's Distortion Effects and Hide Lightning Flashes are honoured too. Most are off with a shader pack.")
                .defineEnum("screenFilters", ScreenFilters.FULL);
        REDUCE_FLASHING = b.comment("Replace strobing and inverted frames by one soft frame, and never change the whole screen's",
                        "brightness twice within half a second.")
                .define("reduceFlashing", true);
        FLASHES = b.comment("Short light flashes of massive spells (at most one every half second).")
                .define("flashes", true);
        SPECTACLE_SKY = b.comment("Darken the sky round the caster of the biggest spells. Never for the players they could harm.")
                .define("spectacleSky", true);
        CAST_GLYPHS = b.comment("Draw the turning gear circle at the wand when a spell is cast.")
                .define("castGlyphs", true);
        OTHERS_MULTIPLIER = b.comment("Particle multiplier for other players' spells.")
                .defineInRange("othersMultiplier", 0.6, 0.0, 1.0);
        PARTICLE_CAP = b.comment("Most spell particles alive at once; new ones are dropped above it.")
                .defineInRange("particleCap", 3000, 0, 20000);
        TRANSLUCENT_ONLY = b.comment("Draw glow layers as plain translucent sprites instead of additive light. Turned on",
                        "automatically while a shader pack is active.")
                .define("translucentOnly", false);
        b.pop();
        SPEC = b.build();
    }

    private ClientConfig() {
    }
}
