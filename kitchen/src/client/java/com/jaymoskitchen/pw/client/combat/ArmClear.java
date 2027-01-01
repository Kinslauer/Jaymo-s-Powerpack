package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.client.PoseTakeover;
import com.jaymoskitchen.pw.client.mixin.ModelPartCubesAccessor;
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
		if (state.getData(BashPose.KEY) == null
			&& (state instanceof AvatarRenderState avatar ? PoseTakeover.posedOtherwise(avatar) : PoseTakeover.mobPosedOtherwise(state))) {
			return;
		}
		boolean slim = state instanceof AvatarRenderState avatar && avatar.skin != null && avatar.skin.model() == PlayerModelType.SLIM;
		clear(parts[0], parts[1], parts[2], 1, slim);
		clear(parts[0], parts[1], parts[3], -1, slim);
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
		private final float x, y, z;
		private final float[] box;
		private final TurnedBox[] in = {new TurnedBox(), new TurnedBox()};
		private final TurnedBox limb = new TurnedBox();
		private final Quaternionf swung = new Quaternionf();

		Probe(ModelPart head, ModelPart body, ModelPart arm, int side, boolean slim) {
			this.arm = TrunkLean.turn(arm);
			this.x = arm.x;
			this.y = arm.y;
			this.z = arm.z;
			this.box = box(arm, side > 0 ? slim ? SLIM_RIGHT : RIGHT : slim ? SLIM_LEFT : LEFT).clone();
			this.in[0].set(box(body, CHEST), body.x, body.y, body.z, TrunkLean.turn(body));
			this.in[1].set(box(head, HEAD), head.x, head.y, head.z, TrunkLean.turn(head));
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

	/** A part's own (first) box, or the game's. */
	private static float[] box(ModelPart part, float[] usual) {
		List<ModelPart.Cube> cubes = ((ModelPartCubesAccessor) (Object) part).jaymoskitchen$cubes();
		if (cubes.isEmpty()) {
			return usual;
		}
		ModelPart.Cube cube = cubes.getFirst();
		return new float[] {cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ};
	}
}
