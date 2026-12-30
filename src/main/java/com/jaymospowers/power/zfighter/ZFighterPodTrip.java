package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.farwatch.hold.FarwatchHold;
import com.jaymospowers.power.zfighter.farwatch.hold.Fold;
import com.jaymospowers.power.zfighter.fuel.PodFuel;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodModules;
import com.jaymospowers.power.zfighter.pod.ShipHull;
import com.jaymospowers.power.zfighter.pod.ShipSounds;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.incursion.Landing;
import com.jaymospowers.power.zfighter.outer.Outer;
import com.jaymospowers.power.zfighter.outer.OuterWorld;
import com.jaymospowers.power.zfighter.pod.PodClass;
import com.jaymospowers.power.zfighter.pod.PodGrades;
import com.jaymospowers.power.zfighter.pod.PodLegs;
import com.jaymospowers.power.zfighter.pod.PodBeacons;
import com.jaymospowers.power.zfighter.pod.PodParts;
import com.jaymospowers.power.zfighter.pod.PodClimb;
import com.jaymospowers.power.zfighter.pod.PodFlight;
import com.jaymospowers.power.zfighter.pod.PodPost;
import com.jaymospowers.power.zfighter.pod.PodReturn;
import com.jaymospowers.power.zfighter.pod.PodSpace;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import com.jaymospowers.power.zfighter.pod.PodTow;
import com.jaymospowers.power.zfighter.pod.PodPart;
import com.jaymospowers.power.zfighter.solmere.Solmere;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.18.4, Andy) A trip in the space pod, which you now ride: the pod entity ({@link PodEntity}, tagged {@link #TAG} for the trip)
 * takes you in, and it counts down shaking and smoking, then lifts off on its fire with you
 * inside while everyone near watches it go. Then the pilot flies it: up through the sky bands of the world they leave ({@link PodClimb}),
 * out into deep space with no loading screen, and into any world out there ({@link PodSpace}), down through its sky onto any spot
 * ({@link PodClimb} again; {@link #beginArrival}), or back up out of it without landing. Lifting off burns fuel ({@code
 * ZFighterSpace.liftCost}), and so does boosting; cruising is free. Or the autopilot does it, to the course: then the pod comes down out of the sky over open ground anywhere on the far world (no landing pad: {@link #ground}), slowing
 * on its thrusters, and sets down; it stands there holding the fuel left, and you climb out beside it. (0.18.50) It is the real
 * pod with the parts it was launched with: one that isn't whole lands hard ({@link #HARD_LANDING_DAMAGE}) and shakes
 * {@link #SHAKEN_MIN} to {@link #SHAKEN_MAX} parts loose.
 * <p>
 * You can't climb out mid-trip ({@code ZFighterPodRideMixin}) and nothing hurts you. Leaving the game mid-trip ends it at once:
 * before the lift the pod stands where it was with its fuel back; after it, the pod is set down where it was going and you wake
 * beside it when you come back ({@link #PENDING}).
 */
public final class ZFighterPodTrip {
	// ---- tuning ----
	/** The countdown (ticks), the lift (ticks), how fast the lift speeds up and its top speed (blocks a tick). */
	/** What is in an escape pod's tank. */
	static final int ESCAPE_FUEL = 6;
	static final int COUNTDOWN_TICKS = 60, LIFT_TICKS = 70;
	static final double LIFT_ACCEL = 0.03, LIFT_TOP = 1.6;
	/** Off the ground it swings its nose up this far (degrees) between these ticks of the lift. */
	static final double LIFT_NOSE = 72.0;
	static final int NOSE_FROM = 12, NOSE_TAKES = 34;
	/** A landing nobody flies comes in from this far off to one side (blocks), nose down this steep (degrees), level again this high. */
	static final double GLIDES_IN = 20.0, GLIDE_NOSE = 60.0, GLIDE_FLARE = 14.0;
	/** How far over the world's top a descent starts from (blocks). */
	static final int CRUISE_OVER_TOP = PodFlight.CLIMB_OVER_TOP;
	/** A landing by hand starts this far under the top of a far world's sky (blocks). The descent: how high over the ground it starts, its top and bottom speed, how quickly it slows, and when it gives up. */
	static final int ARRIVE_BELOW = 8;
	static final int DESCENT_HEIGHT = 56, DESCENT_MAX_TICKS = 400;
	static final double DESCENT_FAST = 1.2, DESCENT_SLOW = 0.12, DESCENT_EASE = 0.05;
	/** (0.18.50) A pod that isn't whole lands hard: the pilot takes this much fall damage and this many parts (not the keel) come off. */
	static final float HARD_LANDING_DAMAGE = 6.0F;
	static final int SHAKEN_MIN = 1, SHAKEN_MAX = 2;
	/** How high a pod is, to find room for it (blocks). */
	static final double POD_HEIGHT = 2.0;
	/** Where on a far world the pod may come down: within this many blocks of the middle, tried this many times. */
	static final int LAND_RANGE = 360, LAND_TRIES = 40;

	/** (0.18.52) For the pod package: tells Kingdoms {@code player} did a deed that opens a world tier (see {@code ZFighterKingdoms.deed}). */
	public static void deed(ServerPlayer player, String deed) {
		ZFighterKingdoms.deed(player, deed);
	}

	/** The tag on the pod you ride. */
	public static final String TAG = "jaymospowers.space_pod";

	enum Phase {
		COUNTDOWN, LIFT,
		/** Patch 9: the pilot flies the pod up through the sky bands, in the real world ({@link PodClimb}). */
		CLIMB,
		/** Patch 9: the crossing between the worlds, flown through deep space ({@link PodSpace}). */
		SPACE,
		DESCENT,
		/** (0.20.36) Caught in the high sky by a raider band ({@link ZFighterHighSky}): the pod hangs struck, the pilot is out fighting. */
		AMBUSH
	}

	/** One trip: where to (a destination index or Home), the fuel it will leave in the pod, the parts it carries, and where it is in the flight. */
	private static final class Trip {
		int dest;
		/** What is in the tank now, and what was before the lift. */
		double fuel;
		final int fuelBefore;
		/** (0.18.50) The grade of the fuel in the tank, carried to the pod that lands. */
		int fuelGrade;
		/** The world it is in, or left last. */
		ResourceKey<Level> from;
		/** Where it lifted off. */
		final ResourceKey<Level> launched;
		final BlockPos origin;
		/** Whether it has been out in deep space (a hop up and down again is no landing on a world). */
		boolean out;
		/** The share of a boost's fuel this pod burns (a kick stage's saving). */
		double thrift = 1.0;
		Phase phase = Phase.COUNTDOWN;
		int ticks = COUNTDOWN_TICKS;
		double speed;
		@Nullable PodEntity pod;
		int filled, damaged;
		/** (0.18.51) Whether the pod was finished, its mend grade, and the passenger a second seat carries (they ride and land with the pilot). */
		boolean finished;
		int grade;
		/** (0.18.56) A Starlit Lens on the mast, carried to the pod that lands. */
		boolean lens;
		/** What else the pod carries (sockets, modules, forging, the hold), the share of the flight its class takes, and whether it has landing legs. */
		PodEntity.@Nullable Extras extras;
		float flightScale = 1.0F;
		boolean legs = true;
		@Nullable UUID guest;
		@Nullable ResourceKey<Level> to;
		@Nullable BlockPos ground;
		/** (0.20.36) An ambush in the high sky: its raiders, whether they are beaten (or gone), and whether the pod ran with them on it. */
		final List<UUID> raiders = new ArrayList<>();
		boolean cleared;
		boolean battered;
		/** Whether it wasn't whole when it lifted off; what was torn off it on the way (as {@link PodPart} bits). */
		boolean shaky;
		int torn;
		/** Patch 9: the climb, the crossing, whether the autopilot flies, whether the high-sky ambush has been rolled, whether the pod crashed, what it tows. */
		PodClimb.@Nullable Flight climb;
		@Nullable PodSpace sim;
		boolean auto = true;
		boolean ambushRolled;
		boolean crashed;
		PodTow.@Nullable Towed towed;
		/** Whether the descent is coming in from deep space (its first seconds glow with the heat of the air). */
		boolean fromSpace;
		/** Set down at a trade stop, out in deep space: no world has been reached. */
		boolean docked;
		/** An escape pod: good for one way, and it falls apart where it lands. */
		boolean escape;
		/** Whoever flew it has gone aboard a ship of blocks: the trip is over where it is. */
		boolean over;

		Trip(int dest, int fuel, int fuelBefore, ResourceKey<Level> from, BlockPos origin) {
			this.dest = dest;
			this.fuel = fuel;
			this.fuelBefore = fuelBefore;
			this.from = from;
			this.launched = from;
			this.origin = origin;
		}

		/** The whole fuel left in the tank, as a standing pod holds it. */
		int fuelLeft() {
			return (int) Math.floor(this.fuel + 1.0E-6);
		}
	}

	/** Where a player who left the game mid-trip wakes: the dimension and the spot beside their pod. */
	public record Pending(String dimension, BlockPos pos) {
		public static final Codec<Pending> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("dimension").forGetter(Pending::dimension),
			BlockPos.CODEC.fieldOf("pos").forGetter(Pending::pos)).apply(i, Pending::new));
	}

	public static final AttachmentType<Pending> PENDING = AttachmentRegistry.create(JaymosPowers.id("zfighter_space_pending"),
		builder -> builder.persistent(Pending.CODEC));
	/** How many trips a player has flown: after the first, the flight can be skipped. */
	public static final AttachmentType<Integer> FLIGHTS = AttachmentRegistry.create(JaymosPowers.id("zfighter_space_flights"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());

	private static final Map<UUID, Trip> TRIPS = new HashMap<>();
	/** (0.18.51) Passengers of a second seat, by who is aboard, to their pilot. */
	private static final Map<UUID, UUID> GUESTS = new HashMap<>();
	/** Set while the hard landing hurts the pilot (a trip's pilot is otherwise unhurtable). */
	private static boolean hurting;

	private ZFighterPodTrip() {
	}

	static void init() {
		// (0.20.36) nothing hurts you on a trip, but in an ambush you are out of the pod and fair game
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> hurting
			|| !(entity instanceof ServerPlayer player && shielded(player)));
		// flying out to the far worlds without a pod (anyone in the air, past the top of the high sky)
		SpaceFlight.init();
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				Trip trip = TRIPS.get(player.getUUID());
				if (trip != null && trip.phase == Phase.AMBUSH) {
					TRIPS.remove(player.getUUID());
					lost(player.level().getServer(), trip);
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> leave(handler.getPlayer()));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> wake(handler.getPlayer()));
		// (a pod left over from a trip that no longer runs loses its trip tag when it loads: see PodEntity.init)
	}

	/**
	 * The falling world {@code player} is on has gone from under them ({@code incursion.Landing}): out into deep space in the ship
	 * they're flying, or the one standing near them if it can fly. False when they have none.
	 */
	public static boolean thrownOff(ServerPlayer player) {
		Trip trip = TRIPS.get(player.getUUID());
		if (GUESTS.containsKey(player.getUUID())) {
			return true;
		}
		if (trip == null) {
			PodEntity near = null;
			for (PodEntity pod : player.level().getEntitiesOfClass(PodEntity.class, player.getBoundingBox().inflate(96.0), p -> !p.locked() && p.canLaunch())) {
				near = near == null || pod.distanceToSqr(player) < near.distanceToSqr(player) ? pod : near;
			}
			if (near == null) {
				return false;
			}
			start(player, ZFighterSpace.HOME_INDEX, near, near.fuel(), near.fuel(), false, null);
			trip = TRIPS.get(player.getUUID());
		}
		if (trip == null || trip.phase == Phase.AMBUSH) {
			return false;
		}
		beginSpace(player, trip);
		return true;
	}

	/**
	 * {@code player} is thrown clear of a ship in an escape pod at {@code at}, out in deep space: it flies itself to world {@code to},
	 * unless they take the stick. False when they are on a trip already.
	 */
	public static boolean bail(ServerPlayer player, Vec3 at, int to) {
		if (flying(player)) {
			return false;
		}
		player.stopRiding();
		PodEntity pod = PodEntity.spawn(player.level(), at, true, ESCAPE_FUEL);
		start(player, to, pod, ESCAPE_FUEL, ESCAPE_FUEL, true, null);
		Trip trip = TRIPS.get(player.getUUID());
		if (trip == null) {
			pod.discard();
			return false;
		}
		trip.escape = true;
		beginSpace(player, trip);
		return true;
	}

	/** Whether {@code player} is on a trip (seated, lifting, flying or coming down). */
	public static boolean flying(ServerPlayer player) {
		return TRIPS.containsKey(player.getUUID()) || GUESTS.containsKey(player.getUUID());
	}

	/** (0.20.36) Whether {@code player} is on a trip and inside it (not thrown out into an ambush). */
	private static boolean shielded(ServerPlayer player) {
		Trip trip = TRIPS.get(player.getUUID());
		if (trip == null) {
			UUID pilot = GUESTS.get(player.getUUID());
			if (pilot == null) {
				return false;
			}
			trip = TRIPS.get(pilot);
		}
		return trip == null || trip.phase != Phase.AMBUSH;
	}

	/** (0.18.51) The passenger of {@code trip}, if they are still aboard and about; otherwise the trip forgets them. */
	private static @Nullable ServerPlayer guest(MinecraftServer server, Trip trip) {
		if (trip.guest == null) {
			return null;
		}
		ServerPlayer guest = server.getPlayerList().getPlayer(trip.guest);
		if (guest == null || !guest.isAlive()) {
			GUESTS.remove(trip.guest);
			trip.guest = null;
		}
		return guest;
	}

	/** (0.18.51) A trip is over: its passenger is no longer a passenger. */
	private static void forget(Trip trip) {
		if (trip.guest != null) {
			GUESTS.remove(trip.guest);
			trip.guest = null;
		}
	}

	/** Whether {@code entity} is the pod of a trip under way. */
	public static boolean tracked(Entity entity) {
		for (Trip trip : TRIPS.values()) {
			if (trip.pod == entity) {
				return true;
			}
		}
		return false;
	}

	// ---- (0.20.36) the high-sky ambush ----
	/** How long the raiders stay at it before they break off (ticks), and how near the pod (blocks) you climb back in. */
	static final int AMBUSH_TICKS = 20 * 180;
	static final double BOARD_RANGE = 2.5;

	// ---------------------------------------------------------------- the start

	/** Seats {@code player} in {@code pod} (the pod entity the star map was opened at) and starts the countdown. */
	static void start(ServerPlayer player, int dest, PodEntity pod, int fuelLeft, int fuelBefore, boolean auto, @Nullable PodEntity towed) {
		com.jaymospowers.core.PackAdvancements.deed(player, "pod");
		ServerLevel level = player.level();
		BlockPos at = pod.blockPosition();
		Trip trip = new Trip(dest, fuelLeft, fuelBefore, level.dimension(), at);
		trip.fuelGrade = pod.fuelGrade();
		trip.filled = pod.filled();
		trip.damaged = pod.damagedMask();
		trip.shaky = !pod.complete();
		trip.pod = pod;
		trip.finished = pod.finished();
		trip.grade = pod.grade();
		trip.lens = pod.lens() && pod.has(PodPart.MAST, 0);
		trip.extras = pod.extras();
		trip.flightScale = PodClass.of(pod).flight;
		trip.thrift = PodModules.has(pod, PodModules.Kind.KICK_STAGE) ? PodModules.KICK_SHARE : 1.0;
		trip.legs = PodLegs.lands(pod);
		trip.auto = auto;
		// a pod that crashed and was mended and fuelled flies as any other
		PodTow.clear(pod);
		if (towed != null) {
			trip.towed = PodTow.take(player, towed);
			if (pod.hull().hauls) {
				pod.setOnBack(trip.towed.extras().hull());
			}
		}
		// (0.18.50) a second seat: whoever else is aboard comes along
		ServerPlayer guest = null;
		for (Entity rider : pod.getPassengers()) {
			if (guest == null && pod.seats() > 1 && rider instanceof ServerPlayer other && other != player) {
				guest = other;
			}
		}
		pod.ejectPassengers();
		pod.setHovering(true);
		pod.addTag(TAG);
		player.startRiding(pod, true, true);
		if (guest != null) {
			trip.guest = guest.getUUID();
			GUESTS.put(guest.getUUID(), player.getUUID());
			guest.startRiding(pod, true, true);
			guest.sendOverlayMessage(Component.translatable("message.jaymospowers.space_countdown", COUNTDOWN_TICKS / 20).withStyle(ChatFormatting.GOLD));
		}
		TRIPS.put(player.getUUID(), trip);
		level.playSound(null, at, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0F, 0.7F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_countdown", COUNTDOWN_TICKS / 20).withStyle(ChatFormatting.GOLD));
	}

	/** The pod you ride, carrying the trip's parts, in the air at {@code at} (held up, tagged for the trip). */
	private static PodEntity pod(ServerLevel level, Vec3 at, float yaw, Trip trip) {
		PodEntity pod = PodEntity.spawn(level, at, false, trip.fuelBefore);
		pod.setFuelGrade(trip.fuelGrade);
		pod.setParts(trip.filled, trip.damaged);
		pod.setFinished(trip.finished);
		pod.setGrade(trip.grade);
		pod.setLens(trip.lens);
		if (trip.extras != null) {
			pod.applyExtras(trip.extras);
		}
		if (trip.towed != null && pod.hull().hauls) {
			pod.setOnBack(trip.towed.extras().hull());
		}
		pod.setYRot(yaw);
		pod.setHovering(true);
		// tagged once it is in the world, so the load check doesn't take it for a leftover
		pod.addTag(TAG);
		return pod;
	}

	// ---------------------------------------------------------------- every tick

	static void tick(MinecraftServer server) {
		if (TRIPS.isEmpty()) {
			return;
		}
		List<UUID> done = new ArrayList<>();
		for (Map.Entry<UUID, Trip> entry : new ArrayList<>(TRIPS.entrySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null) {
				forget(entry.getValue());
				done.add(entry.getKey());
				continue;
			}
			if (step(player, entry.getValue())) {
				forget(entry.getValue());
				done.add(entry.getKey());
			}
		}
		for (UUID id : done) {
			TRIPS.remove(id);
			ServerPlayer pilot = server.getPlayerList().getPlayer(id);
			if (pilot != null) {
				// the flight view of the pilot (and of anyone in the second seat) closes
				ServerPlayNetworking.send(pilot, PodSpace.end());
				PodFlight.forget(pilot);
			}
		}
	}

	/** One tick of a trip; true when it is over. */
	private static boolean step(ServerPlayer player, Trip trip) {
		if (trip.phase == Phase.AMBUSH) {
			return ambush(player, trip);
		}
		ServerLevel level = player.level();
		if (trip.pod == null || trip.pod.isRemoved() || trip.pod.level() != level) {
			if (trip.pod != null && !trip.pod.isRemoved()) {
				// the pilot was taken to another level mid-trip: the pod follows, the old one goes
				trip.pod.discard();
			}
			trip.pod = pod(level, player.position(), player.getYRot(), trip);
		}
		PodEntity pod = trip.pod;
		if (player.getVehicle() != pod) {
			player.startRiding(pod, true, true);
		}
		player.resetFallDistance();
		ServerPlayer guest = guest(level.getServer(), trip);
		if (guest != null) {
			if (guest.level() != level) {
				// taken to another level mid-trip: they are no longer aboard
				forget(trip);
			} else {
				if (guest.getVehicle() != pod) {
					guest.startRiding(pod, true, true);
				}
				guest.resetFallDistance();
			}
		}
		Vec3 at = pod.position();
		switch (trip.phase) {
			case COUNTDOWN -> {
				if (trip.ticks % 20 == 0 && trip.ticks > 0) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_count", trip.ticks / 20).withStyle(ChatFormatting.GOLD));
					level.playSound(null, at.x, at.y, at.z, SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.BLOCKS, 1.0F, 0.8F + 0.2F * (3 - trip.ticks / 20));
				}
				level.sendParticles(ParticleTypes.SMOKE, at.x, at.y + 0.2, at.z, 6, 0.7, 0.1, 0.7, 0.02);
				if (trip.ticks < 25) {
					level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.1, at.z, 4, 0.4, 0.05, 0.4, 0.02);
				}
				if (trip.ticks % 6 == 0) {
					Shakes.send(player, 0.25F, at);
				}
				if (trip.ticks <= 1 && FarwatchHold.inside(player)) {
					// (no sky over the bay: it's straight out of the fold)
					beginSpace(player, trip);
					return false;
				}
				if (--trip.ticks <= 0) {
					trip.phase = Phase.LIFT;
					trip.ticks = LIFT_TICKS;
					level.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.BLOCKS, 3.0F, 0.5F);
					level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.0F, 1.6F);
					level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.2, at.z, 40, 1.5, 0.2, 1.5, 0.12);
				}
			}
			case LIFT -> {
				trip.speed = Math.min(LIFT_TOP, trip.speed + LIFT_ACCEL);
				move(pod, at.add(0.0, trip.speed, 0.0));
				pod.tilt((float) (-LIFT_NOSE * Mth.smoothstep((float) Mth.clamp((LIFT_TICKS - trip.ticks - NOSE_FROM) / (double) NOSE_TAKES, 0.0, 1.0))), 0.0F);
				pod.setBurn(PodEntity.BURNING);
				thrust(level, at, 10);
				if (trip.ticks % 4 == 0) {
					Shakes.send(player, 0.45F, at.add(0.0, -3.0, 0.0));
				}
				if (--trip.ticks <= 0) {
					if (level.dimension() == SpaceFlight.DEEP_SPACE) {
						// off a trade stop: it's out there already
						beginSpace(player, trip);
						return false;
					}
					beginClimb(player, trip);
					if (level.dimensionType().hasCeiling()) {
						// a world with a roof has no sky to climb: the lift has carried it up through the rock
						beginSpace(player, trip);
					}
				}
			}
			case CLIMB -> {
				PodClimb.Flight climb = trip.climb;
				if (climb == null) {
					climb = trip.climb = new PodClimb.Flight(pod.hull(), at.y, trip.auto, trip.out);
				}
				// (Twain's other land is overhead: a pod goes in and out by the middle, where nothing weighs anything)
				double top = level.dimension() == com.jaymospowers.power.zfighter.farshore.ShoreWorld.TWAIN.level() ? com.jaymospowers.power.zfighter.farshore.ShoreWorld.MIDDLE
					: level.getMaxY() + PodFlight.CLIMB_OVER_TOP;
				if (!climb.landing && !trip.ambushRolled && at.y >= ZFighterHighSky.ambushY(level.getServer())) {
					// up through the high sky, and a raider band may be waiting there
					trip.ambushRolled = true;
					if (ZFighterHighSky.ambushes(player, trip.from, player.getAttachedOrElse(FLIGHTS, 1) - 1)) {
						beginAmbush(player, trip);
						return false;
					}
				}
				if (climb.auto || pod.burn() >= PodEntity.BURNING) {
					thrust(level, at, climb.auto ? 3 : 2);
				}
				if (climb.landing && pod.tickCount % 10 == 0) {
					// a landing yard under it has a pad lit before it's down
					climb.pad = pod.tickCount % 20 == 0 ? ZFighterYard.keep(level, player, pod.blockPosition(), climb.pad) : climb.pad;
					if (climb.pad != null) {
						ZFighterYard.light(level, climb.pad);
					}
				}
				if (climb.landing && trip.ticks > 0) {
					glow(player, guest, level, at, trip.ticks--);
				}
				PodClimb.Result result = PodClimb.step(player, level, pod, climb, top, trip.flightScale, guest, (float) (trip.fuel / pod.maxFuel()), trip.thrift);
				trip.fuel = Math.max(0.0, trip.fuel - climb.takeBurned());
				switch (result) {
					case OUT -> beginSpace(player, trip);
					case DOWN -> {
						return down(player, trip, climb);
					}
					case OVER_LANDING -> {
						// the autopilot has its flat ground right under it: straight down
						BlockPos flat = climb.flat;
						trip.dest = Landing.on(level) ? SpacePlaces.falling(Landing.at(level, player.position()).target()) : Outer.index(level, player.getX());
						trip.to = level.dimension();
						trip.ground = flat;
						trip.fromSpace = false;
						trip.phase = Phase.DESCENT;
						trip.ticks = DESCENT_MAX_TICKS + (int) Math.max(0.0, at.y - (flat == null ? at.y : flat.getY()));
					}
					default -> {
					}
				}
			}
			case SPACE -> {
				PodSpace sim = trip.sim;
				if (sim == null) {
					beginDescent(player, trip);
					return false;
				}
				PodSpace.Result result = sim.tick(player, pod, guest);
				// the pod is where the crossing says, its nose on the way it flies
				Vec3 next = sim.podAt(), nose = sim.nose();
				pod.setDeltaMovement(next.subtract(at));
				move(pod, next);
				pod.setYRot((float) Math.toDegrees(Math.atan2(-nose.x, nose.z)));
				pod.tilt((float) -Math.toDegrees(Math.asin(Mth.clamp(nose.y, -1.0, 1.0))), sim.lean());
				// (its fire is drawn on it: none with the engine cut, it slides on dark)
				pod.setBurn(sim.boosting() ? PodEntity.BOOSTING : sim.burning() ? PodEntity.BURNING : PodEntity.COASTING);
				trip.fuel = sim.fuel();
				if (pod.filled() != trip.filled || pod.damagedMask() != trip.damaged) {
					// what a fight bent or tore off stays so
					trip.filled = pod.filled();
					trip.damaged = pod.damagedMask();
					trip.extras = pod.extras();
					trip.torn = sim.torn();
				}
				if (result != PodSpace.Result.FLYING) {
					endSpace(player, trip, result);
				}
				if (trip.over) {
					return true;
				}
			}
			case DESCENT -> {
				BlockPos ground = trip.ground;
				if (ground == null) {
					return true;
				}
				double left = at.y - ground.getY();
				double speed = Mth.clamp(left * DESCENT_EASE, DESCENT_SLOW, DESCENT_FAST);
				if (!trip.legs) {
					// no landing legs: only the cabin comes down, under a chute
					speed = Math.min(speed, PodLegs.CHUTE_SPEED);
					PodLegs.chute(level, at);
				}
				if (left <= speed || --trip.ticks <= 0) {
					touchDown(player, trip);
					return true;
				}
				// in over its landing as it comes down, nose first, and level for the last of it
				Vec3 over = new Vec3(ground.getX() + 0.5 - at.x, 0.0, ground.getZ() + 0.5 - at.z);
				move(pod, at.add(over.scale(speed / left)).add(0.0, -speed, 0.0));
				if (trip.legs) {
					pod.tilt((float) (GLIDE_NOSE * Mth.smoothstep((float) Mth.clamp((left - 2.0) / GLIDE_FLARE, 0.0, 1.0))), 0.0F);
				}
				pod.setBurn(PodEntity.BURNING);
				thrust(level, at, left < 10 ? 10 : 4);
				if (trip.fromSpace && DESCENT_MAX_TICKS - trip.ticks < SpaceFlight.REENTRY_TICKS) {
					// down through the world's air from the dark: the hull glows, though the pod keeps the fire out
					glow(player, guest, level, at, trip.ticks);
				}
				if (left < 10) {
					level.sendParticles(ParticleTypes.CLOUD, at.x, ground.getY() + 0.2, at.z, 6, 1.4, 0.1, 1.4, 0.08);
					if (trip.ticks % 4 == 0) {
						Shakes.send(player, 0.35F, at);
					}
				}
				if (trip.ticks % 10 == 0) {
					level.playSound(null, at.x, at.y, at.z, SoundEvents.BLAZE_SHOOT, SoundSource.BLOCKS, 0.6F, 0.5F);
				}
			}
		}
		return false;
	}

	private static void move(PodEntity pod, Vec3 to) {
		pod.setPos(to.x, to.y, to.z);
	}

	/** A tick of coming down through a world's air from the dark: the hull glows, though the pod keeps the fire out. */
	private static void glow(ServerPlayer player, @Nullable ServerPlayer guest, ServerLevel level, Vec3 at, int ticks) {
		if (ticks % 20 == 0) {
			heat(player);
			heat(guest);
		}
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 1.0, at.z, 6, 0.9, 0.9, 0.9, 0.03);
	}

	/** The pod's fire under it. */
	private static void thrust(ServerLevel level, Vec3 at, int flames) {
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y - 0.1, at.z, flames, 0.3, 0.1, 0.3, 0.05);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y - 0.4, at.z, Math.max(1, flames / 2), 0.4, 0.15, 0.4, 0.02);
	}

	/** The lift is over: the landing is found (and its ground made, behind the climb) and the pilot has the pod. */
	private static void beginClimb(ServerPlayer player, Trip trip) {
		target(player, trip);
		int flown = player.getAttachedOrElse(FLIGHTS, 0);
		player.setAttached(FLIGHTS, flown + 1);
		trip.phase = Phase.CLIMB;
		trip.climb = trip.pod == null ? null : new PodClimb.Flight(trip.pod.hull(), trip.pod.getY(), trip.auto, false).rising(-trip.pod.getXRot(), trip.speed);
		player.sendOverlayMessage(Component.translatable(trip.auto ? "message.jaymospowers.pod.climb_auto" : "message.jaymospowers.pod.climb").withStyle(ChatFormatting.GOLD));
	}

	/**
	 * The pod is above the world: it comes out in deep space, with no loading screen, and the crossing begins there, flown by hand
	 * or by the autopilot, to the course if it's another world than this one. A way with no place in deep space at either end (none now: every world the star map flies to hangs
	 * there) goes straight to the descent.
	 */
	private static void beginSpace(ServerPlayer player, Trip trip) {
		PodEntity pod = trip.pod;
		MinecraftServer server = player.level().getServer();
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		trip.from = player.level().dimension();
		int from = Outer.index(player.level(), player.getX());
		boolean out = trip.from == SpaceFlight.DEEP_SPACE, fallen = Landing.on(player.level()), folded = FarwatchHold.inside(player);
		boolean turned = !out && !fallen && !folded && trip.dest == from;
		if (turned) {
			trip.dest = from == ZFighterSpace.HOME_INDEX ? ZFighterSpace.MOON : ZFighterSpace.HOME_INDEX;
		}
		Vec3 target = SpacePlaces.centre(trip.dest);
		if (pod == null || space == null || target == null) {
			beginDescent(player, trip);
			return;
		}
		Vec3 start = out ? pod.position() : fallen ? Landing.out(player.level(), pod.position()) : folded ? Fold.out(target, 0.0) : SpaceFlight.podStart(from, target, pod.getX(), pod.getZ());
		ServerPlayer guest = guest(server, trip);
		if (!out) {
			int named = folded ? SpaceFlight.NONE : from;
			SpaceFlight.seamless(player, named, SpaceFlight.SPACE);
			if (guest != null) {
				SpaceFlight.seamless(guest, named, SpaceFlight.SPACE);
			}
		}
		space.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, net.minecraft.world.level.ChunkPos.containing(BlockPos.containing(start)), 2);
		Vec3 facing = com.jaymospowers.power.zfighter.farshore.FarShore.toward(start, target).subtract(start).normalize();
		float yaw = (float) Math.toDegrees(Math.atan2(-facing.x, facing.z));
		Entity moved = out ? pod : pod.teleport(new TeleportTransition(space, start, Vec3.ZERO, yaw, 0.0F, TeleportTransition.DO_NOTHING));
		if (moved instanceof PodEntity there) {
			trip.pod = there;
			pod = there;
		}
		pod.setDeltaMovement(Vec3.ZERO);
		trip.phase = Phase.SPACE;
		boolean auto = !turned && (trip.climb == null ? trip.auto : trip.climb.auto);
		int grade = PodFuel.effective(pod);
		trip.auto = auto;
		trip.out = true;
		trip.climb = null;
		trip.to = null;
		trip.ground = null;
		trip.sim = new PodSpace(player, pod, from, trip.dest, auto, ZFighterSpace.readCharts(player), trip.towed != null && !pod.hull().hauls, trip.flightScale, start, trip.fuel, trip.thrift,
			index -> refused(player, index, grade));
		space.playSound(null, start.x, start.y, start.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.BLOCKS, 2.0F, 0.5F);
		player.sendOverlayMessage(Component.translatable(auto ? "message.jaymospowers.pod.space_auto" : "message.jaymospowers.pod.space")
			.withStyle(ChatFormatting.GOLD));
	}

	/** Why world {@code index} won't have {@code player}'s pod, fuelled to {@code grade}, or null when it will. */
	public static @Nullable Component refused(ServerPlayer player, int index, int grade) {
		MinecraftServer server = player.level().getServer();
		if (SpacePlaces.falls(index)) {
			// (anyone may set down on a falling world)
			return null;
		}
		if (OuterWorld.is(index)) {
			// (nobody's there to say no, and they ask for no better fuel than what got you out here)
			return Outer.level(server) == null ? Component.translatable("message.jaymospowers.space_unreachable") : null;
		}
		if (index == SpacePlaces.STAR) {
			return Component.translatable("message.jaymospowers.parthenon.hull");
		}
		if (com.jaymospowers.power.zfighter.incursion.LostWorlds.is(server, index)) {
			return Component.translatable("message.jaymospowers.incursion.gone");
		}
		if (index != ZFighterSpace.HOME_INDEX && server.getLevel(ZFighterSpace.DESTS[index].level()) == null) {
			return Component.translatable("message.jaymospowers.space_unreachable");
		}
		if (index == ZFighterSpace.SOLMERE) {
			Component closed = Solmere.closed(server);
			if (closed != null) {
				return closed;
			}
		}
		if ((index == ZFighterSpace.REEF || index == ZFighterSpace.DIMMET) && !ZFighterSpace.charted(ZFighterSpace.readCharts(player), index)) {
			// (its chart is in a beaten hive's heart)
			return Component.translatable("message.jaymospowers.space_unread");
		}
		int need = PodFuel.needed(index);
		// (home always takes its own back, whatever is in the tank)
		return grade >= need || index == ZFighterSpace.HOME_INDEX || player.isCreative() ? null
			: Component.translatable("message.jaymospowers.space_grade", PodFuel.roman(need), PodFuel.roman(grade));
	}

	/**
	 * Into a world's air by hand: out in the top of its sky with no loading screen, nose down and falling, and the pilot flies it down
	 * onto any spot they like. Home's sky is the part of home under where they went in ({@link SpaceFlight#homeSpot}); a far world's,
	 * the one over where they lifted off from it last. In a world with a roof (Cinder) there's no sky: straight down, as the
	 * autopilot goes.
	 */
	private static void beginArrival(ServerPlayer player, Trip trip, Vec3 in, Vec3 way) {
		MinecraftServer server = player.level().getServer();
		boolean home = trip.dest == ZFighterSpace.HOME_INDEX, falling = SpacePlaces.falls(trip.dest);
		Incursion.State state = falling ? Incursion.state(server, SpacePlaces.under(trip.dest)) : Incursion.State.QUIET;
		OuterWorld outer = OuterWorld.of(trip.dest);
		ServerLevel to = home ? server.overworld() : outer != null ? Outer.level(server) : falling ? state.on() ? Landing.level(server, state) : null : server.getLevel(ZFighterSpace.DESTS[trip.dest].level());
		if (to == null || to.dimensionType().hasCeiling()) {
			beginDescent(player, trip);
			return;
		}
		Vec3 start;
		if (falling) {
			start = Landing.arrival(server, state, way);
		} else if (outer != null) {
			start = Outer.arrival(to, outer, in);
		} else if (home) {
			Vec3 spot = SpaceFlight.homeSpot(in);
			start = new Vec3(spot.x, Math.min(SpaceFlight.gateY(server), to.getMaxY()) - SpaceFlight.HOME_BELOW_GATE, spot.z);
		} else if (com.jaymospowers.power.zfighter.others.OtherSun.is(trip.dest)) {
			start = com.jaymospowers.power.zfighter.others.OtherSun.of(trip.dest).arrival(to, in);
		} else {
			target(player, trip);
			BlockPos ground = trip.ground == null ? BlockPos.ZERO : trip.ground;
			boolean wrecks = ZFighterSpace.DESTS[trip.dest].kind() == ZFighterSpace.Kind.WRECKS;
			start = new Vec3(ground.getX() + 0.5, wrecks ? ground.getY() + DESCENT_HEIGHT
				: trip.dest == ZFighterSpace.TWAIN ? com.jaymospowers.power.zfighter.farshore.ShoreWorld.MIDDLE - ARRIVE_BELOW : to.getMaxY() - ARRIVE_BELOW, ground.getZ() + 0.5);
		}
		float yaw = way.horizontalDistanceSqr() < 1.0E-6 ? player.getYRot() : (float) Math.toDegrees(Math.atan2(-way.x, way.z));
		into(player, trip, to, start, yaw, 35.0F);
		trip.from = to.dimension();
		trip.phase = Phase.CLIMB;
		trip.ticks = SpaceFlight.REENTRY_TICKS;
		trip.ambushRolled = true;
		trip.climb = new PodClimb.Flight(trip.pod == null ? ShipHull.POD : trip.pod.hull(), start.y, false, true).falling(yaw);
		to.playSound(null, start.x, start.y, start.z, ShipSounds.LIGHT, SoundSource.BLOCKS, 1.4F, 0.7F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.pod.landing").withStyle(ChatFormatting.GOLD));
	}

	/** The pod, its pilot and its passenger taken into {@code to} at {@code start}, with no loading screen out of deep space. */
	private static void into(ServerPlayer player, Trip trip, ServerLevel to, Vec3 start, float yaw, float pitch) {
		ServerPlayer guest = guest(to.getServer(), trip);
		player.stopRiding();
		if (guest != null) {
			guest.stopRiding();
		}
		if (trip.pod != null) {
			trip.pod.discard();
		}
		// (named as it comes up, out of deep space)
		trip.fromSpace = player.level().dimension() == SpaceFlight.DEEP_SPACE;
		if (player.level() != to) {
			int named = trip.fromSpace ? SpaceFlight.SPACE : SpaceFlight.NONE, arriving = trip.fromSpace ? Outer.index(to, start.x) : SpaceFlight.NONE;
			SpaceFlight.seamless(player, named, arriving);
			if (guest != null) {
				SpaceFlight.seamless(guest, named, arriving);
			}
		}
		player.teleportTo(to, start.x, start.y + 0.5, start.z, Set.of(), yaw, pitch, true);
		if (guest != null) {
			guest.teleportTo(to, start.x, start.y + 0.5, start.z, Set.of(), yaw, pitch, true);
		}
		trip.pod = pod(to, start, yaw, trip);
		player.startRiding(trip.pod, true, true);
		if (guest != null) {
			guest.startRiding(trip.pod, true, true);
		}
	}

	/** Set down by hand: the trip is over where the pod stands, hard if it came down hard, and worse than that if it fell. */
	private static boolean down(ServerPlayer player, Trip trip, PodClimb.Flight climb) {
		ServerLevel level = player.level();
		trip.dest = Landing.on(level) ? SpacePlaces.falling(Landing.at(level, player.position()).target()) : Outer.index(level, player.getX());
		trip.to = level.dimension();
		trip.ground = trip.pod == null ? player.blockPosition() : trip.pod.blockPosition();
		trip.battered |= climb.hard();
		touchDown(player, trip);
		return true;
	}

	/** The glow of coming down through a world's air, on {@code rider}'s view. */
	private static void heat(@Nullable ServerPlayer rider) {
		if (rider != null && ServerPlayNetworking.canSend(rider, SpaceFlight.Heat.TYPE)) {
			ServerPlayNetworking.send(rider, new SpaceFlight.Heat(false));
		}
	}

	/** The crossing is over: landed on, docked at the post, or the pod crashed (or the Maw took it). */
	private static void endSpace(ServerPlayer player, Trip trip, PodSpace.Result result) {
		PodSpace sim = trip.sim;
		trip.sim = null;
		if (sim != null) {
			trip.fuel = sim.fuel();
			if (result != PodSpace.Result.DOCKED && player.level() instanceof ServerLevel space) {
				sim.padDark(space);
			}
		}
		MinecraftServer server = player.level().getServer();
		ServerPlayer guest = guest(server, trip);
		ServerPlayNetworking.send(player, PodSpace.end());
		if (guest != null) {
			ServerPlayNetworking.send(guest, PodSpace.end());
		}
		PodFlight.forget(player);
		switch (result) {
			case DOCKED -> {
				if (sim != null && sim.rams() && player.level() instanceof ServerLevel space) {
					PodEntity left = left(space, trip);
					if (left != null) {
						com.jaymospowers.power.zfighter.parthenon.Inside.breached(server, left, guest == null ? List.of(player) : List.of(player, guest));
					}
					return;
				}
				if (sim != null && sim.folds() && player.level() instanceof ServerLevel space) {
					PodTow.Towed towed = trip.towed;
					trip.towed = null;
					PodEntity left = left(space, trip);
					if (left != null) {
						Fold.dock(server, left, towed, guest == null ? List.of(player) : List.of(player, guest));
					}
					return;
				}
				if (sim != null && sim.boards() != null && player.level() instanceof ServerLevel space) {
					boarded(space, player, guest, trip, sim.boards());
					return;
				}
				if (sim != null && SpacePlaces.docks(sim.entered()) && player.level() instanceof ServerLevel space) {
					// down on a trade stop's pad, out here in the dark
					trip.docked = true;
					trip.to = space.dimension();
					trip.ground = sim.padAt(space);
					sim.padDark(space);
					tell(player, guest, Component.translatable("message.jaymospowers.pod.docked_stop").withStyle(ChatFormatting.AQUA));
					beginDescent(player, trip);
					trip.fromSpace = false;
					return;
				}
				// down on the post's deck, in the high sky of its world
				trip.dest = sim == null ? trip.dest : sim.entered();
				trip.to = null;
				trip.ground = null;
				ServerLevel to = trip.dest == ZFighterSpace.HOME_INDEX ? null : server.getLevel(ZFighterSpace.DESTS[trip.dest].level());
				if (to != null && PodPost.isPostWorld(to)) {
					trip.to = to.dimension();
					trip.ground = PodPost.dock(to);
				}
				tell(player, guest, Component.translatable("message.jaymospowers.pod.docked").withStyle(ChatFormatting.AQUA));
			}
			case CRASHED -> {
				if (sim != null && sim.caught()) {
					// the Maw takes the pod, and throws a return stage out of its wrecks after it
					trip.dest = ZFighterSpace.MAW;
					trip.to = null;
					trip.ground = null;
					player.getInventory().placeItemBackInInventory(new ItemStack(PodReturn.STAGE), net.minecraft.util.Prediction.SERVER_ONLY);
					tell(player, guest, Component.translatable("message.jaymospowers.pod.maw_took").withStyle(ChatFormatting.RED));
				} else {
					// the hull is gone: the pod limps down on the nearest world that will have it, engines dead, and waits for a tow
					int left = sim == null ? ZFighterSpace.indexOf(trip.from) : sim.from();
					trip.dest = sim == null ? left : sim.nearest(left);
					boolean back = trip.dest == left;
					trip.to = null;
					trip.ground = null;
					trip.fuel = 0.0;
					trip.crashed = true;
					tell(player, guest, Component.translatable(back ? "message.jaymospowers.pod.crash_back" : "message.jaymospowers.pod.crash_on").withStyle(ChatFormatting.RED));
				}
			}
			default -> {
				// into a world's air: the autopilot sets it down by itself, a pilot flies it down
				if (sim != null) {
					trip.dest = sim.entered();
					trip.to = null;
					trip.ground = null;
					trip.auto = sim.auto();
					if (!sim.auto()) {
						beginArrival(player, trip, sim.podAt(), sim.nose());
						return;
					}
				}
			}
		}
		beginDescent(player, trip);
	}

	/** The trip's over with its pod hanging where it is, nobody in it and its engines out: that pod, or null if it's gone. */
	private static @Nullable PodEntity left(ServerLevel space, Trip trip) {
		trip.over = true;
		PodEntity pod = trip.pod;
		if (pod == null) {
			return null;
		}
		pod.ejectPassengers();
		pod.setFuel(trip.fuelLeft());
		pod.setDeltaMovement(Vec3.ZERO);
		pod.tilt(0.0F, 0.0F);
		pod.setBurn(PodEntity.PARKED);
		pod.removeTag(TAG);
		pod.setHovering(true);
		if (trip.towed != null) {
			PodTow.land(space, pod.position().add(6.0, 0.0, 0.0), trip.towed);
			trip.towed = null;
		}
		return pod;
	}

	/** Alongside a ship of blocks: in through her side if she's the raiders', or onto her deck, and the pod is left by her (or put away behind one of her hatches). */
	private static void boarded(ServerLevel space, ServerPlayer player, @Nullable ServerPlayer guest, Trip trip, Entity ship) {
		PodEntity pod = left(space, trip);
		if (pod == null) {
			return;
		}
		List<ServerPlayer> who = guest == null ? List.of(player) : List.of(player, guest);
		if (com.jaymospowers.power.zfighter.pod.Wayfarers.comeAboard(space, ship, pod, who)) {
			pod.discard();
		}
	}

	// ---------------------------------------------------------------- (0.20.36) the ambush in the high sky

	/**
	 * Caught in the high sky: the pod is struck and hangs there smoking, the pilot (and passenger) thrown out into the thin air,
	 * flying on ki, and a tyrant's band comes in at them. Beat them and climb back in to fly on; climb in sooner (sneak by the
	 * hatch) and the pod runs for it with them battering it, so it lands hard. Fall in the fight and the pod falls too.
	 */
	private static void beginAmbush(ServerPlayer player, Trip trip) {
		ServerLevel level = player.level();
		MinecraftServer server = level.getServer();
		PodEntity pod = trip.pod;
		if (pod == null) {
			beginDescent(player, trip);
			return;
		}
		Vec3 at = new Vec3(pod.getX(), ZFighterHighSky.ambushY(server), pod.getZ());
		ServerPlayer guest = guest(server, trip);
		player.stopRiding();
		if (guest != null) {
			guest.stopRiding();
		}
		move(pod, at);
		pod.setDeltaMovement(Vec3.ZERO);
		trip.phase = Phase.AMBUSH;
		trip.ticks = AMBUSH_TICKS;
		trip.cleared = false;
		float yaw = player.getYRot();
		player.teleportTo(level, at.x + 2.5, at.y + 1.0, at.z, Set.of(), yaw, 0.0F, true);
		ZFighterHighSky.thrown(player);
		if (guest != null) {
			guest.teleportTo(level, at.x - 2.5, at.y + 1.0, at.z, Set.of(), yaw, 0.0F, true);
			ZFighterHighSky.thrown(guest);
		}
		level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 1.5, at.z, 3, 0.8, 0.8, 0.8, 0.0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 2.0F, 0.8F);
		Shakes.send(player, 1.0F, at);
		trip.raiders.clear();
		trip.raiders.addAll(ZFighterHighSky.raid(level, at, player, guest));
		tell(player, guest, Component.translatable("message.jaymospowers.high_sky.ambush").withStyle(ChatFormatting.RED));
	}

	/** One tick of an ambush; true when the trip is over (the pod lost). */
	private static boolean ambush(ServerPlayer player, Trip trip) {
		ServerLevel level = player.level();
		MinecraftServer server = level.getServer();
		PodEntity pod = trip.pod;
		if (pod == null || pod.isRemoved() || !player.isAlive() || pod.level() != level) {
			lost(server, trip);
			return true;
		}
		pod.setDeltaMovement(Vec3.ZERO);
		Vec3 at = pod.position();
		if (trip.ticks % 5 == 0) {
			level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 1.5, at.z, 2, 0.4, 0.4, 0.4, 0.02);
		}
		ServerPlayer guest = guest(server, trip);
		if (!trip.cleared) {
			ZFighterHighSky.forgetDead(level, trip.raiders);
			if (trip.raiders.isEmpty()) {
				trip.cleared = true;
				tell(player, guest, Component.translatable("message.jaymospowers.high_sky.clear").withStyle(ChatFormatting.GOLD));
			} else if (--trip.ticks <= 0) {
				ZFighterHighSky.flee(level, trip.raiders);
				trip.raiders.clear();
				trip.cleared = true;
				tell(player, guest, Component.translatable("message.jaymospowers.high_sky.broke_off").withStyle(ChatFormatting.GOLD));
			}
		}
		boolean near = player.distanceToSqr(at.add(0.0, 1.5, 0.0)) < BOARD_RANGE * BOARD_RANGE;
		if (!near || !trip.cleared && !player.isShiftKeyDown()) {
			return false;
		}
		// back in the pod, and on
		if (!trip.cleared) {
			// running with the band still at it: they batter the pod as it goes, and it comes down hard
			trip.battered = true;
			ZFighterHighSky.flee(level, trip.raiders);
			trip.raiders.clear();
			trip.cleared = true;
			level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 1.5, at.z, 2, 0.6, 0.6, 0.6, 0.0);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.5F, 1.1F);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.high_sky.ran").withStyle(ChatFormatting.RED));
		}
		ZFighterPower.endFlight(player, ZFighterPower.live(player));
		player.startRiding(pod, true, true);
		if (guest != null) {
			if (guest.level() == level && guest.distanceToSqr(pod) < 64.0 * 64.0) {
				ZFighterPower.endFlight(guest, ZFighterPower.live(guest));
				guest.startRiding(pod, true, true);
			} else {
				forget(trip);
			}
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0F, 0.7F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.BLOCKS, 2.0F, 0.6F);
		trip.phase = Phase.CLIMB;
		trip.climb = new PodClimb.Flight(pod.hull(), pod.getY(), trip.auto, false);
		return false;
	}

	/** The pilot fell (or left) in an ambush: the band breaks off, and the pod drops out of the sky onto the ground below it, shaken. */
	private static @Nullable PodEntity lost(MinecraftServer server, Trip trip) {
		forget(trip);
		PodEntity pod = trip.pod;
		ServerLevel level = pod != null && pod.level() instanceof ServerLevel l ? l : server.overworld();
		ZFighterHighSky.flee(level, trip.raiders);
		trip.raiders.clear();
		double x = pod != null ? pod.getX() : trip.origin.getX() + 0.5, z = pod != null ? pod.getZ() : trip.origin.getZ() + 0.5;
		if (pod != null && !pod.isRemoved()) {
			level.sendParticles(ParticleTypes.LARGE_SMOKE, pod.getX(), pod.getY() + 1.0, pod.getZ(), 30, 0.6, 0.8, 0.6, 0.04);
			pod.discard();
		}
		trip.pod = null;
		int bx = Mth.floor(x), bz = Mth.floor(z);
		level.getChunk(bx >> 4, bz >> 4);
		BlockPos ground = new BlockPos(bx, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz), bz);
		PodEntity stood = stand(level, ground, trip, trip.fuelLeft());
		level.sendParticles(ParticleTypes.EXPLOSION, stood.getX(), stood.getY() + 1.0, stood.getZ(), 3, 0.8, 0.5, 0.8, 0.0);
		level.playSound(null, stood.getX(), stood.getY(), stood.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 2.0F, 0.7F);
		if (!PodGrades.softLanding(stood.grade())) {
			shake(level, stood);
		}
		return stood;
	}

	/** Says {@code message} to the pilot and the passenger. */
	private static void tell(ServerPlayer player, @Nullable ServerPlayer guest, Component message) {
		player.sendSystemMessage(message);
		if (guest != null) {
			guest.sendSystemMessage(message);
		}
	}

	/** Where the trip comes down: the world, and open ground on it. */
	private static void target(ServerPlayer player, Trip trip) {
		if (trip.to != null && trip.ground != null) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		if (trip.dest == ZFighterSpace.HOME_INDEX) {
			ZFighterSpace.Home home = player.getAttached(ZFighterSpace.HOME);
			ServerLevel to = null;
			if (home != null) {
				Identifier id = Identifier.tryParse(home.dimension());
				to = id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
			}
			if (to != null) {
				trip.to = to.dimension();
				// a landing beacon: the pod comes down beside it
				to.getChunk(home.pos().getX() >> 4, home.pos().getZ() >> 4);
				BlockPos spot = to.getBlockState(home.pos()).is(PodBeacons.BLOCK) ? home.pos().east(PodBeacons.BESIDE) : home.pos();
				trip.ground = groundAt(to, spot);
			} else {
				ServerLevel overworld = server.overworld();
				trip.to = overworld.dimension();
				trip.ground = groundAt(overworld, overworld.getRespawnData().pos());
			}
			// (0.18.55) a landing yard within reach of the home ground: down on a free pad
			ServerLevel homeLevel = trip.to == null ? null : server.getLevel(trip.to);
			BlockPos pad = homeLevel == null || trip.ground == null ? null : ZFighterYard.freePad(homeLevel, trip.ground);
			if (pad != null) {
				trip.ground = pad;
			}
			return;
		}
		if (SpacePlaces.falls(trip.dest)) {
			Incursion.State state = Incursion.state(server, SpacePlaces.under(trip.dest));
			ServerLevel to = state.on() ? Landing.level(server, state) : null;
			if (to != null) {
				trip.to = to.dimension();
				trip.ground = Landing.ground(server, to, state);
			}
			// (gone in the meantime: beginDescent takes it home)
			return;
		}
		OuterWorld outer = OuterWorld.of(trip.dest);
		if (outer != null) {
			ServerLevel to = Outer.level(server);
			if (to != null) {
				trip.to = to.dimension();
				trip.ground = Outer.ground(to, outer, player);
			}
			return;
		}
		if (SpacePlaces.only(trip.dest)) {
			// (out in deep space: nowhere to come down)
			return;
		}
		ZFighterSpace.Dest dest = ZFighterSpace.DESTS[trip.dest];
		ServerLevel to = server.getLevel(dest.level());
		if (to == null) {
			to = server.overworld();
		}
		trip.to = to.dimension();
		trip.ground = ground(to, dest, player);
	}

	/** {@code pos} if you can stand there, otherwise the open ground at its column. */
	private static BlockPos groundAt(ServerLevel level, BlockPos pos) {
		level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
		if (standable(level, pos)) {
			return pos;
		}
		return new BlockPos(pos.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()), pos.getZ());
	}

	private static boolean standable(ServerLevel level, BlockPos feet) {
		return level.getBlockState(feet).getCollisionShape(level, feet).isEmpty() && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()
			&& !level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty() && level.getBlockState(feet).getFluidState().isEmpty();
	}

	/** Open ground anywhere on a far world: a random flat dry spot (a cave floor on Cinder, a wreck's deck in the Maw). */
	public static BlockPos ground(ServerLevel level, ZFighterSpace.Dest dest, ServerPlayer player) {
		RandomSource random = level.getRandom();
		// where the pilot last lifted off from this world, unless they asked for somewhere new
		BlockPos marked = PodMarks.landing(level, dest, player);
		if (marked != null) {
			return marked;
		}
		if (dest.kind() == ZFighterSpace.Kind.WRECKS) {
			MawWorld.build(level);
			List<BlockPos> decks = MawWorld.decks();
			return decks.get(random.nextInt(decks.size()));
		}
		if (dest.level() == Solmere.LEVEL) {
			return Solmere.landing(level);
		}
		com.jaymospowers.power.zfighter.farshore.ShoreWorld shore = com.jaymospowers.power.zfighter.farshore.ShoreWorld.of(level);
		if (shore != null) {
			return shore.landing(level);
		}
		com.jaymospowers.power.zfighter.others.OtherSun other = com.jaymospowers.power.zfighter.others.OtherSun.of(level);
		BlockPos there = other == null ? null : other.landing(level);
		if (there != null) {
			return there;
		}
		if (com.jaymospowers.power.web.ReefWorld.is(level)) {
			return com.jaymospowers.power.web.reef.ReefLand.landing(level);
		}
		if (com.jaymospowers.power.zfighter.dimmet.Dimmet.is(level)) {
			return com.jaymospowers.power.zfighter.dimmet.DimmetLand.landing(level);
		}
		int[] made = {ZFighterSpace.NEW_CHUNKS};
		for (int i = 0; i < LAND_TRIES; i++) {
			int x = random.nextInt(LAND_RANGE * 2 + 1) - LAND_RANGE;
			int z = random.nextInt(LAND_RANGE * 2 + 1) - LAND_RANGE;
			if (!ZFighterSpace.reach(level, x, z, made)) {
				continue;
			}
			BlockPos spot = dest.kind() == ZFighterSpace.Kind.FORGE ? ZFighterSpace.forgeFloor(level, x, z) : ZFighterSpace.surface(level, x, z);
			if (spot != null) {
				return spot;
			}
		}
		// nowhere flat turned up: the old way down, the world's pad (not given a pod of its own: yours is landing on it)
		return ZFighterSpace.pad(level, dest, false);
	}

	/** The flight is over: the pod drops out of the sky over the landing, with you in it. */
	private static void beginDescent(ServerPlayer player, Trip trip) {
		MinecraftServer server = player.level().getServer();
		target(player, trip);
		ServerLevel to = trip.to == null ? null : server.getLevel(trip.to);
		BlockPos ground = trip.ground;
		if (to == null || ground == null) {
			to = server.overworld();
			ground = groundAt(to, to.getRespawnData().pos());
			trip.to = to.dimension();
			trip.ground = ground;
		}
		double top = Math.min(ground.getY() + DESCENT_HEIGHT, to.getMaxY() + CRUISE_OVER_TOP);
		Vec3 start = new Vec3(ground.getX() + 0.5, top, ground.getZ() + 0.5);
		if (trip.legs) {
			double back = Math.toRadians(player.getYRot());
			start = start.add(Math.sin(back) * GLIDES_IN, 0.0, -Math.cos(back) * GLIDES_IN);
		}
		into(player, trip, to, start, player.getYRot(), 0.0F);
		trip.phase = Phase.DESCENT;
		trip.ticks = DESCENT_MAX_TICKS;
		to.playSound(null, start.x, start.y, start.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.BLOCKS, 2.0F, 0.6F);
	}

	/** On the ground: the pod stands (holding the fuel left), a pod that isn't whole lands hard, and you climb out beside it. */
	private static void touchDown(ServerPlayer player, Trip trip) {
		ServerLevel level = player.level();
		BlockPos ground = trip.ground == null ? player.blockPosition() : trip.ground;
		ServerPlayer guest = guest(level.getServer(), trip);
		player.stopRiding();
		if (guest != null) {
			guest.stopRiding();
		}
		if (trip.pod != null) {
			trip.pod.discard();
			trip.pod = null;
		}
		PodEntity pod = stand(level, ground, trip, trip.fuelLeft());
		BlockPos at = pod.blockPosition();
		BlockPos feet = beside(level, at);
		player.teleportTo(level, feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
		player.resetFallDistance();
		if (guest != null) {
			BlockPos next = standable(level, feet.east()) ? feet.east() : feet;
			guest.teleportTo(level, next.getX() + 0.5, next.getY(), next.getZ() + 0.5, Set.of(), guest.getYRot(), guest.getXRot(), true);
			guest.resetFallDistance();
		}
		level.sendParticles(ParticleTypes.CLOUD, at.getX() + 0.5, at.getY() + 0.1, at.getZ() + 0.5, 40, 1.6, 0.1, 1.6, 0.1);
		MagicFx.spectacle("E2", level, pod.position(), "magicalxspiral/meteo1", 0.32F, 28); // E2
		level.playSound(null, at, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.6F, 0.6F);
		level.playSound(null, at, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.0F, 0.7F);
		Shakes.send(player, 0.6F, Vec3.atCenterOf(at));
		boolean apart = trip.escape && !trip.docked;
		if (apart) {
			// (it was only ever built to come down once)
			Block.popResource(level, at.above(), new ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 4));
			level.sendParticles(ParticleTypes.LARGE_SMOKE, at.getX() + 0.5, at.getY() + 0.8, at.getZ() + 0.5, 24, 0.7, 0.6, 0.7, 0.02);
			pod.discard();
		}
		// no landing legs: the fins, bell, tank and mast are torn off and the tank is empty, instead of a hard landing
		boolean torn = apart || PodLegs.tearOff(level, pod, player);
		if (!torn && (trip.shaky || trip.battered || trip.crashed)) {
			hardLanding(level, player, guest, pod);
		}
		if (trip.crashed && !apart) {
			// engines dead, the tank empty: it stays here till it is mended, or a friend with a tow line takes it home
			PodTow.mark(pod, player.getUUID());
			for (int bit = 1; bit != 0 && bit <= PodPart.ALL_SLOTS; bit <<= 1) {
				if ((trip.torn & bit) != 0) {
					// what was shot off it comes down after it
					PodParts.fallen(level, pod, PodPart.ofBit(bit));
				}
			}
		}
		if (trip.towed != null) {
			PodTow.land(level, roomFor(level, ground.east(6)), trip.towed);
			trip.towed = null;
		}
		PodScanner.wind(player, pod);
		if (!trip.out || trip.docked || SpacePlaces.falls(trip.dest)) {
			// up and down again: nowhere has been reached (nor any world of ours, at a trade stop or on one that's falling)
			forget(trip);
			return;
		}
		OuterWorld outer = OuterWorld.of(trip.dest);
		if (outer != null) {
			ZFighterKingdoms.flown(player, guest, level, at);
			Outer.arrived(player, outer);
			if (guest != null) {
				Outer.arrived(guest, outer);
			}
			return;
		}
		ZFighterSpace.Dest dest = trip.dest == ZFighterSpace.HOME_INDEX ? null : ZFighterSpace.DESTS[trip.dest];
		if (trip.dest == ZFighterSpace.HOME_INDEX) {
			// (0.18.52) a pod flown out and landed home again: the deed that opens Dread
			ZFighterKingdoms.deed(player, "pod_flight");
		}
		// (0.18.55) a Pilot is paid for a trip with a passenger or a parcel aboard (Kingdoms' Careers)
		ZFighterKingdoms.flown(player, guest, level, at);
		ZFighterSpace.arrived(player, dest);
		if (guest != null) {
			ZFighterSpace.arrived(guest, dest);
		}
	}

	/** (0.18.47) A pod that isn't whole comes down hard: a blast, the pilot hurt, and a part or two shaken off (never the keel). */
	private static void hardLanding(ServerLevel level, ServerPlayer player, @Nullable ServerPlayer guest, PodEntity pod) {
		level.playSound(null, pod.getX(), pod.getY() + 1.0, pod.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.0F, 1.0F);
		level.sendParticles(ParticleTypes.EXPLOSION, pod.getX(), pod.getY() + 1.0, pod.getZ(), 2, 0.6, 0.4, 0.6, 0.0);
		Shakes.send(player, 1.0F, pod.position());
		hurting = true;
		try {
			player.hurtServer(level, level.damageSources().fall(), HARD_LANDING_DAMAGE);
			if (guest != null) {
				guest.hurtServer(level, level.damageSources().fall(), HARD_LANDING_DAMAGE);
			}
		} finally {
			hurting = false;
		}
		if (PodGrades.softLanding(pod.grade())) {
			// (0.18.51) a pod mended to the top grade takes the blow in its hull: nothing shakes loose
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.pod.hard_landing_soft").withStyle(ChatFormatting.GOLD));
			return;
		}
		shake(level, pod);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.pod.hard_landing").withStyle(ChatFormatting.RED));
	}

	/** {@link #SHAKEN_MIN} to {@link #SHAKEN_MAX} of the pod's parts shaken off (never the keel), dropped beside it. */
	private static void shake(ServerLevel level, PodEntity pod) {
		List<Integer> loose = new ArrayList<>();
		for (int bit = 1; bit != 0 && bit <= PodPart.ALL_SLOTS; bit <<= 1) {
			if ((pod.filled() & bit) != 0 && (PodPart.KEEL.bits() & bit) == 0) {
				loose.add(bit);
			}
		}
		RandomSource random = level.getRandom();
		int shaken = SHAKEN_MIN + random.nextInt(SHAKEN_MAX - SHAKEN_MIN + 1);
		for (int i = 0; i < shaken && !loose.isEmpty(); i++) {
			boolean[] was = new boolean[1];
			int bit = loose.remove(random.nextInt(loose.size()));
			int forged = pod.forgedAt(bit);
			PodPart part = pod.detach(bit, was);
			if (part != null) {
				ItemStack stack = PodParts.stackOf(part, was[0], 0, forged, com.jaymospowers.power.zfighter.pod.PodModules.FEWEST_SOCKETS);
				Block.popResource(level, pod.blockPosition().above(), stack);
			}
		}
	}

	/** Stands a pod with the trip's parts and {@code fuel} at {@code ground} (or the nearest room for it); the pod. */
	private static PodEntity stand(ServerLevel level, BlockPos ground, Trip trip, int fuel) {
		Vec3 at = room(level, ground, trip.extras == null ? ShipHull.POD.width : trip.extras.hull().width);
		PodEntity pod = PodEntity.spawn(level, at, false, fuel);
		pod.setFuelGrade(trip.fuelGrade);
		pod.setParts(trip.filled, trip.escape ? trip.filled : trip.damaged);
		pod.setFinished(trip.finished && !trip.escape);
		pod.setGrade(trip.grade);
		pod.setLens(trip.lens);
		if (trip.extras != null) {
			pod.applyExtras(trip.extras);
		}
		pod.setFuel(fuel);
		return pod;
	}

	/** Where a pod's feet may rest at {@code ground} (or the nearest spot with room round it). */
	public static Vec3 roomFor(ServerLevel level, BlockPos near) {
		return room(level, near.offset(3, 0, 0), ShipHull.DART.width);
	}

	private static Vec3 room(ServerLevel level, BlockPos ground, double width) {
		for (int r = 0; r <= 3; r++) {
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					for (int dy = 2; dy >= -2; dy--) {
						BlockPos spot = ground.offset(dx, dy, dz);
						Vec3 feet = Vec3.atBottomCenterOf(spot);
						if (level.getBlockState(spot).getFluidState().isEmpty()
							&& level.getBlockState(spot.below()).isFaceSturdy(level, spot.below(), net.minecraft.core.Direction.UP)
							&& level.noCollision(new AABB(feet.x - width / 2.0, feet.y, feet.z - width / 2.0, feet.x + width / 2.0, feet.y + POD_HEIGHT,
								feet.z + width / 2.0))) {
							return feet;
						}
					}
				}
			}
		}
		return Vec3.atBottomCenterOf(ground);
	}

	/** A spot to stand beside the pod at {@code pod}. */
	private static BlockPos beside(ServerLevel level, BlockPos pod) {
		int[][] sides = {{0, 3}, {3, 0}, {-3, 0}, {0, -3}, {2, 2}, {-2, -2}, {2, -2}, {-2, 2}};
		for (int[] side : sides) {
			for (int dy = 1; dy >= -1; dy--) {
				BlockPos feet = pod.offset(side[0], dy, side[1]);
				if (standable(level, feet)) {
					return feet;
				}
			}
		}
		return pod.above(4);
	}

	// ---------------------------------------------------------------- the skip, and leaving mid-trip

	/** Left the game mid-trip: before the lift the pod stands again where it was; after it, it is set down where it was going. */
	private static void leave(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		UUID pilot = GUESTS.remove(player.getUUID());
		if (pilot != null) {
			// (0.18.51) a passenger leaves: they wake where the trip began
			Trip aboard = TRIPS.get(pilot);
			player.stopRiding();
			if (aboard != null) {
				aboard.guest = null;
				ServerLevel home = server.getLevel(aboard.launched);
				if (home != null) {
					player.setAttached(PENDING, new Pending(home.dimension().identifier().toString(), beside(home, aboard.origin)));
				}
			}
			return;
		}
		Trip trip = TRIPS.remove(player.getUUID());
		if (trip == null) {
			return;
		}
		ServerPlayer guest = guest(server, trip);
		forget(trip);
		player.stopRiding();
		if (guest != null) {
			guest.stopRiding();
		}
		if (trip.pod != null) {
			trip.pod.discard();
		}
		if (trip.phase == Phase.AMBUSH) {
			// (0.20.36) gone in the middle of the fight: the pod is lost below, and you wake beside it
			PodEntity fell = lost(server, trip);
			if (fell != null && fell.level() instanceof ServerLevel down) {
				player.setAttached(PENDING, new Pending(down.dimension().identifier().toString(), beside(down, fell.blockPosition())));
			}
			return;
		}
		ServerLevel level;
		BlockPos at;
		int fuel;
		if (trip.phase == Phase.COUNTDOWN || trip.phase == Phase.LIFT) {
			level = server.getLevel(trip.launched);
			at = trip.origin;
			fuel = trip.fuelBefore;
		} else if (trip.phase == Phase.CLIMB && trip.pod != null && trip.pod.level() instanceof ServerLevel sky) {
			// in a world's sky: down on the ground under it
			level = sky;
			at = groundAt(sky, new BlockPos(trip.pod.getBlockX(), sky.getMaxY(), trip.pod.getBlockZ()));
			fuel = trip.fuelLeft();
		} else {
			if (SpacePlaces.only(trip.dest)) {
				// (bound for somewhere out in the dark: set down at home instead)
				trip.dest = ZFighterSpace.HOME_INDEX;
				trip.to = null;
				trip.ground = null;
			}
			target(player, trip);
			level = trip.to == null ? null : server.getLevel(trip.to);
			at = trip.ground;
			fuel = trip.fuelLeft();
		}
		if (level == null || at == null) {
			return;
		}
		PodEntity stood = stand(level, at, trip, fuel);
		if (trip.towed != null) {
			PodTow.land(level, roomFor(level, at.east(6)), trip.towed);
		}
		BlockPos wakes = beside(level, stood.blockPosition());
		player.setAttached(PENDING, new Pending(level.dimension().identifier().toString(), wakes));
		if (guest != null) {
			guest.teleportTo(level, wakes.getX() + 1.5, wakes.getY(), wakes.getZ() + 0.5, Set.of(), guest.getYRot(), guest.getXRot(), true);
			guest.resetFallDistance();
		}
	}

	/** Back in the game after leaving mid-trip: beside the pod. */
	private static void wake(ServerPlayer player) {
		Pending pending = player.getAttached(PENDING);
		if (pending == null) {
			return;
		}
		player.removeAttached(PENDING);
		Identifier id = Identifier.tryParse(pending.dimension());
		ServerLevel level = id == null ? null : player.level().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, id));
		if (level == null) {
			return;
		}
		BlockPos at = pending.pos();
		player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
		player.resetFallDistance();
	}
}
