package com.jaymostinkering.mixin.client;

import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import slimeknights.tconstruct.tools.client.ModifierClientEvents;

/** Applies Tinkers' zoom modifiers to the player's field of view scale. NeoForge had an event for this. */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerFovMixin {
  @Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true)
  private void jaymostinkering$zoom(boolean firstPerson, float effectScale, CallbackInfoReturnable<Float> cir) {
    cir.setReturnValue(ModifierClientEvents.handleZoom((AbstractClientPlayer) (Object) this, cir.getReturnValueF(), effectScale));
  }
}
