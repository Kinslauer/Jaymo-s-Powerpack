package dev.obscuria.remnants.port;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

/** A registered entity type. */
public class DeferredEntity<T extends Entity> extends Deferred<EntityType<?>> {

    public DeferredEntity(ResourceKey<EntityType<?>> key, EntityType<T> value) {
        super(BuiltInRegistries.ENTITY_TYPE, key, value);
    }

    @SuppressWarnings("unchecked")
    public EntityType<T> type() {
        return (EntityType<T>) get();
    }
}
