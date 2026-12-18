package com.runemagic.mixin;

import com.runemagic.client.post.ScreenFx;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the screen filters where vanilla draws its own (the spider's view): after the world, the hand and the glowing
 * outlines, before the HUD. No event fires there. Cosmetic, so {@code require = 0}: without the target the game runs on,
 * unfiltered.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {

    @Inject(method = "render", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;doEntityOutline()V", shift = At.Shift.AFTER))
    private void runemagic$filters(DeltaTracker delta, boolean renderLevel, CallbackInfo ci) {
        ScreenFx.frame(delta);
    }
}
