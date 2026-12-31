package com.jaymoskingdoms.client.mixin;

import com.jaymoskingdoms.monsters.WetCreepers;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A soaked creeper ({@link WetCreepers}) looks drenched: darker, a little grey-blue, as wet leaves go. */
@Mixin(LivingEntityRenderer.class)
abstract class WetCreeperTintMixin {
	/** Whether the creeper being drawn is soaked. */
	@Unique
	private static final RenderStateDataKey<Boolean> SOAKED = RenderStateDataKey.create(() -> "jaymoskingdoms:soaked_creeper");
	/** Its colour soaked (ARGB, multiplied over its skin). */
	@Unique
	private static final int DRENCHED = 0xFF8C9AA0;

	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskingdoms$soaked(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		state.setData(SOAKED, entity instanceof Creeper creeper && WetCreepers.soaked(creeper) ? Boolean.TRUE : null);
	}

	@Inject(method = "getModelTint", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$drenched(LivingEntityRenderState state, CallbackInfoReturnable<Integer> cir) {
		if (state.getData(SOAKED) != null) {
			cir.setReturnValue(net.minecraft.util.ARGB.multiply(cir.getReturnValueI(), DRENCHED));
		}
	}
}
