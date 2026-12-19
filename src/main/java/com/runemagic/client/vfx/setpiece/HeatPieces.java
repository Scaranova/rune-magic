package com.runemagic.client.vfx.setpiece;

import com.runemagic.client.vfx.FxClient;
import com.runemagic.client.vfx.VfxMesh;
import com.runemagic.client.vfx.VfxTextures;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;

import static com.runemagic.client.post.ScreenFx.Filter.*;

/** The fire-led set pieces (docs/VFX-PASS2.md section 7). */
final class HeatPieces {

    private static final Vec3 UP = new Vec3(0, 1, 0);

    private HeatPieces() {
    }

    static void add(Map<String, Piece> pieces) {
        // Black Sun: an eclipse stands where the spell lands; flares leap off its rim and fall back in, then it bursts
        // (the black heart, its disc and the implosion are WellFx)
        pieces.put("black_sun", Piece.of("fire").signature(com.runemagic.client.post.ScreenFx.Filter.COLOUR_POP)
                .cast(s -> Sky.circle(s, s.feet.add(s.aim.scale(11)), 13, 26, 70))
                .impact((s, at) -> {
                    Vec3 c = s.on(at).add(0, 2.4, 0);
                    Vec3 tilt = s.aim.scale(0.35).add(0, 0.94, 0);
                    s.ribbon(Shapes.ring(c, s.side, tilt, 2.3), 0.5, 24, 0xFFFFFF, 0xFFC247, 0xF2661B).growTicks = 6;
                    s.ribbon(Shapes.ring(c, s.side, tilt, 2.9), 0.2, 24, 0xFFC247, 0x9B6BFF).growTicks = 9;
                    for (int i = 0; i < 7; i++) {
                        double a = i * Math.PI * 2 / 7 + s.rnd.nextDouble() * 0.5, b = a + 0.5 + 0.3 * s.rnd.nextDouble();
                        Vec3 from = c.add(s.side.scale(Math.cos(a) * 1.7)).add(tilt.scale(Math.sin(a) * 1.7)),
                                to = c.add(s.side.scale(Math.cos(b) * 1.7)).add(tilt.scale(Math.sin(b) * 1.7));
                        Vec3 out = from.add(to).scale(0.5).subtract(c).normalize();
                        double reach = 1.6 + 1.6 * s.rnd.nextDouble();
                        List<Vec3> flare = new java.util.ArrayList<>();
                        for (int k = 0; k <= 12; k++) flare.add(from.lerp(to, k / 12.0).add(out.scale(Math.sin(k / 12.0 * Math.PI) * reach)));
                        s.later(2 + i * 2, () -> s.ribbon(flare, 0.28, 12, 0xFFF6CF, 0xFFC247, 0xF2661B, 0x8C2A12).growTicks = 3);
                    }
                    s.inward(c, 60, 9, VfxTextures.EMBER, true, 0.2, 18, 0xFFC247, 0xF2661B, 0xFFFFFF);
                    for (int i = 0; i < 4; i++) {
                        s.ribbon(Show.spiral(c, 8, 1.8, -1.6, 0, 0.7, i * Math.PI / 2), 0.24, 22, 0xFFC247, 0xF2661B, 0x9B6BFF).growTicks = 8;
                    }
                    s.stain(s.on(at), 5, VfxTextures.SCORCH, 0xFFFFFF, 8);
                })
                .echo((s, at) -> {
                    Vec3 g = s.on(at), c = g.add(0, 2.4, 0);
                    s.flash(c, 9, 0xFFC247, 0.9, 10);
                    s.flash(c, 5, 0xFFFFFF, 1, 5);
                    s.beam(g, g.add(0, 22, 0), 3.2, 20);
                    for (int i = 0; i < 3; i++) s.wave(g, 7 + i * 4, i == 1 ? 0x9B6BFF : 0xFFC247, 12 + i * 3, i * 3);
                    for (int i = 0; i < 9; i++) {
                        double a = i * Math.PI * 2 / 9;
                        Vec3 to = s.round(g, 7 + 2 * s.rnd.nextDouble(), a);
                        s.ribbon(Show.arch(c, to, 4 + 2 * s.rnd.nextDouble()), 0.34, 20, 0xFFF6CF, 0xFFC247, 0xF2661B, 0x8C2A12).growTicks = 5;
                        s.later(7, () -> s.burst(to, 5, VfxTextures.FLAME_LICK, true, 0.7, 18, 0.12, 0.25, 0.004, 0xFFF6CF, 0xFFC247, 0xF2661B, 0x8C2A12));
                    }
                    s.burst(c, 60, VfxTextures.EMBER, true, 0.2, 40, 0.5, 0.6, -0.02, 0xFFF6CF, 0xFFC247, 0xF2661B);
                    s.fountain(g, 12, 5, 3, VfxTextures.SMOKE_PUFF, false, 1.4, 34, 0.12, 0x55504C, 0x3B2A26);
                    s.sound("minecraft:entity.generic.explode", c, 3, 0.55f);
                }));

        // The Unmaking: a dark disc swallows the ground, debris hangs, then eight geysers and a lightning web
        pieces.put("worldbreaker", Piece.of("void").signature(EDGE_CRACKS)
                .cast(s -> {
                    Sky.veil(s, s.feet, 0x0C0014, 0.5, false, 180);
                    Sky.clouds(s, s.feet, 30, 36, 0x54386A, 140);
                })
                .impact((s, at) -> {
                    Vec3 g = s.on(at);
                    // the ground goes dark and its pieces hang
                    s.flat(g.add(0, 0.09, 0), 10, VfxTextures.VOID_STAIN, 0x0A0012, 8, 60, 20);
                    s.stain(g, 11, VfxTextures.FROST_SHEET, 0x506890, 8);
                    s.burst(g, 70, VfxTextures.STONE_PLATE, false, 0.8, 34, 0.25, 0.45, -0.002, 0x6A5A70, 0x2A2030);
                    // then it breaks: cracks to eight points, a slab torn up at each, the crown of the broken world
                    for (int i = 0; i < 8; i++) {
                        Vec3 b = s.round(g, 10, i * Math.PI / 4);
                        s.later(8, () -> Shapes.crack(s, g, b, 80));
                        double tall = i % 2 == 0 ? 9 : 6.5;
                        s.later(16 + i * 2, () -> Shapes.slab(s, b, g, tall, 100));
                    }
                    s.later(34, () -> {
                        VfxMesh heart = s.mesh(VfxMesh.Shape.DOME, g, 4, 0, VfxTextures.WHITE, 0x12041E, 22);
                        heart.additive = false;
                        heart.alpha = 0.9f;
                        heart.scaleFrom = 0.1f;
                        s.wave(g, 22, 0xB070FF, 18, 0);
                        s.wave(g, 14, 0xFFB060, 14, 4);
                        for (int i = 0; i < 4; i++) Family.strike(s, s.round(g, 10, i * Math.PI / 2 + Math.PI / 4), i * 2);
                    });
                })
                .echo((s, at) -> {
                    Vec3 g = s.on(at);
                    for (int i = 0; i < 6; i++) {
                        Vec3 b = s.round(g, 6, Math.PI / 8 + i * Math.PI / 3);
                        s.later(i, () -> Shapes.slab(s, b, g, 4.5, 36));
                        s.later(30, () -> s.burst(b.add(0, 3, 0), 16, VfxTextures.STONE_PLATE, false, 0.7, 26, 0.45, 0.5,
                                0.05, 0x8A70A8, 0x2A2030));
                    }
                    s.wave(g, 18, 0xB070FF, 16, 30);
                }));

        // Three Arguments: three comets braid one trail onto three interlocked gears
        pieces.put("siege_barrage", Piece.of("fire").signature(HEAT_SHIMMER)
                .cast(s -> {
                    for (int i = -1; i <= 1; i++) Sky.circle(s, s.feet.add(s.side.scale(i * 9)), 4.5, 22 + Math.abs(i) * 3, 70);
                })
                .impact((s, at) -> {
                    Vec3 g = s.on(at);
                    int[] rgb = {0xB070FF, 0xFF7A1E, 0x7FE8FF};
                    for (int i = 0; i < 3; i++) {
                        Vec3 c = s.round(g, 5, i * 2.094);
                        Vec3 from = g.add(Math.cos(i * 2.094) * 3, 26, Math.sin(i * 2.094) * 3);
                        s.comet(from, c, 5, 0.72, rgb[i]);
                        s.gear(c.add(0, 0.1, 0), UP, 4, 60, rgb[i], 3, i % 2 == 0 ? 5 : -5);
                        int colour = rgb[i];
                        s.later(5, () -> {
                            if (FxClient.flashesOn()) s.flash(c.add(0, 1.5, 0), 4.5, colour, 0.55, 6);
                            s.wave(c, 8, colour, 12, 0);
                        });
                    }
                    s.later(5, () -> {
                        vent(s, s.round(g, 5, 2.094), 2, 16);
                        Family.iceSpires(s, s.round(g, 5, 4.188), 3, 9, 4);
                    });
                })
                .echo((s, at) -> {
                    Vec3 g = s.on(at);
                    for (int i = 0; i < 2; i++) {
                        Vec3 c = s.round(g, 5, i * 2.094 + 1);
                        s.gear(c.add(0, 0.1, 0), UP, 3.5, 40, 0xFFC247, 3, -8);
                        // The void and fire shells echo. The ice remains planted.
                        int colour = i == 0 ? 0xB070FF : 0xFF7A1E;
                        var echo = s.ribbon(List.of(c, c.add(0, 7, 0), c.add(0, 14, 0)), 1.5, 24, colour);
                        echo.taper(1, 0.12f);
                        echo.alpha = 0.58f;
                    }
                }));

        // Fire Mission: a sky reticle with eight marks, searchlights to the landing marks, caps and fountains
        pieces.put("artillery_strike", Piece.of("fire").signature(HEAT_SHIMMER)
                .barrage((s, b) -> {
                    Vec3 c = b.centre();
                    double r = b.radius() + 4;
                    s.flat(c.add(0, 30, 0), r, VfxTextures.RETICLE, 0xFF9030, 10, 70, 20).spin = 0.6f;
                    for (int i = 0; i < Math.min(8, b.landings().size()); i++) {
                        Vec3 land = b.landings().get(i);
                        double a = i / 8.0 * Math.PI * 2;
                        Vec3 mark = c.add(Math.cos(a) * r, 30, Math.sin(a) * r);
                        s.later(2 * i, () -> {
                            s.flash(mark, 4, 0xFFC247, 0.9, 40);
                            s.ribbon(List.of(mark, land), 0.45, 30, 0xFFF2C0, 0xFF7A1E).alpha = 0.3f;
                        });
                    }
                    Sky.clouds(s, c, 26, 34, 0x8A4A2A, 90);
                })
                .impact((s, at) -> {
                    Vec3 g = s.on(at);
                    cap(s, g, 7);
                    s.stain(g, 7, VfxTextures.SCORCH, 0xFFFFFF, 15);
                })
                .echo((s, at) -> {
                    Vec3 g = s.on(at);
                    for (int i = 0; i < 3; i++) {
                        Vec3 c = s.round(g, 5, i * 2.094);
                        s.later(i * 3, () -> vent(s, c, 1, 12));
                    }
                }));

        // Open the Kiln: a grate glows, a wall of flame rolls out, then a white-hot ring drops slag
        pieces.put("kiln_heart", Piece.of("fire").signature(HEAT_SHIMMER)
                .cast(s -> {
                    Sky.clouds(s, s.feet, 22, 14, 0x3A2018, 100);
                    for (int i = -3; i <= 3; i++) {
                        for (Vec3 d : List.of(s.side, s.aim)) {
                            Vec3 across = d.equals(s.side) ? s.aim : s.side;
                            Vec3 mid = s.feet.add(across.scale(i * 1.6)).add(0, 0.08, 0);
                            var bar = s.ribbon(List.of(mid.subtract(d.scale(6)), mid, mid.add(d.scale(6))), 0.35, 40, 0xFFE6A0, 0xFF5010);
                            bar.growTicks = 8;
                        }
                    }
                    s.inward(s.feet.add(0, 0.5, 0), 90, 10, VfxTextures.EMBER, true, 0.22, 18, 0xFFE080, 0xFF6A10);
                    s.gear(s.feet.add(0, 12, 0), UP, 6, 60, 0x9A9AA0, 0, 3);
                })
                .impact((s, at) -> {
                    Vec3 g = s.on(s.feet);
                    wall(s, g, s.radius() + 4, 5, 0xFF7A1E, 26);
                    s.fountain(g, 40, 6, s.radius() + 3, VfxTextures.EMBER, true, 0.2, 40, 0.14, 0xFFE080, 0xFF6A10, 0x501000);
                    s.stain(g, s.radius() + 3, VfxTextures.SCORCH, 0xFFFFFF, 10);
                })
                .echo((s, at) -> {
                    Vec3 g = s.on(s.feet);
                    wall(s, g, s.radius() + 6, 2, 0xFFF0C0, 20);
                    for (int i = 0; i < 16; i++) {
                        Vec3 drop = s.round(g, s.radius() + 4, i * 0.39);
                        s.comet(drop.add(0, 7, 0), drop, 6, 0.35, 0xFFFFFF, 0xFF7A1E);
                        s.later(6, () -> s.flat(drop.add(0, 0.05, 0), 0.8, VfxTextures.GROUND_GLOW, 0xFF6A10, 2, 50, 20).additive = true);
                    }
                }));

        // Forge Dragon: gear jaws open at the wand, fire rolls down the cone in waves and leaves a furrow
        pieces.put("dragons_exhale", Piece.of("fire").signature(HEAT_SHIMMER)
                .cast(s -> {
                    Vec3 mouth = s.feet.add(s.aim.scale(1.5)).add(0, 4.8, 0);
                    Shapes.dragonHead(s, mouth, 130);
                    s.later(8, () -> breath(s, mouth, 0xFF9828, 0x902004));
                    s.stain(s.on(s.feet.add(s.aim.scale(7))), 4, VfxTextures.SCORCH, 0xFFFFFF, 12);
                    Sky.fall(s, s.feet.add(s.aim.scale(10)), VfxTextures.EMBER, true, 0.15, 60, 2, 12, 0xFFC060, 0x802000);
                })
                .impact((s, at) -> {
                    Vec3 g = s.on(at);
                    s.stain(g, 6, VfxTextures.SCORCH, 0xFFFFFF, 12);
                    s.burst(g, 50, VfxTextures.STONE_PLATE, false, 0.5, 30, 0.35, 0.8, 0.06, 0xFF9030, 0x40200C);
                    Shapes.moltenRocks(s, g, 3, 9);
                    wall(s, g, 6, 1.8, 0x903008, 22);
                    // the burning furrow from the jaws to the blow
                    Vec3 from = s.on(s.feet.add(s.aim.scale(2)));
                    for (int i = 1; i <= 7; i++) {
                        Vec3 p = s.on(from.lerp(g, i / 7.0));
                        s.later(i * 2, () -> s.fountain(p, 36, 1, 0.8, VfxTextures.FLAME_LICK, true, 0.8, 16, 0.08,
                                0xFF9828, 0x902004, 0x301004));
                    }
                })
                .echo((s, at) -> {
                    // the hotter second breath from the same jaws
                    Vec3 mouth = s.feet.add(s.aim.scale(1.5)).add(0, 4.8, 0);
                    s.flash(mouth, 1.6, 0x90D0FF, 0.9, 12);
                    breath(s, mouth, 0x80C0FF, 0x1838A0);
                }));

        // One Way: a corkscrew contrail down the dive, a fireball and dust ring, a flower of void petals
        pieces.put("dive_bomber", Piece.of("fire").signature(HEAT_SHIMMER)
                .cast(s -> Sky.clouds(s, s.feet.add(s.aim.scale(14)), 16, 32, 0x6A6A78, 80))
                .impact((s, at) -> {
                    Vec3 g = s.on(at), from = g.add(s.aim.scale(-12)).add(0, 26, 0);
                    for (int i = 0; i < 2; i++) {
                        var coil = Show.spiral(Vec3.ZERO, 2.5, 0.2, 0, 1, 3, i * Math.PI).stream()
                                .map(p -> from.lerp(g, p.y).add(p.x, 0, p.z)).toList();
                        s.ribbon(coil, 0.5, 30, 0xFFFFFF, 0x8A8A98);
                    }
                    cap(s, g, 6);
                    s.burst(g, 60, VfxTextures.SMOKE_PUFF, false, 1.4, 40, 0.7, 0.05, 0, 0x9A8A78, 0x4A4038);
                    petals(s, g, 5, 0xB070FF, 0x2A0A40);
                })
                .echo((s, at) -> petals(s, s.on(at), 8, 0xE0C0FF, 0x401070)));

        // Noon: a small sun sinks onto the caster, a fire wall to the full radius, then a ring of stone teeth
        pieces.put("sunfall", Piece.of("fire").signature(GOD_RAYS)
                .cast(s -> {
                    Sky.veil(s, s.feet, 0xFFD870, 0.22, true, 120);
                    for (int i = 0; i < 12; i++) {
                        int step = i;
                        s.later(i, () -> {
                            Vec3 sun = s.feet.add(0, 30 - step * 2.2, 0);
                            s.flash(sun, 9, 0xFFF4D0, 0.9, 3);
                            s.flash(sun, 14, 0xFF8A20, 0.55, 3);
                        });
                    }
                    Sky.disc(s, s.feet.add(0, 34, 0), 14, VfxTextures.SUN_DISC, 0xFFE090, true, 0.9, 0.3f, 60);
                    for (int i = 0; i < 4; i++) {
                        var loop = Show.arch(s.feet.add(Math.cos(i * 1.57) * 3, 8, Math.sin(i * 1.57) * 3),
                                s.feet.add(Math.cos(i * 1.57 + 1.2) * 3, 8, Math.sin(i * 1.57 + 1.2) * 3), 4);
                        s.ribbon(loop, 0.6, 24, 0xFFF0B0, 0xFF6A10);
                    }
                })
                .impact((s, at) -> {
                    Vec3 g = s.on(s.feet);
                    double r = s.radius() + 5;
                    wall(s, g, r, 6, 0xFF8A20, 34);
                    s.mesh(VfxMesh.Shape.DOME, g, r * 0.6, 0, VfxTextures.FIRE_CORE, 0xFFD080, 16);
                    s.stain(g, r * 0.7, VfxTextures.SCORCH, 0xFFFFFF, 12);
                    s.later(20, () -> {
                        for (int i = 0; i < 18; i++) {
                            double a = i / 18.0 * Math.PI * 2;
                            Vec3 b = s.round(g, r, a);
                            s.spike(b, Vec3.ZERO, b.add(0, 4, 0), 2.2, 60, 0xD8B080, 0x5A4030);
                            s.bolt(b.add(0, 4, 0), s.round(g, r, a + 0.35).add(0, 4, 0), 0.6, 0xC8C0FF);
                        }
                        s.flat(g.add(0, 0.07, 0), r + 1, VfxTextures.GLYPH_BRASS, 0xFFC247, 6, 40, 20).spin = 2;
                    });
                })
                .echo((s, at) -> {
                    Vec3 top = s.feet.add(0, 18, 0);
                    s.flat(top, 12, VfxTextures.SHOCKWAVE_RING, 0xFFE090, 14, 20, 20).additive = true;
                    s.wave(s.on(s.feet), s.radius() * 2 + 8, 0xFFD060, 18, 0);
                }));

        // The Verdict: one great crescent, a rift that bleeds fire, then a hollow slash crossing it
        pieces.put("headsman", Piece.of("fire").signature(INK_EDGES, IMPACT_FRAME)
                .cast(s -> {
                    // the axe is raised from the release on, before the blow finds anyone
                    Vec3 g = s.on(s.feet.add(s.aim.scale(3)));
                    Shapes.axeRaised(s, g, 30);
                })
                .impact((s, at) -> {
                    Vec3 g = s.on(at);
                    // the camera turns to the blow, wherever it was struck
                    s.beat("", at.add(0, 2, 0), 8, 0);
                    Vec3 across = Shapes.across(s, g);
                    // the axe hangs over the condemned, then falls
                    Shapes.axeBlow(s, g, 48);
                    s.later(10, () -> {
                        s.flash(g.add(0, 1, 0), 5, 0xFFFFFF, 0.9, 4);
                        var cut = s.ribbon(java.util.List.of(g.add(across.scale(-8)).add(0, 0.2, 0), g.add(0, 0.2, 0),
                                g.add(across.scale(8)).add(0, 0.2, 0)), 1.3, 36, 0xFFF0B0, 0xFF3010, 0x400400);
                        cut.facing = com.runemagic.client.vfx.VfxRibbon.Facing.GROUND;
                        s.fountain(g, 24, 2, 1.5, VfxTextures.FLAME_LICK, true, 0.7, 18, 0.16, 0xFFC860, 0xC03008, 0x401000);
                        s.burst(g, 36, VfxTextures.STONE_PLATE, false, 0.5, 24, 0.35, 0.6, 0.06, 0x8A6A50, 0x302018);
                        s.wave(g, 11, 0xFF5010, 12, 0);
                    });
                    // the after-images of the blink
                    for (int i = 1; i <= 3; i++) {
                        Vec3 ghost = s.feet.lerp(at, i / 4.0).add(0, 1, 0);
                        s.plane(ghost, s.aim, 1, VfxTextures.AFTER_IMAGE, 0xFF9050, 2, 6 + i * 2, 8).alpha = 0.6f;
                    }
                })
                .echo((s, at) -> slash(s, at.add(0, 1.5, 0), Shapes.across(s, at), -1, 6, 0x801818)));

        // Reaping: a half-circle crescent, red threads winding to a gear behind the caster and coming back green
        pieces.put("crimson_harvest", Piece.of("blood").signature(COLOUR_POP)
                .cast(s -> {
                    Sky.veil(s, s.feet, 0x40040A, 0.4, false, 110);
                    Sky.disc(s, s.feet.add(s.aim.scale(-26)).add(0, 22, 0), 9, VfxTextures.MOON_DISC, 0xE02830, false, 1, 0, 80);
                    Vec3 behind = s.on(s.feet.add(s.aim.scale(-2.5)));
                    Shapes.standingScythe(s, behind, Shapes.across(s, behind), 60);
                })
                .impact((s, at) -> {
                    Shapes.sweep(s, 1);
                    Vec3 hub = s.feet.add(s.aim.scale(-1.5)).add(0, 3.2, 0);
                    s.gear(hub, s.aim, 1.6, 40, 0xFF4050, 0, 12);
                    for (Vec3 v : s.hits()) {
                        s.ribbon(Show.arch(v, hub, 2.5), 0.22, 30, 0xFFC0C0, 0xC01020).growTicks = 8;
                        s.later(14, () -> s.ribbon(Show.spiral(s.feet, 1.4, 0.4, 0, 2.6, 1.5, v.x), 0.2, 24, 0xC0FFC0, 0x30A050));
                    }
                    s.burst(s.on(at), 60, VfxTextures.PETAL, false, 0.45, 40, 0.45, 0.45, 0.02, 0xE02838, 0x600010);
                })
                .echo((s, at) -> Shapes.sweep(s, -1)));

        // The Hunt: forked bolts hop victim to victim under small storm clouds, then one sky bolt on every link
        pieces.put("thunderhead", Piece.of("storm").signature(WHITE_OUT)
                .cast(s -> Sky.clouds(s, s.feet.add(s.aim.scale(12)), 22, 24, 0x585878, 110))
                .impact((s, at) -> {
                    List<Vec3> v = s.hits().isEmpty() ? List.of(at) : s.hits();
                    Vec3 from = s.feet.add(0, 1.4, 0);
                    for (int i = 0; i < v.size(); i++) {
                        Vec3 a = from, b = v.get(i);
                        s.later(i * 3, () -> {
                            s.bolt(a, b, 1.1, 0xB8B4FF);
                            s.bolt(a, b.add(0.6, 0.8, -0.6), 0.5, 0x8880FF);
                            Sky.clouds(s, b, 3, 4, 0x6A6A90, 30);
                        });
                        from = b;
                    }
                })
                .echo((s, at) -> {
                    for (Vec3 v : s.hits().isEmpty() ? List.of(at) : s.hits()) Family.strike(s, s.on(v), 0);
                }));
    }

