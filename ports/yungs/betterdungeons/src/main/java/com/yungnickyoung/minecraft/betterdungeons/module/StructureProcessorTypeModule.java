package com.yungnickyoung.minecraft.betterdungeons.module;

import com.yungnickyoung.minecraft.yungsapi.api.autoregister.AutoRegisterStructureProcessorType;

import com.yungnickyoung.minecraft.betterdungeons.BetterDungeonsCommon;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.CandleProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.HeadProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.MobSpawnerProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.NetherBlockProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.skeleton_dungeon.RuinedStoneBrickProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.skeleton_dungeon.SkeletonDungeonLegProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.skeleton_dungeon.SkeletonMobSpawnerProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.small_dungeon.SmallDungeonBannerProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.small_dungeon.SmallDungeonCeilingLampPropProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.small_dungeon.SmallDungeonCeilingProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.small_dungeon.SmallDungeonCeilingPropProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.small_dungeon.SmallDungeonChestProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.small_dungeon.SmallDungeonCobblestoneProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.small_dungeon.SmallDungeonLegProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.small_dungeon.SmallDungeonOreProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.small_nether_dungeon.SmallNetherDungeonBannerProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.small_nether_dungeon.SmallNetherDungeonEntranceStairsProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.small_nether_dungeon.SmallNetherDungeonHeadProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.small_nether_dungeon.SmallNetherDungeonLavaBlockProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.small_nether_dungeon.SmallNetherDungeonLegProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.small_nether_dungeon.SmallNetherDungeonMobSpawner;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.zombie_dungeon.ZombieDungeonCubbyProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.zombie_dungeon.ZombieDungeonFlowerPotProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.zombie_dungeon.ZombieDungeonLegProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.zombie_dungeon.ZombieDungeonStairProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.zombie_dungeon.ZombieMainStairsProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.zombie_dungeon.ZombieMobSpawnerProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.zombie_dungeon.ZombieRotProcessor;
import com.yungnickyoung.minecraft.betterdungeons.world.processor.zombie_dungeon.ZombieTombstoneSpawnerProcessor;
import com.yungnickyoung.minecraft.yungsapi.api.autoregister.AutoRegister;

@AutoRegister(BetterDungeonsCommon.MOD_ID)
public class StructureProcessorTypeModule {
    @AutoRegister("mob_spawner_processor")
    public static AutoRegisterStructureProcessorType<MobSpawnerProcessor> MOB_SPAWNER_PROCESSOR = AutoRegisterStructureProcessorType.of(MobSpawnerProcessor.CODEC);

    @AutoRegister("head_processor")
    public static AutoRegisterStructureProcessorType<HeadProcessor> HEAD_PROCESSOR = AutoRegisterStructureProcessorType.of(HeadProcessor.CODEC);

    @AutoRegister("nether_block_processor")
    public static AutoRegisterStructureProcessorType<NetherBlockProcessor> NETHER_BLOCK_PROCESSOR = AutoRegisterStructureProcessorType.of(NetherBlockProcessor.CODEC);

    @AutoRegister("candle_processor")
    public static AutoRegisterStructureProcessorType<CandleProcessor> CANDLE_PROCESSOR = AutoRegisterStructureProcessorType.of(CandleProcessor.CODEC);

    /* Small dungeons */
    @AutoRegister("small_dungeon_ceiling_prop_processor")
    public static AutoRegisterStructureProcessorType<SmallDungeonCeilingPropProcessor> SMALL_DUNGEON_CEILING_PROP_PROCESSOR = AutoRegisterStructureProcessorType.of(SmallDungeonCeilingPropProcessor.CODEC);

    @AutoRegister("small_dungeon_ceiling_lamp_processor")
    public static AutoRegisterStructureProcessorType<SmallDungeonCeilingLampPropProcessor> SMALL_DUNGEON_CEILING_LAMP_PROCESSOR = AutoRegisterStructureProcessorType.of(SmallDungeonCeilingLampPropProcessor.CODEC);

