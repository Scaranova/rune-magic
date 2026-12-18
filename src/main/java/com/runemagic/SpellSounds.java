package com.runemagic;

import com.runemagic.engine.Direction;
import com.runemagic.engine.Spell;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

import java.util.Map;

/** Spell sounds: vanilla and Create events, layered and pitched by RPM and polarity (docs/VFX.md, sections 5, 8 and 11). */
public final class SpellSounds {

    private record Layer(String id, float volume, float pitch) {
    }

    private static Layer mc(String path, float volume, float pitch) {
        return new Layer("minecraft:" + path, volume, pitch);
    }

    private static Layer create(String path, float volume, float pitch) {
        return new Layer("create:" + path, volume, pitch);
    }

    private static Layer[] of(Layer... layers) {
        return layers;
    }

    /** Impact layers per "element/polarity". */
    private static final Map<String, Layer[]> IMPACT = Map.ofEntries(
            Map.entry("fire/CW", of(mc("entity.blaze.shoot", 0.7f, 0.8f))),
            Map.entry("fire/CCW", of(mc("block.fire.extinguish", 0.4f, 1f), mc("block.lava.extinguish", 0.3f, 1f))),
            Map.entry("frost/CW", of(mc("block.glass.break", 0.5f, 1.5f), mc("entity.player.hurt_freeze", 0.6f, 1f))),
            Map.entry("frost/CCW", of(mc("block.powder_snow.step", 0.8f, 1f))),
            Map.entry("storm/CW", of(mc("entity.lightning_bolt.impact", 0.35f, 1.6f), mc("entity.breeze.wind_burst", 0.5f, 1f))),
            Map.entry("storm/CCW", of(mc("entity.lightning_bolt.impact", 0.35f, 1.6f))),
            Map.entry("earth/CW", of(mc("item.mace.smash_ground", 0.7f, 1f), create("mechanical_press_activation", 0.5f, 0.7f))),
            Map.entry("earth/CCW", of(mc("block.heavy_core.place", 0.8f, 1f))),
            Map.entry("life/CW", of(mc("entity.allay.item_given", 0.7f, 1f), mc("block.amethyst_block.resonate", 0.6f, 1.2f))),
            Map.entry("life/CCW", of(mc("entity.warden.heartbeat", 0.5f, 1f), mc("entity.experience_orb.pickup", 0.4f, 0.6f))),
            Map.entry("void/CW", of(mc("block.respawn_anchor.deplete", 0.6f, 1f), mc("entity.enderman.teleport", 0.5f, 1f))),
            Map.entry("void/CCW", of(mc("block.end_portal_frame.fill", 0.6f, 0.6f), mc("entity.illusioner.mirror_move", 0.5f, 1f))));

