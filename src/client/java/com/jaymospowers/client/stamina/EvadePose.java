package com.jaymospowers.client.stamina;

import com.jaymospowers.client.KneeBend;
import com.jaymospowers.client.PoseBlend;
import com.jaymospowers.client.combat.FightingClient;
import com.jaymospowers.client.power.web.FirstPersonCompat;
import com.jaymospowers.client.power.wind.CombatAnimCompat;
import com.jaymospowers.power.zfighter.ZFighterCombo;
import com.jaymospowers.stamina.Dodge;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/**
 * How a dodge looks, for everyone (Andy, 2026-11-30, with a clip: "this is perfect ... as you can see it doesnt clip through
 * the ground or clothing"). The motions are {@link EvadeKeys}'; our own, after what the clip shows: a tap drops the body into a
 * low skidding lunge the way it goes, and held it dives on over its hands and shoulders, comes up low on its feet and rises.
 * <ul>
 * <li><b>One motion for every way</b>: the body turns to face where it's going, as in the clip, and back as it rises. Only
 * a dash backward doesn't: it goes back facing what it's dodging.</li>
 * <li><b>Never in the ground</b>: every frame the pose's own boxes are measured and the body stood with the lowest of them on
 * the ground ({@link EvadeKeys#lowest}), armour's thickness allowed for as it goes over.</li>
 * <li><b>One dodge runs on into the next</b>: a dodge starts from however the last one had the body ({@link Track}).</li>
 * <li><b>Cancels are hard cuts, both ways</b> (Andy, 2026-12-03: "the cancel should actually cancel the previous animation
 * and clearly play the dash, and the dash itself can be canceled into the punch animation, dont try to blend it ...
 * 'animation cancelling' for a reason"). A dodge out of a swing has the whole body from its first frame: the swing stops
 * being drawn ({@link #holdsBody}; the string's swing is cut, {@code FightingClient#cutForDodge}, and not drawn while the
 * dodge has the body, {@code PlayerPoserMixin}) and the dash's limbs and turn are all there at once. A blow thrown out of a
 * dodge takes the body back the same frame its own motion starts, with no fade either way ({@link #cutIn}).</li>
 * </ul>
 * Picked back by Andy (2026-12-13) from every version we'd had, the look only (today's distances and timing stay):
 * <ul>
 * <li><b>A dash to the side or back is the upright lunge</b> of Nov 23 to 30 ({@link #lunge(float, float, float, float[])}): planted on its feet the
 * way it goes, hips dropped, the body leaning in, the guard up and the head level on what it dodged. A dash ahead is the
 * low skid.</li>
 * <li><b>Some dashes aren't ours to draw</b> ({@link Dodge#look}): the fight's forward dash in combat mode ({@code fight_dash_front}, drawn by {@code CoreMotionPal}), and
 * the Legends Core evades for the acrobatic ({@code CoreMotionPal}). The body is left to them ({@link #handedOff}).</li>
 * </ul>
 * The flip in the air ({@link Dodge#FLIP}) and the stretch of Rubber-folk and Verdants are drawn here too, as they were.
 * Your own dodge draws at once from {@link DodgeClient}; everyone else's from the synced {@link Dodge#ROLLING}.
 */
