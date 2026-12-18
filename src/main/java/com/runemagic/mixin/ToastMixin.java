package com.runemagic.mixin;

import com.runemagic.client.cinematic.CinematicDirector;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Advancement and recipe pop-ups wait until a cinematic is over: they are no GUI layer, so no event hides them. */
@Mixin(ToastComponent.class)
abstract class ToastMixin {

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void runemagic$afterTheCinematic(GuiGraphics graphics, CallbackInfo info) {
        if (CinematicDirector.isPlaying()) info.cancel();
    }
}
