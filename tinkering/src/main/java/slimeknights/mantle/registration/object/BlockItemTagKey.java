package slimeknights.mantle.registration.object;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/** Object wrapping tag keys for a block that is {@link net.minecraft.data.tags.ItemTagsProvider#copy(TagKey, TagKey) copied} to an item tag. */
public record BlockItemTagKey(TagKey<Block> block, TagKey<Item> item) {
  /** Creates both tags at once */
  public static BlockItemTagKey create(Identifier id) {
    return new BlockItemTagKey(TagKey.create(Registries.BLOCK, id), TagKey.create(Registries.ITEM, id));
  }
}
