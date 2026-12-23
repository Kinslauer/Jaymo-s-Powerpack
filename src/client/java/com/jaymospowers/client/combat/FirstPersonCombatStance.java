package com.jaymospowers.client.combat;

import com.jaymospowers.armory.ThrowingWeaponItem;
import com.jaymospowers.client.LedgeClient;
import com.jaymospowers.client.LockOnClient;
import com.jaymospowers.client.power.wind.WindFlightSwing;
import com.jaymospowers.client.power.wind.WindPose;
import com.jaymospowers.core.LockOnRegions;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import com.jaymospowers.client.armory.TaczFirstPerson;
import com.jaymospowers.client.power.web.FirstPersonCompat;
import com.jaymospowers.combat.Armed;
import com.jaymospowers.combat.CombatStance;
import com.jaymospowers.combat.GuardStances;
import com.jaymospowers.combat.HeavyHold;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;

/**
 * First-person combat framing and weapon stances: keeps held weapons and bare fists low and wide in combat mode so the
 * center of the viewport stays unobstructed, gives each weapon class its own ready pose, previews your active
 * {@link GuardStances} line (High / Mid / Low) before you raise your guard, and poses the mid-fight weapon throw wind-up
 * and follow-through.
 *
 * <p>A held blow of the string (a heavy, {@link HeavyHold}) is drawn back while the attack key is down and goes when it's
 * let go, as in Vanilla+ (Andy, 2026-12-10: "charged attacks ... should play the windup, then attack on release"): the
 * weapon or fist cocks back ({@link #wind}). Only where the arms are drawn here; with First-person Model's body shown,
 * the body's own swing is held back instead ({@code HeavyHoldClient}).
 */
public final class FirstPersonCombatStance {
	/** The Close stance's blade spin in first person: the blade drawn in toward the middle (blocks: across, up, ahead) as it whirls. */
	static final float PROP_IN = 0.26F, PROP_UP = 0.1F, PROP_AHEAD = 0.08F;

	/**
	 * The Arsenal's Close stance blade spin ({@code ArsenalClose}, {@link BashPose#propTurn}): the weapon in the main hand is
	 * drawn in front of you and turned round and round the line of sight, as the body's arm turns it for everyone else.
	 * True while it spins (the stance framing waits).
	 */
	private static boolean propSpin(LocalPlayer player, PoseStack pose, float partialTicks) {
		float turn = BashPose.propTurn(player, partialTicks);
		if (Float.isNaN(turn)) {
			return false;
		}
		float weight = BashPose.propWeight(player, partialTicks);
		float side = player.getMainArm() == HumanoidArm.RIGHT ? 1.0F : -1.0F;
		pose.translate(-side * PROP_IN * weight, PROP_UP * weight, -PROP_AHEAD * weight);
		pose.rotate(Axis.ZP.rotation(-side * turn));
		return true;
	}

	/** Exponential smoothing rate (per second) for weapon stance transitions so switching weapons or lines glides smoothly. */
	private static final float SMOOTH = 14.0F;

	/** The bare fists' guard, from vanilla's own low arm: in toward the middle, up, back toward you (blocks), tipped up, turned in, rolled (degrees). */
	static final float FIST_IN = -0.08F, FIST_UP = 0.1F, FIST_BACK = 0.05F, FIST_TILT = -12.0F, FIST_TURN = -12.0F, FIST_ROLL = 6.0F;

	/** A held blow's draw-back: ticks to fully cocked (after the tick that tells a held key from a click), and how fast the shown share follows (per second). */
	static final float WIND_TICKS = 6.0F, WIND_FOLLOW = 22.0F;

	private static final long[] LAST_NANOS = new long[2];
	private static long windNanos;
	/** The draw-back shown just now (0 to 1), eased toward the held blow's. */
	private static float windShown;
	/** The framing shown just now, per hand (main, off): x, y, z, pitch, yaw, roll. */
	private static final float[][] CUR = new float[2][6];

