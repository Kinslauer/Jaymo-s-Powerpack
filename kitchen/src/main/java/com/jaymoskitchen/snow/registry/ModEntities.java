package com.jaymoskitchen.snow.registry;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import com.jaymoskitchen.snow.Snow;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.entity.SnowmanEntity;

public class ModEntities {
    public static final ResourceKey<EntityType<?>> BIG_SNOWBALL_KEY = ResourceKey.create((ResourceKey)Registries.ENTITY_TYPE, (Identifier)Snow.id("big_snowball"));
    public static final EntityType<BigSnowballEntity> BIG_SNOWBALL = (EntityType)Registry.register((Registry)BuiltInRegistries.ENTITY_TYPE, BIG_SNOWBALL_KEY, EntityType.Builder.<BigSnowballEntity>of(BigSnowballEntity::new, (MobCategory)MobCategory.MISC).sized(0.25f, 0.25f).clientTrackingRange(10).updateInterval(1).build(BIG_SNOWBALL_KEY));
    public static final ResourceKey<EntityType<?>> SNOWMAN_KEY = ResourceKey.create((ResourceKey)Registries.ENTITY_TYPE, (Identifier)Snow.id("snowman"));
    public static final EntityType<SnowmanEntity> SNOWMAN = (EntityType)Registry.register((Registry)BuiltInRegistries.ENTITY_TYPE, SNOWMAN_KEY, EntityType.Builder.<SnowmanEntity>of(SnowmanEntity::new, (MobCategory)MobCategory.MISC).sized(1.0f, 1.9f).clientTrackingRange(10).build(SNOWMAN_KEY));

    public static void init() {
    }
}

