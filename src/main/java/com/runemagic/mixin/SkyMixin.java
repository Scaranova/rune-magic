package com.runemagic.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.runemagic.client.vfx.Spectacle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Darkens the sky and clouds round the caster of a spectacle spell. The fog colour is an event.
 * {@code @ModifyReturnValue} chains with other mods' changes to the same colours instead of returning early over them,
 * and {@code require = 0}: purely cosmetic, so a target renamed by another version or mod never stops the game.
 */
@Mixin(ClientLevel.class)
public abstract class SkyMixin {

    @ModifyReturnValue(method = "getSkyColor", at = @At("RETURN"), require = 0)
    private Vec3 runemagic$sky(Vec3 colour, Vec3 pos, float partialTick) {
        return darken(colour, partialTick);
    }

    @ModifyReturnValue(method = "getCloudColor", at = @At("RETURN"), require = 0)
    private Vec3 runemagic$clouds(Vec3 colour, float partialTick) {
        return darken(colour, partialTick);
    }

    private static Vec3 darken(Vec3 colour, float partialTick) {
        float d = Spectacle.skyDarkness(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(), partialTick);
        return d > 0 ? Spectacle.tint(colour, d) : colour;
    }
}
