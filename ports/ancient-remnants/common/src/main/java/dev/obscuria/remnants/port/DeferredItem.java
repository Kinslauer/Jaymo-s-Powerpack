package dev.obscuria.remnants.port;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

/** A registered item that can stand wherever an item is wanted. */
public class DeferredItem<T extends Item> extends Deferred<Item> implements ItemLike {

    public DeferredItem(ResourceKey<Item> key, T value) {
        super(BuiltInRegistries.ITEM, key, value);
    }

    public ItemStack instantiate() {
        return new ItemStack(get());
    }

    @Override
    public Item asItem() {
        return get();
    }
}
