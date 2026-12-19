package com.runemagic.client.vfx.setpiece;

import com.runemagic.client.vfx.VfxMesh;
import com.runemagic.client.vfx.VfxTextures;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;

import static com.runemagic.client.post.ScreenFx.Filter.*;

/** The void-, life- and earth-led set pieces (docs/VFX-PASS2.md section 7). */
final class SpiritPieces {

    private static final Vec3 UP = new Vec3(0, 1, 0);

    private SpiritPieces() {
    }

    static void add(Map<String, Piece> pieces) {
        // Open Grave: the ground turns black under a spiral, a dark ribbon drags each victim in, the well tolls
        pieces.put("gravewell", Piece.of("void").signature(VOID_SWIRL, COLOUR_POP)
                .impact((s, at) -> {
                    Vec3 g = s.on(at);
                    double r = s.radius() + 3;
                    s.stain(g, r, VfxTextures.VOID_STAIN, 0xFFFFFF, 7);
                    s.flat(g.add(0, 0.1, 0), r, VfxTextures.VOID_SWIRL, 0x6030A0, 8, 60, 20).spin = -5;
                    for (Vec3 v : s.hits()) s.ribbon(Show.arch(v, g.add(0, 0.3, 0), 1.5), 0.6, 40, 0x6030A0, 0x080010).additive = false;
                    for (int i = 0; i < 5; i++) s.ribbon(Show.spiral(g, r, 0.5, 0.2, 0.2, 1.2, i * 1.26), 0.5, 50, 0xB070FF, 0x200840);
                    VfxMesh dark = s.mesh(VfxMesh.Shape.CYLINDER, g, r * 0.5, 30, VfxTextures.WHITE, 0x0A0014, 60);
                    dark.additive = false;
                    dark.alpha = 0.45f;
                    dark.rim = 0;
                    s.fountain(g.add(0, 14, 0), 40, 4, r * 0.5, VfxTextures.VOID_SHARD, false, 0.35, 45, -0.3, 0xC090FF, 0x200840);
                })
                .echo((s, at) -> {
                    Vec3 g = s.on(at);
                    s.sound("minecraft:block.bell.use", g, 3f, 0.5f);
                    s.inward(g.add(0, 0.4, 0), 70, s.radius() + 6, VfxTextures.SMOKE_PUFF, false, 0.9, 16, 0x8A7A90, 0x201828);
                    s.flat(g.add(0, 0.12, 0), s.radius() + 6, VfxTextures.SHOCKWAVE_RING, 0xB070FF, 16, 0, 6);
                }));

        // Soft Landing: a dust well, one silent second, then the largest fireball in the game
        pieces.put("collapse_shell", Piece.of("void").signature(VOID_SWIRL, COLOUR_POP)
                .cast(s -> Sky.clouds(s, s.feet.add(s.aim.scale(16)), 26, 34, 0x50304A, 120))
                .impact((s, at) -> {
                    Vec3 g = s.on(at);
                    s.stain(g, 6, VfxTextures.VOID_STAIN, 0xFFFFFF, 6);
                    s.inward(g.add(0, 0.3, 0), 80, 11, VfxTextures.SMOKE_PUFF, false, 0.8, 18, 0x9A8A78, 0x302030);
                    s.ribbon(List.of(s.feet.add(0, 2, 0), s.feet.lerp(g, 0.5).add(0, 14, 0), g), 0.7, 30, 0xB070FF, 0x200840);
                })
                .echo((s, at) -> {
                    Vec3 g = s.on(at);
                    HeatPieces.cap(s, g, 12);
                    HeatPieces.wall(s, g, 16, 3, 0xFF7A1E, 24);
                    s.stain(g, 9, VfxTextures.SCORCH, 0xFFFFFF, 14);
                    s.flash(g.add(0, 30, 0), 20, 0xFF4020, 0.5, 20);
                }));

        // Nave of Light: eight ribs meeting in a vault, glass between them, a rose window at the apex
        pieces.put("cathedral", Piece.of("life").signature(GOD_RAYS)
                .cast(s -> {
                    Sky.veil(s, s.feet, 0xFFF4C8, 0.18, true, 130);
                    Sky.rays(s, s.feet, 26, 7, 90);
                })
                .impact((s, at) -> {
                    Vec3 g = s.on(s.feet), apex = g.add(0, 13, 0);
                    for (int i = 0; i < 8; i++) {
                        double a = i * Math.PI / 4;
                        Vec3 foot = s.round(g, 10, a), elbow = g.add(Math.cos(a) * 9, 9, Math.sin(a) * 9);
                        s.later(i, () -> s.ribbon(List.of(foot, foot.lerp(elbow, 0.6), elbow, elbow.lerp(apex, 0.6).add(0, 0.8, 0), apex),
                                0.8, 90, 0xFFF8D8, 0xFFD870).growTicks = 10);
                        s.later(12 + i, () -> s.plane(g.add(Math.cos(a + 0.39) * 9.4, 4.5, Math.sin(a + 0.39) * 9.4),
                                new Vec3(Math.cos(a + 0.39), 0, Math.sin(a + 0.39)), 3, VfxTextures.STAINED_GLASS, 0xFFFFFF, 8, 60, 20).alpha = 0.55f);
                    }
                    s.gear(apex, UP, 3.5, 70, 0xFFD870, 4, 2);
                    for (int i = -2; i <= 2; i++) {
                        Vec3 p = g.add(s.aim.scale(11)).add(s.side.scale(i * 2)).add(0, 3 + (2 - Math.abs(i)) * 2, 0);
                        s.later(20, () -> s.bolt(g.add(s.aim.scale(11)).add(0, 0.5, 0), p, 0.4, 0xD8D0FF));
                    }
                })
                .echo((s, at) -> {
                    Vec3 g = s.on(s.feet);
                    s.sound("minecraft:block.bell.use", g, 3f, 0.7f);
                    for (int i = 0; i < 6; i++) {
                        int k = i;
                        s.later(i * 2, () -> s.flat(g.add(0, 13 - k * 2.2, 0), 2 + k * 1.6, VfxTextures.SHOCKWAVE_RING, 0xFFE9A0, 3, 1, 5).additive = true);
                    }
                }));

        // Honey Glass: an amber dome with honeycomb and running honey, victims cased in amber under a stopped cog
        pieces.put("amber_prison", Piece.of("earth").signature(GRADE)
                .cast(s -> s.fountain(s.feet.add(s.aim.scale(10)).add(0, 4, 0), 100, 2, 10, VfxTextures.LIFE_MOTE, true, 0.14, 60, 0.005,
                        0xFFE090, 0xC88010))
                .impact((s, at) -> {
                    Vec3 g = s.on(at);
                    double r = s.radius() + 3;
                    VfxMesh dome = s.mesh(VfxMesh.Shape.DOME, g, r, 0, VfxTextures.HONEYCOMB, 0xFFB020, 90);
                    dome.uRepeat = 8;
                    dome.vRepeat = 3;
                    VfxMesh drip = s.mesh(VfxMesh.Shape.CYLINDER, g, r * 0.98, r * 0.5, VfxTextures.DUST_CURTAIN, 0xE08800, 90);
                    drip.vScroll = -0.008f;
                    drip.uRepeat = 10;
                    for (Vec3 v : s.hits()) {
                        for (int i = 0; i < 4; i++) {
                            Vec3 n = new Vec3(Math.cos(i * 1.57), 0, Math.sin(i * 1.57));
                            s.plane(v.add(n.scale(0.7)), n, 0.8, VfxTextures.HONEYCOMB, 0xFFC040, 6, 70, 10).alpha = 0.7f;
                        }
                        s.flat(v.add(0, 1.6, 0), 1, VfxTextures.PLANET_COG, 0xC89030, 6, 70, 10);
                    }
                })
                .echo((s, at) -> {
                    Vec3 g = s.on(at);
                    double r = s.radius() + 3;
                    for (int i = 0; i < 14; i++) {
                        double a = i * 2.4, y = 0.15 + i % 5 * 0.16;
                        Vec3 cell = g.add(Math.cos(a) * r * Math.cos(y * 1.5), r * Math.sin(y * 1.5), Math.sin(a) * r * Math.cos(y * 1.5));
                        s.later(i, () -> s.flash(cell, 2.4, 0xFFD870, 0.9, 10));
                    }
                }));

        // Communion: a tree of light, a branch arcing to every ally, a canopy of leaves, flowers opening
        pieces.put("great_communion", Piece.of("life").signature(GOD_RAYS)
                .cast(s -> {
                    Sky.veil(s, s.feet, 0xD8FFD0, 0.16, true, 130);
                    Sky.fall(s, s.feet, VfxTextures.PETAL, false, 0.22, 110, 4, 30, 0xFFFFFF, 0xFFD0E8);
                })
                .impact((s, at) -> {
                    Vec3 g = s.on(s.feet), crown = g.add(0, 11, 0);
                    // Two leafy strands give the bright sap a silhouette even inside the healing dome.
                    for (int i = 0; i < 3; i++) {
                        boolean sap = i == 0;
                        var strand = s.ribbon(Show.spiral(g, 1.2, 0.5, 0, 11, 1.2, i * 2.09),
                                sap ? 0.4 : 0.66, 90, sap ? 0xF0FFE0 : 0x9BE36A, sap ? 0x7CFF8A : 0x3FA34D);
                        strand.additive = sap;
                        strand.growTicks = 12;
                        strand.taper(1, 0.58f);
                    }
                    for (Vec3 v : s.hits()) {
                        s.later(8, () -> {
                            s.ribbon(Show.arch(crown, v, 3), 0.3, 60, 0xF0FFE0, 0x7CFF8A).growTicks = 12;
                            s.later(12, () -> s.burst(v, 14, VfxTextures.PETAL, false, 0.3, 30, 0.15, 0.2, 0.01, 0xFFFFFF, 0x90FF90));
                        });
                    }
                    VfxMesh canopy = s.mesh(VfxMesh.Shape.TORUS, crown.add(0, 1, 0), 7, 0, VfxTextures.VINE, 0x80FF90, 80);
                    canopy.uRepeat = 20;
                    canopy.spin = 1;
                    for (int i = 0; i < 18; i++) {
                        Vec3 f = s.round(g, 2 + i % 6 * 1.6, i * 2.4);
                        s.later(10 + i, () -> s.flat(f.add(0, 0.08, 0), 0.7, VfxTextures.BLOOM, 0xFFFFFF, 10, 70, 20));
                    }
                    s.beat("trunk", g.add(0, 5, 0), 4, 0);
                })
                .echo((s, at) -> {
                    Vec3 crown = s.on(s.feet).add(0, 11, 0);
                    for (Vec3 v : s.hits()) s.comet(crown, v, 10, 0.4, 0xFFFFFF, 0x7CFF8A);
                }));

        // Hymn in Stone: plates in four rings, one per bass note, locking onto the allies; stave lines round the caster
        pieces.put("bulwark_hymn", Piece.of("earth").signature(GOD_RAYS)
                .cast(s -> {
                    for (int i = 0; i < 5; i++) {
                        s.ribbon(Show.spiral(s.feet, 2.6 + i * 0.3, 2.6 + i * 0.3, 1, 1.4, 1, i * 0.1), 0.05, 80, 0xFFE0B0);
                    }
                    for (int i = 0; i < 4; i++) {
                        int k = i;
                        s.later(i * 8, () -> {
                            double r = 4 + k * 3;
                            s.sound("minecraft:block.note_block.bass", s.feet, 3f, 0.5f + k * 0.12f);
                            s.flat(s.feet.add(0, 28, 0), r * 1.6, VfxTextures.SHOCKWAVE_RING, 0xFFE0B0, 10, 0, 8).additive = true;
                            for (int j = 0; j < 8 + k * 2; j++) {
                                Vec3 b = s.round(s.feet, r, j * Math.PI * 2 / (8 + k * 2));
                                s.spike(b, Vec3.ZERO, b.add(0, 2.4, 0), 1.3, 36, 0xD8B888, 0x6A5438);
                            }
                        });
                    }
                })
                .impact((s, at) -> {
                    for (Vec3 v : s.hits()) {
                        s.comet(s.round(s.feet, 8, v.x).add(0, 2, 0), v, 6, 0.6, 0xFFE0B0, 0x8A6A40);
                        s.later(6, () -> {
                            s.flash(v, 3, 0xFFFFFF, 0.9, 5);
                            s.gear(v.add(0, 1.4, 0), UP, 0.9, 40, 0xC89A5A, 0, 6);
                        });
                    }
                    s.stain(s.on(at), 6, VfxTextures.CRACK_WEB, 0xFFE0B0, 8);
                })
                .echo((s, at) -> {
                    for (Vec3 v : s.hits()) {
                        s.ribbon(Show.spiral(v, 0.9, 0.9, -0.9, 1.2, 1.5, 0), 0.12, 24, 0xFFFFFF, 0xFFC247);
                    }
                    s.wave(s.on(s.feet), 16, 0xFFE0B0, 16, 0);
                }));

        // The Ledger: a light gear that sends motes to allies, a dark one that draws red threads from enemies
        pieces.put("mercy_and_malice", Piece.of("life").signature(GRADE)
                .cast(s -> {
                    Sky.disc(s, s.feet.add(s.side.scale(14)).add(0, 28, 0), 14, VfxTextures.SOFT_DOT, 0xFFF4C0, true, 0.6, 0, 100);
                    Sky.disc(s, s.feet.add(s.side.scale(-14)).add(0, 28, 0), 14, VfxTextures.SOFT_DOT, 0x10001C, false, 0.85, 0, 100);
                    s.gear(s.on(s.feet.add(s.side.scale(3.2))).add(0, 0.1, 0), UP, 3.2, 90, 0xFFF0B0, 0, 4);
                    s.gear(s.on(s.feet.add(s.side.scale(-3.2))).add(0, 0.1, 0), UP, 3.2, 90, 0x6030A0, 0, -4);
                })
                .impact((s, at) -> {
                    Vec3 orb = s.feet.add(0, 2.4, 0);
                    s.flash(orb, 3, 0xFFFFFF, 0.9, 30);
                    for (Vec3 v : s.hits()) {
                        s.ribbon(Show.arch(v, orb, 2), 0.2, 30, 0xFF5060, 0x800818).growTicks = 8;
                        s.later(8, () -> s.comet(orb, s.on(s.feet.add(s.side.scale(3.2))).add(0, 1, 0), 8, 0.35, 0xFFFFFF, 0x7CFF8A));
                        s.ribbon(List.of(orb, v), 0.35, 40, 0xB070FF, 0x300860);
                    }
                    s.beat("ally", s.feet.add(s.side.scale(3.2)).add(0, 1, 0), 3, 0);
                    s.beat("enemy", at, 3, 0);
                })
                .echo((s, at) -> {
                    Vec3 g = s.on(s.feet);
                    s.wave(g.add(s.side.scale(3.2)), 7, 0xFFF0B0, 12, 0);
                    s.wave(g.add(s.side.scale(-3.2)), 7, 0x8040C0, 12, 0);
                    Sky.veil(s, s.feet, 0x0C0014, 0.4, false, 40);
                }));

        // Kneel: plates orbit as a crown, a colonnade of stone along the fault, pressure on the victims, a gear ceiling
        pieces.put("titans_court", Piece.of("earth").signature(EDGE_CRACKS)
                .cast(s -> {
                    for (int i = 0; i < 6; i++) {
                        s.ribbon(Show.spiral(s.feet, 2.2, 2.2, 2.8, 3, 0.35, i * 1.05), 0.55, 90, 0xFFE0B0, 0x8A6A40).additive = false;
                    }
                    if (s.sky) {
                        var ceiling = s.plane(s.feet.add(s.aim.scale(10)).add(0, 30, 0), new Vec3(0, -1, 0), 16, VfxTextures.SKY_GEAR, 0xC8A060, 8, 100, 20);
                        ceiling.spin = 0.4f;
                        for (int i = 1; i <= 8; i++) {
                            int k = i;
                            s.later(20 + i, () -> ceiling.centre = s.feet.add(s.aim.scale(10)).add(0, 30 - k * 2.75, 0));
                        }
                    }
                })
                .impact((s, at) -> {
                    for (int i = 1; i <= 9; i++) {
                        Vec3 mid = s.feet.add(s.aim.scale(i * 2.2));
                        s.later(i, () -> {
                            Vec3 a = s.on(mid.add(s.side.scale(2.5))), b = s.on(mid.add(s.side.scale(-2.5)));
                            for (Vec3 foot : List.of(a, b)) s.spike(foot, Vec3.ZERO, foot.add(0, 5, 0), 1.6, 70, 0xC8A878, 0x4A3A28);
                            s.bolt(a.add(0, 5, 0), b.add(0, 5, 0), 0.5, 0xB8B4FF);
                        });
                    }
                    for (Vec3 v : s.hits()) {
                        for (int i = 0; i < 4; i++) {
                            Vec3 n = new Vec3(Math.cos(i * 1.57) * 0.6, 0, Math.sin(i * 1.57) * 0.6);
                            s.ribbon(List.of(v.add(n).add(0, 3, 0), v.add(n)), 0.12, 16, 0xFFFFFF, 0xC89A5A);
                        }
                        s.wave(s.on(v), 2.5, 0xC89A5A, 10, 4);
                    }
                    s.stain(s.on(at), 6, VfxTextures.CRACK_WEB, 0xFFFFFF, 10);
                })
                .echo((s, at) -> Family.spires(s, s.on(at), 4, 12, 4)));
    }
}
