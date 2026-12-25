package dev.obscuria.remnants.port;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;

/** A registered particle type. */
public class DeferredParticle<T extends ParticleOptions> extends Deferred<ParticleType<?>> {

    public DeferredParticle(ResourceKey<ParticleType<?>> key, ParticleType<T> value) {
        super(BuiltInRegistries.PARTICLE_TYPE, key, value);
    }

    @SuppressWarnings("unchecked")
    public ParticleType<T> type() {
        return (ParticleType<T>) get();
    }
}
