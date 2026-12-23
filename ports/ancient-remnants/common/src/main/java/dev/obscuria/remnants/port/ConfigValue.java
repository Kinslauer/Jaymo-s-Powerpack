package dev.obscuria.remnants.port;

import net.neoforged.neoforge.common.ModConfigSpec;

/** A value in the common config file, read and written through Forge Config API Port. */
public final class ConfigValue<T> {

    private final String name;
    private final ModConfigSpec.ConfigValue<T> value;

    ConfigValue(String name, ModConfigSpec.ConfigValue<T> value) {
        this.name = name;
        this.value = value;
    }

    public String name() {
        return name;
    }

    public T get() {
        return value.get();
    }

    public T getDefault() {
        return value.getDefault();
    }

    public void set(T newValue) {
        value.set(newValue);
    }

    public void save() {
        value.save();
    }
}
