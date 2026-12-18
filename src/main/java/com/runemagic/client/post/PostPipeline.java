package com.runemagic.client.post;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.AbstractUniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostPass;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;

/**
 * The GL half of the screen filters (docs/VFX-PASS2.md section 9): the mod's own passes over the finished world
 * picture, under the HUD. Built by hand from vanilla's {@link PostPass} instead of a {@code PostChain}, which can set
 * only single floats and never resizes its half-size targets.
 *
 * <p>At most three shader passes a frame: the composite, and either the glow's two half-resolution passes or the copy of
 * the previous picture; plus one buffer copy back to the screen (no shader). Nothing at all runs when
 * {@link PostParams#idle()}. If anything fails to load or draw, it is logged once and the filters stay off until the
 * next resource reload; the game goes on.
 */
public final class PostPipeline {

    private static final Logger LOG = LogUtils.getLogger();

    private static PostPass extract, blur, composite;
    private static RenderTarget before, after, glowA, glowB, previous, out;
    private static int width, height;
    private static boolean failed, captured, previousValid;
    /** Debug (screenshots): frames drawn, and shader passes of the last one. */
    public static int debugFrames, debugPasses;

    private PostPipeline() {
    }

    public static boolean available() {
        return !failed;
    }

    /** Resource reload or shutdown: forget everything, and try again after a failure. */
    public static void reset() {
        if (!RenderSystem.isOnRenderThread()) {
            RenderSystem.recordRenderCall(PostPipeline::reset);
            return;
        }
        close();
        failed = false;
    }

    private static void close() {
        for (PostPass p : new PostPass[]{extract, blur, composite}) if (p != null) p.close();
        for (RenderTarget t : new RenderTarget[]{before, after, glowA, glowB, previous, out}) if (t != null) t.destroyBuffers();
        extract = blur = composite = null;
        before = after = glowA = glowB = previous = out = null;
        width = height = 0;
        captured = previousValid = false;
    }

    private static boolean ready() {
        if (failed) return false;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (composite != null && main.width == width && main.height == height) return true;
        try {
            close();
            width = main.width;
            height = main.height;
            before = target(width, height);
            after = target(width, height);
            previous = target(width, height);
            out = target(width, height);
            glowA = target(Math.max(1, width / 2), Math.max(1, height / 2));
            glowB = target(glowA.width, glowA.height);
            extract = pass("runemagic:post_glow", after, glowA);
            extract.addAuxAsset("BeforeSampler", before::getColorTextureId, width, height);
            blur = pass("runemagic:post_glow", glowA, glowB);
            blur.addAuxAsset("BeforeSampler", before::getColorTextureId, width, height);
            composite = pass("runemagic:post_composite", main, out);
            composite.addAuxAsset("GlowSampler", glowB::getColorTextureId, glowB.width, glowB.height);
            composite.addAuxAsset("PrevSampler", previous::getColorTextureId, width, height);
            main.bindWrite(true);
            return true;
        } catch (Exception e) {
            fail(e);
            return false;
        }
    }

    private static RenderTarget target(int w, int h) {
        RenderTarget t = new TextureTarget(w, h, false, Minecraft.ON_OSX);
        t.setClearColor(0, 0, 0, 0);
        t.setFilterMode(GL11.GL_LINEAR);
        return t;
    }

    private static PostPass pass(String program, RenderTarget in, RenderTarget to) throws java.io.IOException {
        PostPass p = new PostPass(Minecraft.getInstance().getResourceManager(), program, in, to, true);
        // PostPass draws a quad of the output's size: the matrix must match it, half-size targets included
        p.setOrthoMatrix(new Matrix4f().setOrtho(0, to.width, 0, to.height, 0.1f, 1000));
        return p;
    }

    private static void fail(Exception e) {
        if (!failed) LOG.error("Rune Magic: screen filters are off, their shaders could not run", e);
        close();
        failed = true;
        Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
    }

    // ---- spell light: the picture before and after the effects are drawn ----

