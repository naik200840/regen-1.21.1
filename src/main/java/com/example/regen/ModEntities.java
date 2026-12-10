package com.example.regen;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class ModEntities {
    public static final EntityType<LimbEntity> LIMB = Registry.register(BuiltInRegistries.ENTITY_TYPE,
        ResourceLocation.fromNamespaceAndPath(Regen.MOD_ID, "limb"),
        EntityType.Builder.<LimbEntity>of(LimbEntity::new, MobCategory.MISC)
            .sized(0.25F, 0.25F)
            .clientTrackingRange(8)
            .updateInterval(2)
            .noSave()
            .build("limb"));

    // просто чтобы класс загрузился при старте
    public static void init() {
    }

    private ModEntities() {
    }
}
