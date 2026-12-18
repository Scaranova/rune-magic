package com.runemagic.gametest;

import com.runemagic.GrimoireItem;
import com.runemagic.ItemIds;
import com.runemagic.ModContent;
import com.runemagic.ModEntities;
import com.runemagic.TrainingDummyEntity;
import com.runemagic.WandGrid;
import com.runemagic.vfx.CastFxServer;
import com.runemagic.vfx.FxBounce;
import com.runemagic.vfx.FxWell;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static com.runemagic.gametest.UpliftGameTests.aimAt;
import static com.runemagic.gametest.UpliftGameTests.blocks;
import static com.runemagic.gametest.UpliftGameTests.cast;
import static com.runemagic.gametest.UpliftGameTests.caster;
import static com.runemagic.gametest.UpliftGameTests.check;
import static com.runemagic.gametest.UpliftGameTests.pig;
import static com.runemagic.gametest.UpliftGameTests.unsink;

/** Gravity Well, Ricochet, the training dummy and the Grimoire. */
@GameTestHolder("runemagic")
@PrefixGameTestTemplate(false)
public final class FeatureGameTests {

    private static final String TEMPLATE = "empty";
    private static final Vec3 SPOT = new Vec3(12.5, 0, 12.5);
    private static final String HOLDING = ". core . / . point . / . earth . / . gravity_well .";
    private static final String CRUSHING = ". core . / . point gravity_well / . earth .";

    private static TrainingDummyEntity dummy(GameTestHelper h, Vec3 at) {
        TrainingDummyEntity d = ModEntities.DUMMY.get().create(h.getLevel());
        d.setPos(h.absoluteVec(at));
        h.getLevel().addFreshEntity(d);
        return d;
    }

    private static List<CustomPacketPayload> listen(ServerPlayer p) {
        List<CustomPacketPayload> got = new ArrayList<>();
        CastFxServer.players = l -> List.of(p);
        CastFxServer.sink = (to, payload) -> got.add(payload);
        return got;
    }

    /** A counter-clockwise well drags everyone near the hit to one spot, holds them, and touches no block. */
    @GameTest(template = TEMPLATE, batch = "feature_well", timeoutTicks = 200)
    public static void aWellGathersTheCrowd(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob hit = pig(h, SPOT), left = pig(h, SPOT.add(-3.2, 0, 1)), right = pig(h, SPOT.add(3.0, 0, 1.5)), far = pig(h, SPOT.add(8.5, 0, 6));
        Vec3 farAt = far.position();
        var before = blocks(h);
        aimAt(h, p, SPOT.add(0, 0.5, 0));
        List<CustomPacketPayload> got = listen(p);
        try {
            cast(h, p, "andesite_wand", HOLDING);
        } finally {
            unsink();
        }
        List<FxWell> wells = got.stream().filter(x -> x instanceof FxWell).map(x -> (FxWell) x).toList();
        check(wells.size() == 1 && !wells.get(0).crush(), "one holding well is shown: " + wells);
        Vec3 heart = wells.get(0).at();
        h.runAfterDelay(30, () -> {
            for (Mob m : List.of(hit, left, right)) {
                double d = m.position().subtract(heart).horizontalDistance();
                check(d < 1.2, "dragged to the heart: still " + d + " away");
            }
            check(far.position().distanceTo(farAt) < 0.3, "out of reach, not moved");
            check(blocks(h).equals(before), "no block changed");
            h.succeed();
        });
    }

    private static final String PLAIN_POINT = ". . core . . / . . point . . / . . earth . .";
    private static final String POWER_POINT = ". . core . . / . . point . . / . . earth power . / . . power power .";

    /** A trap goes off with the Power of the cast that laid it, not of whatever its caster cast since. */
    @GameTest(template = TEMPLATE, batch = "feature_trap_force", timeoutTicks = 200)
    public static void aTrapKeepsTheForceOfItsOwnCast(GameTestHelper h) {
        trapForce(h, ". . core . . / . . trap . . / . . frost . .", POWER_POINT, false);
    }

    /** And the other way round: a plain cast afterwards does not take the trap's Power away. */
    @GameTest(template = TEMPLATE, batch = "feature_trap_force_power", timeoutTicks = 200)
    public static void aPowerTrapKeepsItsForceAfterAPlainCast(GameTestHelper h) {
        trapForce(h, ". . core . . / . . trap . . / . . frost power . / . . power power .", PLAIN_POINT, true);
    }