    /** Right before the mod's effects are drawn ({@code drawn} false) and right after (true). */
    static void capture(boolean drawn) {
        if (drawn ? !captured : !ready()) return;
        copy(Minecraft.getInstance().getMainRenderTarget(), drawn ? after : before);
        captured = true;
    }

    private static void copy(RenderTarget from, RenderTarget to) {
        int bound = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, from.width, from.height, 0, 0, to.width, to.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
    }

    // ---- the frame ----

    /** Draws the filters over the world. Called once a frame, after the world and before the HUD. */
    static void draw(PostParams p) {
        boolean lit = captured;
        captured = false;
        if (p.idle()) {
            previousValid = false;
            return;
        }
        if (!ready()) return;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        try {
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            RenderSystem.resetTextureMatrix();
            debugPasses = 1;
            boolean feedback = p.feedback > 0 && previousValid;
            // the after-image takes the glow's place while it runs
            boolean glow = p.glows() && lit && p.feedback <= 0;
            if (glow) {
                glowPass(extract, p, 1);
                glowPass(blur, p, 0);
                debugPasses += 2;
            }
            for (int i = 0; i < 2; i++) set("Ripple" + i, p.ripples[i]);
            set("Swirl", p.swirl);
            set("Front", p.front);
            set("FrontTint", p.frontTint);
            uniform("FrontPull").set(p.frontPull);
            set("Flare", p.flare);
            set("FlareTint", p.flareTint);
            set("Shatter", p.shatter);
            set("Dots", p.dots);
            set("Scorch", p.scorch);
            uniform("Glitch").set(p.glitch, p.glitchSeed);
            uniform("SwirlDark").set(p.swirlDark);
            uniform("SwirlNegative").set(p.swirlNegative);
            uniform("Shimmer").set(p.shimmer, p.shimmerTime);
            set("Lens", p.lens);
            set("Pop", p.pop);
            set("Grade", p.grade);
            uniform("Ink").set(p.ink);
            set("Frame", p.frame);
            uniform("FrameInvert").set(p.frameInvert);
            uniform("WhiteOut").set(p.whiteOut);
            uniform("Vignette").set(p.vignette);
            uniform("Grain").set(p.grain, p.grainSeed);
            uniform("Glow").set(p.glow[0], p.glow[1], p.glow[2], glow ? p.glow[3] : 0);
            uniform("Feedback").set(feedback ? p.feedback : 0);
            main.setFilterMode(GL11.GL_LINEAR);
            composite.process(0);
            main.setFilterMode(GL11.GL_NEAREST);
            copy(out, main);
            if (p.feedback > 0) copy(out, previous);
            previousValid = p.feedback > 0;
            debugFrames++;
        } catch (Exception e) {
            fail(e);
        }
        main.bindWrite(true);
    }

    private static void glowPass(PostPass pass, PostParams p, int extractLight) {
        var fx = pass.getEffect();
        boolean first = extractLight == 1;
        fx.safeGetUniform("Extract").set((float) extractLight);
        fx.safeGetUniform("Rays").set(p.glowMode == PostParams.GlowMode.RAYS ? 1f : 0f);
        fx.safeGetUniform("Light").set(p.lightX, p.lightY);
        float px = 1f / glowA.width, py = 1f / glowA.height;
        switch (p.glowMode) {
            // round: across, then up and down. Streak: across twice, much wider the second time.
            case STREAK -> fx.safeGetUniform("Dir").set(first ? 1.5f * px : 11f * px, 0f);
            // rays: the second pass fills the gaps the first leaves
            case RAYS -> fx.safeGetUniform("Dir").set(first ? 0.08f : 0.7f, 0f);
            default -> fx.safeGetUniform("Dir").set(first ? 1.8f * px : 0f, first ? 0f : 1.8f * py);
        }
        pass.process(0);
    }

    private static AbstractUniform uniform(String name) {
        return composite.getEffect().safeGetUniform(name);
    }

    private static void set(String name, float[] v) {
        uniform(name).set(v[0], v[1], v[2], v[3]);
    }
}