public final class EvadePose {
	/** From one dodge into the next (ticks). */
	static final float BLEND_TICKS = 3.0F;
	/** A blow started this soon after a dodge was last drawn is a cancel out of it: its motion starts with no fade (ticks). */
	static final int CUT_IN_TICKS = 4;
	/** How long the game's own arm swing runs (ticks). */
	static final float SWING_TICKS = 6.0F;
	/** The body turns to its way over this long, and back over this long as it rises (ticks). */
	static final float TURN_IN = 2.0F, TURN_OUT = 6.0F;
	/** A dash further round than this is a dash backward (radians off where it faces). */
	static final float BACKWARD = 1.95F;
	/** A dash turns the body this share of the way to where it goes (a roll all of it). */
	static final float DASH_TURN = 0.8F;
	/** The walk gives way to the dodge's legs over this long, and comes back over this long (ticks). */
	static final float LIMBS_IN = 2.0F, LIMBS_OUT = 4.0F;
	/** Worn armour's thickness (pixels), kept off the ground as the body goes over. */
	static final float ARMOUR = 1.0F;
	/** The renderer draws a player this much smaller than its pixels, with the model's hips this far up (blocks). */
	static final float DRAWN = 0.9375F, HIPS = (1.501F - 12.0F / 16.0F) * DRAWN;
	/** First person: how far the view dips in a dash and a roll (blocks), and leans into a dash to the side (radians). */
	static final float VIEW_DIP_DASH = 0.14F, VIEW_DIP_ROLL = 0.35F, VIEW_TILT = 0.06F;
	/** The flip in the air: thighs, arms and back of its tuck, the knees' and elbows' fold (radians), and its tuck's way in and out. */
	static final float FLIP_LEGS = -1.33F, FLIP_ARMS = -0.25F, FLIP_CURL = 0.22F, FLIP_KNEES = 1.54F, FLIP_ELBOWS = 0.28F, FLIP_IN = 0.15F, FLIP_OUT = 0.3F;
	/** The flip turns round this share of the body's height up it. */
	static final float FLIP_CENTRE = 0.72F;
	/** The stretch of Rubber-folk and Verdants: the lean, longer, thinner, and the arms thrown up along it. */
	static final float STRETCH_LEAN = 0.95F, STRETCH_LONGER = 0.7F, STRETCH_THINNER = 0.18F, STRETCH_ARMS = -2.9F;
	/** A dash further round than this from ahead is the upright lunge (radians). */
	static final float UPRIGHT = Mth.PI / 3.0F;
	/**
	 * The upright lunge (DodgeRollPose's dash, Nov 23 to 30): the upper body's lean, the legs' spread from under it, both arms
	 * up and a little out (radians); in over this share of it and out over this; the walk's legs give way
	 * this many times as fast.
	 */
	static final float LUNGE_LEAN = 0.3F, LUNGE_STANCE = 0.45F, LUNGE_ARM_UP = -0.9F, LUNGE_ARM_OUT = 0.25F, LUNGE_IN = 0.2F, LUNGE_OUT = 0.55F,
		LUNGE_LEGS_IN = 2.5F;
	/** A leg's length (pixels). */
	static final float LEG = 12.0F;
	private static final float ELBOW = EvadeKeys.ELBOW;

	/**
	 * A dodge as drawn this frame. {@code t}: ticks into it; {@code share}: how far through (0 to 1); {@code (x, z)}: its
	 * way; {@code frame}: the keyed body ({@link EvadeKeys}); {@code body}: how much of it shows; {@code limbs}: the limbs';
	 * {@code lunge}: the upright lunge's own, or null for a keyed one.
	 */
	public record Evade(int kind, float t, float share, float x, float z, float[] frame, float body, float limbs, boolean stretch, @Nullable Lunge lunge) {
	}

	/** The upright lunge's: how far into its stance ({@code e}, 0 to 1), each leg's spread out to its side, and the body's tip to it (radians). */
	public record Lunge(float e, float sideR, float sideL, float tip) {
	}

	public static final RenderStateDataKey<Evade> KEY = RenderStateDataKey.create(() -> "jaymospowers:evade");

	/** How one player's dodges run on into each other. */
	private static final class Track {
		long start = Long.MIN_VALUE;
		int kind = -1;
		/** The body as last drawn, its turn (radians), and when. */
		final float[] shown = new float[EvadeKeys.SLOTS];
		float turn, at = Float.NEGATIVE_INFINITY;
		/** Which way this dodge goes from where the body faces (followed on, so straight behind never swaps sides), and whether it's a dash back. */
		float way = Float.NaN;
		boolean back;
		/** The body this dodge started from, if it ran on from another. */
		final float[] from = new float[EvadeKeys.SLOTS];
		float fromTurn;
		boolean carried;
		/** A blow was already under way as it started; when one was thrown out of it (NaN: none). */
		boolean busyBefore;
		float cut = Float.NaN;
		/** It cancelled a swing: its limbs and turn are all there from its first frame. */
		boolean cancelled;
		/** It's the upright lunge; it came straight out of one whose body was left to another ({@link #handedOff}), and when that last was. */
		boolean upright, straight;
		float handedAt = Float.NEGATIVE_INFINITY;
	}

	private static final Map<Integer, Track> TRACKS = new HashMap<>();

	private EvadePose() {
	}

	// ---- what's going on ---------------------------------------------------------------------------------------------

	private record Now(int kind, long start, float x, float z, int look) {
	}

