package com.runemagic.client;

import com.runemagic.ItemIds;
import com.runemagic.ModEntities;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Renderers of the mod's entities; the delivering wands' ones are dressed by the VFX layer. */
@EventBusSubscriber(modid = ItemIds.MOD, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class DeliveryRenderers {
    private DeliveryRenderers() {
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.SHELL.get(), ThrownItemRenderer::new);
        event.registerEntityRenderer(ModEntities.DRONE.get(), ThrownItemRenderer::new);
        event.registerEntityRenderer(ModEntities.BARRIER.get(), NoopRenderer::new);
        event.registerEntityRenderer(ModEntities.DUMMY.get(), TrainingDummyRenderer::new);
    }

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(TrainingDummyModel.LAYER, TrainingDummyModel::layer);
    }
}
