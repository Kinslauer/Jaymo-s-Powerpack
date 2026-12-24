package com.jaymoskitchen.snow.registry;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import com.jaymoskitchen.snow.Snow;
import com.jaymoskitchen.snow.item.SnowballChunkItem;

public class ModItems {
    public static final ResourceKey<Item> SNOWBALL_CHUNK_KEY = ResourceKey.create((ResourceKey)Registries.ITEM, (Identifier)Snow.id("snowball_chunk"));
    public static final Item SNOWBALL_CHUNK = (Item)Registry.register((Registry)BuiltInRegistries.ITEM, SNOWBALL_CHUNK_KEY, (new SnowballChunkItem(new Item.Properties().setId(SNOWBALL_CHUNK_KEY).stacksTo(16))));

    public static void init() {
    }
}

