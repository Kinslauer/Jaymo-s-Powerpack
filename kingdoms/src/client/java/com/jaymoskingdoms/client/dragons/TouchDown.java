package com.jaymoskingdoms.client.dragons;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.state.AnimationPoint;
import com.geckolib.animation.state.ControllerState;
import com.geckolib.cache.animation.Animation;
import com.geckolib.cache.animation.BoneAnimation;
import com.geckolib.cache.animation.Keyframe;
import com.geckolib.constant.DataTickets;
import com.jaymoskingdoms.dragons.WindDragon;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * Saint's "landed" animations begin up in the air, the dragon still coming down, but are played from the moment it's down:
 * it hopped back up as it landed. They're played from where the body first is as low as it ends instead. Only when they're
 * played from: the animations are as Saint made them.
 */
final class TouchDown {
	private static final String LANDED = ".landed", HEIGHT = "heightController";
	/** How far into each animation the body is down (seconds), worked out as it's first played; nothing for any other. */
	private static final Map<Animation, Double> DOWN = new WeakHashMap<>();

	private TouchDown() {
	}

	/** From {@code extractRenderState}, after {@link PoseCarry#settle}, which tells a start by its first key. */
	static <T extends WindDragon & GeoEntity> void skip(T dragon, LivingEntityRenderState state) {
		ControllerState[] states = state.getGeckolibData(DataTickets.ANIMATION_CONTROLLER_STATES);
		AnimationController<?> move = dragon.getAnimatableInstanceCache().getManagerForId(dragon.getId()).getAnimationControllers().get("move");
		if (states != null && move != null) {
			skip(move, states);
		}
	}

	/** {@code states}: what the controllers have come to this frame, {@code move} among them. */
	static void skip(AnimationController<?> move, ControllerState[] states) {
		AnimationPoint at = move.getCurrentAnimationPoint();
		if (at == null) {
			return;
		}
		double down = DOWN.computeIfAbsent(at.animation(), TouchDown::down);
		if (down <= 0.0 || at.animTime() >= down) {
			return;
		}
		for (int i = 0; i < states.length; i++) {
			ControllerState state = states[i];
			if (state.animationPoint() == at && !(state.transitionTime() >= 0.0 && state.prevAnimationPoint() == null)) {
				// (it waits at its first key while it's blended in)
				boolean blends = move.isTransitioning();
				double now = move.getCurrentTimelineTime();
				if (!blends && move.getTimeline() != null && now - move.getTimeline().getAnimationStage(now).startTime() < down) {
					// (from here on its own clock is past it; drawn again at the same moment it already is)
					move.setTimelineTime(now + down);
				}
				AnimationPoint from = AnimationPoint.createFor(at.animation(), at.easingOverride(), at.loopType(), blends ? down : at.animTime() + down);
				states[i] = new ControllerState(from, state.prevAnimationPoint(), state.transitionTime(), state.transitionTicks(), state.additive(), state.easingOverride(),
					state.renderState(), state.queryValues());
			}
		}
	}

	private static double down(Animation animation) {
		if (animation.name().endsWith(LANDED)) {
			for (BoneAnimation bone : animation.boneAnimations()) {
				Keyframe[] heights = bone.positionKeyFrames().yKeyframes();
				if (!bone.boneName().equals(HEIGHT) || heights.length == 0) {
					continue;
				}
				for (Keyframe height : heights) {
					if (height.endValue().isMutable()) {
						return 0.0;
					}
				}
				double ends = heights[heights.length - 1].endValue().get(null);
				for (Keyframe height : heights) {
					if (height.endValue().get(null) <= ends) {
						return height.startTime();
					}
				}
			}
		}
		return 0.0;
	}
}
