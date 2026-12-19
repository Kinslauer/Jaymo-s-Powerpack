package com.yungnickyoung.minecraft.yungsapi.api.autoregister;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;

/**
 * A structure processor type to be registered with {@link AutoRegister}.
 * Minecraft 26.3 registers processor types as the processors' own MapCodecs, so this wraps the codec to tell it
 * apart from other MapCodecs during auto registration.
 */
public record AutoRegisterStructureProcessorType<P extends StructureProcessor>(MapCodec<P> codec) {
    public static <P extends StructureProcessor> AutoRegisterStructureProcessorType<P> of(MapCodec<P> codec) {
        return new AutoRegisterStructureProcessorType<>(codec);
    }
}
