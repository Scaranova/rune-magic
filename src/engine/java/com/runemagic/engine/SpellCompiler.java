package com.runemagic.engine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Grid -> spell. Deterministic rules (see docs/ENGINE.md):
 * <ol>
 * <li>Rotation spreads from the core (clockwise, wand RPM) breadth-first, neighbours in the order up, right, down,
 * left. The first piece to reach a cell drives it (its parent). Cog-to-cog meshes reverse direction; any contact
 * with a shaft keeps it. A large cog multiplies the speed of everything it drives by its ratio.</li>
 * <li>Every other contact between two turning pieces must agree, in both directions, on direction and speed,
 * otherwise the cell jams.</li>
 * <li>A Trigger is a clutch: what it drives forms a deferred stage. A contact that reaches behind a clutch
 * without going through it is an error (the clutch would be bypassed).</li>
 * <li>In a stage, each Element, Modifier or Trigger belongs to the nearest Shape on its way back to the stage
 * origin. Each Shape is one simultaneous effect.</li>
 * <li>Stress adds up in traversal order; identical Elements (same rune, same direction) or Modifiers in one effect
 * stack: n of them cost base * n^1.3 and give strength n^0.75.</li>
 * </ol>
 */
public final class SpellCompiler {

    private static final int[][] NEIGHBOURS = {{-1, 0}, {0, 1}, {1, 0}, {0, -1}};
    private static final double EPS = 1e-9;

    private final RuneRegistry registry;
    private final SpellRules rules;

    public SpellCompiler(RuneRegistry registry) {
        this.registry = registry;
        this.rules = registry.rules();
    }

    private static final class Node {
        final Cell cell;
        final PieceDef def;
        final double rpm;
        final Direction dir;
        final Node parent;
        final Cell stage;
        final int order;
        /** Number of triggers between the core and this piece's stage. */
        final int depth;
        Node owner;

        Node(Cell cell, PieceDef def, double rpm, Direction dir, Node parent, Cell stage, int order) {
            this.cell = cell;
            this.def = def;
            this.rpm = rpm;
            this.dir = dir;
            this.parent = parent;
            this.stage = stage;
            this.order = order;
            this.depth = parent == null ? 0 : parent.depth + (parent.def.is(PieceDef.Family.TRIGGER) ? 1 : 0);
        }

        /** The stage a piece drives: a trigger drives its own deferred stage. */
        Cell drivesStage() {
            return def.is(PieceDef.Family.TRIGGER) ? cell : stage;
        }

        double outRpm() {
            return rpm * def.ratio();
        }
    }

    /**
     * Compiles for this wand. A wand with shape readings (docs/WANDS.md) compiles against a copy of the registry
     * with its numbers applied; a {@code core_stage} wand takes its triggered stages from a copy with only the
     * element factors. Errors, directions and stress are the same in every copy.
     */
    public CompileResult compile(Grid grid, WandSpec wand) {
        WandTraits t = wand.traits();
        if (!t.changesStats()) return compileWith(grid, wand);
        CompileResult read = new SpellCompiler(WandReadings.derive(registry, t, true)).compileWith(grid, wand);
        if (!read.ok() || !t.coreStageOnly()) return read;
        CompileResult plain = new SpellCompiler(WandReadings.derive(registry, t, false)).compileWith(grid, wand);
        Spell.Stage merged = WandReadings.coreStageOnly(read.spell(), plain.spell());
        return new CompileResult(read.errors(), read.rotations(), read.stress(), read.capacity(), read.breakingCell(),
                read.manaCost(), merged);
    }