    private static void trapForce(GameTestHelper h, String trapSpell, String after, boolean forceful) {
        ServerPlayer p = caster(h);
        aimAt(h, p, SPOT);
        List<CustomPacketPayload> got = listen(p);
        cast(h, p, "brass_wand", trapSpell);
        // the trap lies at the end of its range, not at the aim
        Vec3 trap = got.stream().filter(x -> x instanceof com.runemagic.vfx.TrapFx).map(x -> ((com.runemagic.vfx.TrapFx) x).at()).findFirst().orElse(null);
        check(trap != null, "the trap is shown to its owner: " + got);
        h.runAfterDelay(10, () -> {
            cast(h, p, "brass_wand", after);
            got.clear();
        });
        h.runAfterDelay(50, () -> pig(h, h.relativeVec(trap)));
        h.runAfterDelay(90, () -> {
            unsink();
            List<com.runemagic.vfx.FxImpact> all = new ArrayList<>();
            for (CustomPacketPayload x : got) {
                if (x instanceof com.runemagic.vfx.FxImpact i) all.add(i);
                if (x instanceof com.runemagic.vfx.FxBundle b) all.addAll(b.impacts());
            }
            List<com.runemagic.vfx.FxImpact> frost = all.stream().filter(i -> i.effect().elements().stream().anyMatch(e -> e.id().endsWith("frost"))).toList();
            check(!frost.isEmpty(), "the trap went off: " + all);
            for (var i : frost) check(i.effect().stat(com.runemagic.vfx.FxEffect.FORCE_STAT, 0) > 0 == forceful, "the trap's own force: " + i.effect());
            h.succeed();
        });
    }

    /** A Cone that finds nobody opens its well on this side of the wall it meets. */
    @GameTest(template = TEMPLATE, batch = "feature_well_wall", timeoutTicks = 100)
    public static void aWellStaysOnThisSideOfTheWall(GameTestHelper h) {
        ServerPlayer p = caster(h);
        for (int x = 8; x <= 17; x++) for (int y = 1; y <= 6; y++) h.setBlock(x, y, 8, net.minecraft.world.level.block.Blocks.STONE);
        List<CustomPacketPayload> got = listen(p);
        try {
            cast(h, p, "andesite_wand", ". core . / . cone gravity_well / . earth .");
        } finally {
            unsink();
        }
        List<FxWell> wells = got.stream().filter(x -> x instanceof FxWell).map(x -> (FxWell) x).toList();
        double wall = h.absoluteVec(new Vec3(0, 0, 8)).z;
        check(wells.size() == 1 && wells.get(0).at().z < wall, "before the wall at " + wall + ": " + wells);
        h.succeed();
    }

    /** A massive Brass template keeps its rank on a Grimoire page. */
    @GameTest(template = TEMPLATE, batch = "feature_grimoire_massive")
    public static void aMassiveBrassSpellIsMassiveInTheGrimoire(GameTestHelper h) {
        int seen = 0;
        for (var t : com.runemagic.RuneData.extras().templates()) {
            if (!t.massive() || !t.wand().equals("runemagic:brass")) continue;
            var grid = com.runemagic.engine.Grid.parse(String.join("\n", t.grid()), "runemagic");
            check(com.runemagic.RuneData.isMassiveTemplate("runemagic:grimoire", grid), t.id());
            check(!com.runemagic.RuneData.isMassiveTemplate("runemagic:ward", grid), t.id() + " on a Ward Wand");
            seen++;
        }
        check(seen > 0, "no massive Brass template");
        h.succeed();
    }

    /** A clockwise well ends in an implosion whose damage the dummy credits to the Gravity Well. */
    @GameTest(template = TEMPLATE, batch = "feature_crush", timeoutTicks = 200)
    public static void aClockwiseWellImplodes(GameTestHelper h) {
        ServerPlayer p = caster(h);
        TrainingDummyEntity d = dummy(h, SPOT);
        aimAt(h, p, SPOT.add(0, 1, 0));
        cast(h, p, "andesite_wand", CRUSHING);
        double now = d.total();
        check(now > 0 && d.from("runemagic:gravity_well") == 0, "only the earth has hit yet: " + now);
        h.runAfterDelay(45, () -> {
            double crush = d.from("runemagic:gravity_well");
            check(crush > 17 && crush < 19, "the implosion's 12, x1.5 for the size of the spell: " + crush);
            check(Math.abs(d.total() - crush - d.from("runemagic:earth")) < 0.01, "the rows add up to the total");
            h.succeed();
        });
    }

