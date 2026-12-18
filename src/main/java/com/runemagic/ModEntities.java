package com.runemagic;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The entities of the delivering wands (none is living, none is saved: a cast's state lives in memory only), and the
 * training dummy, which is both.
 */
public final class ModEntities {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, ItemIds.MOD);

    public static final DeferredHolder<EntityType<?>, EntityType<ShellEntity>> SHELL = TYPES.register("shell",
            () -> EntityType.Builder.<ShellEntity>of(ShellEntity::new, MobCategory.MISC)
                    .sized(0.35f, 0.35f).noSave().noSummon().clientTrackingRange(6).updateInterval(1).build("shell"));
    public static final DeferredHolder<EntityType<?>, EntityType<BarrierEntity>> BARRIER = TYPES.register("barrier",
            () -> EntityType.Builder.<BarrierEntity>of(BarrierEntity::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f).noSave().noSummon().clientTrackingRange(6).build("barrier"));
    public static final DeferredHolder<EntityType<?>, EntityType<DroneEntity>> DRONE = TYPES.register("drone",
            () -> EntityType.Builder.<DroneEntity>of(DroneEntity::new, MobCategory.MISC)
                    .sized(0.6f, 0.6f).noSave().noSummon().clientTrackingRange(6).updateInterval(1).build("drone"));

    public static final DeferredHolder<EntityType<?>, EntityType<TrainingDummyEntity>> DUMMY = TYPES.register("training_dummy",
            () -> EntityType.Builder.<TrainingDummyEntity>of(TrainingDummyEntity::new, MobCategory.MISC)
                    .sized(0.7f, 1.9f).eyeHeight(1.6f).clientTrackingRange(10).build("training_dummy"));

    private ModEntities() {
    }

    static void register(IEventBus modBus) {
        TYPES.register(modBus);
        modBus.addListener((net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent e) ->
                e.put(DUMMY.get(), TrainingDummyEntity.attributes().build()));
    }
}
