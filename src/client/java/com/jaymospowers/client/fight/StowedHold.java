package com.jaymospowers.client.fight;

import com.jaymospowers.client.CarryPose;
import com.jaymospowers.client.LedgePose;
import com.jaymospowers.client.MountClimbPose;
import com.jaymospowers.client.PoseBlend;
import com.jaymospowers.client.PoseTakeover;
import com.jaymospowers.client.freerun.BarHangPose;
import com.jaymospowers.client.freerun.UpRunPose;
import com.jaymospowers.core.Carry;
import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * What a hand holds while it's needed for something else: hung from a ledge or a bar, running up a wall, climbing onto a mount, carrying
 * somebody. A weapon kept in such a fist went through the wall, the ground or the head, so it lies across the back for as long and comes back
 * into the hand after. Only what's drawn: it's in the hand all the while.
 */
public final class StowedHold {
	/** It goes over the shoulder, or back, in so many ticks, and this far out to the side on the way (pixels). */
	private static final float TICKS = 6.0F, ROUND = 7.0F;
	/** Something shorter than this stays in the hand, turned back along the outside of the forearm, unless it's thicker than that (half of it, pixels). */
	private static final float LEAST = 14.0F, THICK = 1.5F;
	/** From the middle of a fist the sleeve is so far out, the item's own hand so far ahead (pixels). */
	private static final float SLEEVE = 2.2F, AHEAD = 2.0F;
	/** The middle of it lies so far down the back and so far off it, over a chestplate this much further (pixels). */
	private static final float DOWN = 6.5F, OFF = 3.2F, PLATE = 1.1F;
	/** Across the back it leans at least so far from upright (radians), and further for its end to stay this near its middle, up or down (pixels). */
	private static final float LEANS = 0.65F, ENDS = 14.0F;
	/** Somebody not seen for so long (ticks) has it where it belongs at once. */
	private static final float LOST = 10.0F;
	private static final int RIGHT = 1, LEFT = 2, MOST = 512;

	/** Somebody's two hands: how far what's in each is over to the back, and when that was. */
	private static final class Track {
		private final float[] away = new float[2];
		private float seen = Float.NaN;
	}

	private static final Int2ObjectOpenHashMap<Track> TRACKS = new Int2ObjectOpenHashMap<>();
	/** For each item in the right and in the left hand: its middle in the hand, half as long as it is, half as wide and half as deep (pixels). */
	private static final Map<Item, float[]> RIGHTS = new IdentityHashMap<>(), LEFTS = new IdentityHashMap<>();
	// (the render thread's own)
	private static final Matrix4f MODEL = new Matrix4f(), HAND = new Matrix4f(), BACK = new Matrix4f();
	private static final Quaternionf TURN = new Quaternionf(), TO = new Quaternionf();
	private static final Vector3f AT = new Vector3f(), THERE = new Vector3f();
	private static final PoseStack BODY = new PoseStack();

	private StowedHold() {
	}

	/** Which hands of {@code state} have something else to do: {@link #RIGHT}, {@link #LEFT}. */
	private static int busy(HumanoidRenderState state) {
		if (state.getData(LedgePose.KEY) != null || state.getData(BarHangPose.KEY) != null || Boolean.TRUE.equals(state.getData(UpRunPose.KEY))
			|| state.getData(MountClimbPose.KEY) != null
			|| state.getData(com.jaymospowers.client.power.web.WebClimbPose.KEY) != null || PoseTakeover.carriesBoth(state)) {
			return RIGHT | LEFT;
		}
		CarryPose.Holding carries = state.getData(CarryPose.CARRIER_KEY);
		if (carries == null || carries.hold() == Carry.BACK) {
			// (over the back there's no room for it)
			return 0;
		}
		return carries.hold() == Carry.PART || carries.hold() == Carry.DRAG || carries.animal() && carries.hold() != Carry.BRIDAL && carries.hold() < Carry.OVERHEAD ? RIGHT : RIGHT | LEFT;
	}

	/** Before a hand's item is laid in it: {@code poses} is at the model still. */
	public static void model(PoseStack poses) {
		MODEL.set(poses.last().pose());
	}

	private static @Nullable Track track(ArmedEntityRenderState state) {
		if (!(state instanceof HumanoidRenderState person)) {
			return null;
		}
		Integer mob = state instanceof AvatarRenderState ? null : state.getData(PoseTakeover.MOB_ID);
		if (mob == null && !(state instanceof AvatarRenderState)) {
			return null;
		}
		int id = state instanceof AvatarRenderState avatar ? avatar.id : mob;
		int busy = state.deathTime > 0.0F ? 0 : busy(person);
		Track track = TRACKS.get(id);
		if (track == null) {
			if (busy == 0) {
				return null;
			}
			if (TRACKS.size() > MOST) {
				TRACKS.clear();
			}
			TRACKS.put(id, track = new Track());
		}
		float passed = state.ageInTicks - track.seen;
		if (passed != 0.0F) {
			boolean known = passed > 0.0F && passed < LOST;
			for (int i = 0; i < 2; i++) {
				boolean goes = (busy & 1 << i) != 0;
				track.away[i] = !known && !Float.isNaN(track.seen) ? goes ? 1.0F : 0.0F : Mth.clamp(track.away[i] + (goes ? 1.0F : -1.0F) * (known ? passed : 0.0F) / TICKS, 0.0F, 1.0F);
			}
			track.seen = state.ageInTicks;
			if (busy == 0 && track.away[0] == 0.0F && track.away[1] == 0.0F) {
				TRACKS.remove(id);
			}
		}
		return track;
	}