    private CompileResult compileWith(Grid grid, WandSpec wand) {
        List<SpellError> errors = new ArrayList<>();
        int capacity = wand.capacity();
        if (grid.width() != wand.width() || grid.height() != wand.height()) {
            errors.add(new SpellError(SpellError.Code.GRID_SIZE, null, wand.name() + " takes a " + wand.width() + "x"
                    + wand.height() + " grid, this one is " + grid.width() + "x" + grid.height()));
            return new CompileResult(errors, Map.of(), 0, capacity, null, 0, null);
        }

        // 1. Resolve pieces.
        Cell core = wand.core();
        Map<Cell, PieceDef> pieces = new HashMap<>();
        for (int r = 0; r < grid.height(); r++) {
            for (int c = 0; c < grid.width(); c++) {
                Cell cell = new Cell(r, c);
                String id = grid.get(cell);
                if (cell.equals(core)) {
                    if (id != null && !id.equals(Grid.CORE_ID)) {
                        PieceDef d = registry.piece(id);
                        errors.add(new SpellError(SpellError.Code.CORE_OCCUPIED, cell, "The core sits at " + cell + ": move "
                                + (d != null ? d.name() : id) + " elsewhere"));
                    }
                    continue;
                }
                if (id == null) continue;
                if (!wand.isSlot(cell)) {
                    errors.add(new SpellError(SpellError.Code.WALL, cell, "No slot at " + cell + ": this wand has no gear there"));
                    continue;
                }
                if (id.equals(Grid.CORE_ID)) {
                    errors.add(new SpellError(SpellError.Code.UNKNOWN_PIECE, cell, "This wand's core is fixed at " + core
                            + ", not " + cell));
                    continue;
                }
                PieceDef def = registry.piece(id);
                if (def == null) {
                    errors.add(new SpellError(SpellError.Code.UNKNOWN_PIECE, cell, "Unknown rune '" + id + "' at " + cell));
                    continue;
                }
                pieces.put(cell, def);
            }
        }
        if (!errors.isEmpty()) return new CompileResult(errors, Map.of(), 0, capacity, null, 0, null);

        // 2. Spread rotation from the core.
        Map<Cell, Node> nodes = new LinkedHashMap<>();
        Node root = new Node(core, RuneRegistry.CORE, wand.rpm(), Direction.CW, null, core, 0);
        nodes.put(core, root);
        ArrayDeque<Node> queue = new ArrayDeque<>();
        queue.add(root);
        Set<String> seenEdges = new HashSet<>();
        Set<Cell> flagged = new HashSet<>();
        while (!queue.isEmpty()) {
            Node u = queue.poll();
            for (int[] d : NEIGHBOURS) {
                Cell v = u.cell.offset(d[0], d[1]);
                PieceDef vd = v.equals(core) ? RuneRegistry.CORE : pieces.get(v);
                if (vd == null) continue;
                Node vn = nodes.get(v);
                if (vn == null) {
                    vn = new Node(v, vd, u.outRpm(), transmitted(u, vd), u, u.drivesStage(), nodes.size());
                    nodes.put(v, vn);
                    queue.add(vn);
                    checkSpeed(vn, errors);
                    continue;
                }
                if (vn == u.parent || vn.parent == u) continue;
                Node a = u.order < vn.order ? u : vn, b = a == u ? vn : u;
                if (!seenEdges.add(a.cell + "|" + b.cell)) continue;
                checkContact(a, b, errors, flagged);
            }
        }

        // 3. Disconnected pieces.
        pieces.keySet().stream().filter(c -> !nodes.containsKey(c)).sorted().forEach(c -> errors.add(new SpellError(
                SpellError.Code.DISCONNECTED, c, pieces.get(c).name() + " at " + c + " is not connected to the core")));

        // 4. Structure: owners, empty stages, shapes without elements.
        checkStructure(nodes, errors);

        // 5. Stress, in traversal order, with stacking.
        double cumulative = 0, plain = 0;
        Cell breaking = null;
        Node breakingNode = null;
        Map<String, Integer> stackCounts = new HashMap<>();
        for (Node n : nodes.values()) {
            double cost = n.def.stress();
            if (n.def.stacks() && n.owner != null) {
                int k = stackCounts.merge(stackKey(n), 1, Integer::sum);
                cost = n.def.stress() * (rules.stackCost(k) - rules.stackCost(k - 1));
            }
            plain += cost;
            if (grid.isPolished(n.cell)) cost *= rules.polishedStressMult();
            cumulative += cost;
            if (breaking == null && roundUp(cumulative) > capacity) {
                breaking = n.cell;
                breakingNode = n;
            }
        }
        int stress = roundUp(cumulative);
        if (breaking != null) {
            errors.add(new SpellError(SpellError.Code.OVER_CAPACITY, breaking, "stress " + stress + "/" + capacity
                    + ": breaks at " + breakingNode.def.name() + " (" + breaking + ")"));
        }

        Map<Cell, CompileResult.Rotation> rotations = new LinkedHashMap<>();
        for (Node n : nodes.values()) {
            rotations.put(n.cell, new CompileResult.Rotation(n.cell, n.def.id(), n.rpm, n.dir,
                    n.parent == null ? null : n.parent.cell, n.stage));
        }
        Spell.Stage spell = errors.isEmpty() ? buildStage(core, nodes, rules.isOvercharged(stress, capacity) ? rules.overcharge() : Map.of(), rules.growth(plain), 1, Map.of()) : null;
        return new CompileResult(errors, rotations, stress, capacity, breaking, rules.manaCost(stress), spell);
    }

