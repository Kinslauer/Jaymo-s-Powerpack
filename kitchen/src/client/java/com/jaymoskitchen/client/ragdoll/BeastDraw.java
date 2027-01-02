package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.client.MotionPrefs;
import com.jaymoskitchen.freerun.KitchenFreerun;
import com.jaymoskitchen.ragdoll.balance.BeastBody;
import com.jaymoskitchen.ragdoll.balance.BeastBuild;
import com.jaymoskitchen.ragdoll.balance.BeastGait;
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
	/** That for each model, by its root, and how long and half how thick its front legs are, and its hind ones (pixels); empty for one that hasn't four. */
	private static final Map<ModelPart, float[]> ROOMS = new WeakHashMap<>();
	private static final float[] NONE = {};

	/** How one that walks on four legs goes. */
	static final class Pace {
		final BeastGait gait = new BeastGait();
		/** How far its model swings its front and its hind legs at a full walk, 0 if it has another walk than that ({@link BeastClient#swings}). */
		private float front, hind;
		/** A model pixel (blocks). */
		private double pixel;
		private int tick = Integer.MIN_VALUE, known;
		/** How far it goes in a tick (blocks), evened out a little. */
		private double goes, went;
		/** Its model's legs, as {@link #ROOMS} has them, once it has been drawn. */
		private float @Nullable [] legs;
		/** This frame's: how far before the last tick it is, and how much of its walk the game has it in. */
		private float before, speed;
		/** And how much of each leg the balance has given over to that walk: so much of it shows at least. */
		private final float[] over = new float[4];
		private boolean baby;
		/** When a horse began to swish its tail (its age, ticks), or under 0 if it doesn't. */
		private float swishes = -1.0F;

		/** How much of a swish a horse's tail is in at {@code age}: the game has all of it from one tick to the next, and takes it away so. */
		private float swish(float age) {
			if (swishes < 0.0F || age < swishes) {
				swishes = (float) Math.floor(age);
			}
			float in = age - swishes;
			return smooth(in / SWISHED) * smooth((SWISH - in) / SWISHED);
		}

		private static float smooth(float t) {
			t = Mth.clamp(t, 0.0F, 1.0F);
			return t * t * (3.0F - 2.0F * t);
		}

		/** One tick. */
		private void tick() {
			float[] l = legs;
			gait.legs(l[2] * pixel, l[3] * pixel, l[4] * pixel, l[5] * pixel, l[0], l[1], pixel);
			gait.off(l[6] * pixel, l[7] * pixel);
			gait.tick(goes, went);
		}

		/** Whether its walk is ours. */
		boolean walks() {
			return front != 0.0F && legs != null;
		}
	}

	/** How long a horse swishes its tail (ticks), and how much of that it takes to begin and to end. */
	private static final float SWISH = 8.0F, SWISHED = 3.0F;
	private static final RenderStateDataKey<Pace> TAIL = RenderStateDataKey.create(() -> "jaymoskitchen:beast_tail");
	private static final Map<LivingEntity, Pace> PACES = new WeakHashMap<>();
	private static final RenderStateDataKey<Pace> PACE = RenderStateDataKey.create(() -> "jaymoskitchen:beast_pace");
	/** Of the way to how fast it goes now, in a tick. And no leg is ours that's further than this (radians) from where the game's walk has it. */
	private static final double EVENS = 0.7, OFF = 0.03;

	/** {@code entity}'s pace at this tick. */
	static Pace pace(LivingEntity entity) {
		Pace pace = PACES.computeIfAbsent(entity, e -> new Pace());
		if (pace.tick != entity.tickCount) {
			double goes = Math.hypot(entity.getX() - entity.xo, entity.getZ() - entity.zo);
			pace.goes = entity.tickCount == pace.tick + 1 ? pace.goes + (goes - pace.goes) * EVENS : goes;
			pace.went = goes;
			pace.tick = entity.tickCount;
			if (--pace.known < 0) {
				pace.known = 20;
				pace.front = BeastClient.swings(entity, true);
				pace.hind = BeastClient.swings(entity, false);
				pace.pixel = pace.front == 0.0F ? 0.0 : BalanceDraw.whole(entity, entity.getDimensions(net.minecraft.world.entity.Pose.STANDING).height());
			}
			if (pace.baby != entity.isBaby()) {
				// (grown up, it has another model)
				pace.baby = entity.isBaby();
				pace.legs = null;
				pace.known = 0;
			}
			if (pace.legs != null) {
				pace.tick();
			}
		}
		return pace;
	}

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
		Pace pace = pace(entity);
		if (state instanceof EquineRenderState) {
			state.setData(TAIL, pace);
		}
		if (pace.front != 0.0F && (state.walkAnimationSpeed >= 0.01F || !pace.gait.closed())) {
			pace.before = partialTicks - 1.0F;
			pace.speed = Math.min(1.0F, state.walkAnimationSpeed);
			java.util.Arrays.fill(pace.over, 0.0F);
			state.setData(PACE, pace);
		} else {
			BalanceDraw.clear(state, PACE);
		}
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
		// (the game's walk comes in little by little, but ours has each foot on its spot: half of a stride would have them skate)
		boolean over = track.body.walksOn() || track.body.resting();
		for (int i = 0; i < 4 && over; i++) {
			pace.over[i] = 1.0F - track.share(i, partialTicks);
		}
	}

	/** How much of a body's pose shows while nothing else has it. */
	static float shown(BeastClient.Track track, float partial) {
		return track.share(partial) * (MotionPrefs.reduced() ? REDUCED : 1.0F);
	}

	private static float shown(BeastClient.Track track, int leg, float partial) {
		return track.share(leg, partial) * (MotionPrefs.reduced() ? REDUCED : 1.0F);
	}

	static void leave(EntityRenderState state) {
		BalanceDraw.clear(state, KEY);
		BalanceDraw.clear(state, PACE);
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

	/** A horse's tail goes into its swish and out of it again, and isn't all at once at one end of it. */
	private static void swishes(ModelPart root, EquineRenderState horse) {
		Pace pace = horse.getData(TAIL);
		if (pace == null) {
			return;
		}
		if (!horse.animateTail) {
			pace.swishes = -1.0F;
		} else if (root.hasChild("body") && root.getChild("body").hasChild("tail")) {
			root.getChild("body").getChild("tail").yRot *= pace.swish(horse.ageInTicks);
		}
	}

	/**
	 * The game's walk swings a leg as far back as forward, and at a run the front and the hind foot of a side into the same spot: each
	 * goes no further towards the other than half way ({@link BeastBuild#keeps}), where the two would meet at all. Whatever walks on four
	 * legs, each time its model has been animated. And where we know the game's walk, it gets one whose feet don't slide ({@link BeastGait}).
	 */
	static void walks(Model<?> model, EntityRenderState renderState) {
		if (renderState instanceof EquineRenderState horse) {
			swishes(model.root(), horse);
		}
		if (!(renderState instanceof LivingEntityRenderState state) || state.deathTime > 0.0F || state.walkAnimationSpeed < 0.01F && state.getData(PACE) == null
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
		Pace pace = state.getData(PACE);
		if (pace != null && pace.legs == null) {
			// (its own model is the first to be drawn)
			pace.legs = most;
			pace.tick(); // (drawn again before its next tick it would have legs of no length, which are nowhere to be seen)
			pace = null;
		}
		for (int i = 0; i < 4; i++) {
			ModelPart leg = root.getChild(LEGS[i]);
			float rest = leg.getInitialPose().xRot(), swing = leg.xRot - rest;
			// (forward is under 0)
			float kept = (float) (i < 2 ? BeastBuild.keeps(swing, most[0]) : -BeastBuild.keeps(-swing, most[1]));
			if (pace != null) {
				float shows = Math.min(1.0F, state.walkAnimationSpeed), share = pace.speed < 0.01F ? 1.0F : Math.max(pace.over[i], Math.min(1.0F, shows / pace.speed));
				float game = (i < 2 ? pace.front : pace.hind) * (i == 0 || i == 3 ? -shows : shows) * Mth.cos(state.walkAnimationPos * BeastClient.ROUND);
				if (Math.abs(swing - game) < OFF) {
					double turn = pace.gait.turn(i, pace.before);
					leg.xRot = rest + (float) turn * share;
					leg.y += (float) (pace.gait.lower(i, pace.before, turn) / pace.pixel) * share;
					continue;
				}
			}
			leg.xRot = rest + kept;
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
		double[] most = between <= half[0] + half[2] ? null : BeastBuild.inwards(between, length[0], half[0], length[2], half[2], 1.0);
		float none = Float.POSITIVE_INFINITY;
		return new float[] {most == null ? none : (float) most[0], most == null ? none : (float) most[1], length[0], half[0], length[2], half[2],
			middle[0] - root.getChild(LEGS[0]).getInitialPose().z(), middle[2] - root.getChild(LEGS[2]).getInitialPose().z()};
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
