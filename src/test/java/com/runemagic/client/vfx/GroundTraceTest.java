package com.runemagic.client.vfx;

import com.runemagic.client.vfx.GroundTrace.Point;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GroundTraceTest {
    @Test
    void aLevelRunIsOneQuadAndTheStepSplitsAtItsRealEdge() {
        var trace = new GroundTrace(GroundTrace.Kind.FURROW, 20, (x, z) -> z < 0 ? 2 : 1);
        trace.cut(new Point(0.5, 3), new Point(0.5, -3), 0.3, 0.1, 0, 1, 1);
        assertEquals(2, trace.strips.size());
        var a = trace.strips.getFirst();
        var b = trace.strips.getLast();
        assertEquals(1, a.y());
        assertEquals(2, b.y());
        assertEquals(0, a.b().z(), 1e-8);
        assertEquals(a.b(), b.a());
        assertEquals(a.endWidth(), b.startWidth());
        assertEquals(a.end(), b.start());
    }

    @Test
    void negativeDiagonalSkipsHolesAndNeverDrawsAConnector() {
        var trace = new GroundTrace(GroundTrace.Kind.FURROW, 30, (x, z) -> x < 0 && x > -2 ? Double.NaN : 0);
        trace.cut(new Point(3, 3), new Point(-4, -4), 0.1, 0.01, 0, 1, 1);
        assertEquals(2, trace.strips.size());
        assertEquals(0, trace.strips.getFirst().b().x(), 1e-8);
        assertEquals(-2, trace.strips.getLast().a().x(), 1e-8);
    }

    @Test
    void cracksStaySeededAndBoundedOnRoughTerrain() {
        TileMath.Height slope = (x, z) -> Math.floor(x) + Math.floor(z);
        Point origin = new Point(-1.5, 0);
        for (int cap : new int[]{6, 12, 36, 77}) {
            var a = new GroundTrace(GroundTrace.Kind.FRACTURE, cap, slope);
            var b = new GroundTrace(GroundTrace.Kind.FRACTURE, cap, slope);
            a.fracture(32, origin, 15);
            b.fracture(32, origin, 15);
            assertEquals(a.strips, b.strips);
            assertTrue(a.strips.size() <= cap && !a.strips.isEmpty());
            assertTrue(a.strips.stream().allMatch(p -> p.start() < p.end() && p.end() <= 1));
        }
    }

    @Test
    void crossingBeamsAreNotDuplicatesAtTheSameMidpoint() {
        var north = new GroundTrace(GroundTrace.Kind.FURROW, 14, (x, z) -> 0);
        var east = new GroundTrace(GroundTrace.Kind.FURROW, 14, (x, z) -> 0);
        var again = new GroundTrace(GroundTrace.Kind.FURROW, 14, (x, z) -> 0);
        north.furrow(7, new Point(0, 5), new Point(0, -5), 2);
        east.furrow(7, new Point(-5, 0), new Point(5, 0), 2);
        again.furrow(9, new Point(0, 5), new Point(0, -5), 2);
        assertFalse(north.samePattern(east));
        assertTrue(north.samePattern(again));
    }

    @Test
    void theSmallPoolFitsACutAndBothCoilsWithoutOverdrawing() {
        FxPools pool = new FxPools(0);
        assertEquals(14, pool.furrowStrips());
        assertFalse(pool.takeFurrow(29));
        assertTrue(pool.takeFurrow(28));
        assertEquals(32, pool.ribbonRoom());
        assertTrue(pool.takeRibbon(16));
        assertTrue(pool.takeRibbon(16));
        assertFalse(pool.takeRibbon(1));
        assertFalse(pool.takeDecal(1));
    }

    @Test
    void furrowNarrowsAtBothEndsAndStopsOverTheVoid() {
        var cut = new GroundTrace(GroundTrace.Kind.FURROW, 48, (x, z) -> 4);
        var a = new Point(0.5, 0.5);
        var b = new Point(0.5, 21.5);
        cut.furrow(7, a, b, 2);
        assertEquals(a, cut.strips.getFirst().a());
        // the side fractures come after the main cut in the list
        var last = cut.strips.stream().filter(p -> p.b().equals(b)).findFirst().orElseThrow();
        assertTrue(last.endWidth() < 0.02);
        var voidCut = new GroundTrace(GroundTrace.Kind.FURROW, 48, (x, z) -> Double.NaN);
        voidCut.furrow(7, a, b, 2);
        assertTrue(voidCut.strips.isEmpty());
    }

    private static final TileMath.Height HILLS = (x, z) -> Math.floor(4 * Math.sin(x * 0.7) + 4 * Math.sin(z * 0.6));

    @Test
    void everyArmOfABigCrackShowsWhateverTheBudgetAndGround() {
        TileMath.Height flat = (x, z) -> 0;
        Point at = new Point(0.5, 0.5);
        for (int cap : new int[]{36, 77}) for (TileMath.Height ground : List.of(flat, HILLS)) for (int seed = 0; seed < 200; seed++) {
            var t = new GroundTrace(GroundTrace.Kind.FRACTURE, cap, ground);
            t.fracture(seed, at, 16);
            assertEquals(6, t.strips.stream().filter(s -> s.a().equals(at)).count(), "cap " + cap + ", seed " + seed);
        }
    }

    @Test
    void aFurrowReachesItsEndOverHillsWithTheSmallestBudget() {
        Point a = new Point(0.5, 0.5), b = new Point(9.5, 11.5);
        for (int seed = 0; seed < 200; seed++) {
            var t = new GroundTrace(GroundTrace.Kind.FURROW, 14, HILLS);
            t.furrow(seed, a, b, 2);
            assertTrue(t.strips.size() <= 14);
            assertEquals(a, t.strips.getFirst().a());
            assertTrue(t.strips.stream().anyMatch(s -> s.b().equals(b)), "seed " + seed);
        }
    }
}
