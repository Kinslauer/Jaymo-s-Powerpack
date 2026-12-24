package com.jaymostinkering.mixin.item;

import com.jaymostinkering.neo.common.extensions.IItemExtension;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Swaps a dropped {@link IItemExtension} item for its own entity as it joins the level */
@Mixin(ServerLevel.class)
public abstract class ServerLevelItemEntityMixin {
  @ModifyVariable(method = "addEntity", at = @At("HEAD"), argsOnly = true)
  private Entity jaymostinkering$customItemEntity(Entity entity) {
    if (entity.getClass() == ItemEntity.class) {
      ItemStack stack = ((ItemEntity) entity).getItem();
      if (stack.getItem() instanceof IItemExtension extension && extension.hasCustomEntity(stack)) {
        Entity custom = extension.createEntity((ServerLevel) (Object) this, entity, stack);
        if (custom != null) {
          entity.discard();
          return custom;
        }
      }
    }
    return entity;
  }
}