    private static Direction transmitted(Node from, PieceDef to) {
        return from.def.isGear() && to.isGear() ? from.dir.reversed() : from.dir;
    }

    private void checkSpeed(Node n, List<SpellError> errors) {
        if (n.rpm > rules.maxRpm() + EPS) {
            errors.add(new SpellError(SpellError.Code.OVERSPEED, n.cell, "Over-speed at " + n.cell + ": " + n.def.name()
                    + " turns at " + rpm(n.rpm) + " RPM (max " + rpm(rules.maxRpm()) + ")"));
        } else if (n.rpm < rules.minRpm() - EPS) {
            errors.add(new SpellError(SpellError.Code.UNDERSPEED, n.cell, "Under-speed at " + n.cell + ": " + n.def.name()
                    + " turns at " + rpm(n.rpm) + " RPM (min " + rpm(rules.minRpm()) + ")"));
        }
    }

    /** A contact between two turning pieces that is not a drive link; a was reached before b. */
    private void checkContact(Node a, Node b, List<SpellError> errors, Set<Cell> flagged) {
        Direction fromA = transmitted(a, b.def);
        if (fromA != b.dir) {
            if (flagged.add(b.cell)) {
                errors.add(new SpellError(SpellError.Code.JAM_DIRECTION, b.cell, "Jam at " + b.cell + ": " + b.def.name()
                        + " turns " + b.dir.label() + " but " + a.def.name() + " at " + a.cell + " turns it " + fromA.label()));
            }
            return;
        }
        boolean aDrivesWrong = Math.abs(a.outRpm() - b.rpm) > EPS;
        boolean bDrivesWrong = Math.abs(b.outRpm() - a.rpm) > EPS;
        if (aDrivesWrong || bDrivesWrong) {
            Node driver = aDrivesWrong ? a : b, driven = aDrivesWrong ? b : a;
            if (flagged.add(driven.cell)) {
                errors.add(new SpellError(SpellError.Code.JAM_SPEED, driven.cell, "Jam at " + driven.cell + ": "
                        + driven.def.name() + " turns at " + rpm(driven.rpm) + " RPM but " + driver.def.name() + " at "
                        + driver.cell + " drives it at " + rpm(driver.outRpm()) + " RPM"));
            }
            return;
        }
        if (!a.stage.equals(b.stage) && !a.drivesStage().equals(b.stage) && !b.drivesStage().equals(a.stage)) {
            Node behind = a.depth > b.depth ? a : b;
            Cell clutch = behind.stage;
            Node other = behind == a ? b : a;
            errors.add(new SpellError(SpellError.Code.TRIGGER_BYPASSED, clutch, "Trigger at " + clutch + " is bypassed: "
                    + other.def.name() + " at " + other.cell + " turns " + behind.def.name() + " at " + behind.cell
                    + " without it"));
        }
    }

