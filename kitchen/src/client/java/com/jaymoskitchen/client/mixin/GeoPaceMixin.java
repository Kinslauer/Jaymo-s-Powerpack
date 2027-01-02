package com.jaymoskitchen.client.mixin;

import com.geckolib.animatable.GeoAnimatable;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.state.AnimationPoint;
import com.geckolib.model.GeoModel;
import com.geckolib.renderer.base.GeoRenderState;
import com.jaymoskitchen.client.footing.GeoFooting;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** A GeckoLib mob's walk is played at the pace it goes over the ground (GeoFooting); one that sets its own speed keeps it. */
@Mixin(AnimationController.class)
abstract class GeoPaceMixin {
	@Shadow
	protected AnimationPoint animationPoint;

	@ModifyExpressionValue(method = "checkControllerState", at = @At(value = "FIELD", target = "Lcom/geckolib/animation/AnimationController;animationSpeed:D", opcode = Opcodes.GETFIELD, ordinal = 0))
	private double jaymoskitchen$pace(double speed, GeoAnimatable animatable, GeoRenderState renderState, AnimatableManager<?> manager, GeoModel<?> model) {
		return this.animationPoint == null ? speed : GeoFooting.rate(animatable, this.animationPoint.animation(), speed);
	}
}
