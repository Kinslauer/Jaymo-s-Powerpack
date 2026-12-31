package com.jaymospowers.client.power.web;

import com.jaymospowers.power.web.WebAnchors;
import com.jaymospowers.power.web.WebBends;
import com.jaymospowers.power.web.WebGroundClear;
import com.jaymospowers.power.web.WebNet;
import com.jaymospowers.power.web.WebPower;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The local player's web movement: swinging on up to two webs at once (one from each hand, each on its own key and
 * rope, as a rope constraint on top of vanilla physics), keeping momentum after a release, and being reeled in
 * (Zip / Yank-to). Runs at the end of each client tick, after vanilla has moved the player, and sets the velocity
 * they'll move with next tick. Player motion is client-authoritative, so this is the real movement; the server only
 * checks the anchors and waives fall damage and the flying kick.
 */
public final class WebSwing {
	// ===== swing feel: the knobs to tweak after playtesting =========================================================
	/** The rope starts at this fraction of the distance to the anchor: 1 = no tug when it sticks (Jump reels you in). */
	static final double ATTACH_SLACK = 1.0;
	/** Shortest the rope can be reeled to. */
	public static final double ROPE_MIN = 3.0;
	/** A web pulled round a corner close by leaves at least this much line to swing on. */
	private static final double FREE_MIN = 0.5;
	/**
	 * (0.12.3) The rope is a true rope, not a spring: slack, it does nothing at all; pulled to its length (taut,
	 * |body - anchor| >= rope) the body is put back on the sphere of that length round the anchor, and only the speed
	 * outward along the line is taken away, so every bit of the speed round the arc is kept. {@code ROPE_PASSES} passes a
	 * tick, so two webs settle against each other; the body is moved back at most {@code ROPE_MAX_CATCH} blocks a tick
	 * (an anchor on something running away, or a rope reeled in hard, catches up smoothly instead of teleporting you).
	 */
	public static final int ROPE_PASSES = 2;
	public static final double ROPE_MAX_CATCH = 1.5;
	/** Extra gravity while swinging (vanilla is 0.08/tick): heavier, snappier arcs that build speed at the bottom. */
	public static final double SWING_GRAVITY = 0.025;
	/**
	 * Velocity kept per tick while on the web, after vanilla's 0.91 horizontal / 0.98 vertical air drag is undone (1 is
	 * break-even: gravity alone, as the rope wants; the taut swing loses its little through {@code PENDULUM_DRAG}).
	 */
	static final double SWING_DRAG = 1.0;
	/** Holding forward on the downswing pumps this much extra speed along the swing, per tick. */
	public static final double PUMP = 0.015;
	/** Holding Jump on a web also thrusts you along the swing this much per tick (on top of reeling in): it rockets
	 * you round the arc, and a release flings you out of it with the extra speed. */
	static final double JUMP_THRUST = 0.035;
	/**
	 * Let go of Jump on a web (held at least {@code JUMP_OFF_MIN_HOLD} ticks) and you let go of the webs and spring up:
	 * {@code JUMP_OFF_BASE} plus {@code JUMP_OFF_PER_SPEED} per block/tick you were moving, up to {@code JUMP_OFF_MAX}.
	 * The faster the swing, the higher you go. (Holding Jump on a web also keeps you from taking fall damage; the
	 * server checks that.) Held web keys must be pressed again after, and no web for {@code JUMP_OFF_LOCKOUT} ticks.
	 */
	static final double JUMP_OFF_BASE = 0.2, JUMP_OFF_PER_SPEED = 0.45, JUMP_OFF_MAX = 1.4;
	static final int JUMP_OFF_MIN_HOLD = 3, JUMP_OFF_LOCKOUT = 8;
	/**
	 * Every web that sticks gives you one tug: press Jump in midair once it's stuck and you haul hard on the line, a
	 * jump up ({@code TUG_LIFT}) and in toward where it's stuck ({@code TUG_PULL}), like a long pull hand over hand
	 * for height. Stringing web after web, that's a jump each time. Holding Jump on afterwards reels in as before.
	 */
	static final double TUG_LIFT = 0.6, TUG_PULL = 0.3;
	/**
	 * Precise hanging: in midair, slow (under {@code STILL_SPEED}), with no movement keys held, Jump and Sneak raise and
	 * lower you gently ({@code HANG_REEL} blocks a tick) instead of reeling, and the sway settles ({@code HANG_DAMP}
	 * of the sideways speed kept a tick), so you can hang exactly where you want.
	 */
	static final double STILL_SPEED = 0.3, HANG_REEL = 0.07, HANG_DAMP = 0.8;
	/** Jump reels in, sneak lets out (blocks per tick), every web that's out. */
	public static final double REEL_IN = 0.45;
	public static final double LET_OUT = 0.35;
	/** Speed cap while swinging or flying from a swing (blocks/tick; sprinting is ~0.28). */
	public static final double MAX_SPEED = 2.6;
	/**
	 * Momentum has to be built: a swing chain starts capped at {@code SWING_START_SPEED}, and the cap only climbs
	 * ({@code SWING_RAMP} a tick) while you're on a web actually moving at {@code RAMP_AT} of it or more, so it takes
	 * about half a minute of good, unbroken swinging to reach {@code MAX_SPEED}. A clean release (quality over
	 * {@code RELEASE_GAIN_QUALITY}) adds up to {@code RELEASE_GAIN}. It holds through releases and new webs in the air,
	 * and starts over once you're on the ground off the web.
	 */
	static final double SWING_START_SPEED = 0.55;
	static final double SWING_RAMP = 0.003;
	static final double RAMP_AT = 0.85;
	static final double RELEASE_GAIN = 0.08, RELEASE_GAIN_QUALITY = 0.6;
	/** Release timing: letting go while travelling this many degrees above level is perfect; the window either side. */
	static final double RELEASE_SWEET_ANGLE = 35.0;
	static final double RELEASE_WINDOW = 35.0;
	/** The boost a perfect release gives (scaled down linearly to 0 at the window's edges). */
	static final double RELEASE_FORWARD = 0.35;
	static final double RELEASE_UP = 0.5;
	/** Horizontal velocity kept per tick in the air after a release, until you land (vanilla air is 0.91). */
	static final double FLIGHT_DRAG = 0.985;
	/**
	 * Pendulum: while a rope is taut the swing keeps its energy (speed² / 2 + gravity × height), so it speeds up
	 * through the bottom of the arc and slows to a stall at the top, as a real pendulum does. {@code PENDULUM_DRAG}
	 * is the share of the moving energy kept each tick; Jump and the pump add to it.
	 */
	public static final double PENDULUM_DRAG = 0.996;
	/** A rope counts as taut within this much of its length. */
	public static final double TAUT_SLACK = 0.15;
	/** Holding a swing key in the air with nothing to stick to retries every this many ticks. */
	static final int RETRY_TICKS = 3;
	// ===== slingshot (two webs out: hold Sneak to brace, hold Jump to draw back, let Jump go to fire) ================
	/** Ticks of Jump to a full draw (you stay where you braced: the draw grinds into what's under and behind you instead). */
	public static final int SLING_DRAW_TICKS = 30;
	/** Living Armor drawing this long (5 s) breaks what it's ground into and fires you off as if you'd let go. */
	static final int SLING_ARMOR_BREAK_TICKS = 100;
	/** Launch speed at no draw and at a full draw (blocks/tick; the swing cap is lifted for the flight). */
	public static final double SLING_MIN_SPEED = 0.9;
	public static final double SLING_MAX_SPEED = 3.4;
	/** How much the launch follows where you look, versus straight between the webs (0 = all webs). */
	static final double SLING_AIM = 0.8;
	/** After a launch, no web can be shot for this long (and held web keys must be pressed again), so a held key can't
	 * snag a web the instant you fire and kill the launch. */
	static final int SLING_LOCKOUT = 12;
	/** The least draw that fires (a tap of Jump just reels in). */
	static final float SLING_MIN_DRAW = 0.12F;
	/** (0.11.34) How far past taut (blocks) both lines are drawn at a full draw: they tighten slowly as it builds. */
	static final double SLING_STRETCH = 0.6;
	// ===== web wings (hold Jump in mid-air) =========================================================================
	/** Ticks Jump must be held in mid-air (while falling) before the wings spread. */
	static final int WINGS_HOLD_TICKS = 6;
	/** The wings only open once you've fallen more than this far from your highest point. Each time they fold, Jump
	 * must be let go and you must fall this far again before they open again (there's no cooldown). */
	static final double WINGS_MIN_DROP = 2.0;
	/**
	 * The wings fly like an elytra (vanilla's own glide): pitch down to dive and gain speed, pull up to trade it for
	 * height, level out to glide. {@code WINGS_GRAVITY} is the pull they work against; {@code WINGS_MAX_SPEED} caps it.
	 */
	static final double WINGS_GRAVITY = 0.08;
	static final double WINGS_MAX_SPEED = 2.0;
	/**
	 * Airbrake: hold S (or Sneak) while gliding to flare the wings. The glide stops carrying you: forward speed is kept
	 * per tick ({@code BRAKE_DRAG}, so it bleeds off over a few seconds), and the fall eases toward {@code BRAKE_SINK}
	 * (blocks/tick) at {@code BRAKE_CATCH} a tick, like a parachute catching.
	 */
	static final double BRAKE_DRAG = 0.94;
	static final double BRAKE_SINK = 0.2;
	static final double BRAKE_CATCH = 0.3;
	/**
	 * Flaring at speed throws you up, like a bird landing: the speed the brake takes off each tick comes back as lift,
	 * {@code BRAKE_LIFT} of it. The flare eases in over {@code BRAKE_EASE_IN} ticks (the drag and the lift both build), so
	 * the climb starts gently, swells, and dies away as the speed runs out; the climb is held under {@code BRAKE_MAX_RISE}.
	 */
	static final double BRAKE_LIFT = 1.4, BRAKE_MAX_RISE = 0.9;
	static final int BRAKE_EASE_IN = 12;
	/**
	 * Braked to a stop (forward speed under {@code DIVE_AT}), still holding S: the wings stay out but stop flying, and you
	 * drop head-first into a freedive, like Wind's, gaining speed down to {@code DIVE_MAX_SPEED}. Let go of S to pull out
	 * into the glide again (pitch up and the dive's speed turns forward, as an elytra's does).
	 */
	static final double DIVE_AT = 0.06;
	static final double DIVE_MAX_SPEED = 2.5;
	// ===== zip / yank-to ===========================================================================================
	/** How quickly the reel-in steers your velocity onto the line (0..1 per tick). */
	static final double ZIP_STEER = 0.55;
	/**
	 * A block zip lets go this far short of the anchor and keeps its speed, with a kick upward, so it flings you up and
	 * over (gaining height) instead of stopping dead. Hold Sneak to ride it all the way in and perch as before.
	 */
	static final double ZIP_RELEASE_DISTANCE = 4.0;
	static final double ZIP_RELEASE_LIFT = 0.55;
	/**
	 * A tap of Zip, or letting go of it on the way in, is one strong tug: you're thrown toward where the line is stuck, at
	 * {@code ZIP_TUG_BASE} plus {@code ZIP_TUG_PER_BLOCK} for each block away up to {@code ZIP_TUG_MAX} (blocks/tick), and
	 * the line lets go. Speed you already had that way adds {@code ZIP_TUG_CARRY} of itself, up to {@code ZIP_TUG_TOP} in all;
	 * {@code ZIP_TUG_SIDE} of your sideways speed stays. It arcs: aimed up by what gravity takes off on the way, at most
	 * {@code ZIP_TUG_LIFT}; off the ground it lifts at least {@code ZIP_TUG_HOP}. Aimed at a ledge it goes for this far over
	 * the spot ({@code ZIP_TUG_OVER} blocks), to land on it.
	 */
	static final double ZIP_TUG_BASE = 1.0, ZIP_TUG_PER_BLOCK = 0.04, ZIP_TUG_MAX = 2.2, ZIP_TUG_CARRY = 0.35, ZIP_TUG_TOP = 3.0;
	static final double ZIP_TUG_SIDE = 0.3, ZIP_TUG_LIFT = 0.95, ZIP_TUG_HOP = 0.42, ZIP_TUG_OVER = 1.5;
	/** The line has to reach its spot before it can be tugged, but a tap never waits longer than this (ticks). */
	static final int ZIP_TUG_WAIT = 5;
	/** At the end of a zip onto a wall: forward push onto the ledge. */
	static final double PERCH_FORWARD = 0.22;
	// ===============================================================================================================

