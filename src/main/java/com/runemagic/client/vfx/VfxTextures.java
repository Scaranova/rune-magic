package com.runemagic.client.vfx;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * Sprites: the pixel sheet (textures/vfx, docs/VFX.md section 13; frames are vertical strips) and two
 * helpers generated at first use: a white texel for vertex-coloured ribbons and a soft dot for the additive glow
 * layers of the house style (C).
 */
public final class VfxTextures {

    private static ResourceLocation vfx(String name) {
        return ResourceLocation.fromNamespaceAndPath("runemagic", "textures/vfx/" + name + ".png");
    }

    private static VfxSprite sheet(String name, int frames) {
        return new VfxSprite(vfx(name), frames, false);
    }

    private static ResourceLocation gen(String name) {
        return ResourceLocation.fromNamespaceAndPath("runemagic", "vfx_generated/" + name);
    }

    public static final VfxSprite FLAME_LICK = sheet("flame_lick", 8);
    public static final VfxSprite EMBER = sheet("ember", 4);
    public static final VfxSprite SMOKE_PUFF = sheet("smoke_puff", 8);
    public static final VfxSprite STEAM_PUFF = sheet("steam_puff", 8);
    public static final VfxSprite ICE_SHARD = sheet("ice_shard", 4);
    public static final VfxSprite FROST_MOTE = sheet("frost_mote", 2);
    public static final VfxSprite FROST_CRUST = sheet("frost_crust", 1);
    public static final VfxSprite SPARK_STREAK = sheet("spark_streak", 1);
    public static final VfxSprite SHOCKWAVE_RING = new VfxSprite(vfx("shockwave_ring"), 1, false);
    public static final VfxSprite GROUND_GLOW = new VfxSprite(vfx("ground_glow"), 1, true);
    public static final VfxSprite PEBBLE = sheet("pebble", 4);
    public static final VfxSprite ARMOUR_CRACK = sheet("armour_crack", 1);
    public static final VfxSprite STONE_PLATE = sheet("stone_plate", 1);
    public static final VfxSprite LIFE_MOTE = sheet("life_mote", 2);
    public static final VfxSprite LEAF = sheet("leaf", 4);
    public static final VfxSprite VOID_SWIRL = sheet("void_swirl", 8);
    public static final VfxSprite RIFT = sheet("rift", 6);
    public static final VfxSprite SILENCE_COG = sheet("silence_cog", 4);
    public static final VfxSprite MARK_PIP = sheet("mark_pip", 1);
    public static final VfxSprite SEALED_ICON = sheet("sealed_icon", 1);
    public static final VfxSprite TRAP_GLYPH = sheet("trap_glyph", 1);
    public static final VfxSprite BEAM_CORE = sheet("beam_core", 1);
    public static final VfxSprite BEAM_GLOW = sheet("beam_glow", 1);
    public static final VfxSprite BEAM_TEETH = sheet("beam_teeth", 1);
    public static final VfxSprite GLYPH_BRASS = sheet("glyph_ring_brass", 1);
    public static final VfxSprite GLYPH_ANDESITE = sheet("glyph_ring_andesite", 1);
    public static final VfxSprite GLYPH_INNER = sheet("glyph_ring_inner", 1);
    public static final VfxSprite GROUND_CIRCLE = sheet("ground_circle", 1);

