package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.registries.PendingIds;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Gives items made by a deferred register their id, see {@link PendingIds}. Mantle shares one properties object
 * between many items, so the id is set every time. Block items take the block's name, as they did before 1.21.2.
 */
@Mixin(Item.class)
public abstract class ItemPropertiesMixin {
  @ModifyVariable(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/Item$Properties;effectiveDescriptionId()Ljava/lang/String;"), argsOnly = true)
  private Item.Properties jaymostinkering$pendingId(Item.Properties properties) {
    ResourceKey<Item> key = PendingIds.current(Registries.ITEM);
    if (key != null) {
      properties.id = key;
      if ((Object) this instanceof BlockItem) {
        if (properties.descriptionId == Item.Properties.ITEM_DESCRIPTION_ID) {
          properties.descriptionId = Item.Properties.BLOCK_DESCRIPTION_ID;
        }
      } else if (properties.descriptionId == Item.Properties.BLOCK_DESCRIPTION_ID) {
        properties.descriptionId = Item.Properties.ITEM_DESCRIPTION_ID;
      }
    }
    return properties;
  }
}