    private void checkStructure(Map<Cell, Node> nodes, List<SpellError> errors) {
        Map<Cell, Integer> runesPerStage = new HashMap<>();
        Map<Node, Integer> elementsPerShape = new HashMap<>();
        Cell clock = null;
        for (Node n : nodes.values()) {
            if (Escapement.is(n.def)) {
                if (clock != null) errors.add(new SpellError(SpellError.Code.SECOND_CLOCK, n.cell, "Second " + n.def.name() + " at " + n.cell
                        + ": a spell has room for one (" + clock + ")"));
                else clock = n.cell;
            }
            if (n.def.kind() == PieceDef.Kind.RUNE) runesPerStage.merge(n.stage, 1, Integer::sum);
            if (n.def.kind() != PieceDef.Kind.RUNE || n.def.is(PieceDef.Family.SHAPE)) continue;
            for (Node p = n.parent; p != null && p.stage.equals(n.stage); p = p.parent) {
                if (p.def.is(PieceDef.Family.SHAPE)) {
                    n.owner = p;
                    break;
                }
            }
            String before = n.stage.equals(nodes.values().iterator().next().cell) ? "the core"
                    : "its trigger (" + n.stage + ")";
            if (n.owner == null && repeatsCore(n, nodes.values().iterator().next().cell)) continue;
            if (n.owner == null && Escapement.is(n.def)) {
                errors.add(new SpellError(SpellError.Code.TRIGGER_WITHOUT_SHAPE, n.cell, n.def.name() + " at " + n.cell
                        + " beats where a Shape lands: put a Shape rune between it and " + before
                        + ", or set it right on the core to repeat the spell from the wand"));
            } else if (n.owner == null && n.def.is(PieceDef.Family.TRIGGER)) {
                errors.add(new SpellError(SpellError.Code.TRIGGER_WITHOUT_SHAPE, n.cell, n.def.name() + " at " + n.cell
                        + " has no Shape before it to fire from: put a Shape rune between it and " + before));
            } else if (n.owner == null) {
                errors.add(new SpellError(SpellError.Code.NO_SHAPE, n.cell, n.def.name() + " at " + n.cell
                        + " has no Shape before it: put a Shape rune (Point, Cone...) between it and " + before));
            } else if (n.def.is(PieceDef.Family.ELEMENT)) {
                elementsPerShape.merge(n.owner, 1, Integer::sum);
            }
        }
        Cell coreCell = nodes.values().iterator().next().cell;
        if (!runesPerStage.containsKey(coreCell)) {
            errors.add(new SpellError(SpellError.Code.EMPTY_SPELL, coreCell,
                    "Empty spell: put a Shape rune next to the core, then an Element after it"));
        }
        for (Node n : nodes.values()) {
            if (n.def.is(PieceDef.Family.TRIGGER) && !runesPerStage.containsKey(n.cell)) {
                errors.add(new SpellError(SpellError.Code.TRIGGER_EMPTY, n.cell, n.def.name() + " at " + n.cell
                        + ": Trigger with nothing after it"));
            }
            if (n.def.is(PieceDef.Family.SHAPE) && !elementsPerShape.containsKey(n)) {
                errors.add(new SpellError(SpellError.Code.SHAPE_WITHOUT_ELEMENT, n.cell, n.def.name() + " at " + n.cell
                        + " carries no Element: put one after it"));
            }
        }
    }

    /** An Escapement with no Shape before it that turns counter-clockwise in the core's stage: it repeats what it drives. */
    private static boolean repeatsCore(Node n, Cell core) {
        return Escapement.is(n.def) && n.owner == null && n.stage.equals(core)
                && n.def.polarityStats(n.dir).containsKey(Escapement.FROM_WAND);
    }