	private static @Nullable Now now(Player player) {
		if (player.isPassenger() || player.isSwimming() || player.isFallFlying()) {
			return null;
		}
		Now own = player == Minecraft.getInstance().player ? own(player) : null;
		if (own == null) {
			Dodge.Rolling rolling = player.getAttached(Dodge.ROLLING);
			// (our own dodge, over here already, isn't drawn again from the server's later copy of it)
			own = rolling == null || player == Minecraft.getInstance().player && rolling.start() <= DodgeClient.ended ? null : new Now(rolling.kind(), rolling.start(), rolling.x(), rolling.z(), rolling.look());
		}
		long elapsed = own == null ? 0 : player.level().getGameTime() - own.start();
		return own == null || elapsed < 0 || elapsed >= Dodge.drawn(own.kind()) ? null : own;
	}

	private static @Nullable Now own(Player player) {
		return DodgeClient.start == Long.MIN_VALUE ? null : new Now(DodgeClient.kind, DodgeClient.start, DodgeClient.wayX, DodgeClient.wayZ, DodgeClient.look(player));
	}

	/**
	 * The dash of {@code player}'s that the Legends Core's evades are to draw ({@code CoreMotionPal}), including the local
	 * client's copy before the server's comes back; null for none, or once a blow has been thrown out of it.
	 */
	public static Dodge.@Nullable Rolling legends(Player player) {
		Now now = now(player);
		if (now == null || now.kind() != Dodge.DASH || now.look() != Dodge.LOOK_LEGENDS || Boolean.TRUE.equals(player.getAttached(Dodge.STRETCHY))) {
			return null;
		}
		Track track = TRACKS.get(player.getId());
		return track != null && track.start == now.start() && !Float.isNaN(track.cut) ? null : new Dodge.Rolling(now.start(), now.x(), now.z(), now.kind(), now.look());
	}

	/**
	 * Whether {@code player}'s dodge {@code now} isn't ours to draw ({@link Dodge#look}): the fight draws its own forward dash, and the
	 * Legends Core's evade is played where PAL draws it (not your own body seen from your eyes, which stays ours).
	 */
	private static boolean handedOff(Player player, Now now) {
		if (now.kind() != Dodge.DASH) {
			return false;
		}
		return now.look() == Dodge.LOOK_CLASH || now.look() == Dodge.LOOK_LEGENDS && com.jaymospowers.client.freerun.CoreMotionClient.drawsDodge(player);
	}

	/** Whether a dodge has this player's body now, no blow thrown out of it: a swing still being drawn lets go. */
	public static boolean holdsBody(Player player) {
		Now now = now(player);
		if (now == null || now.kind() == Dodge.FLIP || now.kind() == Dodge.DASH && now.look() == Dodge.LOOK_CLASH) {
			// (the fight's forward dash is its own clip's: it isn't held back under ours)
			return false;
		}
		Track track = TRACKS.get(player.getId());
		return track == null || track.start != now.start() || Float.isNaN(track.cut);
	}

	/**
	 * Whether a blow's motion starting on {@code player} now is a cancel out of a dodge: one is being drawn, or was a moment
	 * ago ({@link #CUT_IN_TICKS}). Its motion then starts at full, not faded in from the last pose ({@code CombatAnimMixin}).
	 */
	public static boolean cutIn(Player player) {
		long time = player.level().getGameTime();
		long end = Long.MIN_VALUE;
		if (player == Minecraft.getInstance().player && DodgeClient.start != Long.MIN_VALUE) {
			end = DodgeClient.start + Dodge.drawn(DodgeClient.kind);
		}
		Dodge.Rolling rolling = player.getAttached(Dodge.ROLLING);
		if (rolling != null) {
			end = Math.max(end, rolling.start() + Dodge.drawn(rolling.kind()));
		}
		return end != Long.MIN_VALUE && time <= end + CUT_IN_TICKS;
	}

	/** A blow of some kind is being drawn on {@code player}. */
	private static boolean striking(Player player, AvatarRenderState state, boolean armSwing) {
		if (armSwing && state.swingAnimation > 0.0F || CombatAnimCompat.attack(player) != null || player.getAttached(ZFighterCombo.MOVE) != null) {
			return true;
		}
		String clash = player instanceof AbstractClientPlayer client ? FightingClient.motion(client) : null;
		return clash != null && !clash.equals("run") && !clash.equals("jump") && !clash.equals("fall");
	}

