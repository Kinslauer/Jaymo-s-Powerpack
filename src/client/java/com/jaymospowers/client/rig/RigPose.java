package com.jaymospowers.client.rig;

import com.jaymospowers.client.KneeBend;
import com.jaymospowers.client.power.wind.WindPose;
import static com.jaymospowers.client.rig.RigBeats.BACK;
import static com.jaymospowers.client.rig.RigBeats.IN;
import static com.jaymospowers.client.rig.RigBeats.LINEAR;
import static com.jaymospowers.client.rig.RigBeats.OUT;
import static com.jaymospowers.client.rig.RigBeats.SINE;

import com.jaymospowers.client.rig.RigFormsClient;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Prosthetics;

import com.jaymospowers.rig.Rig;
import com.jaymospowers.rig.RigFrame;
import com.jaymospowers.rig.RigMoves;
import com.jaymospowers.rig.RigUnibeam;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * (0.11.107) How a Rig pilot moves, on everyone's screen (from the synced {@link RigMoves}). Soul Industries (the Fisk's
 * Superheroes Iron Man pack, All Rights Reserved) was the reference; these are our own:
 * <ul>
 * <li><b>Hovering</b> (or held still in full flight)<b>:</b> the arms held down and out, palms to the ground, steadying the hover on their repulsors (the
 * server's wash under each palm), legs together and hanging.</li>
 * <li><b>Full flight:</b> Wind's cruise leans the body out along the flight ({@link #cruising}); the arms lie back along
 * the sides, palms to the rear, instead of a fist out ahead.</li>
 * <li><b>Palm blast:</b> the arm thrust out straight along the look, a kick as it fires, then down.</li>
 * <li><b>Launcher:</b> braced, arms back and out, while the pods rise off the shoulders ({@link #pods}).</li>
 * <li><b>Unibeam:</b> both arms drawn back and wide, chest out, the head back a little; it shakes as the beam pours.</li>
 * </ul>
 * Every move is keyed in three beats ({@link RigBeats}): a wind-up you can read, a release that runs past its mark and
 * comes back, and a settle. The whole body joins in (the hips drop, the legs brace, the head follows), and a shot's kick
 * travels: the arm first, the chest a tick later, the head after that, harder on the Siege frame. The take-off, the scan,
 * the suit call and the wrist table have poses of their own.
 */
public final class RigPose {
	public static final RenderStateDataKey<Pose> KEY = RenderStateDataKey.create(() -> "jaymospowers:rig_pose");

	/**
	 * {@code kind}: a {@link RigMoves} kind or 0; {@code t}: ticks into it; {@code hover}: 0-1; {@code flight}: 0-1;
	 * {@code bank}: banking roll (-1 to 1); {@code recoil}: how hard this frame's shots rock the wearer (1: the standard frame); {@code still}: 1 standing, 0 at a
	 * walk (a move's stance only takes the legs of someone standing); {@code palmSide}: the arm a palm blast comes from
	 * (1 right, -1 left: a Rig prosthetic arm's, with no suit on), 0 for the main arm; {@code kickSide}: the leg a Rig
	 * prosthetic leg's kick swings (1 right, -1 left).
	 */
		public record Pose(int kind, float t, float hover, float flight, float bank, float time, float recoil, float still, int palmSide,
			int kickSide) {
		}

	/** Moving at least this fast (blocks/tick) in full flight, Wind's cruise lean takes the body. */
	static final double CRUISE_SPEED = 0.25;
	/** How fast the hover pose eases in and out (share a tick). */
	static final float HOVER_EASE = 0.2F;
	/** The hover: arms out from the sides (radians), a little forward, and their slow sway. */
	static final float HOVER_ARM_OUT = 0.42F, HOVER_ARM_FORWARD = -0.1F, HOVER_SWAY = 0.05F;
	/** Full flight: the arms back along the sides, and out from them. */
	static final float FLIGHT_ARM_BACK = 0.3F, FLIGHT_ARM_OUT = 0.14F;
	/** Palm blast: ticks to raise, the kick (radians) and the ticks it lowers over (from {@code PALM_LOWER_AT}). */
	static final float PALM_KICK = 0.4F, PALM_LOWER_AT = 9.0F;
	/** Palm blast, the rest of the body: the hips' drop (model pixels), the lean into it, the step of the legs, the off arm pulled back and out, and how far the kick rocks the chest and the head. */
	static final float PALM_DROP = 1.2F, PALM_LEAN = 0.1F, PALM_STEP = 0.35F, PALM_OFF_BACK = 0.45F, PALM_OFF_OUT = 0.25F, PALM_CHEST = 0.14F, PALM_HEAD = 0.1F;
	/** Recoil travels: each part up the body takes the blow this many ticks after the one before. */
	static final float RECOIL_LAG = 1.0F;
	/** How much harder the Siege frame's shots rock the wearer. */
	static final float SIEGE_RECOIL = 1.5F;
	/** A leg's length (model pixels), for carrying the legs under leaning hips. */
	static final float LEG_LENGTH = 12.0F;
	/** Launcher: the brace, and the pods' rise, hold and lowering (ticks). */
	static final float LAUNCH_ARM_BACK = 0.35F, LAUNCH_ARM_OUT = 0.3F, POD_UP = 3.0F, POD_DOWN_AT = 12.0F;
	/** Launcher, the rest of the body: the brace's drop and lean, the feet apart, the head tucked; the thump's extra drop and how far it rocks the chest back. */
	static final float LAUNCH_DROP = 1.6F, LAUNCH_LEAN = 0.2F, LAUNCH_SPREAD = 0.14F, LAUNCH_TUCK = 0.15F, LAUNCH_THUMP = 1.4F, LAUNCH_ROCK = 0.16F;
	/** Unibeam: the arms drawn back and wide, the head back, and the shake while the beam pours. */
	static final float UNI_ARM_BACK = 0.75F, UNI_ARM_OUT = 0.95F, UNI_HEAD_BACK = 0.2F, UNI_SHAKE = 0.05F;
	/** Unibeam, the rest of the body: the planted drop and spread, the chest pushed out, thrown back as it fires, then leaned into the beam. */
	static final float UNI_DROP = 1.0F, UNI_SPREAD = 0.2F, UNI_CHEST_OUT = 0.12F, UNI_THROWN = 0.18F, UNI_INTO = 0.16F;

	/** The one-knee landing: ticks to drop, when it rises, how far the body drops (model pixels) and how long the head takes to look up (ticks); the pose itself is LandingLook.kneel. */
	static final float KNEE_DOWN = 3.0F, KNEE_UP_AT = 17.0F, KNEE_DROP = 6.0F, KNEE_LOOK_UP = 5.0F;
	/** The landing's nod as the head catches up. */
	static final float KNEE_NOD = 0.2F;
	/**
	 * A Rig leg's side kick (Andy: "animated like a taekwondo side kick with a chamber turn and flick"): the chambered
	 * thigh (forward, out) and the knee folded under it; the flicked leg (forward, out: level with the hip); the hips' turn
	 * side-on (degrees); the lean away over the standing leg (radians); the standing knee's give.
	 */
	static final float SIDE_CHAMBER_X = -1.5F, SIDE_CHAMBER_Z = 0.6F, SIDE_KNEE = 2.0F, SIDE_FLICK_X = -0.15F, SIDE_FLICK_Z = 1.4F;
	static final float SIDE_TURN = 90.0F, SIDE_LEAN = 0.3F, STAND_KNEE = 0.35F;
	/** The combo roundhouse: the flicked shin (forward, out), the lean away, and the hips' extra turn side-on at the strike (degrees). */
	static final float ROUND_FLICK_X = -0.25F, ROUND_FLICK_Z = 1.5F, ROUND_LEAN = 0.4F, ROUND_TURN = 90.0F;
	/** The kicks' arms: the kicking side's dropped along the leg (forward, out), the other a guard by the chin (forward, in). */
	static final float KICK_ARM_X = -0.4F, KICK_ARM_OUT = 0.55F, GUARD_ARM_X = -1.8F, GUARD_ARM_IN = 0.25F;
		/** (0.12.x) Banking: max roll angle (radians), how fast it eases in/out. */
		static final float BANK_MAX_ROLL = 0.6F, BANK_EASE = 0.15F;
		/** Take-off: the crouch's drop and lean, the knees, the arms swept back; then the arch as the thrusters fire, the arms thrown out, and the head. */
	static final float TAKEOFF_DROP = 2.6F, TAKEOFF_LEAN = 0.32F, TAKEOFF_KNEES = 0.55F, TAKEOFF_ARMS_BACK = 0.7F, TAKEOFF_ARCH = 0.14F, TAKEOFF_ARMS_OUT = 0.55F,
		TAKEOFF_HEAD = 0.2F;
	/** Scan: the off arm up to the helm (up, in across the body, out from the side), the head dipped and tilted to it. */
	static final float SCAN_ARM_UP = -2.35F, SCAN_ARM_IN = 0.35F, SCAN_ARM_OUT = 0.45F, SCAN_HEAD = 0.12F, SCAN_TILT = 0.08F;
	/** Suit call: the arms out and a touch forward, the feet apart, the chin up. */
	static final float CALL_ARM_FORWARD = -0.12F, CALL_ARM_OUT = 1.0F, CALL_SPREAD = 0.12F, CALL_CHIN = 0.14F;
	/** Wrist table: the off forearm up and across the chest, the head down and turned to it. */
	static final float TABLE_ARM_UP = -1.15F, TABLE_ARM_ACROSS = 0.7F, TABLE_HEAD = 0.35F, TABLE_TURN = 0.2F;
	/** Thruster dash: the coil's drop and lean, then the lunge's lean, the arms swept back and out, the trailing leg. */
	static final float DASH_DROP = 1.8F, DASH_COIL = 0.25F, DASH_LEAN = 0.5F, DASH_ARMS_BACK = 0.9F, DASH_ARMS_OUT = 0.25F, DASH_TRAIL = 0.5F;
	/** Powered punch: the fist driven along the look and past it, the shoulder turned in behind it, the off arm pulled back, the step. */
	static final float PUNCH_THROUGH = 0.3F, PUNCH_TURN = 0.3F, PUNCH_OFF_BACK = 0.5F, PUNCH_STEP = 0.3F, PUNCH_LEAN = 0.16F;
	/** Barrage: the deep brace's drop and lean, the fists planted low and wide, the feet apart, the head up to watch them go; each missile's thump. */
	static final float BARRAGE_DROP = 2.4F, BARRAGE_LEAN = 0.3F, BARRAGE_ARM_BACK = 0.2F, BARRAGE_ARM_OUT = 0.5F, BARRAGE_SPREAD = 0.2F, BARRAGE_CHIN = 0.3F,
		BARRAGE_THUMP = 0.5F, BARRAGE_POD_DOWN_AT = 28.0F;
	/** The suit-ups: the slam's crouch (drop, lean), the fists' reach down, the arms thrown wide as it finishes. */
	/** The wrap's T: how far out the arms go (radians, near level), how wide the feet; the ticks each piece locks on at. */
	static final float WRAP_ARMS_OUT = 1.45F, WRAP_SPREAD = 0.12F;
	static final float[] WRAP_LOCKS = {16.0F, 30.0F, 44.0F, 60.0F};
	/** The suit-down's unlocks (RigCall's DOWN_AT). */
	static final float[] DOWN_UNLOCKS = {10.0F, 24.0F, 38.0F, 52.0F};
	static final float SUITUP_SLAM_DROP = 3.0F, SUITUP_SLAM_LEAN = 0.5F, SUITUP_FIST_X = -0.1F, SUITUP_OPEN = 1.5F;
	/** Walking at this share of full pace or more, a move leaves the legs to the walk. */
	static final float STILL_PACE = 0.35F;

	/** Per entity: {hover amount, game time it was last stepped}. */
	private static final Map<Integer, float[]> HOVER = new HashMap<>();
	private static final int MAX_TRACKS = 256;

	private RigPose() {
	}

	/** Whether this player is in the Rig's full flight at speed: Wind's cruise lean is theirs. */
	public static boolean cruising(Player player) {
		if (RigMoves.thrust(player) != RigMoves.THRUST_FLIGHT || player.onGround()) {
			return false;
		}
		double dx = player.getX() - player.xo, dy = player.getY() - player.yo, dz = player.getZ() - player.zo;
		return dx * dx + dy * dy + dz * dz >= CRUISE_SPEED * CRUISE_SPEED;
	}

	/**
	 * The Rig Thrusters' body pose, {@code hover} of the way into the steadying hover (arms down and out, palms to the
	 * ground, the slow sway) and {@code flight} into full flight (arms back along the sides), at {@code time} (ticks). Shared
	 * with the nanites' thrusters (Andy's nanite pick D6), which tip the whole body over themselves.
	 */
	public static void thrusterPose(HumanoidModel<?> h, float hover, float flight, float time, boolean armsFree) {
		if (hover > 0.001F) {
			float sway = Mth.sin(time * 0.12F) * HOVER_SWAY;
			if (armsFree) {
				set(h.rightArm, HOVER_ARM_FORWARD + sway, 0.0F, HOVER_ARM_OUT, hover);
				set(h.leftArm, HOVER_ARM_FORWARD - sway, 0.0F, -HOVER_ARM_OUT, hover);
			}
			set(h.rightLeg, 0.08F, 0.0F, 0.05F, hover);
			set(h.leftLeg, -0.03F, 0.0F, -0.05F, hover);
		}
		if (flight > 0.001F && armsFree) {
			set(h.rightArm, FLIGHT_ARM_BACK, 0.0F, FLIGHT_ARM_OUT, flight);
			set(h.leftArm, FLIGHT_ARM_BACK, 0.0F, -FLIGHT_ARM_OUT, flight);
		}
	}

	/** Whether the Rig's flight pose has the arms (Wind's cruise leaves them be). */
	public static boolean ownsArms(AvatarRenderState state) {
		Pose pose = state.getData(KEY);
		return pose != null && pose.flight() > 0.001F;
	}

	/** How far the shoulder launcher's pods are raised (0-1), for the suit drawn over this player. */
	static float pods(Player player, float partialTicks) {
		RigMoves.Move move = RigMoves.get(player);
		Minecraft minecraft = Minecraft.getInstance();
		if (move == null || move.kind() != RigMoves.LAUNCHER && move.kind() != RigMoves.BARRAGE || minecraft.level == null) {
			return 0.0F;
		}
		float t = minecraft.level.getGameTime() - move.start() + partialTicks;
		return move.kind() == RigMoves.LAUNCHER ? pods(t)
			: RigBeats.at(t, 0.0F, 0.0F, LINEAR, POD_UP, 1.0F, BACK, BARRAGE_POD_DOWN_AT, 1.0F, LINEAR, RigMoves.BARRAGE_TICKS, 0.0F, SINE);
	}

	/** From the avatar renderer's extractRenderState (RigSuitAvatarRendererMixin). */
		public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
			Minecraft minecraft = Minecraft.getInstance();
			if (!(entity instanceof Player player) || minecraft.level == null || player.isSleeping() || player.isPassenger()
				|| !Rig.wearsAny(player) && RigMoves.get(player) == null) {
				state.setData(KEY, null);
				if (entity != null) {
					HOVER.remove(entity.getId());
				}
				return;
			}
			float now = minecraft.level.getGameTime() + partialTicks;
			int kind = 0;
			float t = 0.0F;
			RigMoves.Move move = RigMoves.get(player);
			if (move != null) {
				t = now - move.start();
				if (t >= 0.0F && t < RigMoves.length(move.kind())) {
					kind = move.kind();
				}
			}
			int thrust = RigMoves.thrust(player);
			// hovering, or held still in full flight: the steadying pose; cruising, the flight's
			boolean steady = thrust == RigMoves.THRUST_HOVER || thrust == RigMoves.THRUST_FLIGHT && !cruising(player);
			float hover = hover(player, steady && !player.onGround(), now);
			float flight = thrust == RigMoves.THRUST_FLIGHT ? WindPose.amount(player, partialTicks) : 0.0F;
			// banking roll
			float bank = 0.0F;
			if (RigClient.banking() && thrust == RigMoves.THRUST_FLIGHT) {
				double dx = player.getX() - player.xo, dz = player.getZ() - player.zo;
				double speed = Math.sqrt(dx * dx + dz * dz);
				float targetBank = 0.0F;
				if (speed > 0.05) {
					// calculate turn rate from velocity change
					Vec3 vel = player.getDeltaMovement();
					Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
					if (look.lengthSqr() > 1.0E-4) {
						Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
						double sideVel = vel.multiply(1.0, 0.0, 1.0).dot(right);
						targetBank = (float)Mth.clamp(sideVel * 10.0, -1.0, 1.0);
					}
				}
				// ease the bank
				float[] track = HOVER.computeIfAbsent(player.getId() + 1000000, k -> new float[] {0.0F, now});
				float dt = Mth.clamp(now - track[1], 0.0F, 5.0F);
				track[1] = now;
				track[0] += (targetBank - track[0]) * BANK_EASE * dt;
				bank = track[0];
			}
			float recoil = Rig.frame(player) == RigFrame.SIEGE ? SIEGE_RECOIL : 1.0F;
			float still = player.onGround() ? 1.0F - Mth.clamp(state.walkAnimationSpeed / STILL_PACE, 0.0F, 1.0F) : 1.0F;
			// a Rig prosthetic arm's shot (no suit on) comes from the arm it is fitted to (the right one first, as RigLimbs picks)
			int palmSide = Rig.wearsAny(player) ? 0
				: Prosthetics.hasRig(player, Dismember.RIGHT_ARM) ? 1 : Prosthetics.hasRig(player, Dismember.LEFT_ARM) ? -1 : 0;
			// and a Rig leg's kick swings the leg it is fitted to (the right one first, as RigLimbs picks)
			int kickSide = Prosthetics.hasRig(player, Dismember.RIGHT_LEG) || !Prosthetics.hasRig(player, Dismember.LEFT_LEG) ? 1 : -1;
			state.setData(KEY, kind == 0 && hover <= 0.001F && flight <= 0.001F && Math.abs(bank) < 0.001F ? null
				: new Pose(kind, t, hover, flight, bank, now, recoil, still, palmSide, kickSide));
			if (kind == RigMoves.KICK || kind == RigMoves.ROUNDHOUSE) {
				// the kick turns the whole body (side-on, and the roundhouse all the way round), the head kept on the look
				Kick k = kick(kind, t);
				float s = kickSide < 0 ? -1.0F : 1.0F;
				state.bodyRot += s * k.bodyTurn();
				state.yRot += s * k.headTurn();
			}
		}

	/** The hover pose's amount, easing toward {@code on} as time passes. */
	private static float hover(Player player, boolean on, float now) {
		float[] track = HOVER.get(player.getId());
		if (track == null) {
			if (!on) {
				return 0.0F;
			}
			if (HOVER.size() > MAX_TRACKS) {
				HOVER.clear();
			}
			track = new float[] {0.0F, now};
			HOVER.put(player.getId(), track);
		}
		float dt = Mth.clamp(now - track[1], 0.0F, 5.0F);
		track[1] = now;
		track[0] = Mth.clamp(track[0] + (on ? HOVER_EASE : -HOVER_EASE) * dt, 0.0F, 1.0F);
		if (!on && track[0] <= 0.0F) {
			HOVER.remove(player.getId());
		}
		return track[0];
	}

	/** After a humanoid model animates (the suit drawn over the body takes it too). */
		public static void applyModel(Model<?> model, Object state) {
			if (!(state instanceof AvatarRenderState avatar) || !(model instanceof HumanoidModel<?> h)) {
				return;
			}
			Pose pose = avatar.getData(KEY);
			if (pose == null) {
				return;
			}
			// banking roll: roll the whole body
			if (Math.abs(pose.bank()) > 0.001F) {
				h.body.zRot = Mth.lerp(pose.bank(), h.body.zRot, pose.bank() * BANK_MAX_ROLL);
				h.head.zRot = Mth.lerp(pose.bank(), h.head.zRot, pose.bank() * BANK_MAX_ROLL * 0.5F);
			}
			float time = pose.time();
			if (pose.hover() > 0.001F) {
			float sway = Mth.sin(time * 0.12F) * HOVER_SWAY;
			set(h.rightArm, HOVER_ARM_FORWARD + sway, 0.0F, HOVER_ARM_OUT, pose.hover());
			set(h.leftArm, HOVER_ARM_FORWARD - sway, 0.0F, -HOVER_ARM_OUT, pose.hover());
			set(h.rightLeg, 0.08F, 0.0F, 0.05F, pose.hover());
			set(h.leftLeg, -0.03F, 0.0F, -0.05F, pose.hover());
		}
		if (pose.flight() > 0.001F) {
			set(h.rightArm, FLIGHT_ARM_BACK, 0.0F, FLIGHT_ARM_OUT, pose.flight());
			set(h.leftArm, FLIGHT_ARM_BACK, 0.0F, -FLIGHT_ARM_OUT, pose.flight());
		}
		boolean leftMain = pose.kind() == RigMoves.PALM && pose.palmSide() != 0 ? pose.palmSide() < 0 : avatar.mainArm == HumanoidArm.LEFT;
		ModelPart main = leftMain ? h.leftArm : h.rightArm, off = leftMain ? h.rightArm : h.leftArm;
		ModelPart front = leftMain ? h.rightLeg : h.leftLeg, rear = leftMain ? h.leftLeg : h.rightLeg;
		float side = leftMain ? -1.0F : 1.0F;
		float t = pose.t(), recoil = pose.recoil(), still = pose.still();
		switch (pose.kind()) {
			case RigMoves.PALM -> {
				// wind-up: the arm snaps out along the look (past it and back) as the hips drop and the back leg braces;
				// release: the kick runs up the arm, into the chest a tick later, the head after that; then it all settles
				float fire = RigMoves.PALM_FIRE;
				float raise = RigBeats.at(t, 0.0F, 0.0F, LINEAR, fire, 1.0F, BACK, PALM_LOWER_AT, 1.0F, LINEAR, RigMoves.PALM_TICKS, 0.0F, SINE);
				float stance = RigBeats.at(t, 0.0F, 0.0F, LINEAR, fire, 1.0F, OUT, PALM_LOWER_AT, 1.0F, LINEAR, RigMoves.PALM_TICKS, 0.0F, SINE);
				float kick = PALM_KICK * recoil * pulse(t - fire, 1.0F, 4.5F);
				float chest = PALM_CHEST * recoil * pulse(t - fire - RECOIL_LAG, 1.5F, 5.0F);
				float nod = PALM_HEAD * recoil * pulse(t - fire - 2.0F * RECOIL_LAG, 1.5F, 5.0F);
				crouch(h, PALM_DROP * stance, PALM_LEAN * stance - chest);
				brace(front, rear, side, PALM_STEP * stance * still);
				set(main, -Mth.HALF_PI + h.head.xRot - kick, h.head.yRot - side * 0.1F, 0.0F, raise);
				set(off, PALM_OFF_BACK, 0.0F, -side * PALM_OFF_OUT, stance);
				h.head.xRot -= nod;
			}
			case RigMoves.LAUNCHER -> {
				// wind-up: down into a brace as the pods rise; release: the thump drives the hips down and the chest back
				float fire = RigMoves.LAUNCHER_FIRE;
				float amount = RigBeats.at(t, 0.0F, 0.0F, LINEAR, fire, 1.0F, OUT, POD_DOWN_AT, 1.0F, LINEAR, RigMoves.LAUNCHER_TICKS, 0.0F, SINE);
				float thump = recoil * pulse(t - fire, 1.0F, 6.0F);
				float nod = recoil * pulse(t - fire - RECOIL_LAG, 1.5F, 6.0F);
				crouch(h, LAUNCH_DROP * amount + LAUNCH_THUMP * thump, LAUNCH_LEAN * amount - LAUNCH_ROCK * thump);
				set(h.rightArm, LAUNCH_ARM_BACK, 0.0F, LAUNCH_ARM_OUT, amount);
				set(h.leftArm, LAUNCH_ARM_BACK, 0.0F, -LAUNCH_ARM_OUT, amount);
				spread(h, LAUNCH_SPREAD * amount * still);
				h.head.xRot += LAUNCH_TUCK * amount - LAUNCH_ROCK * nod;
			}
			case RigMoves.UNIBEAM -> {
				// wind-up: arms drawn back and wide, chest out, feet planted wide while the reactor whines; release: the
				// chest is thrown back by the beam, then leans into it and trembles; settle: forward past rest and back
				float charge = RigUnibeam.CHARGE_TICKS, end = charge + RigUnibeam.BEAM_TICKS;
				float amount = RigBeats.at(t, 0.0F, 0.0F, LINEAR, charge, 1.0F, SINE, end, 1.0F, LINEAR, end + RigMoves.UNIBEAM_SETTLE, 0.0F, BACK);
				float thrown = recoil * pulse(t - charge, 1.5F, 6.0F);
				float lean = RigBeats.at(t, charge, 0.0F, LINEAR, charge + 5.0F, 1.0F, SINE, end, 1.0F, LINEAR, end + 3.0F, 0.0F, OUT);
				float shake = t >= charge && t < end ? Mth.sin(time * 2.7F) * UNI_SHAKE : 0.0F;
				crouch(h, UNI_DROP * amount, -UNI_CHEST_OUT * amount - UNI_THROWN * thrown + UNI_INTO * lean + shake * 0.5F);
				set(h.rightArm, UNI_ARM_BACK + shake, 0.0F, UNI_ARM_OUT - shake, amount);
				set(h.leftArm, UNI_ARM_BACK - shake, 0.0F, -UNI_ARM_OUT + shake, amount);
				spread(h, UNI_SPREAD * amount * still);
				h.head.xRot = Mth.lerp(amount, h.head.xRot, h.head.xRot - UNI_HEAD_BACK + UNI_INTO * lean);
			}
			case RigMoves.KNEE -> {
				// the one-knee landing: down fast and a little too far, held with a fist on the ground, then up. Drawn as the
				// nanites' landing is (Andy's nanite picks D2, Q7: one landing look in the pack): right knee down, left foot
				// planted, fist on the ground, the other arm swept back, head down then looking up as it rises
				float amount = RigBeats.at(t, 0.0F, 0.0F, LINEAR, KNEE_DOWN, 1.0F, BACK, KNEE_UP_AT, 1.0F, LINEAR, RigMoves.KNEE_TICKS, 0.0F, SINE);
				float nod = pulse(t - KNEE_DOWN, 2.0F, 7.0F);
				float headUp = Mth.clamp((t - KNEE_UP_AT + KNEE_LOOK_UP) / KNEE_LOOK_UP, 0.0F, 1.0F);
				com.jaymospowers.client.power.nanite.look.LandingLook.kneel(h, Math.min(1.0F, amount), headUp, true);
				for (ModelPart part : new ModelPart[] {h.head, h.body, h.rightArm, h.leftArm, h.rightLeg, h.leftLeg}) {
					part.y += KNEE_DROP * amount;
				}
				h.head.xRot += KNEE_NOD * nod;
			}
			case RigMoves.KICK, RigMoves.ROUNDHOUSE -> {
				// the leg chambered, then flicked out level with the hip, the body leaning away over the standing leg, the
				// arms balancing it; the hips' turn is the whole body's (extract), the knees fold in bendLimbs
				Kick k = kick(pose.kind(), t);
				float s = pose.kickSide() < 0 ? -1.0F : 1.0F;
				ModelPart kicker = s < 0 ? h.leftLeg : h.rightLeg, standing = s < 0 ? h.rightLeg : h.leftLeg;
				ModelPart kickArm = s < 0 ? h.leftArm : h.rightArm, guardArm = s < 0 ? h.rightArm : h.leftArm;
				set(kicker, k.legX(), 0.0F, s * k.legZ(), k.amount());
				set(standing, 0.12F, 0.0F, 0.0F, k.amount());
				set(kickArm, KICK_ARM_X, 0.0F, s * KICK_ARM_OUT, k.guard());
				set(guardArm, GUARD_ARM_X, 0.0F, s * GUARD_ARM_IN, k.guard());
				tilt(h, s * k.lean());
			}
			case RigMoves.TAKEOFF -> {
				// wind-up: a deep crouch, arms swept back; release: the body snaps straight as the thrusters fire, arms thrown
				// down and out; settle into the hover or the flight
				float crouch = RigBeats.at(t, 0.0F, 0.0F, LINEAR, RigMoves.TAKEOFF_CROUCH, 1.0F, OUT, RigMoves.TAKEOFF_CROUCH + 2.0F, 0.0F, BACK);
				float thrown = RigBeats.at(t, RigMoves.TAKEOFF_CROUCH, 0.0F, LINEAR, RigMoves.TAKEOFF_CROUCH + 2.0F, 1.0F, BACK, RigMoves.TAKEOFF_TICKS, 0.0F, SINE);
				crouch(h, TAKEOFF_DROP * crouch, TAKEOFF_LEAN * crouch - TAKEOFF_ARCH * thrown);
				set(h.rightLeg, -TAKEOFF_KNEES, 0.0F, 0.06F, crouch);
				set(h.leftLeg, -TAKEOFF_KNEES * 0.7F, 0.0F, -0.06F, crouch);
				set(h.rightArm, TAKEOFF_ARMS_BACK, 0.0F, 0.3F, crouch);
				set(h.leftArm, TAKEOFF_ARMS_BACK, 0.0F, -0.3F, crouch);
				set(h.rightArm, 0.15F, 0.0F, TAKEOFF_ARMS_OUT, thrown);
				set(h.leftArm, 0.15F, 0.0F, -TAKEOFF_ARMS_OUT, thrown);
				h.head.xRot += TAKEOFF_HEAD * crouch - TAKEOFF_HEAD * thrown;
			}
			case RigMoves.SCAN -> {
				// two fingers to the side of the helm, the head dipped to listen; held while the sweep goes out
				float amount = RigBeats.at(t, 0.0F, 0.0F, LINEAR, 3.0F, 1.0F, BACK, RigMoves.SCAN_TICKS - 5.0F, 1.0F, LINEAR, RigMoves.SCAN_TICKS, 0.0F, SINE);
				set(off, SCAN_ARM_UP, side * SCAN_ARM_IN, -side * SCAN_ARM_OUT, amount);
				h.head.xRot += SCAN_HEAD * amount;
				h.head.zRot += -side * SCAN_TILT * amount;
			}
			case RigMoves.CALL -> {
				// arms out from the sides and still, chin up, feet planted, while the plates come in and lock on
				float amount = RigBeats.at(t, 0.0F, 0.0F, LINEAR, 5.0F, 1.0F, BACK, RigMoves.CALL_TICKS - 8.0F, 1.0F, LINEAR, RigMoves.CALL_TICKS, 0.0F, SINE);
				set(h.rightArm, CALL_ARM_FORWARD, 0.0F, CALL_ARM_OUT, amount);
				set(h.leftArm, CALL_ARM_FORWARD, 0.0F, -CALL_ARM_OUT, amount);
				spread(h, CALL_SPREAD * amount * still);
				h.head.xRot -= CALL_CHIN * amount;
			}
			case RigMoves.SUITUP_SLAM -> {
				// down into a crouch, fists to the ground, the plates thudding on one by one; then up out of it, arms flung wide
				float down = RigBeats.at(t, 0.0F, 0.0F, LINEAR, 4.0F, 1.0F, OUT, 14.0F, 1.0F, LINEAR, 18.0F, 0.0F, SINE);
				float open = RigBeats.at(t, 13.0F, 0.0F, LINEAR, 17.0F, 1.0F, BACK, RigMoves.SUITUP_SLAM_TICKS, 0.0F, SINE);
				float thud = 0.5F * Mth.abs(Mth.sin(t * 1.3F)) * down * (1.0F - open);
				crouch(h, SUITUP_SLAM_DROP * down + thud, SUITUP_SLAM_LEAN * down);
				set(h.rightArm, SUITUP_FIST_X, 0.0F, 0.3F, down);
				set(h.leftArm, SUITUP_FIST_X, 0.0F, -0.3F, down);
				spread(h, 0.2F * down * still);
				h.head.xRot += 0.35F * down - 0.5F * open;
				set(h.rightArm, 0.2F, 0.0F, SUITUP_OPEN, open);
				set(h.leftArm, 0.2F, 0.0F, -SUITUP_OPEN, open);
			}
			case RigMoves.SUITUP_WRAP -> {
				// arms thrown out wide and held there, feet apart, chin up as the shell comes in; the head dips as the helm folds
				// over it (it lands 60 ticks in) and comes up lit; then the arms come down to the sides with fists closed
				float wide = RigBeats.at(t, 0.0F, 0.0F, LINEAR, 7.0F, 1.0F, BACK, 66.0F, 1.0F, LINEAR, 76.0F, 0.0F, SINE);
				float down = RigBeats.at(t, 66.0F, 0.0F, LINEAR, 76.0F, 1.0F, OUT, RigMoves.SUITUP_WRAP_TICKS - 4.0F, 1.0F, LINEAR,
					RigMoves.SUITUP_WRAP_TICKS, 0.0F, SINE);
				float dip = RigBeats.at(t, 56.0F, 0.0F, LINEAR, 60.0F, 1.0F, OUT, 68.0F, 0.0F, SINE);
				// each piece's lock jolts the arms a little (arms, core, legs land 16, 30, 44 ticks in)
				float jolt = 0.0F;
				for (float at : WRAP_LOCKS) {
					float since = t - at;
					if (since >= 0.0F && since < 4.0F) {
						jolt = Math.max(jolt, 1.0F - since / 4.0F);
					}
				}
				set(h.rightArm, -0.05F - 0.06F * jolt, 0.0F, WRAP_ARMS_OUT, wide);
				set(h.leftArm, -0.05F - 0.06F * jolt, 0.0F, -WRAP_ARMS_OUT, wide);
				spread(h, WRAP_SPREAD * Math.max(wide, down) * still);
				h.head.xRot += -0.18F * wide + 0.35F * dip;
				set(h.rightArm, -0.15F, 0.0F, 0.12F, down);
				set(h.leftArm, -0.15F, 0.0F, -0.12F, down);
				crouch(h, 0.6F * jolt * wide, 0.0F);
			}
			case RigMoves.SUITDOWN -> {
				// the wrap backwards: arms out wide, chin up as the helm folds back off (10 ticks in), a jolt as each piece
				// unlocks, then the arms come down and a roll of the shoulders, the suit gone
				float wide = RigBeats.at(t, 0.0F, 0.0F, LINEAR, 6.0F, 1.0F, BACK, 58.0F, 1.0F, LINEAR, 66.0F, 0.0F, SINE);
				float down = RigBeats.at(t, 58.0F, 0.0F, LINEAR, 66.0F, 1.0F, OUT, RigMoves.SUITDOWN_TICKS - 4.0F, 1.0F, LINEAR,
					RigMoves.SUITDOWN_TICKS, 0.0F, SINE);
				float lift = RigBeats.at(t, 8.0F, 0.0F, LINEAR, 12.0F, 1.0F, OUT, 20.0F, 0.0F, SINE);
				float jolt = 0.0F;
				for (float at : DOWN_UNLOCKS) {
					float since = t - at;
					if (since >= 0.0F && since < 4.0F) {
						jolt = Math.max(jolt, 1.0F - since / 4.0F);
					}
				}
				set(h.rightArm, -0.05F + 0.06F * jolt, 0.0F, WRAP_ARMS_OUT, wide);
				set(h.leftArm, -0.05F + 0.06F * jolt, 0.0F, -WRAP_ARMS_OUT, wide);
				spread(h, WRAP_SPREAD * Math.max(wide, down) * still);
				h.head.xRot += -0.1F * wide - 0.3F * lift;
				set(h.rightArm, 0.0F, 0.0F, 0.1F, down);
				set(h.leftArm, 0.0F, 0.0F, -0.1F, down);
				crouch(h, -0.3F * jolt * wide, 0.0F);
			}
			case RigMoves.SUITUP_STEP -> {
				// arms held out wide while the shell stands open round you; then drawn in across the chest as it folds shut;
				// then the arms fall and the chin comes up
				float wide = RigBeats.at(t, 0.0F, 0.0F, LINEAR, 6.0F, 1.0F, OUT, 24.0F, 1.0F, LINEAR, 30.0F, 0.0F, SINE);
				float fold = RigBeats.at(t, 24.0F, 0.0F, LINEAR, 32.0F, 1.0F, OUT, 38.0F, 1.0F, LINEAR, RigMoves.SUITUP_STEP_TICKS, 0.0F, SINE);
				set(h.rightArm, -0.2F, 0.0F, 1.25F, wide);
				set(h.leftArm, -0.2F, 0.0F, -1.25F, wide);
				spread(h, 0.1F * wide * still);
				set(h.rightArm, -1.3F, -0.8F, 0.1F, fold);
				set(h.leftArm, -1.3F, 0.8F, -0.1F, fold);
				h.head.xRot += 0.2F * fold - 0.15F * wide;
				brace(front, rear, side, 0.25F * Math.min(1.0F, wide + fold) * still);
			}
			case RigMoves.SUITUP_FLIGHT -> {
				// laid out like a dive, fists thrown out ahead, legs trailing; at the lock the arms snap back and out
				float dive = RigBeats.at(t, 0.0F, 0.0F, LINEAR, 4.0F, 1.0F, OUT, 16.0F, 1.0F, LINEAR, 20.0F, 0.0F, BACK);
				float lock = RigBeats.at(t, 15.0F, 0.0F, LINEAR, 19.0F, 1.0F, BACK, RigMoves.SUITUP_FLIGHT_TICKS, 0.0F, SINE);
				crouch(h, 0.0F, 0.55F * dive);
				set(h.rightArm, -3.0F, 0.0F, 0.12F, dive);
				set(h.leftArm, -3.0F, 0.0F, -0.12F, dive);
				set(h.rightLeg, 0.45F, 0.0F, 0.05F, dive);
				set(h.leftLeg, 0.45F, 0.0F, -0.05F, dive);
				h.head.xRot -= 0.5F * dive;
				set(h.rightArm, 0.15F, 0.0F, 0.9F, lock);
				set(h.leftArm, 0.15F, 0.0F, -0.9F, lock);
				h.head.xRot += 0.2F * lock;
			}
			case RigMoves.SUITUP_FALL -> {
				// a skydiver's spread: arms up and out, legs apart, head back, the wind working them; the plates lock on round it
				float catchIn = RigBeats.at(t, 0.0F, 0.0F, LINEAR, 6.0F, 1.0F, OUT, RigMoves.SUITUP_FALL_TICKS, 1.0F, LINEAR);
				float flutter = Mth.sin(pose.time() * 0.9F) * 0.12F;
				set(h.rightArm, -2.5F + flutter, 0.0F, 0.95F, catchIn);
				set(h.leftArm, -2.5F - flutter, 0.0F, -0.95F, catchIn);
				set(h.rightLeg, 0.2F + flutter, 0.0F, 0.5F, catchIn);
				set(h.leftLeg, 0.2F - flutter, 0.0F, -0.5F, catchIn);
				h.head.xRot -= 0.45F * catchIn;
			}
			case RigMoves.SUITUP_BRAKE -> {
				// the thrusters roar: arms down and out, palms to the ground, legs together and hanging, the chin up
				float amount = RigBeats.at(t, 0.0F, 0.0F, LINEAR, 4.0F, 1.0F, BACK, RigMoves.SUITUP_BRAKE_TICKS, 1.0F, LINEAR);
				float sway = Mth.sin(pose.time() * 0.3F) * 0.05F;
				set(h.rightArm, 0.1F + sway, 0.0F, 0.7F, amount);
				set(h.leftArm, 0.1F - sway, 0.0F, -0.7F, amount);
				set(h.rightLeg, 0.08F, 0.0F, 0.06F, amount);
				set(h.leftLeg, -0.03F, 0.0F, -0.06F, amount);
				h.head.xRot -= 0.18F * amount;
			}
			case RigMoves.TABLE -> {
				// the forearm brought up across the chest and a look down at it
				float amount = RigBeats.at(t, 0.0F, 0.0F, LINEAR, 4.0F, 1.0F, BACK, RigMoves.TABLE_TICKS - 6.0F, 1.0F, LINEAR, RigMoves.TABLE_TICKS, 0.0F, SINE);
				set(off, TABLE_ARM_UP, side * TABLE_ARM_ACROSS, 0.0F, amount);
				h.head.xRot += TABLE_HEAD * amount;
				h.head.yRot += -side * TABLE_TURN * amount;
			}
			case RigMoves.DASH -> {
				// wind-up: a coil, hips down and arms swept back; release: thrown forward flat behind the head, a leg trailing; settle
				float fire = RigMoves.DASH_FIRE;
				float coil = RigBeats.at(t, 0.0F, 0.0F, LINEAR, fire, 1.0F, OUT, fire + 2.0F, 0.0F, IN);
				float lunge = RigBeats.at(t, fire, 0.0F, LINEAR, fire + 2.0F, 1.0F, BACK, RigMoves.DASH_TICKS - 4.0F, 1.0F, LINEAR, RigMoves.DASH_TICKS, 0.0F, SINE);
				float amount = Math.max(coil, Math.min(lunge, 1.0F));
				crouch(h, DASH_DROP * coil, DASH_COIL * coil + DASH_LEAN * lunge);
				set(h.rightArm, DASH_ARMS_BACK, 0.0F, DASH_ARMS_OUT, amount);
				set(h.leftArm, DASH_ARMS_BACK, 0.0F, -DASH_ARMS_OUT, amount);
				brace(front, rear, side, DASH_TRAIL * lunge);
				h.head.xRot -= DASH_LEAN * 0.8F * lunge;
			}
			case RigMoves.PUNCH -> {
				// no wind-up (the blow has landed): the fist driven through past the line, the shoulder behind it, then back
				float amount = RigBeats.at(t, 0.0F, 0.0F, LINEAR, 1.0F, 1.0F, BACK, 3.0F, 1.0F, LINEAR, RigMoves.PUNCH_TICKS, 0.0F, SINE);
				crouch(h, 0.0F, PUNCH_LEAN * amount);
				h.body.yRot += -side * PUNCH_TURN * amount;
				set(main, -Mth.HALF_PI + h.head.xRot - PUNCH_THROUGH * 0.3F, h.head.yRot - side * PUNCH_THROUGH, 0.0F, Math.min(amount, 1.0F));
				set(off, PUNCH_OFF_BACK, 0.0F, -side * 0.2F, Math.min(amount, 1.0F));
				brace(front, rear, side, PUNCH_STEP * amount * still);
			}
			case RigMoves.BARRAGE -> {
				// wind-up: down into a deep brace, fists low and wide, as the pods rise; release: each missile thumps the hips
				// down while the head comes up to watch them go; settle as the pods lower
				float fire = RigMoves.BARRAGE_FIRE;
				float amount = RigBeats.at(t, 0.0F, 0.0F, LINEAR, fire, 1.0F, OUT, BARRAGE_POD_DOWN_AT, 1.0F, LINEAR, RigMoves.BARRAGE_TICKS, 0.0F, SINE);
				float firing = t >= fire && t < BARRAGE_POD_DOWN_AT - 6.0F ? 1.0F : 0.0F;
				float thump = firing * recoil * pulse((t - fire) % 2.0F, 0.5F, 2.0F);
				float watch = RigBeats.at(t, fire, 0.0F, LINEAR, fire + 4.0F, 1.0F, SINE, BARRAGE_POD_DOWN_AT, 1.0F, LINEAR, RigMoves.BARRAGE_TICKS, 0.0F, SINE);
				crouch(h, BARRAGE_DROP * amount + BARRAGE_THUMP * thump, BARRAGE_LEAN * amount);
				set(h.rightArm, BARRAGE_ARM_BACK, 0.0F, BARRAGE_ARM_OUT, amount);
				set(h.leftArm, BARRAGE_ARM_BACK, 0.0F, -BARRAGE_ARM_OUT, amount);
				spread(h, BARRAGE_SPREAD * amount * still);
				h.head.xRot -= (BARRAGE_LEAN + BARRAGE_CHIN) * watch;
			}
			case RigMoves.ARM_BLADE, RigMoves.ARM_MACE, RigMoves.ARM_PILE, RigMoves.ARM_DRILL,
				RigMoves.ARM_LANCE, RigMoves.ARM_LASH, RigMoves.ARM_MIMIC ->
				RigFormsClient.applyForm(model, pose.kind(), t, recoil, still);
			default -> {
			}
		}
	}

	/**
	 * A kick's frame: the kicking leg's swing (forward, out), how much of it shows, the kicking knee's fold and the standing
	 * knee's give, the lean away, the arms' share, the whole body's turn and the head's turn back toward the look (degrees,
	 * for the right leg: the left leg's are mirrored).
	 */
	record Kick(float legX, float legZ, float amount, float knee, float standKnee, float lean, float guard, float bodyTurn, float headTurn) {
	}

	/** The side kick's or the roundhouse's frame {@code t} ticks in. */
	static Kick kick(int kind, float t) {
		boolean round = kind == RigMoves.ROUNDHOUSE;
		float fire = round ? RigMoves.ROUNDHOUSE_FIRE : RigMoves.KICK_FIRE, end = round ? RigMoves.ROUNDHOUSE_TICKS : RigMoves.KICK_TICKS;
		// chamber: up fast and held through the turn, gone as the leg flicks out; it comes back as the leg is drawn in, then down
		float chamberUp = round ? 3.0F : fire - 1.0F;
		float chamber = RigBeats.at(t, 0.0F, 0.0F, LINEAR, chamberUp, 1.0F, OUT, fire - 1.0F, 1.0F, LINEAR, fire + 1.0F, 0.0F, IN, fire + 2.5F, 0.0F,
			LINEAR, fire + 4.5F, 0.9F, SINE, end - 1.0F, 0.0F, SINE);
		// the flick: snapped out past the line and back, held a beat, drawn in
		float flick = RigBeats.at(t, fire - 0.5F, 0.0F, LINEAR, fire + 1.0F, 1.0F, BACK, fire + 2.5F, 1.0F, LINEAR, fire + 4.5F, 0.0F, SINE);
		float sum = chamber + flick;
		float amount = Math.min(1.0F, sum);
		float legX = sum < 1.0E-4F ? 0.0F : (SIDE_CHAMBER_X * chamber + (round ? ROUND_FLICK_X : SIDE_FLICK_X) * flick) / sum;
		float legZ = sum < 1.0E-4F ? 0.0F : (SIDE_CHAMBER_Z * chamber + (round ? ROUND_FLICK_Z : SIDE_FLICK_Z) * flick) / sum;
		float lean = (round ? ROUND_LEAN : SIDE_LEAN) * flick + 0.08F * chamber;
		float guard = RigBeats.at(t, 0.0F, 0.0F, LINEAR, 2.0F, 1.0F, OUT, end - 3.0F, 1.0F, LINEAR, end, 0.0F, SINE);
		// side-on: the hips turned half over in the chamber and the rest with the flick, back square as the foot comes down
		float side = RigBeats.at(t, 0.0F, 0.0F, LINEAR, fire - 1.0F, 0.5F, SINE, fire + 0.5F, 1.0F, BACK, fire + 3.0F, 1.0F, LINEAR, end - 1.0F, 0.0F, SINE);
		float turn = (round ? ROUND_TURN : SIDE_TURN) * side;
		float body = -(turn + (round ? 360.0F * roundhouseSpin(t) : 0.0F));
		return new Kick(legX, legZ, amount, SIDE_KNEE * chamber, STAND_KNEE * amount, lean, guard, body, turn);
	}

	/** How far round the roundhouse's whole turn is {@code t} ticks in (0-1, one full turn by the strike): the body's, and your camera's. */
	public static float roundhouseSpin(float t) {
		return RigBeats.at(t, 1.0F, 0.0F, LINEAR, RigMoves.ROUNDHOUSE_FIRE + 0.5F, 1.0F, SINE);
	}

	/** Last thing before the model is drawn: a kick's knees folded (put back straight by {@code KneeBend.restore}). */
	public static void bendLimbs(Model<?> model, Object state) {
		if (!(state instanceof AvatarRenderState avatar) || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		Pose pose = avatar.getData(KEY);
		if (pose == null || pose.kind() != RigMoves.KICK && pose.kind() != RigMoves.ROUNDHOUSE) {
			return;
		}
		Kick k = kick(pose.kind(), pose.t());
		boolean left = pose.kickSide() < 0;
		KneeBend.bend(left ? h.leftLeg : h.rightLeg, k.knee());
		KneeBend.bend(left ? h.rightLeg : h.leftLeg, k.standKnee());
	}

	/**
	 * The upper body tipped sideways about the hips by {@code a} radians (+ toward the model's +X, its left): the chest,
	 * the head and the arms swung over together, the legs left where they stand.
	 */
	private static void tilt(HumanoidModel<?> h, float a) {
		if (Math.abs(a) < 1.0E-4F) {
			return;
		}
		float dx = LEG_LENGTH * Mth.sin(a), dy = LEG_LENGTH * (1.0F - Mth.cos(a));
		for (ModelPart part : new ModelPart[] {h.body, h.head, h.rightArm, h.leftArm}) {
			part.x += dx;
			part.y += dy;
			part.zRot += part == h.head ? a * 0.5F : a;
		}
	}

	/** A blow's shape: nothing before 0, up to 1 by {@code rise} (fast, slowing), back to nothing by {@code end}. */
	private static float pulse(float t, float rise, float end) {
		return RigBeats.at(t, 0.0F, 0.0F, LINEAR, rise, 1.0F, OUT, end, 0.0F, SINE);
	}

	/**
	 * The hips drop by {@code drop} (model pixels) and the chest leans by {@code lean} (radians, forward positive) about
	 * the neck, the legs carried back under the hips the way a sneak's are.
	 */
	private static void crouch(HumanoidModel<?> h, float drop, float lean) {
		h.body.xRot += lean;
		h.head.y += drop;
		h.body.y += drop;
		h.rightArm.y += drop;
		h.leftArm.y += drop;
		float back = LEG_LENGTH * Mth.sin(lean), up = LEG_LENGTH * (1.0F - Mth.cos(lean));
		for (ModelPart leg : new ModelPart[] {h.rightLeg, h.leftLeg}) {
			leg.z += back;
			leg.y += drop - up;
		}
	}

	/** A fighter's stance: the front leg forward, the rear leg back and turned out. */
	private static void brace(ModelPart front, ModelPart rear, float side, float amount) {
		front.xRot -= amount;
		rear.xRot += amount * 1.15F;
		rear.zRot += side * amount * 0.3F;
	}

	/** Feet planted apart. */
	private static void spread(HumanoidModel<?> h, float amount) {
		h.rightLeg.zRot += amount;
		h.leftLeg.zRot -= amount;
	}

	private static float pods(float t) {
		return RigBeats.at(t, 0.0F, 0.0F, LINEAR, POD_UP, 1.0F, BACK, POD_DOWN_AT, 1.0F, LINEAR, RigMoves.LAUNCHER_TICKS, 0.0F, SINE);
	}

	private static void set(ModelPart part, float xRot, float yRot, float zRot, float amount) {
		part.xRot = Mth.lerp(amount, part.xRot, xRot);
		part.yRot = Mth.lerp(amount, part.yRot, yRot);
		part.zRot = Mth.lerp(amount, part.zRot, zRot);
	}

}
