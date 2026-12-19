package com.yungnickyoung.minecraft.yungsapi.api.autoregister;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * A feature type to be registered with {@link AutoRegister}.
 * Minecraft 26.3 registers feature types as the MapCodecs themselves, so this wraps the codec to tell it apart from
 * other MapCodecs during auto registration.
 */
public record AutoRegisterFeatureType<T extends Feature>(MapCodec<T> codec) {
    public static <T extends Feature> AutoRegisterFeatureType<T> of(MapCodec<T> codec) {
        return new AutoRegisterFeatureType<>(codec);
    }
}
