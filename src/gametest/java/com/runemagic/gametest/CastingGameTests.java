package com.runemagic.gametest;

import com.mojang.authlib.GameProfile;
import com.runemagic.SpellCaster;
import com.runemagic.Config;
import com.runemagic.ModContent;
import com.runemagic.Net;
import com.runemagic.RuneData;
import com.runemagic.vfx.ChargeFx;
import com.runemagic.vfx.CastFxServer;
import com.runemagic.WandGrid;
import com.runemagic.WandItem;
import com.runemagic.engine.CompileResult;
import com.runemagic.engine.CrowdControl;
import com.runemagic.engine.Grid;
import com.runemagic.engine.SpellCompiler;
import com.runemagic.engine.SpellError;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Casts through {@link WandItem#use} on a real server level and asserts exact outcomes, so a cast that silently
 * does nothing fails. Grids are written row by row, pieces separated by spaces, "." for an empty cell.
 */
@GameTestHolder("runemagic")
@PrefixGameTestTemplate(false)
public final class CastingGameTests {

    private static final String TEMPLATE = "runemagic:empty";
    private static final String ANDESITE = "andesite_wand";
    private static final int FULL_MANA = 1000;
    private static final float PIG_HEALTH = 100;
    /** Caster's feet, relative to the structure. The caster looks along +Z. */
    private static final Vec3 CASTER = new Vec3(12.5, 2, 8.5);
    private static final double EYE = 1.62, PIG_HALF = 0.45;

    private static final String FIRE_CW = ". core . / . point . / . fire . / . . . / . . . / . . .";
    private static final String AFTER_DELAY = ". core . / . point fire / . after_delay . / . sphere . / . fire . / . . .";
    private static final String HEAVY = ". core . / . point fire / . on_hit . / . sphere . / . fire . / . . .";
    private static final String OVERCHARGED = ". core . / echo pillar split / . fire . / power storm power / . zenith . / . . .";
    private static final String FROST_CCW = ". core . / . point . / . shaft . / . frost . / . . . / . . .";

    // ---- one test per rune (and per polarity for elements) ----

    private record Case(String name, String grid, int honey, Consumer<Scene> arrange, Consumer<Scene> check) {
    }

    private static List<Case> cases() {
        List<Case> c = new ArrayList<>();
        c.add(new Case("point", FIRE_CW, 9, s -> { s.pig(0, 3); s.pig(4, 3); }, s -> { s.lost(0, 8); s.lost(1, 0); }));
        c.add(new Case("fire_cw", FIRE_CW, 9, s -> s.pig(0, 3), s -> {
            s.lost(0, 8);
            s.check(s.pig(0).getRemainingFireTicks() == 60, "burns for 60 ticks");
        }));
        c.add(new Case("fire_ccw", ". core . / . point . / . shaft . / . fire . / . . . / . . .", 9, s -> {
            s.pig(0, 3).igniteForSeconds(5);
        }, s -> {
            s.lost(0, 0);
            s.check(s.pig(0).getRemainingFireTicks() <= 0, "fire is put out");
            s.slowed(0, 0, 80);
        }));
        c.add(new Case("frost_cw", ". core . / . point . / . frost . / . . . / . . . / . . .", 8, s -> s.pig(0, 3), s -> { s.lost(0, 5); s.slowed(0, 1, 80); }));
        c.add(new Case("frost_ccw", FROST_CCW, 8, s -> s.pig(0, 3), s -> { s.lost(0, 0); s.slowed(0, 6, 40); }));
        c.add(new Case("storm_cw", ". core . / . point . / . storm . / . . . / . . . / . . .", 9, s -> { s.pig(0, 3); s.pig(1.5, 3); s.pig(-2.5, 3); s.pig(3.5, 3); },
                s -> { s.lost(0, 6); s.lost(1, 3); s.lost(2, 3); s.lost(3, 0); }));
        c.add(new Case("storm_ccw", ". core . / . point . / . shaft . / . storm . / . . . / . . .", 9, s -> s.pig(0, 3), s -> {
            s.lost(0, 4);
            s.check(s.pig(0).getDeltaMovement().z < -0.01, "pulled towards the caster");
        }));
        // Life on a Point: 4 HP, or 5 drained, and 12 % more from their synergy (Steady Hand)
        c.add(new Case("life_cw", ". core . / . point . / . life . / . . . / . . . / . . .", 8, s -> s.pig(0, 3), s -> s.lost(0, -4.48f)));
        c.add(new Case("life_ccw", ". core . / . point . / . shaft . / . life . / . . . / . . .", 8, s -> { s.pig(0, 3); s.caster.setHealth(10); }, s -> {
            s.lost(0, 5.6f);
            s.near(s.caster.getHealth(), 15.6f, "caster heals by the damage drained");
        }));
        c.add(new Case("cone", ". core . / . cone . / . fire . / . . . / . . . / . . .", 10, s -> { s.pig(0, 3); s.pig(0.6, 4); s.pig(0, -3); s.pig(4, 1); },
                s -> { s.lost(0, 8); s.lost(1, 8); s.lost(2, 0); s.lost(3, 0); }));
        c.add(new Case("sphere", ". core . / . sphere . / . fire . / . . . / . . . / . . .", 11, s -> { s.pig(0, 2); s.pig(0, -2); s.pig(0, 6); },
                s -> { s.lost(0, 8); s.lost(1, 8); s.lost(2, 0); }));
        c.add(new Case("on_hit", ". core . / . point fire / . on_hit . / . sphere . / . fire . / . . .", 23, s -> { s.pig(0, 3); s.pig(2, 3); s.pig(7, 3); },
                s -> { s.lost(0, 16); s.lost(1, 8); s.lost(2, 0); }));
        c.add(new Case("on_hit_miss", ". core . / . point fire / . on_hit . / . sphere . / . fire . / . . .", 23, s -> s.pig(2, 3), s -> s.lost(0, 0)));
        c.add(new Case("power", ". core . / . point power / . fire . / . . . / . . . / . . .", 14, s -> s.pig(0, 3), s -> s.lost(0, 10)));
        c.add(new Case("shaft", ". core . / . point . / . shaft . / . shaft . / . fire . / . . .", 9, s -> s.pig(0, 3), s -> s.lost(0, 0)));
        c.add(new Case("large_cog_double", ". core . / . large_cog_double . / . point . / . shaft . / . fire . / . . .", 10, s -> s.pig(0, 3),
                s -> s.lost(0, (float) (8 * Math.pow(2, -0.7)))));
        c.add(new Case("large_cog_half", ". core . / . large_cog_half . / . point . / . shaft . / . fire . / . . .", 10, s -> s.pig(0, 3),
                s -> s.lost(0, (float) (8 * Math.pow(0.5, -0.7)))));
        // ---- M2 runes ----
        c.add(new Case("line", ". core . / . line . / . fire . / . . . / . . . / . . .", 10, s -> { s.pig(0, 3); s.pig(0, 6); s.pig(2, 3); },
                s -> { s.lost(0, 8); s.lost(1, 8); s.lost(2, 0); }));
        c.add(new Case("chain", ". core . / . chain . / . fire . / . . . / . . . / . . .", 12, s -> { s.pig(0, 3); s.pig(2, 3); s.pig(9, 3); },
                s -> { s.lost(0, 8); s.lost(1, 6.4f); s.lost(2, 0); }));
        c.add(new Case("trap_arming", ". core . / . trap . / . fire . / . . . / . . . / . . .", 11, s -> s.pig(0, 5), s -> s.lost(0, 0)));
        c.add(new Case("earth_cw", ". core . / . point . / . earth . / . . . / . . . / . . .", 9, s -> s.pig(0, 3), s -> s.lost(0, 4)));
        c.add(new Case("earth_ccw", ". core . / . point . / . shaft . / . earth . / . . . / . . .", 9, s -> s.pig(0, 3), s -> {
            s.lost(0, 0);
            s.check(s.caster.hasEffect(MobEffects.ABSORPTION), "the caster is shielded");
            s.check(s.pig(0).hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "the target is slowed");
        }));
        c.add(new Case("void_cw", ". core . / . point . / . void . / . . . / . . . / . . .", 10, s -> s.pig(0, 3), s -> {
            s.lost(0, 5);
            s.check(s.caster.getZ() > s.h.absoluteVec(CASTER).z + 2, "the caster blinked forward, at z " + s.caster.getZ());
        }));
        c.add(new Case("void_ccw", ". core . / . point . / . shaft . / . void . / . . . / . . .", 10, s -> s.pig(0, 3), s -> {
            s.lost(0, 0);
            s.check(s.pig(0).getDeltaMovement().z < -0.01, "pulled towards the caster");
            s.check(SpellCaster.silenced(s.pig(0)), "silenced");
        }));
        c.add(new Case("range", ". core . / . cone range / . fire . / . . . / . . . / . . .", 13, s -> s.pig(0, 7), s -> s.lost(0, 8)));
        c.add(new Case("duration", ". core . / . point duration / . fire . / . . . / . . . / . . .", 13, s -> s.pig(0, 3), s -> {
            s.lost(0, 8);
            s.check(s.pig(0).getRemainingFireTicks() == 72, "burns 3.6 s, got " + s.pig(0).getRemainingFireTicks());
        }));
        c.add(new Case("split", ". core . / . point split / . fire . / . . . / . . . / . . .", 16, s -> s.pig(0, 3),
                s -> s.lost(0, 6.8f))); // both copies reach the pig, which is hit once
        c.add(new Case("echo_first", ". core . / . point echo / . fire . / . . . / . . . / . . .", 24, s -> s.pig(0, 3), s -> s.lost(0, 8)));
        c.add(new Case("after_delay_first", AFTER_DELAY, 22, s -> s.pig(0, 3), s -> s.lost(0, 8)));
        // The cone (6 blocks, 45 degrees) misses the pig; its sphere at the cone's end reaches it.
        c.add(new Case("on_expiry", ". core . / . cone fire / . on_expiry . / . sphere . / . fire . / . . .", 23, s -> s.pig(2.8, 6), s -> s.lost(0, 8)));
        c.add(new Case("on_redstone_unpowered", ". core . / . point fire / . on_redstone . / . sphere . / . fire . / . . .", 22, s -> s.pig(0, 3),
                s -> s.lost(0, 8)));
        return c;
    }

    @GameTestGenerator
    public static Collection<TestFunction> runes() {
        List<TestFunction> out = new ArrayList<>();
        for (Case c : cases()) {
            out.add(new TestFunction("runes", "rune_" + c.name, TEMPLATE, 200, 0, true, h -> {
                Scene s = new Scene(h);
                c.arrange.accept(s);
                Map<BlockPos, BlockState> before = s.blocks();
                s.cast(ANDESITE, c.grid, FULL_MANA, true);
                s.check(FULL_MANA - WandItem.mana(s.wand) == c.honey, "honey drained " + (FULL_MANA - WandItem.mana(s.wand)) + ", expected " + c.honey);
                CompileResult r = s.compile(ANDESITE, c.grid);
                s.check(c.honey == (r.stress() + 3) / 4, "honey is ceil(stress/4)");
                for (int i = 0; i < s.pigs.size(); i++) {
                    s.check(PIG_HEALTH - s.pig(i).getHealth() <= Config.MAX_DAMAGE_PER_CAST.get(), "damage within the cap");
                }
                c.check.accept(s);
                s.check(before.equals(s.blocks()), "no block changed on the cast tick");
                // Again once burning and effects have had time to act.
                h.runAfterDelay(100, () -> {
                    s.check(before.equals(s.blocks()), "no block changed 100 ticks later");
                    h.succeed();
                });
            }));
        }
        return out;
    }

    /** A new piece in the datapack must come with a test here. */
    @GameTest(template = "empty")
    public static void everyPieceIsCovered(GameTestHelper h) {
        Set<String> used = new TreeSet<>();
        for (Case c : cases()) {
            for (String p : c.grid.split("[ /]+")) {
                if (!p.equals(".") && !p.equals("core")) used.add("runemagic:" + p);
            }
        }
        // Pillar, Uplift and Zenith act after a delay or on launch, not in this table's instant checks:
        // see UpliftGameTests, ZenithGameTests, FeatureGameTests and EscapementGameTests
        used.addAll(Set.of("runemagic:pillar", "runemagic:uplift", "runemagic:zenith",
                "runemagic:gravity_well", "runemagic:ricochet", "runemagic:escapement"));
        Set<String> loaded = new TreeSet<>(RuneData.server().pieces().keySet());
        loaded.remove(Grid.CORE_ID);
        if (!used.equals(loaded)) h.fail("pieces loaded " + loaded + " but tested " + used);
        h.succeed();
    }

    // ---- safeguards ----

    @GameTest(template = "empty")
    public static void damageIsCapped(GameTestHelper h) {
        Scene s = new Scene(h);
        s.pig(0, 3);
        double cap = Config.MAX_DAMAGE_PER_CAST.get();
        try {
            Config.MAX_DAMAGE_PER_CAST.set(2.0);
            s.cast(ANDESITE, FIRE_CW, FULL_MANA, true);
        } finally {
            Config.MAX_DAMAGE_PER_CAST.set(cap);
        }
        s.near(PIG_HEALTH - s.pig(0).getHealth(), 2f, "held at the cap");
        h.succeed();
    }

    /** Two hits on one target in one cast (shape + on-hit stage) share a single cap. */
    @GameTest(template = "empty")
    public static void capAppliesToTheSumOfStages(GameTestHelper h) {
        Scene s = new Scene(h);
        s.pig(0, 3);
        String grid = ". core . / . point fire / . on_hit . / . sphere . / . fire . / . . .";
        double cap = Config.MAX_DAMAGE_PER_CAST.get();
        s.cast(ANDESITE, grid, FULL_MANA, true);
        float uncapped = PIG_HEALTH - s.pig(0).getHealth();
        s.check(uncapped > 7, "both stages hit, got " + uncapped);
        s.pig(0).setHealth(PIG_HEALTH);
        try {
            Config.MAX_DAMAGE_PER_CAST.set(6.0);
            s.cast(ANDESITE, grid, FULL_MANA, true);
        } finally {
            Config.MAX_DAMAGE_PER_CAST.set(cap);
        }
        s.near(PIG_HEALTH - s.pig(0).getHealth(), 6f, "held at the cap");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "pvp", timeoutTicks = 200)
    public static void pvpMultiplier(GameTestHelper h) {
        Scene s = new Scene(h);
        ServerPlayer victim = s.victim();
        h.runAfterDelay(80, () -> s.withVictim(victim, () -> {
            s.cast(ANDESITE, FIRE_CW, FULL_MANA, true);
            s.near(victim.getHealth(), 20 - 8 * s.growth * Config.PVP_DAMAGE_MULTIPLIER.get().floatValue(), "8 damage x the PvP multiplier (0.6) on a player");
        }));
    }

    @GameTest(template = "empty", batch = "pvp", timeoutTicks = 200)
    public static void pvpMultiplierAppliesBeforeTheCap(GameTestHelper h) {
        Scene s = new Scene(h);
        ServerPlayer victim = s.victim();
        h.runAfterDelay(80, () -> s.withVictim(victim, () -> {
            double cap = Config.MAX_DAMAGE_PER_CAST.get();
            try {
                Config.MAX_DAMAGE_PER_CAST.set(2.0);
                s.cast(ANDESITE, FIRE_CW, FULL_MANA, true);
            } finally {
                Config.MAX_DAMAGE_PER_CAST.set(cap);
            }
            float mult = Config.PVP_DAMAGE_MULTIPLIER.get().floatValue();
            s.near(victim.getHealth(), 20 - 2 * mult, "wand cap first (2), then PvP x" + mult);
        }));
    }

    /** 8.24 direct damage and 3 s of burn under a cap of 9.3: only one second of the burn may hurt. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void burnCountsUnderTheDamageCap(GameTestHelper h) {
        Scene s = new Scene(h);
        Pig pig = s.pig(0, 3);
        double cap = Config.MAX_DAMAGE_PER_CAST.get();
        try {
            Config.MAX_DAMAGE_PER_CAST.set(9.3);
            s.cast(ANDESITE, FIRE_CW, FULL_MANA, true);
        } finally {
            Config.MAX_DAMAGE_PER_CAST.set(cap);
        }
        s.lost(0, 8);
        s.check(pig.getRemainingFireTicks() == 39, "burn cut to one damage tick, got " + pig.getRemainingFireTicks());
        h.runAfterDelay(100, () -> {
            s.near(PIG_HEALTH - pig.getHealth(), 8 * s.growth + 1, "the hit and one second of burning");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void trapFiresWhenArmed(GameTestHelper h) {
        Scene s = new Scene(h);
        s.pig(0, 5);
        s.cast(ANDESITE, ". core . / . trap . / . fire . / . . . / . . . / . . .", FULL_MANA, true);
        h.runAfterDelay(40, () -> {
            s.lost(0, 8);
            h.succeed();
        });
    }

    // ---- review findings ----

    private static final String EARTH_CW = ". core . / . point . / . earth . / . . . / . . . / . . .";

    /** The reduction ends on time even if its caster logged out or died in the meantime. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void armourComesOffWhenTheCasterLeaves(GameTestHelper h) {
        Scene s = new Scene(h);
        Pig pig = s.pig(0, 3);
        pig.getAttribute(Attributes.ARMOR).setBaseValue(10);
        s.cast(ANDESITE, EARTH_CW, FULL_MANA, true);
        s.near((float) pig.getAttributeValue(Attributes.ARMOR), 6, "armour under Earth");
        s.caster.discard();
        h.runAfterDelay(115, () -> {
            s.near((float) pig.getAttributeValue(Attributes.ARMOR), 10, "armour after the 5 s");
            h.succeed();
        });
    }

    /** The first cast's timer does not end the second cast's reduction, and the two do not add up. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void armourOfALaterCastLastsItsOwnTime(GameTestHelper h) {
        Scene s = new Scene(h);
        Pig pig = s.pig(0, 3);
        pig.getAttribute(Attributes.ARMOR).setBaseValue(10);
        s.cast(ANDESITE, EARTH_CW, FULL_MANA, true);
        h.runAfterDelay(60, () -> {
            pig.setDeltaMovement(Vec3.ZERO);
            s.place(pig, CASTER.add(0, EYE - PIG_HALF, 3));
            s.cast(ANDESITE, EARTH_CW, FULL_MANA, true);
            s.near((float) pig.getAttributeValue(Attributes.ARMOR), 6, "two casts take off the strongest, not the sum");
        });
        h.runAfterDelay(130, () -> s.near((float) pig.getAttributeValue(Attributes.ARMOR), 6, "armour after the first cast's time"));
        h.runAfterDelay(180, () -> {
            s.near((float) pig.getAttributeValue(Attributes.ARMOR), 10, "armour after both");
            h.succeed();
        });
    }

    /** While a cast is held the grid is locked. */
    @GameTest(template = "empty")
    public static void gridIsLockedWhileCasting(GameTestHelper h) {
        Scene s = new Scene(h);
        ItemStack wand = s.hold(FIRE_CW);
        s.caster.getAbilities().instabuild = true; // no runes needed for the edit
        wand.use(s.level, s.caster, InteractionHand.MAIN_HAND);
        s.check(s.caster.isUsingItem(), "the cast is held");
        Net.applyGrid(s.caster, InteractionHand.MAIN_HAND, Scene.grid(HEAVY));
        s.check(Scene.grid(FIRE_CW).equals(wand.get(ModContent.GRID.get())), "edit refused during the hold");
        s.caster.stopUsingItem();
        Net.applyGrid(s.caster, InteractionHand.MAIN_HAND, Scene.grid(HEAVY));
        s.check(Scene.grid(HEAVY).equals(wand.get(ModContent.GRID.get())), "edit accepted after the hold");
        h.succeed();
    }

    /** A spell that takes longer than the one the hold started with is not cast at the end of the hold. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void heavierSpellNeedsItsOwnCastTime(GameTestHelper h) {
        Scene s = new Scene(h);
        Pig pig = s.pig(0, 3);
        ItemStack wand = s.hold(FIRE_CW);
        WandItem item = (WandItem) wand.getItem();
        int light = item.castTicks(wand, false);
        wand.use(s.level, s.caster, InteractionHand.MAIN_HAND);
        wand.set(ModContent.GRID.get(), Scene.grid(HEAVY));
        s.check(light > 0 && item.castTicks(wand, false) > light, "the second grid takes longer");
        h.runAfterDelay(light, () -> {
            letGo(s, wand);
            s.lost(0, 0);
            s.check(WandItem.mana(wand) == FULL_MANA, "no honey was spent");
            wand.set(ModContent.GRID.get(), Scene.grid(FIRE_CW));
            WandItem.reset();
            wand.use(s.level, s.caster, InteractionHand.MAIN_HAND);
        });
        h.runAfterDelay(2 * light, () -> {
            letGo(s, wand);
            s.check(pig.getHealth() < PIG_HEALTH, "an unchanged spell is cast when let go");
            h.succeed();
        });
    }

    /** An overcharged spell makes its caster wait twice as long before the next one. */
    @GameTest(template = "empty", batch = "overcharge_cooldown", timeoutTicks = 200)
    public static void anOverchargedCastRestsLonger(GameTestHelper h) {
        Scene s = new Scene(h);
        s.pig(0, 3);
        ItemStack wand = s.hold(OVERCHARGED);
        WandItem item = (WandItem) wand.getItem();
        var reg = com.runemagic.RuneData.server();
        var spec = reg.wand("runemagic:andesite");
        var spell = new com.runemagic.engine.SpellCompiler(reg).compile(Scene.grid(OVERCHARGED).toGrid(), spec);
        s.check(spell.ok() && reg.rules().isOvercharged(spell.stress(), spell.capacity()), "overcharged: " + spell.stress());
        int usual = com.runemagic.Config.CAST_COOLDOWN_TICKS.get();
        s.check(item.castNow(s.caster, wand), "cast");
        wand.set(ModContent.MANA.get(), FULL_MANA);
        h.runAfterDelay(usual + 1, () -> s.check(!item.castNow(s.caster, wand), "still resting after the usual wait"));
        h.runAfterDelay(2 * usual, () -> {
            s.check(item.castNow(s.caster, wand), "rested after twice the wait");
            // an ordinary spell is back to the usual wait
            wand.set(ModContent.GRID.get(), Scene.grid(FIRE_CW));
            wand.set(ModContent.MANA.get(), FULL_MANA);
        });
        h.runAfterDelay(4 * usual, () -> s.check(item.castNow(s.caster, wand), "an ordinary cast"));
        h.runAfterDelay(5 * usual, () -> {
            s.check(item.castNow(s.caster, wand), "rests the usual time");
            h.succeed();
        });
    }

    /** Let go a tick early and nothing happens, no honey; at ready it casts. */
    @GameTest(template = "empty", batch = "charge_release", timeoutTicks = 200)
    public static void onlyAReadySpellLaunches(GameTestHelper h) {
        Scene s = new Scene(h);
        Pig pig = s.pig(0, 3);
        ItemStack wand = s.hold(FIRE_CW);
        int ticks = ((WandItem) wand.getItem()).castTicks(wand, false);
        s.check(ticks > 1, "a charge takes time");
        List<ChargeFx> sent = listen(s);
        heard(() -> wand.use(s.level, s.caster, InteractionHand.MAIN_HAND));
        h.runAfterDelay(ticks - 1, () -> heard(() -> {
            letGo(s, wand);
            s.lost(0, 0);
            s.check(WandItem.mana(wand) == FULL_MANA, "no honey for an early release");
            s.check(phases(sent).equals(List.of(ChargeFx.START, ChargeFx.CANCEL)), "start, cancel: " + phases(sent));
            wand.use(s.level, s.caster, InteractionHand.MAIN_HAND);
        }));
        h.runAfterDelay(2 * ticks - 1, () -> {
            deaf();
            letGo(s, wand);
            s.check(pig.getHealth() < PIG_HEALTH, "cast at ready");
            s.check(WandItem.mana(wand) < FULL_MANA, "honey spent at ready");
            h.succeed();
        });
    }

    /** A ready spell waits for as long as the caster holds, and everyone near is told once. */
    @GameTest(template = "empty", batch = "charge_wait", timeoutTicks = 300)
    public static void aReadySpellWaitsForItsCaster(GameTestHelper h) {
        Scene s = new Scene(h);
        Pig pig = s.pig(0, 3);
        ItemStack wand = s.hold(FIRE_CW);
        int ticks = ((WandItem) wand.getItem()).castTicks(wand, false);
        List<ChargeFx> sent = listen(s);
        heard(() -> wand.use(s.level, s.caster, InteractionHand.MAIN_HAND));
        h.runAfterDelay(ticks - 1, () -> heard(() ->
                s.check(phases(sent).equals(List.of(ChargeFx.START)), "not ready early: " + phases(sent))));
        h.runAfterDelay(ticks + 60, () -> heard(() -> {
            // told again now and then, for players who arrive late
            var told = phases(sent);
            s.check(told.size() >= 3 && told.get(0) == ChargeFx.START
                    && told.subList(1, told.size()).stream().allMatch(ph -> ph == ChargeFx.READY), "ready and reminded: " + told);
            ChargeFx ready = sent.get(1);
            s.check(ready.caster() == s.caster.getId() && ready.ticks() == ticks && ready.element().endsWith("fire")
                    && ready.shape().endsWith("point") && ready.delivery().equals("direct") && ready.power() > 0
                    && ready.flags() == 0 && ready.template().isEmpty(), "ready fields: " + ready);
            s.lost(0, 0);
            s.check(WandItem.mana(wand) == FULL_MANA && s.caster.isUsingItem(), "still held, nothing spent");
            // a repeated "use" neither restarts the hold nor sends it again
            int before = sent.size();
            wand.use(s.level, s.caster, InteractionHand.MAIN_HAND);
            s.check(sent.size() == before, "not restarted: " + phases(sent));
            letGo(s, wand);
            s.check(pig.getHealth() < PIG_HEALTH && !phases(sent).contains(ChargeFx.CANCEL), "cast, no cancel");
            // any other end of the hold is no cast
            WandItem.reset();
            sent.clear();
            int honey = WandItem.mana(wand);
            wand.use(s.level, s.caster, InteractionHand.MAIN_HAND);
            s.caster.stopUsingItem();
            s.check(phases(sent).equals(List.of(ChargeFx.START, ChargeFx.CANCEL)) && WandItem.mana(wand) == honey,
                    "put away: " + phases(sent));
            deaf();
            h.succeed();
        }));
    }

    /** A massive spell is ready only after its long charge, at least 2.5 s. */
    @GameTest(template = "empty", batch = "charge_massive", timeoutTicks = 300)
    public static void aMassiveSpellChargesLong(GameTestHelper h) {
        Scene s = new Scene(h);
        var template = RuneData.extras().templates().stream().filter(t -> t.id().equals("runemagic:kiln_heart")).findFirst().orElseThrow();
        ItemStack wand = s.hold(String.join(" / ", template.grid()));
        int ticks = ((WandItem) wand.getItem()).castTicks(wand, false);
        s.check(ticks >= 50, "massive charge: " + ticks);
        List<ChargeFx> sent = listen(s);
        heard(() -> wand.use(s.level, s.caster, InteractionHand.MAIN_HAND));
        h.runAfterDelay(ticks - 1, () -> heard(() -> {
            s.check((sent.get(0).flags() & ChargeFx.MASSIVE) != 0 && sent.get(0).template().equals("runemagic:kiln_heart"), "" + sent.get(0));
            letGo(s, wand);
            s.check(WandItem.mana(wand) == FULL_MANA, "no honey before its time");
            wand.use(s.level, s.caster, InteractionHand.MAIN_HAND);
        }));
        h.runAfterDelay(2 * ticks - 1, () -> {
            deaf();
            letGo(s, wand);
            s.check(WandItem.mana(wand) < FULL_MANA, "cast after its time");
            h.succeed();
        });
    }

    /** As a client letting go of use. */
    private static void letGo(Scene s, ItemStack wand) {
        wand.releaseUsing(s.level, s.caster, 1);
        s.caster.stopUsingItem();
    }

    /** The charge events the caster is sent. */
    private static List<ChargeFx> listen(Scene s) {
        List<ChargeFx> sent = new ArrayList<>();
        CastFxServer.players = l -> List.of(s.caster);
        CastFxServer.sink = (to, payload) -> {
            if (payload instanceof ChargeFx c && c.caster() == s.caster.getId()) sent.add(c);
        };
        return sent;
    }

    private static void deaf() {
        CastFxServer.sink = null;
        CastFxServer.players = ServerLevel::players;
    }

    /** A step of a listening test: a failed check must not leave the packet sink on. */
    private static void heard(Runnable r) {
        boolean ok = false;
        try {
            r.run();
            ok = true;
        } finally {
            if (!ok) deaf();
        }
    }

    private static List<Integer> phases(List<ChargeFx> sent) {
        return sent.stream().map(ChargeFx::phase).toList();
    }

    /** A ninth trap ends the oldest one; the newest still works. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void ninthTrapEndsTheOldest(GameTestHelper h) {
        Scene s = new Scene(h);
        String grid = ". core . / . trap . / . fire . / . . . / . . . / . . .";
        for (int z = 2; z <= 3; z++) h.setBlock(12, 1, z, Blocks.OAK_PLANKS); // ground for the traps behind the caster
        s.cast(ANDESITE, grid, FULL_MANA, true);
        s.caster.setYRot(180);
        s.caster.setYHeadRot(180);
        for (int i = 0; i < 8; i++) s.cast(ANDESITE, grid, FULL_MANA, true);
        h.runAfterDelay(40, () -> s.pig(0, 5));
        h.runAfterDelay(90, () -> {
            s.lost(0, 0);
            s.pig(0, -5);
        });
        h.runAfterDelay(120, () -> {
            s.check(s.pig(1).getHealth() < PIG_HEALTH, "a live trap still fires");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void afterDelayFiresLater(GameTestHelper h) {
        Scene s = new Scene(h);
        s.pig(0, 3);
        s.pig(1.5, 3); // next to the first; the point's hit knocks the first one away before the delayed sphere
        s.cast(ANDESITE, AFTER_DELAY, FULL_MANA, true);
        s.lost(1, 0);
        h.runAfterDelay(30, () -> {
            s.lost(1, 8);
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void echoRepeatsAtSixtyPercent(GameTestHelper h) {
        Scene s = new Scene(h);
        s.pig(0, 3);
        s.cast(ANDESITE, ". core . / . point echo / . fire . / . . . / . . . / . . .", FULL_MANA, true);
        h.runAfterDelay(25, () -> {
            s.lost(0, 12.8f);
            h.succeed();
        });
    }

    // ---- visuals: what the recorder sends (each in its own batch: the capture is global) ----

    /** Collects the effects sent to the scene's caster, the only player near (the test players are not in the level). */
    private static List<com.runemagic.vfx.FxImpact> capture(Scene s) {
        List<com.runemagic.vfx.FxImpact> out = new ArrayList<>();
        com.runemagic.vfx.CastFxServer.players = l -> List.of(s.caster);
        com.runemagic.vfx.CastFxServer.sink = (to, p) -> {
            if (p instanceof com.runemagic.vfx.FxBundle b) out.addAll(b.impacts());
        };
        return out;
    }

    private static void release() {
        com.runemagic.vfx.CastFxServer.sink = null;
        com.runemagic.vfx.CastFxServer.players = ServerLevel::players;
    }

    @GameTest(template = "empty", batch = "vfx_delay", timeoutTicks = 200)
    public static void delayedStageStillSendsItsImpact(GameTestHelper h) {
        Scene s = new Scene(h);
        s.pig(0, 3);
        s.pig(1.5, 3);
        List<com.runemagic.vfx.FxImpact> sent = capture(s);
        try {
            s.cast(ANDESITE, AFTER_DELAY, FULL_MANA, true);
        } catch (RuntimeException e) {
            release();
            throw e;
        }
        s.check(sent.stream().noneMatch(i -> i.depth() == 1), "the delayed sphere is not sent at release");
        h.runAfterDelay(30, () -> {
            release();
            s.check(sent.stream().anyMatch(i -> i.depth() == 1 && i.effect().shape().equals("runemagic:sphere")),
                    "the delayed sphere sent its impact, got " + sent.stream().map(i -> i.effect().shape() + "@" + i.depth()).toList());
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "vfx_affected")
    public static void effectsReachAffectedPlayersAtAnyDistance(GameTestHelper h) {
        Scene s = new Scene(h);
        ServerPlayer far = s.player("far"), away = s.player("away");
        s.place(far, CASTER.add(0, 0, 400));
        s.place(away, CASTER.add(0, 0, 400));
        Map<ServerPlayer, List<com.runemagic.vfx.FxBundle>> got = new java.util.HashMap<>();
        com.runemagic.vfx.CastFxServer.players = l -> List.of(s.caster, far, away);
        com.runemagic.vfx.CastFxServer.sink = (to, p) -> {
            if (p instanceof com.runemagic.vfx.FxBundle b) got.computeIfAbsent(to, k -> new ArrayList<>()).add(b);
        };
        try {
            var reg = com.runemagic.RuneData.server();
            var spec = reg.wand(((com.runemagic.WandItem) com.runemagic.ModContent.WANDS.get(ANDESITE).get()).specId());
            var result = s.compile(ANDESITE, FIRE_CW);
            var sphere = new com.runemagic.engine.Spell.Effect(new com.runemagic.engine.Cell(0, 1), "runemagic:sphere", 32,
                    Map.of("radius", 3.0), List.of(), List.of());
            Vec3 eye = s.caster.getEyePosition(), end = eye.add(0, 0, 3);
            got.clear();

            com.runemagic.vfx.CastFxServer.begin(s.caster, spec, result, reg.rules());
            var ref = com.runemagic.vfx.CastFxServer.ref();
            com.runemagic.vfx.CastFxServer.effect(0, sphere, eye, new Vec3(0, 0, 1), end, List.of(far));
            com.runemagic.vfx.CastFxServer.end();
            s.check(got.containsKey(far) && got.get(far).get(0).cast() != null && got.get(far).get(0).impacts().size() == 1,
                    "a player hit out of range gets the cast and its hit: " + got.get(far));
            s.check(!got.containsKey(away), "a player out of range and untouched gets nothing");
            s.check(got.containsKey(s.caster), "the players near still get it");

            got.clear();
            com.runemagic.vfx.CastFxServer.resume(ref);
            com.runemagic.vfx.CastFxServer.effect(0, sphere, eye, new Vec3(0, 0, 1), end, List.of(far));
            com.runemagic.vfx.CastFxServer.end();
            s.check(got.containsKey(far) && !got.containsKey(away), "a later hit reaches the player it hits: " + got.keySet().size());

            got.clear();
            com.runemagic.vfx.CastFxServer.resume(ref);
            com.runemagic.vfx.CastFxServer.effect(0, sphere, eye, new Vec3(0, 0, 1), end, List.of());
            com.runemagic.vfx.CastFxServer.affected(far);
            com.runemagic.vfx.CastFxServer.end();
            s.check(got.containsKey(far) && !got.containsKey(away), "one changed without a hit (a chain jump) gets it too");
        } finally {
            release();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "vfx_trap_hidden")
    public static void anEnemyTrapIsNotRevealed(GameTestHelper h) {
        Scene s = new Scene(h);
        ServerPlayer enemy = s.player("enemy");
        s.place(enemy, CASTER.add(0, 0, -30));
        Map<ServerPlayer, List<net.minecraft.network.protocol.common.custom.CustomPacketPayload>> got = new java.util.HashMap<>();
        MinecraftServer server = s.level.getServer();
        boolean pvp = server.isPvpAllowed();
        server.setPvpAllowed(true);
        com.runemagic.vfx.CastFxServer.players = l -> List.of(s.caster, enemy);
        com.runemagic.vfx.CastFxServer.sink = (to, p) -> got.computeIfAbsent(to, k -> new ArrayList<>()).add(p);
        try {
            s.check(!com.runemagic.vfx.CastFxServer.friendly(s.caster, enemy), "the viewer is one the caster could harm");
            s.cast(ANDESITE, ". core . / . trap . / . fire . / . . . / . . . / . . .", FULL_MANA, true);
            s.check(got.getOrDefault(s.caster, List.of()).stream().anyMatch(p -> p instanceof com.runemagic.vfx.TrapFx t && t.full()),
                    "the owner sees the trap");
            for (var p : got.getOrDefault(enemy, List.of())) {
                s.check(!(p instanceof com.runemagic.vfx.TrapFx), "no trap state for an enemy out of its sight: " + p);
                s.check(!(p instanceof com.runemagic.vfx.FxBundle b && !b.impacts().isEmpty()), "no effect at the trap: " + p);
            }
        } finally {
            release();
            server.setPvpAllowed(pvp);
            com.runemagic.vfx.TrapFxServer.reset();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "vfx_reaction", timeoutTicks = 100)
    public static void reactionKeepsLaterVictimsTellsOnTheirEffect(GameTestHelper h) {
        Scene s = new Scene(h);
        Pig a = s.pig(0, 3), b = s.pig(0.8, 3.5);
        List<com.runemagic.vfx.FxImpact> sent = capture(s);
        try {
            s.cast(ANDESITE, ". core . / . cone frost / . fire . / . . . / . . . / . . .", FULL_MANA, true);
        } finally {
            release();
        }
        List<String> seen = sent.stream().map(i -> i.effect().shape() + ":" + i.reaction() + ":"
                + i.hits().stream().map(x -> x.entity() + "=" + x.applied().keySet()).toList()).toList();
        s.check(sent.stream().anyMatch(i -> !i.reaction().isEmpty()), "a reaction fired, got " + seen);
        com.runemagic.vfx.FxImpact cone = sent.stream().filter(i -> i.effect().shape().equals("runemagic:cone"))
                .findFirst().orElseThrow(() -> new GameTestAssertException("no cone impact, got " + seen));
        for (Pig p : List.of(a, b)) {
            s.check(cone.hits().stream().anyMatch(x -> x.entity() == p.getId() && !x.applied().isEmpty()),
                    "pig " + p.getId() + " keeps its tells on the cone, got " + seen);
        }
        h.succeed();
    }

    /** What each test player received, in order. */
    private static Map<ServerPlayer, List<net.minecraft.network.protocol.common.custom.CustomPacketPayload>> inbox(List<ServerPlayer> players) {
        Map<ServerPlayer, List<net.minecraft.network.protocol.common.custom.CustomPacketPayload>> in = new java.util.LinkedHashMap<>();
        for (ServerPlayer p : players) in.put(p, new ArrayList<>());
        com.runemagic.vfx.CastFxServer.players = l -> players;
        com.runemagic.vfx.CastFxServer.sink = (to, p) -> in.computeIfAbsent(to, k -> new ArrayList<>()).add(p);
        return in;
    }

    private static List<com.runemagic.vfx.TrapFx> traps(List<net.minecraft.network.protocol.common.custom.CustomPacketPayload> got) {
        return got.stream().filter(p -> p instanceof com.runemagic.vfx.TrapFx).map(p -> (com.runemagic.vfx.TrapFx) p).toList();
    }

    /**
     * Traps are state the server shows only to those allowed: the owner and a teammate get the full glyph; a player
     * the owner could harm gets a faint ring, and only up close; one farther off gets nothing until they come near;
     * all of them are told when it fires.
     */
    @GameTest(template = "empty", batch = "vfx_trap", timeoutTicks = 200)
    public static void trapsShowOnlyToThoseAllowed(GameTestHelper h) {
        Scene s = new Scene(h);
        MinecraftServer server = h.getLevel().getServer();
        server.setPvpAllowed(true);
        ServerPlayer ally = s.player("rm_ally"), near = s.player("rm_near"), far = s.player("rm_far");
        var board = h.getLevel().getScoreboard();
        var team = board.addPlayerTeam("rm_trap_" + UUID.randomUUID().toString().substring(0, 8));
        team.setAllowFriendlyFire(false);
        board.addPlayerToTeam(s.caster.getScoreboardName(), team);
        board.addPlayerToTeam(ally.getScoreboardName(), team);
        // the caster faces +z: the trap lands about 5 blocks ahead
        Vec3 trap = CASTER.add(0, 0, 5);
        s.place(ally, CASTER.add(1, 0, 0));
        s.place(near, trap.add(3, 0, 0));
        s.place(far, trap.add(0, 0, 20));
        var in = inbox(List.of(s.caster, ally, near, far));
        Runnable done = () -> {
            release();
            board.removePlayerTeam(team);
        };
        try {
            s.cast(ANDESITE, ". core . / . trap . / . fire . / . . . / . . . / . . .", FULL_MANA, true);
            s.check(com.runemagic.vfx.TrapFxServer.live() >= 1, "the trap is live");
            for (ServerPlayer p : List.of(s.caster, ally)) {
                List<com.runemagic.vfx.TrapFx> got = traps(in.get(p));
                s.check(got.size() == 1 && got.get(0).live() && got.get(0).full() && got.get(0).effect() != null,
                        p.getScoreboardName() + " sees the full glyph, got " + got);
            }
            List<com.runemagic.vfx.TrapFx> faint = traps(in.get(near));
            s.check(faint.size() == 1 && faint.get(0).live() && !faint.get(0).full() && faint.get(0).effect() == null,
                    "the nearby enemy sees only the faint ring, got " + faint);
            s.check(traps(in.get(far)).isEmpty(), "the far enemy sees nothing, got " + traps(in.get(far)));
            s.check(in.values().stream().flatMap(List::stream).noneMatch(p -> p instanceof com.runemagic.vfx.FxBundle b
                    && b.impacts().stream().anyMatch(i -> i.effect().shape().endsWith("trap"))), "no trap impact is broadcast");
        } catch (RuntimeException e) {
            done.run();
            throw e;
        }
        // the far one walks up (still outside the trigger radius): the next sync shows them the ring
        s.place(far, trap.add(-2.8, 0, 0));
        h.runAfterDelay(25, () -> {
            try {
                List<com.runemagic.vfx.TrapFx> late = traps(in.get(far));
                s.check(late.size() == 1 && late.get(0).live() && !late.get(0).full(), "a player who comes near sees the ring, got " + late);
                Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, trap);
                pig.setNoGravity(true);
            } catch (RuntimeException e) {
                done.run();
                throw e;
            }
        });
        h.runAfterDelay(50, () -> {
            done.run();
            for (ServerPlayer p : List.of(s.caster, ally, near, far)) {
                List<com.runemagic.vfx.TrapFx> got = traps(in.get(p));
                s.check(!got.isEmpty() && !got.get(got.size() - 1).live(), p.getScoreboardName() + " is told the trap is gone, got " + got);
            }
            h.succeed();
        });
    }

    /** A trap whose owner died is taken off the clients at the next sync, not 30 seconds later. */
    @GameTest(template = "empty", batch = "vfx_trap_owner", timeoutTicks = 100)
    public static void trapsOfAGoneOwnerAreRemoved(GameTestHelper h) {
        Scene s = new Scene(h);
        var in = inbox(List.of(s.caster));
        int[] live = new int[1];
        try {
            s.cast(ANDESITE, ". core . / . trap . / . fire . / . . . / . . . / . . .", FULL_MANA, true);
            live[0] = com.runemagic.vfx.TrapFxServer.live();
            s.check(live[0] >= 1, "the trap is live");
            s.check(traps(in.get(s.caster)).stream().anyMatch(com.runemagic.vfx.TrapFx::live), "the owner sees it");
            s.caster.setHealth(0); // dead: the trap's own timer stops
        } catch (RuntimeException e) {
            release();
            throw e;
        }
        h.runAfterDelay(2 * 10 + 2, () -> {
            release();
            // other batches' traps may still be live: this one at least is gone
            s.check(com.runemagic.vfx.TrapFxServer.live() <= live[0] - 1, "the trap is gone");
            List<com.runemagic.vfx.TrapFx> got = traps(in.get(s.caster));
            s.check(!got.get(got.size() - 1).live(), "clients are told it is gone, got " + got);
            h.succeed();
        });
    }

    /**
     * A trap laid with nobody in range is still shown when it goes off, to whoever is near then.
     */
    @GameTest(template = "empty", batch = "vfx_lone_trap", timeoutTicks = 200)
    public static void loneTrapStillShowsItsBlast(GameTestHelper h) {
        Scene s = new Scene(h);
        List<ServerPlayer> players = new ArrayList<>();
        List<com.runemagic.vfx.FxImpact> sent = new ArrayList<>();
        com.runemagic.vfx.CastFxServer.players = l -> players;
        com.runemagic.vfx.CastFxServer.sink = (to, p) -> {
            if (p instanceof com.runemagic.vfx.FxBundle b) sent.addAll(b.impacts());
        };
        try {
            s.cast(ANDESITE, ". core . / . trap . / . fire . / . . . / . . . / . . .", FULL_MANA, true);
            s.check(com.runemagic.vfx.TrapFxServer.live() >= 1, "the trap is live");
            s.check(sent.isEmpty(), "nobody near at the cast: nothing sent, got " + sent);
        } catch (RuntimeException e) {
            release();
            throw e;
        }
        // someone comes near, and a pig walks onto the trap once it is armed
        h.runAfterDelay(20, () -> {
            players.add(s.caster);
            s.pig(0, 5);
        });
        h.runAfterDelay(60, () -> {
            release();
            s.check(!sent.isEmpty(), "the blast is sent to the player near it now");
            // the blast's 5, plus any burn tick since
            s.check(PIG_HEALTH - s.pig(0).getHealth() >= 5, "the trap went off on the pig, health " + s.pig(0).getHealth());
            h.succeed();
        });
    }

    /**
     * A PvP tag sends a player watching a cinematic (or charging one) back to their own view, once;
     * a player with no cinematic running is sent nothing, and an expired one is not stopped.
     */
    @GameTest(template = "empty", batch = "cinematic_stop", timeoutTicks = 100)
    public static void pvpTagStopsARunningCinematic(GameTestHelper h) {
        Scene s = new Scene(h);
        ServerPlayer a = s.caster, b = s.player("rm_victim");
        Map<ServerPlayer, List<net.minecraft.network.protocol.common.custom.CustomPacketPayload>> in = new java.util.HashMap<>();
        com.runemagic.cinematic.CinematicServer.sink = (to, p) -> in.computeIfAbsent(to, k -> new ArrayList<>()).add(p);
        java.util.function.Function<ServerPlayer, Long> stops = p -> in.getOrDefault(p, List.of()).stream()
                .filter(x -> x instanceof com.runemagic.Net.CinematicStop).count();
        try {
            com.runemagic.cinematic.CinematicServer.watching(a, 100);
            com.runemagic.cinematic.CinematicServer.tag(a, b);
            s.check(stops.apply(a) == 1, "the attacker watching a cinematic is stopped, got " + in.get(a));
            s.check(stops.apply(b) == 0, "the victim had none running, got " + in.get(b));
            com.runemagic.cinematic.CinematicServer.tag(a, b);
            s.check(stops.apply(a) == 1, "stopped once, not per hit, got " + in.get(a));
            com.runemagic.cinematic.CinematicServer.watching(b, 100);
            com.runemagic.cinematic.CinematicServer.tag(a, b);
            s.check(stops.apply(b) == 1, "a victim watching one is stopped too, got " + in.get(b));
            com.runemagic.cinematic.CinematicServer.watching(a, -1);
            com.runemagic.cinematic.CinematicServer.tag(a, b);
            s.check(stops.apply(a) == 1, "an ended cinematic is not stopped again, got " + in.get(a));
        } finally {
            com.runemagic.cinematic.CinematicServer.sink = null;
        }
        h.succeed();
    }

    /**
     * The recorder's network side: a cast with nobody in range is recorded but sends nothing; a cast's glyph and all its
     * effects go out as one bundle per player; and a burst of casts in one tick stops at the per-tick cap.
     */
    @GameTest(template = "empty", batch = "vfx_packets", timeoutTicks = 100)
    public static void visualsAreSkippedBundledAndCapped(GameTestHelper h) {
        Scene s = new Scene(h);
        try {
            var alone = inbox(List.of());
            var reg = RuneData.server();
            var spec = reg.wand(((WandItem) ModContent.WANDS.get(ANDESITE).get()).specId());
            com.runemagic.vfx.CastFxServer.begin(s.caster, spec, s.compile(ANDESITE, ". core . / . point . / . fire . / . . . / . . . / . . ."), reg.rules());
            boolean recording = com.runemagic.vfx.CastFxServer.ref() != null;
            com.runemagic.vfx.CastFxServer.end();
            s.check(recording, "recorded even with no player in range, for its later parts");
            s.check(alone.values().stream().allMatch(List::isEmpty), "nothing sent with no player in range, got " + alone);

            s.pig(0, 3);
            s.pig(0.8, 3.5);
            var in = inbox(List.of(s.caster));
            s.cast(ANDESITE, ". core . / . cone frost / . fire . / . . . / . . . / . . .", FULL_MANA, true);
            var got = in.get(s.caster);
            s.check(got.size() == 1 && got.get(0) instanceof com.runemagic.vfx.FxBundle b && b.cast() != null && b.impacts().size() >= 2,
                    "one bundle with the glyph and every effect, got " + got);

            in = inbox(List.of(s.caster));
            for (int i = 0; i < 40; i++) s.cast(ANDESITE, ". core . / . point . / . fire . / . . . / . . . / . . .", FULL_MANA, true);
            int units = 0;
            for (var p : in.get(s.caster)) {
                var b = (com.runemagic.vfx.FxBundle) p;
                units += (b.cast() != null ? 1 : 0) + b.impacts().size();
            }
            s.check(units > 0 && units <= 64, "at most 64 events per player and tick, got " + units);
        } finally {
            release();
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void rootDiminishes(GameTestHelper h) {
        Scene s = new Scene(h);
        Pig pig = s.pig(0, 3);
        s.cast(ANDESITE, FROST_CCW, FULL_MANA, true);
        s.slowed(0, 6, 40);
        pig.removeAllEffects();
        s.cast(ANDESITE, FROST_CCW, FULL_MANA, true);
        s.slowed(0, 6, 20);
        pig.removeAllEffects();
        s.cast(ANDESITE, FROST_CCW, FULL_MANA, true);
        s.check(!pig.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "third root is cancelled");
        h.runAfterDelay(210, () -> {
            pig.removeAllEffects();
            s.cast(ANDESITE, FROST_CCW, FULL_MANA, true);
            s.slowed(0, 6, 40);
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void overCapacityRefuses(GameTestHelper h) {
        Scene s = new Scene(h);
        s.pig(0, 3);
        // FIRE_CW needs 34 stress; M1's only wand (256) cannot be overfilled, so shrink it for this test.
        withAndesite("capacity", 33, () -> {
            CompileResult r = s.compile(ANDESITE, FIRE_CW);
            s.check(!r.ok() && r.errors().stream().allMatch(e -> e.message().startsWith("stress ")), "only a stress error, got " + r.errors());
            s.cast(ANDESITE, FIRE_CW, FULL_MANA, false);
            s.check(WandItem.mana(s.wand) == FULL_MANA, "no honey drained");
            s.lost(0, 0);
        });
        withAndesite("capacity", 34, () -> s.cast(ANDESITE, FIRE_CW, FULL_MANA, true));
        h.succeed();
    }

    /** Runs with one integer of the andesite wand's datapack entry replaced. Synchronous, on the server thread. */
    private static void withAndesite(String key, int value, Runnable body) {
        RuneData.Raw raw = RuneData.serverRaw();
        Map<String, String> wands = new java.util.HashMap<>(raw.wands());
        wands.replaceAll((id, json) -> {
            if (!id.contains("andesite")) return json;
            String out = json.replaceAll("(\"" + key + "\"\\s*:\\s*)\\d+", "$1" + value);
            if (key.equals("width")) {
                // The pre-order-81 andesite, widened: a plain 3-row rectangle (no slot mask) with the core in the corner.
                out = out.replaceAll("\"slots\"\\s*:\\s*\\[[^\\]]*\\]\\s*,", "")
                        .replaceAll("(\"height\"\\s*:\\s*)\\d+", "$13")
                        .replaceAll("(\"row\"\\s*:\\s*)\\d+", "$10").replaceAll("(\"col\"\\s*:\\s*)\\d+", "$10");
            }
            return out;
        });
        try {
            java.lang.reflect.Field f = RuneData.class.getDeclaredField("server");
            f.setAccessible(true);
            Object previous = f.get(null);
            f.set(null, RuneData.build(new RuneData.Raw(raw.pieces(), wands, raw.rules(), raw.refills())));
            try {
                body.run();
            } finally {
                f.set(null, previous);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @GameTest(template = "empty")
    public static void shortHoneyRefuses(GameTestHelper h) {
        Scene s = new Scene(h);
        s.pig(0, 3);
        s.cast(ANDESITE, FIRE_CW, 8, false);
        s.check(WandItem.mana(s.wand) == 8, "no honey drained");
        s.lost(0, 0);
        s.cast(ANDESITE, FIRE_CW, 9, true);
        s.check(WandItem.mana(s.wand) == 0, "exactly enough honey casts");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void workedExampleDrains33(GameTestHelper h) {
        Scene s = new Scene(h);
        s.pig(0, 3);
        String grid = "core cone fire shaft / . . . fire / . frost sphere on_hit";
        // The documented example is a 4x3 grid with the core in the corner (the andesite, widened).
        withAndesite("width", 4, () -> {
            CompileResult r = s.compile(ANDESITE, grid);
            s.check(r.ok() && r.stress() == 130, "stress 130, got " + r.stress() + " " + r.errors());
            s.cast(ANDESITE, grid, FULL_MANA, true);
            s.check(WandItem.mana(s.wand) == FULL_MANA - 33, "33 mB drained");
            s.slowed(0, 6, -1);
        });
        h.succeed();
    }

    // ---- defects found in M1 review, fixed ----

    @GameTest(template = "empty", batch = "pvp", timeoutTicks = 200)
    public static void defectFireIgnitesPlayerWhenPvpDamageIsZero(GameTestHelper h) {
        Scene s = new Scene(h);
        ServerPlayer victim = s.victim();
        h.runAfterDelay(80, () -> s.withVictim(victim, () -> {
            double mult = Config.PVP_DAMAGE_MULTIPLIER.get();
            try {
                Config.PVP_DAMAGE_MULTIPLIER.set(0.0);
                s.cast(ANDESITE, FIRE_CW, FULL_MANA, true);
            } finally {
                Config.PVP_DAMAGE_MULTIPLIER.set(mult);
            }
            s.check(victim.getRemainingFireTicks() <= 0, "pvpDamageMultiplier = 0, but the player is set on fire (burn damage)");
        }));
    }

    @GameTest(template = "empty", batch = "pvp", timeoutTicks = 200)
    public static void defectRootLandsWhenServerPvpIsOff(GameTestHelper h) {
        Scene s = new Scene(h);
        ServerPlayer victim = s.victim();
        h.runAfterDelay(80, () -> s.withVictim(victim, () -> {
            MinecraftServer server = h.getLevel().getServer();
            server.setPvpAllowed(false);
            try {
                s.cast(ANDESITE, FROST_CCW, FULL_MANA, true);
            } finally {
                server.setPvpAllowed(true);
            }
            s.check(!victim.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "server pvp=false, but the player is rooted");
        }));
    }

    @GameTest(template = "empty")
    public static void defectRootHistorySurvivesIntoAYoungerWorld(GameTestHelper h) {
        CrowdControl cc = new CrowdControl(200);
        UUID player = UUID.randomUUID();
        cc.root(player, 40, 1_000_000);
        int ticks = cc.root(player, 40, 100);
        if (ticks != 40) h.fail("root recorded at game time 1000000 still diminishes a root at game time 100: got " + ticks + " ticks");
        h.succeed();
    }

    // ---- fixture ----

    private static final class Scene {
        final GameTestHelper h;
        final ServerLevel level;
        final ServerPlayer caster;
        final List<Pig> pigs = new ArrayList<>();
        ItemStack wand;
        /** What the size of the last spell multiplies its damage by. */
        float growth = 1;

        Scene(GameTestHelper h) {
            this.h = h;
            this.level = h.getLevel();
            this.caster = player();
            place(caster, CASTER);
            // Flammable blocks under and beside the targets, so a block change would show.
            for (int x = 8; x <= 16; x++) {
                for (int z = 4; z <= 16; z++) h.setBlock(x, 1, z, Blocks.OAK_PLANKS);
            }
        }

        ServerPlayer player() {
            return player("gametest");
        }

        ServerPlayer player(String name) {
            MinecraftServer server = level.getServer();
            GameProfile profile = new GameProfile(UUID.randomUUID(), name);
            ServerPlayer p = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            new ServerGamePacketListenerImpl(server, connection, p, CommonListenerCookie.createInitial(profile, false));
            p.setGameMode(GameType.SURVIVAL);
            check(!p.getAbilities().instabuild && !p.getAbilities().invulnerable, "test player is in survival");
            return p;
        }

        void place(Entity e, Vec3 relative) {
            Vec3 at = h.absoluteVec(relative);
            e.moveTo(at.x, at.y, at.z, 0, 0);
            e.setYHeadRot(0);
        }

        /** A player in the level, centred on the caster's line of sight. Needs some ticks to lose spawn invulnerability. */
        ServerPlayer victim() {
            ServerPlayer p = player();
            p.setNoGravity(true);
            place(p, CASTER.add(0, EYE - 0.9, 3));
            level.addNewPlayer(p);
            return p;
        }

        void withVictim(ServerPlayer victim, Runnable body) {
            MinecraftServer server = level.getServer();
            server.setPvpAllowed(true);
            try {
                victim.removeAllEffects();
                victim.clearFire();
                victim.setHealth(20);
                place(victim, CASTER.add(0, EYE - 0.9, 3));
                body.run();
            } finally {
                level.removePlayerImmediately(victim, Entity.RemovalReason.DISCARDED);
            }
            h.succeed();
        }

        /** A motionless pig at eye height, offset (dx, dz) from the caster. */
        Pig pig(double dx, double dz) {
            Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, CASTER.add(dx, EYE - PIG_HALF, dz));
            pig.setNoGravity(true);
            pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(2 * PIG_HEALTH);
            pig.setHealth(PIG_HEALTH);
            pigs.add(pig);
            return pig;
        }

        Pig pig(int i) {
            return pigs.get(i);
        }

        static WandGrid grid(String text) {
            String[] rows = text.split(" / ");
            List<String> cells = new ArrayList<>();
            for (String row : rows) {
                for (String p : row.trim().split(" +")) {
                    cells.add(p.equals(".") ? "" : p.equals("core") ? Grid.CORE_ID : "runemagic:" + p);
                }
            }
            return new WandGrid(rows[0].trim().split(" +").length, rows.length, cells);
        }

        CompileResult compile(String item, String text) {
            String spec = ((WandItem) ModContent.WANDS.get(item).get()).specId();
            return new SpellCompiler(RuneData.server()).compile(grid(text).toGrid(), RuneData.server().wand(spec));
        }

        /** A full andesite wand with this grid, in the caster's hand, ready to cast. */
        ItemStack hold(String text) {
            wand = new ItemStack(ModContent.WANDS.get(ANDESITE).get());
            wand.set(ModContent.GRID.get(), grid(text));
            wand.set(ModContent.MANA.get(), FULL_MANA);
            caster.setItemInHand(InteractionHand.MAIN_HAND, wand);
            WandItem.reset();
            return wand;
        }

        void cast(String item, String text, int mana, boolean expectSuccess) {
            if (expectSuccess) {
                CompileResult r = compile(item, text);
                check(r.ok(), "grid compiles: " + r.errors());
                growth = (float) RuneData.server().rules().growth(r.stress());
            }
            wand = new ItemStack(ModContent.WANDS.get(item).get());
            wand.set(ModContent.GRID.get(), grid(text));
            wand.set(ModContent.MANA.get(), mana);
            caster.setItemInHand(InteractionHand.MAIN_HAND, wand);
            // Tests cast several times in one tick; the per-player cooldown is not under test here.
            WandItem.reset();
            // The instant server entry point: use() now holds for the cast time.
            boolean cast = ((WandItem) wand.getItem()).castNow(caster, wand);
            check(cast == expectSuccess, "castNow() returned " + cast);
        }

        Map<BlockPos, BlockState> blocks() {
            Map<BlockPos, BlockState> out = new java.util.HashMap<>();
            for (BlockPos p : BlockPos.betweenClosed(h.absolutePos(new BlockPos(0, 1, 0)), h.absolutePos(new BlockPos(23, 7, 23)))) {
                out.put(p.immutable(), level.getBlockState(p));
            }
            return out;
        }

        /** @param expected at the reference size: what the spell's own size adds ({@code SpellRules.growth}) comes on top */
        void lost(int pig, float expected) {
            if (expected > 0) expected *= growth;
            near(PIG_HEALTH - pig(pig).getHealth(), expected, "health lost by pig " + pig);
        }

        /** Slowness with this amplifier; ticks -1 accepts any duration. */
        void slowed(int pig, int amplifier, int ticks) {
            MobEffectInstance e = pig(pig).getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            check(e != null && e.getAmplifier() == amplifier && (ticks < 0 || e.getDuration() == ticks),
                    "slowness " + amplifier + " for " + ticks + " ticks, got " + e);
        }

        void near(float actual, float expected, String what) {
            check(Math.abs(actual - expected) < 0.01, what + ": expected " + expected + ", got " + actual);
        }

        void check(boolean ok, String what) {
            if (!ok) throw new GameTestAssertException(what);
        }
    }
}
