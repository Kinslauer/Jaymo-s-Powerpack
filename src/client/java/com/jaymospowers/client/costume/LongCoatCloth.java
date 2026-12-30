package com.jaymospowers.client.costume;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * The long coat's skirts (tools/costume_gen/cuts.py: coat_back, coat_right and coat_left, each a chain of strips) moving as
 * cloth: they hang straight down however the body leans, part before a striding leg, stream behind a run, swing out of a
 * turn and lift in a fall. The bends are {@link ClothCape}'s, the same small spring per wearer the capes use.
 */
final class LongCoatCloth {
	/** How much of the cape's own streaming the back takes (a coat is heavier), and of a leg's swing back and forward. */
	private static final float STREAM = 0.6F, LEG_BACK = 0.7F, LEG_FRONT = 0.9F;
	/** How much of the spring's bends the strips take: the back's pitch, the fronts' (the other way), and everyone's roll. */
	private static final float BEND_BACK = 0.8F, BEND_FRONT = 0.55F, ROLL = 0.6F;
	/** The fronts blow open by this much of what the back streams, at most this far (radians each side). */
	private static final float OPEN = 0.3F, OPEN_MAX = 0.4F;
	/** The furthest one front strip bends forward from the one above (radians). */
	private static final float FRONT_BEND_MAX = 0.35F;
	/** A running coat's hem flutters this far (radians a strip). */
	private static final float FLUTTER = 0.05F;
	/** The furthest the coat counters the body's lean to hang straight (radians: a crouch, not a dive). */
	private static final float UPRIGHT_MAX = 0.7F;
	/** Crouched, the waist is lower than the skirts are long: the last strips turn out along the ground, this much each (radians). */
	private static final float SPREAD = 0.6F;
	private static final int SPREAD_STRIPS = 2;

	private final ModelPart back, right, left;

	private LongCoatCloth(ModelPart body) {
		this.back = body.getChild("coat_back");
		this.right = body.getChild("coat_right");
		this.left = body.getChild("coat_left");
	}

	/** The coat's skirts on {@code body}, or null if this model has none. */
	static @Nullable LongCoatCloth of(ModelPart body) {
		return body.hasChild("coat_back") ? new LongCoatCloth(body) : null;
	}

	ModelPart[] parts() {
		return new ModelPart[] {this.back, this.right, this.left};
	}

	/** Poses them for the wearer in {@code state}, once the body and legs are posed ({@code caped}: a cape hangs over the back). */
	void pose(AvatarRenderState state, ModelPart body, ModelPart rightLeg, ModelPart leftLeg, boolean caped) {
		float upright = -Mth.clamp(body.xRot, -UPRIGHT_MAX, UPRIGHT_MAX);
		float stream = Math.max(0.0F, (state.capeLean / 2.0F + state.capeFlap) * Mth.DEG_TO_RAD);
		float behind = Math.max(0.0F, Math.max(rightLeg.xRot, leftLeg.xRot)) * LEG_BACK;
		// (under a cape the back stays under it, and hangs in one piece: the cape's strips are what's seen)
		this.back.xRot += upright + (caped ? stream * STREAM : Math.max(stream * STREAM, behind));
		this.back.zRot += state.capeLean2 / 2.0F * Mth.DEG_TO_RAD * 0.5F;
		float open = Math.min(OPEN_MAX, stream * OPEN);
		this.right.xRot += upright + Math.min(0.0F, rightLeg.xRot) * LEG_FRONT;
		this.left.xRot += upright + Math.min(0.0F, leftLeg.xRot) * LEG_FRONT;
		this.right.zRot += open;
		this.left.zRot -= open;
		int strips = 1;
		for (ModelPart part = this.back; part.hasChild("next"); part = part.getChild("next")) {
			strips++;
		}
		boolean cloth = !caped && strips <= ClothCape.MAX_STRIPS && ClothCape.sample(state, strips, 1) >= 0.0F;
		float pace = Math.min(1.0F, state.walkAnimationSpeed) * FLUTTER;
		ModelPart b = this.back, r = this.right, l = this.left;
		for (int i = 1; i < strips; i++) {
			b = b.getChild("next");
			r = r.getChild("next");
			l = l.getChild("next");
			float pitch = cloth ? ClothCape.REL_PITCH[i] : 0.0F, roll = cloth ? ClothCape.REL_ROLL[i] * ROLL : 0.0F;
			float spread = state.isCrouching && i >= strips - SPREAD_STRIPS ? SPREAD : 0.0F;
			b.xRot = spread + pitch * BEND_BACK + (cloth ? pace * Mth.sin(state.walkAnimationPos * 1.3F - i * 0.9F) : 0.0F);
			b.zRot = roll;
			float forward = Mth.clamp(-pitch * BEND_FRONT, -FRONT_BEND_MAX, 0.0F) - spread;
			r.xRot = forward;
			l.xRot = forward;
			r.zRot = roll;
			l.zRot = roll;
		}
	}
}
