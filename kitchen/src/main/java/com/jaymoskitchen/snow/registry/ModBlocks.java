package com.jaymoskitchen.snow.registry;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.Snow;
import com.jaymoskitchen.snow.registry.SnowAngelBlock;
import com.jaymoskitchen.snow.registry.SnowAngelBlockEntity;
import com.jaymoskitchen.snow.registry.SnowTrackBlock;
import com.jaymoskitchen.snow.registry.SnowballLookBlock;

public class ModBlocks {
    public static final Block SNOWBALL = ModBlocks.register("snowball");
    public static final Block PACKED_SNOWBALL = ModBlocks.register("packed_snowball");
    public static final SnowTrackBlock SNOW_TRACK = ModBlocks.registerTrack();
    public static final SnowAngelBlock SNOW_ANGEL = ModBlocks.registerAngel();
    public static final BlockEntityType<SnowAngelBlockEntity> SNOW_ANGEL_ENTITY = (BlockEntityType)Registry.register((Registry)BuiltInRegistries.BLOCK_ENTITY_TYPE, (Identifier)Snow.id("snow_angel"), Compat.blockEntityType(SnowAngelBlockEntity::new, new Block[]{SNOW_ANGEL}));

    public static boolean isPressedSnow(BlockState state) {
        return state.is(SNOW_TRACK) || state.is(SNOW_ANGEL);
    }

    private static SnowAngelBlock registerAngel() {
        ResourceKey key = ResourceKey.create((ResourceKey)Registries.BLOCK, (Identifier)Snow.id("snow_angel"));
        return (SnowAngelBlock)(Registry.register((Registry)BuiltInRegistries.BLOCK, (ResourceKey)key, (new SnowAngelBlock(BlockBehaviour.Properties.of().setId(key).strength(0.1f).sound(SoundType.SNOW).noCollision().replaceable().noLootTable()))));
    }

    private static SnowTrackBlock registerTrack() {
        ResourceKey key = ResourceKey.create((ResourceKey)Registries.BLOCK, (Identifier)Snow.id("snow_track"));
        return (SnowTrackBlock)(Registry.register((Registry)BuiltInRegistries.BLOCK, (ResourceKey)key, (new SnowTrackBlock(BlockBehaviour.Properties.of().randomTicks().setId(key).strength(0.1f).sound(SoundType.SNOW).noCollision().replaceable().noLootTable()))));
    }

    private static Block register(String name) {
        ResourceKey key = ResourceKey.create((ResourceKey)Registries.BLOCK, (Identifier)Snow.id(name));
        return (Block)Registry.register((Registry)BuiltInRegistries.BLOCK, (ResourceKey)key, (new SnowballLookBlock(BlockBehaviour.Properties.of().setId(key).strength(0.2f).sound(SoundType.SNOW).noLootTable())));
    }

    public static void init() {
    }
}