	/** The rope length is sent to the server (for everyone else to draw) when it's changed by this much (blocks). */
	private static final double ROPE_SYNC_CHANGE = 0.3;
	/** Vanilla's air drag, which the swing and flight undo before applying their own. */
	public static final double VANILLA_AIR_DRAG = 0.91;
	public static final double VANILLA_AIR_DRAG_Y = 0.98;
	/** The rope pulls on the body at about hand height. */
	public static final double ROPE_HEIGHT = 1.2;

	/** One hand's swing web ({@link WebNet#MAIN} or {@link WebNet#OFF}). */
	static final class Strand {
		final int hand;
		boolean attached;
		Vec3 anchor = Vec3.ZERO;
		double rope;
		int swingTicks;
		boolean keyHeld;
		int retryIn;
		/** Ticks until the web reaches its anchor (it shoots out at WebGrowth's speeds); no pull till then. */
		int travel;
		/** The creature, player or corpse the web is stuck to (its anchor follows it), or -1 for a block. */
		int entityId = -1;
		/** The rope length the server last heard (for everyone else's drawing of it). */
		double sentRope;
		/** The corners it's bent round: you swing from the last one, on what's left of {@link #rope}. */
		final WebBends bends = new WebBends();

		Strand(int hand) {
			this.hand = hand;
		}

		/** What you're swinging from: the last corner the web is bent round, or its anchor. */
		Vec3 hold() {
			return bends.hold(anchor);
		}

		/** The line left between {@link #hold} and you. */
		double free() {
			return Math.max(FREE_MIN, rope - bends.used());
		}

		/** The shortest the whole line may be reeled in to now. */
		double least() {
			return Math.min(rope, bends.used() + ROPE_MIN);
		}
	}

	final Strand[] strands = {new Strand(WebNet.MAIN), new Strand(WebNet.OFF)};
	/** The swing's energy per unit mass (see {@link #PENDULUM_DRAG}); NaN until the swing has measured it. */
	private double swingEnergy = Double.NaN;
	/** Whether a rope was taut last tick (see {@link #ROPE_PASSES}). */
	private boolean wasTaut;
	// after a release
	boolean flying;
	/** Speed cap for the current free flight (a slingshot launch may exceed the swing cap). */
	private double flightCap = SWING_START_SPEED;
	/** The swing chain's current speed cap (see {@link #SWING_START_SPEED}). */
	private double momentum = SWING_START_SPEED;
	// slingshot
	boolean slinging;
	float slingDraw;
	/** Where this draw's orange peak starts on the jump bar (as the charge jump's: steady with the Charge Jump perk, random without). */
	private float slingPeak;
	private Vec3 braced = Vec3.ZERO;
	private boolean slingJumpHeld;
	/** Ticks Jump has been held while on a web (0 = not held). */
	private int swingJumpTicks;
	/** A web has stuck since the last tug: the next press of Jump in midair hauls on it (see {@link #TUG_LIFT}). */
	private boolean tugReady;
	/** Drawn back into a wall: ticks of strain against it so far, and the last strain sent. */
	private int strainTicks;
	private float sentStrain;
	/** Ticks of grinding into a wall before it gives way (Living Armor tears through faster). */
	static final int STRAIN_TICKS = 60, STRAIN_TICKS_ARMOR = 60;
	private int swingLockout;
	// wings
	int wingsTicks;
	/** Sneak is held while gliding: the wings are flared to airbrake. */
	boolean braking;
	/** Braked to a stop and dropping head-first (wings still out). */
	boolean diving;
	/** Ticks the brake has been held (the flare eases in). */
	private int brakeTicks;
	/** Jump has been let go since the wings spread (the next press folds them). */
	private boolean wingsJumpReleased;
	private int jumpHeldAir;
	private boolean wingsNeedRelease;
	/** The highest point since you last stood, rose, or folded the wings: falls for the wings count from here. */
	private double apexY;
	// zip / yank-to
	WebNet.@Nullable Pull pull;
	private int pullTicks;
	/** The fastest the current zip has carried you (blocks/tick): what a spring off its end kicks with ({@link WebSpring}). */
	private double pullPeak;
	/** The zip is aimed at a ledge: it rides all the way in and throws you over it ({@link WebLedge}). */
	private boolean pullLedge;
	/** The Zip key is down: the zip reels you in. Up: it tugs you and lets go. */
	private boolean zipHeld;
	/** The zip's key was let go since it began (even if pressed again): it tugs as soon as the line has reached its spot. */
	private boolean zipLetGo;
	/** Ticks until the zip's line has reached its spot, from its start: no tug till then. */
	private int zipTravel;
	private int stuckTicks;
	/** Jump was down last tick of the zip (a press, not a held Jump from before it began, cuts it). */
	private boolean pullJumpHeld;
	/** A fresh Jump press came during the zip: it springs off the spot on arrival. */
	private boolean springWanted;
	private Vec3 lastPos = Vec3.ZERO;
	/** Flips and twirls off the webs, on them, and on landing. */
	private final WebTrickClient tricks = new WebTrickClient();
	/** Hanging head down from a line above ({@link WebUpsideClient}). */
	private final WebUpsideClient upside = new WebUpsideClient();
	/** Wind lanes found in the terrain for the web wings ({@link WebWindLanes}). */
	private final WebWindLanes windLanes = new WebWindLanes();
	/** Going right round over the anchor ({@link WebLoop}). */
	private final WebLoop loop = new WebLoop();
	/** Riding a webline, and bending it to fling off ({@link WebLineRideClient}). */
	final WebLineRideClient lineRide = new WebLineRideClient();
	/** Kicking off the spot a zip carried you to ({@link WebSpring}): the zip that just arrived, for a press of Jump a moment later. */
	private final WebSpring spring = new WebSpring();
	/** Settled into a balanced crouch on a narrow top ({@link WebPerchClient}). */
	private final WebPerchClient perch = new WebPerchClient();
	/** Through windows, and into walls ({@link WebSmashClient}). */
	final WebSmashClient smash = new WebSmashClient();

	void reset() {
		for (Strand strand : strands) {
			strand.attached = false;
			strand.keyHeld = false;
		}
		flying = false;
		pull = null;
		slinging = false;
		slingDraw = 0.0F;
		if (wingsTicks > 0) {
			ClientPlayNetworking.send(new WebNet.Wings(false));
		}
		wingsTicks = 0;
		braking = false;
		wingsNeedRelease = false;
		swingLockout = 0;
		tricks.reset();
		upside.reset();
		perch.reset();
		loop.reset();
		lineRide.reset();
		spring.reset();
		windLanes.reset();
		smash.reset();
	}

	private static LocalPlayer player() {
		return Minecraft.getInstance().player;
	}

	/** Braced in the slingshot: the jump bar takes the XP bar's place ({@code RunMovesClient}). */
	public boolean slingshotShown() {
		return slinging || lineRide.bending();
	}

	/** How far the slingshot (or a webline you stand on, bent to fling off) is drawn (0-1), and where its orange peak starts. */
	public float slingDrawn() {
		return lineRide.bending() ? lineRide.draw() : slingDraw;
	}

	public float slingPeak() {
		return lineRide.bending() ? lineRide.peak() : slingPeak;
	}

	/** Both webs stuck: the slingshot is possible. */
	boolean bothAttached() {
		return strands[WebNet.MAIN].attached && strands[WebNet.OFF].attached;
	}

	/**
	 * The last tick both webs were on things small enough to reel in: double-tap Sneak is then the hard yank (see
	 * {@code WebPower.REEL_YANK_*}), not a dodge.
	 */
	public static int reelReadyTick = Integer.MIN_VALUE / 2;

	/** Both webs stuck to things small enough to reel in (see {@link WebAnchors#reelable}). */
	private boolean reelingIn(LocalPlayer player) {
		for (Strand strand : strands) {
			if (!strand.attached || strand.travel > 0 || strand.entityId < 0 || !WebAnchors.reelable(player.level().getEntity(strand.entityId))) {
				return false;
			}
		}
		return true;
	}

	/** Any web stuck right now. */
	WebTrickClient tricks() {
		return tricks;
	}

	boolean attached() {
		return strands[WebNet.MAIN].attached || strands[WebNet.OFF].attached;
	}

	// ---- input ----------------------------------------------------------------------------------------------------

	void press(LocalPlayer player, int hand) {
		Strand strand = strands[hand];
		if (swingLockout > 0) {
			// just launched from the slingshot: no web yet (press again once the lockout's over)
			return;
		}
		strand.keyHeld = true;
		if (pull != null) {
			return;
		}
		if (!tryAttach(player, strand)) {
			play(player, SoundEvents.FISHING_BOBBER_THROW, 0.4F, 2.0F);
			strand.retryIn = RETRY_TICKS;
		}
	}

	void releaseKey(LocalPlayer player, int hand) {
		Strand strand = strands[hand];
		strand.keyHeld = false;
		if (strand.attached) {
			detach(player, strand, true);
		}
	}

