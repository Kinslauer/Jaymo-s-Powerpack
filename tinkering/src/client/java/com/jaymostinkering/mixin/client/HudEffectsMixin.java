package com.jaymostinkering.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import slimeknights.tconstruct.library.TinkerEffects;
import slimeknights.tconstruct.tools.client.HelmetChargingIcon;

/** Fills the icon of a charging helmet as it charges */
@Mixin(Hud.class)
public abstract class HudEffectsMixin {
  @WrapOperation(method = "extractEffects", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIIII)V"))
  private void jaymostinkering$helmetCharging(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier sprite, int x, int y, int width, int height, int color, Operation<Void> original, @Local MobEffectInstance instance) {
    if (instance.is(TinkerEffects.helmetCharging)) {
      // the icon does not blink as time runs out, since that is when it is full
      original.call(graphics, pipeline, sprite, x, y, width, height, -1);
      HelmetChargingIcon.extractBar(graphics, pipeline, instance, x, y);
    } else {
      original.call(graphics, pipeline, sprite, x, y, width, height, color);
    }
  }
}
