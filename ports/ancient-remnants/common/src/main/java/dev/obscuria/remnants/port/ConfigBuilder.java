package dev.obscuria.remnants.port;

import fuzs.forgeconfigapiport.fabric.api.v5.ConfigRegistry;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.HashSet;
import java.util.List;
import java.util.function.Supplier;

/** Builds the common config file (same file name, keys and defaults as Ancient Remnants' own). */
public final class ConfigBuilder {

    private final String fileName;
    private final ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
    private final HashSet<ConfigValue<?>> values = new HashSet<>();

    private ConfigBuilder(String fileName) {
        this.fileName = fileName;
    }

    public static ConfigBuilder create(String fileName) {
        return new ConfigBuilder(fileName);
    }

    public void comment(String... lines) {
        builder.comment(lines);
    }

    public ConfigValue<Integer> defineInt(String name, int defaultValue, int min, int max) {
        return add(name, builder.defineInRange(name, defaultValue, min, max));
    }

    public <T> ConfigValue<List<? extends T>> defineList(String name, List<? extends T> defaultValue, Supplier<T> newElement) {
        return add(name, builder.defineListAllowEmpty(name, defaultValue, newElement, it -> true));
    }

    public HashSet<ConfigValue<?>> buildCommon(String modId) {
        ConfigRegistry.INSTANCE.register(modId, ModConfig.Type.COMMON, builder.build(), fileName);
        return values;
    }

    private <T> ConfigValue<T> add(String name, ModConfigSpec.ConfigValue<T> spec) {
        var value = new ConfigValue<>(name, spec);
        values.add(value);
        return value;
    }
}