    /** A bolt meets a wall, comes back off it and hits harder; without the rune it stops there. */
    @GameTest(template = TEMPLATE, batch = "feature_ricochet", timeoutTicks = 200)
    public static void aBoltBouncesOffAWall(GameTestHelper h) {
        ServerPlayer p = caster(h);
        for (int x = 8; x <= 20; x++) for (int y = 0; y <= 4; y++) h.setBlock(new BlockPos(x, y, 15), Blocks.STONE);
        // aimed at (15.5, 15) from (12.5, 4.5), the mirrored way passes x = 17.5 at z = 8
        TrainingDummyEntity d = dummy(h, new Vec3(17.5, 0, 8));
        var before = blocks(h);
        Vec3 eye = p.getEyePosition(), wall = h.absoluteVec(new Vec3(15.5, 0, 15));
        p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, new Vec3(wall.x, eye.y - 0.2, wall.z));
        cast(h, p, "andesite_wand", ". core . / . point . / . fire .");
        check(d.total() == 0, "the plain bolt stops at the wall");
        List<CustomPacketPayload> got = listen(p);
        cast(h, p, "andesite_wand", ". core . / . point ricochet / . fire .");
        h.runAfterDelay(12, () -> {
            unsink();
            check(got.stream().filter(x -> x instanceof FxBounce).count() == 1, "one bounce shown");
            double fire = d.from("runemagic:fire"), extra = d.from("runemagic:ricochet");
            check(fire > 0 && Math.abs(extra - fire * 0.25) < 0.01, "a quarter more after one bounce: fire " + fire + ", ricochet " + extra);
            check(blocks(h).equals(before), "no block changed");
            h.succeed();
        });
    }

    /** An artillery shell hops on the ground before it bursts. */
    @GameTest(template = TEMPLATE, batch = "feature_shell", timeoutTicks = 300)
    public static void aShellBounces(GameTestHelper h) {
        ServerPlayer p = caster(h);
        aimAt(h, p, SPOT);
        var before = blocks(h);
        List<CustomPacketPayload> got = listen(p);
        cast(h, p, "artillery_wand", ". . core . . / . . sphere ricochet . / . . fire . .");
        h.runAfterDelay(120, () -> {
            unsink();
            long n = got.stream().filter(x -> x instanceof FxBounce).count();
            check(n == 2, "two bounces: " + n);
            check(blocks(h).equals(before), "no block changed");
            h.succeed();
        });
    }

    /** The dummy survives anything, shows how high it was thrown and goes back to its place. */
    @GameTest(template = TEMPLATE, batch = "feature_dummy", timeoutTicks = 400)
    public static void theDummyMeasuresAndReturns(GameTestHelper h) {
        ServerPlayer p = caster(h);
        TrainingDummyEntity d = dummy(h, SPOT);
        h.runAfterDelay(5, () -> {
            aimAt(h, p, SPOT);
            cast(h, p, "andesite_wand", ". core . / . pillar uplift / . earth .");
        });
        h.runAfterDelay(200, () -> {
            check(d.isAlive() && d.getHealth() == d.getMaxHealth(), "alive and whole");
            check(d.from("runemagic:uplift") > 0 && d.from("runemagic:earth") > 0, "both runes are credited");
            check(d.from(TrainingDummyEntity.FALL) > 0, "so is the fall: " + d.report());
            check(d.report().getFloat("lift") > 2.5, "it says how high it went: " + d.report().getFloat("lift"));
            check(d.position().distanceTo(h.absoluteVec(SPOT)) < 0.3, "back in its place: " + d.position());
            d.hurt(h.getLevel().damageSources().generic(), 5000);
            check(d.isAlive() && !d.isRemoved(), "nothing kills it");
            d.hurt(h.getLevel().damageSources().genericKill(), Float.MAX_VALUE);
            check(d.isRemoved(), "except /kill");
            h.succeed();
        });
    }

    /** Four pages, four spells: turning keeps every rune where it was, and free runes stay marked as free. */
    @GameTest(template = TEMPLATE, batch = "feature_grimoire", timeoutTicks = 100)
    public static void theGrimoireTurnsItsPages(GameTestHelper h) {
        ServerPlayer p = caster(h);
        TrainingDummyEntity d = dummy(h, SPOT);
        aimAt(h, p, SPOT.add(0, 1, 0));
        ItemStack book = cast(h, p, ItemIds.GRIMOIRE, ". . core . . / . . point . . / . . fire . .");
        check(d.from("runemagic:fire") > 0, "page one casts fire");
        WandGrid first = book.get(ModContent.GRID.get());
        book.set(ModContent.CREATIVE_RUNES.get(), true);
        GrimoireItem.open(book, 2);
        check(book.get(ModContent.GRID.get()) == null && !book.has(ModContent.CREATIVE_RUNES.get()), "page three is blank");
        WandGrid third = new WandGrid(first.width(), first.height(),
                first.cells().stream().map(x -> x.equals("runemagic:fire") ? "runemagic:frost" : x).toList());
        book.set(ModContent.GRID.get(), third);
        GrimoireItem.open(book, 7);
        GrimoireItem.open(book, -1);
        check(GrimoireItem.pages(book).current() == 2, "no such page: nothing happens");
        com.runemagic.WandItem.reset();
        check(((GrimoireItem) book.getItem()).castNow(p, book) && d.from("runemagic:frost") > 0, "page three casts frost");
        GrimoireItem.open(book, 0);
        check(first.equals(book.get(ModContent.GRID.get())) && book.has(ModContent.CREATIVE_RUNES.get()), "page one is as it was, runes still free");
        check(third.equals(GrimoireItem.page(book, 2)) && GrimoireItem.page(book, 1) == null, "page three is kept, page two was never written");
        // saved and loaded, nothing is lost
        var ops = h.getLevel().registryAccess();
        ItemStack again = ItemStack.parseOptional(ops, (net.minecraft.nbt.CompoundTag) book.save(ops));
        check(ItemStack.isSameItemSameComponents(book, again), "the pages survive a save");
        h.succeed();
    }
}
