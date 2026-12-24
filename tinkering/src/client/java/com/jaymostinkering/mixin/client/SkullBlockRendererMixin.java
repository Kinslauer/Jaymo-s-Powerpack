package com.jaymostinkering.mixin.client;

import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.object.skull.SkullModelBase;
import net.minecraft.client.renderer.blockentity.SkullBlockRenderer;
import net.minecraft.world.level.block.SkullBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import slimeknights.tconstruct.world.TinkerHeadType;
import slimeknights.tconstruct.world.client.SkullModelHelper;

/** Gives Tinkers' mob heads a model wherever vanilla draws a head: placed, worn and in the inventory */
@Mixin(SkullBlockRenderer.class)
public abstract class SkullBlockRendererMixin {
  @Inject(method = "createModel", at = @At("HEAD"), cancellable = true)
  private static void jaymostinkering$tinkerHeads(EntityModelSet modelSet, SkullBlock.Type type, CallbackInfoReturnable<SkullModelBase> cir) {
    if (type instanceof TinkerHeadType head) {
      cir.setReturnValue(SkullModelHelper.createModel(modelSet, head));
    }
  }
}
