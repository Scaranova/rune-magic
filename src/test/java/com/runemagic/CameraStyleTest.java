package com.runemagic;

import com.runemagic.client.cinematic.CameraStyle;
import com.runemagic.client.cinematic.StyleRunner;
import com.runemagic.client.cinematic.StyleRunner.Cue;
import com.runemagic.client.cinematic.StyleRunner.Frame;
import com.runemagic.client.cinematic.StyleRunner.Scene;
import com.runemagic.client.cinematic.StyleRunner.Take;
import com.runemagic.client.vfx.FxMath;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** The directing styles of the cinematics. */
class CameraStyleTest {

    static final double[] EYE = {0, 65.6, 0}, TARGET = {0, 64, 20};
    static final Scene SCENE = new Scene(EYE, null);

    record Step(double time, int index, Frame frame) {
    }

    record Run(List<Step> steps, List<Cue> cues, List<Integer> cuts, int end) {
    }

    static Run run(CameraStyle style, Take take, Map<String, Integer> beats, double[] target) {
        StyleRunner r = new StyleRunner(style, take, EYE, 0, target, 6);
        beats.forEach((k, t) -> r.beat(k, t, target, 6));
        List<Step> steps = new ArrayList<>();
        List<Cue> cues = new ArrayList<>();
        List<Integer> cuts = new ArrayList<>();
        for (int tick = 0; tick <= CameraStyle.MAX_TICKS; tick++) {
            if (r.done(tick)) return new Run(steps, cues, cuts, tick);
            for (Cue c : r.tick(tick)) {
                cues.add(c);
                if (c.kind() == Cue.Kind.CUT) cuts.add(tick);
            }
            for (double p = 0; p < 1; p += 0.25) steps.add(new Step(tick + p, r.index(), r.frame(tick + p, SCENE)));
        }
        return fail(style.id() + " never ends");
    }

    static Map<String, Integer> beats(int first, int gap) {
        Map<String, Integer> m = new LinkedHashMap<>();
        m.put("imp", first);
        m.put("burst", first + gap);
        m.put("last", first + 2 * gap);
        return m;
    }

    @Test
    void lowShotKeepsTheBaseInsideTheLetterboxThroughoutThePush() {
        for (Take take : List.of(Take.PLAIN, new Take(-1, 0.2, 1.15, 0.88, 1))) {
            for (Step step : run(CameraStyle.MONUMENT, take, Map.of(), TARGET).steps()) {
                if (step.time < 7 || step.time >= 42) continue;
                Frame f = step.frame;
                double d = Math.hypot(f.pos()[0] - TARGET[0], f.pos()[2] - TARGET[2]);
                double base = Math.atan2(TARGET[1] - f.pos()[1], d);
                double aim = Math.atan2(f.look()[1] - f.pos()[1], d);
                assertTrue(aim > 0 && Math.toDegrees(aim - base) < 27, "tick " + step.time);
            }
        }
    }

    @Test
    void theStylesDifferInStructure() {
        assertTrue(CameraStyle.ALL.size() >= 8);
        Set<Integer> counts = new HashSet<>(), lengths = new HashSet<>();
        Set<CameraStyle.Ending> endings = new HashSet<>();
        Set<Object> plans = new HashSet<>();
        for (CameraStyle s : CameraStyle.ALL) {
            counts.add(s.shots().size());
            assertTrue(lengths.add(s.ticks()), "each has its own length: " + s.id() + " " + s.ticks());
            endings.add(s.ending());
            assertTrue(plans.add(s.shots().stream().map(CameraStyle.Shot::move).toList()), "each has its own shots: " + s.id());
            assertTrue(s.ticks() <= CameraStyle.MAX_TICKS, s.id());
        }
        assertTrue(counts.containsAll(List.of(1, 2, 3, 4, 5, 6)), "from one long take to six cuts: " + counts);
        assertEquals(CameraStyle.Ending.values().length, endings.size(), "every ending is used");
    }

    @Test
    void everyMassiveHasStylesAndAlwaysALegalNextOne() throws Exception {
        TreeSet<String> massive = new TreeSet<>();
        try (var files = Files.list(Path.of("src/main/resources/data/runemagic/template"))) {
            for (Path p : files.toList()) {
                if (Files.readString(p).contains("\"massive\": true")) massive.add(p.getFileName().toString().replace(".json", ""));
            }
        }
        assertEquals(massive, new TreeSet<>(CameraStyle.SUITS.keySet()));
        List<String> ids = new ArrayList<>(massive);
        ids.add("a_players_own");
        for (String id : ids) {
            for (boolean calm : new boolean[]{false, true}) {
                assertTrue(CameraStyle.of(id, calm).size() >= 3, id);
                // whatever was shot before (another spell's style too), there is a next one
                for (CameraStyle last : CameraStyle.ALL) CameraStyle.pick(id, calm, last, new Random(1));
            }
        }
    }

