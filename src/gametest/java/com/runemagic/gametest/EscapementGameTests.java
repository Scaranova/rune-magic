package com.runemagic.gametest;

import com.runemagic.vfx.CastFxServer;
import com.runemagic.vfx.FxBundle;
import com.runemagic.vfx.FxEffect;
import com.runemagic.vfx.FxImpact;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static com.runemagic.gametest.UpliftGameTests.aimAt;
import static com.runemagic.gametest.UpliftGameTests.cast;
import static com.runemagic.gametest.UpliftGameTests.caster;
import static com.runemagic.gametest.UpliftGameTests.check;
import static com.runemagic.gametest.UpliftGameTests.pig;
import static com.runemagic.gametest.UpliftGameTests.unsink;

/** The Escapement: beats from the wand, beats at the impact, and the limits on both. */
@GameTestHolder("runemagic")
@PrefixGameTestTemplate(false)
public final class EscapementGameTests {

    private static final String TEMPLATE = "empty";
    private static final Vec3 SPOT = new Vec3(12.5, 0, 12.5), ASIDE = new Vec3(7.5, 0, 13.5);
    /** Frost, whose hits alone change the health (no burning between beats). */
    private static final String RAYS = ". core . / . escapement . / . line . / . shaft . / . frost . / . . .";
    private static final String AT_IMPACT = ". . core . . / . . point earth . / . . escapement . . / . . sphere frost . / . . . . .";

    private static Mob still(GameTestHelper h, Vec3 at) {
        Mob m = pig(h, at);
        m.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        return m;
    }

    /** Ticks (from the first hit) at which the health dropped. */
    private static List<Long> drops(GameTestHelper h, Mob m) {
        List<Long> out = new ArrayList<>();
        float[] hp = {m.getHealth()};
        h.onEachTick(() -> {
            if (m.getHealth() < hp[0] - 1e-3) out.add(h.getTick());
            hp[0] = m.getHealth();
        });
        return out;
    }

    /** This caster's impacts: the last beats of an earlier test may still be falling. */
    private static List<FxImpact> impacts(List<CustomPacketPayload> got, ServerPlayer p) {
        List<FxImpact> out = new ArrayList<>();
        for (CustomPacketPayload x : got) if (x instanceof FxBundle b) b.impacts().stream().filter(i -> i.caster() == p.getId()).forEach(out::add);
        return out;
    }

