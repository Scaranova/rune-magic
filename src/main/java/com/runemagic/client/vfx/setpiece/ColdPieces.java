package com.runemagic.client.vfx.setpiece;

import com.runemagic.client.vfx.FxMath;
import com.runemagic.client.vfx.VfxMesh;
import com.runemagic.client.vfx.VfxRenderer;
import com.runemagic.client.vfx.VfxSculpt;
import com.runemagic.client.vfx.VfxTextures;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;

import static com.runemagic.client.post.ScreenFx.Filter.*;

/** The frost- and storm-led set pieces (docs/VFX-PASS2.md section 7). */
final class ColdPieces {

    private static final Vec3 UP = new Vec3(0, 1, 0);

    private ColdPieces() {
    }

    static void add(Map<String, Piece> pieces) {
        // The Keep: a dome built ring by ring, four brass buttresses, a lightning curtain, a fire sigil at the door
        pieces.put("winter_citadel", Piece.of("frost").signature(FROST_LENS)
                .cast(s -> {
                    Sky.fall(s, s.feet, VfxTextures.FLAKE, false, 0.14, 130, 6, 28, 0xFFFFFF, 0xC8E8FF);
                    Sky.aurora(s, s.feet, 140);
                })
                .impact((s, at) -> {
                    Vec3 g = s.on(s.feet);
                    double r = Math.max(7, s.radius() + 2);
                    for (int i = 0; i < 6; i++) {
                        double y = r * Math.sin(i * 0.25), ring = r * Math.cos(i * 0.25);
                        s.later(i * 3, () -> {
                            VfxMesh band = s.mesh(VfxMesh.Shape.CYLINDER, g.add(0, y, 0), ring, r * 0.24, VfxTextures.DOME_PANEL, 0xBFE8FF, 70);
                            band.uRepeat = 16;
                            s.sound("minecraft:block.amethyst_block.chime", g.add(0, y, 0), 2f, 0.6f);
                        });
                    }
                    for (int i = 0; i < 4; i++) {
                        double a = i * Math.PI / 2 + 0.78;
                        Vec3 b = s.round(g, r + 1, a);
                        s.spike(b, new Vec3(Math.cos(a), 0, Math.sin(a)).scale(1.5), g.add(0, r * 1.05, 0), 1.1, 80, 0xFFD87A, 0x8A6420);
                    }
                    Vec3 post = s.round(g, r, 2.2), other = s.round(g, r, 2.9);
                    for (int i = 0; i < 6; i++) s.later(i * 5, () -> s.bolt(post.add(0, 4, 0), other.add(0, 4, 0), 0.5, 0xB8B4FF));
                    s.beat("wall", g.add(0, r * 0.6, 0), r, 0);
                    Vec3 door = s.on(g.add(s.aim.scale(r)));
                    s.beat("door", door.add(0, 1.5, 0), 3, 0);
                    s.plane(door.add(0, 2.5, 0), s.aim, 1.8, VfxTextures.ELEMENT_SIGIL, 0xFF8A30, 8, 60, 20).additive = true;
                    s.stain(g, r, VfxTextures.FROST_SHEET, 0xFFFFFF, 10);
                })
                .echo((s, at) -> {
                    Vec3 g = s.on(s.feet);
                    double r = Math.max(7, s.radius() + 2);
                    for (int i = 0; i < 6; i++) {
                        int k = i;
                        s.later(i * 2, () -> s.flat(g.add(0, r * Math.sin(k * 0.25), 0), r * Math.cos(k * 0.25),
                                VfxTextures.SHOCKWAVE_RING, 0xFFFFFF, 3, 1, 6).additive = true);
                    }
                }));

        // The Forecast: ice comets, a crown per impact, frost sheets that merge, arcs webbing the craters
        pieces.put("whiteout", Piece.of("frost").signature(FROST_LENS)
                .barrage((s, b) -> {
                    Vec3 c = b.centre();
                    double r = b.radius() + 8;
                    Sky.veil(s, c, 0xEAF4FF, 0.3, true, 150);
                    Sky.aurora(s, c, 150);
                    Sky.fall(s, c, VfxTextures.FLAKE, false, 0.16, 120, 8, r, 0xFFFFFF, 0xD0ECFF);
                    List<Vec3> marks = b.landings();
                    for (int i = 0; i < Math.min(10, marks.size()); i++) {
                        Vec3 land = marks.get(i), prev = i == 0 ? null : marks.get(i - 1);
                        int t = b.impactTicks().get(Math.min(i, b.impactTicks().size() - 1));
                        s.comet(land.add(-6, 28, -6), land, Math.max(2, t), 0.6, 0xFFFFFF, 0x9FDCFF);
                        s.later(t, () -> {
                            crown(s, s.on(land), 2.4, 3.2);
                            s.stain(s.on(land), 3, VfxTextures.FROST_SHEET, 0xFFFFFF, 8);
                            if (prev != null) s.bolt(prev.add(0, 1, 0), land.add(0, 1, 0), 0.4, 0xB8B4FF);
                        });
                    }
                })
                .impact((s, at) -> crown(s, s.on(at), 3, 4))
                .echo((s, at) -> {
                    Vec3 g = s.on(at);
                    s.burst(g.add(0, 2, 0), 80, VfxTextures.ICE_SHARD, false, 0.4, 30, 0.9, 0.4, 0.04, 0xFFFFFF, 0x9FDCFF);
                    s.wave(g, 14, 0xD8F4FF, 14, 0);
                }));

        // From the Deep: freezing mist, undertow ribbons, ice ribs in two rows: a ribcage down the cone
        pieces.put("leviathans_breath", Piece.of("frost").signature(FROST_LENS)
                .cast(s -> {
                    Sky.veil(s, s.feet, 0x06303A, 0.45, false, 150);
                    Sky.fall(s, s.feet.add(s.aim.scale(10)), VfxTextures.FLAKE, false, 0.12, 100, 4, 18, 0xC0F0FF, 0x70A0C0);
                    for (int i = -3; i <= 3; i++) {
                        Vec3 end = s.feet.add(s.aim.scale(16)).add(s.side.scale(i * 2.2)).add(0, 1, 0);
                        var current = s.ribbon(Show.arch(end, s.feet.add(0, 0.6, 0), 1.2), 0.8, 40, 0x2A5080, 0x041018);
                        current.additive = false;
                        current.taper(0.3f, 1);
                        current.growTicks = 5 + Math.abs(i);
                    }
                    s.fountain(s.feet.add(s.aim.scale(7)), 14, 8, 4, VfxTextures.STEAM_PUFF, false, 1.6, 40, 0.02, 0xD8F6FF, 0x90C0D0);
                })
                .impact((s, at) -> {
                    for (int i = 1; i <= 7; i++) {
                        Vec3 mid = s.feet.add(s.aim.scale(i * 2.2));
                        double w = 1.6 + i * 0.5;
                        s.later(i, () -> rib(s, mid, w, s.tone.hot()));
                    }
                    s.later(8, () -> {
                        Vec3 g = s.on(at);
                        crown(s, g, 3.5, 6);
                        for (int k = 0; k < 4; k++) s.bolt(g.add(0, 3, 0), s.round(g, 6, k * 1.6).add(0, 0.5, 0), 0.5, 0xB8B4FF);
                    });
                })
                .echo((s, at) -> {
                    for (int i = 1; i <= 7; i++) {
                        Vec3 mid = s.feet.add(s.aim.scale(i * 2.2)).add(0, 3, 0);
                        s.later(i, () -> s.burst(mid, 12, VfxTextures.ICE_SHARD, false, 0.35, 24, 0.3, 0.3, 0.05, 0xFFFFFF, 0x70C0E0));
                    }
                    s.sound("minecraft:entity.elder_guardian.curse", at, 1.5f, 0.7f);
                }));

        // The Rampart: merlons rise along the line, a lightning curtain between pylons, a dark trap glyph at the aim
        pieces.put("thunder_rampart", Piece.of("storm").signature(WHITE_OUT)
                .cast(s -> {
                    for (int i = -2; i <= 2; i++) Sky.clouds(s, s.feet.add(s.aim.scale(14)).add(s.side.scale(i * 10)), 9, 26, 0x505070, 120);
                })
                .impact((s, at) -> {
                    Vec3 base = s.on(at);
                    for (int i = -6; i <= 6; i++) {
                        Vec3 m = s.on(base.add(s.side.scale(i * 1.6)));
                        s.later(i + 6, () -> {
                            s.spike(m, Vec3.ZERO, m.add(0, Math.floorMod(Integer.hashCode((int) (m.x * 7)), 2) + 3, 0), 1.5, 100, 0xC8A878, 0x4A3A28);
                            s.burst(m, 8, VfxTextures.PEBBLE, false, 0.2, 20, 0.2, 0.3, 0.04, 0xA08060, 0x50402A);
                        });
                    }
                    Vec3 left = s.on(base.add(s.side.scale(-11))), right = s.on(base.add(s.side.scale(11)));
                    for (Vec3 pylon : List.of(left, right)) {
                        s.beam(pylon, pylon.add(0, 8, 0), 0.9, 90);
                        s.gear(pylon.add(0, 8, 0), s.aim, 1.3, 70, 0xFFC247, 0, 10);
                        s.bolt(pylon.add(0, 26, 0), pylon.add(0, 8, 0), 0.9, 0xB8B4FF);
                    }
                    for (int i = 0; i < 16; i++) {
                        double y = 2 + i % 4 * 1.6;
                        s.later(12 + i * 3, () -> s.bolt(left.add(0, y, 0), right.add(0, y, 0), 0.5, 0xB8B4FF));
                    }
                    s.beat("wall", base.add(0, 3, 0), 10, 0);
                    Vec3 trap = s.on(base.add(s.aim.scale(3)));
                    s.beat("trap", trap, 3, 0);
                    s.flat(trap.add(0, 0.07, 0), 2.6, VfxTextures.TRAP_GLYPH, 0x8050C0, 8, 90, 20).spin = -2;
                })
                .echo((s, at) -> {
                    Vec3 base = s.on(at);
                    for (int i = -6; i <= 6; i += 2) Family.strike(s, s.on(base.add(s.side.scale(i * 1.6))), (i + 6) / 2);
                }));

        // Full Generator: three torus coils round the caster, who becomes a Tesla coil
        pieces.put("dynamo_storm", Piece.of("storm").signature(WHITE_OUT)
                .cast(s -> {
                    Sky.circle(s, s.feet, 12, 26, 90);
                    for (int i = 0; i < 3; i++) {
                        VfxMesh coil = s.mesh(VfxMesh.Shape.TORUS, s.feet.add(0, 0.5 + i * 1.1, 0), 3.4 - i * 0.6, 0,
                                VfxTextures.PLASMA_BALL, 0x9CC0FF, 70);
                        coil.additive = false;
                        coil.alpha = 0.72f;
                        coil.spin = (i % 2 == 0 ? 9 : -12) + i * 3;
                        coil.growTicks = 8 + i * 3;
                    }
                })
                .impact((s, at) -> {
                    Vec3 head = s.feet.add(0, 2.6, 0);
                    for (int i = 0; i < 6; i++) {
                        int k = i;
                        s.later(i * 3, () -> {
                            Vec3 prev = head;
                            for (Vec3 v : s.hits()) {
                                s.bolt(prev, v, 0.9, 0xB8B4FF);
                                prev = v;
                            }
                            s.bolt(s.round(s.feet, 7, k * 1.9).add(0, 0.2, 0), head, 0.6, 0x8880FF);
                            for (int j = -2; j <= 2; j++) {
                                s.bolt(head, head.add(s.aim.scale(12)).add(s.side.scale(j * 3 + s.rnd.nextDouble())), 0.35, 0xD0C8FF);
                            }
                        });
                    }
                    s.flash(head, 5, s.tone.rgb(), 0.52, 5);
                    s.stain(s.on(at), 6, VfxTextures.LICHTENBERG, 0xB8B4FF, 6);
                })
                .echo((s, at) -> {
                    for (int i = 0; i < 10; i++) Family.strike(s, s.round(s.feet, 8, i * 0.63), i);
                }));

        // Let Go: a black sphere with a photon ring, a disc of sparks, silence, then a white-blue nova
        pieces.put("event_horizon", Piece.of("void").signature(COLOUR_POP)
                .cast(s -> Sky.circle(s, s.feet.add(s.aim.scale(12)), 16, 28, 80))
                .impact((s, at) -> {
                    Vec3 c = at.add(0, 3.4, 0);
                    // a black sphere, its tilted ring of light, everything falling in
                    for (int half = 1; half >= -1; half -= 2) {
                        VfxMesh hole = s.mesh(VfxMesh.Shape.DOME, c, 2.4, half * 2.4, VfxTextures.WHITE, 0x000000, 38);
                        hole.additive = false;
                        hole.alpha = 0.97f;
                        hole.rim = 0;
                        hole.growTicks = 14;
                    }
                    Vec3 tilt = s.aim.scale(0.9).add(0, 0.42, 0);
                    s.ribbon(Shapes.ring(c, s.side, tilt, 4.2), 0.45, 38, 0xFFFFFF, 0xFFB870, 0x8040E0).growTicks = 10;
                    s.ribbon(Shapes.ring(c, s.side, tilt, 5.6), 0.16, 38, 0xD0A8FF, 0x6020B0).growTicks = 14;
                    for (int i = 0; i < 4; i++) {
                        s.ribbon(Show.spiral(c, 10, 2.6, -3, 0, 0.8, i * Math.PI / 2), 0.2, 30, 0xE8D0FF, 0x7030C0).growTicks = 12;
                    }
                    s.flat(s.on(at).add(0, 0.09, 0), 7, VfxTextures.VOID_STAIN, 0x0A0012, 10, 44, 20);
                    s.inward(c, 70, 11, VfxTextures.SPARK_STREAK, true, 0.16, 26, 0xFFFFFF, 0xB070FF);
                    s.burst(s.on(at), 24, VfxTextures.STONE_PLATE, false, 0.6, 36, 0.12, 0.5, -0.004, 0x5A4A70, 0x1A1024);
                    // a breath of nothing, then it lets go
                    s.later(46, () -> nova(s, c, 9));
                })
                .echo((s, at) -> nova(s, at.add(0, 3.4, 0), 13)));

        // Counter: six lightning needles float round the caster, then all of them strike the attacker at once
        pieces.put("storm_riposte", Piece.of("storm").signature(WHITE_OUT)
                .cast(s -> {
                    Sky.clouds(s, s.feet, 14, 22, 0x505070, 200);
                    for (int i = 0; i < 6; i++) {
                        double a = i * Math.PI / 3;
                        Vec3 n = s.feet.add(Math.cos(a) * 2, 1.2, Math.sin(a) * 2);
                        var needle = s.ribbon(List.of(n, n.add(0, 1.1, 0)), 0.18, 160, 0xFFFFFF, 0xB8B4FF);
                        needle.flicker = true;
                        needle.taper(0.1f, 1);
                    }
                })
                .impact((s, at) -> {
                    for (int i = 0; i < 6; i++) {
                        double a = i * Math.PI / 3;
                        s.bolt(s.feet.add(Math.cos(a) * 2, 1.8, Math.sin(a) * 2), at, 0.8, 0xB8B4FF);
                    }
                    Family.strike(s, at, 0);
                    s.flash(at, 8, 0xFFFFFF, 1, 5);
                    s.stain(s.on(at), 4, VfxTextures.LICHTENBERG, 0xB8B4FF, 6);
                }));

        // Creeping Barrage: a dirt curtain per impact, a ground bolt to the next crater, then lightning down the line
        pieces.put("rolling_thunder", Piece.of("earth").signature(EDGE_CRACKS)
                .barrage((s, b) -> {
                    List<Vec3> marks = b.landings();
                    for (int i = 0; i < marks.size(); i++) {
                        Vec3 land = marks.get(i), next = i + 1 < marks.size() ? marks.get(i + 1) : null;
                        int t = b.impactTicks().get(Math.min(i, b.impactTicks().size() - 1));
                        s.later(t, () -> {
                            Vec3 g = s.on(land);
                            VfxMesh dirt = s.mesh(VfxMesh.Shape.CYLINDER, g, 2.2, 3.5, VfxTextures.DUST_CURTAIN, 0xA88860, 22);
                            dirt.additive = false;
                            dirt.vScroll = -0.05f;
                            s.stain(g, 2.5, VfxTextures.CRACK_WEB, 0xFFFFFF, 10);
                            if (next != null) s.bolt(g.add(0, 0.3, 0), next.add(0, 0.3, 0), 0.6, 0xB8B4FF);
                            s.flash(g.add(land.x % 3, 30, 0), 14, 0xC8C0FF, 0.5, 4);
                        });
                    }
                })
                .impact((s, at) -> Family.spires(s, s.on(at), 2.5, 7, 2.5))
                .echo((s, at) -> {
                    for (int i = 0; i < 9; i++) Family.strike(s, s.on(s.feet.add(s.aim.scale(6 + i * 3))), i);
                }));

        // Search and Destroy: a reticle per victim, arcs, a sweeping beam and a molten cut line
        pieces.put("hunter_killer", Piece.of("storm").signature(STREAK)
                .cast(s -> {
                    Vec3 from = s.feet.add(0, 30, 0);
                    Sky.circle(s, s.feet, 5, 30, 60);
                    s.ribbon(List.of(from, s.on(s.feet.add(s.aim.scale(12)))), 0.15, 30, 0xFF4040);
                })
                .impact((s, at) -> {
                    List<Vec3> v = s.hits().isEmpty() ? List.of(at) : s.hits();
                    for (int i = 0; i < v.size(); i++) {
                        Vec3 t = v.get(i);
                        s.later(i * 2, () -> {
                            s.flat(s.on(t).add(0, 0.1, 0), 1.8, VfxTextures.RETICLE, 0xFF5030, 4, 20, 8).spin = 7;
                            s.bolt(s.feet.add(0, 4, 0), t, 0.5, 0xB8B4FF);
                        });
                    }
                    s.later(8, () -> cut(s, s.on(at), s.side));
                })
                .echo((s, at) -> cut(s, s.on(at), s.aim)));

        // Spear of the World: three rings stack up, the column pierces the sky circle and shatters it
        pieces.put("colossal_lance", Piece.of("fire").signature(EDGE_CRACKS)
                .cast(s -> Sky.clouds(s, s.feet.add(s.aim.scale(14)), 18, 34, 0x9A8070, 120))
                .impact((s, at) -> {
                    Vec3 g = s.on(at), top = g.add(0, 36, 0);
                    s.beam(g, g.add(0, 48, 0), 5, 40);
                    Sky.circle(s, g, 12, 36, 4);
                    s.later(5, () -> {
                        s.burst(top, 50, VfxTextures.STONE_PLATE, false, 1.2, 50, 0.6, 0.1, 0.04, 0xFFC247, 0x8A5A10);
                        s.flash(top, 14, 0xFFF0C0, 0.9, 8);
                    });
                    s.stain(g, 8, VfxTextures.CRACK_WEB, 0xFFFFFF, 12);
                })
                .echo((s, at) -> {
                    Vec3 g = s.on(at);
                    for (int i = 0; i < 10; i++) {
                        int k = i;
                        s.later(i, () -> {
                            VfxMesh seg = s.mesh(VfxMesh.Shape.CYLINDER, g.add(0, k * 2.4, 0), 2.4, 2, VfxTextures.BASALT_SEGMENT, 0xE0B070, 40 - k);
                            seg.additive = false;
                            seg.alpha = 0.9f;
                            seg.uRepeat = 6;
                        });
                    }
                    s.fountain(g.add(0, 24, 0), 30, 4, 7, VfxTextures.PEBBLE, false, 0.4, 50, -0.4, 0xC89A5A, 0x503820);
                }));
    }

