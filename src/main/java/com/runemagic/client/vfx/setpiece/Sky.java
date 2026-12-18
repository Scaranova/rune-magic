package com.runemagic.client.vfx.setpiece;

import com.runemagic.client.vfx.VfxDecal;
import com.runemagic.client.vfx.VfxMesh;
import com.runemagic.client.vfx.VfxSprite;
import com.runemagic.client.vfx.VfxTextures;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** What the sky does for a set piece. All of it is withheld from a viewer the caster could harm ({@link Show#sky}). */
final class Sky {

    private static final Vec3 DOWN = new Vec3(0, -1, 0);

    private Sky() {
    }

    /** A dome that darkens (or, with {@code additive}, brightens) the sky round {@code at}. */
    static void veil(Show s, Vec3 at, int rgb, double alpha, boolean additive, int life) {
        if (!s.sky) return;
        VfxMesh m = s.mesh(VfxMesh.Shape.DOME, at.subtract(0, 4, 0), 70, 0, VfxTextures.WHITE, rgb, life);
        m.alpha = (float) alpha;
        m.additive = additive;
        m.rim = 0;
        m.growTicks = 1;
        m.fadeTicks = 24;
    }

    /** The great gear circle overhead. */
    static void circle(Show s, Vec3 at, double radius, double height, int hold) {
        if (!s.sky) return;
        VfxDecal d = s.plane(at.add(0, height, 0), DOWN, radius, VfxTextures.SKY_GEAR, 0xFFFFFF, 14, hold, 30);
        d.spin = s.cw ? 0.5f : -0.5f;
        VfxDecal glow = s.plane(at.add(0, height + 0.2, 0), DOWN, radius * 1.5, VfxTextures.SOFT_DOT, s.tone.rgb(), 14, hold, 30);
        glow.additive = true;
        glow.alpha = 0.4f;
    }

    /** A flat picture high up, leaning to the viewer: a cloud ring, a sun, a moon. */
    static void disc(Show s, Vec3 at, double radius, VfxSprite sprite, int rgb, boolean additive, double alpha, float spin, int hold) {
        if (!s.sky) return;
        var me = Minecraft.getInstance().player;
        Vec3 n = me == null ? DOWN : me.getEyePosition().subtract(at).normalize().add(0, -0.8, 0);
        VfxDecal d = s.plane(at, n, radius, sprite, rgb, 10, hold, 24);
        d.additive = additive;
        d.alpha = (float) alpha;
        d.spin = spin;
    }

    static void clouds(Show s, Vec3 at, double radius, double height, int rgb, int hold) {
        disc(s, at.add(0, height, 0), radius, VfxTextures.CLOUD_RING, rgb, false, 0.9, 0.4f, hold);
    }

    /** Curtains of light rippling over {@code at}. */
    static void aurora(Show s, Vec3 at, int life) {
        if (!s.sky) return;
        for (int i = 0; i < 2; i++) {
            VfxMesh m = s.mesh(VfxMesh.Shape.CYLINDER, at.add(0, 24 + i * 6, 0), 26 + i * 8, 12, VfxTextures.AURORA,
                    i == 0 ? 0x66FFC8 : 0x88A0FF, life);
            m.alpha = 0.35f;
            m.uScroll = i == 0 ? 0.004f : -0.003f;
            m.uRepeat = 6;
            m.rim = 0;
        }
    }

    /** Something drifting down round {@code at}: snow, embers, ash, petals. */
    static void fall(Show s, Vec3 at, VfxSprite sprite, boolean additive, double size, int ticks, int per, double radius, int... ramp) {
        if (!s.sky) return;
        s.fountain(at.add(0, 9, 0), ticks, per, radius, sprite, additive, size, 70, -0.09, ramp);
    }

    static void rays(Show s, Vec3 at, double height, int count, int life) {
        if (!s.sky) return;
        for (int i = 0; i < count; i++) {
            double a = i / (double) count * Math.PI * 2;
            var r = s.ribbon(java.util.List.of(at.add(0, height, 0), at.add(Math.cos(a) * height * 0.45, 0, Math.sin(a) * height * 0.45)),
                    2.4, life, 0xFFF6D8, s.tone.rgb());
            r.alpha = 0.22f;
            r.sprite = VfxTextures.GOD_RAY;
        }
    }
}