	/** Use the same decision for the camera body's arms and the separate vanilla hands pass. */
	public static boolean bodyMelee(LocalPlayer player) {
		// (Andy, 2026-12-23) the vanilla shield and tower shields are drawn the vanilla way, by the hands, raised in the corner
		// (the body raised them in its weapon-and-shield guard right before the camera)
		if (!FirstPersonCompat.bodyShown() || player.isUsingItem() && !player.isBlocking() || LedgeClient.active()
			|| com.jaymospowers.combat.ShieldCraft.holdsVanilla(player)
			// (Andy, 2026-12-23) a blow under way is drawn across the view by the hands pass (SwingArcClient)
			|| SwingArcClient.active(player)
			|| TaczFirstPerson.holdingGun(player) || com.jaymospowers.client.armory.BayonetClient.firstPersonClip(player)) {
			return false;
		}
		if (com.jaymospowers.client.power.wind.CombatAnimCompat.attack(player) != null) {
			return true;
		}
		// (the draw and the inspect show on the body too, out of a fight: WeaponShowClient)
		return (CombatStance.on(player) || WeaponShowClient.showing(player)) && FieryCombatClient.weapon(player) != null
			&& !(player.getMainHandItem().getItem() instanceof ThrowingWeaponItem);
	}

	private record Strike(boolean left, boolean both, float tilt, float turn, float reach, float weight) {}
	private static final RenderStateDataKey<Strike> STRIKE = RenderStateDataKey.create(() -> "jaymospowers:first_person_strike");

	/** Capture the same contact arc for the body, armour and held item while the target is available. */
	public static void extractStrike(AvatarRenderState state, float partialTicks) {
		state.setData(STRIKE, null);
		WindFlightSwing.Swing swing = state.getData(WindFlightSwing.KEY);
		if (swing == null || swing.style() == WindFlightSwing.Style.TWIRL || state.getData(WindPose.KEY) != null
				|| state.isFallFlying || state.isVisuallySwimming || state.isUsingItem) {
			return;
		}
		Minecraft game = Minecraft.getInstance();
		LocalPlayer self = game.player;
		if (self == null || state.id != self.getId() || !bodyMelee(self)) {
			return;
		}
		float phase = (swing.progress() - 0.48F) / 0.32F;
		HeavyHold.Hold hold = self.getAttached(HeavyHold.HOLD);
		if (hold != null) {
			float age = self.level().getGameTime() - hold.start() + partialTicks;
			phase = (hold.at(age) - hold.impact()) / Math.max(1.0F, hold.impact() * 0.67F);
		}
		phase = Mth.clamp(phase, -1.0F, 1.0F);
		float weight = 1.0F - phase * phase;
		weight *= weight;
		if (weight <= 0.001F) {
			return;
		}

		// The lock bracket can lead the camera while it eases onto a different limb.
		float pitch = state.xRot, yaw = state.yRot;
		float reach = 3.0F;
		var lock = LockOnClient.locked();
		Vec3 eye = self.getEyePosition();
		Vec3 hit = lock != null ? LockOnRegions.point(lock, LockOnClient.region(), eye)
			: game.hitResult instanceof EntityHitResult pick ? pick.getLocation() : null;
		if (hit != null) {
			Vec3 d = hit.subtract(eye);
			reach = Mth.clamp((float) d.length() * 3.5F, 1.0F, 5.0F);
			double flat = Math.hypot(d.x, d.z);
			if (flat > 0.01) {
				float goal = (float) Math.toDegrees(Math.atan2(-d.x, d.z)) - state.bodyRot;
				yaw += Mth.clamp(Mth.wrapDegrees(goal - yaw), -30.0F, 30.0F);
				pitch += Mth.clamp((float) Math.toDegrees(Math.atan2(-d.y, flat)) - pitch, -30.0F, 30.0F);
			}
		}
		float sweep = phase * swing.sweep();
		boolean chop = swing.style() == WindFlightSwing.Style.CHOP;
		boolean thrust = swing.style() == WindFlightSwing.Style.THRUST;
		float turn = -yaw * Mth.DEG_TO_RAD - (chop || thrust ? 0.0F : sweep * 1.25F);
		float tilt = pitch * Mth.DEG_TO_RAD + (chop ? sweep * 1.1F : thrust ? 0.0F : phase * 0.28F);
		state.setData(STRIKE, new Strike(swing.leftArm(), swing.twoHanded() || swing.dual(), tilt, turn, reach, weight));
	}