    @AutoRegister("small_dungeon_banner_processor")
    public static AutoRegisterStructureProcessorType<SmallDungeonBannerProcessor> SMALL_DUNGEON_BANNER_PROCESSOR = AutoRegisterStructureProcessorType.of(SmallDungeonBannerProcessor.CODEC);

    @AutoRegister("small_dungeon_chest_processor")
    public static AutoRegisterStructureProcessorType<SmallDungeonChestProcessor> SMALL_DUNGEON_CHEST_PROCESSOR = AutoRegisterStructureProcessorType.of(SmallDungeonChestProcessor.CODEC);

    @AutoRegister("small_dungeon_cobblestone_processor")
    public static AutoRegisterStructureProcessorType<SmallDungeonCobblestoneProcessor> SMALL_DUNGEON_COBBLE_PROCESSOR = AutoRegisterStructureProcessorType.of(SmallDungeonCobblestoneProcessor.CODEC);

    @AutoRegister("small_dungeon_leg_processor")
    public static AutoRegisterStructureProcessorType<SmallDungeonLegProcessor> SMALL_DUNGEON_LEG_PROCESSOR = AutoRegisterStructureProcessorType.of(SmallDungeonLegProcessor.CODEC);

    @AutoRegister("small_dungeon_ceiling_processor")
    public static AutoRegisterStructureProcessorType<SmallDungeonCeilingProcessor> SMALL_DUNGEON_CEILING_PROCESSOR = AutoRegisterStructureProcessorType.of(SmallDungeonCeilingProcessor.CODEC);

    @AutoRegister("small_dungeon_ore_processor")
    public static AutoRegisterStructureProcessorType<SmallDungeonOreProcessor> SMALL_DUNGEON_ORE_PROCESSOR = AutoRegisterStructureProcessorType.of(SmallDungeonOreProcessor.CODEC);

    /* Small Nether Dungeons */
    @AutoRegister("small_nether_dungeon_banner_processor")
    public static AutoRegisterStructureProcessorType<SmallNetherDungeonBannerProcessor> SMALL_NETHER_DUNGEON_BANNER_PROCESSOR = AutoRegisterStructureProcessorType.of(SmallNetherDungeonBannerProcessor.CODEC);

    @AutoRegister("small_nether_dungeon_head_processor")
    public static AutoRegisterStructureProcessorType<SmallNetherDungeonHeadProcessor> SMALL_NETHER_DUNGEON_HEAD_PROCESSOR = AutoRegisterStructureProcessorType.of(SmallNetherDungeonHeadProcessor.CODEC);

    @AutoRegister("small_nether_dungeon_lava_block_processor")
    public static AutoRegisterStructureProcessorType<SmallNetherDungeonLavaBlockProcessor> SMALL_NETHER_DUNGEON_LAVA_BLOCK_PROCESSOR = AutoRegisterStructureProcessorType.of(SmallNetherDungeonLavaBlockProcessor.CODEC);

    @AutoRegister("small_nether_dungeon_entrance_stairs_processor")
    public static AutoRegisterStructureProcessorType<SmallNetherDungeonEntranceStairsProcessor> SMALL_NETHER_DUNGEON_ENTRANCE_STAIRS_PROCESSOR = AutoRegisterStructureProcessorType.of(SmallNetherDungeonEntranceStairsProcessor.CODEC);

    @AutoRegister("small_nether_dungeon_leg_processor")
    public static AutoRegisterStructureProcessorType<SmallNetherDungeonLegProcessor> SMALL_NETHER_DUNGEON_LEG_PROCESSOR = AutoRegisterStructureProcessorType.of(SmallNetherDungeonLegProcessor.CODEC);