	private boolean tryAttach(LocalPlayer player, Strand strand) {
		if (player.getAbilities().flying || player.isInWater() || player.isInLava()) {
			return false;
		}
		if (strand.hand == WebNet.OFF && !WebPower.offHandFree(player)) {
			return false;
		}
		if (com.jaymospowers.power.web.WebShooters.blocked(player, strand.hand)) {
			// shooters required, and this wrist is dry
			play(player, SoundEvents.DISPENSER_FAIL, 0.35F, 1.8F);
			return false;
		}
		// near a creature, a player or a corpse (the crosshair's magnet): the web sticks to that instead
		Entity stuckTo = WebAnchors.entityTarget(player);
		WebAnchors.Anchor found = stuckTo != null ? new WebAnchors.Anchor(stuckTo.getBoundingBox().getCenter(), false) : WebAnchors.find(player, strand.hand);
		if (found == null) {
			return false;
		}
		boolean midAir = !player.onGround() && (flying || attached() || wingsTicks > 0);
		strand.attached = true;
		swingJumpTicks = 0;
		tugReady = true;
		flying = false;
		swingEnergy = Double.NaN;
		wasTaut = false;
		foldWings();
		strand.anchor = found.pos();
		strand.bends.clear();
		strand.entityId = stuckTo == null ? -1 : stuckTo.getId();
		strand.swingTicks = 0;
		double distance = strand.anchor.distanceTo(player.position().add(0.0, ROPE_HEIGHT, 0.0));
		strand.rope = Math.max(ROPE_MIN, distance * ATTACH_SLACK);
		strand.sentRope = distance;
		strand.travel = (int)(distance / (com.jaymospowers.power.web.WebSymbiote.suitShown(player) ? WebGrowth.ROPE_SPEED : WebGrowth.WEB_SPEED));
		ClientPlayNetworking.send(new WebNet.Swing(strand.hand, true, strand.anchor, strand.entityId));
		play(player, SoundEvents.FISHING_BOBBER_THROW, 0.9F, 1.7F + player.getRandom().nextFloat() * 0.2F);
		if (com.jaymospowers.power.web.WebShooters.worn(player) != null && !com.jaymospowers.power.web.WebSymbiote.suitShown(player)) {
			// from a web shooter: its mechanical click, or a dry one (the power's own web goes out instead)
			boolean loaded = com.jaymospowers.power.web.WebShooters.loaded(player, strand.hand);
			play(player, loaded ? SoundEvents.LEVER_CLICK : SoundEvents.DISPENSER_FAIL, loaded ? 0.5F : 0.35F, loaded ? 1.9F : 1.8F);
		}
		puff(player, strand.anchor, 5);
		if (midAir) {
			tricks.caught(player);
		}
		return true;
	}

	/** Let go of one web. {@code timed}: a deliberate release, which may earn the upswing boost (if it was the last web). */
	void detach(LocalPlayer player, Strand strand, boolean timed) {
		if (!strand.attached) {
			return;
		}
		strand.attached = false;
		ClientPlayNetworking.send(new WebNet.Swing(strand.hand, false, Vec3.ZERO));
		slinging = false;
		if (attached()) {
			// still hanging from the other hand: no release yet
			return;
		}
		flying = !player.onGround();
		flightCap = momentum;
		if (!timed || player.onGround()) {
			return;
		}
		tricks.released(player);
		Vec3 v = player.getDeltaMovement();
		double speed = v.length();
		if (speed < 0.4 || v.y <= 0.0) {
			return;
		}
		double angle = Math.toDegrees(Math.asin(v.y / speed));
		double quality = 1.0 - Math.abs(angle - RELEASE_SWEET_ANGLE) / RELEASE_WINDOW;
		if (quality <= 0.0) {
			return;
		}
		Vec3 forward = v.horizontal().normalize();
		player.setDeltaMovement(v.add(forward.scale(RELEASE_FORWARD * quality)).add(0.0, RELEASE_UP * quality, 0.0));
		if (quality > RELEASE_GAIN_QUALITY) {
			// a well-timed release is how you build speed fastest
			momentum = Math.min(MAX_SPEED, momentum + RELEASE_GAIN * quality);
			flightCap = momentum;
		}
		if (quality > 0.7) {
			play(player, SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F, 1.6F);
			Vec3 at = player.position().add(0.0, 1.0, 0.0);
			for (int i = 0; i < 6; i++) {
				player.level().addParticle(ParticleTypes.CLOUD, at.x, at.y, at.z, -v.x * 0.1 + rnd(player) * 0.1, -0.05, -v.z * 0.1 + rnd(player) * 0.1);
			}
		} else {
			play(player, SoundEvents.PLAYER_ATTACK_NODAMAGE, 0.5F, 1.4F);
		}
	}

	private void detachAll(LocalPlayer player, boolean timed) {
		for (Strand strand : strands) {
			detach(player, strand, timed);
		}
	}

	/** The whip (or its pry) took both webs over (see WebWhip): they're no longer ours to swing on. */
	void handedOver(LocalPlayer player) {
		for (Strand strand : strands) {
			strand.attached = false;
		}
		if (slinging) {
			endStrain();
			slinging = false;
			slingDraw = 0.0F;
		}
		flying = !player.onGround();
	}

	/**
	 * Both webs stuck near each other ({@link com.jaymospowers.power.web.WebWhip#NEAR}) on the same creature (one too big
	 * to reel in) or on terrain: Sneak there is the whip, not the slingshot.
	 */
	private boolean whipReady(LocalPlayer player) {
		Strand a = strands[WebNet.MAIN], b = strands[WebNet.OFF];
		if (!a.attached || !b.attached || a.travel > 0 || b.travel > 0 || a.anchor.distanceTo(b.anchor) > com.jaymospowers.power.web.WebWhip.NEAR) {
			return false;
		}
		if (a.entityId < 0 && b.entityId < 0) {
			return true;
		}
		Entity on = a.entityId == b.entityId ? player.level().getEntity(a.entityId) : null;
		return com.jaymospowers.power.web.WebWhip.whippable(player, on) && !WebAnchors.reelable(on);
	}

	/**
	 * Exactly one web out, stuck to a creature that can be whirled: a punch there is the one-line whirl (see
	 * {@link com.jaymospowers.power.web.WebWhip#ONE_LINE}).
	 */
	private boolean oneLineReady(LocalPlayer player) {
		Strand a = strands[WebNet.MAIN], b = strands[WebNet.OFF];
		if (a.attached == b.attached) {
			return false;
		}
		Strand one = a.attached ? a : b;
		return one.travel <= 0 && one.entityId >= 0 && com.jaymospowers.power.web.WebWhip.whippable(player, player.level().getEntity(one.entityId));
	}

	/**
	 * Both webs on the same creature, close together: a punch there sends a shock down them
	 * ({@link com.jaymospowers.power.web.WebWhip#SHOCK}).
	 */
	private boolean shockReady(LocalPlayer player) {
		Strand a = strands[WebNet.MAIN], b = strands[WebNet.OFF];
		if (!a.attached || !b.attached || a.travel > 0 || b.travel > 0 || a.entityId < 0 || a.entityId != b.entityId
			|| a.anchor.distanceTo(b.anchor) > com.jaymospowers.power.web.WebWhip.NEAR) {
			return false;
		}
		return player.level().getEntity(a.entityId) instanceof net.minecraft.world.entity.LivingEntity;
	}

	/**
	 * On the ground, both webs stuck in the top faces of blocks below you, close together: a punch there gathers the loose debris into a wrecking ball
	 * ({@link com.jaymospowers.power.web.WebWhip#BALL}), and letting go throws it.
	 */
	private boolean ballReady(LocalPlayer player) {
		Strand a = strands[WebNet.MAIN], b = strands[WebNet.OFF];
		return player.onGround() && a.attached && b.attached && a.travel <= 0 && b.travel <= 0 && a.entityId < 0 && b.entityId < 0
			&& a.anchor.distanceTo(b.anchor) <= com.jaymospowers.power.web.WebWhip.NEAR
			&& com.jaymospowers.power.web.WebWreck.groundAnchor(player.level(), a.anchor, player.position())
			&& com.jaymospowers.power.web.WebWreck.groundAnchor(player.level(), b.anchor, player.position());
	}

	/** Which whip mode the punch being held started (so letting go says the same). */
	private int punchMode = com.jaymospowers.power.web.WebWhip.ONE_LINE;

	/** Sneak and the attack key last tick, and whether each press went to the whip (so letting go tells the server). */
	private boolean whipSneakWas, whipHeld, punchWas, punchHeld;

	/**
	 * Sneak pressed with both webs on one thing: the whip (or the pry) starts (Jump held too: the slam, not the whirl);
	 * let go and a pry not yet loose is off. A punch with one web on a creature whirls it on that line until let go.
	 */
	private boolean tickWhipSneak(LocalPlayer player) {
		boolean sneak = player.input.keyPresses.shift();
		boolean pressed = sneak && !whipSneakWas;
		whipSneakWas = sneak;
		boolean punch = Minecraft.getInstance().options.keyAttack.isDown() && Minecraft.getInstance().gui.screen() == null;
		boolean punched = punch && !punchWas;
		punchWas = punch;
		if (punchHeld && !punch) {
			punchHeld = false;
			ClientPlayNetworking.send(new com.jaymospowers.power.web.WebWhip.Hold(false, punchMode));
		}
		if (punched && oneLineReady(player)) {
			punchHeld = true;
			punchMode = com.jaymospowers.power.web.WebWhip.ONE_LINE;
			ClientPlayNetworking.send(new com.jaymospowers.power.web.WebWhip.Hold(true, com.jaymospowers.power.web.WebWhip.ONE_LINE));
			return true;
		}
		if (punched && shockReady(player)) {
			// (a shock runs its own two seconds: nothing to let go of)
			ClientPlayNetworking.send(new com.jaymospowers.power.web.WebWhip.Hold(true, com.jaymospowers.power.web.WebWhip.SHOCK));
			return true;
		}
		if (punched && ballReady(player)) {
			punchHeld = true;
			punchMode = com.jaymospowers.power.web.WebWhip.BALL;
			ClientPlayNetworking.send(new com.jaymospowers.power.web.WebWhip.Hold(true, com.jaymospowers.power.web.WebWhip.BALL));
			return true;
		}
		if (whipHeld && !sneak) {
			whipHeld = false;
			ClientPlayNetworking.send(new com.jaymospowers.power.web.WebWhip.Hold(false, com.jaymospowers.power.web.WebWhip.WHIRL));
			return false;
		}
		if (pressed && whipReady(player)) {
			whipHeld = true;
			ClientPlayNetworking.send(new com.jaymospowers.power.web.WebWhip.Hold(true, player.input.keyPresses.jump()
				? com.jaymospowers.power.web.WebWhip.SLAM : com.jaymospowers.power.web.WebWhip.WHIRL));
			return true;
		}
		return false;
	}

	/** The server refused that hand's web, or its anchor broke. */
	void rejected(LocalPlayer player, int hand) {
		if (hand < 0 || hand >= strands.length) {
			return;
		}
		Strand strand = strands[hand];
		if (strand.attached) {
			strand.attached = false;
			if (!attached()) {
				flying = !player.onGround();
			}
			play(player, SoundEvents.LEAD_BREAK, 0.6F, 1.6F);
		}
	}

	/** The Zip key went down or up. */
	void zipKey(boolean down) {
		zipHeld = down;
		if (!down) {
			zipLetGo = true;
		}
	}

	void startPull(LocalPlayer player, WebNet.Pull pull) {
		for (Strand strand : strands) {
			if (strand.attached) {
				strand.attached = false;
				ClientPlayNetworking.send(new WebNet.Swing(strand.hand, false, Vec3.ZERO));
			}
		}
		flying = false;
		this.pull = pull;
		pullTicks = 0;
		// (a quick tap is over before the server's answer comes)
		zipLetGo = !zipHeld;
		zipTravel = Math.min(ZIP_TUG_WAIT, (int)(pull.anchor().distanceTo(player.position().add(0.0, ROPE_HEIGHT, 0.0))
			/ (com.jaymospowers.power.web.WebSymbiote.suitShown(player) ? WebGrowth.ROPE_SPEED : WebGrowth.WEB_SPEED)));
		stuckTicks = 0;
		pullJumpHeld = player.input.keyPresses.jump();
		springWanted = false;
		pullPeak = 0.0;
		spring.reset();
		lastPos = player.position();
		pullLedge = WebLedge.launch(player, pull) != null;
	}

	// ---- per tick -------------------------------------------------------------------------------------------------

