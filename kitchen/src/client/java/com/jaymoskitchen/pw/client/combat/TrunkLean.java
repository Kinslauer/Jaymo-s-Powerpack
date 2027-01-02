package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.client.KneeBend;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A trunk leaning and turning about the hips over feet that stay where they are. The trunk's move goes on the renderer's
 * stack, so that all a body wears and holds comes along ({@link #rotate}); the legs are then set against it
 * ({@link #leg}). Leaning the whole body about its feet instead, as a plank, lifts the soles at one end and sinks them at
 * the other. It can also take a step: the body comes after its feet, one foot planted while the other goes ahead.
 * All in the model's space: pixels, x to the left, y down, ahead is -z.
 */
final class TrunkLean {
	/** The hips over the soles, as the renderer hangs the model (pixels), and below the neck; a leg's length. */
	private static final float HIPS_UP = 1.501F * 16.0F - 12.0F, HIPS = 12.0F, LEG = 12.0F;
	/**
	 * How long a step takes (ticks): the leading foot goes ahead first, the trailing one follows, off the ground by so much before the other
	 * is down, and the body goes between them. Any faster and the shins whip round under the knees.
	 */
	static final float LEAD = 3.2F, STEP = 7.0F, BODY = 5.75F, OVER = 0.7F;
	/** How high the leading foot is lifted, and the trailing one (pixels), for a step this long or longer. */
	private static final float LEAD_LIFT = 1.05F, TRAIL_LIFT = 1.0F, FULL_STEP = 3.0F;
	/** How much of a leg that has to be shorter goes up into the hip ({@link #gives}). */
	private static final float GIVES = 2.0F;
	/** The share of a step at either end in which the foot only goes up, or down. */
	private static final float EARLY = 0.29F;
	/** Half a sole's length: a leg that slants stands on the edge of its foot. */
	private static final float SOLE = 2.0F;
	private static final float LEDGE = 4.0F;

	/** The trunk's turn about the hips, and how far the body is drawn behind and below where it stands. */
	final Quaternionf turn = new Quaternionf();
	float back, sink;
	/** How far ahead of where the hips are each foot has to be, and how far up. */
	float leadAhead, leadUp, trailAhead, trailUp;
	private float far;
	/** How far each knee is bent (radians). */
	float leadKnee, trailKnee;

	/** @param lean forward, and {@code yaw} the right shoulder back (degrees) */
	TrunkLean set(float lean, float yaw) {
		this.turn.rotationY(yaw * Mth.DEG_TO_RAD).rotateX(lean * Mth.DEG_TO_RAD);
		return this;
	}

	/**
	 * The body went {@code ahead} pixels at once, {@code age} ticks ago: it's drawn stepping there. Off or onto a ledge ({@code level}:
	 * how far up or down that took it, pixels) there's no ground for a foot left behind, so the less of a step is drawn.
	 */
	TrunkLean step(float ahead, float level, float age) {
		float far = ahead * (1.0F - smooth(Math.abs(level) / LEDGE));
		if (far <= 0.0F || age >= STEP) {
			return this;
		}
		this.far = far;
		float first = age / LEAD, second = (age - LEAD + OVER) / (STEP - LEAD + OVER);
		float body = smooth(age / BODY), lead = goes(first), trail = goes(second);
		this.back = far * (1.0F - body);
		this.leadAhead = far * (lead - body);
		this.trailAhead = far * (trail - body);
		float lift = Math.min(1.0F, far / FULL_STEP);
		this.leadUp = LEAD_LIFT * lift * arc(first);
		this.trailUp = TRAIL_LIFT * lift * arc(second);
		float planted = Math.min(LEG * 0.9F, Math.abs(age < LEAD ? this.trailAhead : this.leadAhead));
		this.sink = Math.max(0.0F, LEG - Mth.sqrt(LEG * LEG - planted * planted) - SOLE * planted / LEG);
		return this;
	}

	static float smooth(float t) {
		float e = Mth.clamp(t, 0.0F, 1.0F);
		return e * e * (3.0F - 2.0F * e);
	}

	/** How far a foot has gone that far through its step: it's off the ground before it goes anywhere, and there before it's down. */
	private static float goes(float t) {
		return smooth((t - EARLY) / (1.0F - 2.0F * EARLY));
	}

	/**
	 * How far the hip of a leg goes up that has to be {@code less} shorter (pixels): a straight leg folds very far for the least lift of its
	 * foot, so the first of it is the hip's. Never as much as {@link #GIVES}, and for a step about a pixel.
	 */
	static float gives(float less) {
		return less <= 0.0F ? 0.0F : less * GIVES / (less + GIVES);
	}

	private static float arc(float t) {
		return t <= 0.0F || t >= 1.0F ? 0.0F : Mth.square(Mth.sin(t * Mth.PI));
	}

	/** On the stack once the body faces its way (at its feet, ahead is -z, y up). {@code pixel}: a model pixel there (blocks). */
	void rotate(PoseStack poseStack, float pixel) {
		float hips = HIPS_UP * pixel;
		poseStack.translate(0.0F, hips - this.sink * pixel, this.back * pixel);
		// (the model hangs upside down off the stack: its x and y are the other way)
		poseStack.rotate(new Quaternionf(-this.turn.x, -this.turn.y, this.turn.z, this.turn.w));
		poseStack.translate(0.0F, -hips, 0.0F);
	}

	/**
	 * A leg, as it stood before the trunk moved, set so that its foot comes out there again under the leaning trunk, or on its
	 * step, the knee bent as far as that takes. The bend itself is drawn by {@link #fold}.
	 */
	void leg(ModelPart leg, boolean leads) {
		float bend = 0.0F, up = 0.0F;
		if (this.far > 0.0F) {
			float out = LEG * Mth.sin(leg.xRot) - (leads ? this.leadAhead : this.trailAhead);
			float down = LEG * Mth.cos(leg.xRot) - this.sink - (leads ? this.leadUp : this.trailUp);
			float flat = Math.abs(Mth.sin(leg.xRot)), thigh = leg.xRot;
			float planted = Math.max(0.0F, Math.abs(out) / LEG - flat), lifted = Math.min(1.0F, (leads ? this.leadUp : this.trailUp) * 2.0F), edge = planted;
			for (int i = 0; i < 3; i++) {
				// (the shin's slant takes the foot onto its edge, and that is what stands on the ground)
				float y = down - SOLE * edge;
				up = gives(LEG - Mth.sqrt(out * out + y * y));
				y += up;
				bend = 2.0F * (float) Math.acos(Math.min(1.0F, Mth.sqrt(out * out + y * y) / LEG));
				thigh = (float) Math.atan2(out, y) - bend * 0.5F;
				edge = Mth.lerp(lifted, planted, Math.max(0.0F, Math.abs(Mth.sin(thigh + bend)) - flat));
			}
			leg.xRot = thigh;
			leg.y -= up;
		}
		if (leads) {
			this.leadKnee = bend;
		} else {
			this.trailKnee = bend;
		}
		Quaternionf against = new Quaternionf(this.turn).conjugate();
		Vector3f at = against.transform(new Vector3f(leg.x, leg.y - HIPS, leg.z));
		leg.x = at.x;
		leg.y = at.y + HIPS;
		leg.z = at.z;
		turn(leg, against.mul(turn(leg)));
	}

	/** The last thing before the model is drawn: the knees of a step (straight again after, {@link KneeBend#restore}). */
	void fold(ModelPart lead, ModelPart trail) {
		if (this.far > 0.0F) {
			KneeBend.bend(lead, this.leadKnee);
			KneeBend.bend(trail, this.trailKnee);
		}
	}

	/** The head goes on looking where it looked: most of the lean is taken off it again. */
	void head(ModelPart head, float share) {
		Quaternionf against = new Quaternionf().slerp(new Quaternionf(this.turn).conjugate(), share);
		turn(head, against.mul(turn(head)));
	}

	static Quaternionf turn(ModelPart part) {
		return read(part, new Quaternionf());
	}

	static Quaternionf read(ModelPart part, Quaternionf into) {
		return into.rotationZYX(part.zRot, part.yRot, part.xRot);
	}

	/** Worked on by the render thread, for every body it draws. */
	private static final Vector3f ANGLES = new Vector3f();

	static void turn(ModelPart part, Quaternionf to) {
		Vector3f angles = to.normalize().getEulerAnglesZYX(ANGLES);
		part.xRot = angles.x;
		part.yRot = angles.y;
		part.zRot = angles.z;
	}
}
