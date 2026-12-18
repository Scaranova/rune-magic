package com.runemagic.client.post;

import com.runemagic.client.post.ScreenFx.Filter;

/**
 * The numbers of the screen filters (docs/VFX-PASS2.md section 9): how strong each is per size of spell, what the
 * settings change, how each fades over its life, and the gap between bright frames. No Minecraft types, so it is
 * unit-tested.
 */
final class FilterTable {

    /** {@code subtle} keeps the colour filters and the overlays at this share. */
    static final float SUBTLE = 0.4f;
    /** No full-screen brightness change repeats within this many ticks (with {@code reduceFlashing}, twice a second). */
    static final int FLASH_GAP = 10;
    /** A player the caster can harm: every filter ends within this many ticks of the first one... */
    static final int HOSTILE_TICKS = 10;
    /** ...and none starts again until this long after it, so the player can fight back. */
    static final int HOSTILE_GAP = 40;

    private FilterTable() {
    }

    /** Percent of full strength for a small, medium and massive spell and a set piece. */
    private static int[] row(Filter f) {
        return switch (f) {
            case HIT_FLASH -> new int[]{100, 0, 0, 0};
            case BLOOM -> new int[]{0, 30, 60, 100};
            case RIPPLE, GRADE -> new int[]{0, 0, 60, 100};
            case COLOUR_POP, AFTER_IMAGE, GOD_RAYS, VOID_SWIRL -> new int[]{0, 0, 50, 100};
            case INK_EDGES -> new int[]{0, 0, 0, 100};
            case IMPACT_FRAME -> new int[]{0, 0, 60, 100};
            case ABERRATION, FROST_LENS, HEAT_SHIMMER, EDGE_CRACKS -> new int[]{0, 30, 60, 100};
            case STREAK -> new int[]{0, 20, 60, 100};
            case WHITE_OUT -> new int[]{0, 0, 40, 80};
            case SPEED_LINES -> new int[]{0, 40, 70, 100};
            case CINEMA_FRAME -> new int[]{0, 0, 100, 100};
            // a blast's
            case SHOCK_FRONT, FLARE -> new int[]{0, 40, 70, 100};
            case HALFTONE, GLITCH, SCORCH -> new int[]{0, 30, 65, 100};
            case SHATTER -> new int[]{0, 0, 60, 100};
        };
    }

    static float strength(Filter f, int tier) {
        return row(f)[Math.max(0, Math.min(3, tier))] / 100f;
    }

    /** How many sizes a spell of full force counts above its own. */
    private static final float LIFT = 1.5f;

    /**
     * As {@link #strength(Filter, int)}, lifted toward the next sizes by the spell's {@code force} (0 to 1). The flashes
     * and the cinematic's frame keep the spell's own size.
     */
    static float strength(Filter f, int tier, float force) {
        if (force <= 0 || flashes(f) || f == Filter.CINEMA_FRAME || f == Filter.HIT_FLASH) return strength(f, tier);
        float t = Math.min(3, Math.max(0, tier) + LIFT * Math.min(1, force));
        int low = (int) t;
        float a = strength(f, low);
        return a + (strength(f, low + 1) - a) * (t - low);
    }

    /** Kept with {@code subtle}: colour and overlays. Bending the picture, the glow and the after-image are not. */
    static boolean subtle(Filter f) {
        return switch (f) {
            case BLOOM, STREAK, GOD_RAYS, AFTER_IMAGE, RIPPLE, ABERRATION, SHOCK_FRONT, FLARE, SHATTER, GLITCH -> false;
            default -> true;
        };
    }

    /** Filters that bend or smear the picture follow vanilla's Distortion Effects slider. */
    static boolean distorts(Filter f) {
        return switch (f) {
            case RIPPLE, HEAT_SHIMMER, VOID_SWIRL, ABERRATION, AFTER_IMAGE, SHOCK_FRONT, SHATTER, GLITCH -> true;
            default -> false;
        };
    }

    /** Filters that change the brightness of the whole screen at once. */
    static boolean flashes(Filter f) {
        return f == Filter.IMPACT_FRAME || f == Filter.WHITE_OUT;
    }

    /**
     * The share a filter keeps at {@code distance}: all of it for the caster and whoever the spell affects; for a
     * bystander all of it up close and nothing at {@code reach}.
     */
    static float seen(boolean full, double distance, double reach) {
        if (full) return 1;
        return reach <= 0 || distance >= reach ? 0 : (float) (1 - distance / reach);
    }

    /** When the window of a harmable player's filters that {@code now} falls in began: the old one, or a new one. */
    static long hostileWindow(long now, long start) {
        return now - start >= HOSTILE_GAP || now < start ? now : start;
    }

    /** How long a filter of {@code duration} ticks may run for a harmable player in the window begun at {@code start}. */
    static int hostileDuration(long now, long start, int duration) {
        return (int) Math.max(0, Math.min(duration, start + HOSTILE_TICKS - now));
    }

    /**
     * The strength over a filter's life, 0 to 1: {@code age} of {@code ticks}. Sudden filters start at full and die
     * away; the others fade in and out.
     */
    static float envelope(Filter f, double age, int ticks) {
        if (age < 0 || age >= ticks) return 0;
        double t = age / ticks;
        return (float) switch (f) {
            case HIT_FLASH, ABERRATION, WHITE_OUT, FLARE -> (1 - t) * (1 - t);
            case AFTER_IMAGE, SPEED_LINES, RIPPLE, SHOCK_FRONT -> 1 - t * t;
            case EDGE_CRACKS, SHATTER, HALFTONE, GLITCH -> Math.min(1, (1 - t) * 1.6);
            case IMPACT_FRAME -> 1;
            default -> Math.min(Math.min(1, (age + 1) / Math.min(6, Math.max(1, ticks * 0.3))), Math.min(1, (ticks - age) / Math.min(12, Math.max(1, ticks * 0.4))));
        };
    }
}
