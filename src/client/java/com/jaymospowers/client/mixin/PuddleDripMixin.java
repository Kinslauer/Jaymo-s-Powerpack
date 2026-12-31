package com.jaymospowers.client.mixin;

import com.jaymospowers.client.wet.PuddlesClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.DripParticle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Water dripping from a height gathers in a puddle under it (Puddles &amp; Floods' {@code DripParticleMixin}, MIT, pigcart). */
@Mixin(DripParticle.class)
abstract class PuddleDripMixin extends SingleQuadParticle {
	@Shadow
	@Final
	private Fluid type;
	@Unique
	private double jaymospowers$from = Double.NaN;

	private PuddleDripMixin(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite) {
		super(level, x, y, z, sprite);
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void jaymospowers$fallsFrom(CallbackInfo ci) {
		if (Double.isNaN(this.jaymospowers$from)) {
			this.jaymospowers$from = this.y;
		}
	}

	@Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/DripParticle;postMoveUpdate()V"))
	private void jaymospowers$landed(CallbackInfo ci) {
		if (this.onGround && this.type.isSame(Fluids.WATER)) {
			PuddlesClient.dripped(this.level, this.x, this.y, this.z, this.jaymospowers$from - this.y);
		}
	}
}
