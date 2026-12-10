package com.jaymospowers.client.power.nanite.look;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.mixin.ModelPartAccessor;
import com.jaymospowers.client.power.nanite.voxel.VoxelStretch;
import com.jaymospowers.power.nanite.form.GrappleHold;
import com.jaymospowers.power.nanite.form.GrappleRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * How each player you can see is using the grapple arm: how far out the arm is (it shoots out over a few
 * ticks, stays out while it pulls, and goes back in when it lets go), where it's reaching, and the flash of
 * the hand grabbing hold. Worked out from the game's clock, so everyone sees the arm reach out at the same
 * moment.
 *
 * The arm is the body's own cubes: they stretch out along the strand (thinner the farther it reaches) with
 * the hand still a hand at the end, gripping the spot.
 */
public final class GrappleLook {
	private GrappleLook() {
	}

	/** How long the arm takes to go back in after letting go (ticks). */
	private static final float RETRACT = 4.0F;
	/** How long the grab's flash lasts (ticks). */
	private static final float LATCH = 7.0F;
	/** The arm's normal length from its shoulder joint to the end of the hand (model pixels). */
	public static final float ARM_LENGTH = 10.0F;

	/**
	 * @param on has hold (or is reaching out to grab) right now
	 * @param reach how far out the arm is: 0 in, 1 all the way to the spot
	 * @param anchor the spot it's reaching for (in the world)
	 * @param left the reaching arm is the left one (left-handed players)
	 * @param latch the flash of the hand grabbing hold: 1 the moment it grabs, fading to 0
	 * @param time a steady clock in seconds (game time), for the strand's shimmer
	 */
	public record Pose(boolean on, float reach, Vec3 anchor, boolean left, float latch, float time) {
		public static final Pose OFF = new Pose(false, 0.0F, Vec3.ZERO, false, 0.0F, 0.0F);

		/** Is the arm out at all? */
		public boolean any() {
			return this.reach > 0.001F;
		}
	}

	private static final class State {
		/** The hold whose grab has splashed already (its start tick), so each grab splashes once. */
		long splashed = Long.MIN_VALUE;
		long start = Long.MIN_VALUE;
		boolean on;
		@Nullable Vec3 anchor;
		boolean left;
		double releasedAt;
		float reachAtRelease;
		long seenNanos;
	}

	private static final Map<Integer, State> STATES = new HashMap<>();
	private static long lastCleanup;

	public static Pose update(final Player player, final float partialTicks) {
		final long now = System.nanoTime();
		if (now - lastCleanup > 5_000_000_000L) {
			lastCleanup = now;
			final Iterator<State> it = STATES.values().iterator();
			while (it.hasNext()) {
				if (now - it.next().seenNanos > 10_000_000_000L) {
					it.remove();
				}
			}
		}
		State state = STATES.get(player.getId());
		if (state == null) {
			state = new State();
			STATES.put(player.getId(), state);
		}
		state.seenNanos = now;
		final double clock = player.level().getGameTime() + (double) partialTicks;
		final float time = (float) ((clock % 72000.0) / 20.0);
		final NanoState nano = NanoAttachments.get(player);
		GrappleHold hold = nano.form() == NanoForm.GRAPPLE && nano.feature(NanoFeatures.GRAPPLE) && !player.isSpectator() ? nano.grapple().orElse(null) : null;
		if (hold != null && player == Minecraft.getInstance().player && GrappleRules.releasedStart == hold.start()) {
			hold = null; // you've let go: the arm goes back in now, not when the world answers
		}
		if (hold != null) {
			final float shot = (float) ((clock - hold.start()) / GrappleRules.SHOOT);
			final float reach = smooth(Mth.clamp(shot, 0.0F, 1.0F));
			state.start = hold.start();
			state.on = true;
			state.anchor = hold.point();
			state.left = player.getMainArm() == HumanoidArm.LEFT;
			state.reachAtRelease = reach;
			final float latch = shot >= 1.0F ? Math.max(0.0F, 1.0F - (shot - 1.0F) * GrappleRules.SHOOT / LATCH) : 0.0F;
			if (shot >= 1.0F && state.splashed != hold.start()) {
				state.splashed = hold.start();
				grip(player, hold.point());
			}
			return new Pose(true, reach, hold.point(), state.left, latch, time);
		}
		if (hold == null && nano.absorbed() && !player.isSpectator()) {
			// the long punch (Andy 2026-12-10, pick p6): the same arm of cubes shot out at what it strikes, fist (or weapon) first,
			// and held out on a ledge it took hold of while you're pulled up
			final boolean left = player.getMainArm() == HumanoidArm.LEFT;
			final com.jaymospowers.power.nanite.form.PunchRules.Punch punch = player.getAttached(com.jaymospowers.power.nanite.form.PunchRules.PUNCH);
			final Vec3 ledge = com.jaymospowers.core.LedgePull.hand(player);
			if (ledge != null && punch != null && punch.target() == -2) {
				return new Pose(true, 1.0F, ledge, left, 0.0F, time);
			}
			final float out = punch == null ? -1.0F : com.jaymospowers.power.nanite.form.PunchRules.out(punch, player.level().getGameTime(), partialTicks);
			if (out > 0.0F) {
				return new Pose(false, smooth(out), punch.end(), left, 0.0F, time);
			}
		}
		if (state.on) {
			state.on = false;
			state.releasedAt = clock;
		}
		if (state.anchor == null) {
			return Pose.OFF;
		}
		final float back = (float) ((clock - state.releasedAt) / RETRACT);
		if (back >= 1.0F || back < 0.0F) {
			state.anchor = null;
			return Pose.OFF;
		}
		return new Pose(false, state.reachAtRelease * smooth(1.0F - back), state.anchor, state.left, 0.0F, time);
	}