	static void strike(HumanoidModel<?> model, AvatarRenderState state) {
		Strike s = state.getData(STRIKE);
		if (s == null) {
			return;
		}
		drive(s.left ? model.leftArm : model.rightArm, s.left, s);
		if (s.both) {
			drive(s.left ? model.rightArm : model.leftArm, !s.left, s);
		}
	}

	private static void drive(ModelPart arm, boolean left, Strike s) {
		float tilt = s.tilt, turn = s.turn, reach = s.reach, weight = s.weight;
		float side = left ? 1.0F : -1.0F;
		// Move the shoulder forward and bring the grip in under the aim point. Blend across the shortest rotation.
		arm.x = Mth.lerp(weight, arm.x, side * 4.0F);
		arm.y = Mth.lerp(weight, arm.y, 1.0F + reach * Mth.sin(tilt));
		arm.z = Mth.lerp(weight, arm.z, -reach * Mth.cos(tilt));
		Quaternionf goal = new Quaternionf().rotationYXZ(turn + side * 0.32F, tilt - 1.12F, 0.0F);
		Vector3f angles = new Quaternionf().rotationZYX(arm.zRot, arm.yRot, arm.xRot)
			.slerp(goal, weight).getEulerAnglesZYX(new Vector3f());
		arm.setRotation(angles.x, angles.y, angles.z);
	}

	private FirstPersonCombatStance() {
	}

