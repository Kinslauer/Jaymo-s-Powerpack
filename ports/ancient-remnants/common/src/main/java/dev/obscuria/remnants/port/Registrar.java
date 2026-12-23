package dev.obscuria.remnants.port;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.event.registry.DynamicRegistries;
import net.fabricmc.fabric.api.event.registry.FabricRegistryBuilder;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;

import java.util.function.Supplier;

/** Registers Ancient Remnants' content straight into the game's registries while the mod initialises (Fabric). */
public final class Registrar {

    public <T> Registry<T> createRegistry(ResourceKey<Registry<T>> key) {
        return FabricRegistryBuilder.create(key).attribute(RegistryAttribute.SYNCED).buildAndRegister();
    }

    /** A datapack registry that is also sent to clients. */
    public <T> void createSyncedDataRegistry(ResourceKey<Registry<T>> key, Supplier<Codec<T>> codec) {
        DynamicRegistries.registerSynced(key, codec.get());
    }

    @SuppressWarnings("unchecked")
    public <T> Deferred<T> register(ResourceKey<? extends Registry<T>> registryKey, Identifier id, Supplier<? extends T> supplier) {
        var registry = (Registry<T>) BuiltInRegistries.REGISTRY.getValueOrThrow((ResourceKey) registryKey);
        return register(registry, id, supplier);
    }

    public <T> Deferred<T> register(Registry<T> registry, Identifier id, Supplier<? extends T> supplier) {
        return new Deferred<>(registry, ResourceKey.create(registry.key(), id), supplier.get());
    }

    public <T extends Item> DeferredItem<T> registerItem(Identifier id, Supplier<T> supplier) {
        return new DeferredItem<>(ResourceKey.create(Registries.ITEM, id), supplier.get());
    }

    public <T extends Entity> DeferredEntity<T> registerEntity(Identifier id, Supplier<EntityType<T>> supplier) {
        return new DeferredEntity<>(ResourceKey.create(Registries.ENTITY_TYPE, id), supplier.get());
    }

    public <T extends ParticleOptions> DeferredParticle<T> registerParticle(Identifier id, Supplier<ParticleType<T>> supplier) {
        return new DeferredParticle<>(ResourceKey.create(Registries.PARTICLE_TYPE, id), supplier.get());
    }
}
