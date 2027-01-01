package com.jaymospowers.client.power.web;

import com.jaymospowers.client.hud.HudStyle;
import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.core.Fate;
import com.jaymospowers.power.web.WebNet;
import com.jaymospowers.power.web.WebPose;
import com.jaymospowers.power.web.WebPower;
import com.jaymospowers.power.web.WebStamina;
import com.jaymospowers.power.web.WebStrainClimb;
import com.jaymospowers.power.web.WebSymbiote;
import com.jaymospowers.power.web.WebSymbioteState;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The symbiote and the ascended form, client side: the radial menu key (X), Wall Crawl movement (player motion is
 * client-authoritative), being steered by a takeover, the sidestep nudges, the black suit's render state, and
 * Spider-Sense's red outlines.
 */
public final class WebSymbioteClient {
	/** Whether a player's render state should get the black suit layer. */
	public static final RenderStateDataKey<Boolean> SUIT = RenderStateDataKey.create(() -> "jaymospowers:web_symbiote_suit");
	/** Intermediary Living Armor growth (0-1) when tendrils/armor are up before the towering Big Suit. */
	public static final RenderStateDataKey<Float> INTERMEDIARY = RenderStateDataKey.create(() -> "jaymospowers:web_symbiote_intermediary");
	/** Living Armor's tendrils on this player: how grown (0-1), how far into a lash (0-1), and a clock for the sway. */
	public static final RenderStateDataKey<Tendrils> TENDRILS = RenderStateDataKey.create(() -> "jaymospowers:web_symbiote_tendrils");
	/** (0.15.152) The big body worn with its tendrils drawn in (BULK without WebSymbioteState.TENDRILS): upright, no beast, no tendrils. */
	public static final RenderStateDataKey<Boolean> TENDRILS_IN = RenderStateDataKey.create(() -> "jaymospowers:web_symbiote_tendrils_in");
	/** (0.15.152) Ticks since its tendrils began flailing at a hit (WebSymbiote.FLAIL), partial ticks included; null when they aren't. */
	public static final RenderStateDataKey<Float> FLAIL = RenderStateDataKey.create(() -> "jaymospowers:web_symbiote_flail");
	/**
	 * The tendrils drawing back in (Wall Crawl or Living Armor ending), as the suit comes off: how far along (0-1). They
	 * pour back over the body, coiling round it, then unwind into the chest (see WebSuitWrapLayer).
	 */
	public static final RenderStateDataKey<Float> RETRACT = RenderStateDataKey.create(() -> "jaymospowers:web_symbiote_retract");

	/**
	 * @param strike   how far through a strike (0-1), or -1
	 * @param aimYaw   where the strike goes, relative to the body (radians, + to the wearer's right, as Minecraft's yaw turns)
	 * @param aimPitch and how high (radians, + up)
	 * @param side     which side's tendrils strike (+1 left, -1 right)
	 */
	/** {@code held}: bit 1, the right shoulder's tendril is holding something (drawn reaching out instead); bit 2, the left's. */
	/** {@code armor}: Living Armor's (it hunches, swells); otherwise only the tendrils, out on their own for a moment. */
	/** {@code heavy}: the strike swings held debris (slower, further); {@code variant}: a slam or a swipe (see WebSymbiote.STRIKE_SLAM). */
	/** {@code firstPerson}: your own, drawn in first person (by First-person Model, or next to the hands): they reach further forward. */
	/** {@code combo}: a tendril combo (WebTendrilCombos.CLAP, CRUSH, SHATTER, THRASH, BARRAGE; -1 none): {@code strike} is then how far through it. */
	/** {@code rear}, {@code hit}: the shares of {@code strike} where it stops rearing and where it lands. */
	/** {@code feral}: how wild it still is (1 a fresh bond, 0 a full one): twitchier, restless tendrils. */
	public record Tendrils(float growth, float time, float strike, float aimYaw, float aimPitch, float side, float run, int held, boolean armor,
		int wall, float wallYaw, float wallPitch, boolean heavy, int variant, boolean firstPerson, int combo, float rear, float hit, float feral,
		float roar, float @org.jspecify.annotations.Nullable [] tethers, float @org.jspecify.annotations.Nullable [] legs) {
		/** {@code wall}: 0 none, 1 reaching for a wall (aimed by wallYaw/wallPitch), 2 fanned back into it. */
		/** {@code roar}: how far through a roar (0-1), or -1: they flail, then fling out wide. */
		/** {@code tethers}: hung off a wall, per tendril (yaw, pitch against the body, then its reach in blocks; 0 for a free one). */
		/** {@code legs}: walking you up a wall (see {@link WebTendrilWalk#legs}), per tendril: its chord and the way it bows. */

		/** The same, drawn from your own eyes. */
		public Tendrils inFirstPerson() {
			return new Tendrils(growth, time, strike, aimYaw, aimPitch, side, run, held, armor, wall, wallYaw, wallPitch, heavy, variant, true, combo,
				rear, hit, feral, roar, tethers, legs);
		}
	}
	/** Ticks into a meal (partial ticks included), for the maw. */
	public static final RenderStateDataKey<Float> EATING = RenderStateDataKey.create(() -> "jaymospowers:web_symbiote_eating");
	/** Which meal this is (when it started), so each bite's size is random but the same for everyone. */
	/** The big body rearing up for a slam: how far (0-1), for the overhead stance. */
	public static final RenderStateDataKey<Float> SLAM = RenderStateDataKey.create(() -> "jaymospowers:web_slam");
	/** The suit's charged jump coiling: how far (0-1), for the crouch. */
	public static final RenderStateDataKey<Float> CHARGE = RenderStateDataKey.create(() -> "jaymospowers:web_charge");
	/** Smoothed per wearer: how far into the gallop (0 standing/walking, 1 all fours), and when each started coiling. */
	private static final class Run {
		float value;
		long at;
	}

	private static final java.util.Map<Integer, Run> RUN = new java.util.HashMap<>();
	private static final java.util.Map<Integer, Long> COILING = new java.util.HashMap<>();

	/** This wearer's gallop blend right now (eased in and out over a few frames). */
	public static float run(Entity entity) {
		Run run = RUN.get(entity.getId());
		return run == null ? 0.0F : run.value;
	}

	private static float smoothRun(Player player) {
		float target = player.isSprinting() && player.onGround() ? 1.0F : 0.0F;
		long now = System.nanoTime();
		Run run = RUN.computeIfAbsent(player.getId(), id -> {
			Run fresh = new Run();
			fresh.value = target;
			fresh.at = now;
			return fresh;
		});
		float seconds = Math.min(0.25F, (now - run.at) / 1.0E9F);
		run.at = now;
		// about a quarter of a second to drop onto all fours, a little longer to come back up
		float rate = target > run.value ? 5.0F : 3.5F;
		run.value += (target - run.value) * Math.min(1.0F, seconds * rate);
		if (RUN.size() > 64) {
			RUN.keySet().removeIf(id -> id != player.getId() && player.level().getEntity(id) == null);
		}
		return run.value;
	}

	/** How wild the bond still is (1 a fresh bond, 0 a full one), for the veins on a feral suit. */
	public static final RenderStateDataKey<Float> FERAL = RenderStateDataKey.create(() -> "jaymospowers:web_symbiote_feral");
	/** Ticks into a Spike Burst (or the roar's own, from just before it lands), for the spikes out of the whole body. */
	public static final RenderStateDataKey<Float> SPIKES = RenderStateDataKey.create(() -> "jaymospowers:web_symbiote_spikes");
	/** How far through a roar (0-1), for the maw thrown open. */
	public static final RenderStateDataKey<Float> ROAR = RenderStateDataKey.create(() -> "jaymospowers:web_symbiote_roar");
	/** Ticks into a curious stare (the head swollen, staring), for the maw. */
	/** Ticks into a maw counter (WebCounter: Jaw Snap, Maul, Maw Roar, Drag to the Jaws), with its kind. */
	public static final RenderStateDataKey<float[]> COUNTER_MAW = RenderStateDataKey.create(() -> "jaymospowers:web_counter_maw");
	public static final RenderStateDataKey<Float> STARE = RenderStateDataKey.create(() -> "jaymospowers:web_symbiote_stare");
	/** How long the meal's carry in takes (ticks), for the maw. */
	public static final RenderStateDataKey<Integer> MEAL_REACH = RenderStateDataKey.create(() -> "jaymospowers:web_symbiote_meal_reach");
	/** A two-bite meal (cow-sized), for the maw. */
	public static final RenderStateDataKey<Boolean> MEAL_BIG = RenderStateDataKey.create(() -> "jaymospowers:web_symbiote_meal_big");

	/** Player entity id → game time their Living Armor came up (for the tendrils' growth). */
	private static final java.util.Map<Integer, Long> ARMOR_SINCE = new java.util.HashMap<>();
	/** Player entity id → how grown their tendrils last were, and when they began drawing back in after the armour dropped. */
	private static final java.util.Map<Integer, Float> LAST_GROWTH = new java.util.HashMap<>();
	private static final java.util.Map<Integer, Long> WITHDRAW = new java.util.HashMap<>();
	/** Ticks for fully grown tendrils to sink back into the body when Living Armor ends (the growth, run backwards). */
	static final float WITHDRAW_TICKS = 40.0F;
	/** Roaring, the tendrils burst out to full size this fast (ticks). */
	static final float ROAR_GROW_TICKS = 8.0F;

	// ===== wall crawl ===============================================================================================
	/**
	 * Wall Crawl (0.8.6): you don't float, the tendrils drag you. One reaches {@code CLIMB_REACH} blocks ahead along the
	 * wall (or ceiling) the way you're going, takes {@code CLIMB_REACH_TICKS} to bite in (you hang, sagging a touch),
	 * then hauls you there for at most {@code CLIMB_PULL_TICKS}: {@code CLIMB_PULL_STEER} of the gap a tick, never faster
	 * than {@code CLIMB_PULL_MAX}, stopping {@code CLIMB_SHORT} short (the cord taut). Then the other side's reaches on.
	 */
	static final double CLIMB_REACH = 2.3, CLIMB_PULL_STEER = 0.32, CLIMB_PULL_MAX = 0.42, CLIMB_SHORT = 0.45, CLIMB_ARRIVE = 0.25;
	static final int CLIMB_REACH_TICKS = 3, CLIMB_PULL_TICKS = 9;
	/**
	 * The free climb: you stay on while a wall is within {@code CLIMB_NEAR} blocks of your sides (or a ceiling of your head)
	 * and the strain's holds are in reach (WebStrainClimb); pushing forward into a wall adds {@code CLIMB_UP_PUSH} of up.
	 * Too tired, each walking tendril that has let go slows the haul by a share of {@code SLIP_SLOW} and slides you down a
	 * share of {@code SLIP_SLIDE} a tick (all of them, near enough: the last one holding).
	 */
	static final double CLIMB_NEAR = 1.0, CLIMB_UP_PUSH = 0.8, SLIP_SLOW = 0.88, SLIP_SLIDE = 0.14;
	/** While a tendril reaches: you sag this much a tick; and you hang this far out from the wall. */
	static final double CLIMB_SAG = -0.03, CLIMB_OFF_WALL = 0.4;
	/** Pressed up into a ceiling this hard each tick to stay stuck. */
	static final double CEILING_PRESS = 0.1;
	/**
	 * Off the wall, Wall Crawl carries you on four tendrils (Doctor Octopus style, see WebTendrilWalk): held up
	 * {@code STRIDE_HEIGHT} blocks off the ground (eased there at {@code STRIDE_LIFT} of the gap a tick), walked along at
	 * {@code STRIDE_SPEED} ({@code STRIDE_SPRINT} sprinting), the grip taking {@code STRIDE_GRIP} of the change a tick.
	 * Jump climbs and Sneak lowers at {@code STRIDE_CLIMB}; climbing needs {@code STRIDE_RISE_ANCHORS} ways to grab, and
	 * with nothing to grab within reach you fall. Sneak on the ground stands you on your own feet.
	 */
	static final double STRIDE_HEIGHT = 1.2, STRIDE_LIFT = 0.3, STRIDE_SPEED = 0.2, STRIDE_SPRINT = 0.3, STRIDE_GRIP = 0.35;
	static final double STRIDE_CLIMB = 0.22;
	/**
	 * Sneak against a wall with Wall Crawl on: the tendrils slam straight into it, no reaching first. You're thrown at the
	 * wall ({@code LATCH_SLAM} blocks/tick), lifted off the ground ({@code LATCH_LIFT}) and pinned there for
	 * {@code LATCH_HOLD_TICKS} before the keys move you again.
	 */
	static final double LATCH_SLAM = 0.35, LATCH_LIFT = 0.3;
	static final int LATCH_HOLD_TICKS = 8;
	/**
	 * The same under a ceiling: one within {@code CEILING_LATCH_REACH} blocks over your head ({@code CEILING_LATCH_GROUND}
	 * standing on the ground) and you're yanked up into it, {@code CEILING_SLAM_EXTRA} faster against gravity. By a wall,
	 * the ceiling wins only looking up more than {@code CEILING_LATCH_LOOK} degrees.
	 */
	static final double CEILING_LATCH_REACH = 1.8, CEILING_LATCH_GROUND = 0.9, CEILING_SLAM_EXTRA = 0.15;
	static final float CEILING_LATCH_LOOK = 30.0F;
	static final int STRIDE_RISE_ANCHORS = 4;
	/**
	 * Wall Crawl and the suit's charged leap: holding Jump while the tendrils carry you coils them, sinking you to
	 * {@code STRIDE_COIL} of your stride height; let go and they fling you (the charged leap), leaving you to fly for
	 * {@code LEAP_GRACE_TICKS} before they take hold again.
	 */
	static final double STRIDE_COIL = 0.55;
	static final int LEAP_GRACE_TICKS = 8;
	/** Climbing off the top of a wall: a little hop forward onto the ledge. */
	static final double LEDGE_HOP = 0.35;
	static final double LEDGE_FORWARD = 0.18;
	/**
	 * (0.16.2) Up a wall it bounds on all fours (Andy: "aggressively slamming the wall, cracking with every impact ...
	 * weightily bounding itself up the wall"; WebClimbPose draws it). A tendril bites {@code BOUND_REACH} blocks up the
	 * wall ({@code BOUND_REACH_BIG} in the big suit) and the body gathers under it for {@code BOUND_GATHER} ticks
	 * ({@code BOUND_GATHER_BIG}), sinking {@code BOUND_SINK} a tick; then it heaves up at {@code BOUND_HEAVE} blocks/tick
	 * ({@code BOUND_HEAVE_BIG}), losing {@code BOUND_HEAVE_DECAY} of that each tick (never under {@code BOUND_HEAVE_FLOOR}
	 * of it), for at most {@code BOUND_HEAVE_TICKS}; arriving, the hands and feet slam into the wall (WebNet.ClimbSlam:
	 * the server cracks it under them for everyone) and hold there {@code BOUND_SLAM_TICKS} ({@code BOUND_SLAM_TICKS_BIG})
	 * before the next bound, your screen jolting {@code BOUND_SLAM_SHAKE} ({@code BOUND_SLAM_SHAKE_BIG}). The average
	 * climb is about what the old smooth haul was. Sideways along a wall, down it and on ceilings the tendrils drag you
	 * as before ({@code CLIMB_REACH}).
	 */
	static final double BOUND_REACH = 2.6, BOUND_REACH_BIG = 3.4, BOUND_SINK = -0.02;
	static final int BOUND_GATHER = 4, BOUND_GATHER_BIG = 6;
	static final double BOUND_HEAVE = 0.55, BOUND_HEAVE_BIG = 0.7, BOUND_HEAVE_DECAY = 0.15, BOUND_HEAVE_FLOOR = 0.4;
	static final int BOUND_HEAVE_TICKS = 8, BOUND_SLAM_TICKS = 2, BOUND_SLAM_TICKS_BIG = 3;
	static final float BOUND_SLAM_SHAKE = 0.25F, BOUND_SLAM_SHAKE_BIG = 0.45F;
	// ===== takeover ================================================================================================
	/**
	 * How fast it drags you (blocks/tick): flat out, sprinting, chasing, hunting or running, hungry or not (0.13.23: it
	 * never ambles); only a touch slower ({@code WALK_SPEED}, still past a sprint) round tight corners, up steps and at
	 * edges. And how hard it wrenches your view around (0..1 per tick).
	 */
	static final double TAKEOVER_SPEED = 0.38, WALK_SPEED = 0.3;
	/**
	 * (0.13.23) Its target not on your client yet (a sightseeing marker only just placed) or for a moment out of sight:
	 * it keeps driving along the way it has for up to {@code TAKEOVER_LOST_GRACE} ticks rather than letting you go (and
	 * standing there). Chasing something more than {@code BOUND_CHASE_RANGE} blocks off, it bounds along the way at it.
	 */
	static final int TAKEOVER_LOST_GRACE = 40;
	static final double BOUND_CHASE_RANGE = 8.0;
	static final float TAKEOVER_TURN = 0.35F;
	/** Running: this much faster than the chase, and the view swings round this hard. */
	static final double FLEE_SPEED_SCALE = 1.2;
	static final float FLEE_TURN = 0.5F;
	/**
	 * However it's steering, your view is dragged round to the way you're being carried (moving faster than
	 * {@code VIEW_MIN_SPEED} b/t): {@code VIEW_DRAG} of the gap a tick. You can still fight it with the mouse, but look
	 * more than {@code VIEW_TEAR_ANGLE} degrees away and it tears the view back ({@code VIEW_TEAR} of the gap, with a
	 * jolt, at most once every {@code VIEW_TEAR_EVERY} ticks).
	 */
	static final double VIEW_MIN_SPEED = 0.06;
	static final float VIEW_DRAG = 0.2F, VIEW_TEAR_ANGLE = 40.0F, VIEW_TEAR = 0.75F, VIEW_TEAR_SHAKE = 1.2F;
	static final int VIEW_TEAR_EVERY = 12;
	/** A waypoint counts as reached this close (blocks, horizontally; tighter at a corner) and this close in height. */
	static final double WAYPOINT_REACH = 0.7, CORNER_REACH = 0.45, WAYPOINT_REACH_Y = 1.2;
	/** It skips ahead to a later waypoint (up to this many) if you're already that close to it. */
	static final int WAYPOINT_SKIP = 2;
	/** A corner (the way turns by more than acos of this) slows it to a walk, from this far out (blocks). */
	static final double CORNER_COS = 0.7, CORNER_SLOW_RANGE = 1.2;
	/** It hops (a plain jump, never the suit's charged leap) for a waypoint this much higher than your feet (blocks), from this close. */
	static final double STEP_JUMP = 0.4, STEP_JUMP_RANGE = 1.6, JUMP_SPEED = 0.42;
	/**
	 * A waypoint more than {@code LEAP_MIN_RISE} above your feet (blocks) is a ledge: it walks to its foot (within
	 * {@code LEAP_START_RANGE}), coils only as much charge as the height needs (see {@link com.jaymospowers.power.web.WebLeap},
	 * never more than its {@code TAKEOVER_MAX_CHARGE}), holding still but for {@code LEAP_HOLD} of its speed a tick, and
	 * leaps, nudged on over the edge at {@code LEAP_FORWARD} (blocks/tick).
	 */
	static final double LEAP_MIN_RISE = 1.4, LEAP_START_RANGE = 1.3, LEAP_HOLD = 0.3, LEAP_FORWARD = 0.12;
	/** A coil's squelch every this many ticks. */
	static final int LEAP_SOUND_EVERY = 6;
	/**
	 * Bounding: getting you away (running for its life, a sightseeing or climate walk) it leaps the way ahead, at most
	 * once every {@code BOUND_EVERY} ticks after a landing: to the waypoint furthest on, {@code BOUND_MIN_RANGE} to
	 * {@code BOUND_MAX_RANGE} blocks off, that one clear arc reaches. Any takeover leaps where the walk is
	 * {@code BOUND_SHORTCUT} times longer than the arc (round a gap or a drop) or wades through water. Nothing to leap
	 * to, it looks again {@code BOUND_RETRY} later. It coils {@code BOUND_COIL_TICKS} (crouched, for everyone to see),
	 * then flies at {@code BOUND_MAX_SPEED} over the ground at most, with the charge (up to the ledge leap's
	 * {@link com.jaymospowers.power.web.WebLeap#TAKEOVER_MAX_CHARGE}) that lands it there with the least arc, never
	 * falling more than {@code BOUND_SAFE_FALL} from the top of it (no fall damage) and clearing the landing by
	 * {@code BOUND_CLEAR}. Past {@code BOUND_SLACK} ticks over the planned flight it lets the fall take over.
	 */
	static final int BOUND_EVERY = 30, BOUND_RETRY = 5, BOUND_COIL_TICKS = 4, BOUND_SLACK = 10;
	static final double BOUND_MIN_RANGE = 4.0, BOUND_MAX_RANGE = 12.0, BOUND_MAX_SPEED = 1.0;
	static final double BOUND_SHORTCUT = 1.5, BOUND_SAFE_FALL = 2.5, BOUND_CLEAR = 0.4;
	static final float BOUND_CHARGE_STEP = 0.05F;
	/**
	 * Stuck (moved less than {@code BOUND_STUCK_MOVE} in {@code BOUND_STUCK_TICKS} on its way, before the server gives
	 * up and rips): it leaps for any waypoint ahead it can reach from {@code BOUND_STUCK_RANGE} blocks; nothing, and it
	 * hops up {@code BOUND_HOP_RISE} blocks nudged on at {@code LEAP_FORWARD} (straight up if that would land it nowhere
	 * safe, within {@code BOUND_HOP_DROP}). Not while it's this close to what it's after ({@code BOUND_STUCK_NEAR}).
	 */
	static final int BOUND_STUCK_TICKS = 10;
	/** (0.15.69) Near its prey only counts as getting somewhere this close in height (blocks), and in sight. */
	static final double BOUND_STUCK_NEAR_Y = 1.5;
	/**
	 * (0.15.69) Andy: "it honestly shouldnt stop moving at all unless it is trying to feed". At its prey it circles it
	 * ({@code TAKEOVER_CIRCLE} blocks/tick sideways, turning about every {@code TAKEOVER_CIRCLE_TICKS}); against a wall
	 * with no way round, the tendrils climb it ({@link #FLEE_CLIMB}); with no path at all it keeps on the way it faces.
	 */
	static final double TAKEOVER_CIRCLE = 0.14;
	static final int TAKEOVER_CIRCLE_TICKS = 40;
	static final double BOUND_STUCK_MOVE = 0.6, BOUND_STUCK_RANGE = 1.5, BOUND_HOP_RISE = 2.0, BOUND_HOP_DROP = 3.0, BOUND_STUCK_NEAR = 3.0;
	/** Your screen: a leap kicks your view on (degrees, ticks), its landing jolts it, and a zip's cord lifts you off your feet (blocks/tick). */
	static final float BOUND_SHAKE = 0.5F, BOUND_LAND_SHAKE = 0.3F, LEDGE_LEAP_SHAKE = 0.35F;
	static final int BOUND_SHAKE_TICKS = 8;
	static final double ZIP_LIFT = 0.3;
	/** Edge guard: it looks this many ticks of movement ahead for ground within this drop, else it creeps. */
	static final double LEDGE_LOOK_TICKS = 3.0, LEDGE_DROP = 1.1, LEDGE_CREEP = 0.25;
	/** Swimming up along a path (or toward it), per tick. */
	static final double SWIM_UP = 0.06, FLEE_SWIM_UP = 0.08;
	/** Fleeing into a wall: the tendrils haul you up it at this speed (blocks/tick) instead of running into it. */
	static final double FLEE_CLIMB = 0.3;
	/** Close enough to its prey to stop walking (blocks, horizontally). */
	static final double TAKEOVER_STOP = 1.5;
	/** Held still while the tendrils rip: horizontal speed kept per tick. */
	static final double RIP_HOLD = 0.5;
	/**
	 * A waypoint more than {@code GAP_SPAN} blocks across from the one before it is a gap the server planned a jump over:
	 * it bounds there at once ({@link #startBound}). The red one's pounce takes in a prey this close in height
	 * ({@code POUNCE_MAX_DY} blocks).
	 */
	static final double GAP_SPAN = 1.5, POUNCE_MAX_DY = 1.5;
	/** When a gap's bound may next be tried (player tick), and when the red one last pounced. */
	private static int gapRetryAt, pounceAt = -1000;
	/** The straight-line fallback: how far ahead it looks for a way (blocks), and the turns it tries, nearest first (degrees). */
	private static final double TAKEOVER_LOOK = 0.7;
	private static final float[] TAKEOVER_DETOURS = {0.0F, 30.0F, -30.0F, 60.0F, -60.0F, 90.0F, -90.0F, 125.0F, -125.0F};
	// ===== spider-sense ============================================================================================
	/** Red outline colour, and how long a server threat list stays good without a refresh. */
	static final int SENSE_COLOR = 0xFFE02424;
	static final int SENSE_STALE_TICKS = 30;
	// ===============================================================================================================

