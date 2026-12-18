package com.runemagic;

import com.runemagic.cinematic.CinematicServer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

@Mod(RuneMagic.MOD_ID)
public final class RuneMagic {
    public static final String MOD_ID = ItemIds.MOD;

    public RuneMagic(IEventBus modBus, ModContainer container) {
        ModContent.register(modBus);
        CreateCompat.register(modBus);
        ModEntities.register(modBus);
        Deliveries.register(NeoForge.EVENT_BUS);
        modBus.addListener(Net::register);
        container.registerConfig(ModConfig.Type.SERVER, Config.SPEC);
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent e) -> e.addListener(new RuneData.Loader()));
        NeoForge.EVENT_BUS.addListener(Net::onDatapackSync);
        NeoForge.EVENT_BUS.addListener(CinematicServer::onDamage);
        NeoForge.EVENT_BUS.addListener(CinematicServer::onServerStopped);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> WandItem.forget(e.getEntity().getUUID()));
        String smoke = System.getProperty("runemagic.smoke");
        if (smoke != null && FMLEnvironment.dist.isClient()) com.runemagic.client.SmokeTest.install(smoke);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> SpellCaster.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> Charging.tick());
        NeoForge.EVENT_BUS.addListener(SpellCaster::onHeal);
        NeoForge.EVENT_BUS.addListener(Uplift::onFall);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
            SpellCaster.reset();
            WandItem.reset();
            Charging.reset();
        });
    }
}