	/**
	 * Applies low-profile FOV framing, weapon-class ready stance, High/Mid/Low preview, and throw wind-up to a held weapon
	 * in first person (called right before {@code ItemStackRenderState#submit}).
	 */
	public static void poseHeld(LocalPlayer player, InteractionHand hand, ItemStack stack, PoseStack pose, float partialTicks) {
		if (!stack.isEmpty() && hand == InteractionHand.MAIN_HAND) {
			CleaveMotion.held(player, pose, partialTicks);
		}
		if (!stack.isEmpty() && hand == InteractionHand.MAIN_HAND && propSpin(player, pose, partialTicks)) {
			return;
		}
		if (stack.isEmpty() || !CombatStance.on(player) || player.isUsingItem() && player.getUsedItemHand() == hand) {
			return;
		}
		if (GuardHold.holds(player, hand, stack)) {
			// (a long or hanging guard held lowered is drawn as it's held)
			return;
		}
		if (SpearCouch.spear(stack) || TaczFirstPerson.holdingGun(player)) {
			return;
		}
		Armed.Kind kind = Armed.kind(stack);
		boolean throwingItem = stack.getItem() instanceof ThrowingWeaponItem;
		if (kind == null && !throwingItem) {
			return;
		}
		boolean right = (hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT);
		float side = right ? 1.0F : -1.0F;

		// Target framing by weapon class (positive x = outward from center, negative y = lower)
		float tx, ty, tz, tPitch, tYaw, tRoll;
		if (throwingItem) {
			tx = 0.05F;
			ty = -0.05F;
			tz = 0.04F;
			tPitch = -14.0F;
			tYaw = -16.0F;
			tRoll = 10.0F;
		} else if (kind == Armed.Kind.TWO_HAND) {
			// War axe / greatsword: heavy low-outer ready stance keeping center sightline clear
			tx = 0.09F;
			ty = -0.11F;
			tz = -0.02F;
			tPitch = -10.0F;
			tYaw = -12.0F;
			tRoll = -8.0F;
		} else if (kind == Armed.Kind.POLE) {
			tx = 0.08F;
			ty = -0.09F;
			tz = 0.0F;
			tPitch = -8.0F;
			tYaw = -8.0F;
			tRoll = -4.0F;
		} else {
			// One-handed sword: tall, clean upright-angled guard on the outer side
			tx = 0.07F;
			ty = -0.06F;
			tz = 0.02F;
			tPitch = -4.0F;
			tYaw = -14.0F;
			tRoll = 6.0F;
		}

		// Subtle High / Mid / Low guard-stance preview on the main weapon, and on a pair's off-hand blade too (Andy,
		// 2026-12-18: a pair's guard should clearly move both blades on each line)
		boolean pair = com.jaymospowers.combat.DualWield.pair(player);
		if (hand == InteractionHand.MAIN_HAND || pair) {
			int stance = GuardStances.form(player);
			if (stance == GuardStances.HANGING) {
				// (Hellish Quart picks) the hanging guard: the hand high, the point dropped across
				ty += 0.1F;
				tx -= 0.04F;
				tPitch += 28.0F;
				tRoll += 22.0F;
			} else if (stance == GuardStances.LONG) {
				// the long guard: the blade levelling toward the foe, the point ahead
				ty -= 0.02F;
				tz -= 0.06F;
				tPitch -= 34.0F;
			} else if (stance == GuardStances.HIGH) {
				ty += 0.07F;
				tx -= 0.02F;
				tPitch -= 12.0F;
				tRoll += 14.0F;
			} else if (stance == GuardStances.LOW) {
				// the low guard: the hand low, the point going out and down (gedan)
				ty -= 0.08F;
				tPitch -= 46.0F;
			}
		}
		if (hand == InteractionHand.MAIN_HAND) {
			// Mid-fight Q throw wind-up, or a held blow's (HeavyHold): cock the weapon back and up-outward
			float wind = Math.max(WeaponThrowClient.windup(partialTicks), FirstPersonCompat.bodyShown() ? 0.0F : wind(player, partialTicks));
			if (wind > 0.001F) {
				float ease = wind * (2.0F - wind);
				tx += 0.12F * ease;
				ty += 0.16F * ease;
				tz += 0.18F * ease;
				tPitch += 34.0F * ease;
				tYaw -= 18.0F * ease;
				tRoll -= 24.0F * ease;
			}
		}

		if (hand == InteractionHand.MAIN_HAND || pair) {
			// each hand eased on its own (a pair's off hand follows the lines too)
			int h = hand == InteractionHand.MAIN_HAND ? 0 : 1;
			float[] cur = CUR[h];
			float alpha = smoothStep(h);
			cur[0] = Mth.lerp(alpha, cur[0], tx);
			cur[1] = Mth.lerp(alpha, cur[1], ty);
			cur[2] = Mth.lerp(alpha, cur[2], tz);
			cur[3] = Mth.lerp(alpha, cur[3], tPitch);
			cur[4] = Mth.lerp(alpha, cur[4], tYaw);
			cur[5] = Mth.lerp(alpha, cur[5], tRoll);
			tx = cur[0];
			ty = cur[1];
			tz = cur[2];
			tPitch = cur[3];
			tYaw = cur[4];
			tRoll = cur[5];
		}

		// a blow on your guard, or yours turned by one (BlockJolt)
		float[] jolt = BlockJolt.offsets(partialTicks);
		tx += jolt[0];
		ty += jolt[1];
		tz += jolt[2];
		tPitch += jolt[3];
		tYaw += jolt[4];
		tRoll += jolt[5];
		pose.translate(side * tx, ty, tz);
		pose.rotateDegrees(Axis.YP, side * tYaw);
		pose.rotateDegrees(Axis.XP, tPitch);
		pose.rotateDegrees(Axis.ZP, side * tRoll);
	}