	/** From the avatar renderer's extractRenderState. */
	public static void extract(Entity entity, AvatarRenderState state, float partialTicks) {
		state.setData(KEY, null);
		Now now = entity instanceof Player player ? now(player) : null;
		if (now == null) {
			if (TRACKS.size() > 256) {
				TRACKS.clear();
			}
			return;
		}
		Player player = (Player)entity;
		float time = player.level().getGameTime() + partialTicks;
		float t = time - now.start();
		float length = Dodge.drawn(now.kind());
		if (t >= length) {
			return;
		}
		boolean stretch = now.kind() != Dodge.FLIP && Boolean.TRUE.equals(player.getAttached(Dodge.STRETCHY));
		float[] frame = new float[EvadeKeys.SLOTS];
		if (now.kind() == Dodge.FLIP || stretch) {
			state.setData(KEY, new Evade(now.kind(), t, t / length, now.x(), now.z(), frame, 1.0F, 1.0F, stretch, null));
			return;
		}
		Track track = TRACKS.computeIfAbsent(player.getId(), id -> new Track());
		boolean striking = striking(player, state, true);
		if (track.start != now.start() || track.kind != now.kind()) {
			// a new dodge: from however the last one still had the body, if it did
			track.carried = time - track.at < 2.0F;
			System.arraycopy(track.shown, 0, track.from, 0, EvadeKeys.SLOTS);
			track.from[EvadeKeys.SPIN] -= Math.round(track.from[EvadeKeys.SPIN] / Mth.TWO_PI) * Mth.TWO_PI;
			track.fromTurn = track.turn;
			// (the server's copy of our own dodge starts a tick or so later than ours: not a new one)
			boolean same = track.kind == now.kind() && Math.abs(track.start - now.start()) <= 3;
			track.start = now.start();
			track.kind = now.kind();
			if (!same) {
				track.way = Float.NaN;
				track.busyBefore = striking;
				track.cancelled = striking;
				track.cut = Float.NaN;
				// (straight out of a dash another drew, as a held one goes on into the roll: no easing in from the stand)
				track.straight = time - track.handedAt < 2.0F;
			}
		}
		boolean handed = handedOff(player, now);
		if (handed && now.look() == Dodge.LOOK_CLASH) {
			// the fight's forward dash: its clip has the body (and a blow out of it is its own to cut to)
			track.handedAt = time;
			track.at = Float.NEGATIVE_INFINITY;
			return;
		}
		com.jaymospowers.combat.HeavyHold.Hold heavy = player.getAttached(com.jaymospowers.combat.HeavyHold.HOLD);
		if (heavy != null && heavy.released() >= now.start()) {
			// a heavy carried through the dodge is let go: it's a blow thrown out of it, though its swing began before
			track.busyBefore = false;
		}
		if (track.cancelled && t < SWING_TICKS) {
			// (the game's own arm swing the dodge cancelled runs out under it: not a blow thrown out of it)
			striking = striking(player, state, false);
		}
		if (track.busyBefore && !striking) {
			track.busyBefore = false;
		} else if (!track.busyBefore && striking && Float.isNaN(track.cut) && t > 0.5F) {
			track.cut = time;
		}
		if (handed) {
			// the Legends Core's evade has the body; a blow thrown out of it stops it ({@code legends})
			track.handedAt = time;
			track.at = Float.NEGATIVE_INFINITY;
			return;
		}
		// which way it goes from where the body faces: 0 ahead, + to the right
		float yaw = state.bodyRot * Mth.DEG_TO_RAD;
		float ahead = -now.x() * Mth.sin(yaw) + now.z() * Mth.cos(yaw), right = -now.x() * Mth.cos(yaw) - now.z() * Mth.sin(yaw);
		float way = (float)Mth.atan2(right, ahead);
		boolean roll = now.kind() == Dodge.ROLL;
		if (Float.isNaN(track.way)) {
			track.back = !roll && Math.abs(way) > BACKWARD;
			track.upright = !roll && Math.abs(way) > UPRIGHT;
		} else {
			way = track.way + wrap(way - track.way);
		}
		track.way = way;
		boolean back = track.back && !roll;
		boolean upright = track.upright && !roll;
		float turn;
		if (roll) {
			turn = way;
		} else if (upright) {
			// the lunge goes the way it goes, the body facing on as it was
			turn = 0.0F;
		} else if (back) {
			turn = (way - Math.signum(way) * Mth.PI) * DASH_TURN;
		} else {
			turn = way * DASH_TURN;
		}
		// (out of another dodge, or a hard cancel out of a swing: no easing in)
		boolean straightIn = track.carried || track.cancelled || track.straight;
		turn *= smooth(Math.min(1.0F, Math.min(straightIn ? 1.0F : t / TURN_IN, (length - t) / TURN_OUT)));
		Lunge lunge = null;
		if (upright) {
			lunge = lunge(Mth.cos(way), Mth.sin(way), lunge(t / length), frame);
		} else {
			EvadeKeys.at(roll ? EvadeKeys.ROLL : back ? EvadeKeys.BACK : EvadeKeys.DASH, t, frame);
		}
		if (track.carried && t < BLEND_TICKS) {
			float k = smooth(t / BLEND_TICKS);
			for (int i = EvadeKeys.SPIN; i < EvadeKeys.SLOTS; i++) {
				frame[i] = Mth.lerp(k, track.from[i], frame[i]);
			}
			turn = track.fromTurn + wrap(turn - track.fromTurn) * k;
		}
		// a blow thrown out of it takes the body back at once: a hard cut, not a fade
		float body = Float.isNaN(track.cut) ? 1.0F : 0.0F;
		float limbs = body * (lunge != null ? Math.min(1.0F, lunge.e() * LUNGE_LEGS_IN)
			: smooth(Mth.clamp(Math.min(straightIn ? 1.0F : t / LIMBS_IN, (length - t) / LIMBS_OUT), 0.0F, 1.0F)));
		System.arraycopy(frame, 0, track.shown, 0, EvadeKeys.SLOTS);
		track.turn = turn;
		track.at = time;
		if (body <= 0.001F) {
			return;
		}
		// the body is the low one for a roll (so it goes under a gap); it's drawn standing, not laid flat as a crawl is
		if (roll) {
			state.pose = Pose.STANDING;
			state.isVisuallySwimming = false;
			state.swimAmount = 0.0F;
		}
		state.isCrouching = false;
		if (track.cancelled) {
			// the swing it cancelled isn't drawn under it (the dash's limbs take the arms; this is the game's own arm swing)
			state.swingAnimation = 0.0F;
		}
		if (!ownFirstPerson(state)) {
			float degrees = turn * body * Mth.RAD_TO_DEG;
			state.bodyRot += degrees;
			// the eyes stay on what they were on, as far as a neck turns; in a roll they go with it
			state.yRot = roll ? state.yRot * (1.0F - limbs) : Mth.clamp(Mth.wrapDegrees(state.yRot - degrees), -75.0F, 75.0F);
		}
		state.setData(KEY, new Evade(now.kind(), t, t / length, now.x(), now.z(), frame, body, limbs, false, lunge));
	}

