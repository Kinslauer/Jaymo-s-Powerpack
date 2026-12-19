package com.yungnickyoung.minecraft.yungsextras.module;

import com.yungnickyoung.minecraft.yungsapi.api.autoregister.AutoRegister;
import com.yungnickyoung.minecraft.yungsapi.api.autoregister.AutoRegisterPlacementModifierType;
import com.yungnickyoung.minecraft.yungsextras.YungsExtrasCommon;
import com.yungnickyoung.minecraft.yungsextras.world.placement.RngInitializerPlacement;

@AutoRegister(YungsExtrasCommon.MOD_ID)
public class PlacementModifierTypeModule {
    @AutoRegister("rng_initializer")
    public static AutoRegisterPlacementModifierType<RngInitializerPlacement> RNG_INITIALIZER = AutoRegisterPlacementModifierType.of(RngInitializerPlacement.CODEC);
}