	/**
	 * Poses an empty first-person bare arm when in combat mode:
	 * <ul>
	 * <li>During a weapon throw's follow-through, extends the main throwing arm forward and sweeps it down.</li>
	 * <li>When both hands are empty in combat mode, frames both fists cleanly at the bottom corners (leaving the center
	 * viewport clear).</li>
	 * <li>When holding a throwing weapon in the main hand with an empty off-hand, raises the empty off-hand low as a
	 * balance/aim guide.</li>
	 * </ul>
	 * Returns {@code true} if the arm was posed and should be rendered by the caller.
	 */
	public static boolean poseEmptyArm(LocalPlayer player, InteractionHand hand, HumanoidArm arm, PoseStack pose, float partialTicks) {
		if (FirstPersonCompat.bodyShown() || LedgeClient.active() || !CombatStance.on(player)) {
			return false;
		}
		boolean right = arm == HumanoidArm.RIGHT;
		float side = right ? 1.0F : -1.0F;

		// Throw follow-through on main hand
		if (hand == InteractionHand.MAIN_HAND) {
			float follow = WeaponThrowClient.followThrough(partialTicks);
			if (follow > 0.001F) {
				// Snaps forward at start (follow near 1), then eases back down
				float thrust = Mth.sin(follow * Mth.PI);
				pose.translate(side * (-0.12F * thrust), -0.06F - 0.10F * (1.0F - follow), -0.32F * thrust);
				pose.rotateDegrees(Axis.XP, -28.0F * thrust);
				pose.rotateDegrees(Axis.YP, side * 18.0F * thrust);
				return true;
			}
		}

		// Off-hand aim/balance guide when holding a throwing weapon in main hand
		if (hand == InteractionHand.OFF_HAND && player.getMainHandItem().getItem() instanceof ThrowingWeaponItem) {
			pose.translate(side * -0.08F, -0.14F, -0.10F);
			pose.rotateDegrees(Axis.XP, 12.0F);
			pose.rotateDegrees(Axis.YP, side * -18.0F);
			pose.rotateDegrees(Axis.ZP, side * 12.0F);
			return true;
		}

		// Bare-handed combat guard: both fists up in the bottom corners, keeping the center clear. (2026-12-09) Andy: "the
		// fist combat stance seems to have disappeared": sunk 0.13 and tipped 16 degrees down from vanilla's low arm, the
		// fists sat below the screen. Now raised into the corners and tipped up, the way a guard is held.
		if (player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()) {
			int stance = GuardStances.stance(player);
			float stanceY = stance == GuardStances.HIGH ? 0.04F : stance == GuardStances.LOW ? -0.04F : 0.0F;
			float bob = Mth.sin((player.tickCount + partialTicks) * 0.14F) * 0.012F;
			pose.translate(side * FIST_IN, FIST_UP + stanceY + bob, FIST_BACK);
			pose.rotateDegrees(Axis.XP, FIST_TILT);
			pose.rotateDegrees(Axis.YP, side * FIST_TURN);
			pose.rotateDegrees(Axis.ZP, side * FIST_ROLL);
			lineGuard(player, right, side, pose);
			if (hand == InteractionHand.MAIN_HAND) {
				float wind = wind(player, partialTicks);
				if (wind > 0.001F) {
					cock(pose, side, wind);
				}
			}
			return true;
		}

		return false;
	}

	// ---- the fists' guard on its line (Andy, 2026-12-17: "the arrow slit, bastion and long guard should be the guard poses
	// for their respective lines"): raised with the guard key, each line holds its boxing style's guard (BoxingPoses has
	// the body's), eased in and from line to line. A hand's shift: in toward the middle, up, back toward you (blocks),
	// then tipped (up below 0), turned (in below 0) and rolled (as FIST_ROLL), in degrees. The lead hand is the left, but
	// the Bastion's, which is southpaw: its lead is the right.
	/** The Arrow Slit's (high): both gloves up before the face, the slit between them to look through. */
	static final float[] SLIT_HAND = {0.16F, 0.2F, 0.06F, -14.0F, -10.0F, 8.0F};
	/** The Long Guard's (middle): the lead arm out long toward the foe, the rear glove up by the chin. */
	static final float[] LONG_LEAD = {0.12F, 0.12F, -0.2F, -10.0F, -6.0F, 0.0F}, LONG_REAR = {0.08F, 0.16F, 0.08F, -12.0F, -8.0F, 6.0F};
	/** The Bastion's (low): the lead forearm low across the belly, the rear glove tight to the jaw. */
	static final float[] BASTION_LEAD = {0.2F, -0.04F, 0.02F, 6.0F, -22.0F, 34.0F}, BASTION_REAR = {0.1F, 0.18F, 0.08F, -14.0F, -10.0F, 8.0F};
	/** How fast the fists ease into a guard, out of it and from line to line (per second). */
	static final float LINE_EASE = 16.0F;
	/** How much of each line's guard is shown just now: high, middle, low (0 to 1 each, eased). */
	private static final float[] lineShown = new float[3];
	private static long lineNanos;

