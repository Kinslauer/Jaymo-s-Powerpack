package dev.obscuria.remnants.registry;

import com.mojang.serialization.MapCodec;
import dev.obscuria.remnants.AncientRemnants;
import dev.obscuria.remnants.common.structure.ConfigurableStructurePlacement;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

public final class AncientRemnantsStructurePlacements {

    // 26.3 has no StructurePlacementType: the structure placement registry holds the codecs themselves
    public static final MapCodec<ConfigurableStructurePlacement> CONFIGURABLE_RANDOM_SPREAD = register("configurable_random_spread", ConfigurableStructurePlacement.CODEC);

    private static <T extends StructurePlacement> MapCodec<T> register(String name, MapCodec<T> codec) {
        AncientRemnantsRegistries.REGISTRAR.register(Registries.STRUCTURE_PLACEMENT, AncientRemnants.id(name), () -> codec);
        return codec;
    }

    static void init() {}
}
