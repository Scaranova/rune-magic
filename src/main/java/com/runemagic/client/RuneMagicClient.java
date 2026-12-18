package com.runemagic.client;

import com.runemagic.RuneMagic;
import com.runemagic.client.cinematic.CinematicDirector;
import com.runemagic.client.vfx.FxClient;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** Client-only half of the mod; never constructed on a dedicated server. */
@Mod(value = RuneMagic.MOD_ID, dist = Dist.CLIENT)
public final class RuneMagicClient {

    public RuneMagicClient(net.neoforged.bus.api.IEventBus modBus, ModContainer container) {
        GrimoireWheel.register(modBus);
        com.runemagic.client.ui.ItemNotes.register();
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        // the Config button of the mod list: every setting in game, camera shake as a slider
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        CinematicDirector.register();
        com.runemagic.client.vfx.setpiece.Sculpts.prepare();
        FxClient.register();
        com.runemagic.client.vfx.setpiece.SetPieces.register();
        com.runemagic.client.post.ScreenFx.register();
        // Dev only: casts on a dedicated server, ./gradlew runClient -Pmpshoot=<output dir> -Pquickjoin=<host:port>
        String mp = System.getProperty("runemagic.mpshoot");
        if (mp != null) MpShoot.install(mp);
        // Dev only: scripted effect screenshots, ./gradlew runClient -Pvfxshoot=<output dir>
        String shoot = System.getProperty("runemagic.vfxshoot");
        if (shoot != null) VfxShoot.install(shoot);
    }
}