    /** An ice crown: a ring of spikes leaning out. */
    static void crown(Show s, Vec3 g, double radius, double height) {
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            Vec3 b = g.add(Math.cos(a) * radius, 0, Math.sin(a) * radius);
            s.spike(b, Vec3.ZERO, b.add(Math.cos(a) * radius * 0.6, height, Math.sin(a) * radius * 0.6), radius * 0.3, 80, 0xF4FCFF, 0x6AB0E0);
        }
        s.wave(g, radius * 2.5, 0xD8F4FF, 10, 0);
    }

    private static void rib(Show s, Vec3 mid, double w, int rgb) {
        Vec3 a = s.on(mid.subtract(s.side.scale(w)));
        Vec3 b = s.on(mid.add(s.side.scale(w)));
        if (s.ctx.beauty < 0.75 || Math.abs(a.y - b.y) > 0.4 || !VfxRenderer.hasSculptRoom()) {
            // Trace each bank independently where one solid pair would leave a floating root.
            for (Vec3 foot : List.of(a, b)) {
                Vec3 end = mid.add(0, 1.27 * w, 0).subtract(s.aim.scale(0.34 * w));
                var arc = s.ribbon(Show.arch(foot, end, w * 0.4), w * 0.18, 70, 0x4C86C6, rgb);
                arc.additive = false;
                arc.taper(1, 0.06f);
            }
            return;
        }
        Vec3 root = a.lerp(b, 0.5);
        // The break through the surface takes four ticks. The tips then stay still in the mist.
        VfxSculpt pair = s.sculpt(Sculpts.ribs(), 70, age -> {
            double buried = 1 - FxMath.burst(Math.min(1, age / 4));
            return new VfxSculpt.Pose(root.add(0, -1.3 * w * buried, 0), UP, s.aim, w);
        });
        if (pair != null) {
            pair.growTicks = 2;
            pair.underRgb = 0x2A5080;
            pair.hotRgb = 0x8FD3F4;
            pair.rimRgb = 0xD8F6FF;
            pair.rim = 0.38f;
        }
    }

    private static void nova(Show s, Vec3 c, double r) {
        VfxMesh shell = s.mesh(VfxMesh.Shape.DOME, c, r, 0, VfxTextures.DOME_PANEL, 0x8060E0, 16);
        shell.scaleFrom = 0.1f;
        shell.alpha = 0.22f;
        s.flash(c, r * 0.35, 0xFFFFFF, 0.8, 4);
        for (int i = 0; i < 10; i++) {
            double a = i * Math.PI / 5;
            s.bolt(c, c.add(Math.cos(a) * r, (i % 3 - 1) * 2.5, Math.sin(a) * r), 0.45, 0x9F80FF);
        }
        Vec3 g = s.on(c);
        s.wave(g, r * 1.6, 0xC8B0FF, 16, 0);
        s.wave(g, r, 0x8040E0, 12, 4);
    }

    /** A molten line burnt across the ground along {@code along}, drawn by a sweeping beam. */
    private static void cut(Show s, Vec3 g, Vec3 along) {
        Vec3[] prev = {g.add(along.scale(-9)).add(0, 0.1, 0)};
        Vec3 from = prev[0];
        for (int i = 1; i <= 12; i++) {
            int k = i;
            s.later(i, () -> {
                Vec3 next = s.on(from.add(along.scale(k * 1.5))).add(0, 0.1, 0);
                s.beam(next.add(0, 24, 0), next, 0.7, 3);
                s.ribbon(List.of(prev[0], next), 0.5, 90, 0xFFF0C0, 0xFF6A10, 0x501000);
                prev[0] = next;
            });
        }
    }
}
