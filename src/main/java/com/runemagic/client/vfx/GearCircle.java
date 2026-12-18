package com.runemagic.client.vfx;

import net.minecraft.world.phys.Vec3;

/**
 * The gear circle kit (docs/VFX-PASS2.md section 2): set the fields, then {@link #spawn}. Layers by tier: 0 toothed
 * ring and sigil; 1 adds the inner gear and planet cogs; 2 and up add the rune band and tick ring.
 */
public final class GearCircle {

    public final Vec3 centre, normal;
    public final float radius;
    public int tier;
    public boolean brass = true;
    public boolean additive;
    /** The element's colour and its sigil frame (fire, frost, storm, earth, life, void), or -1 for no sigil. */
    public int rgb = 0xFFC247, element = -1;
    public float degPerTick = 4;
    public int planets;
    public int popTicks = 4, holdTicks = 10, fadeTicks = 6;
    public float alpha = 1;
    public boolean spectacle;

    public GearCircle(Vec3 centre, Vec3 normal, float radius) {
        this.centre = centre;
        this.normal = normal.normalize();
        this.radius = radius;
    }

    public void spawn(FxContext ctx) {
        Vec3 u = normal.cross(Math.abs(normal.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 v = u.cross(normal).normalize();
        layer(ctx, u, v, centre, radius, brass ? VfxTextures.GLYPH_BRASS : VfxTextures.GLYPH_ANDESITE, 0xFFFFFF, degPerTick);
        if (element >= 0) {
            VfxDecal sigil = decal(u, v, centre.add(normal.scale(0.01)), radius * 0.3f, VfxTextures.ELEMENT_SIGIL, rgb, 0);
            sigil.frame = element;
            ctx.add(sigil, false);
        }
        if (tier >= 1) {
            layer(ctx, u, v, centre.add(normal.scale(0.015)), radius * 0.52f, VfxTextures.GLYPH_INNER, 0xFFFFFF, -degPerTick * 2);
            for (int i = 0; i < planets; i++) {
                double a = Math.PI * 2 * i / planets;
                Vec3 at = centre.add(u.scale(Math.cos(a) * radius * 1.15)).add(v.scale(Math.sin(a) * radius * 1.15));
                layer(ctx, u, v, at, radius * 0.18f, VfxTextures.PLANET_COG, 0xFFFFFF, -degPerTick * 4);
            }
        }
        if (tier >= 2) {
            layer(ctx, u, v, centre.add(normal.scale(0.005)), radius * 0.82f, VfxTextures.CIRCLE_RUNEBAND, 0xFFFFFF, degPerTick * 0.5f);
            layer(ctx, u, v, centre.add(normal.scale(0.02)), radius * 0.68f, VfxTextures.CIRCLE_TICKS, rgb, -degPerTick);
        }
    }

    private void layer(FxContext ctx, Vec3 u, Vec3 v, Vec3 at, float half, VfxSprite sprite, int tint, float spin) {
        ctx.add(decal(u, v, at, half, sprite, tint, spin), false);
    }

    private VfxDecal decal(Vec3 u, Vec3 v, Vec3 at, float half, VfxSprite sprite, int tint, float spin) {
        VfxDecal d = new VfxDecal(at, u, v, half, sprite, tint);
        d.spin = spin;
        d.popTicks = popTicks;
        d.holdTicks = holdTicks;
        d.fadeTicks = fadeTicks;
        d.alpha = alpha;
        d.additive = additive;
        d.spectacle = spectacle;
        return d;
    }
}