    @GameTest(template = TEMPLATE, batch = "escapement_wand", timeoutTicks = 120)
    public static void raysLeaveTheWandOneAfterAnotherAndFollowTheAim(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob first = still(h, SPOT), second = still(h, ASIDE);
        List<Long> a = drops(h, first), b = drops(h, second);
        aimAt(h, p, SPOT.add(0, 0.5, 0));
        cast(h, p, "andesite_wand", RAYS);
        h.runAfterDelay(30, () -> {
            check(a.size() == 3 && b.isEmpty(), "three rays so far, all on the first: " + a + b);
            aimAt(h, p, ASIDE.add(0, 0.5, 0));
        });
        h.runAfterDelay(70, () -> {
            check(a.size() == 3 && b.size() == 2, "the last two follow the aim: " + a + b);
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "escapement_silence", timeoutTicks = 120)
    public static void beatsStopWithTheirCaster(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob m = still(h, SPOT);
        List<Long> a = drops(h, m);
        aimAt(h, p, SPOT.add(0, 0.5, 0));
        cast(h, p, "andesite_wand", RAYS);
        h.runAfterDelay(15, () -> p.discard());
        h.runAfterDelay(70, () -> {
            check(a.size() == 2, "nothing after the caster left: " + a);
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "escapement_impact", timeoutTicks = 140)
    public static void clockwiseItBeatsWhereTheSpellLanded(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob m = still(h, SPOT);
        List<Long> a = drops(h, m);
        aimAt(h, p, SPOT.add(0, 0.5, 0));
        List<CustomPacketPayload> got = new ArrayList<>();
        CastFxServer.players = l -> List.of(p);
        CastFxServer.sink = (to, x) -> got.add(x);
        cast(h, p, "brass_wand", AT_IMPACT);
        // looking away changes nothing
        aimAt(h, p, ASIDE.add(0, 0.5, 0));
        h.runAfterDelay(90, () -> {
            unsink();
            check(a.size() == 6, "the Point and five beats: " + a);
            List<FxImpact> all = impacts(got, p);
            List<FxImpact> wheels = all.stream().filter(i -> i.effect().shape().equals(FxEffect.CLOCK_SHAPE)).toList();
            check(wheels.size() == 1 && wheels.get(0).effect().stat(FxEffect.CLOCK_STAT, 0) == 5, "one wheel is announced: " + wheels);
            check(wheels.get(0).end().distanceTo(m.position()) < 2, "where it beats: " + wheels.get(0).end());
            List<FxImpact> beats = all.stream().filter(i -> i.reaction().isEmpty() && i.effect().stat(FxEffect.BEAT_STAT, 0) > 0).toList();
            check(beats.size() == 5, "each beat is numbered: " + beats);
            for (FxImpact i : beats) check(i.end().distanceTo(m.position()) < 2, "on the spot, not where the caster looks now: " + i.end());
            h.succeed();
        });
    }

    /** Many strong beats cannot pass the wand's cap. */
    @GameTest(template = TEMPLATE, batch = "escapement_cap", timeoutTicks = 140)
    public static void allBeatsShareTheWandsCap(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob m = still(h, SPOT);
        aimAt(h, p, SPOT.add(0, 0.5, 0));
        float hp = m.getHealth();
        var wand = com.runemagic.RuneData.server().wand("runemagic:andesite");
        var grid = com.runemagic.engine.Grid.parse(RAYS.replace(" / ", "\n"), "runemagic");
        var spell = new com.runemagic.engine.SpellCompiler(com.runemagic.RuneData.server()).compile(grid, wand).spell();
        // the same spell hitting thirty times as hard
        var e = spell.effects().get(0);
        var strong = e.elements().stream().map(x -> {
            var stats = new java.util.HashMap<>(x.stats());
            stats.computeIfPresent("damage", (k, v) -> v * 30);
            return new com.runemagic.engine.Spell.ElementEffect(x.elementId(), x.polarity(), x.count(), x.strength(), stats, x.cells(), x.rpm());
        }).toList();
        com.runemagic.SpellCaster.cast(p, new com.runemagic.engine.Spell.Stage(spell.origin(), List.of(
                new com.runemagic.engine.Spell.Effect(e.cell(), e.shapeId(), e.rpm(), e.stats(), strong, e.triggers()))), wand);
        h.runAfterDelay(70, () -> {
            double lost = hp - m.getHealth();
            check(Math.abs(lost - wand.damageCap()) < 0.1, "held at the wand's cap " + wand.damageCap() + ": " + lost);
            h.succeed();
        });
    }

    /** Columns that rise after a warning still belong to their own beat; three copies of a Split start as many clocks at most. */
    @GameTest(template = TEMPLATE, batch = "escapement_pillar", timeoutTicks = 160)
    public static void everyColumnOfAJackhammerStrikesButItThrowsOnlyNowAndThen(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob m = pig(h, SPOT);
        m.setNoAi(false);
        m.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        m.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        List<Long> a = drops(h, m), up = new ArrayList<>();
        double[] v = {0};
        h.onEachTick(() -> {
            double y = m.getDeltaMovement().y;
            if (y > v[0] + 0.3 && y > 0.45) up.add(h.getTick());
            v[0] = y;
        });
        aimAt(h, p, SPOT.add(0, 0.5, 0));
        cast(h, p, "brass_wand", ". . core . . / . . point earth . / . . escapement . . / . . pillar earth . / . . uplift . .");
        h.runAfterDelay(110, () -> {
            check(a.size() >= 4, "columns hit beat after beat: " + a);
            check(up.size() >= 1 && up.size() <= 3, "thrown a few times, not at each of five beats: " + up);
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "escapement_trap", timeoutTicks = 200)
    public static void aTrapStartsItsClockWhenItSprings(GameTestHelper h) {
        ServerPlayer p = caster(h);
        aimAt(h, p, SPOT);
        List<CustomPacketPayload> got = new ArrayList<>();
        CastFxServer.players = l -> List.of(p);
        CastFxServer.sink = (to, x) -> got.add(x);
        cast(h, p, "brass_wand", AT_IMPACT.replace("point", "trap"));
        Vec3 trap = got.stream().filter(x -> x instanceof com.runemagic.vfx.TrapFx).map(x -> ((com.runemagic.vfx.TrapFx) x).at()).findFirst().orElseThrow();
        // the listener is added now: one added from inside a scheduled step makes the step run twice
        Mob[] prey = {null};
        List<Long> a = new ArrayList<>();
        float[] hp = {0};
        h.onEachTick(() -> {
            if (prey[0] == null) return;
            if (prey[0].getHealth() < hp[0] - 1e-3) a.add(h.getTick());
            hp[0] = prey[0].getHealth();
        });
        h.runAfterDelay(40, () -> {
            check(impacts(got, p).isEmpty(), "nothing beats before someone comes: " + impacts(got, p));
            prey[0] = still(h, h.relativeVec(trap));
            hp[0] = prey[0].getHealth();
        });
        h.runAfterDelay(130, () -> {
            unsink();
            check(a.size() == 6, "the trap and five beats: " + a);
            h.succeed();
        });
    }

    /** Split copies that land on one spot share a clock. */
    @GameTest(template = TEMPLATE, batch = "escapement_split", timeoutTicks = 140)
    public static void copiesOnOneSpotShareOneClock(GameTestHelper h) {
        ServerPlayer p = caster(h);
        still(h, CLOSE);
        aimAt(h, p, CLOSE.add(0, 0.5, 0));
        List<CustomPacketPayload> got = new ArrayList<>();
        CastFxServer.players = l -> List.of(p);
        CastFxServer.sink = (to, x) -> got.add(x);
        cast(h, p, "brass_wand", ". . core . . / . split cone storm . / . . escapement . . / . . sphere frost . / . . . . .");
        h.runAfterDelay(90, () -> {
            unsink();
            long n = impacts(got, p).stream().filter(i -> i.reaction().isEmpty() && i.effect().stat(FxEffect.BEAT_STAT, 0) > 0).count();
            check(n == 5, "one clock for both copies: " + n);
            h.succeed();
        });
    }

    /** Absorption is refilled whenever it is given: a burst must not be five shields. */
    @GameTest(template = TEMPLATE, batch = "escapement_shield", timeoutTicks = 120)
    public static void aBurstGivesOneShield(GameTestHelper h) {
        ServerPlayer p = caster(h);
        still(h, SPOT);
        aimAt(h, p, SPOT.add(0, 0.5, 0));
        cast(h, p, "brass_wand", ". . core . . / . . escapement . . / . . line . . / . . earth . .");
        float given = p.getAbsorptionAmount();
        check(given > 0, "the first beat shields");
        p.setAbsorptionAmount(0);
        h.runAfterDelay(70, () -> {
            check(p.getAbsorptionAmount() == 0, "no other beat does: " + p.getAbsorptionAmount());
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "escapement_blink", timeoutTicks = 120)
    public static void aBurstBlinksOnce(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob m = still(h, SPOT);
        aimAt(h, p, SPOT.add(0, 0.5, 0));
        Vec3 from = p.position();
        List<Long> a = drops(h, m);
        cast(h, p, "brass_wand", ". . core . . / . . point earth . / . . escapement . . / . . sphere void . / . . . . .");
        Vec3[] after = {null};
        h.runAfterDelay(16, () -> after[0] = p.position());
        h.runAfterDelay(80, () -> {
            check(a.size() >= 5, "every beat hits: " + a);
            check(after[0].distanceTo(from) > 1, "the caster blinked: " + after[0].distanceTo(from));
            check(p.position().distanceTo(after[0]) < 0.5, "and only once: " + p.position().distanceTo(after[0]));
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "escapement_throw", timeoutTicks = 120)
    public static void aBurstFromTheCoreDoesNotThrowTwiceInARow(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob m = pig(h, SPOT);
        m.setNoAi(false);
        m.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        aimAt(h, p, SPOT.add(0, 0.5, 0));
        cast(h, p, "brass_wand", ". . core . . / . . escapement . . / . . pillar earth . / . . shaft . . / . . uplift . .");
        List<Long> up = new ArrayList<>();
        double[] v = {0};
        h.onEachTick(() -> {
            double y = m.getDeltaMovement().y;
            if (y > v[0] + 0.3 && y > 0.45) up.add(h.getTick());
            v[0] = y;
        });
        h.runAfterDelay(90, () -> {
            check(!up.isEmpty(), "it throws");
            for (int i = 1; i < up.size(); i++) check(up.get(i) - up.get(i - 1) >= 29, "a throw every 30 ticks at most: " + up);
            h.succeed();
        });
    }

    /** The drone fires the beats itself, in each volley it was paid for. */
    @GameTest(template = TEMPLATE, batch = "escapement_drone", timeoutTicks = 330)
    public static void aDroneBeatsInEveryVolley(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob husk = h.spawn(net.minecraft.world.entity.EntityType.HUSK, SPOT);
        husk.setNoAi(true);
        husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
        husk.setHealth(500);
        husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        List<Long> a = drops(h, husk);
        aimAt(h, p, ASIDE.add(0, 0.5, 0));
        cast(h, p, "sentinel_wand", ". . core . . / . . escapement . . / . . point . . / . . shaft frost .");
        h.runAfterDelay(300, () -> {
            check(a.size() == 20, "four volleys of five beats: " + a.size() + " " + a + " honey " + com.runemagic.WandItem.mana(p.getMainHandItem()) + " husk " + husk.getHealth() + " " + husk.isAlive() + " " + husk.position().distanceTo(h.absoluteVec(SPOT)));
            check(h.getLevel().getEntitiesOfClass(com.runemagic.DroneEntity.class, h.getBounds().inflate(8)).isEmpty(), "then the drone leaves");
            h.succeed();
        });
    }

    /** A charged blow goes on beating in the creature it struck. */
    @GameTest(template = TEMPLATE, batch = "escapement_blade", timeoutTicks = 140)
    public static void aChargedBlowGoesOnBeating(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob m = still(h, CLOSE);
        List<Long> a = drops(h, m);
        cast(h, p, "blade_wand", ". core . / . escapement . / . point . / . shaft frost");
        h.runAfterDelay(20, () -> {
            check(a.isEmpty(), "nothing before the blow: " + a);
            m.hurt(h.getLevel().damageSources().playerAttack(p), 1);
        });
        h.runAfterDelay(100, () -> {
            check(a.size() == 6, "the blow and five beats: " + a);
            h.succeed();
        });
    }

    private static final Vec3 CLOSE = new Vec3(12.5, 0, 6.5);
}
