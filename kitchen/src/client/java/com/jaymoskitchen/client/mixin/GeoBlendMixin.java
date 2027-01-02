package com.jaymoskitchen.client.mixin;

import com.geckolib.animation.AnimationProcessor;
import com.geckolib.animation.state.AnimationPoint;
import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.animation.state.ControllerState;
import com.geckolib.animation.object.EasingType;
import com.jaymoskitchen.client.footing.GeoFooting;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A move that starts or ends over another animation is blended from and to what that one has the bone at. GeckoLib blends
 * both to the model's bind pose, so a walking mob's limbs snapped out of the walk as it struck and back into it after.
 * Only for the mobs {@link GeoFooting} looks after: dragons and everything else blend as they did.
 */
@Mixin(AnimationProcessor.class)
abstract class GeoBlendMixin {
	/** The last blend looked at, and the same without one: asked for every axis of every bone. */
	@Unique
	private static @Nullable ControllerState jaymoskitchen$blending, jaymoskitchen$plain;

	@Inject(method = "findResetPointValue", at = @At("HEAD"), cancellable = true)
	private static void jaymoskitchen$blend(BoneSnapshot bone, ControllerState state, AnimationPoint animation, int index, AnimationPoint.Transform transform,
		AnimationPoint.Axis axis, EasingType easing, CallbackInfoReturnable<Float> cir) {
		if (state.additive() || state.transitionTicks() <= 0 || easing != null && easing != EasingType.LINEAR || !GeoFooting.blends(state.renderState())) {
			return;
		}
		if (jaymoskitchen$blending != state) {
			jaymoskitchen$blending = state;
			jaymoskitchen$plain = new ControllerState(state.animationPoint(), null, -1.0, 0, false, state.easingOverride(), state.renderState(), state.queryValues());
		}
		float own = AnimationProcessor.findAnimationPointValue(bone, jaymoskitchen$plain, animation, null, index, transform, axis, null);
		// (what the animations under this one have set the bone to)
		float under = switch (transform) {
			case SCALE -> axis == AnimationPoint.Axis.X ? bone.getScaleX() : axis == AnimationPoint.Axis.Y ? bone.getScaleY() : bone.getScaleZ();
			case ROTATION -> axis == AnimationPoint.Axis.X ? bone.getRotX() : axis == AnimationPoint.Axis.Y ? bone.getRotY() : bone.getRotZ();
			case TRANSLATION -> axis == AnimationPoint.Axis.X ? bone.getTranslateX() : axis == AnimationPoint.Axis.Y ? bone.getTranslateY() : bone.getTranslateZ();
		};
		if (transform == AnimationPoint.Transform.ROTATION) {
			own = under + (float) Math.IEEEremainder(own - under, Mth.TWO_PI);
		}
		float done = (float) Math.min(1.0, state.transitionTime() / (state.transitionTicks() / 20.0));
		// at its first key it's starting, anywhere else it's ending
		cir.setReturnValue(animation.animTime() <= 0.0 ? Mth.lerp(done, under, own) : Mth.lerp(done, own, under));
	}
}
