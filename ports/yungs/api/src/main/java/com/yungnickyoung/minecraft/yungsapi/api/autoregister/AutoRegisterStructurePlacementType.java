package com.yungnickyoung.minecraft.yungsapi.api.autoregister;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

/**
 * A structure placement type to be registered with {@link AutoRegister}.
 * Minecraft 26.3 registers structure placement types as the MapCodecs themselves, so this wraps the codec to tell it apart from
 * other MapCodecs during auto registration.
 */
public record AutoRegisterStructurePlacementType<T extends StructurePlacement>(MapCodec<T> codec) {
    public static <T extends StructurePlacement> AutoRegisterStructurePlacementType<T> of(MapCodec<T> codec) {
        return new AutoRegisterStructurePlacementType<>(codec);
    }
}