    // pass 2; 8x32: clock_hand, speed_line; 16x64 tiles: the ribbons, walls and seams
    public static final VfxSprite CIRCLE_RUNEBAND = sheet("circle_runeband", 1);
    public static final VfxSprite CIRCLE_TICKS = sheet("circle_ticks", 1);
    public static final VfxSprite CIRCLE_SEGMENT = sheet("circle_segment", 1);
    public static final VfxSprite PLANET_COG = sheet("planet_cog", 1);
    public static final VfxSprite ELEMENT_SIGIL = sheet("element_sigil", 6);
    public static final VfxSprite CLOCK_HAND = sheet("clock_hand", 1);
    public static final VfxSprite RETICLE = sheet("reticle", 1);
    public static final VfxSprite SKY_GEAR = sheet("sky_gear", 1);
    public static final VfxSprite FIRE_CORE = sheet("fire_core", 6);
    public static final VfxSprite HEAT_RIBBON = sheet("heat_ribbon", 1);
    public static final VfxSprite FLAME_WALL = sheet("flame_wall", 1);
    public static final VfxSprite SCORCH = sheet("scorch", 1);
    public static final VfxSprite SMOKE_CAP = sheet("smoke_cap", 4);
    public static final VfxSprite ICE_CRYSTAL = sheet("ice_crystal", 6);
    public static final VfxSprite FROST_FERN = sheet("frost_fern", 1);
    public static final VfxSprite FROST_SHEET = sheet("frost_sheet", 1);
    public static final VfxSprite FLAKE = sheet("flake", 2);
    public static final VfxSprite PLASMA_BALL = sheet("plasma_ball", 4);
    public static final VfxSprite LICHTENBERG = sheet("lichtenberg", 1);
    public static final VfxSprite ROCK_SLAB = sheet("rock_slab", 4);
    public static final VfxSprite ROCK_SPIKE = sheet("rock_spike", 4);
    public static final VfxSprite CRACK_WEB = sheet("crack_web", 1);
    public static final VfxSprite DUST_CURTAIN = sheet("dust_curtain", 1);
    public static final VfxSprite BASALT_SEGMENT = sheet("basalt_segment", 1);
    public static final VfxSprite PETAL = sheet("petal", 4);
    public static final VfxSprite BLOOM = sheet("bloom", 5);
    public static final VfxSprite VINE = sheet("vine", 1);
    public static final VfxSprite FIREFLY = sheet("firefly", 2);
    public static final VfxSprite VOID_SHARD = sheet("void_shard", 4);
    public static final VfxSprite VOID_STAIN = sheet("void_stain", 1);
    public static final VfxSprite RIFT_SEAM = sheet("rift_seam", 1);
    public static final VfxSprite GLINT = sheet("glint", 4);
    public static final VfxSprite SPEED_LINE = sheet("speed_line", 1);
    public static final VfxSprite AFTER_IMAGE = sheet("after_image", 1);
    public static final VfxSprite DOME_PANEL = sheet("dome_panel", 1);
    public static final VfxSprite CLOUD_RING = sheet("cloud_ring", 1);
    public static final VfxSprite SUN_DISC = sheet("sun_disc", 1);
    public static final VfxSprite MOON_DISC = sheet("moon_disc", 1);
    public static final VfxSprite AURORA = sheet("aurora", 1);
    public static final VfxSprite GOD_RAY = sheet("god_ray", 1);
    public static final VfxSprite HONEYCOMB = sheet("honeycomb", 1);
    public static final VfxSprite STAINED_GLASS = sheet("stained_glass", 1);
    public static final VfxSprite FROST_RIM = sheet("frost_rim", 1);

    /** Generated: one white texel stretched over ribbons, tinted by vertex colour. */
    public static final VfxSprite WHITE = new VfxSprite(gen("white"), 1, false);
    /** Generated: a soft radial dot for additive glows and halos. */
    public static final VfxSprite SOFT_DOT = new VfxSprite(gen("soft_dot"), 1, true);

    private static boolean made;

    private VfxTextures() {
    }

    /** Builds the generated textures once; render thread only. */
    static void ensure() {
        if (made) return;
        made = true;
        NativeImage white = new NativeImage(1, 1, false);
        white.setPixelRGBA(0, 0, 0xFFFFFFFF);
        put(WHITE, white);
        put(SOFT_DOT, softDot(64));
    }

    private static void put(VfxSprite sprite, NativeImage image) {
        DynamicTexture t = new DynamicTexture(image);
        t.setFilter(sprite.blur(), false);
        Minecraft.getInstance().getTextureManager().register(sprite.texture(), t);
    }

    private static NativeImage softDot(int n) {
        NativeImage img = new NativeImage(n, n, false);
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                double dx = (x + 0.5) / n * 2 - 1, dy = (y + 0.5) / n * 2 - 1;
                double r = Math.min(1, Math.sqrt(dx * dx + dy * dy));
                int a = (int) Math.round(Math.pow(1 - r, 2.2) * 255);
                img.setPixelRGBA(x, y, (a << 24) | 0xFFFFFF); // ABGR, white
            }
        }
        return img;
    }
}