	/** How far into its stance the upright lunge is {@code share} of the way through (0 to 1): in fast, out slower. */
	private static float lunge(float share) {
		return smooth(Math.min(1.0F, Math.min(share / LUNGE_IN, (1.0F - share) / LUNGE_OUT)));
	}

	/**
	 * The upright lunge at {@code e} of its fullest, going {@code forward}, {@code right} in the body's frame (a unit
	 * vector), set into {@code frame}'s slots (so the next dodge runs on from it) and its own sideways parts returned.
	 * The leg on the side it goes leads (the right one straight ahead or behind), out along the way, the other back
	 * against it, both {@link #LUNGE_STANCE} from under the body; a leg whose foot goes ahead bends at the knee by its own
	 * forward swing (the shin stays upright) and swings further, enough to reach the ground as low as a straight leg does:
	 * {@code 6 cos a + 6 = 12 cos s}. The upper body leans into the way about the hips, the head turned back against it
	 * so it stays level, eyes on what was dodged.
	 */
	static Lunge lunge(float forward, float right, float e, float[] frame) {
		float s = LUNGE_STANCE * e;
		float bent = (float)Math.acos(Math.max(-1.0F, 2.0F * Mth.cos(s) - 1.0F));
		float lead = right >= -0.01F ? 1.0F : -1.0F;
		float[] side = new float[2];
		for (int leg = 0; leg < 2; leg++) {
			float sign = leg == 0 ? lead : -lead;
			float f = forward * sign, r = right * sign;
			float ahead = Math.max(0.0F, f);
			float a = s + (bent - s) * ahead;
			frame[leg == 0 ? EvadeKeys.THIGH_R : EvadeKeys.THIGH_L] = -a * f;
			frame[leg == 0 ? EvadeKeys.KNEE_R : EvadeKeys.KNEE_L] = a * ahead;
			side[leg] = a * r;
		}
		float pitch = LUNGE_LEAN * forward * e;
		frame[EvadeKeys.SPIN] = 0.0F;
		frame[EvadeKeys.HOP] = 0.0F;
		frame[EvadeKeys.LEAN] = pitch;
		frame[EvadeKeys.HEAD] = -pitch;
		frame[EvadeKeys.ARM_R] = LUNGE_ARM_UP * e;
		frame[EvadeKeys.ARM_L] = LUNGE_ARM_UP * e;
		frame[EvadeKeys.OUT] = LUNGE_ARM_OUT * e;
		frame[EvadeKeys.ELBOW_R] = 0.0F;
		frame[EvadeKeys.ELBOW_L] = 0.0F;
		return new Lunge(e, side[0], side[1], LUNGE_LEAN * right * e);
	}

