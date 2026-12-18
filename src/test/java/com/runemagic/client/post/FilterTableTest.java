package com.runemagic.client.post;

import com.runemagic.client.post.ScreenFx.Filter;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The filter table of docs/VFX-PASS2.md section 9. */
class FilterTableTest {

    @Test
    void strengthGrowsWithTheSpell() {
        for (Filter f : Filter.values()) {
            if (f == Filter.HIT_FLASH) continue;
            assertEquals(0, FilterTable.strength(f, 0), f + ": a small spell only flashes");
            for (int t = 1; t < 4; t++) assertTrue(FilterTable.strength(f, t) >= FilterTable.strength(f, t - 1), f + " at " + t);
            assertTrue(FilterTable.strength(f, 3) > 0, f.name());
        }
        assertEquals(1, FilterTable.strength(Filter.HIT_FLASH, 0));
    }

    @Test
    void forceLiftsASpellTowardTheNextSizesButNeverItsFlashes() {
        for (Filter f : Filter.values()) {
            for (int t = 0; t < 4; t++) {
                assertEquals(FilterTable.strength(f, t), FilterTable.strength(f, t, 0), f.name());
                float last = 0;
                for (float force = 0; force <= 1; force += 0.1f) {
                    float s = FilterTable.strength(f, t, force);
                    assertTrue(s >= last && s <= 1, f + " at " + t + ", force " + force);
                    last = s;
                }
                if (FilterTable.flashes(f)) assertEquals(FilterTable.strength(f, t), last, f.name());
            }
        }
        assertTrue(FilterTable.strength(Filter.SHOCK_FRONT, 0, 0.6f) > 0.2f, "a small spell built on Power is felt");
    }

    @Test
    void everyFilterLivesWithinItsTimeAndNeverExceedsFull() {
        for (Filter f : Filter.values()) {
            double peak = 0;
            for (double age = 0; age < 20; age += 0.25) {
                float e = FilterTable.envelope(f, age, 20);
                assertTrue(e >= 0 && e <= 1, f + " at " + age);
                peak = Math.max(peak, e);
            }
            assertTrue(peak > 0.9, f + " reaches full strength: " + peak);
            assertEquals(0, FilterTable.envelope(f, 20, 20), f.name());
            assertEquals(0, FilterTable.envelope(f, -1, 20), f.name());
        }
    }

    @Test
    void othersSeeLessWithDistanceAndNothingPastTheReach() {
        assertEquals(1, FilterTable.seen(true, 500, 16), "the caster and whom the spell affects see it at any distance");
        assertEquals(0, FilterTable.seen(false, 1, 0), "a reach of 0 is nobody else's business");
        for (double reach : new double[]{8, 16, 32, 48}) {
            assertEquals(0, FilterTable.seen(false, reach, reach));
            assertEquals(0.5, FilterTable.seen(false, reach / 2, reach), 1e-6);
        }
    }

    @Test
    void aHarmablePlayerIsFilteredForHalfASecondAtMost() {
        long start = FilterTable.hostileWindow(1000, Long.MIN_VALUE / 2);
        assertEquals(1000, start);
        assertEquals(10, FilterTable.hostileDuration(1000, start, 90), "a long filter is cut");
        assertEquals(3, FilterTable.hostileDuration(1000, start, 3), "a short one is not");
        assertEquals(4, FilterTable.hostileDuration(1006, FilterTable.hostileWindow(1006, start), 30), "a later one ends with the window");
        for (long t = 1010; t < 1040; t++) {
            assertEquals(0, FilterTable.hostileDuration(t, FilterTable.hostileWindow(t, start), 30), "nothing at " + t);
        }
        assertEquals(1040, FilterTable.hostileWindow(1040, start), "a new window");
        assertEquals(5, FilterTable.hostileWindow(5, start), "the clock went back: a new world");
    }

    /** {@code subtle}: nothing bends, glows or smears. */
    @Test
    void subtleKeepsOnlyColourAndOverlays() {
        for (Filter f : new Filter[]{Filter.BLOOM, Filter.STREAK, Filter.GOD_RAYS, Filter.AFTER_IMAGE, Filter.RIPPLE, Filter.ABERRATION,
                Filter.SHOCK_FRONT, Filter.FLARE, Filter.SHATTER, Filter.GLITCH}) {
            assertFalse(FilterTable.subtle(f), f.name());
        }
        for (Filter f : new Filter[]{Filter.GRADE, Filter.FROST_LENS, Filter.CINEMA_FRAME, Filter.SPEED_LINES}) assertTrue(FilterTable.subtle(f), f.name());
    }

    @Test
    void onlyWholeScreenFlashesAreRationed() {
        for (Filter f : Filter.values()) assertEquals(f == Filter.IMPACT_FRAME || f == Filter.WHITE_OUT, FilterTable.flashes(f), f.name());
        assertTrue(FilterTable.FLASH_GAP >= 10, "at most twice a second");
    }
}
