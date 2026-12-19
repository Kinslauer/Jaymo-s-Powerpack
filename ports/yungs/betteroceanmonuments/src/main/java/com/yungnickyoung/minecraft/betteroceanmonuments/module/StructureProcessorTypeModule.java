package com.yungnickyoung.minecraft.betteroceanmonuments.module;

import com.yungnickyoung.minecraft.yungsapi.api.autoregister.AutoRegisterStructureProcessorType;

import com.yungnickyoung.minecraft.betteroceanmonuments.BetterOceanMonumentsCommon;
import com.yungnickyoung.minecraft.betteroceanmonuments.world.processor.*;
import com.yungnickyoung.minecraft.yungsapi.api.autoregister.AutoRegister;

@AutoRegister(BetterOceanMonumentsCommon.MOD_ID)
public class StructureProcessorTypeModule {
    @AutoRegister("air_processor")
    public static AutoRegisterStructureProcessorType<AirProcessor> AIR_PROCESSOR = AutoRegisterStructureProcessorType.of(AirProcessor.CODEC);

    @AutoRegister("waterlog_processor")
    public static AutoRegisterStructureProcessorType<WaterlogProcessor> WATERLOG_PROCESSOR = AutoRegisterStructureProcessorType.of(WaterlogProcessor.CODEC);

    @AutoRegister("random_prismarine_slab_decoration_processor")
    public static AutoRegisterStructureProcessorType<RandomPrismarineSlabDecorationProcessor> RANDOM_PRISMARINE_SLAB_DECORATION_PROCESSOR = AutoRegisterStructureProcessorType.of(RandomPrismarineSlabDecorationProcessor.CODEC);

    @AutoRegister("random_dark_prismarine_slab_decoration_processor")
    public static AutoRegisterStructureProcessorType<RandomDarkPrismarineSlabDecorationProcessor> RANDOM_DARK_PRISMARINE_SLAB_DECORATION_PROCESSOR = AutoRegisterStructureProcessorType.of(RandomDarkPrismarineSlabDecorationProcessor.CODEC);

    @AutoRegister("structure_void_processor")
    public static AutoRegisterStructureProcessorType<StructureVoidProcessor> STRUCTURE_VOID_PROCESSOR = AutoRegisterStructureProcessorType.of(StructureVoidProcessor.CODEC);

    @AutoRegister("sand_gravel_processor")
    public static AutoRegisterStructureProcessorType<SandGravelProcessor> SAND_GRAVEL_PROCESSOR = AutoRegisterStructureProcessorType.of(SandGravelProcessor.CODEC);

    @AutoRegister("random_oxidization_processor")
    public static AutoRegisterStructureProcessorType<RandomOxidizationProcessor> RANDOM_OXIDIZATION_PROCESSOR = AutoRegisterStructureProcessorType.of(RandomOxidizationProcessor.CODEC);

    @AutoRegister("seagrass_processor")
    public static AutoRegisterStructureProcessorType<SeagrassProcessor> SEAGRASS_PROCESSOR = AutoRegisterStructureProcessorType.of(SeagrassProcessor.CODEC);

    @AutoRegister("random_sponge_processor")
    public static AutoRegisterStructureProcessorType<RandomSpongeProcessor> SPONGE_PROCESSOR = AutoRegisterStructureProcessorType.of(RandomSpongeProcessor.CODEC);

    @AutoRegister("leg_processor")
    public static AutoRegisterStructureProcessorType<LegProcessor> LEG_PROCESSOR = AutoRegisterStructureProcessorType.of(LegProcessor.CODEC);
}