	/**
	 * Each tick for a symbiote host who isn't a web slinger (Andy, 2026-12-24: "they can still use the tendrils for webswinging and
	 * combat despite not having web, like all hosts should"): only the swing on the tendrils and the flight off it. None of the web
	 * slinger's own movement (the web wings, zips, the spring, tricks) comes with it. The tendrils drawn in, every line lets go.
	 */
	void hostTick(LocalPlayer player) {
		if (!player.isAlive() || player.isSpectator() || player.getAbilities().flying || player.isPassenger()
			|| !com.jaymospowers.power.web.WebSymbiote.isBonded(player) || !com.jaymospowers.power.web.WebSymbiote.tendrilKeys(player)) {
			if (attached()) {
				detachAll(player, false);
			}
			flying = false;
			return;
		}
		if (swingLockout > 0) {
			swingLockout--;
		}
		if (attached()) {
			if (player.getDeltaMovement().length() >= momentum * RAMP_AT) {
				momentum = Math.min(MAX_SPEED, momentum + SWING_RAMP);
			}
		} else if (player.onGround() || player.isInWater() || player.isInLava()) {
			momentum = SWING_START_SPEED;
		}
		if (player.onGround() || player.getDeltaMovement().y >= 0.0 || attached() || player.isInWater() || player.onClimbable()) {
			apexY = player.getY();
		}
		Strand off = strands[WebNet.OFF];
		if (off.attached && !WebPower.offHandFree(player)) {
			detach(player, off, false);
		}
		if (attached()) {
			tickSwing(player);
		} else if (flying) {
			tickFlight(player);
		}
		for (Strand strand : strands) {
			if (!strand.attached && strand.keyHeld && !player.onGround() && --strand.retryIn <= 0) {
				strand.retryIn = RETRY_TICKS;
				tryAttach(player, strand);
			}
		}
	}

	void tick(Minecraft minecraft, LocalPlayer player) {
		if (!player.isAlive() || player.isSpectator() || player.getAbilities().flying || player.isPassenger()) {
			detachAll(player, false);
			flying = false;
			pull = null;
			upside.reset();
			perch.reset();
			return;
		}
		upside.tick(player, strands);
		perch.tick(player, attached() || pull != null || wingsTicks > 0);
		if (swingLockout > 0) {
			swingLockout--;
		}
		tricks.tick(player, attached(), flying, wingsTicks > 0, diving, apexY);
		if (!attached()) {
			loop.reset();
		}
		if (pull == null) {
			// a press of Jump just after a zip arrived kicks off the spot (WebSpring)
			Vec3 sprung = spring.tick(player);
			if (sprung != null) {
				springOff(player, sprung);
			}
		}
		// the swing's momentum builds while on a web, and is lost on the ground
		if (attached()) {
			if (player.getDeltaMovement().length() >= momentum * RAMP_AT) {
				momentum = Math.min(MAX_SPEED, momentum + SWING_RAMP);
			}
		} else if (player.onGround() || player.isInWater() || player.isInLava()) {
			momentum = SWING_START_SPEED;
		}
		// the highest point of the current fall (resets on the ground, while rising, on a web or in water)
		if (player.onGround() || player.getDeltaMovement().y >= 0.0 || attached() || pull != null || player.isInWater() || player.onClimbable()) {
			apexY = player.getY();
		}
		if (pull != null) {
			// (a Zip while gliding keeps the wings spread: when the pull lets go, the glide carries on with its speed)
			tickPull(player);
			return;
		}
		if (WebSymbioteWingsClient.flying(player) && !attached()) {
			// the symbiote's wings are out: they glide and flap (WebSymbioteWingsClient), in place of the web wings and the slam
			foldWings();
			if (chargeTicks > 0 || chargeSent) {
				endCharge();
			}
			WebSymbioteWingsClient.tick(player);
		} else if (com.jaymospowers.power.web.WebSymbiote.bulked(player) && tickSlam(player)) {
			// the big body in the air: Jump held is its overhead slam
			foldWings();
			if (chargeTicks > 0 || chargeSent) {
				endCharge();
			}
		} else if (com.jaymospowers.power.web.WebSymbiote.leapBody(player)) {
			// the suit (or the big body) has no wings: Jump is a charged leap instead
			foldWings();
			tickChargeJump(player);
		} else {
			if (chargeTicks > 0 || chargeSent) {
				endCharge();
			}
			tickWingsInput(player);
			if (wingsTicks > 0) {
				tickWings(player);
			}
		}
		Strand off = strands[WebNet.OFF];
		if (off.attached && !WebPower.offHandFree(player)) {
			// something was put in the off hand: that web lets go
			detach(player, off, false);
		}
		if (attached()) {
			tickSwing(player);
		} else if (flying && wingsTicks == 0 && !WebSymbioteWingsClient.flying(player)) {
			tickFlight(player);
		}
		tickApexHang(player);
		for (Strand strand : strands) {
			if (!strand.attached && strand.keyHeld && !player.onGround() && --strand.retryIn <= 0) {
				strand.retryIn = RETRY_TICKS;
				tryAttach(player, strand);
			}
		}
	}

	/** The web catches on a corner it's swept into, or comes off one swung back past ({@link WebBends}). */
	private static void bend(LocalPlayer player, Strand strand) {
		int before = strand.bends.points().size();
		if (strand.bends.tick(player.level(), strand.anchor, player.position().add(0.0, ROPE_HEIGHT, 0.0))) {
			ClientPlayNetworking.send(new WebNet.Bends(strand.hand, strand.bends.points()));
			if (strand.bends.points().size() > before) {
				play(player, SoundEvents.LEAD_TIED, 0.45F, 1.5F);
				puff(player, strand.hold(), 3);
			}
		}
	}

	private void tickSwing(LocalPlayer player) {
		if (player.isInWater() || player.isInLava()) {
			detachAll(player, false);
			return;
		}
		for (Strand strand : strands) {
			if (strand.attached && strand.travel > 0) {
				strand.travel--;
			}
			if (strand.attached && strand.entityId >= 0) {
				// stuck to something: the anchor goes where it goes, and the web lets go if it's gone
				Entity entity = player.level().getEntity(strand.entityId);
				if (entity == null || !entity.isAlive()) {
					strand.attached = false;
					ClientPlayNetworking.send(new WebNet.Swing(strand.hand, false, Vec3.ZERO));
					play(player, SoundEvents.LEAD_BREAK, 0.6F, 1.6F);
				} else {
					strand.anchor = entity.getBoundingBox().getCenter();
				}
				continue;
			}
			if (strand.attached && ++strand.swingTicks % 5 == 0 && !WebAnchors.nearSolid(player.level(), strand.anchor)) {
				strand.attached = false;
				ClientPlayNetworking.send(new WebNet.Swing(strand.hand, false, Vec3.ZERO));
				play(player, SoundEvents.LEAD_BREAK, 0.6F, 1.6F);
			}
			if (strand.attached && strand.travel <= 0) {
				bend(player, strand);
			}
		}
		if (tickWhipSneak(player)) {
			// (the server answers by taking the webs over)
			return;
		}
		if (!attached()) {
			flying = !player.onGround();
			return;
		}
		Input input = player.input.keyPresses;
		boolean reelable = reelingIn(player);
		if (reelable) {
			reelReadyTick = player.tickCount;
		}
		if (input.shift() && reelable) {
			// both webs on small things: Sneak reels them in (the server hauls them; no slingshot, no letting out)
			swingJumpTicks = 0;
			if (slinging) {
				endStrain();
				slinging = false;
				slingDraw = 0.0F;
			}
			for (Strand strand : strands) {
				double distance = strand.anchor.distanceTo(player.position().add(0.0, ROPE_HEIGHT, 0.0));
				strand.rope = Math.max(ROPE_MIN, Math.min(strand.rope, distance));
				if (Math.abs(strand.rope - strand.sentRope) > ROPE_SYNC_CHANGE && player.tickCount % 2 == 0) {
					strand.sentRope = strand.rope;
					ClientPlayNetworking.send(new WebNet.Rope(strand.hand, (float)strand.rope));
				}
			}
			return;
		}
		// hanging still in midair with no movement keys: Jump and Sneak raise and lower you gently
		boolean hang = !player.onGround() && (input.jump() || input.shift())
			&& !input.forward() && !input.backward() && !input.left() && !input.right()
			&& player.getDeltaMovement().length() < STILL_SPEED;
		if (bothAttached() && input.shift() && !hang && !whipHeld) {
			swingJumpTicks = 0;
			tickSling(player, input);
			return;
		}
		if (hang) {
			// no jump off, tug or thrust when you let go of Jump here
			swingJumpTicks = 0;
		} else if (input.jump()) {
			swingJumpTicks++;
		} else if (swingJumpTicks > 0) {
			boolean jumpOff = swingJumpTicks >= JUMP_OFF_MIN_HOLD && !player.onGround();
			swingJumpTicks = 0;
			if (jumpOff) {
				jumpOff(player);
				return;
			}
		}
		if (slinging) {
			endStrain();
			// let go of Sneak without firing: back to swinging
			slinging = false;
			slingDraw = 0.0F;
		}
		boolean air = !player.onGround();
		// a symbiote's webs pull harder
		double boost = com.jaymospowers.power.web.WebSymbiote.pullScale(player);
		Vec3 v = player.getDeltaMovement();
		if (hang) {
			// settle the sway, and measure the swing again from here (the rope's length is changing under you)
			v = new Vec3(v.x * HANG_DAMP, v.y, v.z * HANG_DAMP);
			swingEnergy = Double.NaN;
		}
		if (air && !player.isFallFlying()) {
			v = new Vec3(v.x / VANILLA_AIR_DRAG, v.y / VANILLA_AIR_DRAG_Y, v.z / VANILLA_AIR_DRAG).scale(SWING_DRAG).add(0.0, -SWING_GRAVITY, 0.0);
		}
		Vec3 body = player.position().add(0.0, ROPE_HEIGHT, 0.0);
		double gravity = player.getGravity() + SWING_GRAVITY;
		if (Double.isNaN(swingEnergy)) {
			swingEnergy = 0.5 * v.lengthSqr() + gravity * body.y;
		}
		double before = v.lengthSqr();
		Vec3 pullDir = Vec3.ZERO;
		boolean reeling = false;
		if (air && !hang && !input.shift() && !loop.active()) {
			// about to scrape the ground: the web comes in just enough to carry you over it, at the speed you had
			reeling = clearGround(player, body, v);
		}
		for (Strand strand : strands) {
			if (!strand.attached || strand.travel > 0) {
				continue;
			}
			if (hang) {
				if (input.jump() && !input.shift()) {
					strand.rope = Math.max(strand.least(), strand.rope - HANG_REEL);
					reeling = true;
				} else if (input.shift() && !input.jump()) {
					strand.rope = Math.min(WebAnchors.SWING_RANGE * com.jaymospowers.power.web.WebSymbiote.swingScale(player), strand.rope + HANG_REEL);
				}
			} else if (input.jump()) {
				strand.rope = Math.max(strand.least(), strand.rope - REEL_IN * boost * com.jaymospowers.power.web.WebShooters.pullScale(player, strand.hand));
				reeling = true;
			} else if (input.shift()) {
				strand.rope = Math.min(WebAnchors.SWING_RANGE * com.jaymospowers.power.web.WebSymbiote.swingScale(player), strand.rope + LET_OUT);
			}
			Vec3 to = strand.hold().subtract(body);
			if (to.lengthSqr() > 1.0E-8) {
				pullDir = pullDir.add(to.normalize());
			}
			// everyone else draws the rope hanging by how much line is out: tell the server when it's changed
			if (Math.abs(strand.rope - strand.sentRope) > ROPE_SYNC_CHANGE && player.tickCount % 2 == 0) {
				strand.sentRope = strand.rope;
				ClientPlayNetworking.send(new WebNet.Rope(strand.hand, (float)strand.rope));
			}
		}
		// Jump: rocket along the arc (the swing's own direction, square to the webs)
		if (air && !hang && input.jump() && pullDir.lengthSqr() > 1.0E-6 && v.lengthSqr() > 0.04) {
			Vec3 dir = pullDir.normalize();
			Vec3 tangent = v.subtract(dir.scale(v.dot(dir)));
			if (tangent.lengthSqr() > 1.0E-4) {
				v = v.add(tangent.normalize().scale(JUMP_THRUST * boost));
			}
		}
		// a fresh press of Jump with a tug in hand: haul on the line, up and in
		if (air && tugReady && swingJumpTicks == 1 && pullDir.lengthSqr() > 1.0E-6) {
			tugReady = false;
			Vec3 in = pullDir.normalize();
			v = new Vec3(v.x, Math.max(v.y, 0.0), v.z).add(in.scale(TUG_PULL * boost)).add(0.0, TUG_LIFT, 0.0);
			play(player, SoundEvents.FISHING_BOBBER_RETRIEVE, 0.9F, 0.8F + player.getRandom().nextFloat() * 0.2F);
			play(player, SoundEvents.PLAYER_ATTACK_SWEEP, 0.4F, 1.4F);
		}
		// pump: forward on the downswing adds speed along the arc (across the webs' combined pull)
		if (air && input.forward() && v.y < 0.0 && pullDir.lengthSqr() > 1.0E-6) {
			Vec3 dir = pullDir.normalize();
			Vec3 tangent = v.subtract(dir.scale(v.dot(dir)));
			if (tangent.lengthSqr() > 1.0E-4) {
				v = v.add(tangent.normalize().scale(PUMP * boost));
			}
		}
		// what Jump and the pump put in stays in the swing
		swingEnergy += 0.5 * (v.lengthSqr() - before);
		// each rope, as a real rope: slack does nothing; taut (at or past its length) puts you back on its sphere and
		// takes away only the speed outward along it (v -= (v.n)n, n away from the anchor, if v.n > 0)
		Vec3 onRope = body;
		boolean taut = false;
		for (int pass = 0; pass < ROPE_PASSES; pass++) {
			for (Strand strand : strands) {
				if (!strand.attached || strand.travel > 0) {
					continue;
				}
				Vec3 hold = strand.hold();
				double free = strand.free();
				Vec3 fromAnchor = onRope.subtract(hold);
				double distance = fromAnchor.length();
				if (distance < 1.0E-4 || distance < free) {
					continue;
				}
				taut = true;
				Vec3 out = fromAnchor.scale(1.0 / distance);
				onRope = hold.add(out.scale(free));
				double outward = v.dot(out);
				if (outward > 0.0) {
					v = v.subtract(out.scale(outward));
				}
			}
		}
		Vec3 catchUp = onRope.subtract(body);
		if (catchUp.lengthSqr() > 1.0E-8) {
			if (catchUp.length() > ROPE_MAX_CATCH) {
				catchUp = catchUp.normalize().scale(ROPE_MAX_CATCH);
			}
			// moved, not set, so a wall or the floor in the way stops it as it stops anything
			double y = player.getY();
			player.move(net.minecraft.world.entity.MoverType.SELF, catchUp);
			if (reeling) {
				// (reeling in lifted you, not the swing's speed: hauling up a swing doesn't slow it)
				swingEnergy += gravity * (player.getY() - y);
			}
			body = player.position().add(0.0, ROPE_HEIGHT, 0.0);
		}
		if (taut && !wasTaut) {
			// snapping taut from slack loses the speed it took off along the line: measure the swing from here
			swingEnergy = 0.5 * v.lengthSqr() + gravity * body.y;
		}
		wasTaut = taut;
		// looking up with forward held on a fast upswing: round over the top of the anchor (WebLoop)
		loop.tick(player, strands, body, v, taut, tricks);
		v = pendulum(v, body, gravity, air);
		if (hang) {
			// gently: never faster up or down than the rope is being drawn in or let out
			v = new Vec3(v.x, Mth.clamp(v.y, -HANG_REEL * 1.5, HANG_REEL * 1.5), v.z);
		}
		player.setDeltaMovement(cap(v));
		int ticks = Math.max(strands[0].swingTicks, strands[1].swingTicks);
		if (air && v.lengthSqr() > 1.2 * 1.2 && ticks % 12 == 0) {
			play(player, SoundEvents.PLAYER_ATTACK_SWEEP, 0.25F, 0.6F + (float)Math.min(0.6, v.length() * 0.2));
		}
	}

