package com.jaymospowers.client.fight;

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
	/** How far about the middle and how far down the floor is looked for (blocks). */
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
		private double floor = Double.NaN;
	}

	/** The steps about a body seen from its model (pixels there), and which way is down. */
	record Near(List<TurnedBox> steps, Vector3f down) {
	}

	private StepClear() {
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
		if (tick != track.tick || Math.abs(state.x - track.x) + Math.abs(state.y - track.y) + Math.abs(state.z - track.z) > 0.01) {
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
	 * The floor under {@code state} seen from its model: which way is down, and how far that way from the model's own middle it lies (pixels);
	 * null if there's none near, or it isn't drawn where it stands. Taken for flat: what's beside it isn't asked.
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
		if (tick != track.floorTick) {
			track.floorTick = tick;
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
		return Double.isNaN(track.floor) ? null : floor((float) (track.floor - eye.y), at);
	}

	/** The level {@code y} (seen from the eye) as a model at {@code at} has it. */
	static Vector4f floor(float y, Matrix4f at) {
		float pixel = (float) Math.cbrt(Math.abs(at.determinant3x3())) / 16.0F;
		Vector3f down = new Matrix4f(at).invert().getNormalizedRotation(new Quaternionf()).transform(new Vector3f(0.0F, -1.0F, 0.0F));
		return new Vector4f(down, (at.m31() - y) / pixel);
	}

	/** {@code steps} (the world) seen from a model at {@code at}, itself seen from {@code eye}. */
	static Near near(List<AABB> steps, Matrix4f at, Vec3 eye) {
		Matrix4f back = new Matrix4f(at).invert();
		Quaternionf turn = back.getNormalizedRotation(new Quaternionf());
		float pixel = (float) Math.cbrt(Math.abs(at.determinant3x3())) / 16.0F;
		List<TurnedBox> seen = new ArrayList<>(steps.size());
		for (AABB box : steps) {
			Vector3f middle = back.transformPosition(new Vector3f((float) ((box.minX + box.maxX) * 0.5 - eye.x), (float) ((box.minY + box.maxY) * 0.5 - eye.y),
				(float) ((box.minZ + box.maxZ) * 0.5 - eye.z))).mul(16.0F);
			float wide = (float) box.getXsize() * 0.5F / pixel, high = (float) box.getYsize() * 0.5F / pixel, deep = (float) box.getZsize() * 0.5F / pixel;
			seen.add(new TurnedBox().set(new float[] {-wide, -high, -deep, wide, high, deep}, middle.x, middle.y, middle.z, turn));
		}
		return new Near(seen, turn.transform(new Vector3f(0.0F, -1.0F, 0.0F)));
	}

	/**
	 * One leg of a frame at {@code now} (ticks), {@code which} 0 the right, 1 the left, the knee bent by {@code bend}: {@code at} and
	 * {@code turn} are changed to where it's drawn. Whether they were.
	 */
	static boolean leg(Track track, int which, @Nullable Near near, Vector3f at, Quaternionf turn, float bend, float passed) {
		Vector3f along = turn.transform(new Vector3f(0.0F, 1.0F, 0.0F));
		float to = 0.0F;
		Quaternionf straight = null;
		if (near != null) {
			straight = new Quaternionf().rotationTo(along, near.down());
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
		Vector3f place = new Vector3f(at);
		Quaternionf turned = new Quaternionf(turn);
		place(near, place, turned, straight, in);
		return into(near, place, turned, bend);
	}

	private static void place(Near near, Vector3f at, Quaternionf turn, Quaternionf straight, float in) {
		float was = turn.transform(new Vector3f(0.0F, LEG, 0.0F)).dot(near.down());
		turn.premul(new Quaternionf().slerp(straight, in)).normalize();
		float is = turn.transform(new Vector3f(0.0F, LEG, 0.0F)).dot(near.down());
		at.fma(was - is, near.down());
	}

	private static float into(Near near, Vector3f at, Quaternionf turn, float bend) {
		TurnedBox thigh = new TurnedBox().set(THIGH, at.x, at.y, at.z, turn);
		Quaternionf below = new Quaternionf(turn).rotateX(bend);
		// (the knee stays where the thigh has it)
		Vector3f knee = turn.transform(new Vector3f(0.0F, KNEE, 0.0F)).sub(below.transform(new Vector3f(0.0F, KNEE, 0.0F))).add(at);
		TurnedBox shin = new TurnedBox().set(SHIN, knee.x, knee.y, knee.z, below);
		float deep = 0.0F;
		for (TurnedBox step : near.steps()) {
			deep = Math.max(deep, Math.max(TurnedBox.into(step, thigh), TurnedBox.into(step, shin)));
		}
		return deep;
	}
}
