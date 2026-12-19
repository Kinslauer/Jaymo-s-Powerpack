package com.yungnickyoung.minecraft.yungsextras.world.config;

import com.mojang.serialization.MapCodec;

/**
 * Settings for a feature that takes none. 26.3 features carry their own settings, so this stands in for vanilla's
 * old NoneFeatureConfiguration.
 */
public final class EmptyFeatureConfiguration {
    public static final EmptyFeatureConfiguration INSTANCE = new EmptyFeatureConfiguration();
    public static final MapCodec<EmptyFeatureConfiguration> MAP_CODEC = MapCodec.unit(INSTANCE);

    private EmptyFeatureConfiguration() {
    }
}