	/** The way the webs carrying {@code player} pull, one block long, or null while none is taut enough to. */
	@Nullable Vec3 pulling(LocalPlayer player) {
		Vec3 body = player.position().add(0.0, ROPE_HEIGHT, 0.0), pull = Vec3.ZERO;
		for (Strand strand : strands) {
			if (strand.attached && strand.travel <= 0 && strand.hold().distanceTo(body) >= strand.free() - 1.0) {
				pull = pull.add(strand.hold().subtract(body).normalize());
			}
		}
		return pull.lengthSqr() < 1.0E-4 ? null : pull.normalize();
	}

	/**
	 * Takes in the rope where the arc ahead would drag your feet over the ground ({@link WebGroundClear}); true while it does.
	 * Sneak (which lets rope out) turns it off, so you can still come down on purpose.
	 */
	private boolean clearGround(LocalPlayer player, Vec3 body, Vec3 v) {
		if (v.horizontalDistance() < WebGroundClear.SWINGING) {
			return false;
		}
		boolean taking = false;
		for (int ticks : WebGroundClear.ahead()) {
			double x = body.x + v.x * ticks, z = body.z + v.z * ticks;
			double lowest = Double.POSITIVE_INFINITY;
			for (Strand strand : strands) {
				if (strand.attached && strand.travel <= 0) {
					lowest = Math.min(lowest, strand.hold().y - strand.free() - ROPE_HEIGHT);
				}
			}
			if (lowest >= body.y) {
				return taking;
			}
			BlockHitResult ground = player.level().clip(new ClipContext(new Vec3(x, body.y, z), new Vec3(x, lowest - WebGroundClear.CLEAR, z),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
			if (ground.getType() != HitResult.Type.BLOCK || ground.isInside()) {
				// nothing down there, or a wall in the way, which no shorter web gets you over
				continue;
			}
			for (Strand strand : strands) {
				if (!strand.attached || strand.travel > 0) {
					continue;
				}
				double rope = strand.bends.used()
					+ WebGroundClear.rope(strand.hold(), strand.free(), ROPE_HEIGHT, x, z, ground.getLocation().y, ROPE_MIN);
				if (rope < strand.rope - 1.0E-3) {
					strand.rope = Math.max(rope, strand.rope - WebGroundClear.TAKE_IN / WebGroundClear.ahead().length);
					taking = true;
				}
			}
		}
		return taking;
	}

	/**
	 * On a taut rope the speed along the arc is whatever the swing's energy leaves after its height: fast through the
	 * bottom, stalling at the top. Slack (or on the ground), the energy is just measured again from the motion.
	 */
	private Vec3 pendulum(Vec3 v, Vec3 body, double gravity, boolean air) {
		Vec3 radial = Vec3.ZERO;
		boolean taut = false;
		for (Strand strand : strands) {
			if (!strand.attached || strand.travel > 0) {
				continue;
			}
			Vec3 toAnchor = strand.hold().subtract(body);
			double distance = toAnchor.length();
			if (distance > 1.0E-4 && distance >= strand.free() - TAUT_SLACK) {
				taut = true;
				radial = radial.add(toAnchor.scale(1.0 / distance));
			}
		}
		if (!air || !taut || radial.lengthSqr() < 1.0E-6) {
			swingEnergy = 0.5 * v.lengthSqr() + gravity * body.y;
			return v;
		}
		radial = radial.normalize();
		// the rope's pull (and any spring back) stays as it is; only the speed along the arc is set from the energy
		Vec3 along = radial.scale(v.dot(radial));
		Vec3 tangent = v.subtract(along);
		double moving = Math.max(0.0, swingEnergy - gravity * body.y);
		swingEnergy = gravity * body.y + moving * PENDULUM_DRAG;
		// never more than the speed cap's worth (a loop over the anchor has the whole cap: WebLoop)
		double capSpeed = loop.active() ? Math.max(momentum, MAX_SPEED) : momentum;
		swingEnergy = Math.min(swingEnergy, gravity * body.y + 0.5 * capSpeed * capSpeed);
		double speed = Math.sqrt(2.0 * Math.max(0.0, swingEnergy - gravity * body.y));
		if (loop.active()) {
			// going over the top: never slower than keeps the rope taut at this height
			double need = loop.minSpeed(strands, body, gravity);
			if (speed < need) {
				speed = need;
				swingEnergy = gravity * body.y + 0.5 * need * need;
			}
		}
		if (tangent.lengthSqr() < 1.0E-6) {
			// dead still at the top of the arc: gravity starts it back down next tick
			return v;
		}
		return along.add(tangent.normalize().scale(speed));
	}

	/** No longer drawing into a wall: its cracks fade. */
	private void endStrain() {
		if (strainTicks > 0 || sentStrain > 0.0F) {
			strainTicks = 0;
			sentStrain = 0.0F;
			ClientPlayNetworking.send(new com.jaymospowers.power.web.WebStrain.Strain(0.0F, Vec3.ZERO));
		}
	}

	/** Braced between two webs: hold still; Jump draws back (storing energy), letting Jump go fires. */
	private void tickSling(LocalPlayer player, Input input) {
		Vec3 body = player.position().add(0.0, ROPE_HEIGHT, 0.0);
		Vec3 mid = strands[0].hold().add(strands[1].hold()).scale(0.5);
		Vec3 toMid = mid.subtract(body);
		Vec3 forward = toMid.lengthSqr() > 1.0E-6 ? toMid.normalize() : player.getLookAngle();
		if (!slinging) {
			slinging = true;
			slingDraw = 0.0F;
			slingJumpHeld = false;
			braced = player.position();
			play(player, SoundEvents.LEAD_TIED, 0.6F, 1.3F);
		}
		boolean jump = input.jump();
		if (jump) {
			if (slingDraw == 0.0F) {
				slingPeak = com.jaymospowers.freerun.moves.ChargeJump.peak(player, player.getRandom());
			}
			slingJumpHeld = true;
			float before = slingDraw;
			slingDraw = Math.min(1.0F, slingDraw + 1.0F / SLING_DRAW_TICKS);
			if ((int)(before * 8) != (int)(slingDraw * 8)) {
				// the webs creak tighter as the draw builds
				play(player, SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), 0.5F, 0.8F + slingDraw * 0.9F);
			}
		} else if (slingJumpHeld) {
			slingJumpHeld = false;
			if (slingDraw >= SLING_MIN_DRAW) {
				fireSling(player, forward);
				return;
			}
			slingDraw = 0.0F;
		}
		// held where you braced (no drawing back): the draw grinds into what's under and behind you instead
		Vec3 v = braced.subtract(player.position()).scale(0.4);
		Vec3 back = new Vec3(-forward.x, 0.0, -forward.z);
		if (jump && player.onGround()) {
			// the floor under you (and the wall behind, if there's one) cracks more and more, to all but breaking
			strainTicks++;
			boolean armored = com.jaymospowers.power.web.WebSymbiote.livingArmor(player);
			int needed = armored ? STRAIN_TICKS_ARMOR : STRAIN_TICKS;
			float progress = Math.min(com.jaymospowers.power.web.WebStrain.ALMOST, strainTicks / (float)needed);
			if (armored && strainTicks >= SLING_ARMOR_BREAK_TICKS) {
				// Living Armor: it gives way, and you go as if you'd let go
				ClientPlayNetworking.send(new com.jaymospowers.power.web.WebStrain.Strain(1.0F, back));
				strainTicks = 0;
				sentStrain = 0.0F;
				com.jaymospowers.client.ScreenShake.add(0.9F);
				slingJumpHeld = false;
				fireSling(player, forward);
				return;
			}
			if (strainTicks % 10 == 0) {
				com.jaymospowers.client.ScreenShake.add(0.15F + 0.35F * progress);
			}
			if (progress - sentStrain >= 0.1F) {
				ClientPlayNetworking.send(new com.jaymospowers.power.web.WebStrain.Strain(progress, back));
				sentStrain = progress;
			}
		} else if (strainTicks > 0) {
			strainTicks = 0;
			sentStrain = 0.0F;
			ClientPlayNetworking.send(new com.jaymospowers.power.web.WebStrain.Strain(0.0F, back));
		}
		player.setDeltaMovement(v);
		// both lines pulling tight: everyone else sees them tighten too
		for (Strand strand : strands) {
			double shown = strand.bends.used() + shownRope(strand, strand.hold().distanceTo(player.position().add(0.0, ROPE_HEIGHT, 0.0)));
			if (strand.attached && Math.abs(shown - strand.sentRope) > ROPE_SYNC_CHANGE && player.tickCount % 2 == 0) {
				strand.sentRope = shown;
				ClientPlayNetworking.send(new WebNet.Rope(strand.hand, (float)shown));
			}
		}
		if (slingDraw > 0.0F && player.tickCount % 3 == 0) {
			// tension shivers along the webs
			Vec3 at = player.position().add(0.0, 1.0, 0.0);
			player.level().addParticle(ParticleTypes.ITEM_COBWEB, at.x, at.y, at.z, rnd(player) * 0.05, 0.02, rnd(player) * 0.05);
		}
	}

	/** Jump let go on a web: let go of the webs and spring up, higher the faster you were swinging. */
	private void jumpOff(LocalPlayer player) {
		Vec3 v = player.getDeltaMovement();
		double lift = Math.min(JUMP_OFF_MAX, JUMP_OFF_BASE + v.length() * JUMP_OFF_PER_SPEED);
		for (Strand strand : strands) {
			if (strand.attached) {
				strand.attached = false;
				ClientPlayNetworking.send(new WebNet.Swing(strand.hand, false, Vec3.ZERO));
			}
			// held web keys don't snag a new web straight away
			strand.keyHeld = false;
		}
		swingLockout = JUMP_OFF_LOCKOUT;
		flying = true;
		Vec3 out = new Vec3(v.x, Math.max(v.y, 0.0) + lift, v.z);
		flightCap = Math.max(momentum, out.length());
		player.setDeltaMovement(out);
		tricks.released(player);
		play(player, SoundEvents.PLAYER_ATTACK_SWEEP, 0.6F, 1.3F + (float)Math.min(0.5, lift * 0.3));
	}

	private void fireSling(LocalPlayer player, Vec3 forward) {
		endStrain();
		Vec3 dir = forward.scale(1.0 - SLING_AIM).add(player.getLookAngle().scale(SLING_AIM)).normalize();
		// let go in the jump bar's orange peak for the full launch; anywhere else falls short (as the charge jump does)
		double speed = SLING_MIN_SPEED + (SLING_MAX_SPEED - SLING_MIN_SPEED) * com.jaymospowers.freerun.moves.ChargeJump.share(slingDraw, slingPeak);
		for (Strand strand : strands) {
			if (strand.attached) {
				strand.attached = false;
				ClientPlayNetworking.send(new WebNet.Swing(strand.hand, false, Vec3.ZERO));
			}
		}
		slinging = false;
		slingDraw = 0.0F;
		flying = true;
		flightCap = Math.max(MAX_SPEED, speed);
		// failsafe: held web keys don't re-fire, and no new web for a moment, so the launch can't be snagged
		for (Strand strand : strands) {
			strand.keyHeld = false;
		}
		swingLockout = SLING_LOCKOUT;
		player.setDeltaMovement(dir.scale(speed));
		play(player, SoundEvents.CROSSBOW_SHOOT, 1.0F, 0.7F);
		play(player, SoundEvents.TRIDENT_RIPTIDE_2.value(), 0.8F, 1.3F);
		Vec3 at = player.position().add(0.0, 1.0, 0.0);
		for (int i = 0; i < 12; i++) {
			player.level().addParticle(ParticleTypes.CLOUD, at.x, at.y, at.z, -dir.x * 0.3 + rnd(player) * 0.2, -dir.y * 0.3 + rnd(player) * 0.2,
				-dir.z * 0.3 + rnd(player) * 0.2);
		}
	}

	// ===== the hang at the top of an arc ============================================================================
	/**
	 * Off the web and near the top of an arc (rising or falling slower than {@code HANG_SPEED}), most of gravity's pull
	 * is held off for up to {@code HANG_TICKS}: a moment's stall at the apex to line up the next swing.
	 */
	static final double HANG_SPEED = 0.12;
	static final double HANG_HOLD = 0.75;
	static final int HANG_TICKS = 8;
	private int hangTicks;

	private void tickApexHang(LocalPlayer player) {
		boolean air = !player.onGround() && !player.isInWater() && !player.isInLava() && !player.onClimbable() && !player.isFallFlying()
			&& !attached() && pull == null && wingsTicks == 0;
		if (!air) {
			hangTicks = 0;
			return;
		}
		Vec3 v = player.getDeltaMovement();
		if (Math.abs(v.y) < HANG_SPEED && hangTicks < HANG_TICKS) {
			hangTicks++;
			// hand back most of this tick's gravity
			double g = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.GRAVITY);
			player.setDeltaMovement(v.x, v.y + g * HANG_HOLD, v.z);
		}
	}

