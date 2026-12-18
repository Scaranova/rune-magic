package com.runemagic.client.cinematic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The directing styles of the spell cinematics. A style is a fixed number of shots with their own lengths,
 * camera moves, easings and ending; {@link StyleRunner} plays one, cutting on the spell's real beats. Which styles suit a
 * spell is written here, and each cast picks one at random, never the same style or ending twice in a row. No Minecraft
 * types, so it is unit-tested.
 */
public record CameraStyle(String id, List<Shot> shots, Ending ending, int ticks, boolean calm) {

    /** Longest cinematic from the release; the server's PvP stop covers 140. */
    public static final int MAX_TICKS = 130;

    /** What the camera does during a shot. */
    public enum Move {
        /** One unbroken path: from the caster's shoulder, round the subject and up. */
        JOURNEY,
        /** Up and back over the caster's shoulder. */
        CRANE,
        /** Round the subject. */
        ORBIT,
        /** Descending turn around the subject. */
        SPIRAL,
        /** The camera stands still far off while the spell plays out. */
        LOCKED_WIDE,
        /** Close to the ground, looking up. */
        LOW_UP,
        /** Straight down. */
        TOP_DOWN,
        /** Handheld behind the shell or drone, or down the spell's flight. */
        CHASE,
        /** From beyond the target, looking back at the caster. */
        LOOK_BACK,
        /** The lens snaps in on the subject. */
        CRASH_ZOOM,
        /** The camera recedes while the lens narrows. */
        DOLLY_ZOOM,
        /** Travel along the flight line, side on. */
        TRACK
    }

    /** How a shot's movement is timed. */
    public enum Ease {
        LINEAR, SMOOTH, EASE_IN, OVERSHOOT, HARD_STOP
    }

    /** The beat a shot is cut to: none, the spell's first, second or latest. */
    public enum On {
        NONE, FIRST, SECOND, LAST
    }

    /** What the world does on the shot's beat. */
    public enum Mark {
        NONE, SLOW, FREEZE
    }

    /**
     * How the camera gives the view back.
     *
     * @see StyleRunner#frame
     */
    public enum Ending {
        HARD_CUT(1), FLY_IN(14), WHIP_BACK(5), FADE(12), PULL_SNAP(12), MATCH_WAND(14);

        public final int ticks;

        Ending(int ticks) {
            this.ticks = ticks;
        }
    }

    /**
     * @param ticks length when no beat moves its cuts
     * @param whip  the camera whips into this shot from the one before instead of cutting
     */
    public record Shot(Move move, Ease ease, int ticks, On on, Mark mark, boolean whip) {
    }

    private static Shot shot(Move move, Ease ease, int ticks, On on) {
        return new Shot(move, ease, ticks, on, Mark.NONE, false);
    }

    private static Shot shot(Move move, Ease ease, int ticks, On on, Mark mark) {
        return new Shot(move, ease, ticks, on, mark, false);
    }

    private static Shot whip(Move move, Ease ease, int ticks, On on) {
        return new Shot(move, ease, ticks, on, Mark.NONE, true);
    }

    private static CameraStyle style(String id, Ending ending, boolean calm, Shot... shots) {
        int ticks = ending.ticks;
        for (Shot s : shots) ticks += s.ticks();
        return new CameraStyle(id, List.of(shots), ending, ticks, calm);
    }

    /** One long take. */
    public static final CameraStyle LONG_TAKE = style("long_take", Ending.FLY_IN, true,
            shot(Move.JOURNEY, Ease.SMOOTH, 86, On.NONE));
    /** A slow build, then a snap to the blow. */
    public static final CameraStyle SLOW_SNAP = style("slow_snap", Ending.HARD_CUT, false,
            shot(Move.CRANE, Ease.EASE_IN, 40, On.NONE),
            shot(Move.CRASH_ZOOM, Ease.HARD_STOP, 29, On.FIRST, Mark.SLOW));
    /** Six staccato cuts on the beats. */
    public static final CameraStyle BEAT_CUTS = style("beat_cuts", Ending.WHIP_BACK, false,
            shot(Move.LOCKED_WIDE, Ease.LINEAR, 14, On.NONE),
            shot(Move.LOW_UP, Ease.HARD_STOP, 13, On.FIRST),
            shot(Move.TOP_DOWN, Ease.LINEAR, 12, On.NONE),
            shot(Move.LOOK_BACK, Ease.HARD_STOP, 12, On.SECOND),
            shot(Move.CRASH_ZOOM, Ease.OVERSHOOT, 12, On.NONE),
            shot(Move.TRACK, Ease.LINEAR, 14, On.LAST));
    /** A continuous sweep that ends far out and snaps home. */
    public static final CameraStyle SWEEP = style("sweep", Ending.PULL_SNAP, true,
            shot(Move.CRANE, Ease.SMOOTH, 30, On.NONE),
            shot(Move.ORBIT, Ease.LINEAR, 42, On.FIRST, Mark.SLOW),
            shot(Move.LOCKED_WIDE, Ease.SMOOTH, 28, On.LAST));
    /** The world freezes on the blow, then the camera whips. */
    public static final CameraStyle FREEZE_WHIP = style("freeze_whip", Ending.MATCH_WAND, false,
            shot(Move.LOW_UP, Ease.SMOOTH, 16, On.NONE),
            shot(Move.TRACK, Ease.HARD_STOP, 12, On.FIRST, Mark.FREEZE),
            whip(Move.LOOK_BACK, Ease.OVERSHOOT, 12, On.SECOND),
            whip(Move.CRASH_ZOOM, Ease.HARD_STOP, 10, On.LAST));
    /** Handheld after the projectile. */
    public static final CameraStyle CHASE = style("chase", Ending.FADE, false,
            shot(Move.CHASE, Ease.EASE_IN, 30, On.NONE),
            shot(Move.LOW_UP, Ease.HARD_STOP, 18, On.FIRST, Mark.SLOW),
            shot(Move.TRACK, Ease.LINEAR, 16, On.LAST));
    /** One locked shot from the ground up. */
    public static final CameraStyle MONUMENT = style("monument", Ending.FADE, true,
            shot(Move.LOW_UP, Ease.LINEAR, 44, On.NONE));
    /** The spell judged from every side. */
    public static final CameraStyle TRIBUNAL = style("tribunal", Ending.MATCH_WAND, false,
            shot(Move.TOP_DOWN, Ease.SMOOTH, 18, On.NONE),
            shot(Move.LOOK_BACK, Ease.SMOOTH, 18, On.FIRST),
            shot(Move.SPIRAL, Ease.LINEAR, 20, On.NONE, Mark.SLOW),
            shot(Move.LOW_UP, Ease.OVERSHOOT, 12, On.SECOND),
            shot(Move.LOCKED_WIDE, Ease.LINEAR, 12, On.LAST));
    /** Dolly-zoom and a falling spiral. */
    public static final CameraStyle VERTIGO = style("vertigo", Ending.HARD_CUT, false,
            shot(Move.DOLLY_ZOOM, Ease.EASE_IN, 26, On.NONE),
            shot(Move.SPIRAL, Ease.SMOOTH, 36, On.FIRST, Mark.FREEZE),
            shot(Move.CRANE, Ease.LINEAR, 25, On.LAST));

