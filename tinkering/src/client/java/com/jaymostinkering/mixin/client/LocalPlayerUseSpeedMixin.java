package com.jaymostinkering.mixin.client;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import slimeknights.tconstruct.tools.ToolClientEvents;

/**
 * Lets Tinkers' use speed attribute and tool stat change how far using an item slows the walk. NeoForge had a movement
 * input event for this; here the game's own slow-down is scaled where it is read.
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerUseSpeedMixin {
  @Inject(method = "itemUseSpeedMultiplier", at = @At("RETURN"), cancellable = true)
  private void jaymostinkering$useItemSpeed(CallbackInfoReturnable<Float> cir) {
    cir.setReturnValue(ToolClientEvents.useItemSpeed((LocalPlayer) (Object) this, cir.getReturnValueF()));
  }
}
