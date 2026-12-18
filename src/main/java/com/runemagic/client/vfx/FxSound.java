package com.runemagic.client.vfx;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * The few sounds that belong to the visuals rather than to the spell: massive tails, the glyph's pop-in and the
 * trigger clutch (docs/VFX.md sections 4, 5 and 11). Cast, impact and reaction sounds are played by the server
 * (SpellSounds), so they are never doubled here. Played locally on each client, at the effect.
 */
public final class FxSound {

    private FxSound() {
    }

    public static void play(String id, Vec3 at, float volume, float pitch) {
        var level = Minecraft.getInstance().level;
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (level == null || rl == null) return;
        BuiltInRegistries.SOUND_EVENT.getOptional(rl).ifPresent(s ->
                level.playLocalSound(at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, Math.max(0.5f, Math.min(2f, pitch)), false));
    }

    /** The massive-scale extra of an element (section 5), pitched by rpm and polarity. */
    static void massiveTail(String element, boolean cw, double rpm, Vec3 at) {
        float p = (float) FxMath.pitch(rpm, cw);
        switch (element.substring(element.indexOf(':') + 1)) {
            case "fire" -> play("minecraft:entity.ghast.shoot", at, 0.7f, 0.6f * p);
            case "frost" -> play("minecraft:block.amethyst_block.resonate", at, 0.8f, 0.6f * p);
            case "storm" -> play("minecraft:item.trident.thunder", at, 0.6f, p);
            case "earth" -> play("minecraft:item.mace.smash_ground_heavy", at, 0.8f, p);
            case "life" -> play("minecraft:block.beacon.activate", at, 0.6f, p);
            case "void" -> play("minecraft:entity.warden.sonic_charge", at, 0.6f, p);
            default -> {
            }
        }
    }
}
