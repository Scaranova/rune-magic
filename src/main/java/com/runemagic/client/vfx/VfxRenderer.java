package com.runemagic.client.vfx;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.runemagic.client.ClientConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The one renderer for all spell visuals: camera-facing particles and world-fixed decals, drawn as quads after
 * vanilla particles with the particle shader. Plain alpha layers first (sorted far to near), additive layers last.
 */
public final class VfxRenderer {

    private static final List<VfxEmitter> emitters = new ArrayList<>();
    /** Emitters added while the emitters tick (an emitter starting another); joined after the tick. */
    private static final List<VfxEmitter> pending = new ArrayList<>();
    private static boolean ticking;
    /** Decoration: capped and evicted. Tells live in their own lists, never capped or evicted (VFX.md section 7). */
    private static final List<VfxParticle> particles = new ArrayList<>(), tellParticles = new ArrayList<>();
    private static final List<VfxDecal> decals = new ArrayList<>(), tellDecals = new ArrayList<>();
    private static final List<VfxRibbon> ribbons = new ArrayList<>();
    private static final List<VfxMesh> meshes = new ArrayList<>();
    /** The spectacle tier's sky gears, wide rings and cracks: their own capped pools, so they never evict
     * a spell's own decoration or its tells. */
    private static final List<VfxDecal> spectacleDecals = new ArrayList<>();
    private static final List<VfxRibbon> spectacleRibbons = new ArrayList<>();
    /** Drawn afresh every frame by their owner, so they follow a moving player without a step. */
    private static final List<FrameSource> sources = new ArrayList<>();
    private static final List<VfxDecal> frameDecals = new ArrayList<>();
    private static final List<VfxRibbon> frameRibbons = new ArrayList<>();
    private static final List<VfxSculpt> sculpts = new ArrayList<>();
    private static final List<VfxMesh> frameMeshes = new ArrayList<>();
    private static final int MAX_DECALS = 64, MAX_RIBBONS = 128, MAX_MESHES = 16, MAX_SCULPTS = 8;
    static final int MAX_SPECTACLE_DECALS = 96, MAX_SPECTACLE_RIBBONS = 192;

    /** Debug (screenshots): stop all spell visuals when an emitter reaches this age; -1 = never. */
    private static int freezeAt = -1;
    private static boolean frozen;
    /** This frame: additive layers drawn as plain translucent (shader packs, or the config). */
    private static boolean fallback;
    private static long gameTicks;

    /** Draws itself each frame through {@link #draw}; {@code partial} is the frame's part of a tick, in real time. */
    interface FrameSource {
        void frame(float partial, boolean frozen);
    }

    private VfxRenderer() {
    }

    static void register(FrameSource source) {
        sources.add(source);
    }

    /** For this frame only; inside {@link FrameSource#frame}. */
    static void draw(VfxDecal d) {
        d.tell = true;
        d.popTicks = 0;
        frameDecals.add(d);
    }

    static void draw(VfxRibbon r) {
        r.tell = true;
        r.growTicks = r.fadeTicks = 0;
        frameRibbons.add(r);
    }

