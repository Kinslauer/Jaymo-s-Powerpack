package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterRaiders;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The crossing between two worlds, flown by hand through deep space itself ({@link SpaceFlight#DEEP_SPACE}; Patch 9, track B:
 * tr_cockpit, tr_map, tr_sling, tr_raiders, tr_wrecks, tr_rocks, tr_patrol). Andy: "the pod flight should be simulated like the
 * gif and this mod" (No Mine's Sky, ideas only). The pod climbs out of the world it leaves and comes out in deep space as a flyer
 * would ({@link SpaceFlight#podStart}), and the pilot flies it there for real: every world hangs where it is ({@link SpaceFlight#centre}),
 * and the trip ends by flying into the air of the world it's bound for. The look is the nose, forward is the engine, sprint boosts,
 * back brakes, and with the engine cut the pod slides on the way it was going ({@link ShipHandling}), so it can turn and shoot
 * behind it; holding the slide key does the same with the engine key down. With the autopilot on it flies the straight way itself,
 * steering round rocks, the other worlds and the Maw, and any flying key takes the stick back. Flying into any other world's air bounces the pod off it: the fuel was burned for one way.
 * <p>
 * The way is worked out along a line from where the pod came out to the middle of the world ahead (the trip's own frame: across,
 * up and along the way), and everything in it is set in deep space on that line ({@link #world}). What is out there, made when the
 * trip begins and nowhere else (so it never grows over a long flight):
 * <ul>
 * <li><b>Rock fields</b> hold the ores of a world they broke from; the MINING_BEAM module reaches {@link #BEAM_RANGE} blocks.</li>
 * <li>A <b>derelict pod</b> drifts across the way now and then: slow beside it and hold sneak to strip it (a keel, plates, a
 * tank). Keels are found, never made.</li>
 * <li><b>Raider pods</b> of the warrior-born ({@link ZFighterRaiders}) catch you in the dark: the KI_CANNON module shoots them
 * (jump), the SHIELD module takes their bolts, and boost outruns them.</li>
 * <li>The <b>Maw</b> is where it hangs in deep space, and its pull reaches far round it ({@link #MAW_REACH} of its size). Skim it
 * on boost and it throws you on: a fuel saved. Touch it and it takes you. (A trip to or from the Maw itself goes in and out
 * through its pull as through any world's air.)</li>
 * <li>A <b>Patrol post</b> hangs beside a few worlds: slow beside it and hold sneak to dock.</li>
 * </ul>
 * Everything here is the server's; the client draws the {@link PodFlight.State} sent each tick (where things are in deep space).
 * Loot goes to the pilot's pack ({@link PodLoot}).
 */
public final class PodSpace {
	// ---- tuning: the pod ----
	/** The steepest the nose may point (off the way's level). How the pod flies is {@link ShipHandling#POD}. */
	static final double PITCH_MAX = 80.0;
	/** The autopilot's hand: how fast it gains speed and how fast it kills a slide (blocks a tick, a tick; it holds its line). */
	static final double AUTO_PUSH = 0.05, AUTO_GRIP = 0.3;
	/** The pod's size for what it bumps into. */
	static final double SHIP_R = 4.0;
	/** How long a full boost lasts, and how long it takes to come back (ticks); what lighting it takes at once, and the least it lights on (shares). */
	static final int BOOST_DRAIN = 200, BOOST_REFILL = 400;
	static final double BOOST_LIGHT = 0.05, BOOST_LEAST = 0.12;
	/** The hull a pod has: a base, and more for each class (C to S); the shield a SHIELD module holds, its wait after a hit and its mend (a tick). */
	static final double HULL_BASE = 16.0, HULL_PER_CLASS = 4.0, SHIELD_MAX = 10.0, SHIELD_DELAY = 80.0, SHIELD_MEND = 0.06;
	/** Deep space's floor and roof: the pod is kept this far in from them. */
	static final double EDGE = 40.0;
	/** Another world's air: the pod is bounced off it this fast (blocks a tick), keeping this share of its way along it, and the autopilot gives a world this much room (blocks past its air). */
	static final double BOUNCE = 1.2, SKID = 0.6, WORLD_ROOM = 40.0;
	/** A crossing that skirts the Hollow is flown this much slower: its pull drags at the pod the whole way. */
	static final double HOLLOW_DRAG = 1.0 / PodFlight.HOLLOW_STRETCH;
	// ---- tuning: rocks ----
	/** Rock fields on a way (one more on a long way), rocks in each, how big they are, and how wide a field spreads and sits off the line. */
	static final int FIELDS = 1, ROCKS_MIN = 8, ROCKS_MAX = 14;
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
	/** The ki cannon: damage a shot, the wait between shots, its reach, and how near the line of the nose a raider must be (blocks, growing with range). */
	static final double CANNON_DAMAGE = 1.0, CANNON_RANGE = 320.0, CANNON_AIM = 8.0, CANNON_AIM_PER_BLOCK = 0.025;
	static final int CANNON_WAIT = 7;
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
	// ---- tuning: posts ----
	/** How near (blocks, from its edge) and how slowly a pod docks at a Patrol post, and how big a post is. */
	static final double DOCK_RANGE = 45.0, DOCK_SPEED = 1.2, POST_R = 16.0;
	/** Worlds with a Patrol post hanging beside them. */
	public static final int[] POST_WORLDS = {ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA};
	/** How far out things are sent to be drawn (blocks): further ones are left out. */
	static final double VIEW = 900.0;
	/** Every place in deep space a pod might bounce off: home, the six far worlds, the giant, the Black Reef and Solmere. */
	static final int[] WORLDS = {ZFighterSpace.HOME_INDEX, ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA, ZFighterSpace.CINDER,
		ZFighterSpace.MAW, ZFighterSpace.VERDANT, ZFighterSpace.GIANT, ZFighterSpace.REEF, ZFighterSpace.SOLMERE};

	/** What a tick of the crossing came to. */
	public enum Result {
		FLYING, ARRIVED, DOCKED, CRASHED
	}

	/** The lines the HUD shows ({@code State.notice}'s low six bits). */
	public static final int N_RAIDERS = 1, N_LOST = 2, N_BEATEN = 3, N_STRIPPED = 4, N_MINED = 5, N_THROWN = 6, N_CAUGHT = 7, N_SHIELD_DOWN = 8,
		N_NO_CANNON = 9, N_NO_BEAM = 10, N_MATCH = 11, N_NOTHING = 12, N_AUTO_ON = 13, N_AUTO_OFF = 14, N_CAN_DOCK = 15, N_WRECK = 16, N_ROCKS = 17,
		N_MAW = 18, N_HULL_LOW = 20, N_OFF_COURSE = 21;
	/** The sun's mark among the worlds in the way (a world's index otherwise): it bounces the pod off as a world does. */
	public static final int SUN_ORE = -2;

	/** One body out there, in the trip's own frame. */
	private static final class Body {
		final int id;
		final int kind;
		double x, y, z, vx, vy, vz;
		double r;
		double hp, maxHp;
		/** A rock's ore world, a raider's shot wait, a wreck's strip progress, a world's index. */
		int ore, wait, progress;
		int life;
		boolean chief, done;

		Body(int id, int kind, double x, double y, double z, double r) {
			this.id = id;
			this.kind = kind;
			this.x = x;
			this.y = y;
			this.z = z;
			this.r = r;
		}

		Vec3 pos() {
			return new Vec3(x, y, z);
		}
	}

	private final RandomSource random;
	public final int from, to, leagues;
	/** The trip's frame in deep space: where the pod came out, and the across, up and along-the-way directions. */
	private final Vec3 origin, axisX, axisY, axisZ;
	private final double route, ahead, arriveR;
	private final boolean cannon, shieldFitted, beam, towing;
	private final double speedScale;
	private final int read;
	private final int heightClass;
	private final List<Body> bodies = new ArrayList<>();
	/** The worlds the pod may bounce off (every world but the one ahead). */
	private final List<Body> worlds = new ArrayList<>();
	private int nextId = 1;
	// the pod
	private final ShipHandling ship = new ShipHandling(ShipHandling.POD);
	private double px, py, pz, hull, hullMax, shield, boost = 1.0;
	private double pullX, pullY, pullZ;
	private boolean auto, boosting, burning;
	private int sinceHit = 1000, throwTicks, skimTicks, shot, shotAt = -1, toolTarget = -1, toolProgress, toolMax = 1, noticeSeq, notice, noticeArg;
	private int tick, coolCannon, nextHint, nextBounce;
	private int flags;
	private boolean thrown, saved, raidSpawned, raidBeaten, raidLost;
	private double raidAt;
	private int band, farBehind;
	private double bodyRel;
	private @Nullable Body maw, post;

	/**
	 * A crossing from world {@code from} to {@code to} (indices; {@link ZFighterSpace#HOME_INDEX} for home), for {@code leagues} of
	 * the star map's way. The pod came out in deep space at {@code start}, facing the way; the world ahead hangs at {@code target},
	 * its air {@code targetR} from its middle. {@code read} is the pilot's read charts.
	 */
	public PodSpace(ServerPlayer player, PodEntity pod, int from, int to, int leagues, boolean auto, int read, boolean towing, boolean hollow, float flightShare,
		Vec3 start, Vec3 target, double targetR) {
		this.random = player.getRandom();
		this.from = from;
		this.to = to;
		this.leagues = leagues;
		this.origin = start;
		Vec3 along = target.subtract(start);
		double length = along.length();
		this.axisZ = length < 1.0E-3 ? new Vec3(0.0, 0.0, 1.0) : along.scale(1.0 / length);
		Vec3 up = new Vec3(0.0, 1.0, 0.0).subtract(this.axisZ.scale(this.axisZ.y));
		this.axisY = up.lengthSqr() < 1.0E-6 ? new Vec3(1.0, 0.0, 0.0) : up.normalize();
		this.axisX = this.axisY.cross(this.axisZ).normalize();
		this.arriveR = targetR;
		this.ahead = PodFlight.START + length;
		this.route = Math.max(1.0, length - targetR);
		this.cannon = PodModules.has(pod, PodModules.Kind.KI_CANNON);
		this.shieldFitted = PodModules.has(pod, PodModules.Kind.SHIELD);
		this.beam = PodModules.has(pod, PodModules.Kind.MINING_BEAM);
		this.towing = towing;
		this.heightClass = PodClass.of(pod).ordinal();
		this.speedScale = PodFlight.classSpeed(flightShare) * (towing ? PodTow.SLOW : 1.0) * (hollow ? HOLLOW_DRAG : 1.0);
		this.read = read;
		this.auto = auto;
		this.px = 0.0;
		this.py = 0.0;
		this.pz = PodFlight.START;
		this.hullMax = HULL_BASE + HULL_PER_CLASS * this.heightClass;
		this.hull = this.hullMax;
		this.shield = this.shieldFitted ? SHIELD_MAX : 0.0;
		this.ship.vz = PodFlight.CRUISE * 0.4;
		fill(player);
	}

	/** Whether the throw has saved a fuel that has not yet been paid back to the pod. */
	public boolean takeSaving() {
		if (this.thrown && !this.saved) {
			this.saved = true;
			return true;
		}
		return false;
	}

	/** How far along the way the pod is, 0 to 1: how much nearer the world ahead's air it is than when it came out. */
	public double progress() {
		return Mth.clamp(1.0 - toWorldAhead() / this.route, 0.0, 1.0);
	}

	private double toWorldAhead() {
		return Math.max(0.0, Math.sqrt(this.px * this.px + this.py * this.py + (this.pz - this.ahead) * (this.pz - this.ahead)) - this.arriveR);
	}

	// ---------------------------------------------------------------- the frame

	/** Where the point ({@code x}, {@code y}, {@code z}) of the trip's frame is in deep space. */
	public Vec3 world(double x, double y, double z) {
		return this.origin.add(this.axisX.scale(x)).add(this.axisY.scale(y)).add(this.axisZ.scale(z - PodFlight.START));
	}

	/** Where the deep space point {@code at} is in the trip's frame. */
	private Vec3 local(Vec3 at) {
		Vec3 d = at.subtract(this.origin);
		return new Vec3(d.dot(this.axisX), d.dot(this.axisY), d.dot(this.axisZ) + PodFlight.START);
	}

	/** A direction in deep space, in the trip's frame. */
	private Vec3 localDir(Vec3 dir) {
		return new Vec3(dir.dot(this.axisX), dir.dot(this.axisY), dir.dot(this.axisZ));
	}

	/** Where the pod is in deep space. */
	public Vec3 podAt() {
		return world(this.px, this.py, this.pz);
	}

	/** Which way the pod's nose points in deep space. */
	public Vec3 nose() {
		Vec3 f = forward();
		return this.axisX.scale(f.x).add(this.axisY.scale(f.y)).add(this.axisZ.scale(f.z));
	}

	/** How far the pod leans (degrees; its left side down when it is more than 0). */
	public float lean() {
		return (float) this.ship.bank;
	}

	/** Whether the engine burns this tick, and whether it is boosted. */
	public boolean burning() {
		return this.burning;
	}

	public boolean boosting() {
		return this.boosting;
	}

	private Vec3 forward() {
		return new Vec3(this.ship.nose(0), this.ship.nose(1), this.ship.nose(2));
	}

	private Vec3 shipPos() {
		return new Vec3(this.px, this.py, this.pz);
	}

	// ---------------------------------------------------------------- what is out there

	private Body add(int kind, double x, double y, double z, double r) {
		Body body = new Body(this.nextId++, kind, x, y, z, r);
		this.bodies.add(body);
		return body;
	}

	/** Whether ({@code x}, {@code y}, {@code z}) is clear of every world by {@code room} blocks past its air. */
	private boolean clear(double x, double y, double z, double room) {
		for (Body world : this.worlds) {
			if (world.pos().distanceTo(new Vec3(x, y, z)) < world.r + room) {
				return false;
			}
		}
		Body m = this.maw;
		return m == null || m.pos().distanceTo(new Vec3(x, y, z)) >= m.r * MAW_SKIM;
	}

	private void fill(ServerPlayer player) {
		// the worlds: the one ahead is the way's end, the Maw (when the way doesn't start or end there) pulls, the rest are in the way
		boolean mawPulls = this.from != ZFighterSpace.MAW && this.to != ZFighterSpace.MAW;
		// the sun, in the middle of deep space: no way goes through it
		Vec3 sun = local(SpaceFlight.SUN);
		Body star = new Body(0, PodFlight.PLANET, sun.x, sun.y, sun.z, SpaceFlight.SUN_RADIUS);
		star.ore = SUN_ORE;
		this.worlds.add(star);
		for (int index : WORLDS) {
			Vec3 centre = SpaceFlight.centre(index);
			if (index == this.to || centre == null) {
				continue;
			}
			Vec3 at = local(centre);
			double r = SpaceFlight.size(index);
			if (index == ZFighterSpace.MAW && mawPulls) {
				this.maw = add(PodFlight.MAW, at.x, at.y, at.z, r);
				continue;
			}
			Body world = new Body(0, PodFlight.PLANET, at.x, at.y, at.z, r);
			world.ore = index;
			this.worlds.add(world);
		}
		int fields = FIELDS + (this.leagues >= 3 ? 1 : 0) + (this.random.nextInt(3) == 0 ? 1 : 0);
		for (int f = 0; f < fields; f++) {
			double share = 0.15 + 0.7 * (f + this.random.nextDouble() * 0.6) / fields;
			double cx = (this.random.nextDouble() * 2.0 - 1.0) * FIELD_OFF;
			double cy = (this.random.nextDouble() * 2.0 - 1.0) * FIELD_OFF * 0.6;
			double cz = PodFlight.START + this.route * share;
			int ore = this.random.nextBoolean() ? this.from : this.to;
			int count = ROCKS_MIN + this.random.nextInt(ROCKS_MAX - ROCKS_MIN + 1);
			for (int i = 0; i < count; i++) {
				double r = ROCK_R_MIN + this.random.nextDouble() * (ROCK_R_MAX - ROCK_R_MIN);
				double x = cx + gauss() * FIELD_SPREAD * 0.5, y = cy + gauss() * FIELD_SPREAD * 0.35, z = cz + gauss() * FIELD_SPREAD * 0.7;
				if (!clear(x, y, z, CLEAR_OF_WORLDS + r)) {
					continue;
				}
				Body rock = add(PodFlight.ROCK, x, y, z, r);
				rock.ore = ore;
				rock.maxHp = rock.hp = r * ROCK_HP;
			}
		}
		if (this.random.nextFloat() < WRECK_CHANCE) {
			double share = WRECK_FROM + this.random.nextDouble() * (WRECK_TO - WRECK_FROM);
			double side = this.random.nextBoolean() ? 1.0 : -1.0;
			double x = side * (90.0 + this.random.nextDouble() * 50.0), y = (this.random.nextDouble() - 0.5) * 60.0, z = PodFlight.START + this.route * share;
			if (clear(x, y, z, CLEAR_OF_WORLDS + WRECK_R)) {
				Body wreck = add(PodFlight.WRECK, x, y, z, WRECK_R);
				wreck.vx = -side * WRECK_DRIFT;
				wreck.vy = (this.random.nextDouble() - 0.5) * 0.1;
				wreck.maxHp = wreck.hp = 1.0;
			}
		}
		this.band = ZFighterRaiders.spaceBand(player, this.random);
		this.raidAt = RAID_FROM + this.random.nextDouble() * (RAID_TO - RAID_FROM);
		for (int world : POST_WORLDS) {
			if (world == this.to && ZFighterSpace.charted(this.read, world)) {
				// beside the world ahead, on the side the pod comes in from
				double r = this.arriveR;
				this.post = add(PodFlight.POST, -r * 1.1, r * 0.3, this.ahead - r * 2.1, POST_R);
			}
		}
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
		Input keys = player.getLastClientInput();
		return new Stick(localDir(player.getLookAngle()), keys.forward(), keys.sprint(), keys.backward(),
			PodFlight.input(player).has(PodFlight.SLIDE_KEY), keys.jump(), keys.shift());
	}

	/** One tick of the crossing, for {@code player} flying {@code pod}; what it came to. */
	public Result tick(ServerPlayer player, PodEntity pod, @Nullable ServerPlayer guest) {
		this.tick++;
		Stick in = stick(player);
		if (PodFlight.toggled(player)) {
			this.auto = !this.auto;
			notice(this.auto ? N_AUTO_ON : N_AUTO_OFF, 0);
		}
		if (this.auto && in.any()) {
			this.auto = false;
			notice(N_AUTO_OFF, 0);
		}
		this.flags = 0;
		double cruise = PodFlight.CRUISE * this.speedScale, fast = PodFlight.BOOST * this.speedScale;
		steer(in, cruise);
		fly(player, in, cruise, fast);
		// the Maw pulls (and may throw or take)
		Result maw = mawPull(this.boosting);
		if (maw != Result.FLYING) {
			return maw;
		}
		double vx = this.ship.vx + this.pullX, vy = this.ship.vy + this.pullY, vz = this.ship.vz + this.pullZ;
		this.px += vx;
		this.py += vy;
		this.pz += vz;
		ServerLevel level = (ServerLevel) pod.level();
		edges(level);
		bounce(player, level);
		// bodies
		bodiesMove();
		this.bodyRel = 0.0;
		Result hit = collide(level);
		if (hit != Result.FLYING) {
			return hit;
		}
		Body near = this.post;
		if (near != null) {
			double d = near.pos().distanceTo(shipPos()) - near.r;
			if (d <= DOCK_RANGE) {
				this.flags |= PodFlight.F_CAN_DOCK;
				if (this.ship.speed() <= DOCK_SPEED && in.tool()) {
					return Result.DOCKED;
				}
				if (this.tick >= this.nextHint) {
					notice(N_CAN_DOCK, 0);
					this.nextHint = this.tick + 160;
				}
			}
		}
		tools(player, level, in, vx, vy, vz);
		cannon(player, level, in);
		raiders(player, level);
		this.shield = Math.min(this.shieldFitted ? SHIELD_MAX : 0.0, this.shield + (this.sinceHit++ > SHIELD_DELAY ? SHIELD_MEND : 0.0));
		if (this.hull <= 0.0) {
			return Result.CRASHED;
		}
		// where we are
		if (toWorldAhead() <= 0.0) {
			return Result.ARRIVED;
		}
		if (this.hull < this.hullMax * 0.3 && this.tick % 200 == 0) {
			notice(N_HULL_LOW, 0);
		}
		send(player, guest);
		return Result.FLYING;
	}

	/** The pod after the world's glare, as the client is told, to {@code player} and any passenger. */
	private void send(ServerPlayer player, @Nullable ServerPlayer guest) {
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
		for (Body b : this.bodies) {
			if (b.done && b.kind != PodFlight.WRECK) {
				continue;
			}
			if (b.pos().distanceTo(ship) > VIEW && b.kind != PodFlight.MAW && b.kind != PodFlight.POST) {
				continue;
			}
			float f = b.maxHp <= 0.0 ? 1.0F : (float) Mth.clamp(b.hp / b.maxHp, 0.0, 1.0);
			if (b.kind == PodFlight.WRECK) {
				f = b.done ? 0.0F : (float) b.progress / STRIP_TICKS;
			}
			int tag = b.kind == PodFlight.ROCK ? b.ore + 1 : b.chief ? 1 : 0;
			Vec3 at = world(b.x, b.y, b.z);
			objs.add(new PodFlight.Obj(b.id, b.kind, (float) at.x, (float) at.y, (float) at.z, (float) b.r, f, tag));
		}
		int eta = (int) Math.round(toWorldAhead() / Math.max(0.3, PodFlight.CRUISE * this.speedScale));
		Vec3 at = podAt();
		Vec3 nose = nose();
		float yawDeg = (float) Math.toDegrees(Math.atan2(-nose.x, nose.z)), pitchDeg = (float) -Math.toDegrees(Math.asin(Mth.clamp(nose.y, -1.0, 1.0)));
		PodFlight.State state = new PodFlight.State(PodFlight.PHASE_SPACE, this.flags, (float) this.ship.speed(), (float) progress(), eta, (float) (this.hull / this.hullMax),
			(float) (this.shieldFitted ? this.shield / SHIELD_MAX : 0.0), (float) this.boost, (float) at.x, (float) at.y, (float) at.z, yawDeg, pitchDeg,
			this.from, this.to, this.read, this.noticeSeq << 6 | this.notice, this.noticeArg, this.shot, this.shotAt, this.toolTarget,
			this.toolMax <= 0 ? 0.0F : (float) this.toolProgress / this.toolMax, (float) this.bodyRel, objs);
		ServerPlayNetworking.send(player, state);
		if (guest != null) {
			ServerPlayNetworking.send(guest, state);
		}
	}

	private void notice(int id, int arg) {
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
		this.boosting = asked && this.boost > (was ? 0.0 : BOOST_LEAST);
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
		if (this.auto) {
			double left = toWorldAhead() / this.route;
			if (left < PodFlight.AUTO_SLOW_SHARE) {
				top = Math.min(top, cruise * Mth.lerp(Math.max(0.0, left) / PodFlight.AUTO_SLOW_SHARE, PodFlight.AUTO_SLOW_FLOOR, 1.0));
			}
		}
		if (thrown) {
			top = Math.max(top, THROW_SPEED);
		}
		if (braking) {
			this.ship.brake(0.0);
		} else if (this.burning) {
			boolean hard = this.boosting || thrown;
			this.ship.engine(top, hard ? feel.boostPush() : this.auto ? AUTO_PUSH : feel.push(),
				this.auto ? AUTO_GRIP : in.slide() ? 0.0 : hard ? feel.boostGrip() : feel.grip());
		} else {
			this.ship.coast(cruise);
			this.flags |= PodFlight.F_COAST;
		}
		if (this.boosting) {
			this.boost = Math.max(0.0, this.boost - 1.0 / BOOST_DRAIN);
			this.flags |= PodFlight.F_BOOST;
		} else {
			this.boost = Math.min(1.0, this.boost + 1.0 / BOOST_REFILL);
		}
	}

	/** The autopilot's heading: for the world ahead, bent round rocks, wrecks and worlds in the way and out of the Maw's band. */
	private Vec3 autoHeading() {
		Vec3 ship = shipPos();
		Vec3 go = new Vec3(0.0, 0.0, this.ahead).subtract(ship).normalize();
		Vec3 f = forward();
		List<Body> round = new ArrayList<>(this.bodies);
		round.addAll(this.worlds);
		for (Body b : round) {
			if (b.done) {
				continue;
			}
			double clear = switch (b.kind) {
				case PodFlight.ROCK -> b.r + 16.0;
				case PodFlight.WRECK -> b.r + 20.0;
				case PodFlight.MAW -> b.r * MAW_SKIM * 1.2;
				case PodFlight.PLANET -> b.r + WORLD_ROOM;
				default -> 0.0;
			};
			if (clear <= 0.0) {
				continue;
			}
			Vec3 rel = b.pos().subtract(ship);
			double along = rel.dot(f);
			double reach = b.kind == PodFlight.MAW || b.kind == PodFlight.PLANET ? clear * 1.5 + 120.0 : 120.0;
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

	/** Deep space's floor and roof: the pod is held off them. */
	private void edges(ServerLevel level) {
		Vec3 at = podAt();
		double y = Mth.clamp(at.y, level.getMinY() + EDGE, level.getMaxY() - EDGE);
		if (y != at.y) {
			Vec3 back = local(new Vec3(at.x, y, at.z));
			this.px = back.x;
			this.py = back.y;
			this.pz = back.z;
		}
	}

	/** Any other world's air bounces the pod off it: the fuel was burned for the way ahead. */
	private void bounce(ServerPlayer player, ServerLevel level) {
		Vec3 ship = shipPos();
		for (Body world : this.worlds) {
			Vec3 rel = ship.subtract(world.pos());
			double d = rel.length();
			double skin = world.r + SHIP_R;
			if (d >= skin) {
				continue;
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
				notice(N_OFF_COURSE, world.ore + 1);
				Vec3 at = podAt();
				Shakes.send(player, 0.5F, at);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 1.0F, 0.5F);
			}
		}
	}

	private boolean raidersNear() {
		for (Body b : raidersAlive()) {
			if (b.pos().distanceTo(shipPos()) < FIRE_RANGE) {
				return !this.cannon;
			}
		}
		return false;
	}

	private List<Body> raidersAlive() {
		List<Body> alive = new ArrayList<>();
		for (Body b : this.bodies) {
			if (b.kind == PodFlight.RAIDER && !b.done) {
				alive.add(b);
			}
		}
		return alive;
	}

	// ---------------------------------------------------------------- the Maw

	/** Its pull on the pod; a throw or a capture. */
	private Result mawPull(boolean boosting) {
		Body m = this.maw;
		if (m == null) {
			return Result.FLYING;
		}
		Vec3 to = m.pos().subtract(shipPos());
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
				notice(N_THROWN, SLING_SAVES);
			}
			this.skimTicks = 0;
		}
		if (this.notice != N_MAW && this.tick % 100 == 1) {
			notice(N_MAW, 0);
		}
		if (distance < m.r + SHIP_R) {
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

	/** Whether the pod was taken by the Maw (the last tick's result was a crash with the Maw close). */
	public boolean caught() {
		Body m = this.maw;
		return m != null && m.pos().distanceTo(shipPos()) < m.r + SHIP_R + 1.0;
	}

	// ---------------------------------------------------------------- bodies moving, and hitting

	private void bodiesMove() {
		Iterator<Body> it = this.bodies.iterator();
		while (it.hasNext()) {
			Body b = it.next();
			if (b.kind == PodFlight.WRECK || b.kind == PodFlight.BOLT) {
				b.x += b.vx;
				b.y += b.vy;
				b.z += b.vz;
				if (b.kind == PodFlight.BOLT && --b.life <= 0) {
					it.remove();
				}
			}
		}
	}

	/** Damage to the pod: the shield first. */
	private void damage(ServerLevel level, double amount) {
		this.sinceHit = 0;
		if (this.shield > 0.0) {
			double soaked = Math.min(this.shield, amount);
			this.shield -= soaked;
			amount -= soaked;
			if (this.shield <= 0.0) {
				notice(N_SHIELD_DOWN, 0);
			}
		}
		this.hull -= amount;
		Vec3 at = podAt();
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.7F, 0.6F);
	}

	/** Rocks and bolts that touch the pod. */
	private Result collide(ServerLevel level) {
		Vec3 ship = shipPos();
		Iterator<Body> it = this.bodies.iterator();
		while (it.hasNext()) {
			Body b = it.next();
			if (b.done) {
				continue;
			}
			double d = b.pos().distanceTo(ship);
			if (b.kind == PodFlight.ROCK && d < b.r + SHIP_R) {
				damage(level, Math.min(8.0, 1.0 + b.r * 0.35 + this.ship.speed() * 0.8));
				this.ship.scale(0.4);
				b.done = true;
				Vec3 at = world(b.x, b.y, b.z);
				MagicFx.burst(level, at.x, at.y, at.z, 0x8B8276, 1.4F, 24, b.r * 0.5, b.r * 0.5, b.r * 0.5);
			} else if (b.kind == PodFlight.BOLT && d < BOLT_HIT + SHIP_R) {
				damage(level, BOLT_DAMAGE);
				MagicFx.blast(level, podAt(), 2.5F, BOLT_RGB);
				it.remove();
			} else if (b.kind == PodFlight.WRECK && d < b.r + SHIP_R * 0.5) {
				// nudged off: a wreck is not run into twice
				Vec3 away = ship.subtract(b.pos()).normalize();
				this.px += away.x * 2.0;
				this.py += away.y * 2.0;
				this.pz += away.z * 2.0;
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
		Body rock = null;
		double best = Double.MAX_VALUE;
		Body wreck = null;
		double wreckBest = Double.MAX_VALUE;
		for (Body b : this.bodies) {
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
				notice(N_WRECK, 0);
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
			Vec3 at = world(rock.x, rock.y, rock.z);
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
			this.toolMax = STRIP_TICKS;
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
			Vec3 at = world(wreck.x, wreck.y, wreck.z);
			if (this.tick % 4 == 0) {
				MagicFx.burst(level, at.x, at.y, at.z, MagicFx.CRACKLE_COLOR, 0.4F, 3, wreck.r * 0.4, wreck.r * 0.3, wreck.r * 0.4);
			}
			if (wreck.progress >= STRIP_TICKS) {
				wreck.done = true;
				PodLoot.strip(player, this.random);
				notice(N_STRIPPED, 0);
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
			if (this.tick >= this.nextHint) {
				notice(N_NO_CANNON, 0);
				this.nextHint = this.tick + 160;
			}
			return;
		}
		this.coolCannon = CANNON_WAIT;
		Vec3 ship = shipPos();
		Vec3 f = forward();
		Body hit = null;
		double best = Double.MAX_VALUE;
		for (Body b : this.bodies) {
			if (b.kind != PodFlight.RAIDER || b.done) {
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
		this.shot++;
		this.shotAt = hit == null ? -1 : hit.id;
		Vec3 muzzle = podAt().add(nose().scale(3.0));
		Vec3 end = hit == null ? podAt().add(nose().scale(CANNON_RANGE)) : world(hit.x, hit.y, hit.z);
		MagicFx.beam(level, muzzle, end, 0.35F, CANNON_RGB, 4);
		level.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.8F, 1.4F);
		if (hit != null) {
			hit.hp -= CANNON_DAMAGE * (1.0 + 0.1 * this.heightClass);
			MagicFx.blast(level, end, 2.0F, CANNON_RGB);
			if (hit.hp <= 0.0) {
				hit.done = true;
				PodLoot.raider(player, hit.chief);
				MagicFx.blast(level, end, (float) hit.r * 1.6F, MagicFx.EMBER_COLOR);
				level.playSound(null, end.x, end.y, end.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 3.0F, 0.8F);
			}
		}
	}

	// ---------------------------------------------------------------- the raiders

	private void raiders(ServerPlayer player, ServerLevel level) {
		Vec3 ship = shipPos();
		if (!this.raidSpawned && this.band > 0 && progress() >= this.raidAt) {
			this.raidSpawned = true;
			Vec3 f = forward();
			for (int i = 0; i < this.band; i++) {
				Vec3 at = ship.subtract(f.scale(RAID_BEHIND)).add((this.random.nextDouble() - 0.5) * 160.0, (this.random.nextDouble() - 0.5) * 100.0,
					(this.random.nextDouble() - 0.5) * 80.0);
				Body raider = add(PodFlight.RAIDER, at.x, at.y, at.z, RAIDER_R);
				raider.chief = i == 0;
				raider.maxHp = raider.hp = raider.chief ? CHIEF_HP : RAIDER_HP;
				raider.wait = FIRE_BASE + this.random.nextInt(FIRE_SPREAD);
			}
			notice(N_RAIDERS, this.band);
		}
		List<Body> alive = raidersAlive();
		if (alive.isEmpty()) {
			if (this.raidSpawned && !this.raidBeaten && !this.raidLost) {
				this.raidBeaten = true;
				notice(N_BEATEN, 0);
			}
			return;
		}
		boolean allFar = true;
		for (Body b : alive) {
			Vec3 rel = ship.subtract(b.pos());
			double d = rel.length();
			Vec3 out = d < 0.01 ? new Vec3(0.0, 0.0, -1.0) : rel.scale(-1.0 / d);
			// hold a standoff, circling a little; the chase is as fast as their pod goes
			Vec3 tangent = new Vec3(-out.z, 0.0, out.x).scale(0.8);
			Vec3 want = d > STANDOFF ? rel.scale(1.0 / d) : rel.scale(-0.2 / Math.max(d, 1.0)).add(tangent);
			if (d <= STANDOFF) {
				want = tangent.add(rel.scale(1.0 / Math.max(d, 1.0)).scale(Math.min(1.0, (d - STANDOFF * 0.6) / STANDOFF)));
			}
			double pace = d > STANDOFF ? RAIDER_SPEED : RAIDER_SPEED * 0.5;
			Vec3 step = want.lengthSqr() < 1.0E-6 ? Vec3.ZERO : want.normalize().scale(pace);
			b.x += step.x;
			b.y += step.y;
			b.z += step.z;
			if (--b.wait <= 0 && d < FIRE_RANGE) {
				b.wait = FIRE_BASE + this.random.nextInt(FIRE_SPREAD);
				double lead = d / BOLT_SPEED;
				Vec3 vel = new Vec3(this.ship.vx, this.ship.vy, this.ship.vz);
				Vec3 aim = ship.add(vel.scale(lead)).add((this.random.nextDouble() - 0.5) * 14.0, (this.random.nextDouble() - 0.5) * 14.0,
					(this.random.nextDouble() - 0.5) * 14.0).subtract(b.pos());
				Vec3 dir = aim.normalize().scale(BOLT_SPEED);
				Body bolt = add(PodFlight.BOLT, b.x, b.y, b.z, 1.5);
				bolt.vx = dir.x;
				bolt.vy = dir.y;
				bolt.vz = dir.z;
				bolt.life = BOLT_LIFE;
				Vec3 at = world(b.x, b.y, b.z);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 1.2F, 0.7F);
			}
			if (d < LOSE_RANGE) {
				allFar = false;
			}
		}
		this.farBehind = allFar ? this.farBehind + 1 : 0;
		if (this.farBehind >= LOSE_TICKS) {
			for (Body b : alive) {
				b.done = true;
			}
			this.raidLost = true;
			notice(N_LOST, 0);
		}
	}

	/** The state the client is sent when the crossing is over, so its HUD closes. */
	public static PodFlight.State end() {
		return new PodFlight.State(PodFlight.PHASE_END, 0, 0.0F, 1.0F, 0, 1.0F, 0.0F, 1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, -1, -1, 0, 0, 0, 0, -1, -1, 0.0F, 0.0F,
			List.of());
	}
}
