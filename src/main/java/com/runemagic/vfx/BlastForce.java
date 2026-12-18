package com.runemagic.vfx;

import java.util.Collection;

/**
 * How violent a spell looks: Power runes and explosive shapes earn the blast effects ({@code BlastFx} in the world,
 * {@code ScreenFx.blast} on the screen). Looks only, worked out by the server once per cast and sent with each hit, so that a trap or an echo keeps its own. No Minecraft
 * types, so it is unit-tested.
 */
public final class BlastForce {

    /** Below this a hit is an ordinary one. */
    public static final float THRESHOLD = 0.4f;
    /** From here on the strongest effects join in. */
    public static final float HEAVY = 0.75f;

    private BlastForce() {
    }

    /** What a cast's Power runes give, 0 to 1: three of them (two polished) are nearly all of it. Life never explodes. */
    public static float ofRunes(Collection<String> pieces, String element) {
        if (element.equals("life")) return 0;
        float n = 0;
        for (String p : pieces) {
            String id = p.substring(p.indexOf(':') + 1);
            if (id.equals("power")) n += 1;
            else if (id.equals("polished_power")) n += 1.5f;
        }
        return Math.min(1, n * 0.3f);
    }

    /** The force of one hit: the cast's runes, plus a burst's own violence, most of all a fiery one. */
    public static float ofHit(float runes, String element, String shape) {
        if (element.equals("life")) return 0;
        boolean burst = shape.equals("sphere") || shape.equals("shell") || shape.equals("pillar") || shape.equals("well");
        return Math.min(1, runes * 0.7f + (burst ? 0.3f : 0) + (burst && element.equals("fire") ? 0.15f : 0) + (!burst && runes > 0 ? 0.1f : 0));
    }
}
