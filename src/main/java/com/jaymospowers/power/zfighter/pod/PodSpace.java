package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.ZFighterRaiders;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.farwatch.hold.Fold;
import com.jaymospowers.power.zfighter.galaxy.Galaxy;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import com.jaymospowers.power.zfighter.outer.OuterCrews;
import com.jaymospowers.power.zfighter.outer.OuterTrouble;
import com.jaymospowers.power.zfighter.outer.OuterTroubles;
import com.jaymospowers.power.zfighter.outer.OuterWorld;
import com.jaymospowers.power.zfighter.others.OtherSun;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Flying a pod by hand through deep space itself ({@link SpaceFlight#DEEP_SPACE}; Patch 9, track B:
 * tr_cockpit, tr_map, tr_sling, tr_raiders, tr_wrecks, tr_rocks, tr_patrol). Andy: "the pod flight should be simulated like the
 * gif and this mod" (No Mine's Sky, ideas only). The pod climbs out of the world it leaves and comes out in deep space as a flyer
 * would ({@link SpaceFlight#podStart}), and the pilot flies it there for real: every world hangs where it is ({@link SpaceFlight#centre}),
 * and it goes on till the pod flies into the air of a world, any world (Andy, 2026-12-26: "take off, fly into any world you can see,
 * turn back, stop, visit several in one go"). One world is marked as the course, from the star map or by looking at it and pressing
 * the autopilot key; the mark only shows the way. The look is the nose, forward is the engine, sprint boosts,
 * back brakes, and with the engine cut the pod slides on the way it was going ({@link ShipHandling}), so it can turn and shoot
 * behind it; holding the slide key does the same with the engine key down. With the autopilot on it flies the straight way itself,
 * steering round rocks, the other worlds and the Maw, and any flying key takes the stick back. A world that won't have the pod
 * ({@link #gate}: gone, closed, or asking a finer fuel) bounces it off its air, as the sun does.
 * <p>
 * Cruising is free. The boost burns the tank ({@link #BOOST_BURN}), and close to the sun the pod drinks fuel from its light while the
 * hull heats ({@link #sun}).
 * <p>
 * Everything here is in deep space's own coordinates. What is out there is {@link SpaceField}'s, the same for every ship; a trip adds
 * some of it along its own way:
 * <ul>
 * <li><b>Rock fields</b> hold the ores of a world they broke from; the MINING_BEAM module reaches {@link #BEAM_RANGE} blocks.</li>
 * <li>A <b>derelict pod</b> drifts across the way now and then: slow beside it and hold sneak to strip it (a keel, plates, a
 * tank). Keels are found, never made.</li>
 * <li><b>Raider pods</b> of the warrior-born ({@link ZFighterRaiders}) catch you in the dark: the KI_CANNON module shoots them
 * (jump), the SHIELD module takes their bolts, and boost outruns them.</li>
 * <li>The <b>Maw</b> is where it hangs in deep space, and its pull reaches far round it ({@link #MAW_REACH} of its size). Skim it
 * on boost and it throws you on: a fuel saved. Touch it and it takes you. (With the course set for the Maw itself, or just out of
 * it, the pod goes through its pull as through any world's air.)</li>
 * <li>A <b>Patrol post</b> hangs beside a few worlds: slow beside one and hold sneak to dock.</li>
 * </ul>
 * Everything here is the server's; the client draws the {@link PodFlight.State} sent each tick (where things are in deep space).
 * Loot goes to the pilot's pack ({@link PodLoot}).
 */
public final class PodSpace {
	// ---- tuning: the pod ----
	/** The steepest the nose may point (off level). How the pod flies is {@link ShipHandling#POD}. */
	static final double PITCH_MAX = 88.0;
	/** The autopilot's hand: how fast it kills a slide (blocks a tick, a tick; it holds its line), and how near the air it slows to go in (blocks). */
	static final double AUTO_GRIP = 0.3, AUTO_LAST = 100.0;
	/** The pod's size for what it bumps into. */
	static final double SHIP_R = 4.0;
	/** How long a full boost lasts, and how long it takes to come back (ticks); what lighting it takes at once, and the least it lights on (shares). */
	static final int BOOST_DRAIN = 200, BOOST_REFILL = 400;
	static final double BOOST_LIGHT = 0.05, BOOST_LEAST = 0.12;
	/** The hull a ship has over its own ({@link ShipHull#hull}): more for each class (C to S); the shield a SHIELD module holds, its wait after a hit and its mend (a tick). */
	static final double HULL_PER_CLASS = 4.0, SHIELD_MAX = 10.0, SHIELD_DELAY = 80.0, SHIELD_MEND = 0.06;
	/** Another world's air: the pod is bounced off it this fast (blocks a tick), keeping this share of its way along it, and the autopilot gives a world this much room (blocks past its air). */
	static final double BOUNCE = 1.2, SKID = 0.6, WORLD_ROOM = 40.0;
	/** The fuel a tick of boost burns (one for each twenty seconds of it). */
	static final double BOOST_BURN = 1.0 / 400.0;
	/**
	 * Fuel from the sun: how near its middle the light can be drunk (blocks), the most a tick gives (deep in, just off where it
	 * throws the pod back), how fast the hull heats there and cools again (a tick, 1 is too hot), and what too hot costs the hull a tick.
	 */
	public static final double SUN_DRINK = 420.0;
	static final double DRINK = 1.0 / 30.0, HEAT_UP = 1.0 / 90.0, HEAT_DOWN = 1.0 / 240.0, TOO_HOT = 0.12;
	/** How near the middle of the look a world must be for the autopilot key to mark it (cosine), past its own edge. */
	static final double PICK_COS = 0.985;
	/** How near it a place must be (radians), and how long the ship is held still once the autopilot has brought it to one (ticks). */
	static final double PLACE_PICK = 0.10;
	static final int REST = 60;
	/** Bound for a trade stop, a pad is lit from this far (blocks). */
	static final double PAD_LIT = 260.0;
	/**
	 * The fast gear, for empty stretches (Andy's picks: "on a clear run it opens", and "a smooth cruise that eases off near planets"):
	 * how many times cruise, how long the way must have been clear (ticks), how near a rock ahead or a raider closes it
	 * (blocks), and how fast it closes for them (blocks a tick, a tick).
	 */
	public static final double GEAR = 9.0;
	static final double GEAR_ROCK = 420.0, GEAR_RAIDER = 900.0, GEAR_DROP = 0.35;
	static final int GEAR_WAIT = 30;
	/**
	 * Near a world it eases off: it's never going faster than it could slow from, at this much (blocks a tick, a tick), before the air
	 * there; the autopilot starts sooner. And how hard it slows to keep to that.
	 */
	public static final double WELL = 0.125, WELL_AUTO = 0.10;
	static final double SLOWS = 0.17;
	/** The gear opens and shuts smoothly: how long till it pushes its hardest (ticks), how hard that is (times the engine's own), and the share of what's still wanting it gives at the last. */
	static final double SURGE = 60.0, SURGE_PUSH = 2.4, SURGE_LAST = 0.05;
	/** A world passed well to the side, or left behind, holds it back this much less at the most; to the side is this many blocks past its edge. */
	static final double PASSING = 5.0, ASIDE = 260.0;
	/** The way round a world in the way is planned this much wider than its room. */
	static final double WIDER = 1.12;
	/** Faster than this (blocks a tick) a world's air throws the pod off, and this much of its hull with it. */
	static final double ENTRY_FAST = 4.6, ENTRY_HURT = 3.0;
	/** Pulled out of a jump: how many rocks are about, and how far off the band waits (blocks). */
	static final int SNARE_ROCKS = 16;
	static final double SNARE_OFF = 230.0;
	/** A crossing that skirts the Hollow is flown this much slower: its pull drags at the pod the whole way. */
	static final double HOLLOW_DRAG = 1.0 / PodFlight.HOLLOW_STRETCH;
	// ---- tuning: rocks ----
	/** Rock fields on a way (one more on a way over {@link #LONG_WAY} blocks), rocks in each, how big they are, and how wide a field spreads and sits off the line. */
	static final int FIELDS = 1, ROCKS_MIN = 8, ROCKS_MAX = 14;
	static final double LONG_WAY = 1200.0;
	static final double ROCK_R_MIN = 3.0, ROCK_R_MAX = 9.0, FIELD_SPREAD = 130.0, FIELD_OFF = 70.0;
	/** The mining beam: how far it reaches (blocks, from the rock's face), how wide a cone it needs the rock in (cosine), and the rock's strength per radius. */
	public static final double BEAM_RANGE = 24.0;
	static final double BEAM_CONE = 0.55, ROCK_HP = 10.0;
	/** What a rock gives: at least this many ores, and one more for each this many blocks of its radius. */
	static final int ORE_MIN = 2;
	static final double ORE_PER_R = 4.0;
	/** Nothing out there is set nearer a world than this (blocks past its air). */
	static final double CLEAR_OF_WORLDS = 30.0;
	// ---- tuning: derelict pods ----
	/** The odds a way has a derelict pod, where it crosses (share of the way), how fast it drifts, how near you strip it, how slowly beside it, how long it takes. */
	static final float WRECK_CHANCE = 0.55F;
	static final double WRECK_FROM = 0.30, WRECK_TO = 0.75, WRECK_DRIFT = 0.4, STRIP_RANGE = 16.0, MATCH_SPEED = 0.7, WRECK_R = 7.0;
	static final int STRIP_TICKS = 70;
	// ---- tuning: raiders ----
	/** Where on the way a band may catch you (share), how far behind they begin, how fast they fly, how tough, how far they shoot. */
	static final double RAID_FROM = 0.30, RAID_TO = 0.60, RAID_BEHIND = 420.0, RAIDER_SPEED = 2.3, RAIDER_R = 6.0, FIRE_RANGE = 300.0, STANDOFF = 100.0;
	static final double RAIDER_HP = 5.0, CHIEF_HP = 9.0;
	/** A bolt's speed, how near it must pass to hit, what it does, how long it lives, and the wait between a raider's shots (a base and a spread). */
	static final double BOLT_SPEED = 3.2, BOLT_HIT = 6.0, BOLT_DAMAGE = 3.0;
	static final int BOLT_LIFE = 220, FIRE_BASE = 45, FIRE_SPREAD = 35;
	/** Raiders left this far behind for this long give up the chase (blocks, ticks). */
	static final double LOSE_RANGE = 560.0;
	static final int LOSE_TICKS = 120;
	/** The ki cannon: damage a shot, the wait between shots (a Dart's two guns fire turn about), its reach, and how near the line of the nose a raider must be (blocks, growing with range). */
	static final double CANNON_DAMAGE = 1.0, CANNON_RANGE = 320.0, CANNON_AIM = 8.0, CANNON_AIM_PER_BLOCK = 0.025;
	static final int CANNON_WAIT = 7, DART_WAIT = 4;
	/** The cannon's colour, the beam's, and a raider's fire. */
	static final int CANNON_RGB = 0x9FD0FF, BEAM_RGB = 0xFFD866, BOLT_RGB = 0xFF7A30;
	// ---- tuning: the Maw ----
	/** How far its pull reaches, the skimming band and how near it takes you (each in its own size, from its middle). */
	public static final double MAW_REACH = 8.0, MAW_SKIM = 3.0;
	/** How hard it pulls at the edge of its reach and close in (blocks a tick, a tick), and how fast that pull fades once you're clear of it. */
	static final double PULL_FAR = 0.03, PULL_NEAR = 0.12, PULL_DRAG = 0.96;
	/** Boosted ticks in the band that make a throw, the speed the throw holds, for how long, and the fuel a throw saves. */
	static final int SKIM_MIN = 12, THROW_TICKS = 140;
	public static final int SLING_SAVES = 1;
	static final double THROW_SPEED = 4.4;
	// ---- tuning: the Hollow ----
	/** Thrown back out of it: how fast (blocks a tick), and for how long that holds (ticks). */
	static final double HOLLOW_THROWS = 3.0;
	static final int HOLLOW_THROWN = 60;
	// ---- tuning: posts ----
	/** How near (blocks, from its edge) and how slowly a pod docks at a Patrol post, and how big a post is. */
	static final double DOCK_RANGE = 45.0, DOCK_SPEED = 1.2, POST_R = 16.0;
	/** Worlds with a Patrol post hanging beside them. */
	public static final int[] POST_WORLDS = {ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA};
	/** How far out things are sent to be drawn (blocks): further ones are left out. */
	static final double VIEW = 900.0;
	/** Rocks and bolts are sent only this near (there are many), and nothing past this counts as near the ship at all (blocks). */
	static final double ROCK_VIEW = 420.0, NEAR = 1700.0;
	/** A place is known once a ship has been this near it (blocks). */
	static final double KNOWS = 420.0;
	/** Every place in deep space a pod can fly into: home, the six far worlds, the giant, the Black Reef and Solmere. */
	static final int[] WORLDS = java.util.stream.IntStream.concat(java.util.stream.IntStream.of(ZFighterSpace.HOME_INDEX, ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA, ZFighterSpace.CINDER,
		ZFighterSpace.MAW, ZFighterSpace.VERDANT, ZFighterSpace.GIANT, ZFighterSpace.REEF, ZFighterSpace.SOLMERE, ZFighterSpace.HALFDAY,
		ZFighterSpace.FATHOM, ZFighterSpace.TWAIN, ZFighterSpace.CULLET, ZFighterSpace.LONGBONE, ZFighterSpace.WORKS, ZFighterSpace.HUSH, ZFighterSpace.WROTH, ZFighterSpace.SPARED, ZFighterSpace.DIMMET),
		java.util.Arrays.stream(OuterWorld.values()).mapToInt(OuterWorld::course)).toArray();

	/** What a tick of the crossing came to. */
	public enum Result {
		FLYING, ARRIVED, DOCKED, CRASHED
	}

	/** The lines the HUD shows ({@code State.notice}'s low eight bits). */
	public static final int N_RAIDERS = 1, N_LOST = 2, N_BEATEN = 3, N_STRIPPED = 4, N_MINED = 5, N_THROWN = 6, N_CAUGHT = 7, N_SHIELD_DOWN = 8,
		N_NO_CANNON = 9, N_NO_BEAM = 10, N_MATCH = 11, N_NOTHING = 12, N_AUTO_ON = 13, N_AUTO_OFF = 14, N_CAN_DOCK = 15, N_WRECK = 16, N_ROCKS = 17,
		N_MAW = 18, N_HULL_LOW = 20, N_OFF_COURSE = 21, N_COURSE = 22, N_DRINK = 23, N_HOT = 24, N_DRY = 25,
		N_JUMP_AIM = 26, N_JUMP_BLOCKED = 27, N_JUMP_NEAR = 28, N_JUMP_FUEL = 29, N_JUMPED = 30, N_SNARED = 31, N_FREE = 32, N_DROPPED = 33, N_TOGETHER = 34,
		N_TOO_FAST = 35, N_ADRIFT = 36, N_CONVOY = 37, N_AMBUSH = 38, N_RESCUED = 39, N_CONVOY_SAVED = 40, N_CONVOY_LOST = 41, N_THERE = 42, N_STOP = 43, N_PAD = 44, N_BENT = 45, N_TORN = 46,
		N_PATROL = 47, N_PATROL_AFTER = 48, N_LINER = 49, N_LINER_BROKEN = 50, N_RAID_SHIP = 51, N_BATTERED = 52, N_BREACH = 53, N_BOARD = 54, N_POD_COMING = 55, N_BOARDED = 56, N_ALONGSIDE = 57, N_CRY = 58, N_CRY_FOUND = 59, N_RAM = 60, N_AUTO_TO = 61, N_TRADER = 62, N_ASKED = 63, N_TROUBLE = 64, N_WRECKED = 68, N_CALLED = 69;
	/** The sun's mark among the worlds in the way (a world's index otherwise): it bounces the pod off as a world does. */
	public static final int SUN_ORE = -2;

	private final RandomSource random;
	public final int from;
	/** The world marked as the course, and the one flown into (or docked at) at the end. */
	private int to, entered;
	/** Why the pod can't come down on a world (by index), or null when it can. */
	private final IntFunction<@Nullable Component> gate;
	/** How far off the course was when it was set (blocks), and how far the pod has flown. */
	private double route, flown;
	private final boolean cannon, shieldFitted, beam, towing;
	private final double ownSpeed;
	private double speedScale;
	private final int read;
	private final int heightClass;
	/** What is near this ship this tick: its own marks (the Maw, the posts) and all of {@link SpaceField}'s within {@link #NEAR}. */
	private final List<SpaceBody> bodies = new ArrayList<>();
	private final List<SpaceBody> own = new ArrayList<>();
	/** The band that came for this ship. */
	private final List<SpaceBody> hunters = new ArrayList<>();
	/** The last server tick it was out here. */
	int seen;
	/** Whether the Patrol wants the pilot, and whether they hold the throne on Solmere, looked at now and then. */
	private boolean wanted, throned;
	/** What convoys' owners have to thank the pilot for, and the pilot is still to be paid. */
	private int owed;
	/** The worlds and the sun, where they are now. */
	private final List<SpaceBody> worlds = new ArrayList<>();
	// the pod
	private final ShipHull make;
	private final ShipHandling ship;
	private final ShipJump jump;
	private final ShipPower power = new ShipPower();
	/** The ship itself, whose parts a blow can bend or tear off; what its hull has lost since the last one went, and those torn off (as {@link PodPart} bits). */
	private SpaceCraft craft;
	/** How big it is for what it bumps into. */
	private final double size;
	private double strain, surge;
	/** Who is at the controls. */
	private java.util.@Nullable UUID pilot;
	private int torn;
	private double px, py, pz, hull, hullMax, shield, boost = 1.0;
	/** What is in the tank and the most it holds, the share of a boost's fuel it burns, and how hot the hull is (0 to 1). */
	private double fuel, heat;
	private final double fuelMost, thrift;
	private double pullX, pullY, pullZ;
	private boolean auto, boosting, burning;
	private int sinceHit = 1000, throwTicks, skimTicks, shot, shotAt = -1, toolTarget = -1, toolProgress, toolMax = 1, noticeSeq, notice, noticeArg;
	/** The tool key is still down from asking a trader over. */
	private boolean asked;
	private int resting, clearFor, tick, coolCannon, nextHint, nextBounce;
	private int flags;
	private boolean thrown, raidSpawned;
	private double raidAt;
	private int band;
	/** Just out of the Maw: its pull lets the pod go. */
	private boolean leavingMaw;
	private double bodyRel;
	private @Nullable SpaceBody maw;
	private final List<SpaceBody> posts = new ArrayList<>();
	/** The places that stay put, and which of them the pilot has been near. */
	private final List<SpaceBody> places = new ArrayList<>();
	private int known;
	/** The post or stop to dock at now (a course), or -1; and the trade stop a pad is lit at for this ship, and which pad. */
	private int docking = -1, lit = -1, pad;
	private @Nullable Entity boards;
	/** It's going in through the Parthenon's hull. */
	private boolean rams, folds;
	/** The fold, for a ship with a Waydial drive; else null. */
	private @Nullable SpaceBody fold;

	/**
	 * Out in deep space from world {@code from} (an index; {@link ZFighterSpace#HOME_INDEX} for home) at {@code start}, facing the
	 * course, world {@code to}. {@code read} is the pilot's read charts, {@code fuel} what is in the tank, {@code thrift} the share of
	 * a boost's fuel this pod burns, and {@code gate} says why a world won't have it.
	 */
	public PodSpace(ServerPlayer player, PodEntity pod, int from, int to, boolean auto, int read, boolean towing, float flightShare, Vec3 start, double fuel,
		double thrift, IntFunction<@Nullable Component> gate) {
		this(player, new SpaceCraft.PodCraft(pod), from, to, auto, read, towing, flightShare, start, fuel, thrift, gate);
	}

	PodSpace(ServerPlayer player, SpaceCraft pod, int from, int to, boolean auto, int read, boolean towing, float flightShare, Vec3 start, double fuel,
		double thrift, IntFunction<@Nullable Component> gate) {
		this.craft = pod;
		this.size = pod.size();
		this.make = pod.hull();
		this.ship = new ShipHandling(this.make.feel);
		this.random = player.getRandom();
		this.jump = new ShipJump(this, this.random);
		this.from = from;
		this.gate = gate;
		this.px = start.x;
		this.py = start.y;
		this.pz = start.z;
		this.cannon = this.make.guns || pod.fitted(PodModules.Kind.KI_CANNON);
		this.shieldFitted = pod.fitted(PodModules.Kind.SHIELD);
		this.beam = pod.fitted(PodModules.Kind.MINING_BEAM);
		this.towing = towing;
		this.heightClass = pod.grade();
		this.ownSpeed = PodFlight.classSpeed(flightShare) * this.make.cruise * (towing ? PodTow.SLOW : 1.0);
		this.read = read;
		this.auto = auto;
		this.hullMax = this.make.hull + HULL_PER_CLASS * this.heightClass;
		this.hull = this.hullMax;
		this.shield = this.shieldFitted ? SHIELD_MAX : 0.0;
		this.fuel = fuel;
		this.fuelMost = pod.tank();
		this.thrift = thrift;
		this.leavingMaw = from == ZFighterSpace.MAW;
		course(to);
		Vec3 way = ahead().subtract(start);
		if (way.lengthSqr() > 1.0E-4) {
			way = way.normalize();
			this.ship.yaw = Math.toDegrees(Math.atan2(way.x, way.z));
			this.ship.pitch = Math.toDegrees(Math.asin(Mth.clamp(way.y, -1.0, 1.0)));
			this.ship.vx = way.x * PodFlight.CRUISE * 0.4;
			this.ship.vy = way.y * PodFlight.CRUISE * 0.4;
			this.ship.vz = way.z * PodFlight.CRUISE * 0.4;
		}
		fill(player);
	}

	/** Marks world {@code index} as the course. */
	private void course(int index) {
		this.to = index;
		this.route = Math.max(1.0, toWorldAhead());
		// (a way past the Hollow is slower: its pull drags at the pod)
		this.speedScale = this.ownSpeed * (index < SpacePlaces.COURSE && ZFighterSpace.skirtsHollow(this.from, index) ? HOLLOW_DRAG : 1.0);
	}

	/** The world flown into, or whose post the pod docked at ({@link SpacePlaces#COURSE} and its number for a trade stop). */
	public int entered() {
		return this.entered;
	}

	/** The ship of blocks it has come alongside to board, or null. */
	public @Nullable Entity boards() {
		return this.boards;
	}

	/** Whether it's going in through the Parthenon's hull. */
	public boolean rams() {
		return this.rams;
	}

	/** The nearest world to the pod that will have it ({@code or} when none will). */
	public int nearest(int or) {
		int found = or;
		double best = Double.MAX_VALUE;
		for (SpaceBody world : this.worlds) {
			double off = world.pos().distanceTo(shipPos()) - world.r;
			if (world.ore != SUN_ORE && world.ore != SpacePlaces.STAR && !SpacePlaces.falls(world.ore) && world.ore != ZFighterSpace.MAW && off < best && this.gate.apply(world.ore) == null) {
				found = world.ore;
				best = off;
			}
		}
		return found;
	}

	/** The world it left. */
	public int from() {
		return this.from;
	}

	/** The world marked as the course. */
	public int course() {
		return this.to;
	}

	/** The ship {@code player} is at the controls of out here, or null. */
	public static @Nullable PodSpace flownBy(ServerPlayer player) {
		for (PodSpace ship : SpaceField.FIELD.ships) {
			if (player.getUUID().equals(ship.pilot)) {
				return ship;
			}
		}
		return null;
	}

	/** From the star map, under way: the course is {@code index} now, and the autopilot takes it there if {@code auto}. A world that won't have the ship is said to, and nothing changes. */
	public void order(ServerPlayer player, int index, boolean auto) {
		Component refused = index < SpacePlaces.COURSE ? this.gate.apply(index) : null;
		if (refused != null) {
			player.sendOverlayMessage(refused.copy().withStyle(ChatFormatting.GRAY));
			return;
		}
		if (index != this.to) {
			course(index);
		}
		this.auto = auto;
		notice(auto ? N_AUTO_TO : N_COURSE, index + 1);
	}

	public boolean auto() {
		return this.auto;
	}

	/** What is left in the tank, and the most it holds. */
	public double fuel() {
		return this.fuel;
	}

	public double fuelMost() {
		return this.fuelMost;
	}

	/** How far along the way the pod is, 0 to 1: how much nearer the course's air it is than when it was set. */
	public double progress() {
		return Mth.clamp(1.0 - toWorldAhead() / this.route, 0.0, 1.0);
	}

	/** The middle of the course. */
	Vec3 ahead() {
		// (bound for something in another galaxy, the way is by the tear or the Hollow)
		return FarShore.toward(shipPos(), whole());
	}

	/** The middle of the course itself, whichever sun it's by. */
	private Vec3 whole() {
		Vec3 centre = SpacePlaces.centre(this.to);
		return centre == null ? SpaceFlight.homeCentre() : centre;
	}

	/** Whether the course is in another galaxy, so what's ahead is the tear or the Hollow. */
	private boolean byTear() {
		return !FarShore.together(shipPos(), whole());
	}

	double toWorldAhead() {
		return Math.max(0.0, ahead().distanceTo(shipPos()) - courseSize());
	}

	/** How far from its middle the course is reached (blocks): a world's air, or as near a place as a ship stops. */
	double courseSize() {
		if (byTear()) {
			return 0.0;
		}
		if (this.craft.walked() && SpacePlaces.is(this.to) && SpacePlaces.at(this.to).decked()) {
			// (too big for a pad: she lies alongside)
			return SpacePlaces.at(this.to).r() + this.size + 2.0;
		}
		return SpacePlaces.reach(this.to);
	}

	/** The hull it has left (0 to 1), and to begin with so much. */
	double hullShare() {
		return Mth.clamp(this.hull / this.hullMax, 0.0, 1.0);
	}

	void hullShare(double share) {
		this.hull = this.hullMax * Mth.clamp(share, 0.05, 1.0);
	}

	/** {@code much} more in the tank, put there under way. */
	void fill(double much) {
		this.fuel = Mth.clamp(this.fuel + much, 0.0, this.fuelMost);
	}

	/** How fast it goes (blocks a tick). */
	double speed() {
		return this.ship.speed();
	}

	/** Where the pod is in deep space. */
	public Vec3 podAt() {
		return shipPos();
	}

	/** Which way the pod's nose points in deep space. */
	public Vec3 nose() {
		return forward();
	}

	/** How far the pod leans (degrees; its left side down when it is more than 0). */
	public float lean() {
		return (float) this.ship.bank;
	}

	/** How long a jump winds up (ticks), and how near the nose must keep to a snare's ring (cosine): for the client's cockpit. */
	public static final int WIND_UP = ShipJump.WIND_UP;
	public static final double RING_COS = ShipJump.RING_COS;

	/** Whether notice {@code id}'s number is a world's (its index and one). */
	/** Whether notice {@code id}'s number is one of the ship's pieces (the place of its bit). */
	public static boolean namesPart(int id) {
		return id == N_BENT || id == N_TORN;
	}

	public static boolean namesWorld(int id) {
		return switch (id) {
			case N_OFF_COURSE, N_COURSE, N_JUMP_AIM, N_JUMP_BLOCKED, N_JUMP_NEAR, N_JUMP_FUEL, N_JUMPED, N_TOO_FAST, N_THERE, N_CRY, N_CRY_FOUND, N_AUTO_TO -> true;
			default -> false;
		};
	}

	// ---------------------------------------------------------------- for the jump (ShipJump)

	/** The course is world {@code index} now, as the ship gone along with has it. */
	void follow(int index) {
		if (index != this.to) {
			course(index);
		}
		byHand();
	}

	/** The autopilot lets go. */
	void byHand() {
		this.auto = false;
	}

	/** How many raiders wait on this way and haven't come yet (0: none). */
	int snareBand() {
		return this.raidSpawned || Hollow.over(shipPos()) ? 0 : this.band;
	}

	void burn(double much) {
		this.fuel = Math.max(0.0, this.fuel - much);
	}

	/** Puts the ship at {@code at}, going {@code way}. */
	void put(Vec3 at, Vec3 way) {
		this.px = at.x;
		this.py = at.y;
		this.pz = at.z;
		this.ship.vx = way.x;
		this.ship.vy = way.y;
		this.ship.vz = way.z;
		this.pullX = this.pullY = this.pullZ = 0.0;
		this.clearFor = 0;
	}

	/** Whether anything stands on the line along {@code way} for {@code far} blocks, but for the course at its end: a world, the sun or a rock, {@code room} past its edge. */
	boolean blocked(Vec3 way, double far, double room) {
		List<SpaceBody> all = new ArrayList<>(this.worlds);
		all.addAll(this.bodies);
		for (SpaceBody b : all) {
			if (b.done || b.kind != PodFlight.ROCK && b.kind != PodFlight.PLANET || b.kind == PodFlight.PLANET && b.ore == this.to) {
				continue;
			}
			Vec3 rel = b.pos().subtract(shipPos());
			double along = rel.dot(way);
			if (along > 0.0 && along < far && rel.subtract(way.scale(along)).length() < b.r + room) {
				return true;
			}
		}
		return false;
	}

	/** Dropped out of a jump with raiders round it ({@code least} of them at the fewest), among rocks; {@code ready} when the pilot chose to. */
	void ambush(ServerPlayer player, int least, boolean ready) {
		Vec3 at = shipPos();
		notice(N_DROPPED, 0);
		if (SpaceField.FIELD.raidersBy(at, SNARE_OFF * 2.0)) {
			// (dropped out beside a friend: one band for you both)
			this.raidSpawned = true;
			return;
		}
		rocks(at, new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0), new Vec3(0.0, 0.0, 1.0), oreAhead(), SNARE_ROCKS, 2.2);
		band(at, forward().scale(-SNARE_OFF * (ready ? 1.2 : 0.8)), Math.max(least, this.band));
	}

	/** {@code count} raiders come at the ship from {@code off}, spread out; the first is their chief. */
	private void band(Vec3 ship, Vec3 off, int count) {
		this.raidSpawned = true;
		this.band = count;
		for (int i = 0; i < count; i++) {
			Vec3 at = ship.add(off).add((this.random.nextDouble() - 0.5) * 160.0, (this.random.nextDouble() - 0.5) * 100.0, (this.random.nextDouble() - 0.5) * 80.0);
			SpaceBody raider = SpaceField.FIELD.raider(at, i == 0);
			this.hunters.add(raider);
		}
	}

	/** A field of rocks round {@code middle}, {@code wide} times as spread out as one on the way, the ore of world {@code ore} in them; none on the ship or in a world's air. */
	private void rocks(Vec3 middle, Vec3 across, Vec3 up, Vec3 along, int ore, int count, double wide) {
		for (int i = 0; i < count; i++) {
			double r = ROCK_R_MIN + this.random.nextDouble() * (ROCK_R_MAX - ROCK_R_MIN);
			Vec3 at = middle.add(across.scale(gauss() * FIELD_SPREAD * 0.5 * wide)).add(up.scale(gauss() * FIELD_SPREAD * 0.35 * wide))
				.add(along.scale(gauss() * FIELD_SPREAD * 0.7 * wide));
			if (!clear(at.x, at.y, at.z, CLEAR_OF_WORLDS + r) || at.distanceTo(shipPos()) < r + 40.0) {
				continue;
			}
			SpaceField.FIELD.rock(at, r, ore);
		}
	}

	/** Whose ores the rocks by the course hold. */
	private int oreAhead() {
		OuterWorld outer = OuterWorld.of(this.to);
		return outer != null ? outer.kind.like : SpacePlaces.galaxy(this.to) != null || OuterTrouble.is(this.to) ? ZFighterSpace.HOME_INDEX : SpacePlaces.is(this.to) ? SpacePlaces.at(this.to).ore() : SpacePlaces.post(this.to) ? this.to - SpacePlaces.POSTS : this.to;
	}

	/** Whether the engine burns this tick, and whether it is boosted. */
	public boolean burning() {
		return this.burning;
	}

	public boolean boosting() {
		return this.boosting;
	}

	Vec3 forward() {
		return new Vec3(this.ship.nose(0), this.ship.nose(1), this.ship.nose(2));
	}

	Vec3 shipPos() {
		return new Vec3(this.px, this.py, this.pz);
	}

	// ---------------------------------------------------------------- what is out there

	/** A mark of this ship's own (the Maw, a post its charts show). */
	/** The fold the Farwatch's hold is in is there for a ship with a Waydial drive, and for no other. */
	private void drive() {
		boolean fitted = this.craft.fitted(PodModules.Kind.WAYDIAL_DRIVE);
		if (fitted == (this.fold != null)) {
			return;
		}
		if (fitted) {
			Vec3 at = SpacePlaces.at(SpacePlaces.COURSE + SpacePlaces.FOLD).centre();
			this.fold = own(PodFlight.PLACE, at.x, at.y, at.z, 0.0);
			this.fold.ore = SpacePlaces.FOLD;
			this.places.add(this.fold);
		} else {
			this.own.remove(this.fold);
			this.places.remove(this.fold);
			this.fold = null;
		}
	}

	/** Whether it has a Waydial drive in it. */
	public boolean drives() {
		return this.fold != null;
	}

	/** Whether it has just been flown into the fold. */
	public boolean folds() {
		return this.folds;
	}

	private SpaceBody own(int kind, double x, double y, double z, double r) {
		SpaceBody body = new SpaceBody(SpaceField.FIELD.id(), kind, x, y, z, r);
		this.own.add(body);
		return body;
	}

	/** What is near now: gathered once a tick. */
	private void gather() {
		this.bodies.clear();
		this.bodies.addAll(this.own);
		Vec3 ship = shipPos();
		for (SpaceBody b : SpaceField.FIELD.bodies) {
			if (b.pos().distanceTo(ship) < NEAR || b.kind == PodFlight.SIGNAL || b.kind == PodFlight.LINER) {
				this.bodies.add(b);
			}
		}
	}

	/** Which way and how fast it goes (blocks a tick). */
	/** The ship of blocks this flies, or null for a pod. */
	@Nullable Entity built() {
		return this.craft.built();
	}

	double size() {
		return this.size;
	}

	Vec3 velocity() {
		return new Vec3(this.ship.vx, this.ship.vy, this.ship.vz);
	}

	/** The owners of a convoy this ship saved {@code left} haulers of have something for its pilot. */
	void thanked(int left) {
		this.owed += left;
	}

	/** Whether ({@code x}, {@code y}, {@code z}) is clear of every world by {@code room} blocks past its air. */
	boolean clear(double x, double y, double z, double room) {
		for (SpaceBody world : this.worlds) {
			if (world.pos().distanceTo(new Vec3(x, y, z)) < world.r + room) {
				return false;
			}
		}
		SpaceBody m = this.maw;
		return m == null || m.pos().distanceTo(new Vec3(x, y, z)) >= m.r * MAW_SKIM;
	}

	/** A world falling on one of ours is a world in the way, and can be landed on, for as long as it's there; so is the Parthenon, but for the landing. */
	private void falling() {
		for (com.jaymospowers.power.zfighter.incursion.Incursion.State state : com.jaymospowers.power.zfighter.incursion.Incursion.now()) {
			int index = SpacePlaces.falling(state.target());
			Vec3 at = SpacePlaces.centre(index);
			if (at != null && this.worlds.stream().noneMatch(w -> w.ore == index)) {
				SpaceBody world = own(PodFlight.PLANET, at.x, at.y, at.z, state.radius());
				world.ore = index;
				this.worlds.add(world);
			}
		}
		com.jaymospowers.power.zfighter.parthenon.Parthenon.Star star = com.jaymospowers.power.zfighter.parthenon.Parthenon.now();
		Vec3 hull = com.jaymospowers.power.zfighter.parthenon.Parthenon.centre(star);
		if (hull != null && this.worlds.stream().noneMatch(w -> w.ore == SpacePlaces.STAR)) {
			SpaceBody body = own(PodFlight.PLANET, hull.x, hull.y, hull.z, star.radius());
			body.ore = SpacePlaces.STAR;
			this.worlds.add(body);
		}
		this.worlds.removeIf(PodSpace::over);
		this.own.removeIf(w -> w.kind == PodFlight.PLANET && over(w));
		if ((SpacePlaces.falls(this.to) || this.to == SpacePlaces.STAR) && SpacePlaces.centre(this.to) == null) {
			course(ZFighterSpace.HOME_INDEX);
		}
	}

	/** Whether {@code world} is one that was falling, or the Parthenon, and is gone. */
	private static boolean over(SpaceBody world) {
		return (SpacePlaces.falls(world.ore) || world.ore == SpacePlaces.STAR) && SpacePlaces.centre(world.ore) == null;
	}

	/** The worlds and the posts where they are now: they go round the sun while the pod flies. */
	private void worldsMove() {
		if (this.tick % 20 == 0) {
			falling();
		}
		for (SpaceBody world : this.worlds) {
			Vec3 at = world.ore == SUN_ORE ? FarShore.sun(shipPos()) : SpacePlaces.centre(world.ore);
			if (world.ore == SUN_ORE) {
				world.r = FarShore.sunRadius(shipPos());
			}
			if (at != null) {
				world.x = at.x;
				world.y = at.y;
				world.z = at.z;
			}
			if (world.ore == ZFighterSpace.MAW && this.maw != null) {
				this.maw.x = world.x;
				this.maw.y = world.y;
				this.maw.z = world.z;
			}
		}
		for (SpaceBody post : this.posts) {
			Vec3 at = postAt(post.ore);
			post.x = at.x;
			post.y = at.y;
			post.z = at.z;
		}
	}

	/** Where world {@code index}'s post hangs: off its bright side, a little over it. */
	public static Vec3 postAt(int index) {
		Vec3 centre = SpaceFlight.centre(index);
		double r = SpaceFlight.size(index);
		Vec3 toSun = SpaceFlight.SUN.subtract(centre).normalize();
		return centre.add(toSun.scale(r * 2.1)).add(0.0, r * 0.4, 0.0);
	}

	private void fill(ServerPlayer player) {
		SpaceBody star = new SpaceBody(0, PodFlight.PLANET, 0.0, 0.0, 0.0, SpaceFlight.SUN_RADIUS);
		star.ore = SUN_ORE;
		this.worlds.add(star);
		for (int index : WORLDS) {
			Vec3 centre = SpaceFlight.centre(index);
			if (centre == null) {
				continue;
			}
			SpaceBody world = new SpaceBody(0, PodFlight.PLANET, centre.x, centre.y, centre.z, SpaceFlight.size(index));
			world.ore = index;
			this.worlds.add(world);
			if (index == ZFighterSpace.MAW) {
				this.maw = own(PodFlight.MAW, centre.x, centre.y, centre.z, world.r);
			}
		}
		for (int world : POST_WORLDS) {
			if (ZFighterSpace.charted(this.read, world)) {
				Vec3 at = postAt(world);
				SpaceBody post = own(PodFlight.POST, at.x, at.y, at.z, POST_R);
				post.ore = world;
				this.posts.add(post);
			}
		}
		for (int i = 0; i < SpacePlaces.ALL.size(); i++) {
			SpacePlaces.Place place = SpacePlaces.ALL.get(i);
			if (i == SpacePlaces.FOLD) {
				// (only a Waydial drive finds it: drive)
				continue;
			}
			Vec3 centre = place.centre();
			SpaceBody mark = own(PodFlight.PLACE, centre.x, centre.y, centre.z, place.r() > 0.0 && place.kind() != SpacePlaces.Kind.HULK ? place.r() : 0.0);
			mark.ore = i;
			this.places.add(mark);
		}
		drive();
		worldsMove();
		// the rest lies along the way to the course: across it, up from it, and so far along
		Vec3 start = shipPos(), along = ahead().subtract(start).normalize();
		Vec3 up = new Vec3(0.0, 1.0, 0.0).subtract(along.scale(along.y));
		up = up.lengthSqr() < 1.0E-6 ? new Vec3(1.0, 0.0, 0.0) : up.normalize();
		Vec3 across = up.cross(along).normalize();
		// (another ship's rocks may lie there already)
		int fields = SpaceField.FIELD.ships.isEmpty() ? FIELDS + (this.route >= LONG_WAY ? 1 : 0) : 0;
		for (int f = 0; f < fields; f++) {
			double share = 0.15 + 0.7 * (f + this.random.nextDouble() * 0.6) / fields;
			double cx = (this.random.nextDouble() * 2.0 - 1.0) * FIELD_OFF;
			double cy = (this.random.nextDouble() * 2.0 - 1.0) * FIELD_OFF * 0.6;
			double cz = this.route * share;
			OuterWorld left = OuterWorld.of(this.from);
			int ore = this.random.nextBoolean() ? left != null ? left.kind.like : this.from : oreAhead();
			int count = ROCKS_MIN + this.random.nextInt(ROCKS_MAX - ROCKS_MIN + 1);
			rocks(start.add(across.scale(cx)).add(up.scale(cy)).add(along.scale(cz)), across, up, along, ore, count, 1.0);
		}
		if (fields > 0 && this.random.nextFloat() < WRECK_CHANCE) {
			double share = WRECK_FROM + this.random.nextDouble() * (WRECK_TO - WRECK_FROM);
			double side = this.random.nextBoolean() ? 1.0 : -1.0;
			Vec3 at = start.add(across.scale(side * (90.0 + this.random.nextDouble() * 50.0))).add(up.scale((this.random.nextDouble() - 0.5) * 60.0))
				.add(along.scale(this.route * share));
			if (clear(at.x, at.y, at.z, CLEAR_OF_WORLDS + WRECK_R)) {
				SpaceBody wreck = SpaceField.FIELD.add(PodFlight.WRECK, at.x, at.y, at.z, WRECK_R);
				Vec3 drift = across.scale(-side * WRECK_DRIFT).add(up.scale((this.random.nextDouble() - 0.5) * 0.1));
				wreck.vx = drift.x;
				wreck.vy = drift.y;
				wreck.vz = drift.z;
				wreck.maxHp = wreck.hp = 1.0;
			}
		}
		this.band = ZFighterRaiders.spaceBand(player, this.random);
		this.raidAt = RAID_FROM + this.random.nextDouble() * (RAID_TO - RAID_FROM);
	}

	private double gauss() {
		return Mth.clamp(this.random.nextGaussian(), -2.0, 2.0) * 0.5;
	}

	// ---------------------------------------------------------------- one tick

	/** What the pilot asks of the pod this tick: from their keys (in the world, as any rider) and the autopilot key. */
	private record Stick(Vec3 look, boolean forward, boolean boost, boolean brake, boolean slide, boolean fire, boolean tool) {
		boolean any() {
			return this.forward || this.boost || this.brake || this.slide;
		}
	}

	private Stick stick(ServerPlayer player) {
		if (!this.craft.steered(player)) {
			// nobody at the wheel: she holds her head, and brakes (the autopilot goes on by itself)
			return new Stick(forward(), false, false, !this.auto, false, false, false);
		}
		Input keys = player.getLastClientInput();
		boolean walked = this.craft.walked();
		// (a ship you walk about in turns to the look only with her engine on, so the one at the wheel can look about)
		return new Stick(walked && !keys.forward() && !keys.sprint() ? forward() : player.getLookAngle(), keys.forward(), keys.sprint(), keys.backward(),
			PodFlight.input(player).has(PodFlight.SLIDE_KEY), keys.jump(), keys.shift() && !walked);
	}

	/** One tick of the crossing, for {@code player} flying {@code pod}; what it came to. */
	public Result tick(ServerPlayer player, PodEntity pod, @Nullable ServerPlayer guest) {
		return tick(player, new SpaceCraft.PodCraft(pod), guest == null ? List.of() : List.of(guest));
	}

	/** One tick of the crossing, for {@code player} flying {@code pod} with {@code others} aboard. */
	Result tick(ServerPlayer player, SpaceCraft pod, List<ServerPlayer> guest) {
		this.tick++;
		this.craft = pod;
		pod.maim(this.ship);
		SpaceField.FIELD.ship(this, pod.level().getServer().getTickCount());
		gather();
		about(player);
		Stick in = stick(player);
		this.pilot = pod.steered(player) ? player.getUUID() : null;
		if (pod.steered(player) && PodFlight.toggled(player)) {
			// looking at a world: it's the course now, and the autopilot takes the pod there
			int seen = lookedAt(player.getLookAngle());
			if (seen != NOWHERE && (seen != this.to || !this.auto)) {
				boolean fresh = seen != this.to;
				course(seen);
				this.auto = true;
				notice(fresh ? N_COURSE : N_AUTO_ON, seen + 1);
			} else {
				this.auto = !this.auto;
				notice(this.auto ? N_AUTO_ON : N_AUTO_OFF, 0);
			}
		}
		if (this.auto && pod.steered(player) && in.any()) {
			this.auto = false;
			notice(N_AUTO_OFF, 0);
		}
		if (pod.steered(player)) {
			power(player);
		}
		this.flags = 0;
		// (what power the engines have shows more in the boost than at cruise)
		double engines = this.power.share(ShipPower.ENGINES);
		double cruise = PodFlight.CRUISE * this.speedScale * (1.0 + (engines - 1.0) * 0.2),
			fast = PodFlight.BOOST * this.speedScale / this.make.cruise * this.make.boost * (1.0 + (engines - 1.0) * 0.35) * pod.bell();
		fast = Math.max(fast, cruise * 1.2);
		steer(in, cruise);
		if (this.jump.tick(player, pod.level(), pod.steered(player) && PodFlight.input(player).has(PodFlight.JUMP_KEY), pod.steered(player) && in.brake())) {
			// the leap has it, or a snare: it goes nowhere of itself
			this.boosting = false;
			this.burning = this.jump.leaping();
			this.flags |= this.jump.leaping() ? PodFlight.F_LEAP : PodFlight.F_SNARED;
			worldsMove();
			send(player, guest);
			return Result.FLYING;
		}
		fly(player, in, cruise, fast);
		worldsMove();
		sun(pod.level());
		// the Maw pulls (and may throw or take)
		Result maw = mawPull(this.boosting);
		if (maw != Result.FLYING) {
			return maw;
		}
		hollowPull();
		double vx = this.ship.vx + this.pullX, vy = this.ship.vy + this.pullY, vz = this.ship.vz + this.pullZ;
		this.px += vx;
		this.py += vy;
		this.pz += vz;
		this.flown += Math.sqrt(vx * vx + vy * vy + vz * vz);
		ServerLevel level = pod.level();
		tear(player, level, guest);
		others(player, level, guest);
		hollow(player, level, guest);
		dark(player, level, guest);
		this.folds = this.fold != null && Fold.into(new Vec3(this.px - vx, this.py - vy, this.pz - vz), new Vec3(vx, vy, vz));
		if (this.folds) {
			if (!pod.walked()) {
				return Result.DOCKED;
			}
			// (too big for the bay: she waits outside while those aboard go in)
			put(Fold.out(shipPos().add(shipPos().subtract(Fold.AT)).add(0.0, 1.0, 0.0), this.size), Vec3.ZERO);
			course(ZFighterSpace.HOME_INDEX);
			this.auto = false;
			return Result.FLYING;
		}
		if (touch(player, level)) {
			return Result.ARRIVED;
		}
		// bodies
		this.bodyRel = 0.0;
		Result hit = collide(level);
		if (hit != Result.FLYING) {
			return hit;
		}
		for (SpaceBody post : this.posts) {
			if (pod.walked() || post.pos().distanceTo(shipPos()) - post.r > DOCK_RANGE) {
				continue;
			}
			this.flags |= PodFlight.F_CAN_DOCK;
			if (this.ship.speed() <= DOCK_SPEED && in.tool()) {
				this.entered = post.ore;
				return Result.DOCKED;
			}
			if (this.tick >= this.nextHint) {
				notice(N_CAN_DOCK, 0);
				this.nextHint = this.tick + 160;
			}
		}
		if (pod.walked() && this.tick >= this.nextHint && this.ship.speed() <= DOCK_SPEED) {
			// (too big to dock: whoever is aboard can cross on a line)
			boolean by = SpaceField.FIELD.raidShips.hanging(shipPos(), DOCK_RANGE) != null;
			for (SpaceBody place : this.places) {
				by |= SpacePlaces.ALL.get(place.ore).decked() && place.pos().distanceTo(shipPos()) - place.r <= DOCK_RANGE;
			}
			if (by) {
				notice(N_ALONGSIDE, 0);
				this.nextHint = this.tick + 1200;
			}
		}
		if (!pod.walked()) {
			// through the side of a raiders' ship that hangs dead, or onto the deck of one of ours
			SpaceBody hulk = SpaceField.FIELD.raidShips.hanging(shipPos(), DOCK_RANGE);
			Entity ours = hulk == null ? Wayfarers.alongside(pod.level().getServer(), shipPos(), DOCK_RANGE) : null;
			if (hulk != null || ours != null) {
				this.flags |= PodFlight.F_CAN_DOCK;
				if (this.ship.speed() <= DOCK_SPEED && in.tool()) {
					this.boards = hulk != null ? hulk.built : ours;
					return Result.DOCKED;
				}
				if (this.tick >= this.nextHint) {
					notice(hulk != null ? N_BREACH : N_BOARD, 0);
					this.nextHint = this.tick + 160;
				}
			}
		}
		trader(player, level, in);
		if (OuterTroubles.wreck(shipPos()) != null) {
			this.flags |= PodFlight.F_CAN_DOCK;
			if (in.tool() && this.ship.speed() <= DOCK_SPEED) {
				OuterTroubles.through(player, shipPos());
			} else if (this.tick >= this.nextHint) {
				notice(N_WRECKED, 0);
				this.nextHint = this.tick + 200;
			}
		}
		if (this.tick % 40 == 0) {
			OuterTrouble trouble = OuterTroubles.heard(player);
			if (trouble != null) {
				notice(N_TROUBLE + trouble.what().ordinal(), 0);
				level.playSound(null, this.px, this.py, this.pz, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT, 1.4F, 0.6F);
			}
		}
		com.jaymospowers.power.zfighter.parthenon.Parthenon.Star star = com.jaymospowers.power.zfighter.parthenon.Parthenon.now();
		Vec3 plates = pod.walked() || !star.holds() ? null : com.jaymospowers.power.zfighter.parthenon.Parthenon.centre(star);
		if (plates != null && plates.distanceTo(shipPos()) - star.radius() <= DOCK_RANGE) {
			// through the side of the Parthenon
			this.flags |= PodFlight.F_CAN_DOCK;
			if (this.ship.speed() <= DOCK_SPEED && in.tool()) {
				this.rams = true;
				return Result.DOCKED;
			}
			if (this.tick >= this.nextHint) {
				notice(N_RAM, 0);
				this.nextHint = this.tick + 160;
			}
		}
		for (SpaceBody place : this.places) {
			if (pod.walked() || !SpacePlaces.ALL.get(place.ore).decked() || place.pos().distanceTo(shipPos()) - place.r > DOCK_RANGE) {
				continue;
			}
			this.flags |= PodFlight.F_CAN_DOCK;
			if (this.ship.speed() <= DOCK_SPEED && in.tool()) {
				this.docking = SpacePlaces.COURSE + place.ore;
			} else if (this.tick >= this.nextHint) {
				notice(N_STOP, 0);
				this.nextHint = this.tick + 160;
			}
		}
		if (!pod.walked()) {
			keepPad(level);
		}
		if (this.docking >= 0) {
			this.entered = SpacePlaces.post(this.docking) ? this.docking - SpacePlaces.POSTS : this.docking;
			return Result.DOCKED;
		}
		if (!pod.walked()) {
			tools(player, level, in, vx, vy, vz);
		}
		cannon(player, level, in);
		raiders(player);
		this.shield = Math.min(this.shieldFitted ? SHIELD_MAX : 0.0, this.shield + (this.sinceHit++ > SHIELD_DELAY ? SHIELD_MEND * this.power.share(ShipPower.SHIELDS) * this.power.share(ShipPower.SHIELDS) : 0.0));
		if (this.hull <= 0.0) {
			return Result.CRASHED;
		}
		if (this.hull < this.hullMax * 0.3 && this.tick % 200 == 0) {
			notice(N_HULL_LOW, 0);
		}
		send(player, guest);
		return Result.FLYING;
	}

	/** By a trader's ship that waits for you ({@link OuterCrews}): slow, and the tool key has its trader come over. Once a press. */
	private void trader(ServerPlayer player, ServerLevel level, Stick in) {
		com.jaymospowers.power.zfighter.outer.OuterShips.Ship by = OuterCrews.by(level, shipPos());
		boolean calls = by == null && OuterTroubles.calls(shipPos());
		if (by == null && !calls) {
			this.asked = in.tool();
			return;
		}
		this.flags |= PodFlight.F_CAN_DOCK;
		if (in.tool() && this.ship.speed() <= DOCK_SPEED) {
			if (!this.asked) {
				this.asked = true;
				// (the engines are cut while they're over, or you'd slide away from them)
				this.ship.vx = this.ship.vy = this.ship.vz = 0.0;
				notice(N_ASKED, 0);
				if (calls) {
					OuterTroubles.ask(player, shipPos());
				} else {
					OuterCrews.ask(player, by);
				}
			}
			return;
		}
		this.asked &= in.tool();
		if (this.tick >= this.nextHint) {
			notice(calls ? N_CALLED : N_TRADER, 0);
			this.nextHint = this.tick + 300;
		}
	}

	/** The pilot's power keys: a point to the engines, the guns or the shields, or even again. */
	private void power(ServerPlayer player) {
		int pressed = PodFlight.power(player);
		if (pressed == 0) {
			return;
		}
		switch (pressed) {
			case PodFlight.POWER_ENGINES -> this.power.to(ShipPower.ENGINES);
			case PodFlight.POWER_GUNS -> this.power.to(ShipPower.GUNS);
			case PodFlight.POWER_SHIELDS -> this.power.to(ShipPower.SHIELDS);
			default -> this.power.even();
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.COMPARATOR_CLICK, SoundSource.PLAYERS, 0.6F, pressed == PodFlight.POWER_EVEN ? 0.8F : 1.3F);
	}

	/** The pod after the world's glare, as the client is told, to {@code player} and any passenger. */
	private void send(ServerPlayer player, List<ServerPlayer> guests) {
		if (this.auto) {
			this.flags |= PodFlight.F_AUTO;
		}
		if (this.shieldFitted) {
			this.flags |= PodFlight.F_SHIELD;
		}
		if (this.cannon) {
			this.flags |= PodFlight.F_CANNON;
		}
		if (this.beam) {
			this.flags |= PodFlight.F_BEAM;
		}
		if (this.towing) {
			this.flags |= PodFlight.F_TOW;
		}
		if (!raidersAlive().isEmpty()) {
			this.flags |= PodFlight.F_ALERT;
		}
		if (this.sinceHit < 6) {
			this.flags |= PodFlight.F_HIT;
		}
		List<PodFlight.Obj> objs = new ArrayList<>();
		Vec3 ship = shipPos();
		for (SpaceBody b : this.bodies) {
			if (b.done && b.kind != PodFlight.WRECK) {
				continue;
			}
			double off = b.pos().distanceTo(ship) - b.r;
			if (!FarShore.together(b.pos(), ship) || b.kind == PodFlight.PLACE && SpacePlaces.farTear(b.ore) && !FarShore.open()) {
				// (by the other sun, or a way that's shut)
				continue;
			}
			boolean marked = switch (b.kind) {
				case PodFlight.MAW, PodFlight.POST, PodFlight.SIGNAL, PodFlight.LINER -> true;
				case PodFlight.RAID_SHIP -> off < VIEW || b.look == RaidShips.TAKEN;
				case PodFlight.PLACE -> off < VIEW || (this.known & 1 << b.ore) != 0 || this.to == SpacePlaces.COURSE + b.ore;
				case PodFlight.ROCK, PodFlight.BOLT -> off < ROCK_VIEW;
				default -> off < VIEW;
			};
			if (!marked) {
				continue;
			}
			float f = b.maxHp <= 0.0 ? 1.0F : (float) Mth.clamp(b.hp / b.maxHp, 0.0, 1.0);
			if (b.kind == PodFlight.WRECK) {
				f = b.done ? 0.0F : (float) b.progress / (b.look == SpaceSignals.LOOK_HULK ? STRIP_TICKS * 3 : STRIP_TICKS);
			}
			int tag = switch (b.kind) {
				case PodFlight.ROCK, PodFlight.PLACE -> b.ore + 1;
				case PodFlight.WRECK -> b.look;
				case PodFlight.RAIDER -> SpaceFlyer.packed(b, b.look == SpaceTraffic.LOOK_OUTRIDER ? b.look : b.chief ? SpaceTraffic.LOOK_CHIEF : SpaceTraffic.LOOK_HUNTER);
				case PodFlight.CUTTER -> SpaceFlyer.packed(b, b.after == this ? 1 : 0);
				case PodFlight.RAID_SHIP -> SpaceFlyer.packed(b, b.look);
				case PodFlight.BOLT -> b.friend ? 1 : 0;
				default -> b.chief ? 1 : 0;
			};
			Vec3 at = b.pos();
			objs.add(new PodFlight.Obj(b.id, b.kind, (float) at.x, (float) at.y, (float) at.z, (float) b.r, f, tag));
		}
		if (this.jump.snared()) {
			Vec3 ring = this.jump.ring();
			objs.add(new PodFlight.Obj(0, PodFlight.RING, (float) ring.x, (float) ring.y, (float) ring.z, 8.0F, (float) this.jump.hold(), 0));
		}
		int eta = PodFlight.runTicks(toWorldAhead(), PodFlight.CRUISE * this.speedScale);
		Vec3 at = podAt();
		Vec3 nose = nose();
		float yawDeg = (float) Math.toDegrees(Math.atan2(-nose.x, nose.z)), pitchDeg = (float) -Math.toDegrees(Math.asin(Mth.clamp(nose.y, -1.0, 1.0)));
		PodFlight.State state = new PodFlight.State(PodFlight.PHASE_SPACE, this.flags, (float) this.ship.speed(), (float) progress(), eta, (float) (this.hull / this.hullMax),
			(float) (this.shieldFitted ? this.shield / SHIELD_MAX : 0.0), (float) this.boost, (float) (this.fuel / this.fuelMost), (float) this.heat, (float) this.jump.charge(), this.power.packed(), (float) at.x, (float) at.y, (float) at.z, yawDeg, pitchDeg,
			this.from, this.to, this.read, this.noticeSeq << 8 | this.notice, this.noticeArg, this.shot, this.shotAt, this.toolTarget,
			this.toolMax <= 0 ? 0.0F : (float) this.toolProgress / this.toolMax, (float) this.bodyRel, objs);
		PodFlight.State deck = null;
		for (ServerPlayer to : guests.isEmpty() ? List.of(player) : aboard(player, guests)) {
			if (this.craft.steered(to) || !this.craft.walked()) {
				ServerPlayNetworking.send(to, state);
			} else {
				// (on her deck there's no cockpit: only what is out there, and what matters)
				deck = deck == null ? state.with(this.flags | PodFlight.F_DECK) : deck;
				ServerPlayNetworking.send(to, deck);
			}
		}
	}

	private static List<ServerPlayer> aboard(ServerPlayer player, List<ServerPlayer> guests) {
		List<ServerPlayer> all = new ArrayList<>(guests);
		all.add(player);
		return all;
	}

	void notice(int id, int arg) {
		this.notice = id;
		this.noticeArg = arg;
		this.noticeSeq = (this.noticeSeq + 1) & 0xFFFF;
	}

	// ---------------------------------------------------------------- steering

	/** By hand the nose turns toward where the pilot looks; on the autopilot, toward the way. */
	private void steer(Stick in, double cruise) {
		Vec3 want = this.auto ? autoHeading() : in.look();
		if (want.lengthSqr() < 1.0E-6) {
			return;
		}
		want = want.normalize();
		this.ship.steer(Math.toDegrees(Math.atan2(want.x, want.z)), Math.toDegrees(Math.asin(Mth.clamp(want.y, -1.0, 1.0))), PITCH_MAX, cruise);
	}

	/** The engine, the boost and the brakes: which way the pod goes, and how fast. With none of them it slides on. */
	private void fly(ServerPlayer player, Stick in, double cruise, double fast) {
		boolean braking = in.brake() && !this.auto;
		boolean asked = !braking && (in.boost() && !this.auto || this.auto && raidersNear());
		boolean was = this.boosting;
		boolean dry = this.fuel <= 0.0 && !player.isCreative();
		this.boosting = asked && !dry && this.boost > (was ? 0.0 : BOOST_LEAST);
		if (asked && dry && !this.auto && this.tick >= this.nextHint) {
			notice(N_DRY, 0);
			this.nextHint = this.tick + 200;
		}
		if (this.boosting && !was) {
			// it lights at once: a shove in the back and a roar
			this.boost = Math.max(0.0, this.boost - BOOST_LIGHT);
			this.ship.kick(fast);
			PodFlight.roar(player, podAt(), nose());
		}
		boolean thrown = this.throwTicks > 0;
		if (thrown) {
			this.throwTicks--;
			this.flags |= PodFlight.F_THROWN;
		}
		ShipHandling.Feel feel = this.ship.feel;
		this.burning = !braking && (this.boosting || thrown || this.auto || in.forward() && !in.slide());
		double top = this.boosting ? fast : cruise;
		boolean danger = danger();
		this.clearFor = danger || !this.burning || in.slide() || this.jump.charge() > 0.0 ? 0 : this.clearFor + 1;
		boolean open = this.clearFor > GEAR_WAIT;
		if (open) {
			// a clear run: the fast gear, as far as the worlds near let it
			top = Math.max(top, Math.min(cruise * GEAR, Math.sqrt(cruise * cruise + 2.0 * (this.auto ? WELL_AUTO : WELL) * room())));
			if (top > fast) {
				this.flags |= PodFlight.F_GEAR;
			}
		}
		this.surge = Mth.clamp(this.surge + (open && top > fast ? 1.0 : -3.0) / SURGE, 0.0, 1.0);
		if (this.auto) {
			double left = toWorldAhead();
			if (left < AUTO_LAST) {
				top = Math.min(top, cruise * Mth.lerp(left / AUTO_LAST, this.to >= SpacePlaces.COURSE && !OuterWorld.is(this.to) ? 0.15 : PodFlight.AUTO_SLOW_FLOOR, 1.0));
			}
		}
		if (thrown) {
			top = Math.max(top, THROW_SPEED);
		}
		this.resting = in.any() ? 0 : Math.max(0, this.resting - 1);
		if (braking || this.resting > 0) {
			this.ship.brake(0.0);
		} else if (this.burning) {
			boolean hard = this.boosting || thrown;
			double over = this.ship.speed() - top;
			this.ship.engine(top, over > 0.0 ? danger ? GEAR_DROP : this.auto || top > fast || open ? SLOWS : feel.push() : hard ? feel.boostPush() : smooth(feel.push(), -over),
				this.auto ? AUTO_GRIP : in.slide() ? 0.0 : hard ? feel.boostGrip() : feel.grip());
		} else {
			this.ship.coast(cruise);
			if (danger && this.ship.speed() > fast) {
				this.ship.brake(fast);
			}
			this.flags |= PodFlight.F_COAST;
		}
		if (this.boosting) {
			this.boost = Math.max(0.0, this.boost - 1.0 / BOOST_DRAIN);
			if (!player.isCreative()) {
				this.fuel = Math.max(0.0, this.fuel - BOOST_BURN * this.thrift);
			}
			this.flags |= PodFlight.F_BOOST;
		} else {
			this.boost = Math.min(1.0, this.boost + this.power.share(ShipPower.ENGINES) * this.power.share(ShipPower.ENGINES) / BOOST_REFILL);
		}
	}

	/** How hard the engine pushes with {@code wanting} still to gain: its own, or in the fast gear more and more, and softly at the last. */
	private double smooth(double push, double wanting) {
		if (this.surge <= 0.0) {
			return push;
		}
		double ease = this.surge * this.surge * (3.0 - 2.0 * this.surge);
		return Math.min(push * (1.0 + (SURGE_PUSH - 1.0) * ease), Math.max(push * 0.4, wanting * SURGE_LAST));
	}

	/** Whether a fight or a rock ahead is too near for the fast gear. */
	private boolean danger() {
		Vec3 ship = shipPos(), f = forward();
		for (SpaceBody b : this.bodies) {
			if (b.done) {
				continue;
			}
			double d = b.pos().distanceTo(ship);
			if (hostile(b) && d < GEAR_RAIDER) {
				return true;
			}
			if ((b.kind == PodFlight.ROCK || b.kind == PodFlight.WRECK) && d < GEAR_ROCK && d > 1.0) {
				Vec3 rel = b.pos().subtract(ship);
				double along = rel.dot(f);
				if (along > 0.0 && rel.subtract(f.scale(along)).length() < b.r + (this.auto ? 24.0 : 60.0)) {
					return true;
				}
			}
		}
		return false;
	}

	/** How far the nearest world's air is, or the sun's light, or the Maw's pull (blocks): those it will only pass, or has passed, count as farther. */
	private double room() {
		double least = Double.MAX_VALUE;
		Vec3 way = velocity().lengthSqr() < 0.25 ? forward() : velocity().normalize();
		for (SpaceBody world : this.worlds) {
			least = Math.min(least, room(world, world.ore == ZFighterSpace.MAW && !mawOpen() ? world.r * MAW_REACH : world.r, way));
		}
		for (SpaceBody place : this.places) {
			least = Math.min(least, room(place, SpacePlaces.ALL.get(place.ore).stand(), way));
		}
		return least;
	}

	private double room(SpaceBody b, double skin, Vec3 way) {
		Vec3 rel = b.pos().subtract(shipPos());
		double along = rel.dot(way), off = Math.max(0.0, rel.length() - skin), aside = rel.subtract(way.scale(along)).length() - skin;
		return off * Mth.lerp(along < 0.0 ? 1.0 : Mth.clamp(aside / ASIDE, 0.0, 1.0), 1.0, PASSING);
	}

	/** How much room the autopilot gives {@code b} (blocks from its middle), or 0 for none at all. */
	private double clearOf(SpaceBody b) {
		return switch (b.kind) {
			case PodFlight.ROCK -> b.r + 16.0;
			case PodFlight.WRECK, PodFlight.HAULER -> b.r + 20.0;
			case PodFlight.PLACE -> SpacePlaces.ALL.get(b.ore).kind() == SpacePlaces.Kind.HOLLOW ? ahead().distanceTo(b.pos()) < 1.0 ? 0.0 : Hollow.PULL
				: b.r > 0.0 && this.to != SpacePlaces.COURSE + b.ore ? b.r + 30.0 : 0.0;
			case PodFlight.MAW -> b.r * MAW_SKIM * 1.2;
			// (the sun by where its light begins to heat the hull)
			case PodFlight.PLANET -> b.ore == SUN_ORE ? b.r + SUN_DRINK - SpaceFlight.SUN_RADIUS : b.r + Math.max(WORLD_ROOM, b.r * 0.3);
			default -> 0.0;
		};
	}

	/** Whether {@code b} is what the autopilot is bound for (or the Maw's world, given its own, wider room), so nothing to go round. */
	private boolean bound(SpaceBody b) {
		return b.done || b.kind == PodFlight.PLANET && (b.ore == this.to || b.ore == ZFighterSpace.MAW) || b.kind == PodFlight.MAW && this.to == ZFighterSpace.MAW;
	}

	/** Where to head for so as to go wide round whatever stands on the straight line to {@code goal}: seen from far off, so the way there is one long curve. */
	private Vec3 wayRound(Vec3 ship, Vec3 goal, List<SpaceBody> round) {
		Vec3 aim = goal;
		for (int turn = 0; turn < 3; turn++) {
			Vec3 line = aim.subtract(ship);
			double far = line.length();
			if (far < 1.0) {
				break;
			}
			Vec3 way = line.scale(1.0 / far), out = null;
			double first = far;
			for (SpaceBody b : round) {
				if (b.kind != PodFlight.PLANET && b.kind != PodFlight.MAW && b.kind != PodFlight.PLACE || bound(b)) {
					continue;
				}
				// (never so wide that where it's going is inside it)
				double clear = Math.min(clearOf(b), goal.distanceTo(b.pos()) * 0.9);
				Vec3 rel = b.pos().subtract(ship);
				double along = rel.dot(way);
				if (clear <= 0.0 || along <= 0.0 || along >= first || rel.length() < clear) {
					continue;
				}
				Vec3 side = way.scale(along).subtract(rel);
				double apart = side.length();
				if (apart < clear) {
					first = along;
					out = b.pos().add((apart < 0.5 ? new Vec3(0.0, 1.0, 0.0) : side.scale(1.0 / apart)).scale(clear * WIDER));
				}
			}
			if (out == null) {
				break;
			}
			aim = out;
		}
		return aim;
	}

	/** The autopilot's heading: for the world ahead, bent round rocks, wrecks and worlds in the way and out of the Maw's band. */
	private Vec3 autoHeading() {
		Vec3 ship = shipPos();
		List<SpaceBody> round = new ArrayList<>(this.bodies);
		round.addAll(this.worlds);
		Vec3 go = wayRound(ship, ahead(), round).subtract(ship).normalize();
		Vec3 f = forward();
		for (SpaceBody b : round) {
			if (bound(b)) {
				continue;
			}
			double clear = Math.min(clearOf(b), b.kind == PodFlight.PLANET ? ahead().distanceTo(b.pos()) * 0.9 : Double.MAX_VALUE);
			if (clear <= 0.0) {
				continue;
			}
			Vec3 rel = b.pos().subtract(ship);
			double along = rel.dot(f);
			double reach = b.kind == PodFlight.MAW || b.kind == PodFlight.PLANET ? clear * 1.5 + 120.0 : 120.0 + this.ship.speed() * 20.0;
			if (along <= -clear * 0.2 || along > reach + clear) {
				continue;
			}
			Vec3 side = rel.subtract(f.scale(along));
			double apart = side.length();
			if (apart >= clear) {
				continue;
			}
			Vec3 away = apart < 0.01 ? new Vec3(0.0, 1.0, 0.0) : side.scale(-1.0 / apart);
			go = go.add(away.scale((1.0 - apart / clear) * 1.8)).normalize();
		}
		return go;
	}

	/** Nothing to mark where the pilot looks. */
	private static final int NOWHERE = Integer.MIN_VALUE;

	/** The world the pilot looks at (the nearest the middle of the view), or {@link #NOWHERE}. */
	private int lookedAt(Vec3 look) {
		int found = NOWHERE;
		double best = 0.0;
		for (SpaceBody world : this.worlds) {
			Vec3 rel = world.pos().subtract(shipPos());
			double d = rel.length();
			if (world.ore == SUN_ORE || d < 1.0 || !FarShore.together(world.pos(), shipPos())) {
				continue;
			}
			// how far off its edge the look is, as an angle; a world that fills the view is looked at anywhere on it
			double off = Math.acos(Mth.clamp(rel.dot(look) / d, -1.0, 1.0)) - Math.asin(Math.min(1.0, world.r / d));
			if (off <= Math.acos(PICK_COS) && (found == NOWHERE || off < best)) {
				found = world.ore;
				best = off;
			}
		}
		for (SpaceBody place : this.places) {
			Vec3 rel = place.pos().subtract(shipPos());
			double d = rel.length();
			if (d < 1.0 || d > VIEW && (this.known & 1 << place.ore) == 0 || !FarShore.together(place.pos(), shipPos())) {
				continue;
			}
			double off = Math.acos(Mth.clamp(rel.dot(look) / d, -1.0, 1.0));
			// (one right behind another is the nearer the middle of the look)
			if (off <= PLACE_PICK && (found == NOWHERE || off < best)) {
				found = SpacePlaces.COURSE + place.ore;
				best = off;
			}
		}
		for (SpaceBody post : this.posts) {
			Vec3 rel = post.pos().subtract(shipPos());
			double d = rel.length();
			double off = d < 1.0 ? Math.PI : Math.acos(Mth.clamp(rel.dot(look) / d, -1.0, 1.0));
			if (off <= PLACE_PICK * 0.6 && d < VIEW * 1.5) {
				// (it hangs right by its world, so looked at straight it's the post that is meant)
				found = SpacePlaces.POSTS + post.ore;
			}
		}
		return found;
	}

	/** Places near enough to be known, what a convoy's owners owe, and the autopilot's work done at a place. */
	private void about(ServerPlayer player) {
		if (this.tick % 20 == 1) {
			for (SpaceBody place : this.places) {
				if (place != this.fold && place.pos().distanceTo(shipPos()) < KNOWS) {
					SpacePlaces.know(player, place.ore);
				}
			}
			drive();
			this.known = player.getAttachedOrElse(SpacePlaces.KNOWN, 0) | SpacePlaces.OTHERS_KNOWN | (this.fold != null ? 1 << SpacePlaces.FOLD : 0);
			this.wanted = ZFighterPatrol.wanted(player);
			this.throned = com.jaymospowers.power.zfighter.solmere.SolmereThrone.holds(player);
		}
		if (this.owed > 0) {
			PodLoot.thanks(player, this.owed, this.random);
			notice(N_CONVOY_SAVED, this.owed);
			this.owed = 0;
		}
		if (this.auto && this.craft.walked() && SpacePlaces.docks(this.to) && toWorldAhead() < 6.0) {
			this.auto = false;
			this.resting = REST;
			notice(N_THERE, this.to + 1);
			return;
		}
		if (this.auto && SpacePlaces.docks(this.to) && toWorldAhead() < 6.0) {
			// called ahead, and in it goes
			this.docking = this.to;
			return;
		}
		if (this.auto && SpacePlaces.only(this.to) && toWorldAhead() < 4.0) {
			this.auto = false;
			this.resting = REST;
			notice(N_THERE, this.to + 1);
		}
	}

	/** Bound for a trade stop, with it near: a free pad is lit, and stays lit for this ship till it's down or bound somewhere else. */
	private void keepPad(ServerLevel level) {
		int want = SpacePlaces.docks(this.to) && !SpacePlaces.post(this.to) && toWorldAhead() < PAD_LIT ? this.to : -1;
		if (want != this.lit) {
			padDark(level);
			this.lit = want;
			if (want >= 0) {
				SpaceStops.ensure(level, SpacePlaces.at(want));
				this.pad = SpaceStops.freePad(level, SpacePlaces.at(want), shipPos());
				notice(N_PAD, this.pad + 1);
			}
		}
		if (this.lit >= 0 && this.tick % 10 == 0) {
			SpaceStops.light(level, SpacePlaces.at(this.lit), this.pad, true);
		}
	}

	/** The pad lit for this ship goes dark: it's down, or gone somewhere else. */
	public void padDark(ServerLevel level) {
		if (this.lit >= 0) {
			SpaceStops.light(level, SpacePlaces.at(this.lit), this.pad, false);
			this.lit = -1;
		}
	}

	/** Where the ship sets down at the trade stop it docked at: the pad lit for it, or a free one. */
	public net.minecraft.core.BlockPos padAt(ServerLevel level) {
		SpacePlaces.Place stop = SpacePlaces.at(this.entered);
		SpaceStops.ensure(level, stop);
		return SpaceStops.pad(stop, this.lit == this.entered ? this.pad : SpaceStops.freePad(level, stop, shipPos()));
	}

	/** Near the sun the pod drinks its light: fuel into the tank, quicker the nearer, while the hull heats; too hot and it's hurt. */
	private void sun(ServerLevel level) {
		// (as far off its face, whichever sun it is)
		double near = shipPos().distanceTo(FarShore.sun(shipPos())) - FarShore.sunRadius(shipPos()), drinks = SUN_DRINK - SpaceFlight.SUN_RADIUS;
		double share = Mth.clamp((drinks - near) / drinks, 0.0, 1.0);
		if (share > 0.0) {
			boolean room = this.fuel < this.fuelMost;
			this.fuel = Math.min(this.fuelMost, this.fuel + share * share * DRINK);
			this.heat = Math.min(1.0, this.heat + share * HEAT_UP);
			if (room) {
				this.flags |= PodFlight.F_DRINK;
				if (this.tick >= this.nextHint && this.heat < 0.75) {
					notice(N_DRINK, 0);
					this.nextHint = this.tick + 300;
				}
			}
			if (this.heat >= 1.0) {
				this.hull -= TOO_HOT;
				this.sinceHit = 0;
				if (this.tick % 10 == 0) {
					Vec3 at = podAt();
					level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.6F, 0.6F);
				}
			}
			if (this.heat > 0.8 && this.tick % 60 == 0) {
				notice(N_HOT, 0);
			}
		}
		this.heat = Math.max(0.0, this.heat - HEAT_DOWN);
	}

	/** Whether the pod goes through the Maw's pull as through any world's air: bound for it, or just out of it. */
	private boolean mawOpen() {
		return this.leavingMaw || this.to == ZFighterSpace.MAW;
	}

	/**
	 * The air of the worlds: true when the pod has flown into one that will have it. The sun, and a world that won't, bounce it
	 * off, and the pilot is told why.
	 */
	private boolean touch(ServerPlayer player, ServerLevel level) {
		Vec3 ship = shipPos();
		for (SpaceBody world : this.worlds) {
			if (world.ore == ZFighterSpace.MAW && !mawOpen()) {
				// (its pull has the say: mawPull)
				continue;
			}
			Vec3 rel = ship.subtract(world.pos());
			double d = rel.length();
			double skin = world.r + this.size;
			if (d >= skin) {
				continue;
			}
			Component refused = world.ore == SUN_ORE ? null : this.gate.apply(world.ore);
			boolean fast = world.ore != SUN_ORE && refused == null && this.ship.speed() > ENTRY_FAST;
			if (world.ore != SUN_ORE && refused == null && !fast) {
				this.entered = world.ore;
				return true;
			}
			Vec3 out = d < 1.0E-3 ? new Vec3(0.0, 1.0, 0.0) : rel.scale(1.0 / d);
			this.px = world.x + out.x * skin;
			this.py = world.y + out.y * skin;
			this.pz = world.z + out.z * skin;
			// what was going in goes back out, and it keeps some of its way along the air
			double in = this.ship.vx * out.x + this.ship.vy * out.y + this.ship.vz * out.z;
			this.ship.vx = (this.ship.vx - out.x * in) * SKID + out.x * BOUNCE;
			this.ship.vy = (this.ship.vy - out.y * in) * SKID + out.y * BOUNCE;
			this.ship.vz = (this.ship.vz - out.z * in) * SKID + out.z * BOUNCE;
			if (this.tick >= this.nextBounce) {
				this.nextBounce = this.tick + 60;
				notice(fast ? N_TOO_FAST : N_OFF_COURSE, world.ore + 1);
				if (fast) {
					damage(level, ENTRY_HURT);
				}
				if (refused != null) {
					player.sendOverlayMessage(refused.copy().withStyle(ChatFormatting.GRAY));
				}
				Vec3 at = podAt();
				Shakes.send(player, 0.5F, at);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 1.0F, 0.5F);
			}
		}
		return false;
	}

	/** Through the tear, if it has flown into it: out of the other end, still going, bound for what lies there. With it shut, whoever is still out by the Far Shore is put out by our end. */
	private void tear(ServerPlayer player, ServerLevel level, List<ServerPlayer> guests) {
		Vec3 ship = shipPos();
		FarShore.ready(level, ship, this.tick);
		Vec3 out = FarShore.through(ship, velocity());
		boolean put = out == null && FarShore.over(ship) && !FarShore.open() && !player.isCreative() && !Galaxy.flew(player);
		if (put) {
			out = FarShore.NEAR.add(-FarShore.TEAR * 3.0, 0.0, 0.0);
		}
		if (out == null) {
			return;
		}
		boolean there = !byTear();
		put(out, FarShore.onward(velocity()));
		worldsMove();
		for (ServerPlayer each : aboard(player, guests)) {
			FarShore.came(each, out);
		}
		if (there || byTear()) {
			// (it was the tear itself they were bound for, or something they've just left)
			course(FarShore.over(out) ? SpacePlaces.COURSE + SpacePlaces.SHORE_WATCH : ZFighterSpace.HOME_INDEX);
			byHand();
		} else {
			course(this.to);
		}
	}

	/** Through one of the other Overworlds' tears, if it has flown into one: out of its other end, still going, bound for what lies there. */
	private void others(ServerPlayer player, ServerLevel level, List<ServerPlayer> guests) {
		Vec3 ship = shipPos();
		OtherSun.ready(level, ship, this.tick);
		Vec3 out = OtherSun.through(ship, velocity());
		if (out == null) {
			return;
		}
		boolean there = !byTear();
		put(out, OtherSun.onward(velocity()));
		worldsMove();
		for (ServerPlayer each : aboard(player, guests)) {
			OtherSun.came(each, out);
		}
		OtherSun by = OtherSun.at(out);
		if (there || byTear() && by != null) {
			// (it was the tear itself they were bound for, or something they've just left)
			course(by == null ? ZFighterSpace.HOME_INDEX : by.dest());
			byHand();
		} else {
			course(this.to);
		}
	}

	/** Through the Hollow, if it has flown into it: out of its other end, still going. It throws back a pilot the Reef doesn't know. */
	private void hollow(ServerPlayer player, ServerLevel level, List<ServerPlayer> guests) {
		Vec3 ship = shipPos();
		Hollow.ready(level, ship, this.tick);
		Vec3 out = Hollow.through(ship, velocity());
		if (out == null) {
			return;
		}
		if (!Hollow.lets(player, ship)) {
			Vec3 away = ship.subtract(Hollow.end(ship)), off = away.lengthSqr() < 1.0E-3 ? new Vec3(0.0, 1.0, 0.0) : away.normalize();
			Vec3 at = Hollow.end(ship).add(off.scale(Hollow.MOUTH + 6.0));
			// (hard enough to be clear of its pull)
			put(at, off.scale(HOLLOW_THROWS));
			this.throwTicks = Math.max(this.throwTicks, HOLLOW_THROWN);
			byHand();
			if (this.tick >= this.nextBounce) {
				this.nextBounce = this.tick + 60;
				player.sendOverlayMessage(Hollow.refused().copy().withStyle(ChatFormatting.GRAY));
				Shakes.send(player, 0.9F, at);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 1.2F, 0.35F);
			}
			return;
		}
		boolean there = !byTear();
		Vec3 on = Hollow.onward(ship, velocity());
		put(out, on);
		this.ship.yaw = Math.toDegrees(Math.atan2(on.x, on.z));
		this.ship.pitch = Math.toDegrees(Math.asin(Mth.clamp(on.y / on.length(), -1.0, 1.0)));
		worldsMove();
		for (ServerPlayer each : aboard(player, guests)) {
			Hollow.came(each, out);
		}
		if (there || byTear() && !FarShore.over(whole())) {
			// (it was the Hollow itself they were bound for, or something they've just left)
			course(Hollow.over(out) ? ZFighterSpace.REEF : ZFighterSpace.HOME_INDEX);
			byHand();
		} else {
			course(this.to);
		}
	}

	/** Halfway over the dark to another galaxy: on toward it, the same sky from the other side, still bound where it was. */
	private void dark(ServerPlayer player, ServerLevel level, List<ServerPlayer> guests) {
		Vec3 ship = shipPos();
		Galaxy.ready(level, ship, velocity(), this.tick);
		Vec3 out = Galaxy.across(ship, velocity());
		if (out == null || !Galaxy.at(out).lets(player)) {
			return;
		}
		put(out, velocity());
		worldsMove();
		for (ServerPlayer each : aboard(player, guests)) {
			Galaxy.came(each, out);
		}
		if (byTear()) {
			// (steered across by hand, away from what it was bound for)
			byHand();
		}
		course(this.to);
	}

	/** The Hollow draws at a ship near it. */
	private void hollowPull() {
		Vec3 pull = Hollow.pull(shipPos());
		this.pullX += pull.x;
		this.pullY += pull.y;
		this.pullZ += pull.z;
	}

	boolean wanted() {
		return this.wanted;
	}

	boolean throned() {
		return this.throned;
	}

	private boolean raidersNear() {
		for (SpaceBody b : raidersAlive()) {
			if (b.pos().distanceTo(shipPos()) < FIRE_RANGE) {
				return !this.cannon;
			}
		}
		return false;
	}

	/** Whether {@code b} is a ship out to hurt this one. */
	private boolean hostile(SpaceBody b) {
		return !b.done && (b.kind == PodFlight.RAIDER && (b.with == null || b.with.done || b.with.roused) || b.kind == PodFlight.CUTTER && b.after == this || b.kind == PodFlight.LINER && b.roused);
	}

	private List<SpaceBody> raidersAlive() {
		List<SpaceBody> alive = new ArrayList<>();
		for (SpaceBody b : this.bodies) {
			if (hostile(b) && b.pos().distanceTo(shipPos()) < LOSE_RANGE * 1.3) {
				alive.add(b);
			}
		}
		return alive;
	}

	// ---------------------------------------------------------------- the Maw

	/** Its pull on the pod; a throw or a capture. */
	private Result mawPull(boolean boosting) {
		SpaceBody m = this.maw;
		if (m == null) {
			return Result.FLYING;
		}
		Vec3 to = m.pos().subtract(shipPos());
		if (this.leavingMaw && to.length() > m.r * MAW_REACH) {
			this.leavingMaw = false;
		}
		if (mawOpen()) {
			this.pullX = this.pullY = this.pullZ = 0.0;
			return Result.FLYING;
		}
		double distance = to.length();
		double range = m.r * MAW_REACH;
		this.pullX *= PULL_DRAG;
		this.pullY *= PULL_DRAG;
		this.pullZ *= PULL_DRAG;
		if (distance < 1.0 || distance > range) {
			this.skimTicks = 0;
			return Result.FLYING;
		}
		if (distance > m.r * MAW_SKIM) {
			if (this.skimTicks >= SKIM_MIN && !this.thrown) {
				// out the far side of the band, boosted: the Maw throws the pod on
				this.thrown = true;
				this.throwTicks = THROW_TICKS;
				this.fuel = Math.min(this.fuelMost, this.fuel + SLING_SAVES);
				notice(N_THROWN, SLING_SAVES);
			}
			this.skimTicks = 0;
		}
		if (this.notice != N_MAW && this.tick % 100 == 1) {
			notice(N_MAW, 0);
		}
		if (distance < m.r + this.size) {
			return Result.CRASHED;
		}
		double share = 1.0 - distance / range;
		double pull = PULL_FAR + (PULL_NEAR - PULL_FAR) * share * share;
		Vec3 pulling = to.scale(pull / distance);
		this.pullX += pulling.x;
		this.pullY += pulling.y;
		this.pullZ += pulling.z;
		this.flags |= PodFlight.F_SKIM;
		if (distance <= m.r * MAW_SKIM) {
			if (boosting && this.ship.speed() > PodFlight.CRUISE * this.speedScale * 1.05) {
				this.skimTicks++;
			} else {
				this.skimTicks = Math.max(0, this.skimTicks - 2);
			}
		}
		return Result.FLYING;
	}

	/** The pieces torn off it on this crossing ({@link PodPart} bits). */
	public int torn() {
		return this.torn;
	}

	/** Whether the pod was taken by the Maw (the last tick's result was a crash with the Maw close). */
	public boolean caught() {
		SpaceBody m = this.maw;
		return m != null && m.pos().distanceTo(shipPos()) < m.r + this.size + 1.0;
	}

	// ---------------------------------------------------------------- bodies moving, and hitting

	/** Damage to the pod: the shield first. */
	private void damage(ServerLevel level, double amount) {
		this.sinceHit = 0;
		if (this.shield > 0.0) {
			// (with more power behind it, the shield loses less to each blow)
			double holds = this.power.share(ShipPower.SHIELDS), soaked = Math.min(this.shield, amount / holds);
			this.shield -= soaked;
			amount = Math.max(0.0, amount - soaked * holds);
			if (this.shield <= 0.0) {
				notice(N_SHIELD_DOWN, 0);
			}
		}
		if (amount > 0.0) {
			amount *= this.craft.open();
			this.hull -= amount;
			this.strain += amount;
			if (this.strain >= this.hullMax * ShipDamage.A_PIECE) {
				this.strain = 0.0;
				int piece = this.craft.blow(this.random, Integer.bitCount(this.torn));
				if (piece != 0) {
					this.torn |= Math.max(0, piece);
					notice(piece > 0 ? N_TORN : N_BENT, Integer.numberOfTrailingZeros(Math.abs(piece)));
				}
			}
		}
		Vec3 at = podAt();
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.7F, 0.6F);
	}

	/** Rocks and bolts that touch the pod. */
	private Result collide(ServerLevel level) {
		Vec3 ship = shipPos();
		for (SpaceBody b : this.bodies) {
			if (b.done) {
				continue;
			}
			double d = b.pos().distanceTo(ship);
			if (b.kind == PodFlight.ROCK && d < b.r + this.size) {
				damage(level, Math.min(8.0, 1.0 + b.r * 0.35 + this.ship.speed() * 0.8));
				this.ship.scale(0.4);
				b.done = true;
				Vec3 at = b.pos();
				MagicFx.burst(level, at.x, at.y, at.z, 0x8B8276, 1.4F, 24, b.r * 0.5, b.r * 0.5, b.r * 0.5);
			} else if (b.kind == PodFlight.BOLT && !b.friend && d < BOLT_HIT + this.size) {
				damage(level, BOLT_DAMAGE);
				MagicFx.blast(level, podAt(), 2.5F, BOLT_RGB);
				b.done = true;
			} else if ((b.kind == PodFlight.WRECK && b.look != SpaceSignals.LOOK_HOARD || b.kind == PodFlight.HAULER || b.kind == PodFlight.LINER || b.kind == PodFlight.RAID_SHIP || b.kind == PodFlight.PLACE && b.r > 0.0) && d < b.r + this.size * 0.5) {
				// nudged off: a wreck is not run into twice
				Vec3 away = ship.subtract(b.pos()).normalize();
				double out = Math.max(2.0, b.r + this.size * 0.5 - d);
				this.px += away.x * out;
				this.py += away.y * out;
				this.pz += away.z * out;
				this.ship.scale(0.6);
			}
		}
		return this.hull <= 0.0 ? Result.CRASHED : Result.FLYING;
	}

	// ---------------------------------------------------------------- the tools: the mining beam, stripping a derelict

	private void tools(ServerPlayer player, ServerLevel level, Stick in, double vx, double vy, double vz) {
		this.toolTarget = -1;
		Vec3 ship = shipPos();
		Vec3 f = forward();
		SpaceBody rock = null;
		double best = Double.MAX_VALUE;
		SpaceBody wreck = null;
		double wreckBest = Double.MAX_VALUE;
		for (SpaceBody b : this.bodies) {
			if (b.done) {
				continue;
			}
			Vec3 rel = b.pos().subtract(ship);
			double d = rel.length();
			if (b.kind == PodFlight.ROCK && d - b.r <= BEAM_RANGE && d > 0.1 && rel.scale(1.0 / d).dot(f) >= BEAM_CONE && d < best) {
				best = d;
				rock = b;
			} else if (b.kind == PodFlight.WRECK && d - b.r <= STRIP_RANGE && d < wreckBest) {
				wreckBest = d;
				wreck = b;
			}
		}
		if (rock != null && this.tick >= this.nextHint && !in.tool()) {
			notice(this.beam ? N_ROCKS : N_NO_BEAM, 0);
			this.nextHint = this.tick + 400;
		}
		if (wreck != null) {
			double rel = Math.sqrt(sq(vx - wreck.vx) + sq(vy - wreck.vy) + sq(vz - wreck.vz));
			this.bodyRel = rel;
			if (this.tick >= this.nextHint && !in.tool()) {
				notice(wreck.look == SpaceSignals.LOOK_ADRIFT ? N_ADRIFT : N_WRECK, 0);
				this.nextHint = this.tick + 300;
			}
		}
		if (!in.tool() || (this.flags & PodFlight.F_CAN_DOCK) != 0 && rock == null && wreck == null) {
			if (wreck != null && wreck.progress > 0) {
				wreck.progress = Math.max(0, wreck.progress - 2);
			}
			return;
		}
		if (rock != null && this.beam) {
			this.toolTarget = rock.id;
			this.toolMax = (int) Math.ceil(rock.maxHp);
			rock.hp -= 1.0;
			this.toolProgress = (int) Math.round(rock.maxHp - rock.hp);
			Vec3 at = rock.pos();
			if (this.tick % 2 == 0) {
				MagicFx.beam(level, podAt().add(nose().scale(2.5)), at, 0.18F, BEAM_RGB, 3);
			}
			if (rock.hp <= 0.0) {
				rock.done = true;
				int count = ORE_MIN + (int) Math.floor(rock.r / ORE_PER_R) + this.random.nextInt(2);
				PodLoot.ore(player, rock.ore, count, this.random);
				notice(N_MINED, count);
				MagicFx.burst(level, at.x, at.y, at.z, 0x8B8276, 1.6F, 30, rock.r * 0.6, rock.r * 0.6, rock.r * 0.6);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 2.0F, 0.6F);
				this.toolTarget = -1;
				this.toolProgress = 0;
			}
			return;
		}
		if (rock != null && !this.beam && wreck == null) {
			if (this.tick >= this.nextHint) {
				notice(N_NO_BEAM, 0);
				this.nextHint = this.tick + 160;
			}
			return;
		}
		if (wreck != null) {
			this.toolTarget = wreck.id;
			int takes = wreck.look == SpaceSignals.LOOK_HULK ? STRIP_TICKS * 3 : STRIP_TICKS;
			this.toolMax = takes;
			if (this.bodyRel > MATCH_SPEED) {
				wreck.progress = Math.max(0, wreck.progress - 3);
				this.toolProgress = wreck.progress;
				if (this.tick >= this.nextHint) {
					notice(N_MATCH, 0);
					this.nextHint = this.tick + 100;
				}
				return;
			}
			wreck.progress++;
			this.toolProgress = wreck.progress;
			Vec3 at = wreck.pos();
			if (this.tick % 4 == 0) {
				MagicFx.burst(level, at.x, at.y, at.z, MagicFx.CRACKLE_COLOR, 0.4F, 3, wreck.r * 0.4, wreck.r * 0.3, wreck.r * 0.4);
			}
			if (wreck.progress >= takes) {
				wreck.done = true;
				switch (wreck.look) {
					case SpaceSignals.LOOK_HULK -> PodLoot.hulk(player, this.random);
					case SpaceSignals.LOOK_HOARD -> PodLoot.hoard(player, this.random);
					case SpaceSignals.LOOK_ADRIFT -> PodLoot.rescued(player, this.random);
					default -> PodLoot.strip(player, this.random);
				}
				notice(wreck.look == SpaceSignals.LOOK_ADRIFT ? N_RESCUED : N_STRIPPED, 0);
				this.toolTarget = -1;
				this.toolProgress = 0;
			}
			return;
		}
		if (this.tick >= this.nextHint) {
			notice(N_NOTHING, 0);
			this.nextHint = this.tick + 100;
		}
	}

	private static double sq(double v) {
		return v * v;
	}

	// ---------------------------------------------------------------- the ki cannon

	private void cannon(ServerPlayer player, ServerLevel level, Stick in) {
		if (this.coolCannon > 0) {
			this.coolCannon--;
		}
		if (!in.fire() || this.coolCannon > 0) {
			return;
		}
		if (!this.cannon) {
			if (!this.craft.walked() && this.tick >= this.nextHint) {
				notice(N_NO_CANNON, 0);
				this.nextHint = this.tick + 160;
			}
			return;
		}
		this.coolCannon = (int) Math.round((this.make.guns ? DART_WAIT : CANNON_WAIT) / this.power.share(ShipPower.GUNS));
		Vec3 f = forward();
		SpaceBody hit = aimed(f);
		this.shot++;
		this.shotAt = hit == null ? -1 : hit.id;
		Vec3 muzzle = podAt().add(nose().scale(Math.max(3.0, this.size)));
		if (this.make.guns) {
			// one side of the fork, then the other
			Vec3 side = f.cross(new Vec3(0.0, 1.0, 0.0));
			muzzle = muzzle.add(side.lengthSqr() < 1.0E-4 ? Vec3.ZERO : side.normalize().scale(this.shot % 2 == 0 ? 0.6 : -0.6));
		}
		shoot(player, level, hit, muzzle, hit == null ? podAt().add(nose().scale(CANNON_RANGE)) : hit.pos());
	}

	/** One of the guns on her deck, fired by {@code gunner} from {@code muzzle} the way they look (the one at the wheel has her forward guns). */
	void gun(ServerPlayer gunner, ServerLevel level, Vec3 muzzle, Vec3 way) {
		SpaceBody hit = aimed(way);
		shoot(gunner, level, hit, muzzle, hit == null ? muzzle.add(way.scale(CANNON_RANGE)) : hit.pos());
	}

	/** What a gun laid along {@code f} would hit, or null. */
	private @Nullable SpaceBody aimed(Vec3 f) {
		Vec3 ship = shipPos();
		SpaceBody hit = null;
		double best = Double.MAX_VALUE;
		for (SpaceBody b : this.bodies) {
			if (b.kind != PodFlight.RAIDER && b.kind != PodFlight.LINER && b.kind != PodFlight.BREACHER && !(b.kind == PodFlight.RAID_SHIP && b.look == RaidShips.FLYING) && !hostile(b) || b.done) {
				continue;
			}
			Vec3 rel = b.pos().subtract(ship);
			double along = rel.dot(f);
			if (along < 5.0 || along > CANNON_RANGE) {
				continue;
			}
			double perp = rel.subtract(f.scale(along)).length();
			if (perp <= CANNON_AIM + b.r + along * CANNON_AIM_PER_BLOCK && along < best) {
				best = along;
				hit = b;
			}
		}
		return hit;
	}

	private void shoot(ServerPlayer player, ServerLevel level, @Nullable SpaceBody hit, Vec3 muzzle, Vec3 end) {
		MagicFx.beam(level, muzzle, end, 0.35F, CANNON_RGB, 4);
		level.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.8F, 1.4F);
		if (hit != null) {
			hit.hp -= CANNON_DAMAGE * (1.0 + 0.1 * this.heightClass) * (0.7 + 0.3 * this.power.share(ShipPower.GUNS));
			MagicFx.blast(level, end, 2.0F, CANNON_RGB);
			if (hit.hp <= 0.0 && hit.kind == PodFlight.RAID_SHIP) {
				SpaceField.FIELD.raidShips.battered(level, hit, player);
			} else if (hit.hp <= 0.0) {
				SpaceField.FIELD.shotDown(level, hit);
				if (hit.kind == PodFlight.LINER) {
					SpaceField.FIELD.traffic.broken(level, hit, player);
					notice(N_LINER_BROKEN, 0);
				} else if (hit.kind == PodFlight.CUTTER) {
					// (one more on the warrant)
					ZFighterPatrol.shotOneDown(player);
				} else if (hit.kind != PodFlight.BREACHER) {
					PodLoot.raider(player, hit.chief);
				}
			}
		}
	}

	// ---------------------------------------------------------------- the raiders

	/** The band on this way: it comes when it comes, and then it's beaten or it has lost the ship. What they do is {@link SpaceField}'s. */
	private void raiders(ServerPlayer player) {
		Vec3 ship = shipPos();
		// (nobody hunts out in the Reef's dark)
		if (!this.raidSpawned && !Hollow.over(ship) && this.band > 0 && this.flown >= this.raidAt * Math.max(LONG_WAY * 0.5, this.route)) {
			band(ship, forward().scale(-RAID_BEHIND), this.band);
			notice(N_RAIDERS, this.band);
			SpaceField.FIELD.traffic.raided(this, player);
		}
		if (this.hunters.isEmpty()) {
			return;
		}
		boolean lost = false;
		for (SpaceBody b : this.hunters) {
			if (!b.done) {
				return;
			}
			lost |= !b.beaten;
		}
		this.hunters.clear();
		notice(lost ? N_LOST : N_BEATEN, 0);
	}

	/** The state the client is sent when the crossing is over, so its HUD closes. */
	public static PodFlight.State end() {
		return new PodFlight.State(PodFlight.PHASE_END, 0, 0.0F, 1.0F, 0, 1.0F, 0.0F, 1.0F, 0.0F, 0.0F, 0.0F, 0, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, -1, -1, 0, 0, 0, 0, -1, -1, 0.0F, 0.0F,
			List.of());
	}
}
