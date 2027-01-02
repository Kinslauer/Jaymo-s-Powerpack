package com.jaymoskitchen.pw.client.combat;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/**
 * Legs kept out of the steps and walls beside a body. What stands on the ground is the body's own narrow box, and a wide stance
 * reaches past it: with a stair behind, the back foot stood in the stair. Such a leg is drawn in under its hip, the least that
 * brings it out, its sole as high as it was. Drawing only.
 */
final class StepClear {
	/** This deep (pixels) touches and no more. */
	private static final float GRAZE = 0.3F;
	/** How finely the turn is looked for (shares of the way to hanging straight down), and how fast it comes and goes (shares a tick). */
	private static final float STEP = 0.1F, COME = 0.5F, GO = 0.25F;
	/** What rises less than this over the feet is the floor (blocks), and how far out and up legs are looked after. */
	private static final double FLOOR = 0.07, WIDE = 0.9, HIGH = 0.75;
	/** How far beside the middle of a body, and how far under it, the floor it stands on is looked for (blocks). */
	private static final double UNDER = 0.3, BELOW = 2.5;
	private static final float KNEE = 6.0F, LEG = 12.0F, LOST = 3.0F;
	private static final float[] THIGH = {-2, 2, -2, 2, KNEE, 2}, SHIN = {-2, KNEE, -2, 2, LEG, 2};

	/** A body: how far in each leg is, the right and the left, and the steps about it as they were last asked for. */
	static final class Track {
		final float[] in = new float[2];
		float seen = Float.NaN;
		private int tick = Integer.MIN_VALUE;
		private double x, y, z;
		private List<AABB> steps = List.of();
		private int floorTick = Integer.MIN_VALUE;
		private double floorX, floorY, floorZ;
		private double floor;
	}

	// (worked on by the render thread, for every body it draws)
	private static final Quaternionf ROUND = new Quaternionf(), STRAIGHT = new Quaternionf(), TURNED = new Quaternionf(), SHARE = new Quaternionf(), SHANK = new Quaternionf();
	private static final Vector3f ALONG = new Vector3f(), PLACE = new Vector3f(), HANGS = new Vector3f(), KNEES = new Vector3f(), BEND = new Vector3f();
	private static final Matrix4f BACK = new Matrix4f();
	private static final Vector4f GROUND = new Vector4f();
	private static final List<TurnedBox> BOXES = new ArrayList<>(), SEEN = new ArrayList<>();
	private static final Vector3f MIDDLE = new Vector3f(), DOWN = new Vector3f();
	private static final float[] HALVES = new float[6];
	private static final Near NEAR = new Near(SEEN, DOWN);
	private static final TurnedBox UPPER = new TurnedBox(), LOWER = new TurnedBox();

	/** The steps about a body seen from its model (pixels there), and which way is down. */
	record Near(List<TurnedBox> steps, Vector3f down) {
	}

	/** A body that hasn't moved is asked about again after so many ticks (the blocks about it may have changed). */
	private static final int STILL = 5;

	private StepClear() {
	}

	private static boolean moved(LivingEntityRenderState state, double x, double y, double z) {
		return Math.abs(state.x - x) + Math.abs(state.y - y) + Math.abs(state.z - z) > 0.01;
	}

	/** What's about the feet of {@code state}, whose model hangs on {@code poseStack}; none if nothing is, or it isn't drawn where it stands. */
	static @Nullable Near near(Track track, LivingEntityRenderState state, PoseStack poseStack, CameraRenderState camera) {
		ClientLevel level = Minecraft.getInstance().level;
		Matrix4f at = poseStack.last().pose();
		Vec3 eye = camera.pos;
		if (level == null || eye == null || state.pose != Pose.STANDING && state.pose != Pose.CROUCHING || Math.abs(eye.x + at.m30() - state.x) > 1.0
			|| Math.abs(eye.z + at.m32() - state.z) > 1.0 || Math.abs(eye.y + at.m31() - state.y) > 3.0 * Math.max(1.0F, state.scale)) {
			return null; // (lying, swimming, or drawn on a screen)
		}
		int tick = (int) state.ageInTicks;
		if (Math.abs((long) tick - track.tick) >= STILL || moved(state, track.x, track.y, track.z)) {
			track.tick = tick;
			track.x = state.x;
			track.y = state.y;
			track.z = state.z;
			double wide = WIDE * state.scale;
			List<AABB> steps = new ArrayList<>();
			for (VoxelShape shape : level.getBlockCollisionsFromContext(CollisionContext.empty(), new AABB(state.x - wide, state.y + FLOOR, state.z - wide,
				state.x + wide, state.y + HIGH * state.scale, state.z + wide))) {
				steps.addAll(shape.toAabbs());
			}
			steps.removeIf(box -> box.maxY <= track.y + FLOOR || box.minY >= track.y + HIGH * state.scale);
			track.steps = steps;
		}
		return track.steps.isEmpty() ? null : near(track.steps, at, eye);
	}

