package com.jaymospowers.client.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.jaymospowers.client.power.nanite.look.SlipCamera;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The third-person camera looks past what you slip through, and eases in to it (see SlipCamera). */
@Mixin(Camera.class)
public abstract class SlipCameraMixin {
	@Shadow
	private @Nullable Entity entity;

	@Shadow
	private Vec3 position;

	@Shadow
	private float getMaxZoom(final float max) {
		throw new AssertionError();
	}

	/** How far back it wanted to go (the game cuts its own copy down as it goes, so it's kept from the start). */
	@Unique
	private float nanotech$wanted;

	@Inject(method = "getMaxZoom", at = @At("HEAD"))
	private void nanotech$lookPast(final float max, final CallbackInfoReturnable<Float> cir) {
		this.nanotech$wanted = max;
		SlipCamera.begin(this.entity, this.position);
		com.jaymospowers.client.power.nanite.look.SwingCamera.before(this.position, max);
	}

	@ModifyReturnValue(method = "getMaxZoom", at = @At("RETURN"))
	private float nanotech$ease(final float zoom) {
		final float wanted = this.nanotech$wanted;
		return SlipCamera.end(zoom, () -> this.getMaxZoom(wanted));
	}
}
