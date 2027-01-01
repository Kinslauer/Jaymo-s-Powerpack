package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.FleshTable;
import com.jaymospowers.test.flesh.Recorder;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Test-only: which entity each render state is of, and whose drawing is being submitted. */
@Mixin(EntityRenderDispatcher.class)
abstract class DispatcherMixin {
	@Inject(method = "extractEntity", at = @At("RETURN"))
	private void flesh$read(final Entity entity, final float partialTicks, final CallbackInfoReturnable<EntityRenderState> cir) {
		Recorder.STATES.put(cir.getReturnValue(), entity);
		FleshTable.read(entity, cir.getReturnValue());
	}

	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private void flesh$shown(final Entity entity, final Frustum frustum, final double x, final double y, final double z, final float partialTicks,
		final CallbackInfoReturnable<Boolean> cir) {
		if (Recorder.HIDDEN.contains(entity.getId())) {
			cir.setReturnValue(false);
		} else if (Recorder.WATCHED.contains(entity.getId())) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "submit", at = @At("HEAD"))
	private void flesh$start(final CallbackInfo ci, @Local(argsOnly = true) final EntityRenderState state) {
		Recorder.drawing(state);
	}

	@Inject(method = "submit", at = @At("RETURN"))
	private void flesh$end(final CallbackInfo ci) {
		Recorder.drawn();
	}
}