	/**
	 * The floor under {@code state} seen from its model: which way is down, and how far that way from the model's own middle it lies
	 * (pixels); null if there's none near, or it isn't drawn where it stands. Taken for flat: what's beside it isn't asked. The same
	 * vector every time.
	 */
	static @Nullable Vector4f floor(Track track, LivingEntityRenderState state, PoseStack poseStack, CameraRenderState camera) {
		ClientLevel level = Minecraft.getInstance().level;
		Matrix4f at = poseStack.last().pose();
		Vec3 eye = camera.pos;
		if (level == null || eye == null || state.pose != Pose.STANDING && state.pose != Pose.CROUCHING || Math.abs(eye.x + at.m30() - state.x) > 1.0
			|| Math.abs(eye.z + at.m32() - state.z) > 1.0 || Math.abs(eye.y + at.m31() - state.y) > 3.0 * Math.max(1.0F, state.scale)) {
			return null; // (lying, swimming, or drawn on a screen)
		}
		int tick = (int) state.ageInTicks;
		long since = Math.abs((long) tick - track.floorTick);
		if (since >= STILL || since > 0 && moved(state, track.floorX, track.floorY, track.floorZ)) {
			track.floorTick = tick;
			track.floorX = state.x;
			track.floorY = state.y;
			track.floorZ = state.z;
			track.floor = Double.NaN;
			for (VoxelShape shape : level.getBlockCollisionsFromContext(CollisionContext.empty(), new AABB(state.x - UNDER, state.y - BELOW * state.scale, state.z - UNDER,
				state.x + UNDER, state.y + FLOOR, state.z + UNDER))) {
				for (AABB box : shape.toAabbs()) {
					if (box.maxY <= state.y + FLOOR && !(box.maxY <= track.floor)) {
						track.floor = box.maxY;
					}
				}
			}
		}
		if (Double.isNaN(track.floor)) {
			return null;
		}
		// (up and down: broad townsfolk are wider than they are tall, and by the mean of the two their floor was up at their ankles)
		float pixel = (float) Math.sqrt(at.m01() * at.m01() + at.m11() * at.m11() + at.m21() * at.m21()) / 16.0F;
		Vector3f down = BACK.set(at).invert().getNormalizedRotation(ROUND).transform(ALONG.set(0.0F, -1.0F, 0.0F));
		return GROUND.set(down, (at.m31() - (float) (track.floor - eye.y)) / pixel);
	}

	/** {@code steps} (the world) seen from a model at {@code at}, itself seen from {@code eye}. The same every time. */
	static Near near(List<AABB> steps, Matrix4f at, Vec3 eye) {
		Matrix4f back = BACK.set(at).invert();
		Quaternionf turn = back.getNormalizedRotation(ROUND);
		float pixel = (float) Math.cbrt(Math.abs(at.determinant3x3())) / 16.0F;
		SEEN.clear();
		for (int i = 0; i < steps.size(); i++) {
			AABB box = steps.get(i);
			Vector3f middle = back.transformPosition(MIDDLE.set((float) ((box.minX + box.maxX) * 0.5 - eye.x), (float) ((box.minY + box.maxY) * 0.5 - eye.y),
				(float) ((box.minZ + box.maxZ) * 0.5 - eye.z))).mul(16.0F);
			float wide = (float) box.getXsize() * 0.5F / pixel, high = (float) box.getYsize() * 0.5F / pixel, deep = (float) box.getZsize() * 0.5F / pixel;
			HALVES[0] = -wide;
			HALVES[1] = -high;
			HALVES[2] = -deep;
			HALVES[3] = wide;
			HALVES[4] = high;
			HALVES[5] = deep;
			if (BOXES.size() == i) {
				BOXES.add(new TurnedBox());
			}
			SEEN.add(BOXES.get(i).set(HALVES, middle.x, middle.y, middle.z, turn));
		}
		turn.transform(DOWN.set(0.0F, -1.0F, 0.0F));
		return NEAR;
	}

