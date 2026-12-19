package com.yungnickyoung.minecraft.yungsextras.module;

import com.yungnickyoung.minecraft.yungsapi.api.autoregister.AutoRegister;
import com.yungnickyoung.minecraft.yungsapi.api.autoregister.AutoRegisterFeatureType;
import com.yungnickyoung.minecraft.yungsextras.YungsExtrasCommon;
import com.yungnickyoung.minecraft.yungsextras.world.feature.desert.*;
import com.yungnickyoung.minecraft.yungsextras.world.feature.swamp.*;

@AutoRegister(YungsExtrasCommon.MOD_ID)
public class FeatureModule {
    /* Desert Features */
    @AutoRegister("desert_well")
    public static AutoRegisterFeatureType<DesertWellFeature> DESERT_WELL = AutoRegisterFeatureType.of(DesertWellFeature.CODEC);

    @AutoRegister("desert_obelisk")
    public static AutoRegisterFeatureType<DesertObeliskFeature> DESERT_OBELISK = AutoRegisterFeatureType.of(DesertObeliskFeature.CODEC);

    @AutoRegister("desert_giant_torch")
    public static AutoRegisterFeatureType<DesertGiantTorchFeature> DESERT_GIANT_TORCH = AutoRegisterFeatureType.of(DesertGiantTorchFeature.CODEC);

    @AutoRegister("desert_ruins_0")
    public static AutoRegisterFeatureType<DesertSmallRuinsFeature> DESERT_RUINS_0 = AutoRegisterFeatureType.of(DesertSmallRuinsFeature.CODEC);

    @AutoRegister("desert_chillzone")
    public static AutoRegisterFeatureType<ChillzoneDesertFeature> DESERT_CHILLZONE = AutoRegisterFeatureType.of(ChillzoneDesertFeature.CODEC);

    /* Swamp Features */
    @AutoRegister("swamp_pillar")
    public static AutoRegisterFeatureType<SwampPillarFeature> SWAMP_PILLAR = AutoRegisterFeatureType.of(SwampPillarFeature.CODEC);

    @AutoRegister("swamp_ogre")
    public static AutoRegisterFeatureType<SwampOgreFeature> SWAMP_OGRE = AutoRegisterFeatureType.of(SwampOgreFeature.CODEC);

    @AutoRegister("swamp_cubby")
    public static AutoRegisterFeatureType<SwampCubbyFeature> SWAMP_CUBBY = AutoRegisterFeatureType.of(SwampCubbyFeature.CODEC);

    @AutoRegister("swamp_arch")
    public static AutoRegisterFeatureType<SwampArchFeature> SWAMP_ARCH = AutoRegisterFeatureType.of(SwampArchFeature.CODEC);

    @AutoRegister("swamp_double_arch")
    public static AutoRegisterFeatureType<SwampDoubleArchFeature> SWAMP_DOUBLE_ARCH = AutoRegisterFeatureType.of(SwampDoubleArchFeature.CODEC);

    @AutoRegister("swamp_church")
    public static AutoRegisterFeatureType<SwampChurchFeature> SWAMP_CHURCH = AutoRegisterFeatureType.of(SwampChurchFeature.CODEC);
}
