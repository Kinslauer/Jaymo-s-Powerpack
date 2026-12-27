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
	/** How far down a leg its knee is, and how far on from that its foot (pixels). */
	public static final float KNEE = 6.0F;
	/** The nearest and furthest a fist is brought to its shoulder (pixels). */
	private static final float FIST_NEAR = 4.0F, FIST_FAR = 9.95F;
	/**
	 * Your own fists before your own eyes: First-person Model draws the body a quarter block behind the camera, so its fists
	 * would pass under the view (Andy, 2026-12-19: "unarmed attacks are not visible in first person"). Both shoulders come up
	 * and ahead, a punching one further, and the punch goes to where you look ({@link #EYE_Y}, {@link #EYE_Z} your eyes in the
	 * model, aimed {@link #AIM_DROP} under the middle of the view, {@link #AIM_DISTANCE} ahead).
	 */
	private static final float VIEW_UP = 2.0F, VIEW_AHEAD = 4.5F, VIEW_PUNCH = 4.0F, AIM_DROP = 7.0F, AIM_DISTANCE = 40.0F;
	private static final float EYE_Y = 24.0F - 1.62F / PLAYER_SCALE * 16.0F, EYE_Z = -0.25F / PLAYER_SCALE * 16.0F;

	/** A model part's place and turn, as a model part keeps them. */
	public static final class Part {
		public float x, y, z, xRot, yRot, zRot;
		/** An arm's forearm folded up toward the shoulder by this much (radians) at {@link BodyRig#ELBOW}; only fists bend it. A kicking leg's shin folded back at {@link BodyRig#KNEE}. */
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

	private final Matrix3f torso = new Matrix3f();
	private final Vector3f shoulders = new Vector3f();
	private final Matrix3f armRotation = new Matrix3f();
	private final Vector3f center = new Vector3f();
	private final Vector3f offset = new Vector3f();
	private final Vector3f scratch = new Vector3f();
	/** Where each fist is and the line it goes along from its shoulder (model space), the main hand's first; fists only. */
	private final Vector3f[] fist = {new Vector3f(), new Vector3f()}, along = {new Vector3f(), new Vector3f()};
	/** Each arm's elbow and shoulder (model space), the main arm's first; fists only. */
	private final Vector3f[] elbow = {new Vector3f(), new Vector3f()}, shoulder = {new Vector3f(), new Vector3f()};
	/** Drawn for your own eyes in first person (fists only; a weapon's pose is raised by the client). */
	public boolean ownView;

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
		float twist = Mth.clamp(pose[TWIST] * hand + look * 0.38F, -60, 60);
		float lean = pose[LEAN] * (crouching ? 0.25F : 1) * Mth.DEG_TO_RAD;
		float bank = pose[BANK] * hand * Mth.DEG_TO_RAD;
		poseTorso(twist * Mth.DEG_TO_RAD, lean, bank);
		poseHead(pose, hand, bank);
		if (!riding) {
			poseLegs(pose[STRIDE] * hand, amount, grounded);
		}

		if (hold == Grip.FISTS) {
			float out = pose[ELBOWS] * 2 - 1;
			fist(0, hand > 0 ? this.rightArm : this.leftArm, -hand, pose[REACH_YAW], pose[REACH_LIFT], pose[REACH], Math.max(0, out), look, pitch, slim);
			fist(1, hand > 0 ? this.leftArm : this.rightArm, hand, pose[OFF_YAW], pose[OFF_LIFT], pose[OFF_REACH], Math.max(0, -out), look, pitch, slim);
			strikeWith(false);
			return;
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
		if (hold.shoulder() || offFree) {
			// the free hand rides before the chest, swinging against the turn of the body
			this.center.set(-mainSide * 6.5F, 7.5F, -4.5F - 0.05F * Math.max(0, twist * hand));
			this.offset.set(0, 0, 0);
			aimArm(hand > 0 ? this.leftArm : this.rightArm, -mainSide, 0, slim);
		}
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
		float aim = Mth.lerp(extended, 0.35F, 1.0F);
		Vector3f along = this.along[which].set(0, 0, -1).rotateX((pitch * aim - lift) * Mth.DEG_TO_RAD).rotateY((-side * yaw + look * aim) * Mth.DEG_TO_RAD);
		float shoulder = side * (slim ? 5.25F : 5.5F);
		Vector3f from = this.scratch.set(this.torso.m00, this.torso.m01, this.torso.m02).mul(shoulder).add(this.shoulders);
		if (this.ownView) {
			from.add(0, -VIEW_UP, -VIEW_AHEAD - VIEW_PUNCH * extended);
			Vector3f to = this.offset.set(0, 0, -AIM_DISTANCE).rotateX(pitch * Mth.DEG_TO_RAD).rotateY(look * Mth.DEG_TO_RAD)
				.add(0, EYE_Y + AIM_DROP, EYE_Z).sub(from).normalize();
			// (a hook or a rising fist keeps its arc and is only drawn toward the middle)
			along.lerp(to, extended * (1.0F - 0.55F * flare) * (1.0F - 0.6F * Math.min(1.0F, Math.abs(lift) / 45.0F))).normalize();
		}
		this.fist[which].set(along).mul(reach).add(from);
		float x = from.x, y = from.y, z = from.z;
		this.shoulder[which].set(from);

		// the elbow: the upper arm turned off the fist's line by what the forearm makes up, in the plane the flare stands it in
		float upper = ELBOW, fore = FIST - ELBOW;
		float bend = (float) Math.acos(Mth.clamp((reach * reach - upper * upper - fore * fore) / (2 * upper * fore), -1.0F, 1.0F));
		float off = (float) Mth.atan2(fore * Mth.sin(bend), upper + fore * Mth.cos(bend));
		Vector3f line = this.torso.transformTranspose(this.center.set(along));
		float armPitch = (float) Mth.atan2(line.z, line.y);
		float armRoll = (float) Mth.atan2(-line.x, Mth.sqrt(line.y * line.y + line.z * line.z));
		this.armRotation.set(this.torso).rotateX(armPitch).rotateZ(armRoll).rotateY(side * (0.25F + 1.2F * flare)).rotateX(off);
		this.armRotation.transform(0, ELBOW, 0, this.elbow[which]).add(x, y, z);
		// (a player's arm turns on a pivot one pixel off its middle, half a pixel for slim arms)
		this.armRotation.transform(side * (slim ? 0.5F : 1.0F), 0, 0, this.offset);
		setRotation(arm, this.armRotation);
		arm.x = x - this.offset.x;
		arm.y = y - this.offset.y;
		arm.z = z - this.offset.z;
		arm.bend = bend;
	}

	/** Fists only, after {@link #apply}: the hand the next {@link #blade} is asked of, along the line from its shoulder. */
	public void strikeWith(boolean off) {
		this.grip.set(this.fist[off ? 1 : 0]);
		this.blade.rotationTo(NORTH, this.along[off ? 1 : 0]);
	}

	/** Fists only, after {@link #apply}: the elbow the next {@link #blade} is asked of instead, along its upper arm. */
	public void strikeWithElbow(boolean off) {
		int which = off ? 1 : 0;
		strike(this.shoulder[which], this.elbow[which]);
	}

	/**
	 * After {@link #apply}: the leg on {@code side} (-1 right, 1 left) kicks, its thigh {@code thigh} degrees up from hanging (90 level
	 * ahead) and its knee folded back by {@code knee}; the next {@link #blade} is asked of its knee, along the thigh, or of its foot
	 * ({@code foot}), along the whole leg.
	 */
	public void kick(int side, float thigh, float knee, boolean foot) {
		Part leg = side < 0 ? this.rightLeg : this.leftLeg;
		float up = thigh * Mth.DEG_TO_RAD, shin = (thigh - knee) * Mth.DEG_TO_RAD;
		leg.xRot = -up;
		leg.yRot = leg.zRot = 0;
		leg.bend = knee * Mth.DEG_TO_RAD;
		Vector3f hip = this.shoulder[0].set(leg.x, leg.y, leg.z);
		Vector3f at = this.elbow[0].set(0, KNEE * Mth.cos(up), -KNEE * Mth.sin(up)).add(hip);
		if (foot) {
			at.add(0, KNEE * Mth.cos(shin), -KNEE * Mth.sin(shin));
		}
		strike(hip, at);
	}

	/** The next {@link #blade} is asked of {@code to}, on along the line from {@code from}. */
	private void strike(Vector3f from, Vector3f to) {
		this.grip.set(to);
		this.blade.rotationTo(NORTH, this.scratch.set(to).sub(from).normalize());
	}

	/**
	 * Fists only, after {@link #apply}: both forearms in the world, the main arm's first, each from its elbow to
	 * {@code past} pixels beyond the fist's middle, for a body at {@code feet} facing {@code bodyYaw} at {@code scale}.
	 */
	public Vec3[][] forearms(Vec3 feet, float bodyYaw, float scale, float past) {
		Vec3[][] arms = new Vec3[2][];
		for (int i = 0; i < 2; i++) {
			Vector3f end = this.scratch.set(this.fist[i]).sub(this.elbow[i]).normalize(past).add(this.fist[i]);
			arms[i] = new Vec3[] {world(this.elbow[i], feet, bodyYaw, scale), world(end, feet, bodyYaw, scale)};
		}
		return arms;
	}

	/** Fists only, after {@link #apply}: both arms in the world, the main one first, each its shoulder, elbow and fist. */
	public Vec3[][] arms(Vec3 feet, float bodyYaw, float scale) {
		Vec3[][] arms = new Vec3[2][];
		for (int i = 0; i < 2; i++) {
			arms[i] = new Vec3[] {world(this.shoulder[i], feet, bodyYaw, scale), world(this.elbow[i], feet, bodyYaw, scale), world(this.fist[i], feet, bodyYaw, scale)};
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
