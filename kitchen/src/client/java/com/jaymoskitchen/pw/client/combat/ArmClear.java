package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.client.PoseTakeover;
import com.jaymoskitchen.pw.client.PosedCopy;
import com.jaymoskitchen.pw.client.power.wind.CombatAnimCompat;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.PlayerModelType;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * No arm goes through its own chest or head. The poses turn the arms and the trunk each by themselves, and where the two
 * meet an arm could pass through the ribs. Once everything has posed a person, an arm that is inside them is swung about its
 * shoulder, outward or ahead, whichever is nearer, just until it's out. One that isn't is never touched, nor is a body whose
 * hands have to be at one spot (on somebody, on a ledge: {@link PoseTakeover#posedOtherwise}). It's only the drawing.
 */
public final class ArmClear {
	/** This deep (pixels) is a sleeve against a shirt. */
	static final float GRAZE = 0.35F;
	/** The furthest an arm is swung, and how finely that's looked for (radians). */
	private static final float MOST = 70.0F * Mth.DEG_TO_RAD, LOOK = 5.0F * Mth.DEG_TO_RAD;
	/** Where along the arm it counts, against the chest and the head (pixels from the shoulder it turns about): above, it's the joint; and its end. */
	private static final float[] FROM = {2.0F, 3.0F};
	private static final float TO = 10.0F;
	/** The middle of the chest and of the head, and their half sizes. */
	private static final float[][] BOXES = {{0, 6, 0, 4, 6, 2}, {0, -4, 0, 4, 4, 4}};

	private ArmClear() {
	}

	/** The last of the poses. */
	public static void apply(Model<?> model, Object renderState) {
		if (!(model instanceof HumanoidModel<?> person) || !(renderState instanceof LivingEntityRenderState state) || state.isBaby || state.deathTime > 0.0F
			|| PosedCopy.of(person) || CombatAnimCompat.firstPersonPass(state)) {
			return;
		}
		if (state.getData(BashPose.KEY) == null
			&& (state instanceof AvatarRenderState avatar ? PoseTakeover.posedOtherwise(avatar) : PoseTakeover.mobPosedOtherwise(state))) {
			return;
		}
		boolean slim = state instanceof AvatarRenderState avatar && avatar.skin != null && avatar.skin.model() == PlayerModelType.SLIM;
		clear(person.head, person.body, person.rightArm, 1, slim);
		clear(person.head, person.body, person.leftArm, -1, slim);
	}

	/** {@code side}: 1 the right arm, -1 the left. */
	static void clear(ModelPart head, ModelPart body, ModelPart arm, int side, boolean slim) {
		Probe probe = new Probe(head, body, arm, side, slim);
		if (probe.depth(null, 0.0F) <= GRAZE) {
			return;
		}
		Vector3f along = probe.arm.transform(new Vector3f(0, 1, 0));
		Vector3f out = toward(along, -side, 0, 0), ahead = toward(along, 0, 0.5F, -1);
		float byOut = probe.least(out), byAhead = probe.least(ahead);
		// nearer one way, mostly that way, so the arm never flips from one way out to the other
		float o = byAhead * byAhead * byAhead, a = byOut * byOut * byOut;
		Vector3f way = new Vector3f(out).mul(o).add(ahead.mul(a, new Vector3f())).normalize();
		float by = probe.least(way);
		if (by >= MOST) {
			way = byOut <= byAhead ? out : ahead;
			by = Math.min(byOut, byAhead);
		}
		if (by < MOST) {
			TrunkLean.turn(arm, new Quaternionf().rotationAxis(by, way).mul(TrunkLean.turn(arm)));
		}
	}

	/** What to turn about to bring an arm that points {@code along} toward a direction. */
	private static Vector3f toward(Vector3f along, float x, float y, float z) {
		Vector3f about = new Vector3f(along).cross(x, y, z);
		return about.lengthSquared() < 1.0E-4F ? about.set(1, 0, 0) : about.normalize();
	}

	/** An arm among the chest and the head it might be in. */
	private static final class Probe {
		final Quaternionf arm;
		private final Vector3f shoulder;
		private final float middle, half;
		/** Each box's own axes and its middle; and the arm's axes. */
		private final Vector3f[][] axes = new Vector3f[2][];
		private final Vector3f[] at = new Vector3f[2];
		private final Vector3f[] own = {new Vector3f(), new Vector3f(), new Vector3f()};
		private final Quaternionf swung = new Quaternionf();
		private final Vector3f apart = new Vector3f(), axis = new Vector3f();

		Probe(ModelPart head, ModelPart body, ModelPart arm, int side, boolean slim) {
			this.arm = TrunkLean.turn(arm);
			this.shoulder = new Vector3f(arm.x, arm.y, arm.z);
			// (an arm reaches a pixel in from its shoulder, and three out, or two)
			this.middle = side * (slim ? -0.5F : -1.0F);
			this.half = slim ? 1.5F : 2.0F;
			ModelPart[] parts = {body, head};
			for (int b = 0; b < 2; b++) {
				Quaternionf turn = TrunkLean.turn(parts[b]);
				this.axes[b] = new Vector3f[] {turn.transform(new Vector3f(1, 0, 0)), turn.transform(new Vector3f(0, 1, 0)), turn.transform(new Vector3f(0, 0, 1))};
				this.at[b] = turn.transform(new Vector3f(BOXES[b][0], BOXES[b][1], BOXES[b][2])).add(parts[b].x, parts[b].y, parts[b].z);
			}
		}

		/** The least turn about {@code way} that brings the arm out, or {@link #MOST}. */
		float least(Vector3f way) {
			float to = LOOK;
			while (to < MOST && depth(way, to) > GRAZE) {
				to += LOOK;
			}
			if (to >= MOST) {
				return MOST;
			}
			float from = to - LOOK;
			for (int i = 0; i < 7; i++) {
				float half = (from + to) * 0.5F;
				if (depth(way, half) > GRAZE) {
					from = half;
				} else {
					to = half;
				}
			}
			return to;
		}

		/** How deep the arm, turned by {@code by} about {@code way}, is in the chest or the head (pixels): how far it'd have to be moved to part them. */
		float depth(@Nullable Vector3f way, float by) {
			this.swung.set(this.arm);
			if (way != null) {
				this.swung.identity().rotationAxis(by, way).mul(this.arm);
			}
			this.swung.transform(this.own[0].set(1, 0, 0));
			this.swung.transform(this.own[1].set(0, 1, 0));
			this.swung.transform(this.own[2].set(0, 0, 1));
			return Math.max(in(0), in(1));
		}

		private float in(int box) {
			this.apart.set(this.shoulder).fma(this.middle, this.own[0]).fma((FROM[box] + TO) * 0.5F, this.own[1]).sub(this.at[box]);
			float least = Float.MAX_VALUE;
			for (int i = 0; i < 3 && least > 0.0F; i++) {
				least = Math.min(least, Math.min(over(box, this.own[i]), over(box, this.axes[box][i])));
				for (int j = 0; j < 3; j++) {
					this.own[i].cross(this.axes[box][j], this.axis);
					if (this.axis.lengthSquared() > 1.0E-4F) {
						least = Math.min(least, over(box, this.axis.normalize()));
					}
				}
			}
			return Math.max(0.0F, least);
		}

		/** How much the two overlap seen along {@code axis}. */
		private float over(int box, Vector3f axis) {
			Vector3f[] its = this.axes[box];
			float[] half = BOXES[box];
			return this.half * Math.abs(axis.dot(this.own[0])) + (TO - FROM[box]) * 0.5F * Math.abs(axis.dot(this.own[1])) + 2.0F * Math.abs(axis.dot(this.own[2]))
				+ half[3] * Math.abs(axis.dot(its[0])) + half[4] * Math.abs(axis.dot(its[1])) + half[5] * Math.abs(axis.dot(its[2]))
				- Math.abs(axis.dot(this.apart));
		}
	}
}
