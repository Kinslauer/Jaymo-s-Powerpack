package com.jaymospowers.fight.anim;

import static com.jaymospowers.fight.anim.BodyClips.*;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Turns one frame of a {@link BodyClips} clip into a body: the torso twisted and leant, the head, the legs' stride, and
 * both hands on the hilt with the blade where the clip says (Cleave's GreatswordPlayerRenderer, adapted: DH1120's Cleave,
 * MIT). It works on plain numbers in the player model's space (pixels, y down, forward is -z), so the server can ask it
 * where the blade is ({@link #blade}) and get the answer every client draws.
 */
public final class BodyRig {
	/**
	 * How a weapon is held. {@code shoulder}: the hand is placed from its own shoulder (a one-handed weapon), or else the
	 * middle of the grip from the neck. {@code main} and {@code off}: how far up the weapon from there each hand is (pixels);
	 * {@code drawn}: where the weapon's own grip is, the same way.
	 */
	public record Grip(boolean shoulder, float main, float off, float drawn) {
		/** Cleave's: both hands on a sword's hilt, the main one by the guard. */
		public static final Grip HILT = new Grip(false, 2.0F, -2.0F, 0.0F);
		/** One hand; the other is free. */
		public static final Grip ONE = new Grip(true, 0.0F, 0.0F, 0.0F);
		/** Both hands on a haft: the main one behind, the other ahead. */
		public static final Grip HAFT = new Grip(false, -4.0F, 4.0F, -4.0F);
		/** Nothing held: each fist placed from its own shoulder ({@link BodyClips#OFF_YAW}), the elbows bent to bring it there. */
		public static final Grip FISTS = new Grip(true, 0.0F, 0.0F, 0.0F);

		/** Whether the off hand holds it too. */
		public boolean both() {
			return !this.shoulder;
		}
	}

	/** A player is drawn at this size (the avatar renderer's scale). */
	public static final float PLAYER_SCALE = 0.9375F;

	/** How far down an arm its elbow is, and its fist's middle (pixels from the shoulder's pivot). */
	public static final float ELBOW = 4.0F, FIST = 10.0F;
	/** The nearest and furthest a fist is brought to its shoulder (pixels). */
	private static final float FIST_NEAR = 4.0F, FIST_FAR = 9.95F;
	/**
	 * Your own fists before your own eyes: First-person Model draws the body a quarter block behind the camera, so its fists
	 * would pass under the view (Andy, 2026-12-19: "unarmed attacks are not visible in first person"). Both shoulders come up
	 * and ahead, a punching one further, and the punch goes to where you look ({@link #EYE_Y}, {@link #EYE_Z} your eyes in the
	 * model, aimed {@link #AIM_DROP} under the middle of the view, {@link #AIM_DISTANCE} ahead).
	 */
	private static final float VIEW_UP = 2.0F, VIEW_AHEAD = 4.5F, VIEW_PUNCH = 4.0F, AIM_DROP = 7.0F, AIM_DISTANCE = 40.0F;
	/** Your own kicking leg before your own eyes: the hip comes up and ahead as far as this (pixels), so the foot comes into view. */
	private static final float KICK_UP = 11.0F, KICK_AHEAD = 7.0F, KICK_DROP = 10.0F;
	/** Meanwhile your own hands go down (pixels) and your body keeps this much of the kick's lean and turn, so neither covers the leg. */
	private static final float KICK_HANDS = 4.0F, KICK_STEADY = 0.2F;
	/** How far down a leg its knee and its sole are (pixels), how much of the look's pitch a kick follows, and the lift it is all kick by (degrees). */
	public static final float KNEE = 6.0F, SOLE = 12.0F;
	private static final float KICK_LOOK = 0.55F, KICK_IN = 14.0F;
	private static final float EYE_Y = 24.0F - 1.62F / PLAYER_SCALE * 16.0F, EYE_Z = -0.25F / PLAYER_SCALE * 16.0F;

	/**
	 * A bent arm is kept out of its own fighter's head: how far in it may still graze (pixels), how far round it is swung out
	 * and down at the most to come clear (degrees), and how closely that is found (halvings).
	 */
	private static final float HEAD_GRAZE = 0.25F, CLEAR_OUT = 60.0F, CLEAR_DOWN = 35.0F;
	private static final int CLEAR_STEPS = 6;

	/** A model part's place and turn, as a model part keeps them. */
	public static final class Part {
		public float x, y, z, xRot, yRot, zRot;
		/** An arm's forearm (at {@link BodyRig#ELBOW}) or a leg's shin (at {@link BodyRig#KNEE}) folded by this much (radians); only bare fighters bend them. */
		public float bend;

		public void set(float x, float y, float z, float xRot, float yRot, float zRot) {
			this.x = x;
			this.y = y;
			this.z = z;
			this.xRot = xRot;
			this.yRot = yRot;
			this.zRot = zRot;
			this.bend = 0;
		}
	}

	public final Part head = new Part(), body = new Part(), rightArm = new Part(), leftArm = new Part(), rightLeg = new Part(), leftLeg = new Part();
	/** Where the main hand grips the hilt (model pixels), and which way the blade points from it. */
	public final Vector3f grip = new Vector3f();
	public final Quaternionf blade = new Quaternionf();
	/** A weapon in each hand: the off hand's frame (its own side's, as a left-hander's), or null; and once laid, where that hand and its blade are. */
	public float @org.jspecify.annotations.Nullable [] second;
	public final Vector3f offGrip = new Vector3f();
	public final Quaternionf offBlade = new Quaternionf();

	private final Matrix3f torso = new Matrix3f();
	private final Vector3f shoulders = new Vector3f();
	private final Matrix3f armRotation = new Matrix3f();
	private final Vector3f center = new Vector3f();
	private final Vector3f offset = new Vector3f();
	private final Vector3f scratch = new Vector3f();
	/** The other way round from the head's turn, for {@link #inHead}; and a place to look from. */
	private final Quaternionf headTurn = new Quaternionf();
	private final Vector3f probe = new Vector3f();
	/** Where each fist is and the line it goes along from its shoulder (model space), the main hand's first; fists only. */
	private final Vector3f[] fist = {new Vector3f(), new Vector3f()}, along = {new Vector3f(), new Vector3f()};
	/** Each arm's elbow and shoulder (model space), the main arm's first; fists only. */
	private final Vector3f[] elbow = {new Vector3f(), new Vector3f()}, shoulder = {new Vector3f(), new Vector3f()};
	/**
	 * The same before an arm was moved out of the head's way. All a fight is judged on reads these (where a blow strikes, what a
	 * guard stops, what a blow meets): moving an arm clear only changes how it's drawn.
	 */
	private final Vector3f[] blowFist = {new Vector3f(), new Vector3f()}, blowAlong = {new Vector3f(), new Vector3f()}, blowElbow = {new Vector3f(), new Vector3f()};
	/** Each leg's knee, sole and the line from its hip to it (model space), the main side's first; fists only. */
	private final Vector3f[] knee = {new Vector3f(), new Vector3f()}, foot = {new Vector3f(), new Vector3f()}, kick = {new Vector3f(), new Vector3f()};
	/** How far each leg is out of the walk and in a kick (0 to 1), the main side's first. */
	public final float[] kicking = new float[2];
	/** Drawn for your own eyes in first person (fists only; a weapon's pose is raised by the client). */
	public boolean ownView;
	/** How far into a first-person bare-fist guard, or a hold overhead, this pose is (0 to 1): the fists go just where the pose says, not drawn to the aim. */
	public float ownGuard;
	/** In first person: how far a turning stroke has your view round now (radians), and how far your own body is in a kick (0 to 1). */
	public float viewTurn;
	private float viewKick;

	/** A standing body (the model's own rest pose), for the server. */
	public BodyRig standing() {
		this.head.set(0, 0, 0, 0, 0, 0);
		this.body.set(0, 0, 0, 0, 0, 0);
		this.rightArm.set(-5, 2, 0, 0, 0, 0);
		this.leftArm.set(5, 2, 0, 0, 0, 0);
		this.rightLeg.set(-1.9F, 12, 0, 0, 0, 0);
		this.leftLeg.set(1.9F, 12, 0, 0, 0, 0);
		return this;
	}

	/**
	 * Lays {@code pose} over the parts as they stand. {@code hand} is 1 for a right-handed fighter, -1 for a left; {@code headYaw}
	 * is the head's turn from the body and {@code headPitch} its tilt (degrees); {@code amount} how fast the legs walk;
	 * {@code offFree}: the off hand holds something of its own.
	 */
	public void apply(float[] pose, int hand, float headYaw, float headPitch, float amount, boolean grounded, boolean crouching, boolean riding,
		boolean slim, Grip hold, boolean offFree) {
		float look = Mth.clamp(Mth.wrapDegrees(headYaw), -60, 60);
		float pitch = Mth.clamp(headPitch, -55, 55);
		this.viewKick = this.ownView ? Mth.clamp(Math.max(pose[MAIN_LEG + LEG_LIFT], Math.max(pose[OFF_LEG + LEG_LIFT], Math.max(-pose[MAIN_LEG + LEG_LIFT], -pose[OFF_LEG + LEG_LIFT]))) / 45.0F, 0.0F, 1.0F) : 0.0F;
		float steady = Mth.lerp(this.viewKick, 1.0F, KICK_STEADY);
		float twist = Mth.clamp(pose[TWIST] * hand * steady + look * 0.38F, -60, 60);
		float lean = pose[LEAN] * (crouching ? 0.25F : 1) * steady * Mth.DEG_TO_RAD;
		float bank = pose[BANK] * hand * steady * Mth.DEG_TO_RAD;
		poseTorso(twist * Mth.DEG_TO_RAD, lean, bank);
		poseHead(pose, hand, bank);
		if (!riding) {
			poseLegs(pose[STRIDE] * hand, amount, grounded);
		}

		if (hold == Grip.FISTS) {
			// (the head as it's drawn, from the look itself: the server keeps none of it on the head part)
			this.headTurn.rotationZYX(this.head.zRot, (Mth.clamp(Mth.wrapDegrees(headYaw), -75, 75) + pose[HEAD_YAW] * hand) * Mth.DEG_TO_RAD,
				(headPitch + pose[HEAD_PITCH]) * Mth.DEG_TO_RAD).conjugate();
			float out = pose[ELBOWS] * 2 - 1;
			fist(0, hand > 0 ? this.rightArm : this.leftArm, -hand, pose[REACH_YAW], pose[REACH_LIFT], pose[REACH], Math.max(0, out), look, pitch, slim);
			fist(1, hand > 0 ? this.leftArm : this.rightArm, hand, pose[OFF_YAW], pose[OFF_LIFT], pose[OFF_REACH], Math.max(0, -out), look, pitch, slim);
			if (!riding) {
				// (in your own view the body only turns as the view does, and the kicking leg makes up the rest from the hip)
				float spin = pose[SPIN] * hand, hips = this.ownView ? spin - this.viewTurn * Mth.RAD_TO_DEG : 0.0F;
				leg(0, hand > 0 ? this.rightLeg : this.leftLeg, -hand, pose, MAIN_LEG, look, pitch, hips);
				leg(1, hand > 0 ? this.leftLeg : this.rightLeg, hand, pose, OFF_LEG, look, pitch, hips);
				turn(this.ownView ? this.viewTurn : spin * Mth.DEG_TO_RAD, this.ownView ? 0.0F : pose[RISE]);
			}
			strikeWith(false);
			return;
		}
		if (!riding) {
			// (a kick thrown with a weapon in hand: the legs alone, off the hips as they stand)
			leg(0, hand > 0 ? this.rightLeg : this.leftLeg, -hand, pose, MAIN_LEG, look, pitch, 0.0F);
			leg(1, hand > 0 ? this.leftLeg : this.rightLeg, hand, pose, OFF_LEG, look, pitch, 0.0F);
		}
		float forward = Math.max(0, Mth.cos(pose[BLADE_YAW] * Mth.DEG_TO_RAD)) * Mth.cos(pose[BLADE_LIFT] * Mth.DEG_TO_RAD);
		float aim = 0.24F + 0.76F * forward * forward;
		float windup = Math.clamp((pose[BLADE_YAW] - 76) / 50, 0.0F, 1.0F);
		float clearance = windup * Math.max(0, hand * Mth.sin(headYaw * Mth.DEG_TO_RAD) * Mth.sin(headPitch * Mth.DEG_TO_RAD));
		float guardDrop = pose[BRACE] * Math.max(0, headPitch - 45) * 0.28F;
		float lift = Math.clamp(pose[REACH_LIFT] - pitch * aim * 0.45F - guardDrop, -65.0F, 55.0F);
		float reachYaw = (pose[REACH_YAW] + 17 * clearance) * hand + look * 0.43F;
		this.center.set(0, 0, -pose[REACH]).rotateX(-lift * Mth.DEG_TO_RAD).rotateY(reachYaw * Mth.DEG_TO_RAD);
		float bladeYaw = (pose[BLADE_YAW] - 40 * clearance) * hand + look * (0.16F + 0.84F * aim);
		this.blade.rotationYXZ(bladeYaw * Mth.DEG_TO_RAD, (pitch * aim - pose[BLADE_LIFT]) * Mth.DEG_TO_RAD, pose[ROLL] * hand * Mth.DEG_TO_RAD);
		this.offset.set(0, 0, -1).rotate(this.blade);

		// the hands found in shoulder space, the grip kept on the blade's line
		int mainSide = -hand;
		if (hold.shoulder()) {
			this.torso.transform(mainSide * (slim ? 5.25F : 5.5F), 0, 0, this.scratch);
			this.center.add(this.scratch);
		}
		float slide = pose[BRACE] * 6;
		this.grip.set(this.center).fma(hold.drawn() - slide, this.offset).add(this.shoulders);
		this.torso.transformTranspose(this.center);
		this.torso.transformTranspose(this.offset);
		if (hold == Grip.HILT) {
			this.offset.mul(2 - slide);
			this.offset.x = -hand * Math.max(1.3F, -hand * this.offset.x);
			aimArm(hand > 0 ? this.rightArm : this.leftArm, mainSide, 1, slim);
			if (!offFree) {
				aimArm(hand > 0 ? this.leftArm : this.rightArm, -mainSide, -1, slim);
			}
		} else {
			aimArm(hand > 0 ? this.rightArm : this.leftArm, mainSide, hold.main(), slim);
			if (hold.both() && !offFree) {
				aimArm(hand > 0 ? this.leftArm : this.rightArm, -mainSide, hold.off(), slim);
			}
		}
		if (this.second != null && hold.shoulder()) {
			second(this.second, -hand, look, pitch, slim);
		} else if (hold.shoulder() || offFree) {
			// the free hand rides before the chest, swinging against the turn of the body
			this.center.set(-mainSide * 6.5F, 7.5F, -4.5F - 0.05F * Math.max(0, twist * hand));
			this.offset.set(0, 0, 0);
			aimArm(hand > 0 ? this.leftArm : this.rightArm, -mainSide, 0, slim);
		}
	}

	/** The other hand's weapon: {@code pose}'s arm on the side {@code hand} is of, as {@link #apply} has the main one. */
	private void second(float[] pose, int hand, float look, float pitch, boolean slim) {
		float forward = Math.max(0, Mth.cos(pose[BLADE_YAW] * Mth.DEG_TO_RAD)) * Mth.cos(pose[BLADE_LIFT] * Mth.DEG_TO_RAD);
		float aim = 0.24F + 0.76F * forward * forward;
		float lift = Math.clamp(pose[REACH_LIFT] - pitch * aim * 0.45F, -65.0F, 55.0F);
		this.center.set(0, 0, -pose[REACH]).rotateX(-lift * Mth.DEG_TO_RAD).rotateY((pose[REACH_YAW] * hand + look * 0.43F) * Mth.DEG_TO_RAD);
		this.offBlade.rotationYXZ((pose[BLADE_YAW] * hand + look * (0.16F + 0.84F * aim)) * Mth.DEG_TO_RAD, (pitch * aim - pose[BLADE_LIFT]) * Mth.DEG_TO_RAD,
			pose[ROLL] * hand * Mth.DEG_TO_RAD);
		this.offset.set(0, 0, -1).rotate(this.offBlade);
		this.torso.transform(-hand * (slim ? 5.25F : 5.5F), 0, 0, this.scratch);
		this.center.add(this.scratch);
		this.offGrip.set(this.center).fma(-pose[BRACE] * 6, this.offset).add(this.shoulders);
		this.torso.transformTranspose(this.center);
		this.torso.transformTranspose(this.offset);
		aimArm(hand > 0 ? this.rightArm : this.leftArm, -hand, 0, slim);
	}

	/** With a weapon in each hand, after {@link #apply}: the next {@link #blade} is asked of the off hand's. */
	public void strikeWithOther() {
		this.grip.set(this.offGrip);
		this.blade.set(this.offBlade);
	}

	private void poseTorso(float twist, float lean, float bank) {
		float base = this.body.xRot;
		this.torso.rotationX(base * 0.5F + lean).rotateZ(bank).rotateY(twist);
		// the bottom of the torso kept at the hip, crouched too
		this.scratch.set(0, 12, 0).rotateX(base).add(-12 * this.torso.m10, -12 * this.torso.m11, -12 * this.torso.m12);
		this.body.x += this.scratch.x;
		this.body.y += this.scratch.y;
		this.body.z += this.scratch.z;
		setRotation(this.body, this.torso);
		this.head.x += this.scratch.x;
		this.head.y = this.body.y;
		this.head.z += this.scratch.z + this.torso.m12;
		this.torso.transform(0, 2, 0, this.shoulders).add(this.body.x, this.body.y, this.body.z);
	}

	private void poseHead(float[] pose, int hand, float bank) {
		float yawWeight = Math.clamp((85 - Math.abs(Mth.wrapDegrees(this.head.yRot * Mth.RAD_TO_DEG))) / 35, 0.0F, 1.0F);
		float pitchWeight = Math.clamp((90 - Math.abs(this.head.xRot * Mth.RAD_TO_DEG)) / 35, 0.0F, 1.0F);
		this.head.yRot += pose[HEAD_YAW] * hand * yawWeight * Mth.DEG_TO_RAD;
		this.head.xRot += pose[HEAD_PITCH] * pitchWeight * Mth.DEG_TO_RAD;
		this.head.zRot += bank * 0.45F * pitchWeight;
	}

	private void poseLegs(float stride, float amount, boolean grounded) {
		if (!grounded) {
			float weight = Math.clamp(Math.abs(stride) / 24, 0.0F, 1.0F);
			this.rightLeg.xRot = Mth.lerp(weight, this.rightLeg.xRot, (stride - 6) * Mth.DEG_TO_RAD);
			this.leftLeg.xRot = Mth.lerp(weight, this.leftLeg.xRot, (-stride - 6) * Mth.DEG_TO_RAD);
			return;
		}
		float stance = 1 - Math.clamp(amount * 1.5F, 0.0F, 1.0F);
		float step = Math.clamp(stride / 15, -1.0F, 1.0F) * stance;
		this.rightLeg.z += step * 0.9F;
		this.leftLeg.z -= step * 0.9F;
		this.rightLeg.xRot += step * 0.065F;
		this.leftLeg.xRot -= step * 0.065F;
		float spread = stance * 0.045F + Math.abs(step) * 0.055F;
		this.rightLeg.zRot += spread;
		this.leftLeg.zRot -= spread;
		this.rightLeg.yRot += spread * 1.5F;
		this.leftLeg.yRot -= spread * 1.5F;
	}

	/**
	 * Poses the shield arm ({@code side}: -1 right arm, +1 left arm) holding a shield in {@code stance}, with optional
	 * bash shove ({@code bashProgress} in 0..1) and a first-person offset ({@code ownView}) that keeps bucklers and round
	 * shields clear of the crosshair. Call after {@link #apply}.
	 */
	public void poseShieldArm(int side, com.jaymospowers.fight.GuardStance stance, float bashProgress, boolean ownView, boolean slim) {
		float y = switch (stance) {
			case HIGH -> 2.0F;
			case LOW -> 9.0F;
			default -> 5.5F;
		};
		float x = side * 2.5F;
		float z = -7.5F;
		if (ownView) {
			y += 2.5F;
			x = side * 5.2F;
			z = -6.5F;
		}
		if (bashProgress > 0.0F && bashProgress < 1.0F) {
			float shove = Mth.sin(bashProgress * Mth.PI);
			z -= shove * 4.0F;
			x *= 1.0F - shove * 0.35F;
		}
		this.center.set(x, y, z);
		this.offset.set(0, 0, 0);
		aimArm(side < 0 ? this.rightArm : this.leftArm, side, 0, slim);
	}

	/**
	 * Holds the empty hand on {@code side} (-1 right, +1 left) out ahead, {@code amount} (0 to 1) of the way from where it is.
	 * {@code to} is the place it goes to meet, {@code meeting} (0 to 1) of the way, from the neck (pixels, y down, ahead is -z).
	 */
	public void poseWardArm(int side, float amount, Vector3f to, float meeting, boolean ownView, boolean slim) {
		Part arm = side < 0 ? this.rightArm : this.leftArm;
		float x = arm.x, y = arm.y, z = arm.z;
		org.joml.Quaternionf from = new org.joml.Quaternionf().rotationZYX(arm.zRot, arm.yRot, arm.xRot);
		// (in your own view out to the side and near the height of the eyes, where they see it)
		this.center.set(side * (ownView ? 5.5F : 3.5F), ownView ? -1.0F : 1.0F, -9.0F).lerp(to, ownView ? meeting * 0.5F : meeting);
		this.offset.set(0, 0, 0);
		aimArm(arm, side, 0, slim);
		from.slerp(new org.joml.Quaternionf().rotationZYX(arm.zRot, arm.yRot, arm.xRot), amount);
		setRotation(arm, this.armRotation.rotation(from));
		arm.x = Mth.lerp(amount, x, arm.x);
		arm.y = Mth.lerp(amount, y, arm.y);
		arm.z = Mth.lerp(amount, z, arm.z);
	}

	private void aimArm(Part arm, int side, float along, boolean slim) {
		float shoulder = side * (slim ? 5.25F : 5.5F);
		float x = this.center.x + along * this.offset.x - shoulder;
		float y = this.center.y + along * this.offset.y;
		float z = this.center.z + along * this.offset.z;
		float pitch = (float) Mth.atan2(z, y);
		float roll = (float) Mth.atan2(-x, Mth.sqrt(y * y + z * z));
		arm.bend = 0;
		this.armRotation.set(this.torso).rotateX(pitch).rotateZ(roll);
		// a player's arm turns on a pivot one pixel off its middle (half a pixel for slim arms)
		this.armRotation.transform(side * (slim ? 0.5F : 1.0F), 0, 0, this.scratch);
		arm.x = this.shoulders.x + shoulder * this.torso.m00 - this.scratch.x;
		arm.y = this.shoulders.y + shoulder * this.torso.m01 - this.scratch.y;
		arm.z = this.shoulders.z + shoulder * this.torso.m02 - this.scratch.z;
		setRotation(arm, this.armRotation);
	}

	/**
	 * Puts a fist ({@code which}: 0 the main hand's, 1 the off's) {@code reach} pixels from its shoulder on {@code side}
	 * (-1 right, 1 left), {@code yaw} degrees out from straight ahead and {@code lift} up, the elbow bent to bring it there and
	 * stood out to the side by {@code flare} (0 to 1). The further out it goes, the more it goes where the fighter looks.
	 */
	private void fist(int which, Part arm, int side, float yaw, float lift, float reach, float flare, float look, float pitch, boolean slim) {
		reach = Mth.clamp(reach, FIST_NEAR, FIST_FAR);
		float extended = Mth.clamp((reach - 6.5F) / 3.0F, 0, 1);
		float guard = this.ownView ? this.ownGuard : 0.0F;
		float aim = Mth.lerp(Math.max(extended, guard), 0.35F, 1.0F);
		Vector3f along = this.along[which].set(0, 0, -1).rotateX((pitch * aim - lift) * Mth.DEG_TO_RAD).rotateY((-side * yaw + look * aim) * Mth.DEG_TO_RAD);
		float shoulder = side * (slim ? 5.25F : 5.5F);
		Vector3f from = this.scratch.set(this.torso.m00, this.torso.m01, this.torso.m02).mul(shoulder).add(this.shoulders);
		if (this.ownView) {
			extended *= 1.0F - this.viewKick;
			from.add(0, -VIEW_UP + KICK_HANDS * this.viewKick, -VIEW_AHEAD - VIEW_PUNCH * extended);
			float pull = extended * (1.0F - guard);
			if (pull > 0.0F) {
				Vector3f to = this.offset.set(0, 0, -AIM_DISTANCE).rotateX(pitch * Mth.DEG_TO_RAD).rotateY(look * Mth.DEG_TO_RAD)
					.add(0, EYE_Y + AIM_DROP, EYE_Z).sub(from).normalize();
				// (a hook or a rising fist keeps its arc and is only drawn toward the middle)
				along.lerp(to, pull * (1.0F - 0.55F * flare) * (1.0F - 0.6F * Math.min(1.0F, Math.abs(lift) / 45.0F))).normalize();
			}
		}
		this.fist[which].set(along).mul(reach).add(from);
		this.shoulder[which].set(from);
		bendArm(which, side, reach, flare);
		this.blowFist[which].set(this.fist[which]);
		this.blowAlong[which].set(along);
		this.blowElbow[which].set(this.elbow[which]);
		// (an arm thrown out goes just where the blow does; your own eyes see no head of yours)
		float free = this.ownView ? 0.0F : 1.0F - extended;
		if (free > 0.0F && inHead(which) > HEAD_GRAZE) {
			Vector3f line = this.offset.set(along);
			float ax = line.x, ay = line.y, az = line.z, near = 0.0F, clear = 1.0F;
			for (int i = 0; i <= CLEAR_STEPS; i++) {
				float way = i == CLEAR_STEPS ? clear * free : (near + clear) * 0.5F;
				swingOut(along.set(ax, ay, az), side, way);
				this.fist[which].set(along).mul(reach).add(this.shoulder[which]);
				bendArm(which, side, reach, flare);
				if (inHead(which) > HEAD_GRAZE) {
					near = way;
				} else {
					clear = way;
				}
			}
		}
		float x = this.shoulder[which].x, y = this.shoulder[which].y, z = this.shoulder[which].z;
		// (a player's arm turns on a pivot one pixel off its middle, half a pixel for slim arms)
		this.armRotation.transform(side * (slim ? 0.5F : 1.0F), 0, 0, this.offset);
		setRotation(arm, this.armRotation);
		arm.x = x - this.offset.x;
		arm.y = y - this.offset.y;
		arm.z = z - this.offset.z;
		arm.bend = armBend(reach);
	}

	/** Turns {@code line} out to {@code side} and down, {@code way} (0 to 1) as far as an arm is ever moved to clear the head. */
	private static void swingOut(Vector3f line, int side, float way) {
		float flat = Mth.sqrt(line.x * line.x + line.z * line.z);
		float lift = (float) Mth.atan2(-line.y, flat) - CLEAR_DOWN * way * Mth.DEG_TO_RAD;
		float yaw = (float) Mth.atan2(side * line.x, -line.z) + CLEAR_OUT * way * Mth.DEG_TO_RAD;
		line.set(side * Mth.sin(yaw) * Mth.cos(lift), -Mth.sin(lift), -Mth.cos(yaw) * Mth.cos(lift));
	}

	/** How deep the arm's forearm is in the head (pixels; less than nothing when it's clear of it), after {@link #bendArm}. */
	private float inHead(int which) {
		float deepest = Float.NEGATIVE_INFINITY;
		for (int i = 0; i <= 6; i++) {
			// (from the elbow to the knuckles, past the fist's middle; the head is 8 across and the arm 4)
			Vector3f at = this.probe.set(this.elbow[which]).lerp(this.fist[which], i * 0.2222F).sub(this.head.x, this.head.y, this.head.z).rotate(this.headTurn);
			float in = Math.min(6.0F - Math.max(Math.abs(at.x), Math.abs(at.z)), Math.min(at.y + 10.0F, 2.0F - at.y));
			deepest = Math.max(deepest, in);
		}
		return deepest;
	}

	/** How far the elbow folds to bring a fist {@code reach} pixels from its shoulder (radians). */
	private static float armBend(float reach) {
		float upper = ELBOW, fore = FIST - ELBOW;
		return (float) Math.acos(Mth.clamp((reach * reach - upper * upper - fore * fore) / (2 * upper * fore), -1.0F, 1.0F));
	}

	/** The arm's turn and its elbow's place, its fist {@code reach} along its line from the shoulder. */
	private void bendArm(int which, int side, float reach, float flare) {
		// the elbow: the upper arm turned off the fist's line by what the forearm makes up, in the plane the flare stands it in
		float upper = ELBOW, fore = FIST - ELBOW;
		float bend = armBend(reach);
		float off = (float) Mth.atan2(fore * Mth.sin(bend), upper + fore * Mth.cos(bend));
		Vector3f line = this.torso.transformTranspose(this.center.set(this.along[which]));
		float armPitch = (float) Mth.atan2(line.z, line.y);
		float armRoll = (float) Mth.atan2(-line.x, Mth.sqrt(line.y * line.y + line.z * line.z));
		this.armRotation.set(this.torso).rotateX(armPitch).rotateZ(armRoll).rotateY(side * (0.25F + 1.2F * flare)).rotateX(off);
		this.armRotation.transform(0, ELBOW, 0, this.elbow[which]).add(this.shoulder[which]);
	}

	/**
	 * Takes a leg ({@code which}: 0 the main side's, 1 the off's) out of the walk into a kick, as far as it's lifted. It goes
	 * where the fighter looks, most of the way.
	 */
	private void leg(int which, Part leg, int side, float[] pose, int from, float look, float pitch, float hips) {
		float lift = pose[from + LEG_LIFT], fold = pose[from + LEG_FOLD];
		float amount = Mth.clamp(Math.max(Math.abs(lift), Math.abs(fold) * 0.5F) / KICK_IN, 0.0F, 1.0F);
		this.kicking[which] = amount;
		if (amount <= 0.0F) {
			return;
		}
		float out = Mth.clamp(Math.abs(lift) / 80.0F, 0.0F, 1.0F);
		this.armRotation.rotationY((-side * pose[from + LEG_YAW] + look * out + hips) * Mth.DEG_TO_RAD)
			.rotateX((Math.copySign(pitch, lift) * KICK_LOOK * out - lift) * Mth.DEG_TO_RAD).rotateY(side * pose[from + LEG_ROLL] * Mth.DEG_TO_RAD);
		if (this.ownView) {
			float seen = out * (1.0F - 0.5F * Mth.clamp(fold / 90.0F, 0.0F, 1.0F));
			leg.y -= KICK_UP * seen;
			leg.z -= KICK_AHEAD * seen;
			Vector3f along = this.armRotation.transform(0, 1, 0, this.kick[which]);
			Vector3f to = this.offset.set(0, 0, -AIM_DISTANCE).rotateX(pitch * Mth.DEG_TO_RAD).rotateY(look * Mth.DEG_TO_RAD)
				.add(0, EYE_Y + KICK_DROP, EYE_Z).sub(leg.x, leg.y, leg.z).normalize();
			float ahead = Math.max(0.0F, along.dot(to));
			Quaternionf bring = this.blade.rotationTo(along, to);
			bring.slerp(IDENTITY, 1.0F - seen * ahead * 0.7F);
			this.armRotation.set(new Matrix3f().rotation(bring).mul(this.armRotation));
		}
		setRotation(this.kicked, this.armRotation);
		if (amount < 1.0F) {
			// (eased out of the walk's own swing)
			leg.xRot = Mth.lerp(amount, leg.xRot, this.kicked.xRot);
			leg.yRot = Mth.lerp(amount, leg.yRot, this.kicked.yRot);
			leg.zRot = Mth.lerp(amount, leg.zRot, this.kicked.zRot);
		} else {
			leg.xRot = this.kicked.xRot;
			leg.yRot = this.kicked.yRot;
			leg.zRot = this.kicked.zRot;
		}
		leg.bend = fold * amount * Mth.DEG_TO_RAD;
		Vector3f hip = this.scratch.set(leg.x, leg.y, leg.z);
		this.armRotation.transform(0, KNEE, 0, this.knee[which]).add(hip);
		this.foot[which].set(0, SOLE - KNEE, 0).rotateX(leg.bend);
		this.armRotation.transform(this.foot[which]).add(this.knee[which]);
		this.kick[which].set(this.foot[which]).sub(hip).normalize();
	}

	/** The whole body turned about the line up through it by {@code angle} (radians) and lifted by {@code rise} pixels. */
	private void turn(float angle, float rise) {
		if (angle == 0.0F && rise == 0.0F) {
			return;
		}
		// (with your view: about your eyes, which stand ahead of the body, so it stays where it was in the view)
		float about = this.ownView ? EYE_Z : 0.0F;
		for (Part part : new Part[] {this.head, this.body, this.rightArm, this.leftArm, this.rightLeg, this.leftLeg}) {
			this.scratch.set(part.x, part.y - rise, part.z - about).rotateY(angle).add(0, 0, about);
			part.x = this.scratch.x;
			part.y = this.scratch.y;
			part.z = this.scratch.z;
			if (angle != 0.0F) {
				this.armRotation.rotationY(angle).rotateZ(part.zRot).rotateY(part.yRot).rotateX(part.xRot);
				setRotation(part, this.armRotation);
			}
		}
		this.torso.set(new Matrix3f().rotationY(angle).mul(this.torso));
		for (int i = 0; i < 2; i++) {
			for (Vector3f at : new Vector3f[] {this.fist[i], this.elbow[i], this.shoulder[i], this.knee[i], this.foot[i], this.blowFist[i], this.blowElbow[i]}) {
				at.sub(0, rise, about).rotateY(angle).add(0, 0, about);
			}
			this.along[i].rotateY(angle);
			this.blowAlong[i].rotateY(angle);
			this.kick[i].rotateY(angle);
		}
	}

	/** Fists only, after {@link #apply}: the leg the next {@link #blade} is asked of, along the line from its hip through its sole. */
	public void kickWith(boolean off) {
		int which = off ? 1 : 0;
		if (this.kicking[which] > 0.0F) {
			this.grip.set(this.foot[which]);
			this.blade.rotationTo(NORTH, this.kick[which]);
		}
	}

	/** Fists only, after {@link #apply}: the knee of a leg in a kick, leading up and ahead of it. */
	public void kneeWith(boolean off) {
		int which = off ? 1 : 0;
		if (this.kicking[which] > 0.0F) {
			this.grip.set(this.knee[which]);
			this.blade.rotationTo(NORTH, this.scratch.set(this.torso.m20, this.torso.m21, this.torso.m22).mul(-1.0F).add(0, -0.35F, 0).normalize());
		}
	}

	/** Fists only, after {@link #apply}: both legs in the world, the main side's first, each its hip, knee and sole; null for one that stands. */
	public Vec3[][] legs(Vec3 feet, float bodyYaw, float scale, int hand) {
		Vec3[][] legs = new Vec3[2][];
		for (int i = 0; i < 2; i++) {
			Part leg = (i == 0) == (hand > 0) ? this.rightLeg : this.leftLeg;
			legs[i] = this.kicking[i] <= 0.0F ? null : new Vec3[] {world(this.scratch.set(leg.x, leg.y, leg.z), feet, bodyYaw, scale),
				world(this.knee[i], feet, bodyYaw, scale), world(this.foot[i], feet, bodyYaw, scale)};
		}
		return legs;
	}

	/** Fists only, after {@link #apply}: the hand the next {@link #blade} is asked of, along the line from its shoulder. */
	public void strikeWith(boolean off) {
		this.grip.set(this.blowFist[off ? 1 : 0]);
		this.blade.rotationTo(NORTH, this.blowAlong[off ? 1 : 0]);
	}

	/** Fists only, after {@link #apply}: the elbow the next {@link #blade} is asked of, on along the line from its shoulder. */
	public void elbowWith(boolean off) {
		int which = off ? 1 : 0;
		this.grip.set(this.blowElbow[which]);
		this.blade.rotationTo(NORTH, this.scratch.set(this.blowElbow[which]).sub(this.shoulder[which]).normalize());
	}

	/**
	 * Fists only, after {@link #apply}: both forearms in the world, the main arm's first, each from its elbow to
	 * {@code past} pixels beyond the fist's middle, for a body at {@code feet} facing {@code bodyYaw} at {@code scale}.
	 */
	public Vec3[][] forearms(Vec3 feet, float bodyYaw, float scale, float past) {
		Vec3[][] arms = new Vec3[2][];
		for (int i = 0; i < 2; i++) {
			Vector3f end = this.scratch.set(this.blowFist[i]).sub(this.blowElbow[i]).normalize(past).add(this.blowFist[i]);
			arms[i] = new Vec3[] {world(this.blowElbow[i], feet, bodyYaw, scale), world(end, feet, bodyYaw, scale)};
		}
		return arms;
	}

	/** Fists only, after {@link #apply}: both arms in the world, the main one first, each its shoulder, elbow and fist. */
	public Vec3[][] arms(Vec3 feet, float bodyYaw, float scale) {
		return arms(this.blowElbow, this.blowFist, feet, bodyYaw, scale);
	}

	/** {@link #arms} as they're drawn, moved clear of the head. */
	public Vec3[][] drawnArms(Vec3 feet, float bodyYaw, float scale) {
		return arms(this.elbow, this.fist, feet, bodyYaw, scale);
	}

	private Vec3[][] arms(Vector3f[] elbow, Vector3f[] fist, Vec3 feet, float bodyYaw, float scale) {
		Vec3[][] arms = new Vec3[2][];
		for (int i = 0; i < 2; i++) {
			arms[i] = new Vec3[] {world(this.shoulder[i], feet, bodyYaw, scale), world(elbow[i], feet, bodyYaw, scale), world(fist[i], feet, bodyYaw, scale)};
		}
		return arms;
	}

	/** After {@link #apply}: the middle of the torso in the world, and of the head. */
	public Vec3 torso(Vec3 feet, float bodyYaw, float scale) {
		return world(this.torso.transform(0, 6, 0, this.scratch).add(this.body.x, this.body.y, this.body.z), feet, bodyYaw, scale);
	}

	public Vec3 head(Vec3 feet, float bodyYaw, float scale) {
		return world(this.scratch.set(this.head.x, this.head.y - 4, this.head.z), feet, bodyYaw, scale);
	}

	/** After {@link #apply}: which ways across, along and through the torso lie in the world. */
	public Vec3[] torsoAxes(float bodyYaw) {
		Vec3[] axes = new Vec3[3];
		for (int i = 0; i < 3; i++) {
			Vector3f way = this.torso.getColumn(i, this.scratch);
			way.set(-way.x, -way.y, way.z).rotateY((180.0F - bodyYaw) * Mth.DEG_TO_RAD);
			axes[i] = new Vec3(way.x, way.y, way.z);
		}
		return axes;
	}

	/** A point of the model's in the world: flipped on x and y, lifted 1.501 blocks and turned, as the renderer does. */
	private static Vec3 world(Vector3f at, Vec3 feet, float bodyYaw, float scale) {
		Vector3f p = new Vector3f(-at.x / 16.0F, -(at.y / 16.0F - 1.501F), at.z / 16.0F).mul(PLAYER_SCALE * scale)
			.rotateY((180.0F - bodyYaw) * Mth.DEG_TO_RAD);
		return feet.add(p.x, p.y, p.z);
	}

	private static final Vector3f NORTH = new Vector3f(0, 0, -1);
	private static final Quaternionf IDENTITY = new Quaternionf();
	private final Part kicked = new Part();

	private static void setRotation(Part part, Matrix3f rotation) {
		float cosYaw = Mth.sqrt(rotation.m12 * rotation.m12 + rotation.m22 * rotation.m22);
		part.xRot = (float) Math.atan2(rotation.m12, rotation.m22);
		part.yRot = (float) Math.atan2(-rotation.m02, cosYaw);
		part.zRot = (float) Math.atan2(rotation.m01, rotation.m00);
	}

	/**
	 * Where the blade's edge is in the world, for a body at {@code feet} facing {@code bodyYaw} at {@code scale}: {@code out[0]}
	 * where the edge starts ({@code edgeFrom} blocks up the blade from the grip), {@code out[1]} the tip ({@code edgeTo}).
	 * Call after {@link #apply}.
	 */
	public void blade(Vec3 feet, float bodyYaw, float scale, float edgeFrom, float edgeTo, Vec3[] out) {
		blade(feet, bodyYaw, scale, edgeFrom, edgeTo, out, 1, 1);
	}

	public void blade(Vec3 feet, float bodyYaw, float scale, float edgeFrom, float edgeTo, Vec3[] out, float width, float height) {
		float s = PLAYER_SCALE * scale;
		Quaternionf turn = new Quaternionf().rotationY((180.0F - bodyYaw) * Mth.DEG_TO_RAD);
		// model pixels to the renderer's frame: flipped on x and y, then lifted 1.501 blocks
		Vector3f g = new Vector3f(-this.grip.x / 16.0F, -(this.grip.y / 16.0F - 1.501F), this.grip.z / 16.0F).mul(s).rotate(turn);
		Vector3f d = new Vector3f(0, 0, -1).rotate(this.blade);
		d.set(-d.x, -d.y, d.z).rotate(turn).normalize();
		g.mul(width, height, width);
		d.mul(width, height, width);
		Vec3 hilt = feet.add(g.x, g.y, g.z);
		out[0] = hilt.add(d.x * edgeFrom * scale, d.y * edgeFrom * scale, d.z * edgeFrom * scale);
		out[1] = hilt.add(d.x * edgeTo * scale, d.y * edgeTo * scale, d.z * edgeTo * scale);
	}
}