	// ===== the suit's charged jump ===================================================================================
	/** Ticks to a full charge; the leap from a tap to a full charge (up, and forward along the look). */
	static final int CHARGE_FULL = com.jaymospowers.power.web.WebLeap.CHARGE_FULL;
	static final double CHARGE_FORWARD_MAX = com.jaymospowers.power.web.WebLeap.CHARGE_FORWARD_MAX;
	/** The server is reminded the charge is held every this many ticks (a takeover's or a bound's coil may have told it otherwise). */
	private static final int CHARGE_REMIND_TICKS = com.jaymospowers.power.web.WebLeap.CHARGE_REMIND_TICKS;
	/**
	 * Charge held (ticks); a charge let go in the air, banked for the landing (ticks, 0 none); whether the server's been
	 * told it's held.
	 */
	int chargeTicks;
	private int bankedCharge;
	private boolean chargeSent;

	/**
	 * The use press (see the mixin) on a webline with Sneak held starts a ride, and use is taken while riding: true when
	 * the held item must not be used.
	 */
	public static boolean lineRideTakesUse(LocalPlayer player) {
		return WebPowerClient.isActive(player) && WebPowerClient.INSTANCE.swing.lineRide.takesUse(player, WebPowerClient.INSTANCE.swing);
	}

	/** True while Jump is being held to charge a leap on the ground (the plain jump is held back; see the mixin). */
	public static boolean holdingCharge(LocalPlayer player) {
		// (not while a takeover has the legs: its steps are plain hops, its leaps its own)
		return com.jaymospowers.power.web.WebSymbiote.leapBody(player) && WebPowerClient.isActive(player)
			&& Minecraft.getInstance().options.keyJump.isDown() && !WebSymbioteClient.driving();
	}

	/**
	 * Wearing the suit: hold Jump to coil. The charge builds while it's held (up to {@link #CHARGE_FULL}), on the ground
	 * or in the air, and keeps for as long as it's held: landing doesn't spend it (and doesn't hurt), and nothing but
	 * letting go resets it (or losing the suit, or a takeover taking the legs). Let go on the ground to leap, as high
	 * and far as the charge. Let go in the air and the charge is banked: it goes off the moment you land (press Jump
	 * again before that and it carries on from where it was). On a web, Jump is the swing's (reel in, jump off): a
	 * charge held through a swing waits for it to end, one let go on the web was the swing's and is dropped. (0.16.7;
	 * Andy: "it should always be ready to launch me as long as I have been holding the button".)
	 *
	 * <p>Before this, a charge let go a tick off the ground (a slope, a step, the top of a stair) was simply lost, and
	 * a swing with Jump held wiped it: both looked like the leap "getting stuck".
	 */
	private void tickChargeJump(LocalPlayer player) {
		if (WebSymbioteClient.driving()) {
			// a takeover has the legs (it coils its own leaps)
			endCharge();
			return;
		}
		boolean jump = player.input.keyPresses.jump();
		// carried on Wall Crawl's tendrils counts as the ground: they fling you
		boolean ground = player.onGround() || WebSymbioteClient.launchable(player);
		if (attached()) {
			if (!jump) {
				// let go on a web: that hold was the swing's
				endCharge();
			}
			return;
		}
		if (player.isInWater() || player.isInLava()) {
			// nothing to leap from: a banked charge drains away; one still held waits for footing
			bankedCharge = 0;
			if (!jump) {
				endCharge();
			}
			return;
		}
		if (jump) {
			if (bankedCharge > 0) {
				// pressed again before landing: on from where it was
				chargeTicks = Math.max(chargeTicks, bankedCharge);
				bankedCharge = 0;
			}
			if (chargeTicks < CHARGE_FULL) {
				chargeTicks++;
				if (chargeTicks % 6 == 0) {
					play(player, SoundEvents.SLIME_SQUISH_SMALL, 0.4F, 0.6F + chargeTicks / (float)CHARGE_FULL);
				}
			}
			if (!chargeSent || chargeTicks % CHARGE_REMIND_TICKS == 0) {
				chargeSent = true;
				ClientPlayNetworking.send(new WebNet.ChargeHold(true));
			}
			return;
		}
		if (chargeTicks > 0) {
			// let go: banked (on the ground it goes off this very tick)
			bankedCharge = chargeTicks;
			chargeTicks = 0;
		}
		if (bankedCharge > 0) {
			if (ground) {
				leap(player, bankedCharge);
				endCharge();
			}
			// (else still braced: the server keeps the landing from hurting until it goes off)
			return;
		}
		if (chargeSent) {
			endCharge();
		}
	}

