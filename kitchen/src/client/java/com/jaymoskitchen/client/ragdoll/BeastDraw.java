package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.client.MotionPrefs;
import com.jaymoskitchen.freerun.KitchenFreerun;
import com.jaymoskitchen.ragdoll.balance.BeastBody;
import com.jaymoskitchen.ragdoll.balance.BeastBuild;
import com.jaymoskitchen.ragdoll.balance.BeastPose;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.EquineRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Draws a body on four legs catching its balance ({@link BeastClient}), the way {@link BalanceDraw} does a person, which
 * calls this one from its own hooks. The trunk's lean goes on the renderer's stack, so a saddle, a rider's pack, wool and
 * armour come along with it, and each leg is set against that lean: its foot is where the pose has it on the ground.
 */
final class BeastDraw {
	/** One frame of it. */
	static final class Frame {
		final BeastPose pose = new BeastPose();
		final BeastClient.Track track;
		float partial;
		/** A model pixel on the renderer's stack (blocks, before the entity's own scale), and in the world. */
		float pixel, world;
		float share;
		/** How much of each leg's: they go over to the game's walk one by one. */
		final float[] legs = new float[4];
		/** How much further round its head is turned than the game has it (degrees). */
		float looks;
		/** The trunk's turn as the stack has it, and where it moves the model's origin (pixels). */
		final Quaternionf turned = new Quaternionf();
		final Vector3f turnedBy = new Vector3f();

		Frame(BeastClient.Track track, float partial, float pixel, float world) {
			this.track = track;
			this.partial = partial;
			this.pixel = pixel;
			this.world = world;
		}
	}

	/** As {@link BalanceDraw#frame}. */
	static Frame frame(BeastClient.Track track, float partial, float pixel, float world) {
		if (track.frames == null) {
			track.frames = new Frame[BalanceDraw.LOOKS];
		}
		int i = track.framed++ & BalanceDraw.LOOKS - 1;
		Frame frame = track.frames[i];
		if (frame == null) {
			return track.frames[i] = new Frame(track, partial, pixel, world);
		}
		frame.partial = partial;
		frame.pixel = pixel;
		frame.world = world;
		frame.share = frame.looks = 0.0F;
		return frame;
	}

	/**
	 * What a ragdoll's points can't say of the balance it fell out of: its legs' folds (radians), how each leg and the head is
	 * turned ({@link com.jaymoskitchen.ragdoll.balance.BeastBody#rest}), and its joints' way out of their sockets (blocks, on the
	 * trunk's axes). All of it goes out of the ragdoll's first moments ({@link #leave}).
	 */
	record Leaves(BeastBuild build, float world, double[] folds, double[] turns, double[] joints, float share) {
	}

	static final RenderStateDataKey<Frame> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:beast_balance");

	/** The legs, in the order the builds have them. */
	static final String[] LEGS = {"right_front_leg", "left_front_leg", "right_hind_leg", "left_hind_leg"};
	private static final String[] HEADS = {"head", "head_parts", "neck"};
	/** With Reduced motion, this much of it. */
	private static final float REDUCED = 0.5F;
	/** The model's origin above the soles: {@code LivingEntityRenderer} lifts it 1.501 blocks of 16 pixels. */
	private static final float ORIGIN = 1.501F * 16.0F;
	/** A leg the game has moved this far from where it stands (pixels) isn't being stood on: it sits, rears or lies. */
	private static final float STANDS = 2.0F;
	/** The least fold, so that no other pose folds a leg we have. */
	private static final float LEAST = 0.002F;
	private static final @Nullable MethodHandle BEND = bend();

	/** How far a body's front legs and its hind ones may swing towards each other (radians), as its own model has them: its wool, saddle and armour go by the same. */
	private static final RenderStateDataKey<float[]> INWARDS = RenderStateDataKey.create(() -> "jaymoskitchen:beast_inwards");
	/** That for each model, by its root; empty for one that hasn't four legs, or whose legs never meet. */
	private static final Map<ModelPart, float[]> ROOMS = new WeakHashMap<>();
	private static final float[] NONE = {};

	private BeastDraw() {
	}