	private static float smooth(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	private static float wrap(float angle) {
		return angle - Math.round(angle / Mth.TWO_PI) * Mth.TWO_PI;
	}

	/** Whether a dodge has the whole body: other poses and Fresh Animations stand aside ({@code PoseTakeover}). */
	public static boolean takesOver(AvatarRenderState state) {
		Evade evade = state.getData(KEY);
		return evade != null && evade.body() > 0.5F;
	}

	/** How much of the weighty walk ({@code BodyWeight}) is kept under {@code evade} (0 to 1). */
	public static float weightKept(Evade evade) {
		return evade.stretch() ? 1.0F - Mth.sin(Mth.PI * evade.share()) : evade.kind() == Dodge.FLIP ? 1.0F - flipTuck(evade.share()) : 1.0F - evade.limbs();
	}

	private static float flipTuck(float share) {
		return Mth.clamp(Math.min(share / FLIP_IN, (1.0F - share) / FLIP_OUT), 0.0F, 1.0F);
	}

	// ---- the whole body ----------------------------------------------------------------------------------------------

	/** From setupRotations, after the body has been turned to face its way ({@code bodyRot}, degrees). */
	public static void rotate(AvatarRenderState state, PoseStack poseStack, float bodyRot, float entityScale) {
		Evade evade = state.getData(KEY);
		if (evade == null || CombatAnimCompat.firstPersonPass(state) || ownFirstPerson(state)) {
			return;
		}
		if (evade.stretch() || evade.kind() == Dodge.FLIP) {
			float yaw = bodyRot * Mth.DEG_TO_RAD;
			float forward = -evade.x() * Mth.sin(yaw) + evade.z() * Mth.cos(yaw), right = -evade.x() * Mth.cos(yaw) - evade.z() * Mth.sin(yaw);
			float length = Mth.sqrt(forward * forward + right * right);
			if (length < 1.0E-4F) {
				return;
			}
			if (evade.stretch()) {
				// no tumble: out from the feet the way of the dodge, long and thin, and back
				float out = Mth.sin(Mth.PI * evade.share());
				poseStack.rotateAround(new Quaternionf().rotateAxis(STRETCH_LEAN * out, -forward / length, 0.0F, -right / length), 0.0F, 0.0F, 0.0F);
				poseStack.scale(1.0F - STRETCH_THINNER * out, 1.0F + STRETCH_LONGER * out, 1.0F - STRETCH_THINNER * out);
				return;
			}
			float middle = state.boundingBoxHeight / Math.max(entityScale, 0.01F) * FLIP_CENTRE;
			poseStack.rotateAround(new Quaternionf().rotateAxis(smooth(evade.share()) * Mth.TWO_PI, -forward / length, 0.0F, -right / length), 0.0F, middle, 0.0F);
			return;
		}
		float[] f = evade.frame();
		float spin = f[EvadeKeys.SPIN] * evade.body();
		float over = 0.5F - 0.5F * Mth.cos(spin);
		// (the lunge stands on its feet: the hips come down as far as its spread legs do)
		float lift = evade.lunge() != null ? -LEG * (1.0F - Mth.cos(LUNGE_STANCE * evade.lunge().e()))
			: EvadeKeys.lowest(f, evade.body(), evade.limbs()) - 24.0F + Math.max(0.0F, f[EvadeKeys.HOP]) * evade.body() + ARMOUR * over;
		poseStack.translate(0.0F, lift / 16.0F * DRAWN, 0.0F);
		// the top tips toward where the body faces, about the hips
		poseStack.rotateAround(new Quaternionf().rotateAxis(spin, -1.0F, 0.0F, 0.0F), 0.0F, HIPS, 0.0F);
	}

	// ---- the limbs ---------------------------------------------------------------------------------------------------

	/** After the model animates. */
	public static void applyModel(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		Evade evade = living.getData(KEY);
		if (evade == null) {
			return;
		}
		if (evade.stretch()) {
			float out = Mth.sin(Mth.PI * evade.share());
			set(h.rightArm, STRETCH_ARMS, 0.1F, out);
			set(h.leftArm, STRETCH_ARMS, -0.1F, out);
			set(h.rightLeg, 0.0F, 0.02F, out);
			set(h.leftLeg, 0.0F, -0.02F, out);
			return;
		}
		if (evade.kind() == Dodge.FLIP) {
			// knees up, the back barely rounded, the arms left nearly as they are so the weapon stays out
			float w = flipTuck(evade.share());
			set(h.rightLeg, FLIP_LEGS, 0.05F, w);
			set(h.leftLeg, FLIP_LEGS, -0.05F, w);
			h.rightArm.xRot += FLIP_ARMS * w;
			h.leftArm.xRot += FLIP_ARMS * w;
			PoseBlend.bend(h, FLIP_CURL * w, 0.0F, 0.0F, 0.0F, 0.0F);
			return;
		}
		float[] f = evade.frame();
		float limbs = evade.limbs();
		Lunge lunge = evade.lunge();
		if (lunge != null) {
			set(h.rightLeg, f[EvadeKeys.THIGH_R], lunge.sideR(), limbs);
			set(h.leftLeg, f[EvadeKeys.THIGH_L], lunge.sideL(), limbs);
			hips(h.rightLeg, limbs);
			hips(h.leftLeg, limbs);
			// (the arms' slots are already its share of the guard: they go from where they hang)
			set(h.rightArm, f[EvadeKeys.ARM_R], f[EvadeKeys.OUT], limbs);
			set(h.leftArm, f[EvadeKeys.ARM_L], -f[EvadeKeys.OUT], limbs);
			h.head.xRot += f[EvadeKeys.HEAD] * evade.body();
			h.head.zRot -= lunge.tip() * evade.body();
			h.body.xRot = Mth.lerp(limbs, h.body.xRot, 0.0F);
			h.body.yRot = Mth.lerp(limbs, h.body.yRot, 0.0F);
			PoseBlend.bend(h, f[EvadeKeys.LEAN] * evade.body(), 0.0F, lunge.tip() * evade.body(), 0.0F, 0.0F);
			return;
		}
		leg(h.rightLeg, f[EvadeKeys.THIGH_R], 1.0F, limbs);
		leg(h.leftLeg, f[EvadeKeys.THIGH_L], -1.0F, limbs);
		set(h.rightArm, f[EvadeKeys.ARM_R], f[EvadeKeys.OUT], limbs);
		set(h.leftArm, f[EvadeKeys.ARM_L], -f[EvadeKeys.OUT], limbs);
		// (a dash keeps some of the look up or down; a roll's chin is its own)
		float look = evade.kind() == Dodge.ROLL ? 0.0F : h.head.xRot * 0.5F;
		h.head.xRot = Mth.lerp(limbs, h.head.xRot, look + f[EvadeKeys.HEAD]);
		h.body.xRot = Mth.lerp(limbs, h.body.xRot, 0.0F);
		h.body.yRot = Mth.lerp(limbs, h.body.yRot, 0.0F);
		PoseBlend.bend(h, f[EvadeKeys.LEAN] * evade.body(), 0.0F, 0.0F, 0.0F, 0.0F);
	}

	private static void leg(ModelPart leg, float thigh, float side, float limbs) {
		set(leg, thigh, side * EvadeKeys.SPLAY * Mth.clamp(-thigh, 0.0F, 1.0F), limbs);
		hips(leg, limbs);
	}

	/** A leg back on the hips, whatever a walk or a crouch did with it. */
	private static void hips(ModelPart leg, float limbs) {
		leg.y = Mth.lerp(limbs, leg.y, 12.0F);
		leg.z = Mth.lerp(limbs, leg.z, 0.0F);
	}

	/** Last thing before the model is drawn: the knees and the elbows. */
	public static void bendLimbs(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		Evade evade = living.getData(KEY);
		if (evade == null || evade.stretch()) {
			return;
		}
		if (evade.kind() == Dodge.FLIP) {
			float w = flipTuck(evade.share());
			KneeBend.bend(h.rightLeg, FLIP_KNEES * w);
			KneeBend.bend(h.leftLeg, FLIP_KNEES * w);
			KneeBend.bend(h.rightArm, -FLIP_ELBOWS * w, ELBOW, false);
			KneeBend.bend(h.leftArm, -FLIP_ELBOWS * w, ELBOW, false);
			return;
		}
		float[] f = evade.frame();
		float limbs = evade.limbs();
		KneeBend.bend(h.rightLeg, Math.max(0.0F, f[EvadeKeys.KNEE_R]) * limbs);
		KneeBend.bend(h.leftLeg, Math.max(0.0F, f[EvadeKeys.KNEE_L]) * limbs);
		// (KneeBend's + swings the lower half back: a forearm comes forward on a -)
		KneeBend.bend(h.rightArm, -f[EvadeKeys.ELBOW_R] * limbs, ELBOW, false);
		KneeBend.bend(h.leftArm, -f[EvadeKeys.ELBOW_L] * limbs, ELBOW, false);
	}

	private static void set(ModelPart part, float x, float z, float amount) {
		part.xRot = Mth.lerp(amount, part.xRot, x);
		part.yRot = Mth.lerp(amount, part.yRot, 0.0F);
		part.zRot = Mth.lerp(amount, part.zRot, z);
	}

	// ---- first person ------------------------------------------------------------------------------------------------

	/** Our own body drawn round the camera in first person: it stays upright (the view doesn't tumble with it). */
	private static boolean ownFirstPerson(AvatarRenderState state) {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.player != null && state.id == minecraft.player.getId() && FirstPersonCompat.bodyShown();
	}

	/** First person, with the hurt bob (ScreenShakeMixin): the view dips and leans with a dash, and goes over with a roll or a flip. */
	public static void applyCamera(PoseStack poseStack, float partialTicks) {
		Minecraft minecraft = Minecraft.getInstance();
		Player player = minecraft.player;
		Now now = player == null || !minecraft.options.getCameraType().isFirstPerson() ? null : now(player);
		if (now == null || Boolean.TRUE.equals(player.getAttached(Dodge.STRETCHY)) && now.kind() != Dodge.FLIP) {
			return;
		}
		if (now.kind() == Dodge.ROLL && (DodgeClient.cloud && now.start() == DodgeClient.start || com.jaymospowers.compat.KingdomsCompat.batCloud(player))) {
			// a cloud of bats (Kingdoms' BatCloud) doesn't go head over heels: the view glides along level
			return;
		}
		float yaw = player.getViewYRot(partialTicks) * Mth.DEG_TO_RAD;
		float forward = -now.x() * Mth.sin(yaw) + now.z() * Mth.cos(yaw), right = -now.x() * Mth.cos(yaw) - now.z() * Mth.sin(yaw);
		float length = Mth.sqrt(forward * forward + right * right);
		float t = player.level().getGameTime() + partialTicks - now.start();
		if (length < 1.0E-4F) {
			return;
		}
		if (now.kind() == Dodge.DASH) {
			float e = smooth(Math.min(1.0F, Math.min(t / 2.0F, (Dodge.drawn(Dodge.DASH) - t) / 7.0F)));
			poseStack.translate(0.0F, VIEW_DIP_DASH * e, 0.0F);
			poseStack.rotate(new Quaternionf().rotateZ(VIEW_TILT * right / length * e));
			return;
		}
		float over = Mth.clamp(t / (now.kind() == Dodge.FLIP ? Dodge.FLIP_TICKS : Dodge.ROLL_TICKS), 0.0F, 1.0F);
		if (now.kind() == Dodge.ROLL) {
			poseStack.translate(0.0F, VIEW_DIP_ROLL * Mth.sin(Mth.PI * over), 0.0F);
		}
		// (the view turns the opposite way to the body: the world swings round the other way)
		poseStack.rotate(new Quaternionf().rotateAxis(-smooth(over) * Mth.TWO_PI, -forward / length, 0.0F, -right / length));
	}
}
