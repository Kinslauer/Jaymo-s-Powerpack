package dev.obscuria.remnants.port;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;

import java.util.function.Supplier;

/** A value registered at once into a registry, with its key and holder kept for later lookups. */
public class Deferred<T> implements Supplier<T> {

    private final ResourceKey<T> key;
    private final Holder.Reference<T> holder;

    public Deferred(Registry<T> registry, ResourceKey<T> key, T value) {
        this.key = key;
        this.holder = Registry.registerForHolder(registry, key, value);
    }

    @Override
    public T get() {
        return holder.value();
    }

    public Holder<T> holder() {
        return holder;
    }

    public ResourceKey<T> key() {
        return key;
    }
}