	private static @Nullable MethodHandle bend() {
		if (KitchenFreerun.enabled()) {
			return null;
		}
		try {
			return MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.KneeBend"), "bend",
				MethodType.methodType(void.class, ModelPart.class, float.class, float.class, boolean.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}

	/** Once a body's render state is filled in: its balance this frame, if it's catching it. */
	static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		BalanceDraw.clear(state, INWARDS);
		BeastClient.Track track = BeastClient.get(entity);
		if (track == null) {
			BeastClient.seen(entity);
		} else {
			track.look(entity);
		}
		if (track == null || track.idle()) {
			BalanceDraw.clear(state, KEY);
			return;
		}
		Frame frame = frame(track, partialTicks, (float) (track.pixel / Math.max(0.01F, entity.getScale())), (float) track.pixel);
		track.body.sample(partialTicks, frame.pose);
		frame.looks = Mth.wrapDegrees(track.neck(partialTicks) - state.yRot);
		state.setData(KEY, frame);
		state.walkAnimationSpeed = Math.min(state.walkAnimationSpeed, track.walk(partialTicks));
	}

	/** How much of a body's pose shows while nothing else has it. */
	static float shown(BeastClient.Track track, float partial) {
		return track.share(partial) * (MotionPrefs.reduced() ? REDUCED : 1.0F);
	}

	private static float shown(BeastClient.Track track, int leg, float partial) {
		return track.share(leg, partial) * (MotionPrefs.reduced() ? REDUCED : 1.0F);
	}

	static boolean on(EntityRenderState state) {
		return state.getData(KEY) != null;
	}

	/** After a renderer has turned the body to face its way: the trunk's lean. {@code posed}: another pose has the whole body. */
	static void rotate(Model<?> model, LivingEntityRenderState state, PoseStack poseStack, boolean posed) {
		Frame frame = state.getData(KEY);
		if (frame == null) {
			return;
		}
		if (frame.track.keepsDown && state instanceof EquineRenderState horse) {
			// (here: its own renderer fills that in after the others have had their look at it)
			horse.standAnimation = 0.0F;
		}
		if (state.deathTime > 0.0F || PackRig.of(model) || !legs(model.root())) {
			frame.share = 0.0F;
			frame.track.useless |= state.deathTime <= 0.0F;
			return;
		}
		if (posed) {
			frame.share = 0.0F;
			frame.track.hide();
			return;
		}
		lean(frame, shown(frame.track, frame.partial), frame.track.build.pivotY(), frame.track.build.pivotZ());
		if (frame.share <= 0.0F) {
			return;
		}
		// (the game can spin it right round in two ticks: it's drawn coming round)
		poseStack.rotate(Axis.YP.rotationDegrees(Mth.wrapDegrees(state.bodyRot - frame.pose.yaw) * frame.share));
		// the model hangs upside down off the stack: its x and y the other way, its origin over the feet
		float p = frame.pixel, up = ORIGIN * p;
		poseStack.translate(-frame.turnedBy.x * p, up - frame.turnedBy.y * p, frame.turnedBy.z * p);
		poseStack.rotate(Scratch.turn(-frame.turned.x, -frame.turned.y, frame.turned.z, frame.turned.w));
		poseStack.translate(0.0F, -up, 0.0F);
	}

	/** Works out the trunk's turn and move in the model's space, {@code share} of them. */
	static void lean(Frame frame, float share, double pivotY, double pivotZ) {
		BeastPose pose = frame.pose;
		frame.share = share;
		for (int i = 0; i < 4; i++) {
			frame.legs[i] = Math.min(share, shown(frame.track, i, frame.partial));
		}
		if (share <= 0.0F) {
			return;
		}
		float w = frame.world;
		Vector3f pivot = Scratch.vec(0.0F, ORIGIN - (float) pivotY / w, (float) -pivotZ / w);
		frame.turned.identity().slerp(turn(pose.turn, 0), share);
		// v is drawn at turn(v - pivot) + pivot + the pivot's move
		frame.turned.transform(pivot, frame.turnedBy).negate().add(pivot)
			.add((float) pose.x / w * share, (float) -pose.y / w * share, (float) -pose.z / w * share);
	}

	/**
	 * The game's walk swings a leg as far back as forward, and at a run the front and the hind foot of a side into the same spot: each
	 * goes no further towards the other than half way ({@link BeastBuild#keeps}), where the two would meet at all. Whatever walks on four
	 * legs, each time its model has been animated.
	 */
	static void walks(Model<?> model, EntityRenderState renderState) {
		if (!(renderState instanceof LivingEntityRenderState state) || state.deathTime > 0.0F || state.walkAnimationSpeed < 0.01F
			|| state.getData(RagdollPose.KEY) != null || state.getData(RisePose.KEY) != null) {
			return;
		}
		ModelPart root = model.root();
		float[] most = state.getData(INWARDS);
		if (most == null) {
			// (the body itself is the first)
			most = ROOMS.get(root);
			if (most == null) {
				ROOMS.put(root, most = inwards(model));
			}
			state.setData(INWARDS, most);
		}
		if (most.length == 0 || !legs(root) || !standing(root)) {
			return;
		}
		for (int i = 0; i < 4; i++) {
			ModelPart leg = root.getChild(LEGS[i]);
			float rest = leg.getInitialPose().xRot(), swing = leg.xRot - rest;
			// (forward is under 0)
			leg.xRot = rest + (float) (i < 2 ? BeastBuild.keeps(swing, most[0]) : -BeastBuild.keeps(-swing, most[1]));
		}
	}

	/** See {@link #INWARDS}. */
	private static float[] inwards(Model<?> model) {
		ModelPart root = model.root();
		if (!legs(root) || PackRig.of(model)) {
			return NONE;
		}
		float[] middle = new float[4], half = new float[4], length = new float[4];
		for (int i = 0; i < 4; i++) {
			ModelPart leg = root.getChild(LEGS[i]);
			// (how far forward and back its own boxes go, and down)
			float[] box = {Float.MAX_VALUE, -Float.MAX_VALUE, 0.0F};
			leg.visit(new PoseStack(), (pose, path, index, cube) -> {
				if (path.isEmpty()) {
					box[0] = Math.min(box[0], cube.minZ);
					box[1] = Math.max(box[1], cube.maxZ);
					box[2] = Math.max(box[2], cube.maxY);
				}
			});
			float from = box[0], to = box[1], down = box[2];
			if (down <= 0.0F || to <= from) {
				return NONE;
			}
			middle[i] = leg.getInitialPose().z() + (from + to) * 0.5F;
			half[i] = (to - from) * 0.5F;
			length[i] = down;
		}
		float between = Math.min(middle[2] - middle[0], middle[3] - middle[1]);
		if (between <= half[0] + half[2]) {
			return NONE;
		}
		double[] most = BeastBuild.inwards(between, length[0], half[0], length[2], half[2], 1.0);
		return Double.isInfinite(most[0]) ? NONE : new float[] {(float) most[0], (float) most[1]};
	}

	/** After the model has animated and every other pose has been set: the head, and the legs against the trunk's lean. */
	static void apply(Model<?> model, Object renderState) {
		Frame frame = frame(renderState);
		if (frame == null) {
			return;
		}
		ModelPart root = model.root();
		if (legs(root) && !standing(root)) {
			frame.share = 0.0F;
			frame.track.hide();
			return;
		}
		pose(root, frame);
	}

	static void pose(ModelPart root, Frame frame) {
		for (String name : HEADS) {
			if (root.hasChild(name)) {
				// laid under the way it looks, so it goes on looking there
				ModelPart head = root.getChild(name);
				if (frame.looks != 0.0F) {
					turn(head, Scratch.turn().rotationY(frame.looks * Mth.DEG_TO_RAD * frame.share).mul(turn(head)));
				}
				turn(head, Scratch.turn().slerp(turn(frame.pose.head, 0), frame.share).mul(turn(head)));
				break;
			}
		}
		for (int i = 0; i < 4; i++) {
			if (root.hasChild(LEGS[i])) {
				leg(root.getChild(LEGS[i]), frame, i);
			}
		}
	}

	/** A leg goes where the pose has it in the world, whatever the trunk over it does: the sole stays on its spot. */
	private static void leg(ModelPart leg, Frame frame, int i) {
		PartPose rest = leg.getInitialPose();
		BeastPose pose = frame.pose;
		var build = frame.track.build;
		float w = frame.world;
		// the engine's joint is over the middle of the leg, the model's own may be beside it
		Vector3f joint = Scratch.vec((float) build.legAt(i, 0) / w, ORIGIN - (float) build.legAt(i, 1) / w, (float) -build.legAt(i, 2) / w);
		Quaternionf turn = turn(pose.legTurn, i * 4);
		Vector3f at = Scratch.vec(rest.x(), rest.y(), rest.z()).sub(joint);
		turn.transform(at).add(joint).add((float) pose.legX[i] / w, (float) -pose.legY[i] / w, (float) -pose.legZ[i] / w);
		turn.mul(Scratch.turn().rotationZYX(rest.zRot(), rest.yRot(), rest.xRot()));
		Vector3f now = Scratch.vec(leg.x, leg.y, leg.z).lerp(at, frame.legs[i]);
		Quaternionf to = turn(leg).slerp(turn, frame.legs[i]);
		BalanceDraw.against(frame.turned, frame.turnedBy, now, to);
		turn(leg, to);
		leg.x = now.x;
		leg.y = now.y;
		leg.z = now.z;
	}

	/** Right before the model is drawn, ahead of every other pose's bends: the knees and hocks. */
	static void fold(Model<?> model, Object renderState) {
		Frame frame = frame(renderState);
		if (frame == null) {
			RagdollPose limp = renderState instanceof EntityRenderState state ? state.getData(RagdollPose.KEY) : null;
			if (limp != null && limp.leaves != null) {
				fold(model.root(), limp.leaves.build, limp.leaves.world, limp.leaves.folds, limp.leaves.share * limp.left, null);
			}
			return;
		}
		fold(model.root(), frame.track.build, frame.world, frame.pose.bend, frame.share, frame.legs);
	}

	private static void fold(ModelPart root, BeastBuild build, float world, double[] folds, float share, float @Nullable [] legs) {
		for (int i = 0; i < 4; i++) {
			if (root.hasChild(LEGS[i])) {
				float bend = (float) folds[i] * (legs == null ? share : BeastBody.folds(legs[i]));
				bend(root.getChild(LEGS[i]), bend, knee(root.getChild(LEGS[i]), build, world, i), i);
			}
		}
	}

	/**
	 * A ragdoll that took over from a balance, its parts turned to where its own points are: {@code left} of the way back to how
	 * the balance had them. Each goes round its joint the short way (a foot carried straight across would pass its own hip, and
	 * the leg whip round), and each leg hangs from the joint the balance had it on.
	 */
	static void leave(ModelPart root, Leaves leaves, float left) {
		float share = leaves.share * left, w = leaves.world;
		if (share <= 0.0F || !legs(root)) {
			return;
		}
		if (root.hasChild("head")) {
			ModelPart head = root.getChild("head");
			turn(head, turn(head).slerp(turn(leaves.turns, 16), share));
		} else {
			for (String name : HEADS) {
				if (root.hasChild(name)) {
					// (one the ragdoll doesn't move: it hangs loose from however it's held)
					ModelPart head = root.getChild(name);
					turn(head, Scratch.turn().slerp(turn(leaves.turns, 20), share).mul(turn(head)));
					break;
				}
			}
		}
		for (int i = 0; i < 4; i++) {
			ModelPart leg = root.getChild(LEGS[i]);
			PartPose rest = leg.getInitialPose();
			var build = leaves.build;
			Quaternionf turn = turn(leg).slerp(turn(leaves.turns, i * 4), share);
			turn(leg, turn);
			Vector3f joint = Scratch.vec((float) build.legAt(i, 0) / w, ORIGIN - (float) build.legAt(i, 1) / w, (float) -build.legAt(i, 2) / w);
			Vector3f at = turn.transform(Scratch.vec(rest.x(), rest.y(), rest.z()).sub(joint)).add(joint)
				.add((float) leaves.joints[i * 3] / w, (float) -leaves.joints[i * 3 + 1] / w, (float) -leaves.joints[i * 3 + 2] / w);
			at.sub(leg.x, leg.y, leg.z).mul(share);
			leg.x += at.x;
			leg.y += at.y;
			leg.z += at.z;
		}
	}

	/** How far down the model's own leg {@code i} its knee is (pixels): its pivot isn't always as high as the joint. */
	static float knee(ModelPart leg, BeastBuild build, float world, int i) {
		return ORIGIN - (float) (build.legAt(i, 1) - build.joint(i)) / world - leg.getInitialPose().y();
	}

	/** Folds leg {@code i} by {@code bend} (radians), {@code joint} pixels down it. */
	static void bend(ModelPart leg, float bend, float joint, int i) {
		bend(leg, Math.abs(bend) < LEAST ? i < 2 ? LEAST : -LEAST : bend, joint);
	}

	private static void bend(ModelPart leg, float bend, float joint) {
		if (KitchenFreerun.enabled()) {
			com.jaymoskitchen.pw.client.KneeBend.bend(leg, bend, joint, false);
		} else if (BEND != null) {
			try {
				BEND.invokeExact(leg, bend, joint, false);
			} catch (Throwable e) {
				// (it stays straight)
			}
		}
	}

	private static @Nullable Frame frame(Object renderState) {
		Frame frame = renderState instanceof EntityRenderState state ? state.getData(KEY) : null;
		return frame == null || frame.share <= 0.0F ? null : frame;
	}

	private static boolean legs(ModelPart root) {
		for (String name : LEGS) {
			if (!root.hasChild(name)) {
				return false;
			}
		}
		return true;
	}

	/** Whether the game has every leg hanging where it stands on it. */
	private static boolean standing(ModelPart root) {
		for (String name : LEGS) {
			ModelPart leg = root.getChild(name);
			PartPose rest = leg.getInitialPose();
			if (Math.abs(leg.x - rest.x()) > STANDS || Math.abs(leg.y - rest.y()) > STANDS || Math.abs(leg.z - rest.z()) > STANDS) {
				return false;
			}
		}
		return true;
	}

	/** A turn of the engine's (body space) in the model's, whose y and z are the other way. */
	private static Quaternionf turn(double[] q, int o) {
		return Scratch.turn((float) q[o], (float) -q[o + 1], (float) -q[o + 2], (float) q[o + 3]);
	}

	private static Quaternionf turn(ModelPart part) {
		return Scratch.turn().rotationZYX(part.zRot, part.yRot, part.xRot);
	}

	private static void turn(ModelPart part, Quaternionf turn) {
		Vector3f angles = turn.getEulerAnglesZYX(Scratch.vec());
		part.xRot = angles.x;
		part.yRot = angles.y;
		part.zRot = angles.z;
	}
}