    static void draw(VfxMesh m) {
        m.tell = true;
        frameMeshes.add(m);
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick());
        NeoForge.EVENT_BUS.addListener(VfxRenderer::render);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> clear());
    }

    public static void clear() {
        emitters.clear();
        pending.clear();
        particles.clear();
        tellParticles.clear();
        decals.clear();
        tellDecals.clear();
        spectacleDecals.clear();
        spectacleRibbons.clear();
        FxClient.clearTraps();
        Charges.clear();
        ribbons.clear();
        meshes.clear();
        sculpts.clear();
        VfxClock.reset();
        frozen = false;
    }

    /** Debug: freeze the spell visuals when an emitter turns {@code age} ticks old (-1 = run freely), and resume. */
    public static void freezeAt(int age) {
        freezeAt = age;
        frozen = false;
    }

    public static boolean isFrozen() {
        return frozen;
    }

    public static int liveParticles() {
        return particles.size() + tellParticles.size();
    }

    public static void add(VfxEmitter e) {
        (ticking ? pending : emitters).add(e);
    }

    /** Adds a particle: a tell always, decoration unless the global cap is reached. */
    public static boolean add(VfxParticle p) {
        if (p.tell) return tellParticles.add(p);
        if (particles.size() >= ClientConfig.PARTICLE_CAP.get()) return false;
        particles.add(p);
        return true;
    }

    public static void add(VfxDecal d) {
        if (d.tell) {
            tellDecals.add(d);
            return;
        }
        if (d.trace != null) {
            // Refresh a repeated hit at the same spot instead of darkening it on every pulse.
            var group = d.spectacle ? spectacleDecals : decals;
            group.removeIf(old -> old.trace != null && old.trace.samePattern(d.trace) && old.rgb == d.rgb
                    && Math.abs(old.halfSize - d.halfSize) < 0.125 && old.centre.distanceToSqr(d.centre) < 0.04);
        }
        if (d.spectacle) {
            if (spectacleDecals.size() >= MAX_SPECTACLE_DECALS) spectacleDecals.remove(0);
            // the cracks stay on top of the seals and stains a set piece lays over them
            int at = spectacleDecals.size();
            while (d.trace == null && at > 0 && spectacleDecals.get(at - 1).trace != null) at--;
            spectacleDecals.add(at, d);
            return;
        }
        if (decals.size() >= MAX_DECALS) decals.remove(0);
        decals.add(d);
    }

    public static void add(VfxRibbon r) {
        if (r.spectacle) {
            if (spectacleRibbons.size() >= MAX_SPECTACLE_RIBBONS) spectacleRibbons.remove(0);
            spectacleRibbons.add(r);
            return;
        }
        if (ribbons.size() >= MAX_RIBBONS) ribbons.remove(0);
        ribbons.add(r);
    }

    /** Optional details can fall back to ribbons instead of displacing another spell's model. */
    public static boolean hasSculptRoom() {
        return sculpts.size() < MAX_SCULPTS;
    }

    public static void add(VfxSculpt s) {
        if (sculpts.size() >= MAX_SCULPTS) sculpts.remove(0);
        sculpts.add(s);
    }

    /** Optional geometry should leave the existing meshes in place. */
    public static boolean hasMeshRoom() {
        return meshes.size() < MAX_MESHES;
    }

    public static void add(VfxMesh m) {
        if (meshes.size() >= MAX_MESHES) meshes.remove(0);
        meshes.add(m);
    }

    /** Whether the particle cap leaves room for {@code n} more. */
    static int room() {
        return Math.max(0, ClientConfig.PARTICLE_CAP.get() - particles.size());
    }

    static long gameTicks() {
        return gameTicks;
    }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clear();
            return;
        }
        if (mc.isPaused() || frozen) return;
        for (VfxEmitter e : emitters) {
            if (e.age == freezeAt) {
                frozen = true;
                return;
            }
        }
        gameTicks++;
        boolean step = VfxClock.tick();
        ticking = true;
        try {
            for (Iterator<VfxEmitter> it = emitters.iterator(); it.hasNext(); ) {
                VfxEmitter e = it.next();
                if ((step || !e.decor) && !e.step(e.age++)) it.remove();
            }
        } finally {
            ticking = false;
            emitters.addAll(pending);
            pending.clear();
        }
        // tells run in real time, decoration on its own clock
        List<VfxParticle> dead = new ArrayList<>();
        tellParticles.removeIf(p -> die(p, dead));
        tellDecals.removeIf(d -> !d.tick());
        if (step) {
            particles.removeIf(p -> die(p, dead));
            decals.removeIf(d -> !d.tick());
            spectacleDecals.removeIf(d -> !d.tick());
        }
        ribbons.removeIf(r -> (step || r.tell) && !r.tick());
        spectacleRibbons.removeIf(r -> (step || r.tell) && !r.tick());
        meshes.removeIf(m -> (step || m.tell) && !m.tick());
        if (step) sculpts.removeIf(s -> !s.tick());
        for (VfxParticle p : dead) p.onDeath.accept(p);
    }

    private static boolean die(VfxParticle p, List<VfxParticle> dead) {
        if (p.tick()) return false;
        if (p.onDeath != null) dead.add(p);
        return true;
    }

    // ---- drawing ----

    private record Batch(VfxSprite sprite, boolean additive) {
    }

    private static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        frameDecals.clear();
        frameRibbons.clear();
        frameMeshes.clear();
        if (Minecraft.getInstance().level != null) {
            float now = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            for (FrameSource s : sources) s.frame(now, frozen);
        }
        if (frameDecals.isEmpty() && frameRibbons.isEmpty() && frameMeshes.isEmpty() && particles.isEmpty() && tellParticles.isEmpty() && decals.isEmpty() && tellDecals.isEmpty() && ribbons.isEmpty()
                && spectacleDecals.isEmpty() && spectacleRibbons.isEmpty() && meshes.isEmpty() && sculpts.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        VfxTextures.ensure();
        float partial = frozen ? 1 : event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();

        float decor = frozen ? 1 : VfxClock.partial(partial);

        fallback = FxClient.translucentOnly();
        Map<Batch, List<VfxParticle>> plain = new LinkedHashMap<>(), added = new LinkedHashMap<>();
        for (VfxParticle p : concat(particles, tellParticles)) {
            boolean add = p.additive && !fallback;
            (add ? added : plain).computeIfAbsent(new Batch(p.sprite, add), k -> new ArrayList<>()).add(p);
        }

        LightTexture light = mc.gameRenderer.lightTexture();
        light.turnOnLightLayer();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.setShader(GameRenderer::getParticleShader);
        try {
            RenderSystem.defaultBlendFunc();
            drawSculpts(mc, cam, decor);
            drawDecals(mc, cam, partial, decor, false);
            for (var e : plain.entrySet()) {
                List<VfxParticle> list = e.getValue();
                list.sort(Comparator.comparingDouble((VfxParticle p) -> -distSq(p, cam)));
                drawParticles(mc, camera, cam, e.getKey().sprite(), list, partial, decor);
            }
            drawMeshes(mc, cam, partial, decor, false);
            drawRibbons(mc, cam, partial, decor, false);
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            drawDecals(mc, cam, partial, decor, true);
            drawMeshes(mc, cam, partial, decor, true);
            drawRibbons(mc, cam, partial, decor, true);
            for (var e : added.entrySet()) drawParticles(mc, camera, cam, e.getKey().sprite(), e.getValue(), partial, decor);
        } finally {
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            light.turnOffLightLayer();
        }
    }

    private static double distSq(VfxParticle p, Vec3 cam) {
        double dx = p.x - cam.x, dy = p.y - cam.y, dz = p.z - cam.z;
        return dx * dx + dy * dy + dz * dz;
    }

    private static void bind(Minecraft mc, VfxSprite sprite) {
        var tex = mc.getTextureManager().getTexture(sprite.texture());
        tex.setFilter(sprite.blur(), false);
        RenderSystem.setShaderTexture(0, sprite.texture());
    }

    private static void drawParticles(Minecraft mc, Camera camera, Vec3 cam, VfxSprite sprite, List<VfxParticle> list,
                                      float real, float decor) {
        bind(mc, sprite);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        Quaternionf q = new Quaternionf();
        Vector3f c = new Vector3f();
        for (VfxParticle p : list) {
            float partial = p.tell ? real : decor;
            float t = p.t(partial);
            float a = p.alphaAt(t, gameTicks);
            if (a <= 0.003f) continue;
            float size = p.sizeAt(t);
            int rgb = p.colourAt(t);
            int frame = p.frameAt(t);
            float v0 = sprite.v0(frame), v1 = sprite.v1(frame);
            float x = (float) (lerp(partial, p.px, p.x) - cam.x);
            float y = (float) (lerp(partial, p.py, p.y) - cam.y);
            float z = (float) (lerp(partial, p.pz, p.z) - cam.z);
            if (p.flash) a *= FxMath.flashGain(x * x + y * y + z * z, size);
            int lightCoords = p.emissive ? LightTexture.FULL_BRIGHT
                    : LevelRenderer.getLightColor(mc.level, BlockPos.containing(p.x, p.y, p.z));
            q.set(camera.rotation());
            float roll = p.pRoll + (p.roll - p.pRoll) * partial;
            if (roll != 0) q.rotateZ(roll);
            int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, bl = rgb & 255;
            // the particle itself, then its after-images behind it, fading
            for (int ghost = 0; ghost <= p.ghosts; ghost++) {
                int al = (int) (Math.min(1, a) * 255 * (ghost == 0 ? 1 : 0.55f * (1 - ghost / (p.ghosts + 1f))));
                float gx = x - (float) p.vx * ghost * 1.5f, gy = y - (float) p.vy * ghost * 1.5f, gz = z - (float) p.vz * ghost * 1.5f;
                double speed = p.stretch > 0 ? Math.sqrt(p.vx * p.vx + p.vy * p.vy + p.vz * p.vz) : 0;
                if (speed > 1e-4) {
                    Vec3 along = new Vec3(p.vx / speed, p.vy / speed, p.vz / speed);
                    Vec3 side = along.cross(new Vec3(gx, gy, gz));
                    if (side.lengthSqr() > 1e-9) {
                        side = side.normalize().scale(size);
                        along = along.scale(size * (1 + p.stretch * speed * 10));
                        Vec3 o = new Vec3(gx, gy, gz);
                        put(b, o.add(side).subtract(along), 1, v1, r, g, bl, al, lightCoords);
                        put(b, o.add(side).add(along), 1, v0, r, g, bl, al, lightCoords);
                        put(b, o.subtract(side).add(along), 0, v0, r, g, bl, al, lightCoords);
                        put(b, o.subtract(side).subtract(along), 0, v1, r, g, bl, al, lightCoords);
                        continue;
                    }
                }
                float h = p.aspect;
                vertex(b, q, c, 1, -h, gx, gy, gz, size, 1, v1, r, g, bl, al, lightCoords);
                vertex(b, q, c, 1, h, gx, gy, gz, size, 1, v0, r, g, bl, al, lightCoords);
                vertex(b, q, c, -1, h, gx, gy, gz, size, 0, v0, r, g, bl, al, lightCoords);
                vertex(b, q, c, -1, -h, gx, gy, gz, size, 0, v1, r, g, bl, al, lightCoords);
            }
        }
        upload(b);
    }

    private static void vertex(BufferBuilder b, Quaternionf q, Vector3f c, float cx, float cy, float x, float y, float z,
                               float size, float u, float v, int r, int g, int bl, int a, int light) {
        c.set(cx, cy, 0).rotate(q).mul(size).add(x, y, z);
        b.addVertex(c.x, c.y, c.z).setUv(u, v).setColor(r, g, bl, a).setLight(light);
    }

    private static void put(BufferBuilder b, Vec3 p, float u, float v, int r, int g, int bl, int a, int light) {
        b.addVertex((float) p.x, (float) p.y, (float) p.z).setUv(u, v).setColor(r, g, bl, a).setLight(light);
    }

    private static void drawDecals(Minecraft mc, Vec3 cam, float real, float decor, boolean additive) {
        for (VfxDecal d : concat(decals, tellDecals, spectacleDecals, frameDecals)) {
            if ((d.additive && !fallback) != additive) continue;
            float time = d.age + (d.tell ? real : decor);
            float a = d.alphaAt(time);
            if (a <= 0.003f) continue;
            bind(mc, d.trace == null ? d.sprite : VfxTextures.WHITE);
            BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
            int frame = d.frameAt();
            float v0 = d.sprite.v0(frame), v1 = d.sprite.v1(frame);
            int r = (d.rgb >> 16) & 255, g = (d.rgb >> 8) & 255, bl = d.rgb & 255, al = (int) (Math.min(1, a) * 255);
            if (d.trace != null) {
                drawTrace(b, cam, d, time, a);
                upload(b);
                continue;
            }
            if (d.tiles != null) {
                drawTiles(b, cam, d, time, v0, v1, r, g, bl, a);
                upload(b);
                continue;
            }
            float partial = d.tell ? real : decor;
            double ang = Math.toRadians(d.pAngle + (d.angle - d.pAngle) * partial);
            double cos = Math.cos(ang), sin = Math.sin(ang);
            double h = d.halfSize * d.scaleAt(time);
            Vec3 ru = d.u.scale(cos).add(d.v.scale(sin)).scale(h);
            Vec3 rv = d.v.scale(cos).subtract(d.u.scale(sin)).scale(h * d.aspect);
            Vec3 o = d.centre.subtract(cam);
            corner(b, o.subtract(ru).subtract(rv), 0, v1, r, g, bl, al);
            corner(b, o.add(ru).subtract(rv), 1, v1, r, g, bl, al);
            corner(b, o.add(ru).add(rv), 1, v0, r, g, bl, al);
            corner(b, o.subtract(ru).add(rv), 0, v0, r, g, bl, al);
            upload(b);
        }
    }

    /** The dark lip outlasts the live vein. Cool the small branches from their ends first. */
    private static void drawTrace(BufferBuilder b, Vec3 cam, VfxDecal d, float time, float alpha) {
        boolean line = d.trace.kind == GroundTrace.Kind.FURROW;
        boolean chip = d.trace.kind == GroundTrace.Kind.CHIP;
        double reach = d.popTicks == 0 ? 1 : FxMath.burst(Math.min(1, time / d.popTicks));
        double t = time / Math.max(1, d.popTicks + d.holdTicks + d.fadeTicks);
        int base = line ? 0x180C22 : 0x321D13;
        for (GroundTrace.Strip p : d.trace.strips) {
            if (reach <= p.start()) continue;
            double f = Math.min(1, (reach - p.start()) / (p.end() - p.start()));
            Vec3 a = new Vec3(p.a().x() - cam.x, p.y() - cam.y, p.a().z() - cam.z);
            Vec3 tip = new Vec3(p.b().x() - cam.x, p.y() - cam.y, p.b().z() - cam.z);
            Vec3 side = new Vec3(p.side().x(), 0, p.side().z());
            Vec3 end = f >= 1 ? tip : a.lerp(tip, f);
            Vec3 left = side.scale(p.startWidth());
            Vec3 right = side.scale(p.startWidth() + f * (p.endWidth() - p.startWidth()));
            double heat = FxMath.clamp01(1.55 - t * 1.7 - (line ? 0.05 : p.start() * 0.35)) * p.heat();
            int lip = SculptGeom.mix(base, d.rgb, chip ? heat : (line ? 0.32 : 0.12) * heat);
            strip(b, a, end, left, right, lip, (int) (alpha * (chip ? 185 : 212)));
            if (!chip && heat > 0.04) {
                double k = (line ? 0.42 : 0.5) * (0.65 + 0.35 * heat);
                int inner = line ? p.heat() > 0.72 ? d.traceAccent : d.rgb : SculptGeom.mix(d.rgb, 0xFFFFFF, 0.4 * heat * (1 - p.start()));
                strip(b, a, end, left.scale(k), right.scale(k), inner, (int) (alpha * (line ? heat : Math.min(1, heat * 1.5)) * 235));
            }
        }
    }

    private static void strip(BufferBuilder b, Vec3 a, Vec3 end, Vec3 left, Vec3 right, int rgb, int alpha) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, bl = rgb & 255;
        corner(b, a.subtract(left), 0, 0, r, g, bl, alpha);
        corner(b, end.subtract(right), 0, 1, r, g, bl, alpha);
        corner(b, end.add(right), 1, 1, r, g, bl, alpha);
        corner(b, a.add(left), 1, 0, r, g, bl, alpha);
    }

    /** A terrain decal: each tile shows its part of the square, which grows with the decal's curve from the middle. */
    private static void drawTiles(BufferBuilder b, Vec3 cam, VfxDecal d, float time, float v0, float v1, int r, int g,
                                  int bl, float a) {
        double h = d.halfSize * d.scaleAt(time);
        if (h < 0.01) return;
        double cx = d.centre.x, cz = d.centre.z;
        float fade = d.fadeAt(time);
        for (double[] t : d.tiles) {
            double x0 = Math.max(t[0], cx - h), x1 = Math.min(t[2], cx + h), z0 = Math.max(t[1], cz - h), z1 = Math.min(t[3], cz + h);
            if (x1 <= x0 || z1 <= z0) continue;
            float k = 1;
            if (d.edgeFade && fade > 0) {
                // the outer tiles go first: each fades over a window that starts sooner the farther out it is
                double far = Math.min(1, Math.hypot((t[0] + t[2]) / 2 - cx, (t[1] + t[3]) / 2 - cz) / d.halfSize);
                k = (float) (1 - FxMath.smooth((fade - (1 - far) * 0.6) / 0.4));
            }
            int al = (int) (Math.min(1, a * k) * 255);
            if (al <= 0) continue;
            float ua = (float) ((x0 - cx + h) / (2 * h)), ub = (float) ((x1 - cx + h) / (2 * h));
            float va = v0 + (v1 - v0) * (float) ((z0 - cz + h) / (2 * h)), vb = v0 + (v1 - v0) * (float) ((z1 - cz + h) / (2 * h));
            double y = t[4] - cam.y, wx0 = x0 - cam.x, wx1 = x1 - cam.x, wz0 = z0 - cam.z, wz1 = z1 - cam.z;
            corner(b, new Vec3(wx0, y, wz1), ua, vb, r, g, bl, al);
            corner(b, new Vec3(wx1, y, wz1), ub, vb, r, g, bl, al);
            corner(b, new Vec3(wx1, y, wz0), ub, va, r, g, bl, al);
            corner(b, new Vec3(wx0, y, wz0), ua, va, r, g, bl, al);
        }
    }

    private static void drawMeshes(Minecraft mc, Vec3 cam, float real, float decor, boolean additive) {
        for (VfxMesh m : concat(meshes, frameMeshes)) {
            if ((m.additive && !fallback) != additive) continue;
            float time = m.age + (m.tell ? real : decor);
            float a = m.alphaAt(time);
            if (a <= 0.003f) continue;
            bind(mc, m.sprite);
            BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
            Vec3 up = m.axis.normalize();
            Vec3 ex = up.cross(Math.abs(up.z) > 0.9 ? new Vec3(0, 1, 0) : new Vec3(0, 0, 1)).normalize();
            Vec3 ez = ex.cross(up).normalize();
            double spin = Math.toRadians(m.spin * time), cos = Math.cos(spin), sin = Math.sin(spin);
            Vec3 x = ex.scale(cos).add(ez.scale(sin)), z = ez.scale(cos).subtract(ex.scale(sin));
            double s = m.scaleAt(time), rad = m.radius * s, high = m.height * s;
            Vec3 o = m.centre.subtract(cam);
            int cr = (m.rgb >> 16) & 255, cg = (m.rgb >> 8) & 255, cb = m.rgb & 255;
            float[] q = m.geom;
            for (int i = 0; i < q.length; i += MeshGeom.STRIDE) {
                Vec3 p = o.add(x.scale(q[i] * rad)).add(up.scale(q[i + 1] * high)).add(z.scale(q[i + 2] * rad));
                Vec3 n = x.scale(q[i + 5]).add(up.scale(q[i + 6])).add(z.scale(q[i + 7]));
                double facing = p.lengthSqr() < 1e-6 ? 1 : Math.abs(n.dot(p.normalize()));
                int al = (int) (Math.min(1, a * (1 - m.rim * facing)) * 255);
                corner(b, p, q[i + 3] * m.uRepeat + m.uScroll * time, q[i + 4] * m.vRepeat + m.vScroll * time, cr, cg, cb, al);
            }
            upload(b);
        }
    }

    /** Solid shapes, drawn first and into the depth buffer, so that they hide their own far side and what is behind. */
    private static void drawSculpts(Minecraft mc, Vec3 cam, float decor) {
        for (VfxSculpt s : sculpts) {
            double time = s.age + decor;
            float alpha = s.alphaAt(time);
            if (alpha <= 0.11f) continue;
            bind(mc, VfxTextures.WHITE);
            RenderSystem.depthMask(true);
            if (alpha < 0.99f) {
                // depth alone first: half seen through, it still shows only its near side
                RenderSystem.colorMask(false, false, false, false);
                sculpt(s, time, 1, cam);
                RenderSystem.colorMask(true, true, true, true);
            }
            sculpt(s, time, alpha, cam);
            RenderSystem.depthMask(false);
        }
    }

    private static void sculpt(VfxSculpt s, double time, float alpha, Vec3 cam) {
        VfxSculpt.Pose pose = s.motion.at(time);
        Vec3 o = pose.at().subtract(cam), y = pose.up(), z = pose.forward(), x = y.cross(z);
        double k = pose.scale();
        float heat = s.heatAt(time);
        int al = (int) (alpha * 255);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        float[] q = s.vertices, rgb = new float[3];
        for (int i = 0; i < q.length; i += SculptGeom.STRIDE) {
            float px = (float) (o.x + k * (x.x * q[i] + y.x * q[i + 1] + z.x * q[i + 2]));
            float py = (float) (o.y + k * (x.y * q[i] + y.y * q[i + 1] + z.y * q[i + 2]));
            float pz = (float) (o.z + k * (x.z * q[i] + y.z * q[i + 1] + z.z * q[i + 2]));
            float nx = (float) (x.x * q[i + 3] + y.x * q[i + 4] + z.x * q[i + 5]);
            float ny = (float) (x.y * q[i + 3] + y.y * q[i + 4] + z.y * q[i + 5]);
            float nz = (float) (x.z * q[i + 3] + y.z * q[i + 4] + z.z * q[i + 5]);
            SculptLight.shade(q, i, nx, ny, nz, px, py, pz, s.underRgb, s.under, s.rimRgb, s.rim, s.hotRgb, heat, rgb);
            b.addVertex(px, py, pz).setUv(0.5f, 0.5f).setColor((int) (rgb[0] * 255), (int) (rgb[1] * 255), (int) (rgb[2] * 255), al)
                    .setLight(LightTexture.FULL_BRIGHT);
        }
        upload(b);
    }

    /** Strips along each ribbon's polyline, with the texture running along it. */
    private static void drawRibbons(Minecraft mc, Vec3 cam, float real, float decor, boolean additive) {
        for (VfxRibbon r : concat(ribbons, spectacleRibbons, frameRibbons)) {
            if ((r.additive && !fallback) != additive || r.points.size() < 2) continue;
            float time = r.age + (r.tell ? real : decor);
            float a = r.alphaAt(time, gameTicks);
            if (a <= 0.003f) continue;
            bind(mc, r.sprite);
            int rgb = r.colourAt(time);
            int cr = (rgb >> 16) & 255, cg = (rgb >> 8) & 255, cb = rgb & 255;
            float grow = r.growTicks > 0 ? (float) FxMath.smooth(time / r.growTicks) : 1;
            BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
            double vAt = -r.vScroll * time;
            // a beam grows from its start: only the first part of the polyline is drawn while it grows
            double total = 0;
            for (int i = 1; i < r.points.size(); i++) total += r.points.get(i).distanceTo(r.points.get(i - 1));
            double drawn = total * grow, done = 0;
            for (int i = 1; i < r.points.size() && done < drawn; i++) {
                Vec3 p0 = shaken(r, i - 1), p1 = shaken(r, i);
                double len = p0.distanceTo(p1);
                if (len < 1e-5) continue;
                if (done + len > drawn) {
                    p1 = p0.add(p1.subtract(p0).scale((drawn - done) / len));
                    len = drawn - done;
                }
                Vec3 mid = p0.add(p1).scale(0.5);
                Vec3 side = switch (r.facing) {
                    case CAMERA -> p1.subtract(p0).cross(mid.subtract(cam));
                    case GROUND -> p1.subtract(p0).cross(new Vec3(0, 1, 0));
                    case VERTICAL -> new Vec3(0, 1, 0);
                };
                if (side.lengthSqr() < 1e-9) continue;
                side = side.normalize().scale(r.width / 2);
                double u0 = done / total, u1 = Math.min(1, (done + len) / total);
                Vec3 s0 = r.widthAt == null ? side : side.scale(r.widthAt.applyAsDouble(u0));
                Vec3 s1 = r.widthAt == null ? side : side.scale(r.widthAt.applyAsDouble(u1));
                int al0 = (int) (Math.min(1, a * lerp((float) u0, r.tailAlpha, r.headAlpha)) * 255);
                int al1 = (int) (Math.min(1, a * lerp((float) u1, r.tailAlpha, r.headAlpha)) * 255);
                double v0 = vAt, v1 = vAt + (r.vPerBlock > 0 ? len * r.vPerBlock : 1);
                vAt = r.vPerBlock > 0 ? v1 : vAt;
                Vec3 a0 = p0.subtract(cam), a1 = p1.subtract(cam);
                corner(b, a0.subtract(s0), 0, (float) v0, cr, cg, cb, al0);
                corner(b, a1.subtract(s1), 0, (float) v1, cr, cg, cb, al1);
                corner(b, a1.add(s1), 1, (float) v1, cr, cg, cb, al1);
                corner(b, a0.add(s0), 1, (float) v0, cr, cg, cb, al0);
                done += len;
            }
            upload(b);
        }
    }

    /** Point {@code i} of a ribbon, with this tick's jitter on the inner points. */
    private static Vec3 shaken(VfxRibbon r, int i) {
        Vec3 p = r.points.get(i);
        if (r.jitter <= 0 || i == 0 || i == r.points.size() - 1) return p;
        int k = (int) gameTicks * 31 + i;
        return p.add((FxMath.hash(r.seed, k) * 2 - 1) * r.jitter, (FxMath.hash(r.seed + 1, k) * 2 - 1) * r.jitter,
                (FxMath.hash(r.seed + 2, k) * 2 - 1) * r.jitter);
    }

    private static void corner(BufferBuilder b, Vec3 p, float u, float v, int r, int g, int bl, int a) {
        b.addVertex((float) p.x, (float) p.y, (float) p.z).setUv(u, v).setColor(r, g, bl, a).setLight(LightTexture.FULL_BRIGHT);
    }

    private static void upload(BufferBuilder b) {
        MeshData mesh = b.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    @SafeVarargs
    private static <T> Iterable<T> concat(List<T>... lists) {
        return () -> java.util.Arrays.stream(lists).flatMap(List::stream).iterator();
    }

    private static double lerp(float t, double a, double b) {
        return a + (b - a) * t;
    }
}