    private static final Map<String, Layer[]> REACTION = Map.ofEntries(
            Map.entry("blinding_steam", of(create("steam", 0.7f, 1f), mc("block.fire.extinguish", 0.5f, 1f))),
            Map.entry("overload", of(mc("entity.generic.explode", 0.4f, 1.4f))),
            Map.entry("slag", of(mc("block.lava.pop", 0.8f, 1f))),
            Map.entry("cauterise", of(mc("entity.generic.burn", 0.6f, 1.3f))),
            Map.entry("black_flame", of(mc("block.respawn_anchor.deplete", 0.6f, 1f), mc("item.firecharge.use", 0.6f, 0.6f))),
            Map.entry("freezing_chain_lightning", of(mc("entity.lightning_bolt.impact", 0.35f, 1f), mc("block.glass.break", 0.5f, 1f))),
            Map.entry("permafrost", of(mc("block.powder_snow.step", 0.8f, 1f), mc("block.basalt.break", 0.7f, 1f))),
            Map.entry("slow_bloom", of(mc("block.amethyst_block.chime", 0.8f, 0.8f))),
            Map.entry("deep_freeze", of(mc("block.amethyst_cluster.break", 0.8f, 0.6f))),
            Map.entry("magnetise", of(mc("block.respawn_anchor.charge", 0.6f, 0.6f))),
            Map.entry("galvanise", of(mc("entity.breeze.wind_burst", 0.6f, 1.5f))),
            Map.entry("rift_arc", of(mc("entity.lightning_bolt.impact", 0.35f, 1f), mc("entity.enderman.teleport", 0.5f, 1.5f))),
            Map.entry("living_bulwark", of(mc("block.heavy_core.place", 0.8f, 1f), mc("entity.allay.item_given", 0.6f, 1f))),
            Map.entry("crushing_gravity", of(mc("item.mace.smash_ground_heavy", 0.7f, 0.6f))),
            Map.entry("life_drain", of(mc("entity.warden.heartbeat", 0.6f, 1f), mc("block.sculk_catalyst.bloom", 0.6f, 1f))),
            Map.entry("thermal_shock", of(mc("item.firecharge.use", 0.6f, 1f), mc("block.fire.extinguish", 0.5f, 1f))),
            Map.entry("shatter", of(mc("block.glass.break", 0.7f, 0.7f))),
            Map.entry("static_lock", of(mc("block.copper_bulb.turn_on", 0.8f, 1f))),
            Map.entry("quake", of(mc("item.mace.smash_ground_heavy", 0.8f, 1f))),
            Map.entry("transfusion", of(mc("block.beacon.power_select", 0.6f, 1.4f))),
            Map.entry("singularity", of(mc("entity.warden.sonic_charge", 0.5f, 1f))));

    /** Cast sound of the first element, where the element has one of its own. */
    private static final Map<String, Layer[]> CAST = Map.of(
            "fire/CW", of(mc("item.firecharge.use", 0.6f, 1f)),
            "frost/CW", of(mc("block.amethyst_block.chime", 0.8f, 1.4f)),
            "frost/CCW", of(mc("block.amethyst_block.chime", 0.8f, 1.4f)));

    private SpellSounds() {
    }

    static void cast(ServerLevel level, Entity caster, Spell.Stage spell) {
        Spell.Effect effect = spell.effects().isEmpty() ? null : spell.effects().get(0);
        double rpm = effect == null ? 32 : effect.rpm();
        play(level, caster, of(create("cogs", 0.35f, 1f)), rpm, null);
        if (effect == null || effect.elements().isEmpty()) return;
        Spell.ElementEffect el = effect.elements().get(0);
        Layer[] layers = CAST.get(key(el.elementId(), el.polarity()));
        if (layers != null) play(level, caster, layers, el.rpm(), el.polarity());
    }

    static void impact(ServerLevel level, Entity target, Spell.ElementEffect el) {
        Layer[] layers = IMPACT.get(key(el.elementId(), el.polarity()));
        if (layers != null) play(level, target, layers, el.rpm(), el.polarity());
    }

    static void reaction(ServerLevel level, Entity target, String id) {
        Layer[] layers = REACTION.get(path(id));
        if (layers != null) play(level, target, layers, 32, null);
    }

    private static String key(String element, Direction polarity) {
        return path(element) + "/" + polarity.name();
    }

    private static String path(String id) {
        return id.substring(id.indexOf(':') + 1);
    }

    private static void play(ServerLevel level, Entity at, Layer[] layers, double rpm, Direction polarity) {
        float factor = Mth.clamp((float) Math.pow(Math.abs(rpm) / 32, 0.25), 0.7f, 1.4f) * (polarity == Direction.CCW ? 0.9f : 1f);
        for (Layer layer : layers) {
            float jitter = 0.95f + level.random.nextFloat() * 0.1f;
            float pitch = Mth.clamp(layer.pitch() * factor * jitter, 0.5f, 2f);
            BuiltInRegistries.SOUND_EVENT.getOptional(ResourceLocation.parse(layer.id())).ifPresent(sound ->
                    level.playSound(null, at.getX(), at.getY(), at.getZ(), sound, SoundSource.PLAYERS, layer.volume(), pitch));
        }
    }
}
