package com.jaymostinkering.neo.data.tags;

import com.jaymostinkering.neo.common.data.ExistingFileHelper;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.PackOutput;
import net.minecraft.tags.TagBuilder;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Item tag provider that can copy block tags into item tags, as Minecraft's was before item and block tags were
 * written by one provider. The copies are made once the block tag provider has filled its tags.
 */
public abstract class ItemTagsProvider extends IntrinsicHolderTagsProvider<Item> {
  private final CompletableFuture<TagLookup<Block>> blockTags;
  private final Map<TagKey<Block>, TagKey<Item>> tagsToCopy = new HashMap<>();

  @SuppressWarnings("deprecation")
  public ItemTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider, CompletableFuture<TagLookup<Block>> blockTags, String modId, @Nullable ExistingFileHelper existingFileHelper) {
    super(output, Registries.ITEM, lookupProvider, item -> item.builtInRegistryHolder().key(), modId, existingFileHelper);
    this.blockTags = blockTags;
  }

  @SuppressWarnings("deprecation")
  public ItemTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider, CompletableFuture<TagLookup<Item>> parentProvider, CompletableFuture<TagLookup<Block>> blockTags, String modId, @Nullable ExistingFileHelper existingFileHelper) {
    super(output, Registries.ITEM, lookupProvider, parentProvider, item -> item.builtInRegistryHolder().key(), modId, existingFileHelper);
    this.blockTags = blockTags;
  }

  /** Fills the item tag with the entries of the block tag */
  protected void copy(TagKey<Block> blockTag, TagKey<Item> itemTag) {
    tagsToCopy.put(blockTag, itemTag);
  }

  @Override
  protected CompletableFuture<HolderLookup.Provider> createContentsProvider() {
    return super.createContentsProvider().thenCombine(blockTags, (registries, blockLookup) -> {
      tagsToCopy.forEach((blockTag, itemTag) -> {
        TagBuilder itemBuilder = getOrCreateRawBuilder(itemTag);
        TagBuilder blockBuilder = blockLookup.apply(blockTag).orElseThrow(() -> new IllegalStateException("Missing block tag " + blockTag.location()));
        blockBuilder.build().forEach(itemBuilder::add);
      });
      return registries;
    });
  }

  @Override
  public CompletableFuture<?> run(CachedOutput cache) {
    return super.run(cache);
  }
}
