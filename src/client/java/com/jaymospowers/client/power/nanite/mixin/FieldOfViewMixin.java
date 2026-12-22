package com.jaymospowers.client.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** On thrusters, the view widens a little with how fast you're actually flying (instead of with sprinting), and so it does swinging on the grapple arm. */
@Mixin(AbstractClientPlayer.class)
public abstract class FieldOfViewMixin {
	@ModifyReturnValue(method = "getFieldOfViewModifier", at = @At("RETURN"))
	private float nanotech$thrustSpeedView(final float original, final boolean firstPerson, final float effectScale) {
		final AbstractClientPlayer player = (AbstractClientPlayer) (Object) this;
		if (com.jaymospowers.power.nanite.form.ThrustRules.flying(player) && !player.isUsingItem()) {
			// on thrusters: wider the faster you fly, most of it on the boosters
			final Vec3 motion = player.getDeltaMovement();
			final float power = com.jaymospowers.power.nanite.form.ThrustRules.power(motion.length());
			final float wide = 1.0F + 0.05F * Math.min(power, 1.0F) + 0.1F * Math.max(power - 1.0F, 0.0F);
			return Mth.lerp(effectScale, 1.0F, wide);
		}
		if (player.isLocalPlayer() && !player.isUsingItem()
			&& (com.jaymospowers.power.nanite.form.GrappleRules.flying || com.jaymospowers.power.nanite.form.GrappleRules.grappling(player))) {
			// swinging on the grapple arm's strand, and flying on from it: wider the faster you go
			final float fast = (float) Math.clamp((player.getDeltaMovement().length() - 0.6) / 1.6, 0.0, 1.0);
			return original * Mth.lerp(effectScale, 1.0F, 1.0F + 0.13F * fast);
		}
		return original;
	}
}
