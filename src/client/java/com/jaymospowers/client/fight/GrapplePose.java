package com.jaymospowers.client.fight;

import com.jaymospowers.client.PoseBlend;
import com.jaymospowers.fight.Seize;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The grapple ({@link Seize}), drawn for everyone. Andy (2026-12-08): "it should also animate both hands sweeping forward,
 * then attaching if the grab goes through." With F + attack held the hands draw back out to the sides ({@link Seize#READY});
 * let go, both arms swing out wide and sweep forward and in together, closing in front of the chest like scooping someone
 * up (the main arm alone for something smaller than a person, the other out for balance); caught, the hands stay on it,
 * straining. Closing on air ({@link Seize#MISS}) the hands clap together past each other and the body stumbles forward.
 * Holding: winding a punch draws the main fist back while the other hand keeps hold; winding a throw or heaving up a slam
 * takes both arms up over the shoulder; the springs ({@link PoseBlend}) carry the arms through when it lets go.
 * <p>
 * (Vanilla+, Andy 2026-12-11: "no animation for attacks while grabbed") The blows thrown from the hold play their own motion
 * ({@link Seize#BLOW}): a jab snaps the main fist out at the foe and back to its hold, a punch drives the main arm straight
 * through as the other hand lets go and comes back to the chest, and a slam drives both arms down from over the head with the
 * body bent into it. The punch and the slam play on after the hold ends.
 */
public final class GrapplePose {
	/** How far the reach turns the chest (radians at the most) and leans into it. */
	static final float BODY_TURN = 0.3F, BODY_TURN_MAX = 0.45F, LEAN = 0.1F;
	/** The hands' spread inward (radians), the strain's size and beat. */
	static final float SPREAD = 0.14F, STRAIN = 0.025F, STRAIN_BEAT = 1.7F;
	/** The punch's fist drawn back (arm pitch, radians, - is forward), the throw's and slam's arms up over the head. */
	static final float FIST_BACK = 0.35F, OVERHEAD = -Mth.PI + 0.35F;
	/** The free arm out for balance with one hand on it. */
	static final float FREE_ARM = -0.35F, FREE_OUT = 0.25F;
	/** Drawn back, ready: the arms low ahead (pitch), turned out and lifted out to the sides; the crouch into it. */
	static final float READY_PITCH = -0.55F, READY_OUT = 0.9F, READY_LIFT = 0.35F, READY_CROUCH = 0.08F;
	/** The sweep: the share of it spent swinging the arms out wide, and how wide (radians turned out). */
	static final float SWEEP_OPEN = 0.3F, SWEEP_WIDE = 1.15F;
	/** A miss: how far the hands cross past each other (radians), and the stumble's lean. */
	static final float CLAP_CROSS = 0.3F, STUMBLE_LEAN = 0.28F;
	private static final PoseBlend.Channel BLEND = PoseBlend.channel("grapple");

	private GrapplePose() {
	}

	/** Whether {@code player} is in a grapple now or finishing a blow from one, so no other fight pose has the arms. */
	static boolean poses(Player player) {
		Seize.Blow blow = player.getAttached(Seize.BLOW);
		return Seize.grappling(player) || blow != null && blow.progress(player.level().getGameTime()) >= 0.0F;
	}

	/** Whether this body's hands are on somebody, or finishing a blow from there: not while they're drawn back, sweep in or close on air. */
	static boolean on(AvatarRenderState state) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || !(minecraft.level.getEntity(state.id) instanceof Player player) || !poses(player)) {
			return false;
		}
		Seize.Grab grab = player.getAttached(Seize.GRAB);
		return grab == null || grab.phase() == Seize.HOLD || grab.phase() == Seize.SLAM;
	}

	public static void applyModel(Model<?> model, Object state) {
		if (!(state instanceof AvatarRenderState avatar) || !(model instanceof HumanoidModel<?> humanoid)) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return;
		}
		Entity self = minecraft.level.getEntity(avatar.id);
		Seize.Grab grab = self == null ? null : self.getAttached(Seize.GRAB);
		Seize.Blow blow = self == null ? null : self.getAttached(Seize.BLOW);
		float blowNow = minecraft.level.getGameTime() + (avatar.ageInTicks - (float) Math.floor(avatar.ageInTicks));
		float blowT = blow == null ? -1.0F : blow.progress(blowNow);
		boolean on = (grab != null || blowT >= 0.0F) && avatar.deathTime <= 0.0F;
		PoseBlend.Track track = BLEND.track(avatar.id, on);
		if (track == null) {
			return;
		}
		if (!on) {
			track.apply(humanoid, null);
			return;
		}
		boolean after = blowT >= 0.0F && blow.kind() != Seize.BLOW_JAB;
		if (grab == null || after && grab.phase() != Seize.HOLD && grab.phase() != Seize.SLAM) {
			// the hold has let go on a punch or a slam: its motion plays out
			if (after) {
				blowAfter(humanoid, avatar, track, blow.kind(), blowT);
			} else {
				track.apply(humanoid, null);
			}
			return;
		}
		Entity foe = minecraft.level.getEntity(grab.target());
		float partial = avatar.ageInTicks - (float) Math.floor(avatar.ageInTicks);
		float now = minecraft.level.getGameTime() + partial;
		float age = now - grab.since();
		boolean right = avatar.mainArm != HumanoidArm.LEFT;
		float side = right ? 1.0F : -1.0F;
		int mainArm = right ? PoseBlend.RIGHT_ARM : PoseBlend.LEFT_ARM, offArm = right ? PoseBlend.LEFT_ARM : PoseBlend.RIGHT_ARM;
		// each arm's own side: + for the right arm, - for the left (turned out is that sign, in the other)
		float mainSide = mainArm == PoseBlend.RIGHT_ARM ? 1.0F : -1.0F, offSide = -mainSide;
		PoseBlend.Frame f = new PoseBlend.Frame(humanoid);
		if (grab.phase() == Seize.READY) {
			float in = PoseBlend.smooth(age / 4.0F);
			for (int arm : new int[] {mainArm, offArm}) {
				float s = arm == mainArm ? mainSide : offSide;
				f.mix(arm, READY_PITCH, s * READY_OUT, s * READY_LIFT, in);
				f.shake(arm, Mth.sin(avatar.ageInTicks * STRAIN_BEAT * 0.5F) * STRAIN);
			}
			f.set(PoseBlend.HIP_PITCH, READY_CROUCH * in);
			track.apply(humanoid, f);
			return;
		}
		// where the hands go: the foe's chest, or straight ahead at chest height with nothing there
		float aimY = 0.0F, pitchDown = 0.0F;
		if (foe != null) {
			Vec3 shoulder = self.position().add(0.0, self.getBbHeight() * 0.8, 0.0);
			Vec3 to = foe.getBoundingBox().getCenter().add(0.0, foe.getBbHeight() * 0.25, 0.0).subtract(shoulder);
			double horizontal = Math.sqrt(to.x * to.x + to.z * to.z);
			float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
			aimY = Mth.wrapDegrees(yaw - avatar.bodyRot) * Mth.DEG_TO_RAD;
			pitchDown = (float) -Mth.atan2(to.y, horizontal);
		}
		float turn = Mth.clamp(aimY * BODY_TURN, -BODY_TURN_MAX, BODY_TURN_MAX);
		float out = -Mth.HALF_PI + pitchDown;
		if (grab.phase() == Seize.MISS) {
			// the hands close on air: clapped past each other, the body stumbling on after them
			float t = Mth.clamp(age / Seize.STUMBLE_TICKS, 0.0F, 1.0F);
			float lean = STUMBLE_LEAN * Mth.sin(Mth.PI * Math.min(1.0F, t * 1.4F));
			f.set(PoseBlend.HIP_PITCH, lean);
			for (int arm : grab.both() ? new int[] {mainArm, offArm} : new int[] {mainArm}) {
				float s = arm == mainArm ? mainSide : offSide;
				f.set(arm, out - lean, -s * CLAP_CROSS, 0.0F);
			}
			if (!grab.both()) {
				f.mix(offArm, FREE_ARM, 0.0F, -side * FREE_OUT, 1.0F);
			}
			f.add(PoseBlend.HEAD, -lean);
			track.apply(humanoid, f);
			return;
		}
		// how far through the sweep: out wide first, then forward and in onto it; full once caught
		float t = grab.phase() == Seize.CHARGE ? Mth.clamp(age / Seize.CHARGE_TICKS, 0.0F, 1.0F) : 1.0F;
		float open = PoseBlend.smooth(t / SWEEP_OPEN);
		float close = t <= SWEEP_OPEN ? 0.0F : 1.0F - (1.0F - (t - SWEEP_OPEN) / (1.0F - SWEEP_OPEN)) * (1.0F - (t - SWEEP_OPEN) / (1.0F - SWEEP_OPEN));
		float lean = LEAN * close;
		f.set(PoseBlend.HIP_YAW, turn * close);
		f.set(PoseBlend.HIP_PITCH, lean);
		float reachX = out - lean;
		float wound = grab.wind() == Seize.WIND_NONE ? 0.0F : Mth.clamp((now - grab.windSince()) / Seize.WIND_TICKS, 0.0F, 1.0F);
		float heave = 0.0F;
		if (grab.phase() == Seize.SLAM) {
			heave = Mth.clamp(age / Seize.SLAM_LIFT_TICKS, 0.0F, 1.0F);
		} else if (grab.wind() == Seize.WIND_THROW) {
			heave = wound * 0.8F;
		}
		float mainX = Mth.lerp(open, f.vanilla(mainArm), reachX), offX = Mth.lerp(open, f.vanilla(offArm), reachX);
		if (grab.wind() == Seize.WIND_ATTACK && grab.phase() == Seize.HOLD) {
			// the fist drawn back, the other hand still on it
			mainX = Mth.lerp(Math.min(1.0F, wound * 1.5F), mainX, FIST_BACK);
		}
		mainX = Mth.lerp(heave, mainX, OVERHEAD);
		offX = Mth.lerp(heave, offX, OVERHEAD);
		// swung out wide, then swept in to the hands' place on it
		float mainY = Mth.lerp(close, mainSide * SWEEP_WIDE * open, aimY - turn - mainSide * SPREAD);
		f.set(mainArm, mainX, mainY, 0.0F);
		f.shake(mainArm, Mth.sin(avatar.ageInTicks * STRAIN_BEAT) * STRAIN * close);
		if (grab.both()) {
			float offY = Mth.lerp(close, offSide * SWEEP_WIDE * open, aimY - turn - offSide * SPREAD);
			f.set(offArm, offX, offY, 0.0F);
			f.shake(offArm, -Mth.sin(avatar.ageInTicks * STRAIN_BEAT) * STRAIN * close);
		} else {
			f.mix(offArm, FREE_ARM, 0.0F, -side * FREE_OUT, open);
		}
		if (blowT >= 0.0F && blow.kind() == Seize.BLOW_JAB && grab.phase() == Seize.HOLD) {
			// the jab: the main fist snapped out at it, past where it held, and back onto it
			float snap = jabCurve(blowT);
			f.set(mainArm, Mth.lerp(snap, mainX, reachX - JAB_REACH), Mth.lerp(snap, mainY, aimY - turn), 0.0F);
			f.add(PoseBlend.HIP_YAW, -mainSide * JAB_TWIST * snap);
		}
		f.add(PoseBlend.HEAD, -lean);
		f.add(PoseBlend.HEAD + 1, -turn * close);
		track.apply(humanoid, f);
	}

	/** The jab's thrust: out fast over the first third, back over the rest (0 to 1 and back). */
	static float jabCurve(float t) {
		return t < 0.3F ? PoseBlend.smooth(t / 0.3F) : 1.0F - PoseBlend.smooth((t - 0.3F) / 0.7F);
	}

	/** How much further out the jab reaches than the hold (radians of arm pitch), and the shoulder it turns in with it. */
	static final float JAB_REACH = 0.3F, JAB_TWIST = 0.25F;
	/** The punch: the main arm driven straight out at shoulder height and a little in, the hips turned into it. */
	static final float PUNCH_PITCH = -Mth.HALF_PI - 0.1F, PUNCH_IN = 0.15F, PUNCH_TWIST = 0.4F;
	/** The punch's other hand, let go and brought back to the chest. */
	static final float GUARD_PITCH = -1.0F, GUARD_IN = 0.45F;
	/** The slam: both arms driven down from over the head to low ahead, and the bend into it. */
	static final float SLAM_LOW = -0.6F, SLAM_BEND = 0.35F;

	/** A punch or a slam that let go of the hold: its motion, from where the hold left the arms. */
	private static void blowAfter(HumanoidModel<?> humanoid, AvatarRenderState avatar, PoseBlend.Track track, int kind, float t) {
		boolean right = avatar.mainArm != HumanoidArm.LEFT;
		int mainArm = right ? PoseBlend.RIGHT_ARM : PoseBlend.LEFT_ARM, offArm = right ? PoseBlend.LEFT_ARM : PoseBlend.RIGHT_ARM;
		float mainSide = mainArm == PoseBlend.RIGHT_ARM ? 1.0F : -1.0F, offSide = -mainSide;
		PoseBlend.Frame f = new PoseBlend.Frame(humanoid);
		if (kind == Seize.BLOW_PUNCH) {
			// out hard over the first quarter, held through, eased back over the last half
			float out = t < 0.25F ? PoseBlend.smooth(t / 0.25F) : t < 0.5F ? 1.0F : 1.0F - PoseBlend.smooth((t - 0.5F) / 0.5F);
			f.mix(mainArm, PUNCH_PITCH, -mainSide * PUNCH_IN, 0.0F, out);
			f.mix(offArm, GUARD_PITCH, -offSide * GUARD_IN, 0.0F, out);
			f.set(PoseBlend.HIP_YAW, -mainSide * PUNCH_TWIST * out);
			f.set(PoseBlend.HIP_PITCH, 0.08F * out);
		} else {
			// down from over the head over the first third, the bend held, then eased back up
			float down = PoseBlend.smooth(Math.min(1.0F, t / 0.35F));
			float stay = t < 0.6F ? 1.0F : 1.0F - PoseBlend.smooth((t - 0.6F) / 0.4F);
			float pitch = Mth.lerp(down, OVERHEAD, SLAM_LOW);
			f.mix(mainArm, pitch, -mainSide * SPREAD, 0.0F, stay);
			f.mix(offArm, pitch, -offSide * SPREAD, 0.0F, stay);
			f.set(PoseBlend.HIP_PITCH, SLAM_BEND * down * stay);
			f.add(PoseBlend.HEAD, -SLAM_BEND * 0.5F * down * stay);
		}
		track.apply(humanoid, f);
	}
}
