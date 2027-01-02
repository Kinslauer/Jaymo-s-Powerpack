package com.jaymospowers.client.hats;

import com.jaymospowers.client.EmfCompat;
import com.jaymospowers.client.PoseBlend;
import com.jaymospowers.core.hats.HatPickup;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;

/**
 * Bending for a hat and putting it on in one move ({@link HatPickup}), after Andy's clip of Red Dead: straight down from the hips, the
 * right hand to the ground; up with the hat in it, out ahead of the chest and onto the head; the hand rests on the brim, then
 * falls. The hat's own path ({@link #hatAt}) is worked out first and the hand follows it, so the two never part.
 */
public final class HatPickupPose {
	// ===== the knobs ================================================================================================
	/** How far the body bends at the hips (radians) and sinks (model pixels) to reach the ground. */
	static final float BEND = 1.42F, SINK = 2.5F;
	/** Where the hat is lifted from, and where it sits on the head (blocks: to the left, up, ahead). */
	static final Vector3f GROUND = new Vector3f(-0.12F, 0.16F, 0.52F), HEAD = new Vector3f(0.0F, 1.87F, 0.0F);
	/** How far out ahead it swings on the way up (blocks), and where the hand holds it, from its middle. */
	static final float SWING = 0.42F;
	static final Vector3f GRIP = new Vector3f(-0.2F, -0.04F, 0.2F);
	/** How far it's tipped back in the hand on the way up (degrees). */
	static final float TIP = -38.0F;
	// ================================================================================================================

	record Bend(float age, int id) {
	}

	static final RenderStateDataKey<Bend> KEY = RenderStateDataKey.create(() -> "jaymospowers:hat_pickup");
	private static final PoseBlend.Channel BLEND = PoseBlend.channel("hat_pickup");

	private HatPickupPose() {
	}

	public static boolean on(Object state) {
		return state instanceof LivingEntityRenderState living && living.getData(KEY) != null;
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		HatPickup.Pickup pickup = HatPickup.at(entity);
		state.setData(KEY, pickup == null ? null : new Bend(Mth.clamp(entity.level().getGameTime() + partialTicks - pickup.start(), 0.0F, HatPickup.OVER), entity.getId()));
	}

	static float ease(float t, float from, float to) {
		return PoseBlend.smooth((t - from) / (to - from));
	}

	/** How far bent over, 0 to 1, {@code age} ticks in. */
	static float bent(float age) {
		return ease(age, 0.0F, HatPickup.DOWN) * (1.0F - ease(age, HatPickup.LIFT, HatPickup.ON - 2.0F));
	}

	/** Where the hat's middle is {@code age} ticks in, in the body's own space (blocks: to its left, up, ahead), for a body {@code size} times a player's. */
	static Vector3f hatAt(float age, float size) {
		float up = ease(age, HatPickup.LIFT, HatPickup.ON);
		Vector3f at = new Vector3f(GROUND).lerp(HEAD, up);
		at.z += SWING * Mth.sin(up * Mth.PI);
		return at.mul(size);
	}

	/** How it's tipped in the hand (degrees over its crown). */
	static float tiltAt(float age) {
		return TIP * Mth.sin(ease(age, HatPickup.DOWN, HatPickup.ON) * Mth.PI);
	}

	/** Right after a model was posed for this state (the body, and each armour piece). */
	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || living.deathTime > 0.0F || !(model instanceof HumanoidModel<?> h) || EmfCompat.foreignRig(model)) {
			return;
		}
		Bend pose = living.getData(KEY);
		if (pose == null) {
			return;
		}
		PoseBlend.Track track = BLEND.track(pose.id(), true);
		if (track == null) {
			return;
		}
		PoseBlend.Frame f = new PoseBlend.Frame(h);
		frame(f, pose.age());
		track.apply(h, f, 4.0F);
	}

	static void frame(PoseBlend.Frame f, float age) {
		float bent = bent(age);
		float pitch = BEND * bent, drop = SINK * bent;
		f.set(PoseBlend.HIP_PITCH, pitch);
		f.set(PoseBlend.DROP, drop);
		f.set(PoseBlend.BODY, 0.0F, 0.0F, 0.0F);
		// the legs a little apart, the head up enough to see what it's after
		f.set(PoseBlend.RIGHT_LEG, -0.14F * bent, 0.0F, 0.04F);
		f.set(PoseBlend.LEFT_LEG, 0.16F * bent, 0.0F, -0.04F);
		f.set(PoseBlend.HEAD, -0.35F * bent + 0.12F * ease(age, HatPickup.ON - 4.0F, HatPickup.ON) * (1.0F - ease(age, HatPickup.OVER - 5.0F, HatPickup.OVER)), 0.0F, 0.0F);
		// the left hand on the knee, then down at the side
		f.set(PoseBlend.LEFT_ARM, -0.75F * bent, 0.0F, -0.12F * bent);
		// the right hand on the hat (reaching as it bends), then off the brim
		Vector3f hat = hatAt(age, 1.0F).add(GRIP);
		Vector3f shoulder = new Vector3f(-5.0F, (12.0F - drop) + 10.0F * Mth.cos(pitch), 10.0F * Mth.sin(pitch)).mul(0.9375F / 16.0F);
		// (the model's own way round: down and behind are more; and as it is before the hips bend it)
		Vector3f way = new Vector3f(hat).sub(shoulder).mul(1.0F, -1.0F, -1.0F).normalize().rotateX(-pitch);
		float x = -(float) Math.acos(Mth.clamp(way.y, -1.0F, 1.0F));
		float y = Mth.abs(way.x) + Mth.abs(way.z) < 0.05F ? 0.0F : (float) Mth.atan2(-way.x, -way.z);
		float reach = ease(age, 0.0F, HatPickup.DOWN - 2.0F) * (1.0F - ease(age, HatPickup.OVER - 6.0F, HatPickup.OVER));
		f.set(PoseBlend.RIGHT_ARM, x * reach, y * reach, 0.0F);
	}
}