	/** The hand's nanites splash out flat over the block where it grabs hold (a claw of them), then sink back in. */
	private static void grip(final Player player, final Vec3 at) {
		Vec3 back = player.getEyePosition().subtract(at);
		back = back.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 1.0, 0.0) : back.normalize();
		Vec3 side = back.cross(new Vec3(0.0, 1.0, 0.0));
		side = side.lengthSqr() < 1.0E-6 ? new Vec3(1.0, 0.0, 0.0) : side.normalize();
		final Vec3 up = side.cross(back).normalize();
		final java.util.SplittableRandom random = new java.util.SplittableRandom(player.getId() * 7919L + player.level().getGameTime());
		final int[] colors = {0xFF20252B, 0xFF2B3138, 0xFF363D46, 0xFF8E2CE1, 0xFFA856F0};
		for (int k = 0; k < 30; k++) {
			final double angle = random.nextDouble() * Math.PI * 2.0;
			final double speed = 0.9 + 1.6 * random.nextDouble();
			final Vec3 v = side.scale(Math.cos(angle) * speed).add(up.scale(Math.sin(angle) * speed)).add(back.scale(0.2 + 0.4 * random.nextDouble()));
			final Vec3 from = at.add(back.scale(0.04));
			Dust.nanite(from.x, from.y, from.z, (float) v.x, (float) v.y, (float) v.z, 0.35F + 0.3F * (float) random.nextDouble(),
				colors[random.nextInt(colors.length)], 0.5F / 16.0F * (0.45F + 0.4F * (float) random.nextDouble()), 0.0F, 5.0F, Dust.NO_FLOOR, -1, 0.0F);
		}
	}

	private static float smooth(final float t) {
		return t * t * (3.0F - 2.0F * t);
	}

	/**
	 * Where a spot in the world is in a player model's own space (model pixels: x to the model's left, y down,
	 * z backward), from where the player is drawn this frame and which way their body faces.
	 */
	public static Vector3f inModel(final HumanoidRenderState state, final Vec3 spot) {
		final double wx = spot.x - state.x;
		final double wy = spot.y - state.y;
		final double wz = spot.z - state.z;
		// the game turns the model by (180 - body turn) and flips it upside down, then shrinks a player to 15/16
		final double turn = Math.toRadians(180.0 - state.bodyRot);
		final double c = Math.cos(turn);
		final double s = Math.sin(turn);
		final double x = wx * c - wz * s;
		final double z = wx * s + wz * c;
		final double size = Math.max(0.01, state.scale * 0.9375);
		return new Vector3f((float) (-x / size * 16.0), (float) ((-wy / size + 1.501) * 16.0), (float) (z / size * 16.0));
	}

	/** The reaching arm of this model. */
	public static ModelPart arm(final HumanoidModel<?> model, final Pose grapple) {
		return model.getArm(grapple.left() ? HumanoidArm.LEFT : HumanoidArm.RIGHT);
	}

	/**
	 * The grappling pose (called after the game has posed the model): the reaching arm points straight at the
	 * spot (it swings back to the game's own pose as it goes back in), the other arm swings back a little for
	 * balance, and the legs trail.
	 */
	public static void pose(final HumanoidModel<?> model, final HumanoidRenderState state, final Pose grapple) {
		final ModelPart arm = arm(model, grapple);
		final Vector3f spot = inModel(state, grapple.anchor()).sub(arm.x, arm.y, arm.z);
		final float length = spot.length();
		if (length < 1.0E-3F) {
			return;
		}
		spot.div(length);
		// the arm hangs along its own +y: point that at the spot
		final float xRot = -(float) Math.acos(Mth.clamp(spot.y, -1.0F, 1.0F));
		final float yRot = (float) Math.atan2(-spot.x, -spot.z);
		final float w = grapple.on() ? 1.0F : Mth.clamp(grapple.reach() * 1.4F, 0.0F, 1.0F);
		arm.xRot += (xRot - arm.xRot) * w;
		arm.yRot += Mth.wrapDegrees((yRot - arm.yRot) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * w;
		arm.zRot += (0.0F - arm.zRot) * w;
		if (!grapple.on()) {
			return;
		}
		final float side = grapple.left() ? -1.0F : 1.0F;
		final ModelPart other = model.getArm(grapple.left() ? HumanoidArm.RIGHT : HumanoidArm.LEFT);
		if (state.swingAnimation <= 0.0F && !state.isUsingItem) {
			other.xRot = 0.55F + 0.05F * Mth.sin(grapple.time() * 9.0F);
			other.yRot = 0.0F;
			other.zRot = side * -0.32F;
		}
		final float sway = 0.06F * Mth.sin(grapple.time() * 7.0F);
		model.rightLeg.xRot = 0.32F + sway;
		model.leftLeg.xRot = 0.08F - sway;
		model.rightLeg.yRot = 0.0F;
		model.leftLeg.yRot = 0.0F;
		model.rightLeg.zRot = 0.04F;
		model.leftLeg.zRot = -0.04F;
	}

	/**
	 * How far the reaching arm of this model is stretched out right now (model pixels from its shoulder joint to
	 * the end of the hand), and which parts stretch (the arm and anything over it, like the sleeve). Null when the
	 * arm isn't out (or isn't out far enough to need stretching). Call after the model has been posed.
	 */
	public static VoxelStretch.@Nullable Reach reach(final Model model, final Object state) {
		if (!(state instanceof FabricRenderState data) || !(state instanceof HumanoidRenderState humanoid) || !(model instanceof HumanoidModel<?> body)) {
			return null;
		}
		final Pose grapple = data.getData(CloudRegistry.GRAPPLE);
		if (grapple == null || !grapple.any()) {
			return null;
		}
		final ModelPart arm = arm(body, grapple);
		final float distance = inModel(humanoid, grapple.anchor()).sub(arm.x, arm.y, arm.z).length();
		final float length = ARM_LENGTH + Math.max(0.0F, distance - ARM_LENGTH) * grapple.reach();
		if (length < ARM_LENGTH + 0.5F) {
			return null;
		}
		final Set<ModelPart> parts = new HashSet<>();
		collect(arm, parts);
		return new VoxelStretch.Reach(parts, length, grapple.on() ? 1.0F - grapple.reach() + 0.6F * grapple.latch() : 0.0F, grapple.time(), false, false);
	}

	/** A part and everything attached to it. */
	public static void collect(final ModelPart part, final Set<ModelPart> into) {
		into.add(part);
		for (ModelPart child : ((ModelPartAccessor) (Object) part).nanotech$getChildren().values()) {
			collect(child, into);
		}
	}
}