    private static String stackKey(Node n) {
        return n.owner.cell + "|" + n.def.id() + (n.def.is(PieceDef.Family.ELEMENT) || n.def.hasPolarity() ? "|" + n.dir : "");
    }

    /**
     * @param growth factor on damage from the size of the whole spell ({@link SpellRules#growth})
     * @param power what a beat keeps of its strength (1 outside an Escapement)
     * @param clock the beats of a core stage that repeats, which its modifiers may lengthen (empty for any other)
     */
    private Spell.Stage buildStage(Cell origin, Map<Cell, Node> nodes, Map<String, Double> overcharge, double growth,
                                   double power, Map<String, Double> clock) {
        List<Spell.Effect> effects = new ArrayList<>();
        for (Node shape : nodes.values()) {
            if (!shape.stage.equals(origin) || !shape.def.is(PieceDef.Family.SHAPE)) continue;
            Map<String, Double> shapeStats = evaluate(shape.def.stats(), shape.rpm);
            shapeStats.putAll(clock);
            Map<String, List<Node>> elementGroups = new LinkedHashMap<>();
            Map<String, List<Node>> modifierGroups = new LinkedHashMap<>();
            List<Node> triggers = new ArrayList<>();
            for (Node n : nodes.values()) {
                if (n.owner != shape) continue;
                if (n.def.is(PieceDef.Family.ELEMENT)) elementGroups.computeIfAbsent(stackKey(n), k -> new ArrayList<>()).add(n);
                else if (n.def.is(PieceDef.Family.MODIFIER)) modifierGroups.computeIfAbsent(stackKey(n), k -> new ArrayList<>()).add(n);
                else if (n.def.is(PieceDef.Family.TRIGGER)) triggers.add(n);
            }
            List<Map<String, Double>> elementStats = new ArrayList<>();
            for (List<Node> group : elementGroups.values()) {
                Node first = group.get(0);
                double strength = rules.stackStrength(group.size());
                Map<String, Double> sum = new LinkedHashMap<>();
                for (Node n : group) evaluate(first.def.polarityStats(first.dir), n.rpm).forEach((k, v) -> sum.merge(k, v, Double::sum));
                sum.replaceAll((k, v) -> v / group.size() * strength);
                elementStats.add(sum);
            }
            // Modifiers: their own stats (Echo's delay) join the shape; additions first, then multiplications, each
            // scaled by n^0.75 with the factor floored (change 8). An addition creates the stat on the shape if it lacks
            // it (Split adds projectiles to any shape); element stats change only if present.
            Map<String, Double> factors = new LinkedHashMap<>();
            for (List<Node> group : modifierGroups.values()) {
                Node first = group.get(0);
                evaluate(first.def.stats(), first.rpm).forEach(shapeStats::putIfAbsent);
                double s = rules.stackStrength(group.size());
                if (first.def.hasPolarity()) {
                    // a modifier with cw/ccw stats (Uplift) joins the shape like an element would: each rune's stats at its
                    // own RPM, averaged, times the stack's strength (n^0.75)
                    Map<String, Double> sum = new LinkedHashMap<>();
                    for (Node n : group) evaluate(first.def.polarityStats(first.dir), n.rpm).forEach((k, v) -> sum.merge(k, v, Double::sum));
                    sum.forEach((k, v) -> shapeStats.merge(k, v / group.size() * s, Double::sum));
                }
                first.def.add().forEach((stat, amount) -> {
                    shapeStats.merge(stat, amount * s, Double::sum);
                    for (Map<String, Double> es : elementStats) es.computeIfPresent(stat, (k, v) -> v + amount * s);
                });
            }
            for (List<Node> group : modifierGroups.values()) {
                double s = rules.stackStrength(group.size());
                group.get(0).def.multiply().forEach((stat, frac) -> {
                    double f = rules.modifierFactor(frac, s);
                    factors.merge(stat, f, (a, b) -> a * b);
                    shapeStats.computeIfPresent(stat, (k, v) -> v * f);
                    for (Map<String, Double> es : elementStats) es.computeIfPresent(stat, (k, v) -> v * f);
                });
            }
            impact(shapeStats, factors, modifierGroups.values(), elementGroups.values());
            // a Gravity Well's crush is damage of its own, under the effect's damage factors (Split's -15 %, Power)
            shapeStats.computeIfPresent("crush", (k, v) -> v * factors.getOrDefault("damage", 1.0));
            List<Synergy.Active> synergies = synergies(shape, elementGroups.values(), modifierGroups.values(), shapeStats, elementStats);
            grow(shapeStats, overcharge);
            elementStats.forEach(es -> grow(es, overcharge));
            enlarge(shapeStats, growth);
            for (Map<String, Double> es : elementStats) {
                enlarge(es, growth);
                if (growth > 1) es.put(GROWTH, growth);
            }
            limit(shapeStats);
            elementStats.forEach(this::limit);
            Escapement.share(shapeStats, power);
            elementStats.forEach(es -> Escapement.share(es, power));
            Escapement.settle(shapeStats);
            List<Spell.ElementEffect> elements = new ArrayList<>();
            int i = 0;
            for (List<Node> group : elementGroups.values()) {
                Node first = group.get(0);
                elements.add(new Spell.ElementEffect(first.def.id(), first.dir, group.size(),
                        rules.stackStrength(group.size()), elementStats.get(i++), group.stream().map(n -> n.cell).toList(),
                        group.stream().mapToDouble(n -> n.rpm).average().orElse(first.rpm)));
            }
            List<Spell.Trigger> deferred = new ArrayList<>();
            for (Node t : triggers) {
                Map<String, Double> ts = evaluate(t.def.stats(), t.rpm);
                ts.putAll(evaluate(t.def.polarityStats(t.dir), t.rpm));
                double share = Escapement.is(t.def) ? Escapement.share(ts) : 1;
                ts.replaceAll((k, v) -> v * factors.getOrDefault(k, 1.0));
                limit(ts);
                Escapement.settle(ts);
                deferred.add(new Spell.Trigger(t.cell, t.def.id(), t.def.trigger(),
                        buildStage(t.cell, nodes, overcharge, growth, power * share, Map.of()), ts));
            }
            effects.add(new Spell.Effect(shape.cell, shape.def.id(), shape.rpm, shapeStats, elements, deferred, synergies));
        }
        // an Escapement on the core: the effects it drives are the core's own, cast again at each beat
        for (Node n : nodes.values()) {
            if (!n.stage.equals(origin) || !repeatsCore(n, origin)) continue;
            Map<String, Double> ts = evaluate(n.def.stats(), n.rpm);
            effects.addAll(buildStage(n.cell, nodes, overcharge, growth, power * Escapement.share(ts), Escapement.clock(ts)).effects());
        }
        return new Spell.Stage(origin, effects);
    }