    @Test
    void castsDifferAndNothingRepeatsAtOnce() {
        for (boolean calm : new boolean[]{false, true}) {
            Random random = new Random(7);
            CameraStyle last = null;
            Set<CameraStyle> seen = new HashSet<>();
            for (int i = 0; i < 300; i++) {
                CameraStyle next = CameraStyle.pick("worldbreaker", calm, last, random);
                if (last != null) {
                    assertNotSame(last, next);
                    assertNotEquals(last.ending(), next.ending(), last.id() + " then " + next.id());
                }
                seen.add(next);
                last = next;
            }
            assertEquals(new HashSet<>(CameraStyle.of("worldbreaker", calm)), seen, "all of them come up");
            if (calm) assertTrue(seen.stream().allMatch(CameraStyle::calm));
        }
        // the same style twice is still not the same picture
        Random random = new Random(3);
        Run a = run(CameraStyle.SWEEP, Take.random(random), beats(10, 20), TARGET);
        Run b = run(CameraStyle.SWEEP, Take.random(random), beats(10, 20), TARGET);
        assertFalse(java.util.Arrays.equals(a.steps.get(160).frame.pos(), b.steps.get(160).frame.pos()));
    }

    /** Whatever the spell does, every shot is shown, the length is the style's and the view is the player's at both ends. */
    @Test
    void everyStyleKeepsItsShotsAndItsLength() {
        for (CameraStyle s : CameraStyle.ALL) {
            for (int first : new int[]{-1, 0, 1, 6, 20, 31, 70, 110, 300}) {
                for (int gap : new int[]{0, 3, 15, 40}) {
                    for (double[] target : new double[][]{TARGET, {0.2, 64, 0.1}}) {
                        Run r = run(s, Take.PLAIN, first < 0 ? Map.of() : beats(first, gap), target);
                        String what = s.id() + " beats " + first + "+" + gap;
                        assertEquals(s.ticks(), r.end, what);
                        assertEquals(s.shots().size() - 1, r.cuts.size(), what + " cuts " + r.cuts);
                        for (int i = 1; i < r.cuts.size(); i++) assertTrue(r.cuts.get(i) - r.cuts.get(i - 1) >= 7, what + " " + r.cuts);
                        assertEquals(0, r.steps.get(0).frame.weight(), 1e-9, what + " starts in the player's view");
                        Frame end = r.steps.get(r.steps.size() - 1).frame;
                        switch (s.ending()) {
                            case FLY_IN, FADE -> assertTrue(end.weight() < 0.05 && end.fade() < 0.2, what + " ends in the eyes");
                            case WHIP_BACK -> assertTrue(end.weight() < 0.2, what + " " + end.weight());
                            default -> assertEquals(1, end.weight(), 1e-9, what + " ends on a hard cut");
                        }
                    }
                }
            }
        }
    }

    @Test
    void aCutFallsJustBeforeTheBeat() {
        Run r = run(CameraStyle.SLOW_SNAP, Take.PLAIN, Map.of("imp", 30), TARGET);
        assertEquals(List.of(26), r.cuts);
        assertTrue(r.cues.stream().anyMatch(c -> c.kind() == Cue.Kind.SLOW));
        // the freeze is on the blow itself
        StyleRunner f = new StyleRunner(CameraStyle.FREEZE_WHIP, Take.PLAIN, EYE, 0, TARGET, 6);
        f.beat("imp", 24, TARGET, 6);
        for (int t = 0; t < 40; t++) {
            for (Cue c : f.tick(t)) if (c.kind() == Cue.Kind.FREEZE) assertEquals(24, t);
        }
    }

    @Test
    void turnsStayGentleWithinAShotAndTheLensInRange() {
        Random random = new Random(11);
        for (CameraStyle s : CameraStyle.ALL) {
            for (int k = 0; k < 20; k++) {
                for (double[] target : new double[][]{TARGET, {30, 60, -12}}) {
                    Run r = run(s, Take.random(random), beats(12, 20), target);
                    for (int i = 1; i < r.steps.size(); i++) {
                        Step a = r.steps.get(i - 1), b = r.steps.get(i);
                        assertTrue(b.frame.fov() >= StyleRunner.FOV_MIN && b.frame.fov() <= StyleRunner.FOV_MAX, s.id());
                        assertTrue(Math.abs(b.frame.roll()) <= 12, s.id() + " roll " + b.frame.roll());
                        boolean whipping = s.shots().get(b.index).whip() && b.time - cutBefore(r, b.time) < 5;
                        if (a.index != b.index || whipping || b.time >= s.ticks() - s.ending().ticks - 0.5) continue;
                        double[] u = direction(a.frame), v = direction(b.frame);
                        double deg = Math.toDegrees(Math.acos(Math.min(1, u[0] * v[0] + u[1] * v[1] + u[2] * v[2])));
                        assertTrue(deg * 4 <= 14, s.id() + " " + s.shots().get(b.index).move() + " turns " + deg * 4 + " a tick at " + b.time);
                    }
                }
            }
        }
    }

    static double cutBefore(Run r, double time) {
        double at = 0;
        for (int c : r.cuts) if (c <= time) at = c;
        return at;
    }

    static double[] direction(Frame f) {
        double x = f.look()[0] - f.pos()[0], y = f.look()[1] - f.pos()[1], z = f.look()[2] - f.pos()[2];
        double l = Math.sqrt(x * x + y * y + z * z);
        return new double[]{x / l, y / l, z / l};
    }

    @Test
    void spectacleBudgetRaisedButBounded() {
        assertTrue(FxMath.SPECTACLE_BUDGET > FxMath.BUDGET[2]);
        assertTrue(FxMath.SPECTACLE_BUDGET + FxMath.BUDGET[2] <= 3000, "fits the default particle cap");
    }
}