    /** A wall of light standing as a ring, running out. */
    static void wall(Show s, Vec3 g, double radius, double height, int rgb, int life) {
        VfxMesh m = s.mesh(VfxMesh.Shape.CYLINDER, g, radius, height, VfxTextures.FLAME_WALL, rgb, life);
        m.scaleFrom = 0.1f;
        m.growTicks = 10;
        m.uRepeat = 12;
        m.vScroll = -0.06f;
        s.wave(g, radius, rgb, 10, 0);
    }

    /** The mushroom: a rising dome on a stem with a rolling cap. */
    static void cap(Show s, Vec3 g, double size) {
        s.mesh(VfxMesh.Shape.DOME, g, size * 0.8, 0, VfxTextures.FIRE_CORE, 0xFF9030, 14).scaleFrom = 0.2f;
        s.beam(g, g.add(0, size * 1.3, 0), size * 0.3, 34);
        VfxMesh roll = s.mesh(VfxMesh.Shape.TORUS, g.add(0, size * 1.4, 0), size * 0.75, 0, VfxTextures.SMOKE_CAP, 0x8A5A40, 46);
        roll.additive = false;
        roll.alpha = 0.8f;
        roll.scaleFrom = 0.25f;
        roll.growTicks = 18;
        roll.vScroll = 0.04f;
        s.fountain(g.add(0, size, 0), 24, 4, size * 0.4, VfxTextures.SMOKE_PUFF, false, 2, 40, 0.12, 0x4A3A34, 0x8A7A70);
    }

