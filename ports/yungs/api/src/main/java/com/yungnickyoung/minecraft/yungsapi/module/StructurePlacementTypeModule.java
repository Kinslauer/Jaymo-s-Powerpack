package com.yungnickyoung.minecraft.yungsapi.module;

import com.yungnickyoung.minecraft.yungsapi.YungsApiCommon;
import com.yungnickyoung.minecraft.yungsapi.api.autoregister.AutoRegister;
import com.yungnickyoung.minecraft.yungsapi.world.structure.placement.EnhancedRandomSpread;
import com.yungnickyoung.minecraft.yungsapi.api.autoregister.AutoRegisterStructurePlacementType;

@AutoRegister(YungsApiCommon.MOD_ID)
public class StructurePlacementTypeModule {
    @AutoRegister("enhanced_random_spread")
    public static final AutoRegisterStructurePlacementType<EnhancedRandomSpread> ENHANCED_RANDOM_SPREAD =
            AutoRegisterStructurePlacementType.of(EnhancedRandomSpread.CODEC);
}