    /** Applies the synergies of the runes this shape carries; one that finds no stat to raise is not at work. */
    private List<Synergy.Active> synergies(Node shape, java.util.Collection<List<Node>> elements, java.util.Collection<List<Node>> modifiers,
                                           Map<String, Double> shapeStats, List<Map<String, Double>> elementStats) {
        Map<String, List<Cell>> cells = new HashMap<>();
        cells.put(shape.def.id(), List.of(shape.cell));
        List<List<Node>> groups = new ArrayList<>(elements);
        groups.addAll(modifiers);
        for (List<Node> g : groups) for (Node n : g) cells.computeIfAbsent(n.def.id(), k -> new ArrayList<>()).add(n.cell);
        List<Synergy.Active> out = new ArrayList<>();
        for (Synergy s : registry.synergies().values()) {
            if (!cells.containsKey(s.a()) || !cells.containsKey(s.b())) continue;
            boolean works = raise(shapeStats, s);
            int i = 0;
            for (List<Node> g : elements) {
                Map<String, Double> es = elementStats.get(i++);
                String id = g.get(0).def.id();
                if (id.equals(s.a()) || id.equals(s.b())) works |= raise(es, s);
            }
            if (works) out.add(new Synergy.Active(s, cells.get(s.a()), cells.get(s.b())));
        }
        return out;
    }