    /** The hot centre collapses first. A coloured, rising plume survives the overlapping shells. */
    private static void vent(Show s, Vec3 g, double radius, double height) {
        List<Vec3> axis = List.of(g, g.add(0, height * 0.45, 0), g.add(0, height, 0));
        var skin = s.ribbon(axis, 3 + radius * 0.4, 36, 0xFFB040, 0xF2661B, 0x6E2810);
        skin.tiled(VfxTextures.FLAME_WALL, 0.22f, 0.1f);
        skin.taper(1, 0.15f);
        skin.additive = false;
        skin.growTicks = 5;
        var core = s.ribbon(axis, 0.95, 14, 0xFFE6A0, 0xFF7A1E);
        core.taper(1, 0.06f);
        core.alpha = 0.66f;
        s.fountain(g, 26, 6, 1.5 + radius * 0.3, VfxTextures.FLAME_LICK, false, 1.3, 26, 0.7,
                0xFFF0B0, 0xFF7A1E, 0x501000);
    }

    private static void breath(Show s, Vec3 mouth, int hot, int body) {
        for (int wave = 0; wave < 3; wave++) {
            s.later(wave * 4, () -> {
                for (int i = -3; i <= 3; i++) {
                    Vec3 end = s.feet.add(s.aim.scale(14)).add(s.side.scale(i * 1.5)).add(0, 0.5 + (i & 1) * 0.6, 0);
                    // one ribbon a tongue: comets add one a tick and would push the head out of the capped pool
                    s.ribbon(List.of(mouth, mouth.lerp(end, 0.5).add(0, 0.6, 0), end), 0.38, 14, hot, body).growTicks = 8;
                }
                s.fountain(mouth.add(s.aim.scale(8)).add(0, -2.6, 0), 3, 5, 4, VfxTextures.FLAME_LICK, true, 0.8, 18, 0.1, hot, body);
            });
        }
    }

    private static void petals(Show s, Vec3 g, double size, int rgb, int dark) {
        for (int i = 0; i < 7; i++) {
            double a = i * Math.PI * 2 / 7;
            Vec3 tip = g.add(Math.cos(a) * size, size * 0.6, Math.sin(a) * size);
            s.spike(g, new Vec3(Math.cos(a) * 1.5, size * 0.3, Math.sin(a) * 1.5), tip, size * 0.35, 40, rgb, dark);
        }
    }

    /** A crescent standing across the aim, leaning {@code lean} (1 or -1). */
    private static void slash(Show s, Vec3 c, Vec3 across, int lean, double size, int rgb) {
        Vec3 a = c.add(across.scale(-size)).add(0, size * 0.7 * lean, 0), b = c.add(across.scale(size)).add(0, -size * 0.7 * lean, 0);
        var arc = Show.arch(a, b, size * 0.45 * lean);
        s.ribbon(arc, size * 0.3, 16, 0xFFFFFF, rgb).taper(0.05f, 0.05f);
        var rim = s.ribbon(arc, size * 0.55, 20, rgb, 0x300800);
        rim.alpha = 0.6f;
    }
}
