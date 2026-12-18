package com.runemagic.client.vfx;

import com.runemagic.vfx.FxImpact;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * What an element does to one victim (docs/VFX.md section 5), and the lasting tells that follow the entity for as
 * long as the server says: burning licks, the root crust, the silence cog, shield plates, slow snow, reaction marks.
 * Durations come from the values the server really applied ({@link FxImpact.Hit#applied}); a cancelled root draws
 * nothing.
 */
final class HitFx {

    /** Longest tell, ticks (a 30 s silence or a long shield). */
    private static final int MAX_TELL = 20 * 60;

    private HitFx() {
    }

    static Entity entity(int id) {
        var level = Minecraft.getInstance().level;
        return level == null ? null : level.getEntity(id);
    }

    static Vec3 body(Entity e) {
        return e.position().add(0, e.getBbHeight() / 2, 0);
    }

    private static void vanilla(ParticleOptions p, Vec3 at, double vx, double vy, double vz) {
        var level = Minecraft.getInstance().level;
        if (level != null) level.addParticle(p, at.x, at.y, at.z, vx, vy, vz);
    }

    /**
     * Plays one element on one victim, {@code delay} ticks from now (a Point's flight).
     *
     * @param casterTip where drains and pulls lead (the caster's wand), may be null
     */
    static void play(FxContext ctx, ShapeFx.Layer layer, FxImpact.Hit hit, int casterId, Vec3 casterTip, int delay) {
        VfxEmitter.later(delay, () -> apply(ctx, layer, hit, casterId, casterTip));
    }

    private static void apply(FxContext ctx, ShapeFx.Layer layer, FxImpact.Hit hit, int casterId, Vec3 casterTip) {
        Entity e = entity(hit.entity());
        Vec3 at = e != null ? body(e) : hit.pos();
        float w = e != null ? e.getBbWidth() : 0.6f, h = e != null ? e.getBbHeight() : 1.8f;
        String el = layer.element() == null ? "" : layer.element().id();
        el = el.substring(el.indexOf(':') + 1);
        boolean cw = layer.cw();
        FxLook look = layer.look();
        double beauty = ctx.beauty;
        boolean deco = beauty > 0; // decoration (vanilla particles too); at 0 only the tells show
        if (layer.primary()) {
            impactCore(ctx, look, el, cw, at);
            PhaseFx.style(layer).impact(PhaseFx.spell(ctx, layer), at);
        }
        switch (el) {
            case "fire" -> {
                if (cw) {
                    burstOn(ctx, layer, at, w, h);
                    int burn = (int) hit.applied("burn_ticks");
                    if (burn > 0 && e != null) follow(hit.entity(), Math.min(burn, MAX_TELL), (ent, age) -> {
                        if (age % 4 == 0) {
                            for (int i = 0; i < 2; i++) {
                                Vec3 p = onHitbox(ent, ctx);
                                VfxParticle f = ctx.particle(p, VfxTextures.FLAME_LICK, FxLook.FIRE, true, 0.22f, ctx.life(10));
                                f.vy = 0.04;
                                f.flicker = true;
                                ctx.add(f, true);
                            }
                        }
                    });
                } else {
                    // drains heat: embers pulled out of the target into the caster's wand, cooling on the way
                    int n = (int) (10 * beauty * FxMath.stackCount(layer.stack()));
                    for (int i = 0; i < n; i++) homing(ctx, look, onBox(at, w, h, ctx), casterTip, 0.1f, 14 + ctx.geo.nextInt(6));
                    for (int i = 0; i < (int) (6 * beauty); i++) vanilla(ParticleTypes.WHITE_ASH, onBox(at, w, h, ctx), 0, -0.02, 0);
                    slowHalo(ctx, hit, 0xB8B8B8);
                }
            }
            case "frost" -> {
                if (cw) {
                    // shards shatter into 3 to 5 motes
                    int shards = (int) Math.max(2, 4 * beauty * FxMath.stackCount(layer.stack()));
                    for (int i = 0; i < shards; i++) {
                        Vec3 d = randomDir(ctx);
                        VfxParticle s = ctx.particle(at.add(d.scale(0.3)), VfxTextures.ICE_SHARD, FxLook.FROST, false, 0.16f, ctx.life(8));
                        s.frame = ctx.geo.nextInt(4);
                        FxContext.velocity(s, d.scale(0.12));
                        s.gravity = -0.03;
                        s.drag = 0.9;
                        ctx.add(s, false);
                        for (int k = 0; k < 3 + ctx.geo.nextInt(3); k++) {
                            VfxParticle m = ctx.spark(look, at.add(d.scale(0.4)), randomDir(ctx).scale(0.05), ctx.life(20), 0.06f);
                            m.gravity = -0.004;
                        }
                    }
                    int slow = (int) hit.applied("slow_ticks");
                    if (slow > 0 && e != null) follow(hit.entity(), Math.min(slow, MAX_TELL), (ent, age) -> {
                        if (age % 6 == 0) vanilla(ParticleTypes.SNOWFLAKE, ent.position().add(0, 0.1, 0), 0, 0.01, 0);
                    });
                } else {
                    int root = (int) hit.applied("root_ticks");
                    if (root > 0) rootCrust(ctx, hit.entity(), e != null ? e.position() : hit.pos().subtract(0, h / 2, 0), w, Math.min(root, MAX_TELL), false);
                }
            }
            case "storm" -> {
                ctx.flash(at, 1.2f, 0xEAF2FF, 0.6f, 2);
                if (cw) {
                    ctx.ring(at, null, 1.5f, false, 0x9CC0FF, true, 5, 0.7f);
                    if (deco) {
                        vanilla(ctx.scale == 2 ? ParticleTypes.GUST : ParticleTypes.SMALL_GUST, at, 0, 0, 0);
                        vanilla(ParticleTypes.ELECTRIC_SPARK, at, 0, 0.1, 0);
                    }
                } else if (casterTip != null) {
                    // arcs strike from the victim to the caster's aim, sparks converge
                    ctx.arc(at, casterTip, layer.element().rpm(), look.coreRamp(), 0.8f, 4);
                    for (int i = 0; i < (int) (8 * beauty); i++) homing(ctx, look, onBox(at, w, h, ctx).add(randomDir(ctx).scale(1.2)), at, 0.07f, 8);
                }
            }
            case "earth" -> {
                if (cw) {
                    Vec3 feet = e != null ? e.position() : at.subtract(0, h / 2, 0);
                    Vec3 g = FxContext.ground(feet.add(0, 0.2, 0), 2);
                    ctx.ring(g != null ? g : feet, null, 1.4f, false, 0x8E7A5E, false, 6, 0.8f);
                    if (deco) vanilla(ParticleTypes.DUST_PLUME, feet.add(0, 0.1, 0), 0, 0.05, 0);
                    BlockState under = blockUnder(feet);
                    int n = deco ? (int) Math.max(3, 12 * beauty * FxMath.stackCount(layer.stack())) : 0;
                    for (int i = 0; i < n; i++) {
                        Vec3 v = new Vec3(ctx.geo.nextDouble() - 0.5, 0.6 + ctx.geo.nextDouble() * 0.5, ctx.geo.nextDouble() - 0.5).scale(0.25);
                        if (under != null && i % 2 == 0) vanilla(new BlockParticleOption(ParticleTypes.BLOCK, under), feet.add(0, 0.1, 0), v.x, v.y, v.z);
                        else ctx.spark(look, feet.add(0, 0.15, 0), v, ctx.life(24), 0.09f);
                    }
                    if (hit.applied("armour_reduction") > 0) {
                        for (int i = 0; i < 3; i++) {
                            VfxParticle c = ctx.particle(onBox(at, w, h, ctx), VfxTextures.ARMOUR_CRACK, FxLook.DUST, false, 0.09f, 20);
                            FxContext.velocity(c, randomDir(ctx).scale(0.05));
                            c.gravity = -0.03;
                            c.emissive = false;
                            ctx.add(c, true);
                        }
                    }
                } else {
                    double shield = hit.applied("shield");
                    int ticks = (int) hit.applied("shield_ticks");
                    if (shield > 0) plates(ctx, hit.entity(), shield, ticks > 0 ? ticks : 200, layer.element().rpm(), 0xD8D0C0);
                    int slow = (int) hit.applied("slow_ticks");
                    if (slow > 0 && e != null) follow(hit.entity(), Math.min(slow, MAX_TELL), (ent, age) -> {
                        if (age % 8 == 0) vanilla(new BlockParticleOption(ParticleTypes.FALLING_DUST, blockOr(ent.position())), ent.position().add(0, 0.1, 0), 0, 0, 0);
                    });
                }
            }
            case "life" -> {
                if (cw) {
                    // motes rise in a gentle helix for 1 s; leaves flutter down; a heart per 4 hp healed, max 3
                    int n = (int) Math.max(4, 14 * beauty * FxMath.stackCount(layer.stack()));
                    double base = e != null ? e.getY() : at.y - h / 2;
                    for (int i = 0; i < n; i++) {
                        double phase = ctx.geo.nextDouble() * Math.PI * 2, r = w * 0.7 + 0.2;
                        VfxParticle m = ctx.particle(at, VfxTextures.LIFE_MOTE, FxLook.HEAL, true, 0.08f, 20);
                        int id = hit.entity();
                        m.mover = q -> {
                            Entity ent = entity(id);
                            Vec3 c = ent != null ? ent.position() : new Vec3(at.x, base, at.z);
                            double a = phase + q.age * 0.3;
                            q.x = c.x + Math.cos(a) * r;
                            q.z = c.z + Math.sin(a) * r;
                            q.y = c.y + q.age / 20.0 * h * 1.1;
                            q.vx = q.vy = q.vz = 0;
                        };
                        ctx.add(m, false);
                    }
                    for (int i = 0; i < (int) Math.max(2, 4 * beauty); i++) {
                        VfxParticle leaf = ctx.particle(onBox(at, w, h, ctx).add(0, h / 2, 0), VfxTextures.LEAF, FxLook.HEAL, false, 0.08f, 30);
                        leaf.vy = -0.02;
                        leaf.rollSpeed = 0.15f;
                        leaf.emissive = false;
                        ctx.add(leaf, false);
                    }
                    int hearts = (int) Math.min(3, Math.floor(hit.applied("heal") / 4));
                    for (int i = 0; i < hearts; i++) {
                        int k = i;
                        VfxEmitter.later(14 + 3 * i, () -> vanilla(ParticleTypes.HEART, at.add(0, h / 2 + 0.3 + 0.2 * k, 0), 0, 0, 0));
                    }
                    ctx.flash(at, 1.0f, 0x9BE36A, 0.25f, 6);
                } else if (casterTip != null) {
                    tether(ctx, hit.entity(), at, casterId, casterTip, FxLook.DRAIN, 12);
                    vanilla(ParticleTypes.DAMAGE_INDICATOR, at, 0, 0.1, 0);
                }
            }
            case "void" -> {
                if (cw) {
                    // the blink: a rift snaps open with a violet flash, holds, and snaps shut with a second one
                    VfxParticle rift = ctx.particle(at, VfxTextures.RIFT, FxLook.VOID_BODY, false, 0.75f, 12);
                    rift.alphaCurve = VfxParticle.AlphaCurve.HARD;
                    rift.emissive = false;
                    ctx.add(rift, true);
                    VfxParticle rim = ctx.particle(at, VfxTextures.RIFT, FxLook.VOID_RIM, true, 0.85f, 12);
                    rim.alpha = 0.8f;
                    ctx.add(rim, true);
                    VfxEmitter.later(11, () -> {
                        ctx.flash(at, 1.6f, 0xB088FF, 0.7f, 3);
                        ctx.ring(at, toCamera(at), 1.1f, true, 0xD4B5FF, true, 3, 0.9f);
                    });
                    ctx.groundGlow(at, 1.2f, 0x6A38A8, 0.35f, 10, false);
                } else {
                    // a 2-arm spiral sucked inward along the pull, the victim trails reverse portal
                    int n = (int) Math.max(6, 16 * beauty);
                    for (int i = 0; i < n; i++) {
                        double arm = (i % 2) * Math.PI, start = 1.6;
                        VfxParticle s = ctx.particle(at, VfxTextures.VOID_SWIRL, FxLook.VOID_BODY, false, 0.18f, 14);
                        s.emissive = false;
                        int k = i;
                        s.mover = q -> {
                            double t = q.age / 14.0, r = start * (1 - FxMath.collapse(t)), a = arm + t * Math.PI * 2 + k * 0.2;
                            q.x = at.x + Math.cos(a) * r;
                            q.z = at.z + Math.sin(a) * r;
                            q.y = at.y + (k % 5 - 2) * 0.15 * (1 - t);
                            q.vx = q.vy = q.vz = 0;
                        };
                        ctx.add(s, false);
                        if (deco && i % 3 == 0) vanilla(ParticleTypes.PORTAL, at.add(randomDir(ctx).scale(1.4)), 0, 0, 0);
                    }
                    if (e != null && deco) follow(hit.entity(), 20, (ent, age) -> {
                        if (age % 2 == 0) vanilla(ParticleTypes.REVERSE_PORTAL, body(ent), 0, 0, 0);
                    });
                }
                int silence = (int) hit.applied("silence_ticks");
                if (silence > 0) silenceCog(hit.entity(), Math.min(silence, MAX_TELL));
            }
            default -> burstOn(ctx, layer, at, w, h);
        }
        int mark = (int) hit.applied("mark_ticks");
        if (mark > 0) markPip(hit.entity(), look.tint(), Math.min(mark, MAX_TELL));
    }

    /** Light and ring colours of each element's impact core: {flash, ring}. */
    private static int[] coreColours(String el, boolean cw) {
        return switch (el) {
            case "fire" -> cw ? new int[]{0xFFD27A, 0xF2661B} : new int[]{0xFFB070, 0x8A8A90};
            case "frost" -> new int[]{0xE6FAFF, 0x8FD3F4};
            case "storm" -> new int[]{0xF4F8FF, 0x9CC0FF};
            case "earth" -> new int[]{0xF1D9A0, 0x8E6B43};
            case "life" -> cw ? new int[]{0xF3FFC8, 0x9BE36A} : new int[]{0xE07A8E, 0x8E1B3A};
            case "void" -> new int[]{0xB088FF, 0xD4B5FF};
            default -> new int[]{0xFFF0C0, 0xE7B957};
        };
    }

    /**
     * What makes a small spell read at gameplay distance: a short light flash and a ring facing the viewer
     * in the element's colours, both tells (never dropped); the element's own body follows (pass 2).
     */
    private static void impactCore(FxContext ctx, FxLook look, String el, boolean cw, Vec3 at) {
        int[] c = coreColours(el, cw);
        float s = 1f + 0.35f * ctx.scale;
        boolean earth = "earth".equals(el);
        ctx.flash(at, 2.6f * s, c[0], earth ? 0.45f : 0.8f, 5);
        ctx.ring(at, toCamera(at), 1.3f * s, !cw, c[1], !earth, 5, 0.9f);
    }

    /** The direction from {@code at} to the viewer, for rings that face the camera. */
    static Vec3 toCamera(Vec3 at) {
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vec3 d = cam.subtract(at);
        return d.lengthSqr() < 1e-4 ? new Vec3(0, 1, 0) : d.normalize();
    }

    // ---- building blocks ----

    interface Follower {
        void tick(Entity e, int age);
    }

    /** Runs {@code f} every tick for {@code ticks} while the entity exists and lives. */
    static void follow(int entityId, int ticks, Follower f) {
        VfxRenderer.add(VfxEmitter.of(age -> {
            Entity e = entity(entityId);
            if (e == null || !e.isAlive()) return false;
            f.tick(e, age);
            return age < ticks;
        }));
    }

    private static void burstOn(FxContext ctx, ShapeFx.Layer layer, Vec3 at, float w, float h) {
        int n = (int) Math.max(3, 10 * ctx.beauty * FxMath.stackCount(layer.stack()) * layer.share());
        for (int i = 0; i < n; i++) {
            Vec3 d = randomDir(ctx);
            if (layer.primary() && i % 2 == 0) ctx.core(layer.look(), onBox(at, w, h, ctx), d.scale(0.04).add(0, 0.03, 0), ctx.life(10), 0.2f, i);
            else ctx.spark(layer.look(), at, d.scale(0.12), ctx.life(16), 0.07f);
        }
    }

    private static Vec3 onBox(Vec3 centre, float w, float h, FxContext ctx) {
        return centre.add((ctx.geo.nextDouble() - 0.5) * w, (ctx.geo.nextDouble() - 0.5) * h, (ctx.geo.nextDouble() - 0.5) * w);
    }

    private static Vec3 onHitbox(Entity e, FxContext ctx) {
        return onBox(body(e), e.getBbWidth(), e.getBbHeight(), ctx);
    }

    private static Vec3 randomDir(FxContext ctx) {
        double z = ctx.geo.nextDouble() * 2 - 1, a = ctx.geo.nextDouble() * Math.PI * 2, s = Math.sqrt(1 - z * z);
        return new Vec3(s * Math.cos(a), z, s * Math.sin(a));
    }

    /** A particle that flies from {@code from} into {@code to} in {@code ticks}, eased in (pulls, drains). */
    static void homing(FxContext ctx, FxLook look, Vec3 from, Vec3 to, float size, int ticks) {
        if (to == null) return;
        VfxParticle p = ctx.particle(from, look.core(), look.coreRamp(), look.coreAdd(), size, ticks);
        p.emissive = look.coreAdd();
        p.mover = q -> {
            double t = FxMath.collapse(q.age / (double) ticks);
            Vec3 now = from.add(to.subtract(from).scale(t));
            q.x = now.x;
            q.y = now.y;
            q.z = now.z;
            q.vx = q.vy = q.vz = 0;
        };
        ctx.add(p, false);
    }

    private static BlockState blockUnder(Vec3 feet) {
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        BlockState s = level.getBlockState(BlockPos.containing(feet.x, feet.y - 0.2, feet.z));
        return s.isAir() ? null : s;
    }

    private static BlockState blockOr(Vec3 feet) {
        BlockState s = blockUnder(feet);
        return s != null ? s : net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
    }

    /** A pale halo at the feet of a slowed victim (Fire CCW). */
    private static void slowHalo(FxContext ctx, FxImpact.Hit hit, int rgb) {
        int slow = (int) hit.applied("slow_ticks");
        if (slow <= 0) return;
        follow(hit.entity(), Math.min(slow, MAX_TELL), (ent, age) -> {
            if (age % 10 == 0) {
                VfxParticle p = ctx.particle(ent.position().add(0, 0.05, 0), VfxTextures.SOFT_DOT, new int[]{rgb}, true, ent.getBbWidth(), 12);
                p.alpha = 0.25f;
                ctx.add(p, true);
            }
        });
    }

    /**
     * Frost CCW root (or Permafrost): a crust decal grows to 1.2 x the hitbox in 4 ticks at the feet, six shards stand
     * around the shins for the root's real duration, then crack. Particles only; no block is ever placed.
     */
    static void rootCrust(FxContext ctx, int entityId, Vec3 feet, float width, int ticks, boolean earthy) {
        Vec3 g = FxContext.ground(feet.add(0, 0.2, 0), 2);
        Vec3 c = g != null ? g : feet.add(0, 0.03, 0);
        VfxDecal crust = VfxDecal.flat(c, Math.max(0.4f, width * 1.2f), VfxTextures.FROST_CRUST, earthy ? 0xD8C8B0 : 0xFFFFFF);
        crust.curve = VfxDecal.Curve.BURST;
        crust.scaleFrom = 0;
        crust.popTicks = 4;
        crust.holdTicks = ticks;
        crust.fadeTicks = 4;
        crust.tell = true;
        VfxRenderer.add(crust);
        VfxParticle[] shards = new VfxParticle[6];
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3 + ctx.geo.nextDouble() * 0.3, r = width * 0.6 + 0.1;
            Vec3 at = c.add(Math.cos(a) * r, 0.2 + 0.1 * ctx.geo.nextDouble(), Math.sin(a) * r);
            VfxParticle s = ctx.particle(at, earthy && i % 2 == 1 ? VfxTextures.PEBBLE : VfxTextures.ICE_SHARD,
                    earthy && i % 2 == 1 ? FxLook.EARTH : new int[]{0xFFFFFF, 0xD8F6FF}, false, 0.22f, ticks + 4);
            s.frame = i % 4;
            s.alphaCurve = VfxParticle.AlphaCurve.HARD;
            s.emissive = false;
            shards[i] = s;
            ctx.add(s, true);
        }
        VfxEmitter.later(ticks, () -> {
            var level = Minecraft.getInstance().level;
            if (level == null || ctx.beauty <= 0) return;
            for (VfxParticle s : shards) {
                for (int k = 0; k < 3; k++) {
                    vanilla(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(earthy ? Items.COBBLESTONE : Items.ICE)),
                            new Vec3(s.x, s.y, s.z), (ctx.deco.nextDouble() - 0.5) * 0.15, 0.1, (ctx.deco.nextDouble() - 0.5) * 0.15);
                }
            }
            VfxParticle steam = ctx.particle(c.add(0, 0.3, 0), VfxTextures.STEAM_PUFF, FxLook.STEAM, false, 0.3f, 20);
            steam.vy = 0.03;
            steam.alpha = 0.5f;
            steam.emissive = false;
            steam.sizeCurve = VfxParticle.SizeCurve.GROW;
            ctx.add(steam, false);
        });
    }

    /**
     * Earth CCW shield: six stone plates orbit the entity at 0.9 blocks at the rune's speed. For players, whose
     * absorption the client knows, one plate drops per sixth of the shield used up.
     */
    static void plates(FxContext ctx, int entityId, double shield, int ticks, double rpm, int edge) {
        double speed = Math.toRadians(FxMath.glyphDegPerSecond(rpm) / 20) * 0.5;
        for (int i = 0; i < 6; i++) {
            int k = i;
            VfxParticle p = ctx.particle(Vec3.ZERO, VfxTextures.STONE_PLATE, new int[]{0xFFFFFF, edge}, false, 0.2f, Math.min(ticks, MAX_TELL));
            p.alphaCurve = VfxParticle.AlphaCurve.HARD;
            p.emissive = false;
            p.mover = q -> {
                Entity e = entity(entityId);
                if (e == null || !e.isAlive()) {
                    q.age = q.life;
                    return;
                }
                if (e instanceof LivingEntity le && e instanceof net.minecraft.world.entity.player.Player) {
                    double left = le.getAbsorptionAmount() / Math.max(1e-3, shield);
                    if (k >= Math.ceil(left * 6 - 1e-6)) {
                        q.age = q.life;
                        var level = Minecraft.getInstance().level;
                        if (level != null) level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK,
                                net.minecraft.world.level.block.Blocks.DEEPSLATE.defaultBlockState()), q.x, q.y, q.z, 0, 0, 0);
                        return;
                    }
                }
                double a = k * Math.PI / 3 + q.age * speed, r = e.getBbWidth() / 2 + 0.9;
                Vec3 c = body(e);
                q.px = q.x;
                q.py = q.y;
                q.pz = q.z;
                q.x = c.x + Math.cos(a) * r;
                q.z = c.z + Math.sin(a) * r;
                q.y = c.y + Math.sin(a * 2) * 0.15;
                q.vx = q.vy = q.vz = 0;
            };
            Entity e = entity(entityId);
            if (e != null) {
                Vec3 c = body(e);
                p.x = p.px = c.x + Math.cos(k * Math.PI / 3) * (e.getBbWidth() / 2 + 0.9);
                p.y = p.py = c.y;
                p.z = p.pz = c.z + Math.sin(k * Math.PI / 3) * (e.getBbWidth() / 2 + 0.9);
            }
            ctx.add(p, true);
        }
    }

    /** Void silence (house tell, never scaled down): a cracked cog over the head turning backwards, slowing to a stop. */
    static void silenceCog(int entityId, int ticks) {
        VfxParticle p = new VfxParticle(0, -1000, 0, ticks);
        p.sprite = VfxTextures.SILENCE_COG;
        p.ramp = new int[]{0xFFFFFF};
        p.size = 0.25f;
        p.frame = 0;
        p.alphaCurve = VfxParticle.AlphaCurve.HARD;
        p.emissive = true;
        p.mover = q -> {
            Entity e = entity(entityId);
            if (e == null || !e.isAlive()) {
                q.age = q.life;
                return;
            }
            double t = q.age / (double) q.life;
            q.x = e.getX();
            q.y = e.getY() + e.getBbHeight() + 0.45;
            q.z = e.getZ();
            q.vx = q.vy = q.vz = 0;
            q.rollSpeed = (float) (0.25 * (1 - t)); // backwards, slowing
            q.frame = Math.min(3, (int) (t * 4));
        };
        p.tell = true;
        VfxRenderer.add(p);
    }

    /** A primed reaction: a small cog pip orbiting the entity once per second, in the element's colour. */
    static void markPip(int entityId, int rgb, int ticks) {
        VfxParticle p = new VfxParticle(0, -1000, 0, ticks);
        p.sprite = VfxTextures.MARK_PIP;
        p.ramp = new int[]{rgb};
        p.size = 0.09f;
        p.additive = true;
        p.alphaCurve = VfxParticle.AlphaCurve.HARD;
        p.mover = q -> {
            Entity e = entity(entityId);
            if (e == null || !e.isAlive()) {
                q.age = q.life;
                return;
            }
            double a = q.age * Math.PI * 2 / 20, r = e.getBbWidth() / 2 + 0.35;
            q.x = e.getX() + Math.cos(a) * r;
            q.y = e.getY() + e.getBbHeight() * 0.75;
            q.z = e.getZ() + Math.sin(a) * r;
            q.vx = q.vy = q.vz = 0;
        };
        p.tell = true;
        VfxRenderer.add(p);
    }

    /** A tether from the victim to the caster with a slight sag; motes travel along it and change colour. */
    static void tether(FxContext ctx, int victimId, Vec3 victimAt, int casterId, Vec3 casterAt, int[] ramp, int ticks) {
        VfxRibbon r = new VfxRibbon(ShapeFx.sag(victimAt, casterAt, 0.2), 0.08f, ticks);
        r.ramp = ramp;
        r.alpha = 0.75f;
        r.additive = false;
        r.growTicks = 4;
        r.onTick = rib -> {
            Entity v = entity(victimId), c = entity(casterId);
            Vec3 a = v != null ? body(v) : victimAt, b = c != null ? c.getEyePosition().add(0, -0.4, 0) : casterAt;
            rib.points = ShapeFx.sag(a, b, 0.2);
        };
        VfxRenderer.add(r);
        int n = (int) Math.max(4, 10 * ctx.beauty);
        for (int i = 0; i < n; i++) {
            int startAge = i * ticks / n;
            VfxEmitter.later(startAge, () -> {
                VfxParticle m = ctx.particle(victimAt, VfxTextures.LIFE_MOTE, ramp, true, 0.08f, 8);
                m.mover = q -> {
                    double t = q.age / 8.0;
                    if (r.points.size() < 2) return;
                    int idx = (int) Math.min(r.points.size() - 2, Math.floor(t * (r.points.size() - 1)));
                    double f = t * (r.points.size() - 1) - idx;
                    Vec3 p = r.points.get(idx).add(r.points.get(idx + 1).subtract(r.points.get(idx)).scale(f));
                    q.x = p.x;
                    q.y = p.y;
                    q.z = p.z;
                    q.vx = q.vy = q.vz = 0;
                };
                ctx.add(m, false);
            });
        }
        // the caster's chest pulses green at arrival
        VfxEmitter.later(ticks - 2, () -> {
            Entity c = entity(casterId);
            if (c != null) ctx.flash(body(c), 0.9f, 0x7BC86A, 0.4f, 5);
        });
    }
}
