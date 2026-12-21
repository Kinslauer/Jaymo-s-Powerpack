package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.client.LedgeClient;
import com.jaymoskitchen.pw.client.armory.TaczFirstPerson;
import com.jaymoskitchen.pw.client.power.web.FirstPersonCompat;
import com.jaymoskitchen.pw.combat.Armed;
import com.jaymoskitchen.pw.combat.CombatStance;
import com.jaymoskitchen.pw.combat.GuardStances;
import com.jaymoskitchen.pw.combat.HeavyHold;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * First-person combat framing and weapon stances: keeps held weapons and bare fists low and wide in combat mode so the
 * center of the viewport stays unobstructed, gives each weapon class its own ready pose, previews your active
 * {@link GuardStances} line (High / Mid / Low) before you raise your guard, and poses the mid-fight weapon throw wind-up
 * and follow-through.
 * <p>A held blow of the string (a heavy, {@link HeavyHold}) is drawn back while the attack key is down and goes when it's
 * let go (Andy, 2026-12-10: "charged attacks fire immediately when they should play the windup, then attack on release"):
 * the weapon or fist cocks back ({@link #wind}), and the swing comes out on the let-go. The wind-up is part of the blow,
 * so it shows with the wheel's Stance Hands switch off too ({@code ViewToggles}); the rest of the stance doesn't.
 */
public final class FirstPersonCombatStance {
	/** Exponential smoothing rate (per second) for weapon stance transitions so switching weapons or lines glides smoothly. */
	private static final float SMOOTH = 14.0F;

	/** The bare fists' guard, from vanilla's own low arm: in toward the middle, up, back toward you (blocks), tipped up, turned in, rolled (degrees). */
	static final float FIST_IN = -0.08F, FIST_UP = 0.1F, FIST_BACK = 0.05F, FIST_TILT = -12.0F, FIST_TURN = -12.0F, FIST_ROLL = 6.0F;

	/** A held blow's draw-back: ticks to fully cocked (after the tick that tells a held key from a click), and how fast the shown share follows (per second). */
	static final float WIND_TICKS = 6.0F, WIND_FOLLOW = 22.0F;
	/** How quickly the bare fists come up for the block and drop again ({@link #cover}). */
	static final float COVER_FOLLOW = 26.0F;
	private static float coverOff;
	private static long coverNanos;

	private static long lastNanos, windNanos;
	private static float curX, curY, curZ, curPitch, curYaw, curRoll;
	/** The draw-back shown just now (0 to 1), eased toward the held blow's. */
	private static float windShown;

	private FirstPersonCombatStance() {
	}

	/**
	 * Applies low-profile FOV framing, weapon-class ready stance, High/Mid/Low preview, and throw wind-up to a held weapon
	 * in first person (called right before {@code ItemStackRenderState#submit}).
	 */
	public static void poseHeld(LocalPlayer player, InteractionHand hand, ItemStack stack, PoseStack pose, float partialTicks) {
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
		boolean throwingItem = false; // (no throwing weapons in Kitchen: those are Powers' Armory)
		if (kind == null && !throwingItem) {
			return;
		}
		boolean stanceOn = com.jaymoskitchen.pw.client.ViewToggles.stance();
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

		// Subtle High / Mid / Low guard-stance preview on the main weapon
		if (hand == InteractionHand.MAIN_HAND) {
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
			// the Q throw's wind-up (WeaponThrowClient), or a held blow's (HeavyHold): cock the weapon back and up-outward
			float wind = Math.max(WeaponThrowClient.windup(partialTicks), wind(player, partialTicks));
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

		if (!stanceOn) {
			// (the stance switched off on the wheel: only a throw's or a held blow's wind-up moves the weapon)
			float wind = hand == InteractionHand.MAIN_HAND ? Math.max(WeaponThrowClient.windup(partialTicks), windShown) : 0.0F;
			float ease = wind * (2.0F - wind);
			tx = 0.12F * ease;
			ty = 0.16F * ease;
			tz = 0.18F * ease;
			tPitch = 34.0F * ease;
			tYaw = -18.0F * ease;
			tRoll = -24.0F * ease;
		}

		if (hand == InteractionHand.MAIN_HAND) {
			float alpha = smoothStep();
			curX = Mth.lerp(alpha, curX, tx);
			curY = Mth.lerp(alpha, curY, ty);
			curZ = Mth.lerp(alpha, curZ, tz);
			curPitch = Mth.lerp(alpha, curPitch, tPitch);
			curYaw = Mth.lerp(alpha, curYaw, tYaw);
			curRoll = Mth.lerp(alpha, curRoll, tRoll);
			tx = curX;
			ty = curY;
			tz = curZ;
			tPitch = curPitch;
			tYaw = curYaw;
			tRoll = curRoll;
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
		if (FirstPersonCompat.bodyShown() || LedgeClient.active()) {
			return false;
		}
		boolean right = arm == HumanoidArm.RIGHT;
		float side = right ? 1.0F : -1.0F;
		// the grapple's hands (grabbing, its blows, straining against a hold): in or out of combat mode
		if (FirstPersonGrapple.pose(player, hand, side, pose, partialTicks)) {
			return true;
		}
		if (!CombatStance.on(player)) {
			return false;
		}
		// the Q throw's follow-through on the main hand, now empty (shown even with the stance switched off on the wheel, as
		// a held blow's wind-up is)
		if (hand == InteractionHand.MAIN_HAND) {
			float follow = WeaponThrowClient.followThrough(partialTicks);
			if (follow > 0.001F) {
				// snaps forward at first (follow near 1), then eases back down
				float thrust = Mth.sin(follow * Mth.PI);
				pose.translate(side * (-0.12F * thrust), -0.06F - 0.10F * (1.0F - follow), -0.32F * thrust);
				pose.rotateDegrees(Axis.XP, -28.0F * thrust);
				pose.rotateDegrees(Axis.YP, side * 18.0F * thrust);
				return true;
			}
		}
		float wind = hand == InteractionHand.MAIN_HAND ? wind(player, partialTicks) : 0.0F;
		if (!com.jaymoskitchen.pw.client.ViewToggles.stance()) {
			// (the stance switched off on the wheel: only a held blow's wind-up draws the fist back, from vanilla's low arm)
			if (wind <= 0.001F || !player.getMainHandItem().isEmpty()) {
				return false;
			}
			cock(pose, side, wind);
			return true;
		}


		// Off-hand aim/balance guide when holding a throwing weapon in main hand
		if (false) {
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
			// (a lead punch picked into the string is the off hand's: StringMoves)
			com.jaymoskitchen.pw.combat.StringMoves punch = punchShown(player);
			if (hand == InteractionHand.MAIN_HAND ? punch == null || !punch.lead : punch != null && punch.lead) {
				jab(pose, side, player.getSwingAnimation(partialTicks), punch);
			}
			cover(pose, side, hand == InteractionHand.MAIN_HAND ? coverShown(player) : coverOff);
			pose.translate(side * FIST_IN, FIST_UP + stanceY + bob, FIST_BACK);
			pose.rotateDegrees(Axis.XP, FIST_TILT);
			pose.rotateDegrees(Axis.YP, side * FIST_TURN);
			pose.rotateDegrees(Axis.ZP, side * FIST_ROLL);
			if (wind > 0.001F) {
				cock(pose, side, wind);
			}
			return true;
		}

		return false;
	}

	/**
	 * The guard's own punch: the fist snaps out from its corner toward the crosshair and comes back to guard. Vanilla's
	 * empty-hand swing, laid over the raised guard, only shrugged the fist sideways (Andy, Vanilla+ 2026-12-10: "I DIDNT SEE
	 * FIRST PERSON PUNCH"), so the guard draws it and hands vanilla no swing ({@link #ownsSwing}).
	 */
	private static void jab(PoseStack pose, float side, float attack, com.jaymoskitchen.pw.combat.@Nullable StringMoves punch) {
		if (attack <= 0.0F) {
			return;
		}
		// out fast on the first third, back to guard over the rest
		float thrust = attack < 0.3F ? Mth.sin(attack / 0.3F * Mth.HALF_PI) : Mth.cos((attack - 0.3F) / 0.7F * Mth.HALF_PI);
		// (a body shot goes in low)
		float low = punch != null && punch.body ? -0.2F * thrust : 0.0F;
		com.jaymoskitchen.pw.combat.StringMoves.Shape shape = punch == null ? com.jaymoskitchen.pw.combat.StringMoves.Shape.STRAIGHT : punch.shape;
		switch (shape) {
			case HOOK -> {
				// out wide, then swept in level toward the middle
				pose.translate(side * (0.1F - 0.44F * thrust), 0.1F * thrust + low, -0.4F * thrust);
				pose.rotateDegrees(Axis.YP, side * 32.0F * thrust);
				pose.rotateDegrees(Axis.ZP, side * -18.0F * thrust);
			}
			case RISING -> {
				// up from below, the knuckles turned up
				pose.translate(side * -0.18F * thrust, 0.26F * thrust + low, -0.36F * thrust);
				pose.rotateDegrees(Axis.XP, -30.0F * thrust);
			}
			case OVERHAND -> {
				// looped over the top and down onto the line
				pose.translate(side * -0.22F * thrust, 0.06F * thrust + 0.18F * Mth.sin(thrust * Mth.PI), -0.55F * thrust);
				pose.rotateDegrees(Axis.XP, 15.0F * thrust);
				pose.rotateDegrees(Axis.YP, side * 10.0F * thrust);
			}
			default -> {
				pose.translate(side * -0.24F * thrust, 0.12F * thrust + low, -0.62F * thrust);
				pose.rotateDegrees(Axis.YP, side * 14.0F * thrust);
				pose.rotateDegrees(Axis.XP, (low != 0.0F ? 6.0F : -10.0F) * thrust);
			}
		}
	}

	/**
	 * The punch of the string {@code player} is throwing just now, if it's one of the extra ones picked into it
	 * ({@code StringMoves}: its hand and the way it travels), else null (the gauntlet's own, drawn as a straight punch).
	 */
	private static com.jaymoskitchen.pw.combat.@Nullable StringMoves punchShown(LocalPlayer player) {
		com.jaymoskitchen.pw.combat.CombatMode.Shown shown = player.getAttached(com.jaymoskitchen.pw.combat.CombatMode.SWING);
		if (shown == null || player.level().getGameTime() - shown.start() > shown.impact() + 10L) {
			return null;
		}
		com.jaymoskitchen.pw.combat.StringMoves move = com.jaymoskitchen.pw.combat.StringMoves.of(shown.index());
		return move != null && move.punch() ? move : null;
	}

	/**
	 * Both fists brought up in toward the face for the bare-fisted block ({@code BareGuard}), {@code k} of the way (0 to 1):
	 * in from the corners, up to the chin, knuckles up, leaving the crosshair clear between them.
	 */
	private static void cover(PoseStack pose, float side, float k) {
		if (k <= 0.0F) {
			return;
		}
		float ease = k * k * (3.0F - 2.0F * k);
		// (turned about the eye, before the guard's own placing: kept small, or the fists swing off the screen)
		pose.translate(side * -0.16F * ease, 0.16F * ease, 0.04F * ease);
		pose.rotateDegrees(Axis.YP, side * 10.0F * ease);
	}

	/**
	 * How far up the bare fists are ({@link #cover}), eased toward the guard key's state; asked once a frame for the main
	 * hand, and the off hand follows with the same value ({@link #coverOff}).
	 */
	private static float coverShown(LocalPlayer player) {
		float want = com.jaymoskitchen.pw.combat.BareGuard.up(player) ? 1.0F : 0.0F;
		long now = System.nanoTime();
		float dt = coverNanos == 0L ? 0.016F : Math.min(0.1F, (now - coverNanos) / 1.0E9F);
		coverNanos = now;
		coverOff += (want - coverOff) * (1.0F - (float) Math.exp(-COVER_FOLLOW * dt));
		if (want == 0.0F && coverOff < 0.002F) {
			coverOff = 0.0F;
		}
		return coverOff;
	}

	/**
	 * Whether the raised bare-fisted guard draws the main hand's punch itself ({@link #jab}), or the grapple's hands are up
	 * ({@link FirstPersonGrapple}), so vanilla's swing is left out.
	 */
	public static boolean ownsSwing(LocalPlayer player, InteractionHand hand) {
		if (hand == InteractionHand.MAIN_HAND && !FirstPersonCompat.bodyShown() && !LedgeClient.active() && FirstPersonGrapple.showing(player)) {
			return true;
		}
		return hand == InteractionHand.MAIN_HAND && com.jaymoskitchen.pw.client.ViewToggles.stance() && CombatStance.on(player) && !FirstPersonCompat.bodyShown()
			&& !LedgeClient.active() && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty();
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

	private static float smoothStep() {
		long now = System.nanoTime();
		float dt = lastNanos == 0L ? 0.016F : Math.min(0.1F, (now - lastNanos) / 1.0E9F);
		lastNanos = now;
		return 1.0F - (float)Math.exp(-SMOOTH * dt);
	}
}
