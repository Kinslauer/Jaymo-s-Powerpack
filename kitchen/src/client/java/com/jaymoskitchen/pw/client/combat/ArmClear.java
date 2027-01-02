package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.client.PoseTakeover;
import com.jaymoskitchen.pw.client.mixin.ModelPartCubesAccessor;
import com.jaymoskitchen.pw.client.finisher.FinisherPose;
import com.jaymoskitchen.pw.client.power.wind.CombatAnimCompat;
import java.util.List;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.monster.illager.IllagerModel;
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
	/** Where along the arm it counts, against the chest and the head (pixels from the shoulder it turns about): above, it's the joint. */
	private static final float[] FROM = {2.0F, 3.0F};
	/** The game's chest, head and arms, for a model whose own can't be read: least x, y, z, most x, y, z. */
	private static final float[] CHEST = {-4, 0, -2, 4, 12, 2}, HEAD = {-4, -8, -4, 4, 0, 4}, RIGHT = {-3, -2, -2, 1, 10, 2}, LEFT = {-1, -2, -2, 3, 10, 2},
		SLIM_RIGHT = {-2, -2, -2, 1, 10, 2}, SLIM_LEFT = {-1, -2, -2, 2, 10, 2};

	// (worked on by the render thread, for every body it draws)
	private static final Probe PROBE = new Probe();
	private static final Quaternionf SWING = new Quaternionf(), OWN = new Quaternionf();
	private static final Vector3f ALONG = new Vector3f(), OUT = new Vector3f(), AHEAD = new Vector3f(), SHARE = new Vector3f(), WAY = new Vector3f();
	private static final float[] BOX = new float[6];

	private ArmClear() {
	}

	/** The last of the poses. */
	public static void apply(Model<?> model, Object renderState) {
		if (!(renderState instanceof LivingEntityRenderState state) || state.isBaby || state.deathTime > 0.0F || CombatAnimCompat.firstPersonPass(state)) {
			return;
		}
		ModelPart[] parts = PoseEase.parts(model);
		if (parts == null || !parts[2].visible && model instanceof IllagerModel<?>) {
			return; // (an illager's crossed arms are one piece, folded before it)
		}
		FinisherPose.Pose finisher = state.getData(FinisherPose.KEY);
		if (state.getData(BashPose.KEY) == null && finisher == null
			&& (state instanceof AvatarRenderState avatar ? PoseTakeover.posedOtherwise(avatar) : PoseTakeover.mobPosedOtherwise(state))) {
			return;
		}
		boolean slim = state instanceof AvatarRenderState avatar && avatar.skin != null && avatar.skin.model() == PlayerModelType.SLIM;
		FinisherPose.Limbs limbs = finisher == null ? null : FinisherPose.limbs(state);
		if (limbs != null) {
			limbs.folded = finisher.hilt() != null && finisher.hilt().ready() && !com.jaymoskitchen.pw.client.WornFolds.stiffArms((AvatarRenderState) state);
			if (limbs.folded) {
				hilt(parts, finisher, limbs, slim);
				return;
			}
		}
		clear(parts[0], parts[1], parts[2], 1, slim);
		clear(parts[0], parts[1], parts[3], -1, slim);
		if (finisher != null) {
			apart(parts[2], parts[3], slim);
		}
	}

	/** Both hands on one hilt, with the room that takes ({@link SharedHilt}); how the elbows fold and where the hands hold what they hold goes into {@code limbs}. */
	private static void hilt(ModelPart[] parts, FinisherPose.Pose finisher, FinisherPose.Limbs limbs, boolean slim) {
		SharedHilt hilt = finisher.hilt();
		ModelPart head = parts[0];
		hilt.head(finisher.t(), finisher.rightHanded(), ALONG.set(head.x, head.y, head.z), TrunkLean.read(head, OWN));
		head.y = ALONG.y;
		TrunkLean.turn(head, OWN);
		for (int i = 0; i < 2; i++) {
			ModelPart arm = parts[2 + i];
			int side = i * 2 - 1;
			limbs.elbows[i] = hilt.arm(finisher.t(), finisher.rightHanded(), side, ALONG.set(arm.x, arm.y, arm.z), TrunkLean.read(arm, OWN), slim ? side * 0.5F : side,
				limbs.held, FinisherPose.HOLD * i);
			arm.x = ALONG.x;
			arm.y = ALONG.y;
			arm.z = ALONG.z;
			TrunkLean.turn(arm, OWN);
		}
	}

	/** {@code side}: 1 the right arm, -1 the left. */
	static void clear(ModelPart head, ModelPart body, ModelPart arm, int side, boolean slim) {
		Probe probe = PROBE.set(head, body, arm, side, slim);
		if (probe.depth(null, 0.0F) <= GRAZE) {
			return;
		}
		Vector3f along = probe.arm.transform(ALONG.set(0, 1, 0));
		Vector3f out = toward(along, -side, 0, 0, OUT), ahead = toward(along, 0, 0.5F, -1, AHEAD);
		float byOut = probe.least(out), byAhead = probe.least(ahead);
		// nearer one way, mostly that way, so the arm never flips from one way out to the other
		float o = byAhead * byAhead * byAhead, a = byOut * byOut * byOut;
		Vector3f way = WAY.set(out).mul(o).add(ahead.mul(a, SHARE)).normalize();
		float by = probe.least(way);
		if (by >= MOST) {
			way = byOut <= byAhead ? out : ahead;
			by = Math.min(byOut, byAhead);
		}
		if (by < MOST) {
			TrunkLean.turn(arm, SWING.rotationAxis(by, way).mul(TrunkLean.read(arm, OWN)));
		}
	}

	/** The furthest two arms are turned off each other, each half of it, and how finely that's looked for (radians). */
	private static final float CROSS = 40.0F * Mth.DEG_TO_RAD, CLOSER = 1.0F * Mth.DEG_TO_RAD;
	private static final TurnedBox ONE = new TurnedBox(), OTHER = new TurnedBox();
	private static final Quaternionf RIGHTS = new Quaternionf(), LEFTS = new Quaternionf();
	private static final Vector3f RIGHT_OUT = new Vector3f(), LEFT_OUT = new Vector3f();

	/** Two arms that go through each other are turned out, both as far, till they only touch. */
	private static void apart(ModelPart right, ModelPart left, boolean slim) {
		TrunkLean.read(right, RIGHTS);
		TrunkLean.read(left, LEFTS);
		Vector3f rightOut = toward(RIGHTS.transform(ALONG.set(0, 1, 0)), -1, 0, 0, RIGHT_OUT), leftOut = toward(LEFTS.transform(ALONG.set(0, 1, 0)), 1, 0, 0, LEFT_OUT);
		float[] one = slim ? SLIM_RIGHT : RIGHT, other = slim ? SLIM_LEFT : LEFT;
		float by = 0.0F;
		while (by < CROSS && TurnedBox.into(ONE.set(one, right.x, right.y, right.z, SWING.rotationAxis(by, rightOut).mul(RIGHTS)),
			OTHER.set(other, left.x, left.y, left.z, OWN.rotationAxis(by, leftOut).mul(LEFTS))) > GRAZE) {
			by += CLOSER;
		}
		if (by > 0.0F) {
			TrunkLean.turn(right, SWING.rotationAxis(by, rightOut).mul(RIGHTS));
			TrunkLean.turn(left, SWING.rotationAxis(by, leftOut).mul(LEFTS));
		}
	}

	/** What to turn about to bring an arm that points {@code along} toward a direction. */
	private static Vector3f toward(Vector3f along, float x, float y, float z, Vector3f into) {
		Vector3f about = into.set(along).cross(x, y, z);
		return about.lengthSquared() < 1.0E-4F ? about.set(1, 0, 0) : about.normalize();
	}

	/** An arm among the chest and the head it might be in. */
	private static final class Probe {
		final Quaternionf arm = new Quaternionf();
		private float x, y, z;
		private final float[] box = new float[6];
		private final TurnedBox[] in = {new TurnedBox(), new TurnedBox()};
		private final TurnedBox limb = new TurnedBox();
		private final Quaternionf swung = new Quaternionf();

		Probe set(ModelPart head, ModelPart body, ModelPart arm, int side, boolean slim) {
			TrunkLean.read(arm, this.arm);
			this.x = arm.x;
			this.y = arm.y;
			this.z = arm.z;
			System.arraycopy(box(arm, side > 0 ? slim ? SLIM_RIGHT : RIGHT : slim ? SLIM_LEFT : LEFT), 0, this.box, 0, 6);
			this.in[0].set(box(body, CHEST), body.x, body.y, body.z, TrunkLean.read(body, OWN));
			this.in[1].set(box(head, HEAD), head.x, head.y, head.z, TrunkLean.read(head, OWN));
			return this;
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
			if (way == null) {
				this.swung.set(this.arm);
			} else {
				this.swung.rotationAxis(by, way).mul(this.arm);
			}
			return Math.max(in(0), in(1));
		}

		private float in(int which) {
			this.box[1] = FROM[which];
			return TurnedBox.into(this.limb.set(this.box, this.x, this.y, this.z, this.swung), this.in[which]);
		}
	}

	/** A part's own (first) box, or the game's: good until the next is asked for. */
	private static float[] box(ModelPart part, float[] usual) {
		List<ModelPart.Cube> cubes = ((ModelPartCubesAccessor) (Object) part).jaymoskitchen$cubes();
		if (cubes.isEmpty()) {
			return usual;
		}
		ModelPart.Cube cube = cubes.getFirst();
		BOX[0] = cube.minX;
		BOX[1] = cube.minY;
		BOX[2] = cube.minZ;
		BOX[3] = cube.maxX;
		BOX[4] = cube.maxY;
		BOX[5] = cube.maxZ;
		return BOX;
	}
}
