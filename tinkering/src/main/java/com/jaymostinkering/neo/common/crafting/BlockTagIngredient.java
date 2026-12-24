package com.jaymostinkering.neo.common.crafting;

import com.jaymostinkering.neo.registries.NeoForgeRegistries;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import java.util.stream.Stream;

/** Matches the items of every block in a block tag, as NeoForge's BlockTagIngredient ({@code neoforge:block_tag}) */
public record BlockTagIngredient(TagKey<Block> tag) implements ICustomIngredient {
  public static final MapCodec<BlockTagIngredient> CODEC = TagKey.codec(Registries.BLOCK).xmap(BlockTagIngredient::new, BlockTagIngredient::tag).fieldOf("tag");
  public static final IngredientType<BlockTagIngredient> TYPE = new IngredientType<>(CODEC);

  /** Registers the type; call once when the mod starts */
  public static void register() {
    Identifier id = Identifier.fromNamespaceAndPath("neoforge", "block_tag");
    Registry.register(NeoForgeRegistries.INGREDIENT_TYPES, id, TYPE);
    TYPE.bind(id);
  }

  @Override
  public boolean test(ItemStack stack) {
    return stack.getItem() instanceof BlockItem item && item.getBlock().builtInRegistryHolder().is(tag);
  }

  @Override
  public Stream<ItemStack> getItems() {
    return BuiltInRegistries.BLOCK.get(tag).stream()
      .flatMap(set -> set.stream())
      .map(Holder::value)
      .map(block -> new ItemStack(block))
      .filter(stack -> !stack.isEmpty());
  }

  @Override
  public boolean isSimple() {
    return true;
  }

  @Override
  public IngredientType<?> getType() {
    return TYPE;
  }
}
