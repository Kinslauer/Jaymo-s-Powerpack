package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.registries.PendingIds;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Gives blocks made by a deferred register their id, see {@link PendingIds}. Shared properties get the id each time. */
@Mixin(BlockBehaviour.class)
public abstract class BlockPropertiesMixin {
  @ModifyVariable(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockBehaviour$Properties;effectiveDrops()Ljava/util/Optional;"), argsOnly = true)
  private BlockBehaviour.Properties jaymostinkering$pendingId(BlockBehaviour.Properties properties) {
    ResourceKey<Block> key = PendingIds.current(Registries.BLOCK);
    if (key != null) {
      properties.id = key;
    }
    return properties;
  }
}