    @AutoRegister("small_nether_dungeon_mob_spawner_processor")
    public static AutoRegisterStructureProcessorType<SmallNetherDungeonMobSpawner> SMALL_NETHER_DUNGEON_MOB_SPAWNER_PROCESSOR = AutoRegisterStructureProcessorType.of(SmallNetherDungeonMobSpawner.CODEC);

    /* Skeleton dungeons */
    @AutoRegister("skeleton_dungeon_ruined_stone_bricks_processor")
    public static AutoRegisterStructureProcessorType<RuinedStoneBrickProcessor> SKELETON_DUNGEON_RUINED_STONE_BRICKS_PROCESSOR = AutoRegisterStructureProcessorType.of(RuinedStoneBrickProcessor.CODEC);

    @AutoRegister("skeleton_mob_spawner_processor")
    public static AutoRegisterStructureProcessorType<SkeletonMobSpawnerProcessor> SKELETON_MOB_SPAWNER_PROCESSOR = AutoRegisterStructureProcessorType.of(SkeletonMobSpawnerProcessor.CODEC);

    @AutoRegister("skeleton_dungeon_leg_processor")
    public static AutoRegisterStructureProcessorType<SkeletonDungeonLegProcessor> SKELETON_DUNGEON_LEG_PROCESSOR = AutoRegisterStructureProcessorType.of(SkeletonDungeonLegProcessor.CODEC);

    /* Zombie dungeons */

    @AutoRegister("zombie_dungeon_cubby_processor")
    public static AutoRegisterStructureProcessorType<ZombieDungeonCubbyProcessor> ZOMBIE_DUNGEON_CUBBY_PROCESSOR = AutoRegisterStructureProcessorType.of(ZombieDungeonCubbyProcessor.CODEC);

    @AutoRegister("zombie_dungeon_stair_processor")
    public static AutoRegisterStructureProcessorType<ZombieDungeonStairProcessor> ZOMBIE_DUNGEON_STAIR_PROCESSOR = AutoRegisterStructureProcessorType.of(ZombieDungeonStairProcessor.CODEC);

    @AutoRegister("zombie_mob_spawner_processor")
    public static AutoRegisterStructureProcessorType<ZombieMobSpawnerProcessor> ZOMBIE_MOB_SPAWNER_PROCESSOR = AutoRegisterStructureProcessorType.of(ZombieMobSpawnerProcessor.CODEC);

    @AutoRegister("zombie_tombstone_spawner_processor")
    public static AutoRegisterStructureProcessorType<ZombieTombstoneSpawnerProcessor> ZOMBIE_TOMBSTONE_SPAWNER_PROCESSOR = AutoRegisterStructureProcessorType.of(ZombieTombstoneSpawnerProcessor.CODEC);

    @AutoRegister("zombie_main_stairs_processor")
    public static AutoRegisterStructureProcessorType<ZombieMainStairsProcessor> ZOMBIE_MAIN_STAIRS_PROCESSOR = AutoRegisterStructureProcessorType.of(ZombieMainStairsProcessor.CODEC);

    @AutoRegister("zombie_rot_processor")
    public static AutoRegisterStructureProcessorType<ZombieRotProcessor> ZOMBIE_ROT_PROCESSOR = AutoRegisterStructureProcessorType.of(ZombieRotProcessor.CODEC);

    @AutoRegister("zombie_dungeon_leg_processor")
    public static AutoRegisterStructureProcessorType<ZombieDungeonLegProcessor> ZOMBIE_DUNGEON_LEG_PROCESSOR = AutoRegisterStructureProcessorType.of(ZombieDungeonLegProcessor.CODEC);

    @AutoRegister("zombie_dungeon_flower_pot_processor")
    public static AutoRegisterStructureProcessorType<ZombieDungeonFlowerPotProcessor> ZOMBIE_DUNGEON_FLOWER_POT_PROCESSOR = AutoRegisterStructureProcessorType.of(ZombieDungeonFlowerPotProcessor.CODEC);
}
