package com.runemagic.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.runemagic.ItemIds;
import com.runemagic.RuneData;
import com.runemagic.TrainingDummyEntity;
import com.runemagic.client.cinematic.CinematicDirector;
import com.runemagic.engine.PieceDef;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.util.Locale;

/** The dummy and, over its head, the report of what hit it: one bar per rune, in the rune's colour. */
final class TrainingDummyRenderer extends LivingEntityRenderer<TrainingDummyEntity, TrainingDummyModel> {

    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "textures/entity/training_dummy.png");
    private static final double SEEN_FROM = 28;
    private static final int WIDTH = 128, ROW = 12, GOLD = 0xFFFFC247, GREY = 0xFFB0A898, WHITE = 0xFFFFFFFF;

    TrainingDummyRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new TrainingDummyModel(ctx.bakeLayer(TrainingDummyModel.LAYER)), 0.4f);
    }

    @Override
    public ResourceLocation getTextureLocation(TrainingDummyEntity e) {
        return TEXTURE;
    }

    /** Its report stands where a name would. */
    @Override
    protected boolean shouldShowName(TrainingDummyEntity e) {
        return false;
    }

    @Override
    protected void scale(TrainingDummyEntity e, PoseStack pose, float partial) {
        pose.scale(0.96f, 0.96f, 0.96f);
    }

    @Override
    public void render(TrainingDummyEntity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        super.render(e, yaw, partial, pose, buffers, light);
        CompoundTag r = e.report();
        if (r.isEmpty() || CinematicDirector.isPlaying()) return;
        double away = Math.sqrt(entityRenderDispatcher.distanceToSqr(e));
        if (away > SEEN_FROM) return;
        ListTag by = r.getList("by", Tag.TAG_COMPOUND);
        boolean lifted = r.getFloat("lift") >= 1.5f;
        int h = 24 + (lifted ? 10 : 0) + by.size() * ROW + 4;
        pose.pushPose();
        pose.translate(0, e.getBbHeight() + (e.isOnFire() ? 1.0 : 0.25), 0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        // it keeps a readable size from further away
        float s = 0.0155f * (float) Math.max(1, Math.min(2.4, away / 5));
        pose.scale(s, -s, s);
        pose.translate(-WIDTH / 2f, -h, 0);
        panel(pose, buffers, h);
        number(e, r, partial, pose, buffers);
        Font f = getFont();
        text(f, Component.translatable("dummy.runemagic.summary", fmt(r.getFloat("total")), fmt(r.getFloat("dps")), r.getInt("hits")), 5, 14, GREY, pose, buffers);
        int y = 25;
        if (lifted) {
            text(f, Component.translatable("dummy.runemagic.lift", fmt(r.getFloat("lift"))), 5, y, 0xFF9FE4FF, pose, buffers);
            y += 10;
        }
        float most = by.isEmpty() ? 1 : by.getCompound(0).getFloat("v"), total = Math.max(0.01f, r.getFloat("total"));
        for (int i = 0; i < by.size(); i++, y += ROW) {
            CompoundTag row = by.getCompound(i);
            String id = row.getString("id");
            float v = row.getFloat("v");
            int rgb = colour(id);
            icon(e, id, y, pose, buffers);
            fill(pose, buffers, 16, y + 9, 16 + (WIDTH - 21) * v / most, y + 10.5f, 0xFF000000 | rgb, 0.04f);
            text(f, name(id), 16, y, 0xFF000000 | rgb, pose, buffers);
            String n = fmt(v) + "  " + Math.round(100 * v / total) + "%";
            text(f, Component.literal(n), WIDTH - 5 - f.width(n), y, WHITE, pose, buffers);
        }
        pose.popPose();
    }

    private void panel(PoseStack pose, MultiBufferSource buffers, int h) {
        fill(pose, buffers, 0, 0, WIDTH, h, 0xB0201B16, 0);
        fill(pose, buffers, 0, 0, WIDTH, 1, 0xFFD8A94F, 0.01f);
        fill(pose, buffers, 0, h - 1, WIDTH, h, 0xFF7A5A28, 0.01f);
        fill(pose, buffers, 0, 0, 1, h, 0xFFD8A94F, 0.01f);
        fill(pose, buffers, WIDTH - 1, 0, WIDTH, h, 0xFF7A5A28, 0.01f);
    }

    /** The last hit, which jumps when it lands. */
    private void number(TrainingDummyEntity e, CompoundTag r, float partial, PoseStack pose, MultiBufferSource buffers) {
        double age = e.level().getGameTime() + partial - r.getLong("at");
        float pop = age < 0 || age > 8 ? 0 : (float) (Math.sin(age / 8 * Math.PI) * 0.45);
        Component c = Component.translatable("dummy.runemagic.last", fmt(r.getFloat("last")));
        Font f = getFont();
        pose.pushPose();
        pose.translate(WIDTH / 2f, 8, 0.1f);
        pose.scale(1 + pop, 1 + pop, 1);
        text(f, c, -f.width(c) / 2f, -4, pop > 0.2 ? WHITE : GOLD, pose, buffers);
        pose.popPose();
    }

    private void icon(TrainingDummyEntity e, String id, int y, PoseStack pose, MultiBufferSource buffers) {
        String path = id.startsWith("!") || id.startsWith("~") ? null : ItemIds.runeItemFor(id);
        if (path == null) {
            fill(pose, buffers, 6, y + 1, 12, y + 7, 0xFF000000 | colour(id), 0.04f);
            return;
        }
        pose.pushPose();
        pose.translate(9, y + 4.5, 0.2);
        pose.scale(10, -10, 0.2f);
        net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(
                new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, path))), ItemDisplayContext.GUI,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pose, buffers, e.level(), 0);
        pose.popPose();
    }

    private static void text(Font f, Component c, float x, float y, int argb, PoseStack pose, MultiBufferSource buffers) {
        pose.pushPose();
        pose.translate(0, 0, 0.3);
        f.drawInBatch(c, x, y, argb, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    private static void fill(PoseStack pose, MultiBufferSource buffers, float x0, float y0, float x1, float y1, int argb, float z) {
        VertexConsumer v = buffers.getBuffer(RenderType.textBackground());
        Matrix4f m = pose.last().pose();
        float[][] p = {{x0, y0}, {x0, y1}, {x1, y1}, {x1, y0}};
        for (float[] q : p) v.addVertex(m, q[0], q[1], z).setColor(argb).setLight(LightTexture.FULL_BRIGHT);
    }

    private static Component name(String id) {
        if (id.startsWith("~")) return Component.translatable("dummy.runemagic.source." + id.substring(1));
        if (id.startsWith("!")) {
            StringBuilder sb = new StringBuilder();
            for (String w : id.substring(id.indexOf(':') + 1).split("_")) {
                sb.append(sb.isEmpty() ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
            }
            return Component.literal(sb.toString());
        }
        PieceDef d = RuneData.client() == null ? null : RuneData.client().piece(id);
        return Component.literal(d == null ? id : d.name());
    }

    private static int colour(String id) {
        return switch (id.substring(id.indexOf(':') + 1)) {
            case "fire", "~burn" -> 0xFF8A2A;
            case "frost" -> 0x9FE4FF;
            case "storm" -> 0xC9A4FF;
            case "earth" -> 0xD2A35E;
            case "life" -> 0x7FE06A;
            case "void" -> 0xD055E6;
            case "gravity_well" -> 0x9B6BFF;
            case "uplift" -> 0xFFD7DE;
            case "ricochet" -> 0xFFC247;
            default -> id.startsWith("!") ? 0xFF6A8A : 0xB0A898;
        };
    }

    private static String fmt(float v) {
        return v >= 100 || Math.abs(v - Math.rint(v)) < 0.05 ? Long.toString(Math.round(v)) : String.format(Locale.ROOT, "%.1f", v);
    }
}