	/** Whether what {@code arm} holds is over the back, or on the way there or back. */
	public static boolean away(ArmedEntityRenderState state, HumanoidArm arm) {
		Track track = track(state);
		return track != null && track.away[arm == HumanoidArm.RIGHT ? 0 : 1] > 0.0F;
	}

	/** Just before {@code item} is drawn in a hand of {@code model}, {@code poses} at that hand. */
	public static void turn(Model<?> model, ArmedEntityRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm, PoseStack poses) {
		boolean right = arm == HumanoidArm.RIGHT;
		if (!(model instanceof HumanoidModel<?> person) || !away(state, arm) || HeldKinds.shield(stack)) {
			return;
		}
		float[] size = size(item, stack, right);
		float way = PoseBlend.smooth(track(state).away[right ? 0 : 1]), side = right ? 1.0F : -1.0F;
		if (!(size[3] * 2.0F >= LEAST)) {
			float flat = Math.min(size[4], size[5]);
			if (size[3] > 0.0F && flat <= THICK) {
				// (the hand's own frame: the forearm goes off along +z; its flat side on the sleeve)
				float out = SLEEVE + flat + (((HumanoidRenderState) state).chestEquipment.isEmpty() ? 0.0F : PLATE);
				TO.rotationX(Mth.HALF_PI);
				if (size[5] < size[4]) {
					TO.rotateY(Mth.HALF_PI);
				}
				TURN.identity().slerp(TO, way);
				AT.set(size[0], size[1], size[2]).lerp(THERE.set(side * out, -AHEAD, size[3]), way).div(16.0F);
				poses.mulPose(BACK.translationRotate(AT.x, AT.y, AT.z, TURN).translate(-size[0] / 16.0F, -size[1] / 16.0F, -size[2] / 16.0F));
			}
			return;
		}
		float lean = Math.max(LEANS, (float) Math.acos(Math.min(1.0F, ENDS / size[3]))), sin = Mth.sin(lean), cos = Mth.cos(lean);
		// (the hilt over the shoulder of its own hand, the other end down by the other hip, its flat side on the back)
		BODY.setIdentity();
		person.root().translateAndRotate(BODY);
		person.body.translateAndRotate(BODY);
		float off = OFF + (((HumanoidRenderState) state).chestEquipment.isEmpty() ? 0.0F : PLATE) + (right ? 0.0F : 1.0F);
		BACK.set(BODY.last().pose()).translate(0.0F, DOWN / 16.0F, off / 16.0F);
		BACK.mul(HAND.set(0.0F, 0.0F, 1.0F, 0.0F, sin * side, cos, 0.0F, 0.0F, -cos, sin * side, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F));
		// (the hand as the model has it)
		HAND.set(MODEL).invert().mul(poses.last().pose());
		HAND.transformPosition(AT.set(size[0], size[1], size[2]).div(16.0F));
		BACK.transformPosition(THERE.set(0.0F));
		HAND.getUnnormalizedRotation(TURN).slerp(BACK.getUnnormalizedRotation(TO), way);
		AT.lerp(THERE, way).x -= side * ROUND / 16.0F * Mth.sin(Mth.PI * way);
		BACK.translationRotate(AT.x, AT.y, AT.z, TURN).translate(-size[0] / 16.0F, -size[1] / 16.0F, -size[2] / 16.0F);
		poses.mulPose(HAND.invert().mul(BACK));
	}

	private static float[] size(ItemStackRenderState item, ItemStack stack, boolean right) {
		Map<Item, float[]> sizes = right ? RIGHTS : LEFTS;
		float[] size = sizes.get(stack.getItem());
		if (size == null) {
			float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
			item.visitExtents(corner -> {
				for (int i = 0; i < 3; i++) {
					box[i] = Math.min(box[i], corner.get(i));
					box[3 + i] = Math.max(box[3 + i], corner.get(i));
				}
			});
			// (one that tells nothing of itself stays in the hand)
			size = box[3] < box[0] ? new float[6] : new float[] {8.0F * (box[0] + box[3]), 8.0F * (box[1] + box[4]), 8.0F * (box[2] + box[5]), 8.0F * (box[4] - box[1]),
				8.0F * (box[3] - box[0]), 8.0F * (box[5] - box[2])};
			sizes.put(stack.getItem(), size);
		}
		return size;
	}
}
