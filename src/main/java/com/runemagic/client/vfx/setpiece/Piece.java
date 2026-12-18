package com.runemagic.client.vfx.setpiece;

import com.runemagic.client.post.ScreenFx;
import com.runemagic.vfx.FxBarrage;
import net.minecraft.world.phys.Vec3;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * One massive spell's picture (docs/VFX-PASS2.md section 7). The common spine (circles, flash, shockwaves, sky,
 * aftermath) is drawn round it; a piece says what is its own: at the release ({@code cast}), at the first hit
 * ({@code impact}), at the echo or delayed stage ({@code echo}), and which screen filter is its signature.
 */
final class Piece {

    final String element;
    Consumer<Show> cast = s -> {
    };
    BiConsumer<Show, Vec3> impact = (s, at) -> {
    };
    BiConsumer<Show, Vec3> echo;
    BiConsumer<Show, FxBarrage> barrage = (s, b) -> {
    };
    ScreenFx.Filter[] signature = {};

    private Piece(String element) {
        this.element = element;
    }

    static Piece of(String element) {
        return new Piece(element);
    }

    Piece cast(Consumer<Show> c) {
        cast = c;
        return this;
    }

    Piece impact(BiConsumer<Show, Vec3> i) {
        impact = i;
        return this;
    }

    Piece echo(BiConsumer<Show, Vec3> e) {
        echo = e;
        return this;
    }

    Piece barrage(BiConsumer<Show, FxBarrage> b) {
        barrage = b;
        return this;
    }

    Piece signature(ScreenFx.Filter... f) {
        signature = f;
        return this;
    }
}