    /** Stat of an element in a spell big enough to hit harder: the factor, for damage that is not in the stats (reactions). */
    public static final String GROWTH = "growth";

    private static void enlarge(Map<String, Double> stats, double growth) {
        stats.replaceAll((k, v) -> SpellRules.GROWING.contains(k) ? v * growth : v);
    }

    private static void grow(Map<String, Double> stats, Map<String, Double> fractions) {
        fractions.forEach((stat, f) -> stats.computeIfPresent(stat, (k, v) -> v * (1 + f)));
    }

    /** Applies a synergy to one set of stats; true if the game will see a difference in any of them. */
    private boolean raise(Map<String, Double> stats, Synergy s) {
        Map<String, Double> before = new HashMap<>(stats);
        grow(stats, s.multiply());
        s.add().forEach((stat, n) -> stats.computeIfPresent(stat, (k, v) -> v + n));
        return stats.entrySet().stream().anyMatch(e -> Math.abs(seen(e.getKey(), e.getValue()) - seen(e.getKey(), before.get(e.getKey()))) > EPS);
    }

    /** Stats the game rounds to whole creatures, copies or bounces. */
    private static final Set<String> COUNTS = Set.of("chain_targets", "jumps", "projectiles", "bounces");

    /** A stat as the game reads it: under its limit, and whole if it counts something. */
    private double seen(String stat, double v) {
        double l = rules.limit(stat, v);
        return COUNTS.contains(stat) ? Math.round(l) : l;
    }

    /**
     * Uplift's own damage: {@code impact} follows the effect's damage factors (Split's -15%), and counts in
     * full only when the launch is the effect's main rune, i.e. its clockwise runes carrying {@code impact} are at least
     * as many as its element runes. Then the effect gets {@link #UPLIFT_MAIN} = 1; otherwise the impact is scaled by
     * the rune's {@code support_impact}.
     */
    private static void impact(Map<String, Double> shapeStats, Map<String, Double> factors,
                               java.util.Collection<List<Node>> modifiers, java.util.Collection<List<Node>> elements) {
        Double impact = shapeStats.get("impact");
        Double support = shapeStats.remove("support_impact");
        if (impact == null) return;
        int lifts = 0, runes = 0;
        for (List<Node> g : modifiers) {
            Node first = g.get(0);
            if (first.def.hasPolarity() && first.def.polarityStats(first.dir).containsKey("impact")) lifts += g.size();
        }
        for (List<Node> g : elements) runes += g.size();
        double v = impact * factors.getOrDefault("damage", 1.0);
        if (lifts >= runes) shapeStats.put(UPLIFT_MAIN, 1.0);
        else v *= support == null ? 1 : support;
        shapeStats.put("impact", v);
    }

    /** Stat set on an effect whose main rune is Uplift; the visuals hit harder. */
    public static final String UPLIFT_MAIN = "uplift_main";

    private void limit(Map<String, Double> stats) {
        stats.replaceAll(rules::limit);
    }

    private Map<String, Double> evaluate(Map<String, StatCurve> curves, double rpm) {
        Map<String, Double> out = new LinkedHashMap<>();
        curves.forEach((k, c) -> out.put(k, c.at(rpm, rules.referenceRpm())));
        return out;
    }

    private static int roundUp(double v) {
        return (int) Math.ceil(v - EPS);
    }

    private static String rpm(double v) {
        return v == Math.rint(v) ? Long.toString((long) v) : String.format(Locale.ROOT, "%.2f", v);
    }
}