	/**
	 * One leg of a frame at {@code now} (ticks), {@code which} 0 the right, 1 the left, the knee bent by {@code bend}: {@code at} and
	 * {@code turn} are changed to where it's drawn. Whether they were.
	 */
	static boolean leg(Track track, int which, @Nullable Near near, Vector3f at, Quaternionf turn, float bend, float passed) {
		float to = 0.0F;
		Quaternionf straight = null;
		if (near != null) {
			straight = STRAIGHT.rotationTo(turn.transform(ALONG.set(0.0F, 1.0F, 0.0F)), near.down());
			to = least(near, at, turn, straight, bend);
		}
		float in = track.in[which];
		in = !(Math.abs(passed) <= LOST) ? to : Mth.clamp(to, in - GO * Math.abs(passed), in + COME * Math.abs(passed));
		track.in[which] = in;
		if (in <= 0.0F || straight == null) {
			track.in[which] = straight == null ? 0.0F : in;
			return false;
		}
		place(near, at, turn, straight, in);
		return true;
	}

	/** The least share of the way to hanging straight that has the leg out of every step, or 0 when none has. */
	private static float least(Near near, Vector3f at, Quaternionf turn, Quaternionf straight, float bend) {
		if (into(near, at, turn, bend) <= GRAZE) {
			return 0.0F;
		}
		float to = STEP;
		while (to < 1.0F + STEP * 0.5F && moved(near, at, turn, straight, bend, to) > GRAZE) {
			to += STEP;
		}
		if (to >= 1.0F + STEP * 0.5F) {
			return 0.0F;
		}
		float from = to - STEP;
		for (int i = 0; i < 5; i++) {
			float half = (from + to) * 0.5F;
			if (moved(near, at, turn, straight, bend, half) > GRAZE) {
				from = half;
			} else {
				to = half;
			}
		}
		return Math.min(to, 1.0F);
	}

	private static float moved(Near near, Vector3f at, Quaternionf turn, Quaternionf straight, float bend, float in) {
		Vector3f place = PLACE.set(at);
		Quaternionf turned = TURNED.set(turn);
		place(near, place, turned, straight, in);
		return into(near, place, turned, bend);
	}

	private static void place(Near near, Vector3f at, Quaternionf turn, Quaternionf straight, float in) {
		float was = turn.transform(HANGS.set(0.0F, LEG, 0.0F)).dot(near.down());
		turn.premul(SHARE.identity().slerp(straight, in)).normalize();
		float is = turn.transform(HANGS.set(0.0F, LEG, 0.0F)).dot(near.down());
		at.fma(was - is, near.down());
	}

	private static float into(Near near, Vector3f at, Quaternionf turn, float bend) {
		TurnedBox thigh = UPPER.set(THIGH, at.x, at.y, at.z, turn);
		Quaternionf below = SHANK.set(turn).rotateX(bend);
		// (the knee stays where the thigh has it)
		Vector3f knee = turn.transform(KNEES.set(0.0F, KNEE, 0.0F)).sub(below.transform(BEND.set(0.0F, KNEE, 0.0F))).add(at);
		TurnedBox shin = LOWER.set(SHIN, knee.x, knee.y, knee.z, below);
		float deep = 0.0F;
		List<TurnedBox> steps = near.steps();
		for (int i = 0; i < steps.size(); i++) {
			TurnedBox step = steps.get(i);
			deep = Math.max(deep, Math.max(TurnedBox.into(step, thigh), TurnedBox.into(step, shin)));
		}
		return deep;
	}
}
