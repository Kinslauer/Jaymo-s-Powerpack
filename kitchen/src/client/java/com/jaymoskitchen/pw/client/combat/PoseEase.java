package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.client.PoseTakeover;
import com.jaymoskitchen.pw.client.PosedCopy;
import com.jaymoskitchen.pw.client.power.wind.CombatAnimCompat;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/**
 * No body jumps from one pose into another. Each of a person's poses (a weapon's stance, a guard, the game's own swing, a
 * grapple...) moves smoothly by itself, but where one leaves the body and the next takes it, head and limbs were somewhere
 * else from one frame to the next. Whenever that happens, how far the new pose is from the last one drawn is kept, and
 * let go over {@link #TICKS}: the new pose runs at its own pace from the start, and the difference fades away over it.
 * While one pose has the body nothing is changed, so no blow is softened.
 *
 * <p>Worked out when the model is posed for its layers, and laid on again the same when it's drawn, so that what the hands
 * hold stays in them, and worn models go along. A shove, a bash and a stagger come after it: they start and end at nothing.
 * It's only the drawing.
 */
public final class PoseEase {
	/** How long a change of pose takes (ticks). */
	static final float TICKS = 4.0F;
	/** Not seen for this long (ticks), a body starts afresh. */
	private static final float LOST = 3.0F;
	private static final int PARTS = 6, LEGS = 4, MOST = 256;

	/** A frame's share of the difference still to go, for its drawing. */
	private record Laid(float[][] moved, Quaternionf[] turned, float weight, float legs) {
	}

	private static final RenderStateDataKey<Laid> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:pose_ease");

	/** One body: whose pose it had and where its parts were drawn last, and how far that was from the pose after. */
	static final class Track {
		int owner;
		float seen, since, legsSince;
		final float[][] at = new float[PARTS][3];
		final Quaternionf[] turn = new Quaternionf[PARTS];
		float @Nullable [][] moved;
		Quaternionf @Nullable [] turned;
	}

	private static final Map<Integer, Track> TRACKS = new HashMap<>();

	private PoseEase() {
	}

	/** Which poses have this body now, as bits. */
	private static int owner(LivingEntityRenderState state) {
		boolean striking = state.getData(BashPose.KEY) != null, reeling = state.getData(StaggerPose.KEY) != null;
		int owner = Boolean.TRUE.equals(state.getData(FieryCombatClient.SHOWN)) ? 1 : 0;
		owner |= state.getData(ParryPose.KEY) != null ? 2 : 0;
		owner |= ArmedPose.on(state) ? 4 : 0;
		owner |= AttentionPose.on(state) ? 8 : 0;
		if (!striking && !reeling) {
			owner |= (state instanceof AvatarRenderState avatar ? PoseTakeover.posedOtherwise(avatar) : PoseTakeover.mobPosedOtherwise(state)) ? 16 : 0;
		}
		if (state instanceof HumanoidRenderState person) {
			owner |= person.currentSwing != null ? 32 : 0;
			owner |= person.rightArmPose.ordinal() << 8 | person.leftArmPose.ordinal() << 16;
		}
		return owner;
	}

	/** After the stances, guards and holds, before a strike or a flinch. {@code layers}: posed for its layers, which comes first. */
	public static void apply(Model<?> model, Object renderState, boolean layers) {
		if (!(model instanceof HumanoidModel<?> person) || !(renderState instanceof LivingEntityRenderState state) || PosedCopy.of(person)) {
			return;
		}
		ModelPart[] parts = {person.head, person.body, person.rightArm, person.leftArm, person.rightLeg, person.leftLeg};
		if (!layers) {
			Laid laid = state.getData(KEY);
			if (laid != null) {
				lay(parts, laid.moved, laid.turned, laid.weight, laid.legs);
			}
			return;
		}
		state.setData(KEY, null);
		Integer id = state instanceof AvatarRenderState avatar ? Integer.valueOf(avatar.id) : state.getData(PoseTakeover.MOB_ID);
		if (id == null || state.deathTime > 0.0F || CombatAnimCompat.firstPersonPass(state)) {
			return;
		}
		if (TRACKS.size() > MOST) {
			TRACKS.clear();
		}
		Track track = TRACKS.computeIfAbsent(id, i -> new Track());
		float[] weight = step(track, parts, owner(state), state.ageInTicks,
			state.getData(BashPose.KEY) != null || state instanceof HumanoidRenderState swinging && swinging.currentSwing != null);
		if (weight != null) {
			state.setData(KEY, new Laid(track.moved, track.turned, weight[0], weight[1]));
		}
	}

	/**
	 * One frame of a body at {@code now} (ticks), {@code parts} the head, body, right and left arm, right and left leg as posed;
	 * the shares laid on (all but the legs, the legs), or null for none. {@code stand}: the legs keep what they have left of
	 * the last stance (a blow is thrown from it, on feet that don't shuffle out of it and back).
	 */
	static float @Nullable [] step(Track track, ModelPart[] parts, int owner, float now, boolean stand) {
		float passed = now - track.seen;
		if (track.turn[0] == null || passed > LOST || passed < -LOST) {
			track.moved = null;
			track.owner = owner;
		}
		if (owner != track.owner) {
			track.owner = owner;
			track.since = track.legsSince = track.seen;
			float[][] moved = new float[PARTS][];
			Quaternionf[] turned = new Quaternionf[PARTS];
			for (int i = 0; i < PARTS; i++) {
				ModelPart part = parts[i];
				moved[i] = new float[] {track.at[i][0] - part.x, track.at[i][1] - part.y, track.at[i][2] - part.z};
				turned[i] = new Quaternionf(track.turn[i]).mul(TrunkLean.turn(part).conjugate());
			}
			track.moved = moved;
			track.turned = turned;
		}
		if (stand && passed > 0.0F) {
			track.legsSince += passed;
		}
		float[] weight = null;
		if (track.moved != null) {
			float left = 1.0F - TrunkLean.smooth((now - track.since) / TICKS), legs = 1.0F - TrunkLean.smooth((now - track.legsSince) / TICKS);
			if (left <= 0.0F && legs <= 0.0F) {
				track.moved = null;
				track.turned = null;
			} else {
				weight = new float[] {left, legs};
				lay(parts, track.moved, track.turned, left, legs);
			}
		}
		for (int i = 0; i < PARTS; i++) {
			track.at[i][0] = parts[i].x;
			track.at[i][1] = parts[i].y;
			track.at[i][2] = parts[i].z;
			track.turn[i] = TrunkLean.turn(parts[i]);
		}
		track.seen = now;
		return weight;
	}

	private static void lay(ModelPart[] parts, float[][] moved, Quaternionf[] turned, float weight, float legs) {
		for (int i = 0; i < PARTS; i++) {
			float w = i < LEGS ? weight : legs;
			if (w <= 0.0F) {
				continue;
			}
			ModelPart part = parts[i];
			part.x += moved[i][0] * w;
			part.y += moved[i][1] * w;
			part.z += moved[i][2] * w;
			TrunkLean.turn(part, new Quaternionf().slerp(turned[i], w).mul(TrunkLean.turn(part)));
		}
	}
}
