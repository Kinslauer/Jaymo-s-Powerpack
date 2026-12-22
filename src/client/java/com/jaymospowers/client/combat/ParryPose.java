package com.jaymospowers.client.combat;

import com.jaymospowers.client.PoseBlend;
import com.jaymospowers.client.PoseTakeover;
import com.jaymospowers.client.power.web.FirstPersonCompat;
import com.jaymospowers.client.power.wind.CombatAnimCompat;
import com.jaymospowers.combat.Armed;
import com.jaymospowers.combat.Guard;
import com.jaymospowers.combat.GuardStances;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * A weapon's guard as a body holds it (Andy's picks from Star Wars: Galaxy in a Cube, ideas only: see {@link Armed}).
 * The guard ({@link Guard}) had its timing bar and its sparks, but the body only lifted an arm. Now:
 * <ul>
 * <li>Held up, the blade is carried across the body, the weapon shoulder forward.</li>
 * <li>When a blow meets it ({@link Armed#MET}, synced to everyone) the guard goes to the line it came on for
 * {@link #HOLD_TICKS}: <b>high</b> (the blade over the head, for a blow from above), <b>low</b> (dropped before the
 * legs, the point down, for one from below) or <b>hanging</b> (point down across the far side); blows at your own
 * height take the high and hanging guards turn about.</li>
 * <li>The blow rocks the body back ({@link #RECOIL_TICKS}): hard on a plain block, barely on a parry.</li>
 * </ul>
 * On anything drawn with a humanoid model, so fighters who parry you (Kingdoms' MobParry, through
 * {@link com.jaymospowers.combat.ClashFx#met}) snap to the line too, guard raised or not. A shield is left to vanilla.
 * The powers' own guards (Darktide's, a Z Fighter's) keep their own poses.
 * <p>
 * Andy (2026-12-20): "the middle stance isnt a guard across the middle ... like it should be, and the two handed grip is
 * wrong". The middle guard ({@link #GUARD}) now lays the weapon across the body, the weapon arm out ahead and rolled so
 * the blade runs across the chest toward the other side, and it holds there: it no longer slides toward the high or low
 * guard as the eyes look up or down (that was Andy's 2026-12-01 ask, "the blade to track within the camera for
 * blocking"; the wheel's lines do that now). A weapon in both hands ({@code Grip#twoHanded}: a great weapon, a polearm, or
 * a one-hander taken in two by the grip switch) has the other hand on the haft beside the first ({@link #TWO_HAND_OTHER})
 * on every line, not held out to the side.
 */
public final class ParryPose {
	// ===== the knobs ================================================================================================
	/** After a blow is met: how long the guard stays on its line, and how long the body rocks from it (ticks). */
	static final float HOLD_TICKS = 9.0F, RECOIL_TICKS = 7.0F;
	/** Arm angles (x raised ahead when negative, y turned in toward the chest, z lifted out), weapon arm then other arm, as a right-hander's: the plain guard, then each line. */
	static final float[] GUARD = {-1.5F, 0.3F, 1.15F, -0.35F, 0.2F, 0.1F};
	/**
	 * A weapon in both hands: the other arm on the haft beside the weapon hand, for the middle guard, high, low, long and
	 * hanging (x raised ahead, y turned in, z lifted out, as the other arm's in each line above).
	 */
	static final float[] TWO_HAND_OTHER = {-1.2F, 0.27F, 0.0F}, TWO_HAND_HIGH = {-2.15F, 0.35F, -0.1F},
		TWO_HAND_LOW = {-0.25F, 0.0F, -0.75F}, TWO_HAND_LONG = {-0.65F, 0.0F, -0.7F}, TWO_HAND_HANGING = {-1.75F, 0.15F, 0.2F};
	static final float[] HIGH = {-2.35F, 0.55F, 0.45F, -0.2F, 0.0F, 0.3F};
	/** The low guard is kendo's gedan (Andy, 2026-12-21): the hands low in front, the body a little over them, the point at the foe's knees. */
	static final float[] LOW = {-0.15F, 0.15F, -0.2F, -0.5F, 0.1F, 0.1F};
	static final float[] HANGING = {-1.85F, -0.55F, 0.85F, -0.6F, 0.3F, 0.0F};
	/**
	 * The long guard (Andy, 2026-12-21: as the spear is couched): the hilt before the hip, the point up at the foe's face (a held
	 * weapon stands square to the arm, so the arm's lift is the point's); the other hand back.
	 */
	static final float[] LONG = {-0.6F, 0.15F, -0.2F, 0.25F, 0.0F, 0.25F};
	static final float[] LONG_HIPS = {0.08F, 0.2F, 0.0F, 0.6F};
	/** The hips with each: bent forward, the weapon shoulder turned forward, tipped (radians), and lowered (pixels). */
	static final float[] GUARD_HIPS = {0.05F, 0.2F, 0.0F, 0.3F};
	/**
	 * The clawed guard (the glass gauntlet, Rimeclaw), in place of the plain one: the claw hand high before the face,
	 * fingers spread toward the foe, the other hand drawn back to the hip, the body low and turned behind the claw.
	 */
	static final float[] CLAW = {-1.95F, 0.3F, 0.2F, 0.55F, -0.15F, 0.3F};
	static final float[] CLAW_HIPS = {0.14F, 0.45F, 0.0F, 1.3F};
	static final float[] HIGH_HIPS = {-0.05F, 0.1F, 0.0F, 0.6F};
	static final float[] LOW_HIPS = {0.22F, 0.15F, 0.0F, 0.9F};
	static final float[] HANGING_HIPS = {0.0F, -0.35F, -0.08F, 0.3F};
	/** The rock back from a blow: the hips (radians), the weapon arm driven back (radians), the body shoved back (pixels); and how much of it a parry takes. */
	static final float RECOIL_HIPS = 0.14F, RECOIL_ARM = 0.3F, RECOIL_BACK = 0.8F, PARRY_RECOIL = 0.4F;
	/** How quick the guard comes up (the weight's spring, times its usual), and how much snappier its springs are than a pose's. */
	static final float SPEED = 1.6F, STIFFNESS = 1.5F;
	// ================================================================================================================

	/**
	 * What's on a render state: whose it is (entity id), which arm guards, the line met ({@link Armed#HIGH}...; -1: only
	 * held up), how long ago (ticks; -1: nothing lately) and whether that was a parry.
	 */
	public record Parry(int id, boolean right, int line, float since, boolean parried, boolean dual, boolean claw, int stance, boolean twoHand,
		float angle) {
	}

	/**
	 * Andy's pick p2 (2026-12-22): a met guard turns to where the blade came in ({@link Armed.Met#angle}): the shoulders
	 * round toward its side, and the guard lifted for one from above or sunk for one from below (radians, pixels).
	 */
	static final float MEET_TURN = 0.35F, MEET_LIFT = 0.25F, MEET_SINK = 0.5F;

	/** How far up or down the eyes look (degrees) for a high or low guard to tip all the way it follows ({@link #STANCE_LOOK}). */
	static final float LOOK_FULL = 60.0F;
	/** (Guard stances) How far toward its line a high or low stance holds the guard, and how much of the look's follow it keeps (only within the line). */
	static final float STANCE_SHARE = 0.85F, STANCE_LOOK = 0.15F;

	private static float[] mixed(float[] from, float[] to, float t) {
		float[] out = new float[from.length];
		for (int i = 0; i < out.length; i++) {
			out[i] = from[i] + (to[i] - from[i]) * t;
		}
		return out;
	}

	/** Two blades guard crossed: how much lower the second arm is held than the first, and how much further across the body. */
	static final float CROSS_LOWER = 0.2F, CROSS_OVER = 0.25F;

	public static final RenderStateDataKey<Parry> KEY = RenderStateDataKey.create(() -> "jaymospowers:parry_pose");
	private static final RenderStateDataKey<Boolean> FISTS = RenderStateDataKey.create(() -> "jaymospowers:camera_fists");
	private static final PoseBlend.Channel BLEND = PoseBlend.channel("parry");

	private ParryPose() {
	}

	/** From the living renderer's extractRenderState (players and mobs alike). */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		state.setData(FISTS, null);
		FieryCombatClient.Clip clip = entity instanceof net.minecraft.world.entity.player.Player player
			? FieryCombatClient.overrideClip(player) : null;
		if (clip != null) {
			if ((clip.group().equals("stance") || clip.group().equals("guard"))
				&& entity.getMainHandItem().isEmpty() && entity.getOffhandItem().isEmpty()) {
				state.setData(FISTS, Boolean.TRUE);
			}
			state.setData(KEY, null);
			state.setData(FieryCombatClient.SHOWN, Boolean.TRUE);
			return;
		}
		state.setData(FieryCombatClient.SHOWN, null);
		state.setData(KEY, parry(entity, partialTicks));
	}

	private static @Nullable Parry parry(LivingEntity entity, float partialTicks) {
		if (!entity.isAlive()) {
			return null;
		}
		// (a long or hanging guard held lowered is drawn as up: GuardForms.HELD)
		boolean up = entity.isUsingItem() && Guard.weaponGuard(entity.getUseItem()) || com.jaymospowers.combat.GuardForms.held(entity);
		Armed.Met met = entity.getAttached(Armed.MET);
		float since = met == null ? -1.0F : entity.level().getGameTime() - met.time() + partialTicks;
		boolean lately = since >= 0.0F && since < HOLD_TICKS;
		if (!up && !lately) {
			return null;
		}
		boolean right = entity.getMainArm() == HumanoidArm.RIGHT;
		if (up && entity.isUsingItem() && entity.getUsedItemHand() == InteractionHand.OFF_HAND) {
			right = !right;
		}
		return new Parry(entity.getId(), right, lately ? met.line() : -1, lately ? since : -1.0F, lately && met.parried(), Armed.dual(entity),
			up && com.jaymospowers.power.arsenal.GlassGauntlet.clawed(entity.getUseItem()), GuardStances.form(entity),
			com.jaymospowers.combat.Grip.twoHanded(entity) && entity.getOffhandItem().isEmpty(), lately ? met.angle() : Float.NaN);
	}

	/** Right after a model is animated (for the layers, and as each model is drawn). */
	public static void applyModel(Model<?> m, Object s) {
		if (!(m instanceof HumanoidModel<?> h) || !(s instanceof LivingEntityRenderState state)) {
			return;
		}
		// Leave a sightline between the resting fists on the camera body, including its clothing layers.
		if (Boolean.TRUE.equals(state.getData(FISTS)) && FirstPersonCompat.isCameraBody(state)) {
			h.rightArm.x -= 1.25F;
			h.leftArm.x += 1.25F;
			h.rightArm.y += 1.5F;
			h.leftArm.y += 1.5F;
		}
		Parry parry = state.getData(KEY);
		boolean on = parry != null && state.deathTime <= 0.0F && !CombatAnimCompat.firstPersonPass(state)
			&& (state instanceof AvatarRenderState player ? !PoseTakeover.posedOtherwise(player) : !PoseTakeover.mobPosedOtherwise(state));
		Integer mob = state.getData(PoseTakeover.MOB_ID);
		int id = parry != null ? parry.id() : state instanceof AvatarRenderState avatar ? avatar.id : mob != null ? mob : -1;
		if (id < 0) {
			return;
		}
		PoseBlend.Track track = BLEND.track(id, on, 0.0F, SPEED);
		if (track == null || SwingElbows.attacking(state)) {
			return;
		}
		if (!on) {
			track.apply(h, null);
			return;
		}
		// (two), the other hand on the haft when the weapon is in both hands
		float[] arms, hips, two;
		switch (parry.line()) {
			case Armed.HIGH -> {
				arms = HIGH;
				hips = HIGH_HIPS;
				two = TWO_HAND_HIGH;
			}
			case Armed.LOW -> {
				arms = LOW;
				hips = LOW_HIPS;
				two = TWO_HAND_LOW;
			}
			case Armed.HANGING -> {
				arms = HANGING;
				hips = HANGING_HIPS;
				two = TWO_HAND_HANGING;
			}
			default -> {
				arms = parry.claw() ? CLAW : GUARD;
				hips = parry.claw() ? CLAW_HIPS : GUARD_HIPS;
				two = TWO_HAND_OTHER;
				if (!parry.claw() && (parry.stance() == GuardStances.LONG || parry.stance() == GuardStances.HANGING)) {
					// (Hellish Quart picks) the guard forms are held as they are: the point out, or hanging over the head
					boolean hanging = parry.stance() == GuardStances.HANGING;
					arms = hanging ? HANGING : LONG;
					hips = hanging ? HANGING_HIPS : LONG_HIPS;
					two = hanging ? TWO_HAND_HANGING : TWO_HAND_LONG;
				} else if (!parry.claw() && parry.stance() != GuardStances.MID) {
					// (guard stances) held on its line, the look only tips it a little further along it
					boolean high = parry.stance() == GuardStances.HIGH;
					float look = Mth.clamp(state.xRot / LOOK_FULL, -1.0F, 1.0F) * (high ? -1.0F : 1.0F);
					float t = Mth.clamp(STANCE_SHARE + look * STANCE_LOOK, 0.0F, 1.0F);
					arms = mixed(arms, high ? HIGH : LOW, t);
					hips = mixed(hips, high ? HIGH_HIPS : LOW_HIPS, t);
					two = mixed(two, high ? TWO_HAND_HIGH : TWO_HAND_LOW, t);
				}
				// (Andy, 2026-12-20) the middle guard holds across the body wherever the eyes look
			}
		}
		// the rock back: sharp at the blow, gone by RECOIL_TICKS
		float k = parry.since() >= 0.0F && parry.since() < RECOIL_TICKS ? 1.0F - parry.since() / RECOIL_TICKS : 0.0F;
		k = k * k * (parry.parried() ? PARRY_RECOIL : 1.0F);
		float side = parry.right() ? 1.0F : -1.0F;
		int mainArm = parry.right() ? PoseBlend.RIGHT_ARM : PoseBlend.LEFT_ARM, otherArm = parry.right() ? PoseBlend.LEFT_ARM : PoseBlend.RIGHT_ARM;
		PoseBlend.Frame f = new PoseBlend.Frame(h);
		f.set(mainArm, arms[0] + RECOIL_ARM * k, -side * arms[1], side * arms[2]);
		if (parry.dual()) {
			// a blade in each hand: the other comes up behind the first, the two crossed before the body
			f.set(otherArm, arms[0] + RECOIL_ARM * k + CROSS_LOWER, side * (arms[1] + CROSS_OVER), -side * arms[2]);
		} else if (parry.twoHand() && !parry.claw()) {
			// (Andy, 2026-12-20) both hands on it: the other on the haft beside the weapon hand, rocked back with it
			f.set(otherArm, two[0] + RECOIL_ARM * k, side * two[1], -side * two[2]);
		} else {
			f.set(otherArm, arms[3], side * arms[4], -side * arms[5]);
		}
		float pitch = hips[0] - RECOIL_HIPS * k, yaw = -side * hips[1], sink = 0.0F;
		if (!Float.isNaN(parry.angle()) && parry.since() >= 0.0F) {
			// (Andy's pick p2) turned to the blade: held while the guard stays on the line, eased off as it lets go
			float hold = 1.0F - Mth.clamp((parry.since() - (HOLD_TICKS - 3.0F)) / 3.0F, 0.0F, 1.0F);
			float a = parry.angle() * Mth.DEG_TO_RAD;
			yaw += Mth.sin(a) * MEET_TURN * hold;
			float up = Mth.cos(a);
			f.add(mainArm, -Math.max(0.0F, up) * MEET_LIFT * hold);
			sink = Math.max(0.0F, -up) * MEET_SINK * hold;
		}
		f.set(PoseBlend.HIP_PITCH, pitch);
		f.set(PoseBlend.HIP_YAW, yaw);
		f.set(PoseBlend.HIP_ROLL, side * hips[2]);
		f.set(PoseBlend.DROP, hips[3] + sink);
		f.set(PoseBlend.FORWARD, -RECOIL_BACK * k);
		// the head stays on the foe
		f.add(PoseBlend.HEAD, -pitch);
		f.add(PoseBlend.HEAD + 1, -yaw);
		track.apply(h, f, STIFFNESS);
	}
}
