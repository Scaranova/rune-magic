package com.runemagic.gametest;

import com.runemagic.client.vfx.FxGeom;
import com.runemagic.client.vfx.FxMath;
import com.runemagic.vfx.CastFx;
import com.runemagic.vfx.FxEffect;
import com.runemagic.vfx.FxImpact;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;

/** The VFX parts that need Minecraft classes: the S2C packets and the Vec3 geometry (pure maths is in FxMathTest). */
@GameTestHolder("runemagic")
@PrefixGameTestTemplate(false)
public final class FxGameTests {

    @GameTest(template = "empty", batch = "vfx")
    public static void packetsSurviveARoundTrip(GameTestHelper h) {
        FxEffect effect = new FxEffect("runemagic:cone", 48, Map.of("range", 6.0, "angle_degrees", 45.0),
                List.of(new FxEffect.Element("runemagic:fire", true, 3, 32, Map.of("damage", 10.5))));
        FxImpact impact = new FxImpact(7, 1234, 2, CastFx.MEDIUM, 1, effect, new Vec3(1, 2, 3), new Vec3(0, 0, 1),
                new Vec3(1, 2, 9), List.of(new FxImpact.Hit(42, new Vec3(1, 3, 8), Map.of("root_ticks", 30.0))),
                List.of(new FxImpact.Link("runemagic:storm", true, new Vec3(1, 3, 8), new Vec3(4, 3, 8))), "runemagic:overload");
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        FxImpact.CODEC.encode(buf, impact);
        FxImpact back = FxImpact.CODEC.decode(buf);
        h.assertTrue(impact.hits().equals(back.hits()), "hits survive");
        h.assertTrue(impact.links().equals(back.links()), "links survive");
        h.assertTrue(impact.effect().equals(back.effect()), "effect survives");
        h.assertTrue(Objects.equals(impact.reaction(), back.reaction()), "reaction survives");
        h.assertTrue(impact.end().equals(back.end()), "end survives");

        CastFx cast = new CastFx(7, new Vec3(0, 64, 0), new Vec3(0, 0, 1), 99, CastFx.MASSIVE, "brass", 32,
                List.of(new CastFx.Cell("runemagic:core", 0, 0, 32, true), new CastFx.Cell("runemagic:fire", 0, 1, 32, false)), true);
        buf = new FriendlyByteBuf(Unpooled.buffer());
        CastFx.CODEC.encode(buf, cast);
        h.assertTrue(cast.equals(CastFx.CODEC.decode(buf)), "cast survives");

        com.runemagic.vfx.FxBundle bundle = new com.runemagic.vfx.FxBundle(false, cast, List.of(impact, impact));
        buf = new FriendlyByteBuf(Unpooled.buffer());
        com.runemagic.vfx.FxBundle.CODEC.encode(buf, bundle);
        com.runemagic.vfx.FxBundle bb = com.runemagic.vfx.FxBundle.CODEC.decode(buf);
        h.assertTrue(!bb.shake() && cast.equals(bb.cast()) && bb.impacts().size() == 2 && bb.impacts().get(1).hits().equals(impact.hits()),
                "bundle survives");
        buf = new FriendlyByteBuf(Unpooled.buffer());
        com.runemagic.vfx.FxBundle.CODEC.encode(buf, new com.runemagic.vfx.FxBundle(true, null, List.of(impact)));
        bb = com.runemagic.vfx.FxBundle.CODEC.decode(buf);
        h.assertTrue(bb.shake() && bb.cast() == null && bb.impacts().size() == 1, "bundle without a glyph survives");

        for (com.runemagic.vfx.TrapFx t : List.of(
                new com.runemagic.vfx.TrapFx(5, true, true, new Vec3(1, 2, 3), 1.5f, 20, 600, effect),
                new com.runemagic.vfx.TrapFx(5, true, false, new Vec3(1, 2, 3), 1.5f, 0, 300, null),
                new com.runemagic.vfx.TrapFx(5, false, false, Vec3.ZERO, 0, 0, 0, null))) {
            buf = new FriendlyByteBuf(Unpooled.buffer());
            com.runemagic.vfx.TrapFx.CODEC.encode(buf, t);
            h.assertTrue(t.equals(com.runemagic.vfx.TrapFx.CODEC.decode(buf)), "trap state survives: " + t);
        }

        // a datapack with more elements than a packet may carry: clamped on write, never a disconnect on read
        List<FxEffect.Element> many = new java.util.ArrayList<>();
        for (int i = 0; i < 20; i++) many.add(new FxEffect.Element("runemagic:fire", true, 1, 32, Map.of()));
        FxImpact wide = new FxImpact(7, 1, 0, CastFx.SMALL, 0, new FxEffect("runemagic:point", 32, Map.of(), many),
                Vec3.ZERO, new Vec3(0, 0, 1), Vec3.ZERO, List.of(), List.of(), "");
        buf = new FriendlyByteBuf(Unpooled.buffer());
        FxImpact.CODEC.encode(buf, wide);
        h.assertTrue(FxImpact.CODEC.decode(buf).effect().elements().size() == 16, "elements clamped to 16");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "vfx")
    public static void coneFanStaysInsideTheAngle(GameTestHelper h) {
        Random rnd = new Random(1);
        double half = Math.toRadians(45 / 2.0);
        Vec3 look = new Vec3(0, 0, 1), right = new Vec3(1, 0, 0), up = new Vec3(0, 1, 0);
        double widest = 0;
        for (int i = 0; i < 5000; i++) {
            Vec3 d = FxGeom.off(look, right, up, FxMath.fanTheta(half, rnd), rnd.nextDouble() * Math.PI * 2);
            double angle = Math.acos(Math.min(1, d.dot(look)));
            h.assertTrue(angle <= half + 1e-9, "fan particle outside the cone");
            widest = Math.max(widest, angle);
        }
        h.assertTrue(widest > half * 0.97, "the fan fills the cone to its edge");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "vfx")
    public static void arcsMeetTheirEndsAndStayWithinTheJitter(GameTestHelper h) {
        Vec3 a = new Vec3(0, 0, 0), b = new Vec3(10, 0, 0);
        for (int seed = 0; seed < 50; seed++) {
            List<Vec3> arc = FxGeom.arc(a, b, 10, 0.15, new Random(seed));
            h.assertTrue(arc.size() == 11, "11 points");
            h.assertTrue(arc.get(0).equals(a) && arc.get(10).equals(b), "arc meets its ends");
            for (Vec3 p : arc) h.assertTrue(Math.hypot(p.y, p.z) <= 0.15 * 10 + 1e-9, "arc within jitter");
        }
        // same seed, same arc: every observer sees the same lightning
        h.assertTrue(FxGeom.arc(a, b, 8, 0.1, new Random(3)).equals(FxGeom.arc(a, b, 8, 0.1, new Random(3))), "seeded arcs match");
        h.succeed();
    }
}
