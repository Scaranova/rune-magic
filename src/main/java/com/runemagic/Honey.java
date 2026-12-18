package com.runemagic;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/** Mana is Create's honey fluid. */
public final class Honey {

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("create", "honey");

    private Honey() {
    }

    /** The honey source fluid, or EMPTY if Create is missing. */
    public static Fluid fluid() {
        return BuiltInRegistries.FLUID.getOptional(ID).orElse(Fluids.EMPTY);
    }

    public static boolean is(Fluid f) {
        return f != Fluids.EMPTY && f.isSame(fluid());
    }
}