	/** The leap itself, from a charge of {@code ticks} (of {@link #CHARGE_FULL}): up, and forward along the look. */
	private void leap(LocalPlayer player, int ticks) {
		if (com.jaymospowers.power.web.WebSymbiote.bulked(player)
			&& com.jaymospowers.core.Powers.has(player, WebPower.INSTANCE) && player.onGround()) {
			// The server launches and validates the big suit's ground leap.
			WebSymbioteClient.leapt();
			return;
		}
		float c = Math.min(ticks, CHARGE_FULL) / (float)CHARGE_FULL;
		Vec3 look = player.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0.0, look.z);
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize().scale(CHARGE_FORWARD_MAX * c);
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(v.x + flat.x, com.jaymospowers.power.web.WebLeap.speed(c), v.z + flat.z);
		play(player, SoundEvents.SLIME_JUMP, 1.0F, 0.6F);
		WebSymbioteClient.leapt();
		if (c > 0.5F) {
			play(player, SoundEvents.WIND_CHARGE_BURST.value(), 0.6F, 0.6F);
		}
	}

	// ===== the big body's slam (see WebSlam) ==========================================================================
	/** Told the server it's rearing up; after a slam, Jump is spent until it's let go. */
	private boolean slamSent, slamSpent;

	/** The big body: Jump held in the air rears up for a slam, and landing with it held brings it down. True while it has Jump. */
	private boolean tickSlam(LocalPlayer player) {
		boolean jump = player.input.keyPresses.jump();
		if (slamSpent) {
			if (!jump) {
				slamSpent = false;
			}
			return jump;
		}
		if (WebSymbioteClient.driving() || attached()) {
			if (slamSent) {
				slamSent = false;
				ClientPlayNetworking.send(new com.jaymospowers.power.web.WebSlam.Slam(0));
			}
			return false;
		}
		if (!player.onGround() && jump && !player.isInWater()) {
			if (!slamSent) {
				slamSent = true;
				ClientPlayNetworking.send(new com.jaymospowers.power.web.WebSlam.Slam(1));
			}
			return true;
		}
		if (slamSent) {
			slamSent = false;
			boolean landed = player.onGround() && jump;
			ClientPlayNetworking.send(new com.jaymospowers.power.web.WebSlam.Slam(landed ? 2 : 0));
			if (landed) {
				slamSpent = true;
				return true;
			}
		}
		return false;
	}

	/** The charge, held or banked, is spent or dropped, and the server told so. */
	private void endCharge() {
		chargeTicks = 0;
		bankedCharge = 0;
		if (chargeSent) {
			chargeSent = false;
			ClientPlayNetworking.send(new WebNet.ChargeHold(false));
		}
	}

	/**
	 * Holding Jump in mid-air (falling, no web out) spreads the wings. Spread, they stay until you land (or hit water),
	 * or you fold them: let go of Jump and tap it again.
	 */
	private void tickWingsInput(LocalPlayer player) {
		boolean jump = player.input.keyPresses.jump();
		if (wingsTicks > 0) {
			if (!jump) {
				wingsJumpReleased = true;
			} else if (wingsJumpReleased && !player.input.keyPresses.shift()) {
				// (Shift + Jump is the quick dive, not a fold)
				foldWings();
				play(player, SoundEvents.PHANTOM_FLAP, 0.6F, 0.8F);
			}
			return;
		}
		if (!jump) {
			wingsNeedRelease = false;
		}
		boolean air = !player.onGround() && !player.isInWater() && !player.isInLava() && !player.onClimbable() && !player.isFallFlying();
		// (0.15.136) the wings are spread between the arms: with one gone, or both full (ArmsFull), they won't open
		if (!jump || !air || attached() || wingsTicks > 0 || wingsNeedRelease || !com.jaymospowers.core.wounds.LimbUse.usable(player, com.jaymospowers.core.wounds.LimbUse.BOTH_ARMS)
			|| com.jaymospowers.core.ArmsFull.both(player)) {
			jumpHeldAir = 0;
			return;
		}
		boolean fallenFarEnough = apexY - player.getY() > WINGS_MIN_DROP;
		if (++jumpHeldAir >= WINGS_HOLD_TICKS && fallenFarEnough) {
			wingsTicks = WebPower.WINGS_TICKS;
			wingsJumpReleased = false;
			jumpHeldAir = 0;
			flying = false;
			ClientPlayNetworking.send(new WebNet.Wings(true));
			play(player, SoundEvents.PHANTOM_FLAP, 0.8F, 1.5F);
			play(player, SoundEvents.FISHING_BOBBER_THROW, 0.7F, 1.2F);
		}
	}

	/** Gliding like an elytra: from how you actually moved last tick, vanilla's glide step, so walls and pitch play fair. */
	private void tickWings(LocalPlayer player) {
		// (wingsTicks only marks them open now: they never run out)
		// (or something taken up in both arms mid-glide: the wings are spread between them)
		if (player.onGround() || player.isInWater() || player.isInLava() || player.onClimbable() || com.jaymospowers.core.ArmsFull.both(player)) {
			foldWings();
			return;
		}
		Vec3 m = new Vec3(player.getX() - player.xo, player.getY() - player.yo, player.getZ() - player.zo);
		Vec3 look = player.getLookAngle();
		float lean = player.getXRot() * Mth.DEG_TO_RAD;
		double lookHorizontal = Math.sqrt(look.x * look.x + look.z * look.z);
		double moveHorizontal = m.horizontalDistance();
		double lift = Mth.square(Math.cos(lean));
		Input input = player.input.keyPresses;
		boolean brake = input.backward() || input.shift();
		if (brake != braking) {
			braking = brake;
			ClientPlayNetworking.send(new WebNet.WingsBrake(brake));
			if (brake) {
				play(player, SoundEvents.PHANTOM_FLAP, 0.7F, 0.9F);
			}
		}
		if (!brake) {
			diving = false;
		}
		brakeTicks = brake ? brakeTicks + 1 : 0;
		if (brake) {
			// flared: the wings stop flying you along and catch the air, bleeding the speed off (more and more as the
			// flare opens) and turning it into lift
			double flare = Math.min(1.0, brakeTicks / (double)BRAKE_EASE_IN);
			flare = flare * flare * (3.0 - 2.0 * flare);
			double before = m.horizontalDistance();
			double drag = Mth.lerp(flare, 1.0, BRAKE_DRAG);
			m = m.multiply(drag, 1.0, drag);
			double rise = diving ? 0.0 : (before - m.horizontalDistance()) * BRAKE_LIFT;
			// Shift + Jump: straight into the dive, without waiting to stop
			boolean quickDive = input.shift() && input.jump();
			if (!diving && (m.horizontalDistance() < DIVE_AT || quickDive)) {
				diving = true;
				play(player, SoundEvents.PHANTOM_FLAP, 0.6F, 0.6F);
			}
			if (diving) {
				// stopped dead: tip over and drop, head-first
				m = new Vec3(m.x * 0.5, Math.max(-DIVE_MAX_SPEED, (m.y - WINGS_GRAVITY) * 0.98), m.z * 0.5);
			} else {
				m = new Vec3(m.x, Math.min(BRAKE_MAX_RISE, m.y * 0.98 - WINGS_GRAVITY + rise), m.z);
				if (m.y < -BRAKE_SINK) {
					m = new Vec3(m.x, Mth.lerp(BRAKE_CATCH, m.y, -BRAKE_SINK), m.z);
				}
			}
		} else {
			m = m.add(0.0, WINGS_GRAVITY * (-1.0 + lift * 0.75), 0.0);
			if (m.y < 0.0 && lookHorizontal > 0.0) {
				// falling turns into forward speed
				double convert = m.y * -0.1 * lift;
				m = m.add(look.x * convert / lookHorizontal, convert, look.z * convert / lookHorizontal);
			}
			if (lean < 0.0F && lookHorizontal > 0.0) {
				// pulling up turns speed into height
				double convert = moveHorizontal * -Mth.sin(lean) * 0.04;
				m = m.add(-look.x * convert / lookHorizontal, convert * 3.2, -look.z * convert / lookHorizontal);
			}
			if (lookHorizontal > 0.0) {
				m = m.add((look.x / lookHorizontal * moveHorizontal - m.x) * 0.1, 0.0, (look.z / lookHorizontal * moveHorizontal - m.z) * 0.1);
			}
			m = m.multiply(0.99, 0.98, 0.99);
			// a wind lane between the buildings or over a cliff pushes the glide along it (WebWindLanes)
			m = windLanes.boost(player, m);
		}
		windLanes.tick(player);
		if (diving) {
			if (m.length() > DIVE_MAX_SPEED) {
				m = m.normalize().scale(DIVE_MAX_SPEED);
			}
			player.setDeltaMovement(m);
			if (player.tickCount % 3 == 0) {
				play(player, SoundEvents.ELYTRA_FLYING, (float)Math.min(0.5, 0.1 - m.y * 0.15), 1.0F);
			}
			return;
		}
		double topSpeed = WINGS_MAX_SPEED + windLanes.extra();
		if (m.length() > topSpeed) {
			m = m.normalize().scale(topSpeed);
		}
		player.setDeltaMovement(m);
		if (player.tickCount % 4 == 0) {
			play(player, SoundEvents.ELYTRA_FLYING, 0.08F, 1.6F);
		}
	}

	private void foldWings() {
		if (wingsTicks > 0) {
			wingsTicks = 0;
			braking = false;
			diving = false;
			// no cooldown, but let go of Jump and fall another couple of blocks before they open again
			wingsNeedRelease = true;
			apexY = player().getY();
			flying = true;
			ClientPlayNetworking.send(new WebNet.Wings(false));
		}
	}

	private void tickFlight(LocalPlayer player) {
		if (player.onGround() || player.isInWater() || player.isInLava() || player.isFallFlying() || player.onClimbable()) {
			flying = false;
			return;
		}
		Vec3 v = player.getDeltaMovement();
		Vec3 next = new Vec3(v.x / VANILLA_AIR_DRAG * FLIGHT_DRAG, v.y, v.z / VANILLA_AIR_DRAG * FLIGHT_DRAG);
		double speed = next.length();
		player.setDeltaMovement(speed > flightCap ? next.scale(flightCap / speed) : next);
		// a slingshot's extra speed bleeds back down to the normal cap
		flightCap = Math.max(momentum, flightCap * 0.99);
	}

	private void tickPull(LocalPlayer player) {
		WebNet.Pull pull = this.pull;
		// a fresh Jump press mid-zip is the spring: the zip carries on to the spot and kicks off the moment it arrives
		boolean jump = player.input.keyPresses.jump();
		if (jump && !pullJumpHeld) {
			springWanted = true;
		}
		pullJumpHeld = jump;
		pullTicks++;
		pullPeak = Math.max(pullPeak, player.getDeltaMovement().length());
		if (pull.keyed() && zipLetGo && !player.isShiftKeyDown() && !player.isInWater()) {
			// a tap, or let go: one hard tug (Sneak rides it all the way in, as ever). Until the line gets there, nothing pulls
			if (pullTicks > zipTravel) {
				zipTug(player, pull);
			}
			return;
		}
		Vec3 dest = pull.target();
		double arrive = 0.9;
		if (pull.entityId() >= 0) {
			Entity entity = player.level().getEntity(pull.entityId());
			if (entity == null || !entity.isAlive()) {
				finishPull(player, pull);
				return;
			}
			dest = entity.position();
			arrive = entity.getBbWidth() * 0.5 + 1.2;
		}
		Vec3 to = dest.subtract(player.position());
		double distance = to.length();
		if (player.position().distanceToSqr(lastPos) < 0.05 * 0.05 && pullTicks > 3) {
			stuckTicks++;
		} else {
			stuckTicks = 0;
		}
		lastPos = player.position();
		if (!pullLedge && smash.zipsThrough(player, pull)) {
			// aimed at a window: all the way in, and through it (WebSmashClient breaks the glass as the body gets there)
			Vec3 in = pull.anchor().subtract(player.getBoundingBox().getCenter());
			if (in.length() < WebSmashClient.ZIP_THROUGH) {
				this.pull = null;
				ClientPlayNetworking.send(new WebNet.Swing(WebNet.MAIN, false, Vec3.ZERO));
				double speed = Mth.clamp(pullPeak, 1.2, WebPower.ZIP_SPEED);
				player.setDeltaMovement(in.normalize().scale(speed));
				if (wingsTicks == 0) {
					flying = true;
					flightCap = Math.max(momentum, speed);
				}
				return;
			}
			if (pullTicks <= pull.maxTicks() && stuckTicks < 3 && !player.isInWater()) {
				player.setDeltaMovement(player.getDeltaMovement().lerp(in.normalize().scale(WebPower.ZIP_SPEED), ZIP_STEER));
				return;
			}
		}
		// gliding, a block zip is a boost: when its time is up (WebPower.GLIDE_ZIP_TICKS) it lets go with the kick up, wings out
		boolean flingOut = pull.entityId() < 0 && wingsTicks > 0 && pullTicks > pull.maxTicks() && !player.isInWater();
		if (!flingOut && (distance < arrive || pullTicks > pull.maxTicks() || stuckTicks >= 3 || player.isInWater())) {
			finishPull(player, pull);
			return;
		}
		// (Jump held through the zip carries it all the way in, to spring off the spot: WebSpring)
		if (flingOut || pull.entityId() < 0 && !pullLedge && distance < ZIP_RELEASE_DISTANCE && pullTicks > 2 && !player.isShiftKeyDown() && !jump && !springWanted) {
			// let go early: momentum carries on, with a kick up; a Jump press in the next few ticks still springs
			this.pull = null;
			spring.arrive(player, pull, pullPeak, false);
			Vec3 v = player.getDeltaMovement();
			player.setDeltaMovement(v.x, Math.max(v.y, 0.0) + ZIP_RELEASE_LIFT, v.z);
			play(player, SoundEvents.SLIME_SQUISH_SMALL, 0.5F, 1.8F);
			return;
		}
		// (a web from a shooter hauls a little harder)
		double haul = com.jaymospowers.power.web.WebShooters.nozzleLine(player, WebNet.MAIN) ? com.jaymospowers.power.web.WebShooters.PULL_SCALE : 1.0;
		double speed = Math.min(WebPower.ZIP_SPEED * haul, (0.35 + distance * 0.45) * haul);
		Vec3 v = player.getDeltaMovement().lerp(to.scale(speed / distance), ZIP_STEER);
		player.setDeltaMovement(v);
	}

	/** The tug: thrown toward where the zip's line is stuck, and off the line into free flight (see {@link #ZIP_TUG_BASE}). */
	private void zipTug(LocalPlayer player, WebNet.Pull pull) {
		this.pull = null;
		ClientPlayNetworking.send(new WebNet.Swing(WebNet.MAIN, false, Vec3.ZERO));
		Vec3 to = pull.anchor().add(0.0, pullLedge ? ZIP_TUG_OVER : 0.0, 0.0).subtract(player.position());
		double distance = to.length();
		if (distance < 1.0E-3) {
			return;
		}
		Vec3 dir = to.scale(1.0 / distance);
		double haul = com.jaymospowers.power.web.WebShooters.nozzleLine(player, WebNet.MAIN) ? com.jaymospowers.power.web.WebShooters.PULL_SCALE : 1.0;
		Vec3 before = player.getDeltaMovement();
		double along = before.dot(dir);
		double speed = Math.min(ZIP_TUG_TOP, Math.min(ZIP_TUG_MAX, ZIP_TUG_BASE + distance * ZIP_TUG_PER_BLOCK) * haul
			+ Math.max(0.0, along) * ZIP_TUG_CARRY);
		double lift = Math.min(ZIP_TUG_LIFT, player.getGravity() * 0.5 * distance / speed);
		Vec3 side = before.subtract(dir.scale(along)).multiply(ZIP_TUG_SIDE, 0.0, ZIP_TUG_SIDE);
		Vec3 v = dir.scale(speed).add(side).add(0.0, lift, 0.0);
		if (player.onGround()) {
			v = new Vec3(v.x, Math.max(v.y, ZIP_TUG_HOP), v.z);
			// off the ground now, or its friction eats half of the first tick
			player.setOnGround(false);
		}
		player.setDeltaMovement(v);
		if (wingsTicks == 0) {
			flying = true;
			flightCap = Math.max(momentum, v.length());
			tricks.released(player);
		}
		play(player, SoundEvents.LEAD_BREAK, 0.6F, 1.6F);
		play(player, SoundEvents.PLAYER_ATTACK_SWEEP, 0.5F, 1.4F);
		puff(player, player.position().add(0.0, 1.0, 0.0), 6);
	}

	private void finishPull(LocalPlayer player, WebNet.Pull pull) {
		this.pull = null;
		// Jump held as it arrives kicks off the spot at once; a press in the next few ticks does too (WebSpring)
		Vec3 sprung = spring.arrive(player, pull, pullPeak, player.input.keyPresses.jump() || springWanted);
		if (sprung != null) {
			springOff(player, sprung);
			return;
		}
		Direction face = pull.face() >= 0 && pull.face() < Direction.values().length ? Direction.values()[pull.face()] : null;
		Vec3 v = player.getDeltaMovement();
		Vec3 thrown = WebLedge.launch(player, pull);
		if (thrown != null) {
			// a ledge: thrown up and over the lip, high enough for the wings to open
			player.setDeltaMovement(thrown);
			play(player, SoundEvents.SLIME_SQUISH_SMALL, 0.7F, 1.2F);
			puff(player, player.position().add(0.0, 1.0, 0.0), 6);
			return;
		}
		if (face != null && face.getAxis().isHorizontal()) {
			// perch: hop up and onto the ledge above the hit point, if there's one within reach
			BlockPos wall = BlockPos.containing(pull.anchor().subtract(face.getUnitVec3().scale(0.05)));
			double hop = 0.42;
			for (int k = 1; k <= 3; k++) {
				BlockPos top = wall.above(k);
				if (free(player, top) && free(player, top.above())) {
					double height = top.getY() - player.getY() + 0.2;
					hop = Math.max(0.42, Math.min(0.95, Math.sqrt(2.0 * 0.08 * Math.max(0.0, height)) + 0.08));
					break;
				}
			}
			Vec3 into = face.getUnitVec3().scale(-PERCH_FORWARD);
			player.setDeltaMovement(into.x, hop, into.z);
		} else if (face == Direction.UP) {
			player.setDeltaMovement(v.x * 0.3, 0.25, v.z * 0.3);
		} else {
			player.setDeltaMovement(v.scale(0.4).add(0.0, 0.2, 0.0));
		}
		play(player, SoundEvents.SLIME_SQUISH_SMALL, 0.5F, 1.5F);
	}

	/** The kick off the end of a zip ({@link WebSpring}): off with its speed, still in the swing's free flight, and a flip if it's fast enough. */
	private void springOff(LocalPlayer player, Vec3 velocity) {
		player.setDeltaMovement(velocity);
		flying = true;
		flightCap = Math.max(momentum, velocity.length());
		play(player, SoundEvents.SLIME_JUMP, 0.8F, 1.3F);
		play(player, SoundEvents.PLAYER_ATTACK_SWEEP, 0.5F, 1.5F);
		puff(player, player.position().add(0.0, 1.0, 0.0), 6);
		tricks.released(player);
	}

	/** Flung off a webline you were standing on ({@link WebLineRideClient}): free flight with the fling's speed. */
	void flung(LocalPlayer player, Vec3 velocity) {
		player.setDeltaMovement(velocity);
		flying = true;
		flightCap = Math.max(MAX_SPEED, velocity.length());
		for (Strand strand : strands) {
			strand.keyHeld = false;
		}
		swingLockout = SLING_LOCKOUT;
		tricks.released(player);
	}

	private static boolean free(LocalPlayer player, BlockPos pos) {
		return player.level().getBlockState(pos).getCollisionShape(player.level(), pos).isEmpty();
	}

	private Vec3 cap(Vec3 v) {
		double speed = v.length();
		double limit = loop.active() ? Math.max(momentum, MAX_SPEED) : momentum;
		return speed > limit ? v.scale(limit / speed) : v;
	}

	private static double rnd(LocalPlayer player) {
		return player.getRandom().nextDouble() - 0.5;
	}

	static void play(LocalPlayer player, SoundEvent sound, float volume, float pitch) {
		player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch, false);
	}

	private static void puff(LocalPlayer player, Vec3 at, int count) {
		for (int i = 0; i < count; i++) {
			player.level().addParticle(ParticleTypes.ITEM_COBWEB, at.x, at.y, at.z, rnd(player) * 0.05, rnd(player) * 0.05, rnd(player) * 0.05);
		}
	}

	/**
	 * How much slack (blocks: rope out, less the distance it spans) the local player's swing web from {@code hand} has;
	 * negative when it's stretched past its length. 0 when there's none out.
	 */
	double slack(int hand) {
		Strand strand = strands[hand];
		LocalPlayer player = Minecraft.getInstance().player;
		if (!strand.attached || strand.travel > 0 || player == null) {
			return 0.0;
		}
		double distance = strand.hold().distanceTo(player.position().add(0.0, ROPE_HEIGHT, 0.0));
		return shownRope(strand, distance) - distance;
	}

	/**
	 * (0.11.34) The length of the line's last stretch as it's drawn: its rope, but while a slingshot is drawn both lines pull in from their
	 * slack to {@link #SLING_STRETCH} past taut at a full draw. Only how they look (and what everyone else is sent).
	 */
	private double shownRope(Strand strand, double distance) {
		return slinging ? Mth.lerp(slingDraw, strand.free(), distance - SLING_STRETCH) : strand.free();
	}

	/** Where the local player's own web from {@code hand} currently ends, or null. Zips and yanks come from the main hand. */
	@Nullable Vec3 lineEnd(int hand, float partialTick) {
		if (strands[hand].attached) {
			Strand strand = strands[hand];
			if (strand.entityId >= 0) {
				// stuck to something moving: drawn to where it is this frame
				Minecraft minecraft = Minecraft.getInstance();
				Entity entity = minecraft.level == null ? null : minecraft.level.getEntity(strand.entityId);
				if (entity != null) {
					return entity.getPosition(partialTick).add(0.0, entity.getBbHeight() * 0.5, 0.0);
				}
			}
			return strand.anchor;
		}
		WebNet.Pull pull = this.pull;
		if (pull != null && hand == WebNet.MAIN) {
			if (pull.entityId() >= 0) {
				Minecraft minecraft = Minecraft.getInstance();
				Entity entity = minecraft.level == null ? null : minecraft.level.getEntity(pull.entityId());
				if (entity != null) {
					return entity.getPosition(partialTick).add(0.0, entity.getBbHeight() * 0.5, 0.0);
				}
			}
			return pull.anchor();
		}
		return null;
	}
}
