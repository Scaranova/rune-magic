package com.runemagic.client.vfx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * A charge's sound, in layers by tier: looping hums and the element's own notes, all rising in pitch and
 * closing up until ready; then the clunk of the lock (the server adds the chime) and one steady hum while armed.
 */
final class ChargeSound {

    /** A hum that follows the wand and rises with the charge. */
    private static final class Hum extends AbstractTickableSoundInstance {
        private final float loud, base;

        Hum(SoundEvent sound, Vec3 at, float loud, float base) {
            super(sound, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.loud = loud;
            this.base = base;
            looping = true;
            volume = 0.02f;
            pitch = 0.5f;
            move(at);
        }

        void move(Vec3 at) {
            x = at.x;
            y = at.y;
            z = at.z;
        }

        void set(double p, boolean ready, double breath) {
            volume = (float) (loud * (ready ? 0.65 + 0.2 * breath : 0.15 + 0.85 * p));
            pitch = Math.min(2, base * ChargePlan.pitch(p));
        }

        void finish() {
            stop();
        }

        @Override
        public void tick() {
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }

    private final ChargeShow show;
    private final List<Hum> hums = new ArrayList<>();
    private int next = 1;

    ChargeSound(ChargeShow show) {
        this.show = show;
    }

    void tick(Vec3 at) {
        // a small spell is over before a hum would be heard
        if (hums.isEmpty() && show.age == 1 && show.tier >= ChargePlan.MEDIUM) {
            hum("minecraft:block.beacon.ambient", at, 0.8f, 1);
            if (show.tier >= ChargePlan.LARGE) hum("minecraft:block.conduit.ambient", at, 0.9f, 0.9f);
            if (show.tier == ChargePlan.MASSIVE) hum("minecraft:block.respawn_anchor.ambient", at, 1.2f, 0.7f);
        }
        double p = show.progress(0);
        for (Hum h : hums) {
            h.move(at);
            h.set(p, show.isReady(), ChargePlan.breath(Math.max(0, show.sinceReady)));
        }
        if (show.isReady() || --next > 0) return;
        next = ChargePlan.interval(p);
        float pitch = ChargePlan.pitch(p), loud = (float) ((0.2 + 0.1 * show.tier) * (0.4 + 0.6 * p) * (show.soft ? 0.7 : 1));
        FxSound.play("create:crafter_click", at, loud * 0.7f, pitch);
        FxSound.play(switch (show.element) {
            case "fire" -> "minecraft:block.fire.ambient";
            case "frost" -> "minecraft:block.amethyst_block.chime";
            case "storm" -> "minecraft:entity.firework_rocket.twinkle";
            case "earth" -> "minecraft:block.deepslate.step";
            case "life" -> "minecraft:block.azalea_leaves.step";
            case "void" -> "minecraft:block.sculk.charge";
            default -> "create:cogs";
        }, at, loud, pitch);
    }

    private void hum(String id, Vec3 at, float loud, float base) {
        BuiltInRegistries.SOUND_EVENT.getOptional(ResourceLocation.parse(id)).ifPresent(s -> {
            Hum h = new Hum(s, at, loud * (show.soft ? 0.7f : 1), base);
            hums.add(h);
            Minecraft.getInstance().getSoundManager().play(h);
        });
    }

    void ready(Vec3 at) {
        float v = 0.45f + 0.2f * show.tier, low = 0.95f - 0.12f * show.tier;
        FxSound.play("minecraft:block.iron_trapdoor.close", at, v, low);
        FxSound.play("create:wrench_rotate", at, v, low);
        if (show.tier == ChargePlan.MASSIVE) {
            FxSound.play("minecraft:block.anvil.land", at, 0.5f, 0.6f);
            FxSound.play("minecraft:block.beacon.activate", at, 1.6f, 0.8f);
            FxSound.play("minecraft:block.bell.resonate", at, 1.2f, 0.8f);
        }
    }

    void fizzle(Vec3 at, double p) {
        float v = (float) ((0.15 + 0.1 * show.tier) * (0.4 + 0.6 * p));
        FxSound.play("minecraft:block.fire.extinguish", at, v, 1.5f);
        if (show.tier >= ChargePlan.MEDIUM) FxSound.play("minecraft:block.beacon.deactivate", at, v * 1.5f, 1.3f);
    }

    void stop() {
        hums.forEach(Hum::finish);
        hums.clear();
    }
}