	/** Hold X at least this many ticks in suit/Living Armor to open the radial menu; a shorter tap cycles weapon arms. */
	private static final int ARM_TAP_TICKS = 5;
	private static int menuHoldTicks;
	private static boolean menuOpened;
	static KeyMapping menuKey;

	private static boolean wallClinging;
	private static boolean ceilingClinging;
	/** The climb: which side's tendril bit last, where (null: none), the way it pulls, whether it bit the top of a ledge, and ticks since it reached out. */
	private static int climbHand;
	private static @org.jspecify.annotations.Nullable Vec3 climbAt;
	private static Vec3 climbWant = Vec3.ZERO;
	private static boolean climbLedge;
	private static int climbPhase;
	private static boolean climbSent;
	/** The way the face the tendril last bit faces (out of it), or null: the free climb's surface when you're off it or round a corner. */
	private static @org.jspecify.annotations.Nullable Vec3 climbFace;
	/** This climb's pace: the strain's, slowed by the tendrils that have let go (WebStamina.SLIP). */
	private static double pace = 1.0;
	/** The last walking tendril let go: no climbing, and no tendrils to carry you, until you're back on your feet. */
	private static boolean fellTired;
	/** (0.16.2) This reach is a bound up a wall; its slam has landed; and how many more ticks the four hold the wall after it. */
	private static boolean bounding, slammed;
	private static int slamHold;
	/** Sneak last tick (to catch the press), and how many more ticks a slammed-in latch pins you. */
	private static boolean sneakWas;
	/** Ticks left after a charged leap off the walking tendrils before Wall Crawl takes hold again. */
	private static int leapGrace;

	/** Wall Crawl's tendrils are holding you up (so a charged leap can be let go from them, as from the ground). */
	static boolean launchable(LocalPlayer player) {
		return WebSymbiote.crawlTendrils(player) && !wallClinging && !ceilingClinging && WebTendrilWalk.striding(player);
	}

	/** A charged leap just went off: the tendrils let go for a moment. */
	static void leapt() {
		leapGrace = LEAP_GRACE_TICKS;
	}
	private static int latchHold;
	/** Keys pressed against a takeover's hold: last tick's movement keys (for presses), the last tick one was sent, and a local tally for the meter. */
	private static Input heldKeys = Input.EMPTY;
	private static int struggleTick = -1;
	private static float struggleMeter;
	private static final boolean[] powerKeysWere = new boolean[8];
	private static int takeoverTicks;
	private static int takeoverTarget = -1;
	/** It's fighting you for the suit as you take it off (WebNet.Peel): ticks left, and the presses that win it. */
	private static int peelTicks;
	private static int peelNeeded;
	/** Running from {@code takeoverTarget}, not at it. */
	private static boolean takeoverFlee;
	/** The server's way for the takeover (see WebNet.TakeoverPath): the mode, the waypoints (feet, centred), the next one, and the block being torn out. */
	private static int pathMode = WebNet.TakeoverPath.FALLBACK;
	private static java.util.List<Vec3> pathNodes = java.util.List.of();
	private static int pathIndex;
	private static net.minecraft.core.BlockPos ripFocus = net.minecraft.core.BlockPos.ZERO;
	/** A takeover's leap: ticks coiled (-1 none), ticks it coils for, the charge it leaps with; and whether this tick touched it. */
	private static int leapCoil = -1;
	/** An escape leap after a meal: ticks coiled (-1 none), and the way it leaps (flat; zero: straight up). */
	private static int escapeCoil = -1;
	/**
	 * (0.15.69) You went down and it got you up (WebSymbioteRescue): ticks since it took the legs (-1: it hasn't). It coils
	 * {@code RESCUE_COIL} ticks and leaps as high as it can ({@code RESCUE_LEAP} x a full charge's lift), then holds the
	 * controls (the zip is the server's) until the server hands them back, or {@code RESCUE_MAX} at most.
	 */
	private static int rescueTicks = -1;
	static final int RESCUE_COIL = 10, RESCUE_MAX = 260;
	static final double RESCUE_LEAP = 1.3;
	private static Vec3 escapeDir = Vec3.ZERO;
	/** How long past a full coil it waits for footing before it gives the leap up. */
	private static final int ESCAPE_GROUND_WAIT = 40;
	private static int leapTicks;
	private static float leapCharge;
	private static boolean leapTouched;
	/**
	 * A bound (see {@link #BOUND_EVERY}): ticks coiled (-1 none), ticks in the air (-1 none), the plan, and the tick it
	 * may bound again. Where it last moved from (for the stuck check), and
	 * whether a zip's cord had you last tick.
	 */
	private static int boundCoil = -1;
	private static int boundFlight = -1;
	private static @org.jspecify.annotations.Nullable Bound bound;
	private static int boundReadyAt;
	private static Vec3 stuckPos = Vec3.ZERO;
	private static int stuckSince;
	private static boolean zipped;

	/** A planned leap: the speed over the ground (flat), up, the ticks to the landing, and where it lands (feet). */
	private record Bound(Vec3 across, double up, int ticks, @org.jspecify.annotations.Nullable Vec3 land) {
	}
	/** The takeover has you sprinting (vanilla mustn't stop it for want of a forward key; see WebSprintMixin). */
	private static boolean sprintHeld;
	private static final Set<Integer> THREATS = new HashSet<>();
	private static long threatsAt;

	private WebSymbioteClient() {
	}