	/**
	 * Lays the raised guard of the fists' line over the fists' first-person framing (the hand {@code right}, {@code side} 1
	 * or -1): the bare fists' here, and worn fist gear's or a boxer's ({@code FangGauntletsClient#firstPersonGuard}).
	 */
	public static void lineGuard(LocalPlayer player, boolean right, float side, PoseStack pose) {
		boolean up = com.jaymospowers.client.boxing.BoxingPoses.guardUp(player);
		int line = GuardStances.stance(player);
		long now = System.nanoTime();
		float dt = lineNanos == 0L ? 0.016F : Math.min(0.1F, (now - lineNanos) / 1.0E9F);
		lineNanos = now;
		float step = 1.0F - (float) Math.exp(-LINE_EASE * dt);
		for (int i = 0; i < 3; i++) {
			float want = up && line == (i == 0 ? GuardStances.HIGH : i == 1 ? GuardStances.MID : GuardStances.LOW) ? 1.0F : 0.0F;
			lineShown[i] += (want - lineShown[i]) * step;
		}
		shift(pose, side, SLIT_HAND, lineShown[0]);
		shift(pose, side, right ? LONG_REAR : LONG_LEAD, lineShown[1]);
		shift(pose, side, right ? BASTION_LEAD : BASTION_REAR, lineShown[2]);
	}

	private static void shift(PoseStack pose, float side, float[] hand, float weight) {
		if (weight < 0.001F) {
			return;
		}
		pose.translate(-side * hand[0] * weight, hand[1] * weight, hand[2] * weight);
		pose.rotateDegrees(Axis.XP, hand[3] * weight);
		pose.rotateDegrees(Axis.YP, side * hand[4] * weight);
		pose.rotateDegrees(Axis.ZP, side * hand[5] * weight);
	}

	/** The fist drawn back for a held blow: back toward you, out and a little up, turned out. */
	private static void cock(PoseStack pose, float side, float wind) {
		float ease = wind * (2.0F - wind);
		pose.translate(side * 0.06F * ease, 0.04F * ease, 0.22F * ease);
		pose.rotateDegrees(Axis.XP, 16.0F * ease);
		pose.rotateDegrees(Axis.YP, side * -14.0F * ease);
	}

	/**
	 * How far the local player's held blow is drawn back (0 to 1), eased so the swing coming out on the let-go starts from
	 * it. A blow is held from {@link HeavyHold#CATCH} ticks in; it's drawn back from the tick after, so a plain click
	 * barely moves.
	 */
	static float wind(LocalPlayer player, float partialTicks) {
		HeavyHold.Hold hold = player.getAttached(HeavyHold.HOLD);
		float want = 0.0F;
		if (hold != null && hold.released() < 0L) {
			float age = player.level().getGameTime() - hold.start() + partialTicks - HeavyHold.CATCH - 1.0F;
			want = Mth.clamp(age / WIND_TICKS, 0.0F, 1.0F);
		}
		long now = System.nanoTime();
		float dt = windNanos == 0L ? 0.016F : Math.min(0.1F, (now - windNanos) / 1.0E9F);
		windNanos = now;
		windShown += (want - windShown) * (1.0F - (float) Math.exp(-WIND_FOLLOW * dt));
		if (want == 0.0F && windShown < 0.002F) {
			windShown = 0.0F;
		}
		return windShown;
	}

	private static float smoothStep(int hand) {
		long now = System.nanoTime();
		float dt = LAST_NANOS[hand] == 0L ? 0.016F : Math.min(0.1F, (now - LAST_NANOS[hand]) / 1.0E9F);
		LAST_NANOS[hand] = now;
		return 1.0F - (float)Math.exp(-SMOOTH * dt);
	}
}