    public static final List<CameraStyle> ALL = List.of(LONG_TAKE, SLOW_SNAP, BEAT_CUTS, SWEEP, FREEZE_WHIP, CHASE,
            MONUMENT, TRIBUNAL, VERTIGO);

    private static final List<CameraStyle> CALM = ALL.stream().filter(CameraStyle::calm).toList();

    // which styles suit which kind of spell: CHASE only where something flies
    private static final List<CameraStyle> FLYING = List.of(CHASE, BEAT_CUTS, TRIBUNAL, SWEEP, SLOW_SNAP);
    private static final List<CameraStyle> TOWERING = List.of(MONUMENT, VERTIGO, SLOW_SNAP, LONG_TAKE, FREEZE_WHIP);
    private static final List<CameraStyle> SWEEPING = List.of(SWEEP, BEAT_CUTS, FREEZE_WHIP, TRIBUNAL, LONG_TAKE);
    private static final List<CameraStyle> CENTRED = List.of(LONG_TAKE, MONUMENT, TRIBUNAL, SWEEP, VERTIGO);
    /** A massive spell the player built: no set piece of its own. */
    private static final List<CameraStyle> FAMILY = List.of(LONG_TAKE, SLOW_SNAP, SWEEP, FREEZE_WHIP, BEAT_CUTS, MONUMENT);

    /** The styles of each massive template. */
    public static final Map<String, List<CameraStyle>> SUITS = Map.ofEntries(
            Map.entry("siege_barrage", FLYING), Map.entry("artillery_strike", FLYING), Map.entry("whiteout", FLYING),
            Map.entry("collapse_shell", FLYING), Map.entry("hunter_killer", FLYING), Map.entry("dive_bomber", FLYING),
            Map.entry("worldbreaker", TOWERING), Map.entry("sunfall", TOWERING), Map.entry("cathedral", TOWERING),
            Map.entry("event_horizon", TOWERING), Map.entry("gravewell", TOWERING), Map.entry("black_sun", TOWERING), Map.entry("colossal_lance", TOWERING),
            Map.entry("dragons_exhale", SWEEPING), Map.entry("rolling_thunder", SWEEPING),
            Map.entry("thunder_rampart", SWEEPING), Map.entry("leviathans_breath", SWEEPING),
            Map.entry("titans_court", SWEEPING), Map.entry("thunderhead", SWEEPING), Map.entry("crimson_harvest", SWEEPING),
            Map.entry("amber_prison", CENTRED), Map.entry("great_communion", CENTRED), Map.entry("bulwark_hymn", CENTRED),
            Map.entry("mercy_and_malice", CENTRED), Map.entry("winter_citadel", CENTRED), Map.entry("kiln_heart", CENTRED),
            Map.entry("storm_riposte", CENTRED), Map.entry("dynamo_storm", CENTRED), Map.entry("headsman", CENTRED));

    /** The styles a cast of this set piece (null or unknown: a player's own spell) may be shot in. */
    public static List<CameraStyle> of(String setPiece, boolean calm) {
        return calm ? CALM : SUITS.getOrDefault(setPiece == null ? "" : setPiece, FAMILY);
    }

    /** One of the spell's styles at random, never {@code last} again, nor its ending. */
    public static CameraStyle pick(String setPiece, boolean calm, CameraStyle last, Random random) {
        List<CameraStyle> from = new ArrayList<>(of(setPiece, calm));
        if (last != null) from.removeIf(s -> s == last || s.ending == last.ending);
        return from.get(random.nextInt(from.size()));
    }
}
