package com.yungnickyoung.minecraft.yungsapi.api.autoregister;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;

/**
 * A placement modifier type to be registered with {@link AutoRegister}.
 * Minecraft 26.3 registers placement modifier types as the MapCodecs themselves, so this wraps the codec to tell it apart from
 * other MapCodecs during auto registration.
 */
public record AutoRegisterPlacementModifierType<T extends PlacementModifier>(MapCodec<T> codec) {
    public static <T extends PlacementModifier> AutoRegisterPlacementModifierType<T> of(MapCodec<T> codec) {
        return new AutoRegisterPlacementModifierType<>(codec);
    }
}