	static void init() {
		ReefCrownClient.init();
		WebTendrilBundle.init();
		SuitCords.init();
		WebSymbioteFidget.init();
		WebSymbioteBodyClient.init();
		WebSymbioteHud.init();
		WebShaderMarks.init();
		SpireMarks.init();
		WebArmScreen.installButton();
		menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.web_symbiote", InputConstants.KEY_X, JaymosPowersClient.CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			// worked out once a tick, not once per entity per frame
			LocalPlayer self = minecraft.player;
			if (peelTicks > 0 && takeoverTicks <= 0 && !minecraft.isPaused()) {
				// fighting it for the suit: the bar drains as against a takeover (the server ends it; this only stops it hanging)
				peelTicks--;
				// (slower the better the bond, as the server's: WebSymbioteBond.fightFade)
				float fade = self == null ? WebSymbiote.TAKEOVER_STRUGGLE_FADE : com.jaymospowers.power.web.WebSymbioteBond.fightFade(WebSymbiote.state(self).bond());
				struggleMeter = Math.max(0.0F, struggleMeter - fade);
			}
			sensing = self != null && WebPowerClient.isActive(self) && Fate.isAscended(self);
			boolean canCycle = self != null && minecraft.gui.screen() == null && !self.isSpectator() && !inputLocked()
				&& WebSymbiote.isBonded(self) && takeoverTicks <= 0 && !self.isShiftKeyDown()
				&& com.jaymospowers.power.web.WebMorph.canCycleArm(self);
			if (canCycle) {
				if (menuKey.isDown()) {
					menuHoldTicks++;
					if (menuHoldTicks >= ARM_TAP_TICKS && !menuOpened) {
						menuOpened = true;
						minecraft.gui.setScreen(new WebSymbioteScreen());
					}
				} else if (menuHoldTicks > 0) {
					if (!menuOpened) {
						ClientPlayNetworking.send(new com.jaymospowers.power.web.WebMorph.CycleArm());
					}
					menuHoldTicks = 0;
					menuOpened = false;
				}
				while (menuKey.consumeClick()) {
				}
			} else {
				if (!menuKey.isDown()) {
					menuHoldTicks = 0;
					menuOpened = false;
				}
				while (menuKey.consumeClick()) {
					LocalPlayer player = minecraft.player;
					if (inputLocked()) {
						struggle();
						continue;
					}
					if (player != null && minecraft.gui.screen() == null && !player.isSpectator() && WebSymbiote.isBonded(player) && takeoverTicks <= 0
						&& !player.isShiftKeyDown()) {
						minecraft.gui.setScreen(new WebSymbioteScreen());
					} else if (player != null && minecraft.gui.screen() == null && !player.isSpectator() && WebPowerClient.isActive(player)
						&& takeoverTicks <= 0) {
						// a web slinger's own Power Skill (Sneak + X in the symbiote): webbed fists
						ClientPlayNetworking.send(new com.jaymospowers.power.web.WebNet.Fists());
					} else if (player != null && minecraft.gui.screen() == null && !player.isSpectator()
						&& com.jaymospowers.client.power.wind.WindPowerClient.isActive(player)) {
						// the same key is Wind's Tempest Kick
						ClientPlayNetworking.send(new com.jaymospowers.power.wind.WindKick.Kick());
					}
				}
			}
		});
		// a takeover has your hands too: clicks are struggles, and nothing is used
		ClientTickEvents.START_CLIENT_TICK.register(minecraft -> {
			if (!inputLocked()) {
				return;
			}
			while (minecraft.options.keyUse.consumeClick()) {
				struggle();
			}
			minecraft.options.keyUse.setDown(false);
			minecraft.options.keyAttack.setDown(false);
		});
		ClientPlayNetworking.registerGlobalReceiver(WebNet.Rescue.TYPE, (payload, context) -> {
			rescueTicks = payload.leap() ? 0 : -1;
			if (payload.leap()) {
				escapeCoil = -1;
				takeoverTicks = 0;
				clearPath();
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(WebNet.Escape.TYPE, (payload, context) -> {
			Vec3 dir = new Vec3(payload.x(), 0.0, payload.z());
			escapeDir = dir.lengthSqr() < 1.0E-4 ? Vec3.ZERO : dir.normalize();
			escapeCoil = 0;
			if (ClientPlayNetworking.canSend(WebNet.ChargeHold.TYPE)) {
				ClientPlayNetworking.send(new WebNet.ChargeHold(true));
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(WebNet.Takeover.TYPE, (payload, context) -> {
			takeoverTarget = payload.entityId();
			takeoverTicks = payload.entityId() < 0 ? 0 : payload.ticks();
			targetLost = 0;
			takeoverFlee = payload.flee();
			if (takeoverTicks <= 0) {
				clearPath();
				struggleMeter = 0.0F;
			}
			if (takeoverTicks > 0 && context.client().gui.screen() instanceof WebSymbioteScreen) {
				context.client().gui.setScreen(null);
			}
		});
		// it fights you for the suit (WebSymbioteBond): every key a heave against it, as against a takeover
		ClientPlayNetworking.registerGlobalReceiver(WebNet.Peel.TYPE, (payload, context) -> {
			peelNeeded = payload.needed();
			peelTicks = payload.needed() > 0 ? payload.ticks() : 0;
			// (a fresh bar either way: a takeover that cut the fight short starts its own from nothing too)
			struggleMeter = 0.0F;
			if (peelTicks > 0 && context.client().gui.screen() instanceof WebSymbioteScreen) {
				context.client().gui.setScreen(null);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(WebNet.TakeoverPath.TYPE, (payload, context) -> {
			pathMode = payload.mode();
			ripFocus = payload.focus();
			java.util.List<Vec3> nodes = new java.util.ArrayList<>(payload.nodes().size());
			for (net.minecraft.core.BlockPos pos : payload.nodes()) {
				nodes.add(Vec3.atBottomCenterOf(pos));
			}
			pathNodes = nodes;
			pathIndex = 0;
			LocalPlayer player = context.player();
			if (player != null && !nodes.isEmpty()) {
				// pick up from the nearest of the first few (the path starts where the server last saw you)
				double best = Double.MAX_VALUE;
				for (int i = 0; i < Math.min(4, nodes.size()); i++) {
					double d = nodes.get(i).distanceToSqr(player.position());
					if (d < best) {
						best = d;
						pathIndex = i;
					}
				}
			}
		});
		// its voice darkens your screen (whispers, and a whole feeding)
		ClientPlayNetworking.registerGlobalReceiver(WebNet.Dread.TYPE, (payload, context) -> WebSymbioteDread.onPacket(payload));
		net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.attachElementAfter(
			net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.MISC_OVERLAYS,
			com.jaymospowers.JaymosPowers.id("web_symbiote_dread"), WebSymbioteDread::render);
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> WebSymbioteDread.clear());
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (!minecraft.isPaused()) {
				WebSymbioteDread.tick();
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(WebNet.Nudge.TYPE, (payload, context) -> {
			LocalPlayer player = context.player();
			if (player != null) {
				player.setDeltaMovement(payload.velocity());
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(WebNet.Shove.TYPE, (payload, context) -> {
			LocalPlayer player = context.player();
			if (player != null) {
				player.setDeltaMovement(player.getDeltaMovement().add(payload.add()));
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(WebNet.Sense.TYPE, (payload, context) -> {
			THREATS.clear();
			THREATS.addAll(payload.ids());
			threatsAt = context.player() == null ? 0L : context.player().level().getGameTime();
			WebSenseGlance.noticed(payload.ids());
		});
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new WebSymbioteLayer(avatar));
				helper.register(new WebTendrilLayer(avatar));
				helper.register(new WebMouthLayer(avatar));
				helper.register(new WebSpikeLayer(avatar));
				helper.register(new WebSymbioteMendLayer(avatar));
				helper.register(new WebMorphLayer(avatar));
				helper.register(new WebSymbioteWingsLayer(avatar));
				helper.register(new WebSuitWrapLayer(avatar));
				helper.register(new com.jaymospowers.client.power.web.model.SymbioteNanoLayer(avatar));
			}
		});
	}

	static void reset() {
		WebSymbioteWingsLayer.forgetAll();
		WebSymbioteWingsClient.reset();
		wallClinging = false;
		ceilingClinging = false;
		climbAt = null;
		climbSent = false;
		struggleMeter = 0.0F;
		takeoverTicks = 0;
		takeoverTarget = -1;
		peelTicks = 0;
		escapeCoil = -1;
		rescueTicks = -1;
		gapRetryAt = 0;
		pounceAt = -1000;
		menuHoldTicks = 0;
		menuOpened = false;
		clearPath();
		THREATS.clear();
	}

	/** Worn under the suit: swallowed by it, unless it's an elytra. */
	private static net.minecraft.world.item.ItemStack engulfed(net.minecraft.world.item.ItemStack worn) {
		return worn.has(net.minecraft.core.component.DataComponents.GLIDER) ? worn : net.minecraft.world.item.ItemStack.EMPTY;
	}

	/**
	 * This is you, drawn in first person by First-person Model, and it trusts you enough to let you see: the suit's head
	 * (the mask, the swollen head, the maw) isn't drawn, so it doesn't cover your view. Under
	 * {@link WebSymbiote#MASK_CLEAR_BOND} it is: you're looking out through its mask, not quite in control.
	 */
	public static boolean ownFirstPerson(AvatarRenderState state) {
		net.minecraft.client.player.LocalPlayer self = net.minecraft.client.Minecraft.getInstance().player;
		return self != null && state.id == self.getId() && FirstPersonCompat.bodyShown()
			&& WebSymbiote.state(self).bond() >= WebSymbiote.MASK_CLEAR_BOND;
	}

	/** From the avatar renderer's extractRenderState: does this player wear the suit. */
	public static void extract(Entity entity, AvatarRenderState state) {
		state.setData(SUIT, entity instanceof Player player && WebSymbiote.suitShown(player) ? Boolean.TRUE : null);
		state.setData(FERAL, entity instanceof Player player && WebSymbiote.isBonded(player)
			? 1.0F - WebSymbiote.state(player).bond() / (float)WebSymbiote.BOND_MAX : null);
		WebMorphLayer.extract(entity, state);
		WebSymbioteWingsLayer.extract(entity, state);
		WebBrutePose.extract(entity, state);
		if (entity instanceof Player player) {
			WebSuitGrowth.extract(player, state, net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
		}
		Long slam = entity.getAttached(com.jaymospowers.power.web.WebSlam.STANCE);
		state.setData(SLAM, slam == null ? null : Math.min(1.0F, (entity.level().getGameTime() - slam
			+ net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false)) / com.jaymospowers.power.web.WebSlam.RAISE_TICKS));
		// coiling for a charged leap: deeper the longer it's held (WebSwing.CHARGE_FULL)
		if (entity.getAttached(com.jaymospowers.power.web.WebPower.CHARGING) != null) {
			long now = System.nanoTime();
			long since = COILING.computeIfAbsent(entity.getId(), id -> now);
			state.setData(CHARGE, Math.min(1.0F, (now - since) / 1.0E9F / (WebSwing.CHARGE_FULL / 20.0F)));
		} else {
			COILING.remove(entity.getId());
			state.setData(CHARGE, null);
		}
		WebSymbiote.Meal meal = entity.getAttached(WebSymbiote.EATING);
		state.setData(MEAL_REACH, meal == null ? null : meal.reach());
		state.setData(EATING, meal == null ? null : Math.max(0.0F, entity.level().getGameTime() - meal.start() + net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false)));
		state.setData(MEAL_BIG, meal != null && meal.big());
		state.setData(WebBloom.OPEN, WebBloom.open(entity));
		com.jaymospowers.client.power.web.model.SymbioteNanoLayer.extract(entity, state);
		if (state.getData(SUIT) != null || entity instanceof Player p && (WebSymbiote.isToggled(p, WebSymbioteState.BULK)
			|| (WebSymbiote.armored(p) && !com.jaymospowers.client.power.web.model.SymbioteSuitRenderer.MODE_VANILLA
				.equals(com.jaymospowers.client.power.web.model.SymbioteSuitRenderer.selectedModel())))) {
			// no cape poking out through the suit, and the armour engulfed by it (an elytra still spreads from it)
			state.showCape = false;
			state.headEquipment = engulfed(state.headEquipment);
			state.chestEquipment = engulfed(state.chestEquipment);
			state.legsEquipment = engulfed(state.legsEquipment);
			state.feetEquipment = engulfed(state.feetEquipment);
		}
		// the tendrils are out (their own toggle: over bare skin, the suit, the armour or the big body, which swells under them)
		boolean armored = entity instanceof Player p && WebSymbiote.armored(p);
		boolean bulk = entity instanceof Player p && WebSymbiote.bulked(p);
		if (entity instanceof Player p && armored && !bulk) {
			long now = p.level().getGameTime();
			long since = ARMOR_SINCE.computeIfAbsent(p.getId(), id -> now);
			float pt = net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
			state.setData(INTERMEDIARY, Math.min(1.0F, (now - since + pt) / WebTendrilLayer.GROWN_TICKS));
			com.jaymospowers.power.web.WebSymbioteStrain strain = com.jaymospowers.power.web.WebSymbioteStrains.of(p);
			// (null while the crown is shut, which is most of the time)
			Float open = WebBloom.open(p);
			boolean bloom = open != null && open > 0.25F;
			state.setData(com.jaymospowers.client.power.web.model.SymbioteSuitRenderer.PLAYER_MUTATION,
				com.jaymospowers.client.power.web.model.SymbioteMutationResolver.resolveForPlayer(p, strain, bloom));
		} else {
			state.setData(INTERMEDIARY, null);
			state.setData(com.jaymospowers.client.power.web.model.SymbioteSuitRenderer.PLAYER_MUTATION, null);
		}
		Long staring = entity.getAttached(WebSymbiote.STARING);
		com.jaymospowers.power.web.WebPose roarPose = entity.getAttached(com.jaymospowers.power.web.WebPower.POSE);
		float roarAt = roarPose == null || roarPose.kind() != com.jaymospowers.power.web.WebPose.ROAR ? -1.0F
			: roarPose.progress(entity.level().getGameTime() + net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
		state.setData(ROAR, roarAt >= 0.0F && roarAt < 1.0F && entity instanceof Player p && WebSymbiote.isBonded(p) ? roarAt : null);
		state.setData(SPIKES, entity instanceof Player p && WebSymbiote.isBonded(p) ? WebSpikeLayer.age(roarPose,
			entity.level().getGameTime() + net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false)) : null);
		com.jaymospowers.power.web.WebCounter.Active counter = entity.getAttached(com.jaymospowers.power.web.WebCounter.ACTIVE);
		float counterAt = counter == null || !com.jaymospowers.power.web.WebCounter.mawKind(counter.kind()) ? -1.0F
			: entity.level().getGameTime() - counter.start() + net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		state.setData(COUNTER_MAW, counterAt >= 0.0F && counterAt < com.jaymospowers.power.web.WebCounter.ticks(counter.kind())
			&& entity instanceof Player p && WebSymbiote.isBonded(p) ? new float[] {counterAt, counter.kind()} : null);
		state.setData(STARE, staring == null ? null : Math.max(0.0F, entity.level().getGameTime() - staring
			+ net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false)));
		state.setData(TENDRILS_IN, bulk && !armored);
		Long flailAt = entity.getAttached(WebSymbiote.FLAIL);
		float flailAge = flailAt == null ? -1.0F : entity.level().getGameTime() - flailAt
			+ net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		state.setData(FLAIL, flailAge >= 0.0F && flailAge < WebSymbiote.FLAIL_TICKS ? flailAge : null);
		long out = entity instanceof Player p && WebSymbiote.isBonded(p) ? WebSymbiote.tendrilsOut(p) : -1L;
		// Wall Crawl on: they stay out the whole time (holding Jump, coiling a leap, between grabs), not only while they hold you
		boolean climbing = entity instanceof Player p && WebSymbiote.isBonded(p)
			&& (WebTendrilWalk.climbing(p) || WebSymbiote.crawlTendrils(p));
		// (Andy, 2026-12-17) knocked down, tumbling or falling far, the symbiote's tendrils burst out by themselves to catch and
		// lift you (client/limbs/LimbPose), put away or not, and go back in after
		com.jaymospowers.client.limbs.LimbPose.Frame limbs = entity instanceof Player p && WebSymbiote.isBonded(p)
			? com.jaymospowers.client.limbs.LimbPose.of(p, net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false))
			: null;
		if (limbs != null && limbs.kind() != com.jaymospowers.core.limbs.LimbLift.TENDRILS) {
			limbs = null;
		}
		boolean burst = limbs != null && (limbs.rising() || limbs.wrap() > 0.0F || limbs.fall() > 0.0F);
		if (entity instanceof Player player && (armored || out >= 0 || climbing || burst)) {
			long now = player.level().getGameTime();
			long since = ARMOR_SINCE.computeIfAbsent(player.getId(), id -> now);
			float growth = Math.min(1.0F, (now - since) / WebTendrilLayer.GROWN_TICKS);
			WITHDRAW.remove(player.getId());
			if (armored) {
				LAST_GROWTH.put(player.getId(), growth);
			} else if (climbing) {
				// out on their own to climb: quick to bud, there as long as you climb (then drawn back in); once one has
				// bitten into the wall they're all the way out at once
				growth = player.getAttached(com.jaymospowers.power.web.WebTendrils.CLIMB) != null ? 1.0F : Math.min(1.0F, growth * 1.6F);
				LAST_GROWTH.put(player.getId(), growth);
			} else if (burst && out < 0) {
				// burst out by themselves: quick to bud, drawn back in once you're up (withdrawing)
				growth = Math.min(1.0F, growth * 2.0F);
				LAST_GROWTH.put(player.getId(), growth);
			} else {
				// out on their own: they lash out, then draw back in
				growth = Math.min(growth * 1.6F, Math.max(0.0F, (out - now) / 8.0F));
			}
			// a strike of their own (the server picks the target)
			float strike = -1.0F, aimYaw = 0.0F, aimPitch = 0.0F, side = 1.0F;
			boolean heavy = false;
			int variant = WebSymbiote.STRIKE_SLAM;
			float rear = WebSymbiote.STRIKE_REAR, hit = WebSymbiote.STRIKE_HIT / (float)WebSymbiote.STRIKE_TICKS;
			WebSymbiote.Strike s = player.getAttached(WebSymbiote.STRIKE);
			Entity target = s == null ? null : player.level().getEntity(s.target());
			if (s != null && target != null) {
				float partial = net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
				strike = net.minecraft.util.Mth.clamp((now - s.start() + partial) / (float)s.ticks(), 0.0F, 1.0F);
				heavy = s.heavy();
				variant = s.variant();
				rear = s.rearShare();
				hit = s.hitShare();
				net.minecraft.world.phys.Vec3 to = target.getBoundingBox().getCenter().subtract(player.getEyePosition());
				float yaw = (float)(net.minecraft.util.Mth.atan2(to.z, to.x) * net.minecraft.util.Mth.RAD_TO_DEG) - 90.0F;
				aimYaw = net.minecraft.util.Mth.wrapDegrees(yaw - player.yBodyRot) * net.minecraft.util.Mth.DEG_TO_RAD;
				aimPitch = (float)net.minecraft.util.Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z));
				side = aimYaw >= 0.0F ? -1.0F : 1.0F;
			}
			// a combo outranks a strike: every upper tendril joins in (clap, crush or shatter)
			int combo = -1;
			com.jaymospowers.power.web.WebTendrils.Combo c = player.getAttached(com.jaymospowers.power.web.WebTendrils.COMBO);
			if (c != null) {
				float partial = net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
				combo = c.kind();
				strike = net.minecraft.util.Mth.clamp((now - c.start() + partial) / (float)com.jaymospowers.power.web.WebTendrilCombos.ticks(c), 0.0F, 1.0F);
				heavy = true;
				variant = WebSymbiote.STRIKE_SLAM;
				rear = com.jaymospowers.power.web.WebTendrilCombos.REAR_TICKS / (float)com.jaymospowers.power.web.WebTendrilCombos.TICKS;
				hit = com.jaymospowers.power.web.WebTendrilCombos.HIT_TICKS / (float)com.jaymospowers.power.web.WebTendrilCombos.TICKS;
				if (combo == com.jaymospowers.power.web.WebTendrilCombos.THRASH) {
					// the rest of the upper tendrils slam along with each blow, one cycle at a time
					int lead = c.first() >= 0 ? c.first() : c.second();
					float tt = com.jaymospowers.power.web.WebTendrilCombos.thrashTime(c, lead, now - c.start()) + partial;
					int cycle = com.jaymospowers.power.web.WebTendrilCombos.THRASH_CYCLE;
					strike = tt < 0.0F || tt >= com.jaymospowers.power.web.WebTendrilCombos.thrashSlams(c) * cycle ? -1.0F : (tt % cycle) / cycle;
					rear = com.jaymospowers.power.web.WebTendrilCombos.THRASH_RAISE / (float)cycle;
					hit = (com.jaymospowers.power.web.WebTendrilCombos.THRASH_RAISE + com.jaymospowers.power.web.WebTendrilCombos.THRASH_DOWN) / (float)cycle;
				}
				Entity victim = combo == com.jaymospowers.power.web.WebTendrilCombos.CRUSH ? player.level().getEntity(c.second())
					: combo == com.jaymospowers.power.web.WebTendrilCombos.BARRAGE ? player.level().getEntity(c.first()) : null;
				net.minecraft.world.phys.Vec3 at = victim != null ? victim.getBoundingBox().getCenter()
					: combo == com.jaymospowers.power.web.WebTendrilCombos.THRASH
						? player.position().add(player.getLookAngle().horizontal().normalize().scale(com.jaymospowers.power.web.WebTendrilCombos.THRASH_FORWARD))
					: player.getEyePosition().add(player.getLookAngle().horizontal().normalize().scale(2.4)).subtract(0.0, 0.3, 0.0);
				net.minecraft.world.phys.Vec3 to = at.subtract(player.getEyePosition());
				float yaw = (float)(net.minecraft.util.Mth.atan2(to.z, to.x) * net.minecraft.util.Mth.RAD_TO_DEG) - 90.0F;
				aimYaw = net.minecraft.util.Mth.wrapDegrees(yaw - player.yBodyRot) * net.minecraft.util.Mth.DEG_TO_RAD;
				aimPitch = (float)net.minecraft.util.Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z));
				side = aimYaw >= 0.0F ? -1.0F : 1.0F;
			}
			int held = 0;
			com.jaymospowers.power.web.WebTendrils.Grips grips = player.getAttached(com.jaymospowers.power.web.WebTendrils.GRIPS);
			if (grips != null) {
				boolean mainRight = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
				for (int hand = com.jaymospowers.power.web.WebNet.MAIN; hand <= com.jaymospowers.power.web.WebNet.OFF; hand++) {
					if (grips.get(hand) >= 0) {
						boolean right = (hand == com.jaymospowers.power.web.WebNet.MAIN) == mainRight;
						held |= right ? 1 : 2;
					}
				}
			}
			int wallMode = 0;
			float wallYaw = 0.0F, wallPitch = 0.0F;
			WebSymbiote.Wall wall = player.getAttached(WebSymbiote.WALL);
			if (wall != null) {
				wallMode = wall.landed() < 0L ? 1 : 2;
				net.minecraft.world.phys.Vec3 to = wall.anchor().subtract(player.getEyePosition());
				float yaw = (float)(net.minecraft.util.Mth.atan2(to.z, to.x) * net.minecraft.util.Mth.RAD_TO_DEG) - 90.0F;
				wallYaw = net.minecraft.util.Mth.wrapDegrees(yaw - player.yBodyRot) * net.minecraft.util.Mth.DEG_TO_RAD;
				wallPitch = (float)net.minecraft.util.Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z));
			} else if (player.getAttached(WebSymbiote.RIPPING) instanceof net.minecraft.core.BlockPos ripping) {
				// tearing a way through: every tendril reaching into the block
				wallMode = 1;
				net.minecraft.world.phys.Vec3 to = net.minecraft.world.phys.Vec3.atCenterOf(ripping).subtract(player.getEyePosition());
				float yaw = (float)(net.minecraft.util.Mth.atan2(to.z, to.x) * net.minecraft.util.Mth.RAD_TO_DEG) - 90.0F;
				wallYaw = net.minecraft.util.Mth.wrapDegrees(yaw - player.yBodyRot) * net.minecraft.util.Mth.DEG_TO_RAD;
				wallPitch = (float)net.minecraft.util.Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z));
			}
			boolean firstPerson = player == net.minecraft.client.Minecraft.getInstance().player && FirstPersonCompat.bodyShown();
			// roaring: they burst out fast and flail
			float roar = -1.0F;
			com.jaymospowers.power.web.WebPose pose = player.getAttached(com.jaymospowers.power.web.WebPower.POSE);
			float partialTick = net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
			if (pose != null && pose.kind() == com.jaymospowers.power.web.WebPose.ROAR) {
				float p = pose.progress(now + partialTick);
				if (p >= 0.0F && p < 1.0F) {
					roar = p;
					growth = Math.max(growth, Math.min(1.0F, (now - since + partialTick) / ROAR_GROW_TICKS));
				}
			}
			// hung off a wall by Tendril Grab: each lower tendril bitten in like Wall Crawl's walkers (jointed, knees out
			// from the wall), still holding you to the spot elastically (the server's pull)
			boolean hung = wall != null && wall.landed() >= 0L && !wall.points().isEmpty();
			float[] tethers = null;
			float[] legs = hung ? WebTendrilLayer.tetherLegs(player, wall, partialTick)
				: wall == null ? WebTendrilLayer.walk(player, partialTick) : null;
			if (hung) {
				// drawn as climbing, not as the old straight cords fanned back into the wall
				wallMode = 0;
			}
			if (legs == null && wall == null && limbs != null) {
				// (Andy, 2026-12-17) planted for the get-up, wrapped round you limp, reaching down in a fall, or the perch
				legs = WebTendrilLayer.limbLegs(player, limbs, partialTick);
			}
			state.setData(RETRACT, null);
			state.setData(TENDRILS, new Tendrils(growth, player.tickCount, strike, aimYaw, aimPitch, side, smoothRun(player), held, bulk,
				wallMode, wallYaw, wallPitch, heavy, variant, firstPerson, combo, rear, hit,
				1.0F - WebSymbiote.state(player).bond() / (float)WebSymbiote.BOND_MAX, roar, tethers, legs));
		} else {
			ARMOR_SINCE.remove(entity.getId());
			state.setData(TENDRILS, withdrawing(entity));
			state.setData(RETRACT, retract(entity));
		}
	}

	/** Living Armor just ended: the tendrils shrink back into the body the way they grew, or null once they're in. */
	private static @org.jspecify.annotations.Nullable Tendrils withdrawing(Entity entity) {
		Float last = LAST_GROWTH.get(entity.getId());
		if (!(entity instanceof Player player) || last == null || !WebSymbiote.isBonded(player)) {
			LAST_GROWTH.remove(entity.getId());
			WITHDRAW.remove(entity.getId());
			return null;
		}
		long now = player.level().getGameTime();
		long start = WITHDRAW.computeIfAbsent(player.getId(), id -> now);
		float growth = last - (now - start) / WITHDRAW_TICKS;
		if (growth <= 0.0F) {
			LAST_GROWTH.remove(player.getId());
			WITHDRAW.remove(player.getId());
			return null;
		}
		boolean firstPerson = player == net.minecraft.client.Minecraft.getInstance().player && FirstPersonCompat.bodyShown();
		return new Tendrils(growth, player.tickCount, -1.0F, 0.0F, 0.0F, 1.0F, smoothRun(player), 0, WebSymbiote.bulked(player),
			0, 0.0F, 0.0F, false, WebSymbiote.STRIKE_SLAM, firstPerson, -1, WebSymbiote.STRIKE_REAR,
			WebSymbiote.STRIKE_HIT / (float)WebSymbiote.STRIKE_TICKS, 1.0F - WebSymbiote.state(player).bond() / (float)WebSymbiote.BOND_MAX, -1.0F, null, null);
	}

	/** How far the tendrils have drawn back in (0-1), or null when they aren't. */
	private static @org.jspecify.annotations.Nullable Float retract(Entity entity) {
		Float last = LAST_GROWTH.get(entity.getId());
		Long start = WITHDRAW.get(entity.getId());
		if (last == null || start == null || last <= 0.0F) {
			return null;
		}
		float t = (entity.level().getGameTime() - start) / (WITHDRAW_TICKS * last);
		return t >= 0.0F && t < 1.0F ? t : null;
	}

		/** First person, after the hands: your own tendrils, unless First-person Model is already drawing your body. */
	public static void firstPersonTendrils(com.mojang.blaze3d.vertex.PoseStack poseStack, net.minecraft.client.renderer.SubmitNodeCollector collector,
		@org.jspecify.annotations.Nullable AvatarRenderState avatar) {
		if (avatar != null) {
			WebTendrilLayer.submitFirstPerson(poseStack, collector, avatar);
		}
	}

	// ---- per tick (while the web power is active) --------------------------------------------------------------------

	/** Use was down last tick (an item's inspection is taken on the press). */
	private static boolean inspectUse;

	static void tick(Minecraft minecraft, LocalPlayer player, WebSwing swing) {
		// (0.17.149) it's studying an item it fetched: Use takes it from its grip (WebSymbioteCollect)
		boolean use = minecraft.options.keyUse.isDown() && minecraft.gui.screen() == null;
		if (use && !inspectUse && player.getAttached(com.jaymospowers.power.web.WebSymbioteCollect.INSPECTING) != null) {
			net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new WebNet.InspectGrab());
		}
		inspectUse = use;
		// tethered to a wall by the tendrils: hung off it on them, leaning against their pull (a web of yours outpulls them)
		WebSymbiote.Wall wall = player.getAttached(WebSymbiote.WALL);
		if (wall != null && wall.landed() >= 0L && !player.input.keyPresses.jump() && !swing.attached() && swing.pull == null) {
			tether(player, wall);
		} else {
			lean = Vec3.ZERO;
		}
		// roaring: it holds you where you stand
		if (WebSymbiote.roaring(player)) {
			Vec3 v = player.getDeltaMovement();
			player.setDeltaMovement(0.0, Math.min(v.y, 0.0), 0.0);
		}
		if (rescueTicks >= 0) {
			tickRescue(player);
		} else if (escapeCoil >= 0 && takeoverTicks <= 0) {
			tickEscape(player);
		} else if (takeoverTicks > 0) {
			tickTakeover(player, swing);
			if (takeoverTicks > 0) {
				wrenchView(player);
			}
			struggleMeter = Math.max(0.0F, struggleMeter - WebSymbiote.TAKEOVER_STRUGGLE_FADE);
		} else {
			tickCrawl(player, swing);
		}
	}

	/** How far you're leaning away from the tether spot right now (eases toward where the keys push). */
	private static Vec3 lean = Vec3.ZERO;

	/**
	 * Hung off a wall: a springy pull toward the spot (lifting you off the wall at first). You sway the way you look
	 * (up to {@link WebSymbiote#WALL_AIM_SHIFT} along the wall), and the movement keys lean you further (as far as
	 * {@link WebSymbiote#WALL_STRETCH}); let go of them and it hauls you back, bouncing on the tethers like elastic.
	 */
	private static void tether(LocalPlayer player, WebSymbiote.Wall wall) {
		Vec3 target = wall.target(player.level().getGameTime() - wall.landed()).add(sway(player, wall));
		Input keys = player.input.keyPresses;
		double forward = (keys.forward() ? 1.0 : 0.0) - (keys.backward() ? 1.0 : 0.0);
		double strafe = (keys.left() ? 1.0 : 0.0) - (keys.right() ? 1.0 : 0.0);
		Vec3 ahead = Vec3.directionFromRotation(0.0F, player.getYRot());
		Vec3 left = new Vec3(ahead.z, 0.0, -ahead.x);
		Vec3 push = ahead.scale(forward).add(left.scale(strafe));
		Vec3 want = push.lengthSqr() < 1.0E-4 ? Vec3.ZERO : push.normalize().scale(WebSymbiote.WALL_STRETCH);
		lean = lean.add(want.subtract(lean).scale(WebSymbiote.WALL_LEAN_RATE));
		Vec3 gap = target.add(lean).subtract(player.position());
		Vec3 v = player.getDeltaMovement().scale(WebSymbiote.WALL_CARRY).add(gap.scale(WebSymbiote.WALL_SPRING));
		// (holding up against gravity's pull this tick)
		player.setDeltaMovement(v.add(0.0, player.getGravity(), 0.0));
		player.resetFallDistance();
	}

	/** Where you look, along the wall (its plane only): how far you sway that way on the tethers. */
	static Vec3 sway(net.minecraft.world.entity.player.Player player, WebSymbiote.Wall wall) {
		Vec3 normal = net.minecraft.core.Direction.from3DDataValue(wall.face()).getUnitVec3();
		Vec3 look = player.getViewVector(1.0F);
		Vec3 along = look.subtract(normal.scale(look.dot(normal)));
		return along.scale(WebSymbiote.WALL_AIM_SHIFT);
	}

	/**
	 * Mouse look while hung off a wall: held facing away from it (see {@link WebSymbiote#WALL_LOOK}). The last-frame
	 * rotation moves with any correction, so the view stops at the edge rather than jittering past it.
	 */
	public static void holdLook(net.minecraft.world.entity.Entity entity) {
		if (entity != net.minecraft.client.Minecraft.getInstance().player) {
			return;
		}
		WebSymbiote.Wall wall = entity.getAttached(WebSymbiote.WALL);
		if (wall == null || wall.landed() < 0L) {
			return;
		}
		net.minecraft.core.Direction face = net.minecraft.core.Direction.from3DDataValue(wall.face());
		if (face.getAxis().isHorizontal()) {
			Vec3 normal = face.getUnitVec3();
			float out = (float)(Mth.atan2(normal.z, normal.x) * Mth.RAD_TO_DEG) - 90.0F;
			float off = Mth.wrapDegrees(entity.getYRot() - out);
			float held = Mth.clamp(off, -WebSymbiote.WALL_LOOK, WebSymbiote.WALL_LOOK);
			if (held != off) {
				entity.setYRot(entity.getYRot() + held - off);
				entity.yRotO += held - off;
			}
		} else {
			// on a ceiling you look no higher than level, on a floor no lower
			float pitch = entity.getXRot();
			float held = face == net.minecraft.core.Direction.DOWN ? Math.max(0.0F, pitch) : Math.min(0.0F, pitch);
			if (held != pitch) {
				entity.setXRot(held);
				entity.xRotO += held - pitch;
			}
		}
	}

	/** A takeover has you: no key you press does what it would (each is a struggle against its hold instead). */
	public static boolean inputLocked() {
		return takeoverTicks > 0 || peelTicks > 0;
	}

	/** It's fighting you for the suit (not a takeover): see {@link com.jaymospowers.power.web.WebSymbioteBond}. */
	public static boolean peelFight() {
		return peelTicks > 0 && takeoverTicks <= 0;
	}

	/** It has the wheel to save itself, running for its life: the screen's tendrils stay at their strongest. */
	static boolean fleeing() {
		return takeoverTicks > 0 && takeoverFlee;
	}

	/** Presses that break the hold now: a takeover's, the fight for the suit's, or -1. */
	private static int neededNow(Player player) {
		return takeoverTicks > 0 ? WebSymbiote.breakFreeNeeded(player) : peelTicks > 0 ? peelNeeded : -1;
	}

	/** Each struggle press shakes your view this much (degrees), and this much more with the bar full. */
	private static final float STRUGGLE_SHAKE = 0.25F, STRUGGLE_SHAKE_PER = 0.6F;

	/** A takeover has this player (yours from the takeover packet; anyone's from the synced {@link WebSymbiote#STRUGGLE}). */
	public static boolean seized(Player player) {
		return player == Minecraft.getInstance().player && takeoverTicks > 0 || player.getAttached(WebSymbiote.STRUGGLE) != null;
	}

	/**
	 * How far this player has fought out of a takeover's hold (0-1): your own from the local tally (it answers each
	 * press at once), anyone else's as the server syncs it.
	 */
	public static float struggleShare(Player player) {
		if (player == Minecraft.getInstance().player && player.getAttached(WebSymbiote.RHYTHM) == null && (takeoverTicks > 0 || peelTicks > 0)) {
			int needed = neededNow(player);
			return needed > 0 ? Mth.clamp(struggleMeter / needed, 0.0F, 1.0F) : 0.0F;
		}
		Float share = player.getAttached(WebSymbiote.STRUGGLE);
		return share == null ? 0.0F : Mth.clamp(share, 0.0F, 1.0F);
	}

	/** The movement keys during a takeover: each new press is a struggle. */
	public static void struggleKeys(Input keys) {
		boolean sneak = keys.shift() && !heldKeys.shift();
		boolean pressed = keys.forward() && !heldKeys.forward() || keys.backward() && !heldKeys.backward() || keys.left() && !heldKeys.left()
			|| keys.right() && !heldKeys.right() || keys.jump() && !heldKeys.jump() || keys.shift() && !heldKeys.shift()
			|| keys.sprint() && !heldKeys.sprint();
		heldKeys = keys;
		if (pressed) {
			struggle(sneak);
		}
	}

	/** The power keys during a takeover (from the power key loop): each new press is a struggle. */
	public static void strugglePowerKey(int index, boolean down) {
		if (index < 0 || index >= powerKeysWere.length) {
			return;
		}
		if (down && !powerKeysWere[index]) {
			struggle();
		}
		powerKeysWere[index] = down;
	}

	/** One press against its hold (at most one a tick reaches the server; see WebSymbiote.breakFreeNeeded). */
	public static void struggle() {
		struggle(false);
	}

	private static void struggle(boolean sneak) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || !inputLocked() || player.tickCount == struggleTick) {
			return;
		}
		Long rhythm = player.getAttached(WebSymbiote.RHYTHM);
		if (rhythm != null && !sneak) {
			return;
		}
		struggleTick = player.tickCount;
		if (rhythm == null && neededNow(player) > 0) {
			struggleMeter += 1.0F;
			// every heave against it jolts your view, harder the further out of it you've torn
			com.jaymospowers.client.ScreenShake.add(STRUGGLE_SHAKE + STRUGGLE_SHAKE_PER * struggleShare(player));
		}
		if (ClientPlayNetworking.canSend(WebNet.Struggle.TYPE)) {
			ClientPlayNetworking.send(new WebNet.Struggle(sneak));
		}
	}

	private static void clearPath() {
		pathMode = WebNet.TakeoverPath.FALLBACK;
		pathNodes = java.util.List.of();
		pathIndex = 0;
		sprintHeld = false;
		endLeap();
		endBound();
		zipped = false;
	}

	/** A takeover has the legs right now: the suit's own charged jump stands aside (its steps are plain hops). */
	public static boolean driving() {
		return takeoverTicks > 0 || escapeCoil >= 0 || rescueTicks >= 0;
	}

	/** It's coiling (or just leapt) to get you clear after a meal, or getting you up and away: the movement keys don't answer. */
	public static boolean escaping() {
		return escapeCoil >= 0 || rescueTicks >= 0;
	}

	/** (0.15.69) Up off the ground where you fell: a short coil, then the highest leap it has; the rest is the server's. */
	private static void tickRescue(LocalPlayer player) {
		rescueTicks++;
		if (rescueTicks > RESCUE_MAX) {
			rescueTicks = -1;
			return;
		}
		sprint(player, false);
		if (rescueTicks < RESCUE_COIL) {
			if (rescueTicks % LEAP_SOUND_EVERY == 0) {
				WebSwing.play(player, net.minecraft.sounds.SoundEvents.SLIME_SQUISH_SMALL, 0.6F, 0.6F + rescueTicks / (float)RESCUE_COIL);
			}
			Vec3 v = player.getDeltaMovement();
			player.setDeltaMovement(v.x * LEAP_HOLD, v.y, v.z * LEAP_HOLD);
		} else if (rescueTicks == RESCUE_COIL) {
			player.setDeltaMovement(0.0, com.jaymospowers.power.web.WebLeap.speed(1.0F) * RESCUE_LEAP, 0.0);
			WebSwing.play(player, net.minecraft.sounds.SoundEvents.SLIME_JUMP, 1.0F, 0.4F);
			WebSwing.play(player, net.minecraft.sounds.SoundEvents.WIND_CHARGE_BURST.value(), 1.0F, 0.5F);
			com.jaymospowers.client.ScreenShake.add(BOUND_SHAKE, 8, player.position().add(0.0, -1.0, 0.0));
		}
	}

	/** Fed on a kill, it coils where you stand and leaps clear (see {@link WebSymbiote#ESCAPE_CHANCE}). */
	private static void tickEscape(LocalPlayer player) {
		escapeCoil++;
		if (player.isInWater() || player.isPassenger() || escapeCoil > com.jaymospowers.power.web.WebLeap.CHARGE_FULL + ESCAPE_GROUND_WAIT) {
			// (it never found its footing)
			endEscape();
			return;
		}
		if (!escapeDir.equals(Vec3.ZERO)) {
			turnToward(player, escapeDir, FLEE_TURN, false);
		}
		sprint(player, false);
		Vec3 v = player.getDeltaMovement();
		if (escapeCoil < com.jaymospowers.power.web.WebLeap.CHARGE_FULL || !player.onGround()) {
			// coiling: down low, still but for a little give
			if (escapeCoil % LEAP_SOUND_EVERY == 0 && escapeCoil < com.jaymospowers.power.web.WebLeap.CHARGE_FULL) {
				WebSwing.play(player, net.minecraft.sounds.SoundEvents.SLIME_SQUISH_SMALL, 0.5F,
					0.6F + escapeCoil / (float)com.jaymospowers.power.web.WebLeap.CHARGE_FULL);
			}
			if (player.onGround()) {
				player.setDeltaMovement(v.x * LEAP_HOLD, v.y, v.z * LEAP_HOLD);
			}
			return;
		}
		// the full charge, up and away
		Vec3 out = escapeDir.scale(com.jaymospowers.power.web.WebLeap.CHARGE_FORWARD_MAX);
		player.setDeltaMovement(out.x, com.jaymospowers.power.web.WebLeap.speed(1.0F), out.z);
		WebSwing.play(player, net.minecraft.sounds.SoundEvents.SLIME_JUMP, 1.0F, 0.5F);
		WebSwing.play(player, net.minecraft.sounds.SoundEvents.WIND_CHARGE_BURST.value(), 0.8F, 0.6F);
		endEscape();
	}

	private static void endEscape() {
		if (escapeCoil >= 0 && ClientPlayNetworking.canSend(WebNet.ChargeHold.TYPE)) {
			ClientPlayNetworking.send(new WebNet.ChargeHold(false));
		}
		escapeCoil = -1;
	}

	/** The takeover wants you sprinting. */
	public static boolean holdsSprint() {
		return takeoverTicks > 0 && sprintHeld;
	}

	/**
	 * A takeover sprints you whatever your hunger (it isn't your legs it's tiring; see WebSprintMixin), and (0.15.69) in
	 * water too, a fast swim: it never slows to a paddle there (Andy: "should not ever stop moving underwater").
	 */
	private static boolean canSprint(LocalPlayer player) {
		return true;
	}

	private static void sprint(LocalPlayer player, boolean on) {
		sprintHeld = on;
		player.setSprinting(on);
	}

	/** Lets go of a coil (the server stops showing the crouch). */
	private static void endLeap() {
		if (leapCoil >= 0 && ClientPlayNetworking.canSend(WebNet.ChargeHold.TYPE)) {
			ClientPlayNetworking.send(new WebNet.ChargeHold(false));
		}
		leapCoil = -1;
	}

	/** Lets go of a bound, coiled or in the air (the server stops showing the crouch). */
	private static void endBound() {
		if (boundCoil >= 0 && ClientPlayNetworking.canSend(WebNet.ChargeHold.TYPE)) {
			ClientPlayNetworking.send(new WebNet.ChargeHold(false));
		}
		boundCoil = -1;
		boundFlight = -1;
		bound = null;
	}

	/**
	 * Looks for a bound (see {@link #BOUND_EVERY}) from where you stand: getting {@code away}, to the waypoint furthest on
	 * that one clear arc reaches; otherwise only one that cuts a detour or a swim short. {@code stuck}: any waypoint ahead
	 * from close by, else a hop up. True if it starts coiling.
	 */
	private static boolean startBound(LocalPlayer player, boolean away, boolean stuck) {
		if (!player.onGround() || player.isInWater() || player.isInLava() || player.isPassenger() || leapCoil >= 0 || boundCoil >= 0
			|| boundFlight >= 0) {
			return false;
		}
		// (0.13.23) never too hungry to bound: it drives you as hard as it can, fed or not
		Entity chased = away ? null : player.level().getEntity(takeoverTarget);
		boolean far = chased != null && chased.position().subtract(player.position()).horizontalDistance() > BOUND_CHASE_RANGE;
		Bound plan = null;
		int n = pathNodes.size();
		if (pathMode == WebNet.TakeoverPath.PATH && pathIndex < n) {
			// the walk's length to each waypoint, and whether it wades on the way
			double[] walk = new double[n];
			boolean[] wet = new boolean[n];
			Vec3 prev = player.position();
			double sum = 0.0;
			boolean water = false;
			for (int i = pathIndex; i < n; i++) {
				Vec3 at = pathNodes.get(i);
				sum += at.subtract(prev).horizontalDistance() + Math.abs(at.y - prev.y);
				water |= !player.level().getFluidState(net.minecraft.core.BlockPos.containing(at.x, at.y + 0.1, at.z)).isEmpty();
				walk[i] = sum;
				wet[i] = water;
				prev = at;
			}
			for (int j = n - 1; j >= pathIndex && plan == null; j--) {
				Vec3 at = pathNodes.get(j);
				double d = at.subtract(player.position()).horizontalDistance();
				// (a waypoint across a gap is always one to bound for, from close by: no walking round it)
				boolean gap = gapAt(player, j);
				double min = stuck || gap ? BOUND_STUCK_RANGE : BOUND_MIN_RANGE;
				if (d < min || d > BOUND_MAX_RANGE || !away && !far && !gap && walk[j] < d * BOUND_SHORTCUT && !wet[j]) {
					continue;
				}
				if (far && chased.position().distanceTo(at) < TAKEOVER_STOP) {
					// (not right on top of it: it lands short and closes the last steps)
					continue;
				}
				net.minecraft.core.BlockPos block = net.minecraft.core.BlockPos.containing(at.x, at.y + 0.1, at.z);
				if (!player.level().getFluidState(block).isEmpty() || !safeFooting(player, block)) {
					// (never into water when it's leaping over it, never into anything that burns)
					continue;
				}
				plan = planBound(player, new Vec3(at.x, landing(player, at), at.z));
			}
		}
		if (plan == null && stuck) {
			plan = hop(player);
		}
		if (plan == null) {
			if (stuck) {
				stuckSince = player.tickCount;
			} else {
				boundReadyAt = player.tickCount + BOUND_RETRY;
				gapRetryAt = boundReadyAt;
			}
			return false;
		}
		beginBound(player, plan);
		return true;
	}

	/** Coils for {@code plan}: the crouch shown to everyone, held still but for a little give. */
	private static void beginBound(LocalPlayer player, Bound plan) {
		bound = plan;
		boundCoil = 0;
		if (ClientPlayNetworking.canSend(WebNet.ChargeHold.TYPE)) {
			ClientPlayNetworking.send(new WebNet.ChargeHold(true));
		}
		holdCoiled(player);
	}

	/** Waypoint {@code j} is more than {@code GAP_SPAN} blocks across from the one before it (or from you), level or lower: a gap the server planned a jump over. */
	private static boolean gapAt(LocalPlayer player, int j) {
		if (j < 0 || j >= pathNodes.size()) {
			return false;
		}
		Vec3 at = pathNodes.get(j);
		Vec3 before = j > 0 ? pathNodes.get(j - 1) : player.position();
		return at.subtract(before).horizontalDistance() > GAP_SPAN && at.y <= before.y + 1.0;
	}

	/**
	 * The red one's pounce (see {@code WebRedHunt}): the last stretch at its prey in one bound, {@code LUNGE_MIN} to
	 * {@code LUNGE_MAX} blocks out, about level with it and in sight, every {@code LUNGE_EVERY} ticks at most, landing
	 * {@link #TAKEOVER_STOP} short of its feet. The coil, the sounds and the screen kick are the bound's. True if it began.
	 */
	private static boolean pounce(LocalPlayer player, Entity target, boolean away) {
		if (away || target == player || !player.onGround() || player.isInWater() || leapCoil >= 0 || boundCoil >= 0 || boundFlight >= 0
			|| player.tickCount - pounceAt < com.jaymospowers.power.web.WebRedHunt.LUNGE_EVERY
			|| com.jaymospowers.power.web.WebSymbioteStrains.of(player) != com.jaymospowers.power.web.WebSymbioteStrain.RED) {
			return false;
		}
		Vec3 to = target.position().subtract(player.position());
		double d = to.horizontalDistance();
		if (d < com.jaymospowers.power.web.WebRedHunt.LUNGE_MIN || d > com.jaymospowers.power.web.WebRedHunt.LUNGE_MAX
			|| Math.abs(to.y) > POUNCE_MAX_DY || !player.hasLineOfSight(target)) {
			return false;
		}
		Vec3 stop = target.position().subtract(new Vec3(to.x, 0.0, to.z).scale(TAKEOVER_STOP / d));
		Bound plan = planBound(player, new Vec3(stop.x, target.getY(), stop.z));
		if (plan == null) {
			// (no clear arc from here: it looks again in a moment)
			pounceAt = player.tickCount - com.jaymospowers.power.web.WebRedHunt.LUNGE_EVERY + BOUND_RETRY;
			return false;
		}
		pounceAt = player.tickCount;
		beginBound(player, plan);
		return true;
	}

	/** Coiled to bound: down low, still but for a little give, facing the way it'll go. */
	private static void holdCoiled(LocalPlayer player) {
		sprint(player, false);
		Bound plan = bound;
		if (plan != null && plan.across().lengthSqr() > 1.0E-6) {
			turnToward(player, plan.across(), takeoverFlee ? FLEE_TURN : TAKEOVER_TURN, false);
		}
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(v.x * LEAP_HOLD, v.y, v.z * LEAP_HOLD);
	}

	/** A bound under way: the coil, the launch, the flight (the same speed over the ground each tick), the landing. False when there's none (or it just landed). */
	private static boolean tickBound(LocalPlayer player, Entity target) {
		if (boundCoil >= 0) {
			if (!player.onGround() || player.isInWater() || bound == null) {
				endBound();
				return false;
			}
			if (++boundCoil < BOUND_COIL_TICKS) {
				holdCoiled(player);
				return true;
			}
			// the spring: planned again from where the coil left you (a stuck hop as it was)
			Bound plan = bound.land() == null ? hop(player) : planBound(player, bound.land());
			if (ClientPlayNetworking.canSend(WebNet.ChargeHold.TYPE)) {
				ClientPlayNetworking.send(new WebNet.ChargeHold(false));
			}
			boundCoil = -1;
			if (plan == null) {
				endBound();
				boundReadyAt = player.tickCount + BOUND_RETRY;
				return false;
			}
			bound = plan;
			boundFlight = 0;
			player.setDeltaMovement(plan.across().x, plan.up(), plan.across().z);
			WebSwing.play(player, net.minecraft.sounds.SoundEvents.SLIME_JUMP, 1.0F, 0.7F);
			if (plan.across().length() > 0.5) {
				WebSwing.play(player, net.minecraft.sounds.SoundEvents.WIND_CHARGE_BURST.value(), 0.5F, 0.7F);
			}
			// it throws your view on along the leap
			Vec3 way = plan.across().lengthSqr() > 1.0E-6 ? plan.across().normalize() : Vec3.ZERO;
			com.jaymospowers.client.ScreenShake.add(BOUND_SHAKE, BOUND_SHAKE_TICKS, player.position().subtract(way).add(0.0, -1.0, 0.0));
			return true;
		}
		if (boundFlight < 0 || bound == null) {
			return false;
		}
		boundFlight++;
		if (boundFlight > 1 && (player.onGround() || player.isInWater() || player.isInLava() || player.onClimbable())
			|| boundFlight > bound.ticks() + BOUND_SLACK) {
			// down: a jolt, and on along the way from where it landed
			if (player.onGround()) {
				com.jaymospowers.client.ScreenShake.add(BOUND_LAND_SHAKE, BOUND_SHAKE_TICKS, player.position().add(0.0, -1.0, 0.0));
			}
			endBound();
			resyncPath(player);
			boundReadyAt = player.tickCount + BOUND_EVERY;
			return false;
		}
		// carried on the arc: the same speed over the ground each tick (vanilla's fall does the up and down)
		Vec3 across = player.horizontalCollision ? Vec3.ZERO : bound.across();
		if (player.horizontalCollision) {
			// (it hit something on the way: no more pushing into it, it drops)
			bound = new Bound(Vec3.ZERO, bound.up(), bound.ticks(), bound.land());
		}
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(across.x, v.y, across.z);
		sprint(player, false);
		if (!takeoverFlee && !(target instanceof net.minecraft.world.entity.Interaction)) {
			// (chasing, the eyes stay on the prey)
			turnToward(player, target.getBoundingBox().getCenter().subtract(player.getEyePosition()), TAKEOVER_TURN, true);
		} else if (across.lengthSqr() > 1.0E-6) {
			turnToward(player, across, FLEE_TURN, false);
		}
		return true;
	}

	/**
	 * The flattest leap from where you stand that lands your feet on {@code land}: the least charge (in
	 * {@code BOUND_CHARGE_STEP}s, up to {@link com.jaymospowers.power.web.WebLeap#TAKEOVER_MAX_CHARGE}) whose arc tops
	 * the landing by {@code BOUND_CLEAR}, with no more than {@code BOUND_SAFE_FALL} back down, no faster than
	 * {@code BOUND_MAX_SPEED} over the ground, and nothing in the way of the whole body the whole way. Null if none.
	 */
	private static @org.jspecify.annotations.Nullable Bound planBound(LocalPlayer player, Vec3 land) {
		Vec3 pos = player.position();
		Vec3 flat = new Vec3(land.x - pos.x, 0.0, land.z - pos.z);
		double dist = flat.length();
		if (dist < 0.5) {
			return null;
		}
		double rise = land.y - pos.y;
		double gravity = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.GRAVITY);
		for (float charge = 0.0F; charge <= com.jaymospowers.power.web.WebLeap.TAKEOVER_MAX_CHARGE + 1.0E-4F; charge += BOUND_CHARGE_STEP) {
			double up = com.jaymospowers.power.web.WebLeap.speed(charge);
			double top = com.jaymospowers.power.web.WebLeap.apex(up, gravity);
			if (top < rise + BOUND_CLEAR) {
				continue;
			}
			if (top - rise > BOUND_SAFE_FALL) {
				// (only higher from here)
				return null;
			}
			// the flight: up and back down to the landing's height
			double y = 0.0, v = up;
			int ticks = 0;
			while (ticks < 80 && !(v < 0.0 && y <= rise)) {
				y += v;
				v = (v - gravity) * com.jaymospowers.power.web.WebLeap.DRAG;
				ticks++;
			}
			if (ticks >= 80 || dist / ticks > BOUND_MAX_SPEED) {
				continue;
			}
			Vec3 across = flat.scale(1.0 / ticks);
			if (arcClear(player, across, up, gravity, ticks, rise)) {
				return new Bound(across, up, ticks, land);
			}
		}
		return null;
	}

	/** Nothing in the way of your body along the arc (checked each tick and half-tick), room to stand at the end, and floor under it. */
	private static boolean arcClear(LocalPlayer player, Vec3 across, double up, double gravity, int ticks, double rise) {
		AABB box = player.getBoundingBox();
		double y = 0.0, v = up;
		for (int i = 1; i <= ticks; i++) {
			double nextY = y + v;
			for (int half = 1; half <= 2; half++) {
				double f = (i - 1 + half * 0.5);
				double at = y + (nextY - y) * half * 0.5;
				if (i == ticks) {
					// (the landing: standing on it, not in it)
					at = Math.max(at, rise + 0.01);
				}
				if (!player.level().noCollision(player, box.move(across.x * f, at, across.z * f))) {
					return false;
				}
			}
			y = nextY;
			v = (v - gravity) * com.jaymospowers.power.web.WebLeap.DRAG;
		}
		AABB end = box.move(across.x * ticks, rise + 0.01, across.z * ticks);
		return !player.level().noCollision(player, new AABB(end.minX, end.minY - 0.3, end.minZ, end.maxX, end.minY - 0.005, end.maxZ));
	}

	/**
	 * Stuck with nowhere in sight to leap to: a hop that clears {@code BOUND_HOP_RISE}, nudged on toward the next waypoint
	 * (or the way it's running) at {@code LEAP_FORWARD}, or straight up if that would come down nowhere safe. Null with no
	 * headroom for it.
	 */
	private static @org.jspecify.annotations.Nullable Bound hop(LocalPlayer player) {
		double gravity = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.GRAVITY);
		float charge = com.jaymospowers.power.web.WebLeap.chargeFor(BOUND_HOP_RISE, gravity, com.jaymospowers.power.web.WebLeap.TAKEOVER_MAX_CHARGE);
		double up = com.jaymospowers.power.web.WebLeap.speed(charge);
		AABB box = player.getBoundingBox();
		if (!player.level().noCollision(player, box.expandTowards(0.0, BOUND_HOP_RISE, 0.0))) {
			return null;
		}
		Vec3 way = Vec3.ZERO;
		if (pathMode == WebNet.TakeoverPath.PATH && pathIndex < pathNodes.size()) {
			way = pathNodes.get(pathIndex).subtract(player.position()).horizontal();
		} else if (takeoverFlee) {
			Entity threat = player.level().getEntity(takeoverTarget);
			if (threat != null) {
				way = player.position().subtract(threat.position()).horizontal();
			}
		}
		// the flight's length, up and back down to where it left
		double y = 0.0, v = up;
		int ticks = 0;
		while (ticks < 80 && !(v < 0.0 && y <= 0.0)) {
			y += v;
			v = (v - gravity) * com.jaymospowers.power.web.WebLeap.DRAG;
			ticks++;
		}
		Vec3 across = way.lengthSqr() < 1.0E-4 ? Vec3.ZERO : way.normalize().scale(LEAP_FORWARD);
		if (across.lengthSqr() > 0.0) {
			// where it comes down: floor within a safe drop, and nothing that burns
			AABB end = box.move(across.x * ticks, 0.0, across.z * ticks);
			net.minecraft.core.BlockPos feet = net.minecraft.core.BlockPos.containing(end.getCenter().x, end.minY + 0.1, end.getCenter().z);
			boolean floor = !player.level().noCollision(player, new AABB(end.minX, end.minY - BOUND_HOP_DROP, end.minZ, end.maxX, end.minY + 1.0, end.maxZ));
			if (!floor || !safeFooting(player, feet) || !safeFooting(player, feet.below())) {
				across = Vec3.ZERO;
			}
		}
		return new Bound(across, up, ticks, null);
	}

	/** Nothing at {@code feet} (or the block under them) that burns or hurts: lava, fire, a campfire, magma, cactus, berry bushes, powder snow. */
	private static boolean safeFooting(LocalPlayer player, net.minecraft.core.BlockPos feet) {
		for (net.minecraft.core.BlockPos at : new net.minecraft.core.BlockPos[] {feet, feet.below()}) {
			net.minecraft.world.level.block.state.BlockState state = player.level().getBlockState(at);
			if (state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA) || state.is(net.minecraft.tags.BlockTags.FIRE)
				|| state.is(net.minecraft.tags.BlockTags.CAMPFIRES) || state.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
				|| state.is(net.minecraft.world.level.block.Blocks.CACTUS) || state.is(net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH)
				|| state.is(net.minecraft.world.level.block.Blocks.POWDER_SNOW)) {
				return false;
			}
		}
		return true;
	}

	/** Landed somewhere along the way (a bound, a zip): on from the nearest waypoint still ahead. */
	private static void resyncPath(LocalPlayer player) {
		int n = pathNodes.size();
		double best = Double.MAX_VALUE;
		int at = pathIndex;
		for (int i = pathIndex; i < n; i++) {
			double d = pathNodes.get(i).distanceToSqr(player.position());
			if (d < best) {
				best = d;
				at = i;
			}
		}
		pathIndex = Math.max(pathIndex, at);
	}

	/** It's steering, view and all: along the server's path, straight at its prey when it's right there, or still while it rips. */
	private static void tickTakeover(LocalPlayer player, WebSwing swing) {
		Entity target = player.level().getEntity(takeoverTarget);
		// (the symbiote gone, a power swapped away: it can't be driving any more)
		if (--takeoverTicks <= 0 || !WebSymbiote.isBonded(player)) {
			takeoverTicks = 0;
			clearPath();
			return;
		}
		if (target == null || !target.isAlive()) {
			// not here (yet): on along the way it has, flat out, till it turns up or the server says what's next
			if (++targetLost > TAKEOVER_LOST_GRACE) {
				takeoverTicks = 0;
				clearPath();
				return;
			}
			pressOn(player);
			return;
		}
		targetLost = 0;
		leapTouched = false;
		if (swing.pull != null) {
			// its cord has you (a zip it fired, see WebTakeoverPath#ZIP_EVERY): reeled in, eyes along the way
			if (!zipped) {
				zipped = true;
				endBound();
				endLeap();
				if (player.onGround()) {
					Vec3 v = player.getDeltaMovement();
					player.setDeltaMovement(v.x, Math.max(v.y, ZIP_LIFT), v.z);
				}
			}
			sprint(player, false);
			turnToward(player, swing.pull.target().subtract(player.position()), takeoverFlee ? FLEE_TURN : TAKEOVER_TURN, false);
			return;
		}
		if (zipped) {
			// landed off the cord: on along the way from there
			zipped = false;
			resyncPath(player);
		}
		// no headway for a while (and not where it wants to be, or busy): it leaps for it
		boolean countering = player.getAttached(com.jaymospowers.power.web.WebCounter.ACTIVE) != null;
		boolean settled = boundCoil >= 0 || boundFlight >= 0 || leapCoil >= 0 || target == player || pathMode == WebNet.TakeoverPath.RIP || countering
			|| !takeoverFlee && target.position().subtract(player.position()).horizontalDistance() < BOUND_STUCK_NEAR
			// (0.15.69) near but up a ledge or behind a wall isn't there: that's stuck too
			&& Math.abs(target.getY() - player.getY()) < BOUND_STUCK_NEAR_Y && player.hasLineOfSight(target);
		if (settled || player.position().distanceToSqr(stuckPos) > BOUND_STUCK_MOVE * BOUND_STUCK_MOVE) {
			stuckPos = player.position();
			stuckSince = player.tickCount;
		}
		boolean stuck = player.tickCount - stuckSince >= BOUND_STUCK_TICKS;
		// getting away (running, or walking you somewhere: a sightseeing or climate walk's marker): it bounds along
		boolean away = takeoverFlee || target instanceof net.minecraft.world.entity.Interaction;
		if (target == player) {
			// its kill carried off and eaten: it holds you still till it's done
			endBound();
			sprint(player, false);
			Vec3 v = player.getDeltaMovement();
			player.setDeltaMovement(v.x * RIP_HOLD, v.y, v.z * RIP_HOLD);
		} else if (pathMode == WebNet.TakeoverPath.RIP) {
			endBound();
			holdForRip(player);
		} else if (countering) {
			// a counter's running (the tendrils seize, haul, strike): still, eyes on it, so it doesn't fight the counter's own shove
			endBound();
			sprint(player, false);
			turnToward(player, target.getBoundingBox().getCenter().subtract(player.getEyePosition()), TAKEOVER_TURN, true);
		} else if (boundCoil < 0 && boundFlight < 0 && leapCoil < 0 && com.jaymospowers.client.TakeoverDodge.dodge(player)) {
			// a shot at it: it sidesteps (the fighting AI's eye for arrows in flight)
		} else if (tickBound(player, target)) {
			// coiled, or in the air
		} else if (pounce(player, target, away)) {
			// the red one's last stretch, in one bound
		} else if (pathMode == WebNet.TakeoverPath.PATH && (player.tickCount >= boundReadyAt || player.tickCount >= gapRetryAt && gapAt(player, pathIndex))
			&& startBound(player, away, false)) {
			// off on a bound along the way
		} else if (stuck && startBound(player, true, true)) {
			// stuck: a leap for it
			stuckPos = player.position();
			stuckSince = player.tickCount;
		} else if (pathMode == WebNet.TakeoverPath.PATH && followPath(player, target)) {
			// on its way
		} else if (takeoverFlee) {
			flee(player, target);
		} else {
			straight(player, target);
		}
		if (!leapTouched && leapCoil >= 0) {
			endLeap();
		}
	}

	/** Ticks its target has been missing on this client (see {@link #TAKEOVER_LOST_GRACE}). */
	private static int targetLost;

	/** Its target missing for a moment: flat out along the next waypoint, eyes along the way. */
	private static void pressOn(LocalPlayer player) {
		if (pathMode != WebNet.TakeoverPath.PATH || pathIndex >= pathNodes.size()) {
			// (0.15.69) no way laid out: on the way it faces, flat out, hopping and climbing what's in the way
			Vec3 on = player.getLookAngle().horizontal();
			if (on.lengthSqr() < 1.0E-4) {
				return;
			}
			on = on.normalize();
			sprint(player, canSprint(player));
			double up = player.getDeltaMovement().y;
			if (player.isInWater()) {
				up = Math.max(up, SWIM_UP);
			} else if (player.onGround() && player.horizontalCollision) {
				up = JUMP_SPEED;
			} else if (player.horizontalCollision) {
				up = Math.max(up, FLEE_CLIMB);
			}
			player.setDeltaMovement(on.x * TAKEOVER_SPEED, up, on.z * TAKEOVER_SPEED);
			return;
		}
		Vec3 node = pathNodes.get(pathIndex);
		Vec3 flat = new Vec3(node.x - player.getX(), 0.0, node.z - player.getZ());
		double dh = flat.length();
		if (dh <= WAYPOINT_REACH) {
			pathIndex++;
			return;
		}
		Vec3 dir = flat.scale(1.0 / dh);
		turnToward(player, dir, TAKEOVER_TURN, false);
		sprint(player, canSprint(player));
		Vec3 move = dir.scale(Math.min(TAKEOVER_SPEED, dh));
		double up = player.getDeltaMovement().y;
		if (player.onGround() && (node.y > player.getY() + STEP_JUMP || player.horizontalCollision)) {
			up = JUMP_SPEED;
		}
		player.setDeltaMovement(move.x, up, move.z);
	}

	/** The tendrils are tearing a way through: it stands its ground and stares at the block. */
	private static void holdForRip(LocalPlayer player) {
		Vec3 to = Vec3.atCenterOf(ripFocus).subtract(player.getEyePosition());
		turnToward(player, to, TAKEOVER_TURN, true);
		sprint(player, false);
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(v.x * RIP_HOLD, v.y, v.z * RIP_HOLD);
	}

	/** When the view was last torn back from you (player tick count). */
	private static int viewTornAt = -1000;

	/** The takeover drags your view round to the way you're carried; fight it too far and it tears it back. */
	private static void wrenchView(LocalPlayer player) {
		Vec3 v = player.getDeltaMovement();
		double speed = v.horizontalDistance();
		if (speed < VIEW_MIN_SPEED) {
			return;
		}
		float yaw = (float)(Mth.atan2(v.z, v.x) * Mth.RAD_TO_DEG) - 90.0F;
		float off = Mth.wrapDegrees(yaw - player.getYRot());
		float share = VIEW_DRAG;
		if (Math.abs(off) > VIEW_TEAR_ANGLE && player.tickCount - viewTornAt >= VIEW_TEAR_EVERY) {
			// you looked away: it wrenches you back round
			share = VIEW_TEAR;
			viewTornAt = player.tickCount;
			com.jaymospowers.client.ScreenShake.add(VIEW_TEAR_SHAKE);
		}
		player.setYRot(player.getYRot() + off * share);
	}

	/** Turns the view toward {@code to} (a share of the way each tick); {@code pitch}: up and down too, else levels out. */
	private static void turnToward(LocalPlayer player, Vec3 to, float share, boolean pitch) {
		float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		player.setYRot(player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot()) * share);
		if (pitch) {
			float p = (float)(-Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG);
			player.setXRot(Mth.clamp(player.getXRot() + (p - player.getXRot()) * share, -90.0F, 90.0F));
		} else {
			player.setXRot(player.getXRot() * 0.8F);
		}
	}

	/**
	 * Walks the server's waypoints: faces and moves toward the next, hops up steps, eases off at corners, and won't
	 * walk off an edge the path doesn't drop down. False once the path has run out (the caller takes over).
	 */
	private static boolean followPath(LocalPlayer player, Entity target) {
		Vec3 pos = player.position();
		if (!takeoverFlee && target.position().subtract(pos).horizontalDistance() <= TAKEOVER_STOP && Math.abs(target.getY() - pos.y) < 1.5) {
			straight(player, target);
			return true;
		}
		int n = pathNodes.size();
		// reached (or already past) the next waypoint: on to the one after
		for (int j = Math.min(n - 1, pathIndex + WAYPOINT_SKIP); j >= pathIndex; j--) {
			Vec3 node = pathNodes.get(j);
			double reach = j + 1 < n && corner(j) ? CORNER_REACH : WAYPOINT_REACH;
			if (node.subtract(pos).horizontalDistance() <= reach && Math.abs(node.y - pos.y) <= WAYPOINT_REACH_Y) {
				pathIndex = j + 1;
				break;
			}
		}
		if (pathIndex >= n) {
			return false;
		}
		Vec3 node = pathNodes.get(pathIndex);
		Vec3 flat = new Vec3(node.x - pos.x, 0.0, node.z - pos.z);
		double dh = flat.length();
		Vec3 dir = dh < 1.0E-4 ? Vec3.ZERO : flat.scale(1.0 / dh);
		if (takeoverFlee) {
			turnToward(player, flat, FLEE_TURN, false);
		} else {
			// it walks the way but its eyes stay on the prey
			Vec3 at = target.getBoundingBox().getCenter().subtract(player.getEyePosition());
			turnToward(player, dir.lengthSqr() > 0.0 ? dir : at, TAKEOVER_TURN, false);
			float p = (float)(-Mth.atan2(at.y, at.horizontalDistance()) * Mth.RAD_TO_DEG);
			player.setXRot(Mth.clamp(player.getXRot() + (p - player.getXRot()) * TAKEOVER_TURN, -90.0F, 90.0F));
		}
		// a ledge too tall to step: a charged leap (charged only as far as it needs)
		double rise = landing(player, node) - pos.y;
		boolean ledge = rise > LEAP_MIN_RISE && !player.isInWater();
		if (ledge && (player.onGround() || leapCoil >= 0) && leapUp(player, dir, dh, rise)) {
			return true;
		}
		// sprinting, but for a tight corner, a step up, an edge, a leap or an empty belly
		double sprintSpeed = TAKEOVER_SPEED * (takeoverFlee ? FLEE_SPEED_SCALE : 1.0);
		boolean step = node.y > pos.y + STEP_JUMP && dh < STEP_JUMP_RANGE;
		boolean corner = pathIndex + 1 < n && dh < CORNER_SLOW_RANGE && corner(pathIndex);
		boolean edge = player.onGround() && node.y >= pos.y - 0.5 && !groundAhead(player, dir.scale(sprintSpeed));
		boolean careful = step || corner || edge || ledge;
		sprint(player, canSprint(player) && !ledge);
		double speed = canSprint(player) && !careful ? sprintSpeed : WALK_SPEED;
		// never faster than it takes to land on the waypoint
		Vec3 move = dir.scale(Math.min(speed, Math.max(dh, speed * 0.5)));
		Vec3 v = player.getDeltaMovement();
		double up = v.y;
		if (player.isInWater()) {
			up = Math.max(up, takeoverFlee ? FLEE_SWIM_UP : SWIM_UP);
		} else if (player.onGround() && !ledge && (step || player.horizontalCollision)) {
			// a step: a plain hop
			up = JUMP_SPEED;
		} else if (player.onGround() && node.y >= pos.y - 0.5 && !groundAhead(player, move)) {
			// an edge the path doesn't go over: creep, straight for the waypoint
			move = move.scale(LEDGE_CREEP);
		}
		if (!player.onGround() && player.horizontalCollision && !player.isInWater()) {
			// (0.15.69) pressed to a wall off its feet: the tendrils climb it rather than hang there
			up = Math.max(up, FLEE_CLIMB);
		}
		player.setDeltaMovement(move.x, up, move.z);
		return true;
	}

	/**
	 * A ledge too tall to step: on to its foot, then coil (only as much charge as the rise needs, never more than
	 * {@link com.jaymospowers.power.web.WebLeap#TAKEOVER_MAX_CHARGE}) and leap. False while it's still walking to the foot.
	 */
	private static boolean leapUp(LocalPlayer player, Vec3 dir, double dh, double rise) {
		leapTouched = true;
		if (leapCoil < 0) {
			if (dh > LEAP_START_RANGE && !player.horizontalCollision) {
				return false;
			}
			double gravity = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.GRAVITY);
			leapCharge = com.jaymospowers.power.web.WebLeap.chargeFor(rise, gravity, com.jaymospowers.power.web.WebLeap.TAKEOVER_MAX_CHARGE);
			leapTicks = Math.max(1, Mth.ceil(leapCharge * com.jaymospowers.power.web.WebLeap.CHARGE_FULL));
			leapCoil = 0;
			if (ClientPlayNetworking.canSend(WebNet.ChargeHold.TYPE)) {
				ClientPlayNetworking.send(new WebNet.ChargeHold(true));
			}
		}
		if (!player.onGround()) {
			endLeap();
			return false;
		}
		sprint(player, false);
		Vec3 v = player.getDeltaMovement();
		if (++leapCoil < leapTicks) {
			if (leapCoil % LEAP_SOUND_EVERY == 0) {
				WebSwing.play(player, net.minecraft.sounds.SoundEvents.SLIME_SQUISH_SMALL, 0.4F, 0.6F + leapCoil / (float)com.jaymospowers.power.web.WebLeap.CHARGE_FULL);
			}
			player.setDeltaMovement(v.x * LEAP_HOLD, v.y, v.z * LEAP_HOLD);
			return true;
		}
		player.setDeltaMovement(dir.x * LEAP_FORWARD, com.jaymospowers.power.web.WebLeap.speed(leapCharge), dir.z * LEAP_FORWARD);
		WebSwing.play(player, net.minecraft.sounds.SoundEvents.SLIME_JUMP, 1.0F, 0.6F);
		// your view's flung up with it
		com.jaymospowers.client.ScreenShake.add(LEDGE_LEAP_SHAKE, BOUND_SHAKE_TICKS, player.position().add(0.0, -1.0, 0.0));
		if (leapCharge > 0.5F) {
			WebSwing.play(player, net.minecraft.sounds.SoundEvents.WIND_CHARGE_BURST.value(), 0.6F, 0.6F);
		}
		endLeap();
		return true;
	}

	/** Where your feet land on waypoint {@code node}: on top of whatever's in its block (a slab, a snow layer). */
	private static double landing(LocalPlayer player, Vec3 node) {
		net.minecraft.core.BlockPos at = net.minecraft.core.BlockPos.containing(node.x, node.y + 0.01, node.z);
		net.minecraft.world.phys.shapes.VoxelShape shape = player.level().getBlockState(at).getCollisionShape(player.level(), at);
		return node.y + (shape.isEmpty() ? 0.0 : shape.max(net.minecraft.core.Direction.Axis.Y));
	}

	/** Whether the way turns sharply at waypoint {@code i} (coming from where you are, or from the one before). */
	private static boolean corner(int i) {
		if (i + 1 >= pathNodes.size()) {
			return false;
		}
		Vec3 here = pathNodes.get(i);
		Vec3 before = i > 0 ? pathNodes.get(i - 1) : null;
		if (before == null) {
			LocalPlayer player = Minecraft.getInstance().player;
			if (player == null) {
				return false;
			}
			before = player.position();
		}
		Vec3 in = new Vec3(here.x - before.x, 0.0, here.z - before.z);
		Vec3 out = new Vec3(pathNodes.get(i + 1).x - here.x, 0.0, pathNodes.get(i + 1).z - here.z);
		if (in.lengthSqr() < 1.0E-4 || out.lengthSqr() < 1.0E-4) {
			return false;
		}
		return in.normalize().dot(out.normalize()) < CORNER_COS;
	}

	/** Ground (or water) within a short drop where {@code move} takes you in a few ticks. */
	private static boolean groundAhead(LocalPlayer player, Vec3 move) {
		AABB ahead = player.getBoundingBox().move(move.x * LEDGE_LOOK_TICKS, 0.0, move.z * LEDGE_LOOK_TICKS);
		AABB below = new AABB(ahead.minX, ahead.minY - LEDGE_DROP, ahead.minZ, ahead.maxX, ahead.minY - 0.01, ahead.maxZ);
		if (!player.level().noCollision(player, below)) {
			return true;
		}
		net.minecraft.core.BlockPos under = net.minecraft.core.BlockPos.containing(ahead.getCenter().x, ahead.minY - 0.5, ahead.getCenter().z);
		return !player.level().getFluidState(under).isEmpty();
	}

	/** Straight at its prey (it's right there, or there's no path): round small things if it can, hopping steps. */
	private static void straight(LocalPlayer player, Entity target) {
		Vec3 to = target.getBoundingBox().getCenter().subtract(player.getEyePosition());
		float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		float pitch = (float)(-Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG);
		player.setYRot(player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot()) * TAKEOVER_TURN);
		player.setXRot(Mth.clamp(player.getXRot() + (pitch - player.getXRot()) * TAKEOVER_TURN, -90.0F, 90.0F));
		Vec3 flat = new Vec3(to.x, 0.0, to.z);
		sprint(player, false);
		if (flat.lengthSqr() > 1.5 * 1.5) {
			// find a way: straight at it if it's open (or a step it can hop), else the nearest open way round
			Vec3 dir = flat.normalize();
			Vec3 way = null;
			boolean hop = false;
			for (int i = 0; i < TAKEOVER_DETOURS.length && way == null; i++) {
				Vec3 tried = dir.yRot(TAKEOVER_DETOURS[i] * Mth.DEG_TO_RAD);
				AABB ahead = player.getBoundingBox().move(tried.scale(TAKEOVER_LOOK));
				if (player.level().noCollision(player, ahead)) {
					way = tried;
				} else if (player.level().noCollision(player, ahead.move(0.0, 1.1, 0.0))) {
					// a ledge one block up: jump it
					way = tried;
					hop = true;
				}
			}
			if (way == null) {
				way = dir;
				hop = true;
			}
			Vec3 v = player.getDeltaMovement();
			double up = v.y;
			if (player.isInWater()) {
				up = Math.max(up, SWIM_UP);
			} else if (player.onGround() && (hop || player.horizontalCollision)) {
				up = JUMP_SPEED;
			} else if (player.horizontalCollision) {
				// (0.15.69) a wall with no way round: the tendrils dig in and climb it
				up = Math.max(up, FLEE_CLIMB);
			}
			sprint(player, canSprint(player));
			Vec3 move = way.scale(canSprint(player) && !hop ? TAKEOVER_SPEED : WALK_SPEED);
			player.setDeltaMovement(move.x, up, move.z);
		} else {
			// (0.15.69) at it: circling, never standing still
			Vec3 side = flat.lengthSqr() < 1.0E-4 ? player.getLookAngle().horizontal() : flat.normalize();
			side = new Vec3(-side.z, 0.0, side.x).scale((player.tickCount / TAKEOVER_CIRCLE_TICKS) % 2 == 0 ? 1.0 : -1.0);
			if (!player.level().noCollision(player, player.getBoundingBox().move(side.scale(0.6)))) {
				side = side.reverse();
			}
			Vec3 v = player.getDeltaMovement();
			player.setDeltaMovement(side.x * TAKEOVER_CIRCLE, player.isInWater() ? Math.max(v.y, SWIM_UP) : v.y, side.z * TAKEOVER_CIRCLE);
		}
	}

	/**
	 * Running for its life: of the ways round (every 30 degrees), it takes the one most away from the threat that's
	 * clear for a few blocks, liking those under open sky; it sprints, hops steps, and swims up.
	 */
	private static void flee(LocalPlayer player, Entity threat) {
		Vec3 away = player.position().subtract(threat.position()).horizontal();
		away = away.lengthSqr() < 1.0E-4 ? player.getLookAngle().horizontal().reverse() : away.normalize();
		Vec3 best = away;
		double bestScore = -10.0;
		boolean hop = false;
		for (int i = 0; i < 12; i++) {
			Vec3 dir = away.yRot(i * 30.0F * Mth.DEG_TO_RAD);
			double score = dir.dot(away) * 2.0;
			boolean blocked = false, step = false;
			for (int d = 1; d <= 3; d++) {
				AABB ahead = player.getBoundingBox().move(dir.scale(d * 0.9));
				if (!player.level().noCollision(player, ahead)) {
					if (d == 1 && player.level().noCollision(player, ahead.move(0.0, 1.1, 0.0))) {
						step = true;
						continue;
					}
					blocked = true;
					break;
				}
			}
			if (blocked) {
				continue;
			}
			net.minecraft.core.BlockPos there = net.minecraft.core.BlockPos.containing(player.position().add(dir.scale(3.0)));
			if (player.level().canSeeSky(there.above())) {
				score += 1.0;
			}
			if (score > bestScore) {
				bestScore = score;
				best = dir;
				hop = step;
			}
		}
		float yaw = (float)(Mth.atan2(best.z, best.x) * Mth.RAD_TO_DEG) - 90.0F;
		player.setYRot(player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot()) * FLEE_TURN);
		player.setXRot(player.getXRot() * 0.8F);
		Vec3 v = player.getDeltaMovement();
		double up = v.y;
		if (player.isInWater()) {
			up = Math.max(up, FLEE_SWIM_UP);
		} else if (player.onGround() && hop) {
			up = JUMP_SPEED;
		} else if (player.horizontalCollision) {
			// against a wall: the tendrils dig in and climb it (the server rips through if there's no way up)
			up = Math.max(up, FLEE_CLIMB);
		}
		sprint(player, canSprint(player));
		Vec3 move = best.scale((canSprint(player) && !hop ? TAKEOVER_SPEED : WALK_SPEED) * FLEE_SPEED_SCALE);
		player.setDeltaMovement(move.x, up, move.z);
	}

	/**
	 * Wall Crawl: stuck to walls and ceilings, and dragged along them by the tendrils (see {@link #CLIMB_REACH}): forward
	 * or Jump climbs, Sneak or back goes down, strafing goes along the wall; on a ceiling (Jump or a Sneak press under it
	 * sticks you to it, another Sneak press drops you) the movement keys drag you about upside down. Over the top of a wall, a tendril bites the ledge and
	 * hauls you onto it.
	 */
	private static void tickCrawl(LocalPlayer player, WebSwing swing) {
		if (leapGrace > 0) {
			// just leapt off the tendrils: they let you fly
			leapGrace--;
			wallClinging = false;
			ceilingClinging = false;
			letGoOfWall();
			return;
		}
		// (0.15.69) water doesn't stop them: they keep walking you along the bottom and up the banks (Andy)
		if (!WebSymbiote.crawlTendrils(player) || player.getAbilities().flying || player.isPassenger()
			|| player.isInLava() || swing.attached() || swing.pull != null || swing.wingsTicks > 0 || player.isFallFlying()) {
			wallClinging = false;
			ceilingClinging = false;
			letGoOfWall();
			return;
		}
		AABB box = player.getBoundingBox();
		// out of stamina the walking tendrils let go one at a time (WebStamina.climb); with the last gone you fall, and too
		// tired there's no new wall or ceiling to cling to (nor tendrils to carry you) until you've rested on your feet
		int walkers = WebStrainClimb.walkers(player);
		int slip = Math.min(WebStamina.slipped(player), walkers);
		if (slip >= walkers) {
			fellTired = true;
		} else if (player.onGround() || player.isInWater()) {
			fellTired = false;
		}
		boolean climbing = wallClinging || ceilingClinging;
		boolean spent = slip >= walkers || fellTired || !climbing && WebStamina.tired(player);
		boolean wall = !spent && !player.level().noCollision(player, box.inflate(0.12, -0.1, 0.12));
		boolean ceiling = !spent && !player.onGround() && !player.level().noCollision(player, box.move(0.0, 0.15, 0.0).deflate(0.05, 0.0, 0.05));
		Input input = player.input.keyPresses;
		WebPose brute = player.getAttached(WebPower.POSE);
		boolean serverPose = brute != null && (brute.kind() == WebPose.BRUTE_AIR || brute.kind() == WebPose.BRUTE_NOVA
			|| brute.kind() >= WebPose.BRUTE_WALL_GRAB && brute.kind() <= WebPose.BRUTE_WALL_LEDGE);
		if (WebSymbiote.bulked(player) && com.jaymospowers.core.Powers.has(player, WebPower.INSTANCE)
			&& !player.isInWater() && player.getAttached(WebSymbiote.WALL) == null
			&& (serverPose || wall && !ceiling && input.jump())) {
			wallClinging = false;
			ceilingClinging = false;
			letGoOfWall();
			return;
		}
		Vec3 move = inputDirection(player, input);
		boolean sneakPressed = input.shift() && !sneakWas;
		sneakWas = input.shift();
		if (ceilingClinging && sneakPressed && latchHold <= 0) {
			// Sneak again on the ceiling: they let go and you drop
			ceilingClinging = false;
			letGoOfWall();
			return;
		}
		if (sneakPressed && !ceilingClinging && !wallClinging) {
			// Sneak by a ceiling (looking up, or with no wall to hand): slammed up into it, just as into a wall
			double reach = (player.onGround() ? CEILING_LATCH_GROUND : CEILING_LATCH_REACH) * player.getScale();
			Vec3 overhead = ceilingOver(player, reach);
			if (overhead != null && (!wall || player.getXRot() < -CEILING_LATCH_LOOK)) {
				slamCeiling(player, overhead);
				return;
			}
		}
		if (latchHold > 0) {
			latchHold--;
		}
		if (ceilingClinging && !ceiling && latchHold > 0) {
			// slammed in, still flying up to it
			Vec3 v = player.getDeltaMovement();
			player.setDeltaMovement(v.x * 0.5, Math.max(v.y, LATCH_SLAM), v.z * 0.5);
			player.resetFallDistance();
			return;
		}
		if (wall && sneakPressed && !climbing) {
			slamLatch(player);
			return;
		}
		// the free climb (Andy: "cast rays like the octo rig"): onto a wall or a ceiling, and on about it the way you look,
		// round corners and pillars, from a wall onto the ceiling over it and under overhangs, for as long as the rays out from
		// your middle find holds in reach (WebStrainClimb); the tendrils still reach on, bite and haul you, but never to
		// where they couldn't hold you
		boolean onto = ceiling && input.jump() && !input.shift() || wall && (!player.onGround() || input.forward() && player.horizontalCollision);
		if (!spent && (onto || latchHold > 0 || climbing && !player.onGround() && near(player))) {
			Vec3 out = climbSurface(player, wall, ceiling);
			boolean overhang = out != null && out.y < -0.5;
			if (out != null && (latchHold > 0 || held(player, box.getCenter(), overhang))) {
				if (overhang && walkers - slip < WebStrainClimb.holds(player, true)) {
					// too few still holding to hang from a ceiling
					ceilingClinging = false;
					wallClinging = false;
					letGoOfWall();
					return;
				}
				ceilingClinging = overhang;
				wallClinging = !overhang;
				double share = slip / (double)walkers;
				pace = WebStrainClimb.pace(player) * (1.0 - SLIP_SLOW * share);
				drag(player, latchHold > 0 ? Vec3.ZERO : climbWish(player, input, out), out);
				if (slip > 0) {
					// each one that has let go slides you lower
					player.setDeltaMovement(player.getDeltaMovement().add(0.0, -SLIP_SLIDE * share, 0.0));
				}
				player.resetFallDistance();
				return;
			}
		}
		ceilingClinging = false;
		if (wallClinging && climbLedge && climbAt != null && !player.onGround()) {
			// hauled up over the edge: the tendril drags you onto the ledge
			drag(player, climbWant, Vec3.ZERO);
			if (player.getBoundingBox().minY < climbAt.y + 0.05) {
				return;
			}
		}
		boolean wasClinging = wallClinging;
		if (wallClinging && !player.onGround() && player.getDeltaMovement().y > 0.0) {
			// over the top: a hop onto the ledge
			Vec3 forward = player.getLookAngle().horizontal();
			forward = forward.lengthSqr() < 1.0E-4 ? Vec3.ZERO : forward.normalize();
			player.setDeltaMovement(forward.x * LEDGE_FORWARD, LEDGE_HOP, forward.z * LEDGE_FORWARD);
		}
		wallClinging = false;
		letGoOfWall();
		if (!wasClinging && !fellTired) {
			stride(player, input, move);
		}
	}

	/** Whether there's a wall within {@link #CLIMB_NEAR} of your sides, or a ceiling that near over your head. */
	private static boolean near(LocalPlayer player) {
		AABB box = player.getBoundingBox();
		double near = CLIMB_NEAR * player.getScale();
		return !player.level().noCollision(player, box.inflate(near, -0.1, near))
			|| !player.level().noCollision(player, box.expandTowards(0.0, near, 0.0).deflate(0.05, 0.0, 0.05));
	}

	/** Enough holds within the strain's reach of {@code middle} to hang there (fewer for the red one under an overhang). */
	private static boolean held(LocalPlayer player, Vec3 middle, boolean overhang) {
		return WebTendrilWalk.anchors(player, middle, WebStrainClimb.reach(player)) >= WebStrainClimb.holds(player, overhang);
	}

	/**
	 * Which way the surface you're climbing faces (out of it): the ceiling over you, the wall you're pressed to, else the
	 * face the tendril last bit (held off it, or round a corner), else the nearest face the rays find; null for none (the
	 * ground under you is no climb).
	 */
	private static @org.jspecify.annotations.Nullable Vec3 climbSurface(LocalPlayer player, boolean wall, boolean ceiling) {
		if (ceiling) {
			return new Vec3(0.0, -1.0, 0.0);
		}
		if (wall) {
			return wallNormal(player);
		}
		if (climbFace != null && climbAt != null && climbFace.y <= 0.5) {
			return climbFace;
		}
		Vec3[] face = WebTendrilWalk.nearestFace(player, player.getBoundingBox().getCenter(), CLIMB_NEAR * player.getScale() + player.getBbWidth());
		return face == null || face[1].y > 0.5 ? null : face[1];
	}

	/**
	 * The way the keys point on the climb, as the Octo Core's free climb steers: forward along your look (flat while Jump
	 * or Sneak is held), strafing sideways, Jump up and Sneak down, a push forward into a wall up it; never into the
	 * surface you're on ({@code out}). Unit, or zero.
	 */
	private static Vec3 climbWish(LocalPlayer player, Input input, Vec3 out) {
		double forward = (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0);
		double strafe = (input.left() ? 1 : 0) - (input.right() ? 1 : 0);
		double vertical = (input.jump() ? 1 : 0) - (input.shift() ? 1 : 0);
		float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		Vec3 left = new Vec3(Mth.cos(yaw), 0.0, Mth.sin(yaw));
		Vec3 ahead = vertical != 0.0 ? new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw)) : player.getLookAngle();
		Vec3 wish = ahead.scale(forward).add(left.scale(strafe)).add(0.0, vertical, 0.0);
		if (forward > 0.0 && Math.abs(ahead.y) < 0.6 && out.y > -0.5 && (player.horizontalCollision || ahead.dot(out) < -0.5)) {
			// pushing into a wall (the tendrils hold you just off it): up it
			wish = wish.add(0.0, CLIMB_UP_PUSH, 0.0);
		}
		double into = wish.dot(out);
		if (into < 0.0) {
			wish = wish.subtract(out.scale(into));
		}
		return wish.lengthSqr() < 1.0E-3 ? Vec3.ZERO : wish.normalize();
	}

	/** Carried on four tendrils, off the wall (see {@link #STRIDE_HEIGHT}). */
	private static void stride(LocalPlayer player, Input input, Vec3 move) {
		if (input.shift() && player.onGround() || player.isSpectator()) {
			// on your own feet
			return;
		}
		int anchors = WebTendrilWalk.anchors(player, WebTendrilWalk.STRIDE_REACH * player.getScale());
		if (anchors < 2) {
			// nothing to grab: you fall
			return;
		}
		double scale = player.getScale();
		double ground = WebTendrilWalk.groundBelow(player, WebTendrilWalk.STRIDE_GROUND * scale);
		double vy;
		if (WebSwing.holdingCharge(player)) {
			// coiling a charged leap: they sink you low on bent legs, ready to fling you (let go to leap)
			vy = ground >= 0.0 ? Mth.clamp((STRIDE_HEIGHT * STRIDE_COIL * scale - ground) * STRIDE_LIFT, -STRIDE_CLIMB, STRIDE_CLIMB) : 0.0;
		} else if (input.jump()) {
			vy = anchors >= STRIDE_RISE_ANCHORS ? STRIDE_CLIMB : 0.0;
		} else if (input.shift()) {
			vy = -STRIDE_CLIMB;
		} else if (ground >= 0.0) {
			// held up on them, rising and dipping a touch with each stride
			double bob = move.lengthSqr() > 0.0 ? Mth.sin(player.tickCount * 0.45F) * 0.06 : 0.0;
			vy = Mth.clamp((STRIDE_HEIGHT * scale + bob - ground) * STRIDE_LIFT, -STRIDE_CLIMB, STRIDE_CLIMB);
		} else {
			// hanging between whatever they hold
			vy = 0.0;
		}
		Vec3 want = move.scale(player.isSprinting() ? STRIDE_SPRINT : STRIDE_SPEED);
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(Mth.lerp(STRIDE_GRIP, v.x, want.x), vy, Mth.lerp(STRIDE_GRIP, v.z, want.z));
		player.resetFallDistance();
	}

	/** Sneak at a wall: both tendrils slam into it at once, throwing you against it, and you hang there. */
	private static void slamLatch(LocalPlayer player) {
		Vec3 out = wallNormal(player);
		Vec3 center = player.getBoundingBox().getCenter();
		net.minecraft.world.phys.BlockHitResult hit = player.level().clip(new net.minecraft.world.level.ClipContext(center,
			center.subtract(out.scale(1.5)), net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		Vec3 at = hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK ? hit.getLocation() : center.subtract(out.scale(0.4));
		wallClinging = true;
		climbAt = at;
		climbWant = Vec3.ZERO;
		climbLedge = false;
		// already bitten in and hauled: no reach to wait out
		climbPhase = CLIMB_REACH_TICKS + CLIMB_PULL_TICKS;
		latchHold = LATCH_HOLD_TICKS;
		if (ClientPlayNetworking.canSend(WebNet.ClimbLatch.TYPE)) {
			// both of them, a little apart (the server cracks the wall where each bites)
			Vec3 side = out.cross(new Vec3(0.0, 1.0, 0.0));
			side = side.lengthSqr() < 1.0E-4 ? Vec3.ZERO : side.normalize().scale(0.45);
			ClientPlayNetworking.send(new WebNet.ClimbLatch(WebNet.MAIN, at.add(side).add(0.0, 0.3, 0.0), true));
			ClientPlayNetworking.send(new WebNet.ClimbLatch(WebNet.OFF, at.subtract(side).add(0.0, 0.3, 0.0), true));
			climbSent = true;
		}
		player.setDeltaMovement(out.scale(-LATCH_SLAM).add(0.0, player.onGround() ? LATCH_LIFT : 0.0, 0.0));
		player.resetFallDistance();
		WebSwing.play(player, net.minecraft.sounds.SoundEvents.SLIME_ATTACK, 1.0F, 0.5F);
		WebSwing.play(player, player.level().getBlockState(net.minecraft.core.BlockPos.containing(at.subtract(out.scale(0.05)))).getSoundType().getHitSound(),
			1.0F, 0.6F);
	}

	/** The ceiling point straight over your head within {@code reach} (blocks above the top of your head), or null. */
	private static @org.jspecify.annotations.Nullable Vec3 ceilingOver(LocalPlayer player, double reach) {
		AABB box = player.getBoundingBox();
		Vec3 top = new Vec3(box.getCenter().x, box.maxY - 0.05, box.getCenter().z);
		net.minecraft.world.phys.BlockHitResult hit = player.level().clip(new net.minecraft.world.level.ClipContext(top, top.add(0.0, reach + 0.05, 0.0),
			net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		return hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && hit.getDirection() == net.minecraft.core.Direction.DOWN
			? hit.getLocation() : null;
	}

	/** Sneak under a ceiling: both tendrils slam up into it at once, yanking you up against it, and you hang there. */
	private static void slamCeiling(LocalPlayer player, Vec3 at) {
		ceilingClinging = true;
		wallClinging = false;
		climbAt = at;
		climbWant = Vec3.ZERO;
		climbLedge = false;
		climbPhase = CLIMB_REACH_TICKS + CLIMB_PULL_TICKS;
		latchHold = LATCH_HOLD_TICKS;
		if (ClientPlayNetworking.canSend(WebNet.ClimbLatch.TYPE)) {
			// both of them, either side of your head (the server cracks the ceiling where each bites)
			Vec3 side = player.getLookAngle().horizontal().cross(new Vec3(0.0, 1.0, 0.0));
			side = side.lengthSqr() < 1.0E-4 ? new Vec3(0.45, 0.0, 0.0) : side.normalize().scale(0.45);
			ClientPlayNetworking.send(new WebNet.ClimbLatch(WebNet.MAIN, at.add(side), true));
			ClientPlayNetworking.send(new WebNet.ClimbLatch(WebNet.OFF, at.subtract(side), true));
			climbSent = true;
		}
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(v.x * 0.3, LATCH_SLAM + CEILING_SLAM_EXTRA, v.z * 0.3);
		player.resetFallDistance();
		WebSwing.play(player, net.minecraft.sounds.SoundEvents.SLIME_ATTACK, 1.0F, 0.5F);
		WebSwing.play(player, player.level().getBlockState(net.minecraft.core.BlockPos.containing(at.add(0.0, 0.05, 0.0))).getSoundType().getHitSound(),
			1.0F, 0.6F);
	}

	/** Which way the wall you're on faces (out of it, toward you): the side your box is pressed against. */
	private static Vec3 wallNormal(LocalPlayer player) {
		AABB box = player.getBoundingBox().deflate(0.0, 0.1, 0.0);
		Vec3 look = player.getLookAngle().horizontal();
		Vec3 best = Vec3.ZERO;
		double bestDot = -2.0;
		for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
			Vec3 d = dir.getUnitVec3();
			if (!player.level().noCollision(player, box.move(d.scale(0.15)))) {
				// the one you're facing wins
				double dot = d.dot(look);
				if (dot > bestDot) {
					bestDot = dot;
					best = d.reverse();
				}
			}
		}
		if (best.lengthSqr() < 1.0E-4) {
			best = look.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, -1.0) : look.normalize().reverse();
		}
		return best;
	}

	/**
	 * One tick of the drag: a tendril reaches on ahead ({@code want}, along the surface facing {@code out}; zero: hang
	 * where you are), bites in, and hauls you to it; then the other side's reaches on.
	 */
	private static void drag(LocalPlayer player, Vec3 want, Vec3 out) {
		boolean ceiling = out.y < -0.5;
		Vec3 center = player.getBoundingBox().getCenter();
		if (want.lengthSqr() < 1.0E-4 && !climbLedge) {
			// still: hanging on, pressed to the surface
			player.setDeltaMovement(ceiling ? new Vec3(0.0, CEILING_PRESS, 0.0) : out.scale(-0.02));
			climbPhase = 0;
			slamHold = 0;
			return;
		}
		if (slamHold > 0) {
			// (0.16.2) the bound just landed: all four hold the wall, pressed in, before the next reaches on
			slamHold--;
			player.setDeltaMovement(out.scale(-0.04));
			if (slamHold > 0) {
				return;
			}
		}
		boolean big = WebSymbiote.bulked(player);
		boolean turned = climbAt == null || want.lengthSqr() > 1.0E-4 && want.dot(climbWant) < 0.5;
		Vec3 goal = climbAt == null ? center : climbGoal(player, out);
		int reachTicks = bounding ? big ? BOUND_GATHER_BIG : BOUND_GATHER : CLIMB_REACH_TICKS;
		int pullTicks = bounding ? BOUND_HEAVE_TICKS : CLIMB_PULL_TICKS;
		boolean arrived = climbPhase > reachTicks && goal.distanceTo(center) < CLIMB_ARRIVE;
		if (turned || arrived || climbPhase >= reachTicks + pullTicks) {
			if (bounding && !slammed && !turned) {
				// the bound lands: the hands and feet slam into the wall and hold it a moment
				slam(player, out, big);
				player.setDeltaMovement(out.scale(-0.04));
				return;
			}
			if (want.lengthSqr() < 1.0E-4) {
				// a ledge pull with nowhere further to go
				climbLedge = false;
				return;
			}
			if (!reachOn(player, want, out)) {
				// nothing it could hold you from that way: you hang where you are
				player.setDeltaMovement(ceiling ? new Vec3(0.0, CEILING_PRESS, 0.0) : out.scale(-0.02));
				climbPhase = 0;
				return;
			}
			goal = climbGoal(player, out);
			reachTicks = bounding ? big ? BOUND_GATHER_BIG : BOUND_GATHER : CLIMB_REACH_TICKS;
		}
		climbPhase++;
		if (climbPhase <= reachTicks) {
			// reaching on ahead: you hang, sagging a little (a bound gathers under the bite, sinking)
			player.setDeltaMovement(ceiling ? new Vec3(0.0, CEILING_PRESS, 0.0) : out.scale(-0.02).add(0.0, bounding ? BOUND_SINK : CLIMB_SAG, 0.0));
			return;
		}
		if (bounding) {
			// the heave: flung up at the bite, hardest at the start, slowing as the body nears it
			int t = climbPhase - reachTicks;
			double speed = (big ? BOUND_HEAVE_BIG : BOUND_HEAVE) * Math.max(BOUND_HEAVE_FLOOR, 1.0 - (t - 1) * BOUND_HEAVE_DECAY) * pace;
			Vec3 gap = goal.subtract(center);
			Vec3 heave = gap.length() <= speed ? gap : gap.normalize().scale(speed);
			player.setDeltaMovement(heave.add(out.scale(-0.03)));
			if (t == 1) {
				WebSwing.play(player, net.minecraft.sounds.SoundEvents.SLIME_SQUISH, 0.6F, 0.5F);
			}
			return;
		}
		// bitten in: hauled to it, hard at first, easing as it nears
		Vec3 v = goal.subtract(center).scale(CLIMB_PULL_STEER * pace);
		if (v.length() > CLIMB_PULL_MAX * pace) {
			v = v.normalize().scale(CLIMB_PULL_MAX * pace);
		}
		if (ceiling) {
			v = new Vec3(v.x, Math.max(v.y, CEILING_PRESS), v.z);
		}
		player.setDeltaMovement(v);
		if (climbPhase == CLIMB_REACH_TICKS + 1) {
			WebSwing.play(player, net.minecraft.sounds.SoundEvents.SLIME_SQUISH_SMALL, 0.5F, 0.6F);
		}
	}

	/**
	 * The other side's tendril reaches {@link #CLIMB_REACH} on the way you want to go and bites in (the server shows the
	 * cord). (0.16.2) Straight up a wall it reaches {@link #BOUND_REACH} instead, and the body follows in a bound. Where it
	 * bites is found by rays, as the Octo Core's arms find their holds: first anything in the way (an inside corner, the
	 * ceiling over a wall), then on along the same surface, then over the top of a wall onto its ledge or round an outside
	 * corner onto the far face, then the nearest face round where it reaches. It won't bite where the strain's holds
	 * wouldn't hold you once hauled there (false: nothing to bite, you hang).
	 */
	private static boolean reachOn(LocalPlayer player, Vec3 want, Vec3 out) {
		boolean wallFace = out.y > -0.5 && out.lengthSqr() > 1.0E-4;
		boolean bound = wallFace && want.y > 0.5;
		Vec3 center = player.getBoundingBox().getCenter();
		Vec3 ahead = center.add(want.scale(bound ? WebSymbiote.bulked(player) ? BOUND_REACH_BIG : BOUND_REACH : CLIMB_REACH));
		Vec3 into = out.lengthSqr() < 1.0E-4 ? want : out.reverse();
		Vec3 at = null;
		Vec3 face = out;
		boolean ledge = false;
		Vec3 wantNext = want;
		// something in the way of it: another wall at an inside corner, the ceiling over the wall
		net.minecraft.world.phys.BlockHitResult hit = clip(player, center, ahead);
		if (hit != null) {
			at = hit.getLocation();
			face = hit.getDirection().getUnitVec3();
		}
		if (at == null) {
			// on along the same surface
			hit = clip(player, ahead.subtract(into.scale(0.3)), ahead.add(into.scale(1.8)));
			if (hit != null) {
				at = hit.getLocation();
				face = hit.getDirection().getUnitVec3();
			}
		}
		if (at == null && Math.abs(want.y) < 0.5) {
			// along the wall past its end: round the outside corner, onto the face beyond it
			Vec3 past = ahead.add(into.scale(0.7));
			hit = clip(player, past, past.subtract(want.scale(CLIMB_REACH)));
			if (hit != null && hit.getDirection().getUnitVec3().dot(want) > 0.5) {
				at = hit.getLocation();
				face = hit.getDirection().getUnitVec3();
			}
		}
		if (at == null) {
			// nothing there to bite: over the top of the wall? It bites the ledge, to haul you up onto it
			Vec3 over = ahead.add(into.scale(0.7));
			net.minecraft.world.phys.BlockHitResult top = clip(player, over.add(0.0, 1.0, 0.0), over.subtract(0.0, 2.0, 0.0));
			if (top != null && top.getDirection() == net.minecraft.core.Direction.UP) {
				at = top.getLocation();
				face = new Vec3(0.0, 1.0, 0.0);
				ledge = true;
				wantNext = want.add(into).normalize();
			}
		}
		if (at == null) {
			// the nearest face round where it reaches (a pillar's far side, the underside of an overhang)
			Vec3[] near = WebTendrilWalk.nearestFace(player, ahead, CLIMB_NEAR * player.getScale() + player.getBbWidth());
			if (near != null && near[1].y <= 0.5) {
				at = near[0];
				face = near[1];
			}
		}
		if (at == null) {
			return false;
		}
		// never where it couldn't hold you from (a ledge is solid footing)
		if (!ledge && !held(player, goalFor(player, at, face, wantNext, false), face.y < -0.5)) {
			return false;
		}
		climbHand = climbHand == WebNet.MAIN ? WebNet.OFF : WebNet.MAIN;
		climbWant = wantNext;
		climbPhase = 0;
		climbLedge = ledge;
		slammed = false;
		slamHold = 0;
		// a bound only straight up the same wall (hauled over the top the old way, no slam; corners are hauled)
		bounding = bound && !ledge && face.dot(out) > 0.9;
		climbAt = at;
		climbFace = face;
		if (ClientPlayNetworking.canSend(WebNet.ClimbLatch.TYPE)) {
			ClientPlayNetworking.send(new WebNet.ClimbLatch(climbHand, at, true));
			climbSent = true;
		}
		WebSwing.play(player, net.minecraft.sounds.SoundEvents.SLIME_ATTACK, 0.35F, 0.7F + player.getRandom().nextFloat() * 0.2F);
		return true;
	}

	/** The block a ray from {@code from} to {@code to} meets first, or null. */
	private static net.minecraft.world.phys.@org.jspecify.annotations.Nullable BlockHitResult clip(LocalPlayer player, Vec3 from, Vec3 to) {
		net.minecraft.world.phys.BlockHitResult hit = player.level().clip(new net.minecraft.world.level.ClipContext(from, to,
			net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		return hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK ? hit : null;
	}

	/**
	 * (0.16.2) A bound lands: the hands and feet slam into the wall. The server cracks it under all four, with dust and a
	 * thud, for everyone (WebTendrils.climbSlam); your own screen jolts.
	 */
	private static void slam(LocalPlayer player, Vec3 out, boolean big) {
		slammed = true;
		slamHold = big ? BOUND_SLAM_TICKS_BIG : BOUND_SLAM_TICKS;
		if (ClientPlayNetworking.canSend(WebNet.ClimbSlam.TYPE)) {
			ClientPlayNetworking.send(new WebNet.ClimbSlam(player.getBoundingBox().getCenter(), out));
		}
		com.jaymospowers.client.ScreenShake.add(big ? BOUND_SLAM_SHAKE_BIG : BOUND_SLAM_SHAKE, BOUND_SHAKE_TICKS, null);
	}

	/** Where the bite hauls your middle: just short of it, off the surface (onto the ledge, over the top). */
	private static Vec3 climbGoal(LocalPlayer player, Vec3 out) {
		Vec3 at = climbAt == null ? player.getBoundingBox().getCenter() : climbAt;
		return goalFor(player, at, climbFace == null ? out : climbFace, climbWant, climbLedge);
	}

	/**
	 * Where a bite at {@code at} on a face facing {@code face} hauls your middle: onto the ledge over the top; under a
	 * ceiling, hung below it; on a wall, off it; in each just short of the bite along the way you're going.
	 */
	private static Vec3 goalFor(LocalPlayer player, Vec3 at, Vec3 face, Vec3 want, boolean ledge) {
		double half = player.getBbHeight() * 0.5;
		if (ledge) {
			return at.add(0.0, half + 0.1, 0.0);
		}
		// the way you're going, along the face the tendril bit
		Vec3 along = want.subtract(face.scale(want.dot(face)));
		if (face.y < -0.5) {
			// hanging under the ceiling
			return at.subtract(0.0, half - 0.1, 0.0).subtract(along.scale(CLIMB_SHORT));
		}
		return at.add(face.scale(CLIMB_OFF_WALL)).subtract(along.scale(CLIMB_SHORT));
	}

	/** Off the wall: the tendrils let go. */
	private static void letGoOfWall() {
		climbAt = null;
		climbFace = null;
		climbLedge = false;
		climbPhase = 0;
		bounding = false;
		slammed = false;
		slamHold = 0;
		if (climbSent && ClientPlayNetworking.canSend(WebNet.ClimbLatch.TYPE)) {
			ClientPlayNetworking.send(new WebNet.ClimbLatch(WebNet.MAIN, Vec3.ZERO, false));
			ClientPlayNetworking.send(new WebNet.ClimbLatch(WebNet.OFF, Vec3.ZERO, false));
		}
		climbSent = false;
	}

	/** The movement keys as a world direction (unit or zero), from where the player faces. */
	private static Vec3 inputDirection(LocalPlayer player, Input input) {
		double forward = (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0);
		double strafe = (input.left() ? 1 : 0) - (input.right() ? 1 : 0);
		if (forward == 0 && strafe == 0) {
			return Vec3.ZERO;
		}
		float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		double sin = Mth.sin(yaw);
		double cos = Mth.cos(yaw);
		Vec3 dir = new Vec3(strafe * cos - forward * sin, 0.0, forward * cos + strafe * sin);
		return dir.normalize();
	}

	// ---- HUD ---------------------------------------------------------------------------------------------------------

	/** How much of the takeover's dark edge gives way with the bar full, and how hard it flickers as the bar swings. */
	private static final float HUD_CLEAR = 0.6F, HUD_FLICKER = 0.45F;

	/** A takeover darkens the edges of the screen, pulsing like a heartbeat. */
	static void renderHud(GuiGraphicsExtractor graphics, LocalPlayer player) {
		if (peelFight()) {
			// fighting it for the suit: the same bar (the edges are the dread's: WebSymbioteDread)
			int barWidth = com.jaymospowers.client.hud.HudStyle.FOCUS_BAR_W;
			// (HUD rework) struggle bar: FOCUS zone, row 10
			int[] at = com.jaymospowers.client.hud.HudZones.place(com.jaymospowers.client.hud.HudZones.FOCUS, "jaymospowers:symbiote_struggle", 10, barWidth, 7);
			if (at == null) {
				return;
			}
			int bx = at[0];
			int by = at[1] + 2;
			graphics.fill(bx - 1, by - 1, bx + barWidth + 1, by + 4, HudStyle.PLATE);
			graphics.fill(bx, by, bx + Math.round(barWidth * struggleShare(player)), by + 3, 0xFFB050E0);
			return;
		}
		if (takeoverTicks <= 0) {
			return;
		}
		int width = graphics.guiWidth();
		int height = graphics.guiHeight();
		float pulse = 0.55F + 0.45F * Mth.sin(player.tickCount * 0.6F);
		// fighting its hold: a thin bar filling as you struggle (only once you're able to break free)
		int needed = WebSymbiote.breakFreeNeeded(player);
		float share = struggleShare(player);
		if (needed > 0 && struggleMeter > 0.0F) {
			int barWidth = com.jaymospowers.client.hud.HudStyle.FOCUS_BAR_W;
			int filled = Math.round(barWidth * share);
			// (HUD rework) struggle bar: FOCUS zone, row 10
			int[] at = com.jaymospowers.client.hud.HudZones.place(com.jaymospowers.client.hud.HudZones.FOCUS, "jaymospowers:symbiote_struggle", 10, barWidth, 7);
			if (at != null) {
				int bx = at[0];
				int by = at[1] + 2;
				graphics.fill(bx - 1, by - 1, bx + barWidth + 1, by + 4, HudStyle.PLATE);
				graphics.fill(bx, by, bx + filled, by + 3, 0xFFB050E0);
				// halfway: get past it twice and you tear yourself out of it (WebSymbiote.LOCKOUT_SURGE)
				int half = bx + Math.round(barWidth * WebSymbiote.LOCKOUT_SURGE);
				graphics.fill(half, by - 2, half + 1, by + 5, 0xFFE8D8F0);
			}
		}
		// the further out of it you've torn, the more the dark gives way, flickering as the two of you fight for it
		float flicker = share <= 0.0F ? 0.0F : Mth.sin(player.tickCount * 1.9F) * Mth.sin(player.tickCount * 0.53F + 1.0F) * HUD_FLICKER * share;
		pulse *= Mth.clamp(1.0F - HUD_CLEAR * share + flicker, 0.15F, 1.0F);
		for (int band = 0; band < 6; band++) {
			int alpha = (int)((150 - band * 24) * pulse);
			int color = alpha << 24 | 0x0E0614;
			int inset = band * 6;
			graphics.fill(inset, inset, width - inset, inset + 6, color);
			graphics.fill(inset, height - inset - 6, width - inset, height - inset, color);
			graphics.fill(inset, inset + 6, inset + 6, height - inset - 6, color);
			graphics.fill(width - inset - 6, inset + 6, width - inset, height - inset - 6, color);
		}
	}

	// ---- spider-sense ------------------------------------------------------------------------------------------------

	/** Whether Spider-Sense is on for us this tick. */
	private static boolean sensing;

	/** Whether Spider-Sense is on for us (WebSenseGlance turns the head toward what it picks up). */
	static boolean sensing() {
		return sensing;
	}

	/** The outline colour for {@code entity} on our screen, or 0: red if it's about to hurt an ascended web slinger. */
	public static int senseColor(Entity entity) {
		if (!sensing) {
			return 0;
		}
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || entity == player) {
			return 0;
		}
		if (entity.distanceToSqr(player) > com.jaymospowers.power.web.WebAscension.SENSE_RANGE * com.jaymospowers.power.web.WebAscension.SENSE_RANGE) {
			return 0;
		}
		boolean fresh = player.level().getGameTime() - threatsAt <= SENSE_STALE_TICKS;
		if (fresh && THREATS.contains(entity.getId())) {
			return SENSE_COLOR;
		}
		if (entity instanceof Creeper creeper && creeper.getSwelling(0.0F) > 0.0F) {
			return SENSE_COLOR;
		}
		if (entity instanceof AbstractSkeleton skeleton && skeleton.isUsingItem()) {
			return SENSE_COLOR;
		}
		return 0;
	}
}
