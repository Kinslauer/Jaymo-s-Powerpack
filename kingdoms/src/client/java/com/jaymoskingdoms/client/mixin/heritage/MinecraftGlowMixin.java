package com.jaymoskingdoms.client.mixin.heritage;

import com.jaymoskingdoms.client.DeepSense;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** (0.7.106) What a sneaking Deepborn senses through the walls is outlined on their screen alone ({@link DeepSense}); so is what a Stoneborn's Seismic Sense felt, and what a Smoke Screen or Siege Mark showed ({@code ScreenGlowClient}). */
@Mixin(Minecraft.class)
abstract class MinecraftGlowMixin {
	@Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$deepSense(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (DeepSense.senses(entity) || com.jaymoskingdoms.client.StoneSenseClient.senses(entity)
			|| com.jaymoskingdoms.client.ScreenGlowClient.glows(entity) || com.jaymoskingdoms.client.MarshalStaffClient.glows(entity)) {
			cir.setReturnValue(true);
		}
	}
}
