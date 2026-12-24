package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Crew;
import com.jaymoskingdoms.sailing.Ship;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Andy's picks a4, a5, a13 and a14 (Immersive Aircraft, 2026-12-23): folk fly Conczin's aircraft, not only players.
 * <ul>
 * <li><b>Steam town patrols</b> (a14): a steam town with a player about keeps one of its aeronauts up in a gyrodyne,
 * circling the town. Sky pirates in reach, or anyone who shoots at him, he goes for.</li>
 * <li><b>Cargo runs</b> (a4): with two steam towns or more, now and then a cargo airship comes in from another town,
 * hangs over the town's bell a while as her cargo is seen to, then sets off for the next town. Her hold carries a
 * chest's worth of the steam towns' goods, which fall where she comes down if she's shot down.</li>
 * <li><b>Wings</b> (a5, a14): a realm's air patrol ({@link AirPatrols}) and a sky cove's airship ({@link SkyPirates})
 * under way with a player about take on a wing: a gyrodyne, or a warship one time in three. It keeps station off her
 * quarter and goes for what she's fighting (or what's in its own reach: for the pirates any player, the realm's
 * flyers and its patrol; for the realm the pirates and theirs). With her gone it makes for home.</li>
 * <li><b>Raiders</b> (Immersive Pillagers' pick p5): now and then an illager hit squad ({@link SquadMounts}) comes
 * with a gyrodyne or two overhead, a pillager at the controls and one behind him; one in three carries a rotary cannon
 * on its turret, the rest a heavy crossbow on the nose. They make runs at the player the squad came for (and at
 * whoever shoots at them); a town's flyers go for them as they would pirates. Without that player they circle where
 * the squad mustered.</li>
 * <li><b>Heraldry</b> (a13): a realm's or town's craft fly its banner and its colour on bag and hull; a pirate's are
 * black with a skull banner. A player's own craft fly whatever banner they hang, as Conczin made them.</li>
 * </ul>
 * <b>Kill the pilot and it goes down</b>: with nobody of ours at the controls (dead, downed, thrown out) its engine is
 * cut and it sinks or falls. A player who climbs into the empty pilot's seat has a craft of their own.
 * <p>
 * They are flown through {@code mixin/aircraft/AircraftPilotMixin}: his pilot code zeroes the controls of any pilot
 * who isn't a player on this machine every tick, and right after that this sets them ({@link #steer}); a pilot of
 * ours takes the pilot's seat (his put every mob in the passenger seats). Each craft's flight is on it
 * ({@link #FLIGHT}) and outlives a reload; one put out a second time (its chunk loaded again after another took its
 * place) is put away. They come and go out of every player's sight: none is put out with a player near where it
 * rises, and one with no player near is put away ({@link #STOW}).
 * <p>
 * <b>Cost</b>: per flight a few sums a tick; a look round its reach (one box search) every second; ground checked
 * ahead every half second, only in loaded chunks. The upkeep runs every ten seconds over the steam towns and the two
 * kinds of mother ship. Maps: {@link #LIVE} (one entry a flight key, dropped as the craft unloads), {@link #STEERS}
 * (one a loaded flight, dropped on unload) and {@link #NOT_BEFORE} (pruned as each runs out).
 */
public final class AircraftFlights {
	// ---- tuning ----
	/** Upkeep every this many ticks; a place is kept up while a player is this near it. */
	static final int UPKEEP_EVERY = 200;
	static final double PLAYER_NEAR = 160.0;
	/** None is put out with a player this near where it rises; one with no player this near is put away. */
	static final double LAUNCH_HIDE = 56.0, STOW = 176.0;
	/** A town's patrol circles its bell this wide, this high; it is put out at this chance a look. */
	static final double ROUND = 40.0, ROUND_UP = 28.0;
	static final float PATROL_CHANCE = 0.5F;
	/** A cargo airship comes in from this far out, this high; at this chance a look, at most one every so often. */
	static final double CARGO_FROM = 112.0, CARGO_UP = 36.0, HANG_UP = 12.0, OVER = 5.0;
	static final float CARGO_CHANCE = 0.2F;
	static final long CARGO_GAP = 6000L, HANG_TICKS = 600L;
	/** A wing joins from this far behind her; another after one is lost waits this long; a warship one time in this many. */
	static final double WING_FROM = 28.0;
	static final long REWING = 6000L, RELAUNCH = 1200L;
	static final int WARSHIP_ONE_IN = 3;
	/** A wing keeps station this far astern and abeam of her, this high over her keel. */
	static final double STATION_BACK = 14.0, STATION_SIDE = 10.0, STATION_UP = 5.0;
	/** Its lookout's reach; it gives up a foe this far off; it chases at most this far from what it guards. */
	static final double SPOT = 64.0, LOSE = 96.0, LEASH = 160.0;
	/** A gyrodyne's run: it comes at a foe this high over it, breaks off this near, and turns to come again from this far. */
	static final double RUN_UP = 3.0, BREAK = 10.0, AGAIN = 30.0;
	/** A warship circles a foe this wide, this high over it. */
	static final double CIRCLE = 16.0, CIRCLE_UP = 8.0;
	/** It shoots from this near; its forward crossbow only with the foe this many degrees off its nose; this often (ticks). */
	static final double SHOT_REACH = 40.0;
	static final float NOSE = 20.0F;
	static final long SHOT_GAP = 20L, SIDE_GAP = 30L;
	/** An arrow's speed (blocks a tick) for leading a moving foe. */
	static final double ARROW_SPEED = 3.0;
	/** It keeps this far over the ground ahead; in a fight, this. */
	static final double CLEAR = 12.0, CLEAR_FIGHT = 5.0;
	/** Its speed: at most this (blocks a tick), slowing within this of where it's going. */
	static final double CRUISE = 0.8, EASE = 20.0;
	/** One who hurt the pilot this lately is a foe. */
	static final int GRUDGE = 400;

	/** What a flight is. */
	static final String PATROL = "patrol", CARGO = "cargo", WING = "wing", RAID = "raid";
	/** A raid flight's side (it is no ship's crew). */
	static final String RAIDERS = "RAIDER";
	/** How high over the squad a raider's gyrodyne starts; how often it carries a rotary cannon; the cannon's shots apart. */
	static final double RAID_UP = 24.0;
	static final float CANNON_CHANCE = 1.0F / 3.0F;
	static final long CANNON_GAP = 10L;
	/** A cargo airship's legs: coming in, hanging over the bell, going on. */
	static final int IN = 0, HANG = 1, ON = 2;

	/**
	 * A craft's flight: its key (one flight of each key at a time), what it is, its side, its faction, the place it
	 * guards or is bound for, where it goes on to, its leg and since when, the ship it flies wing to (for a raid, the
	 * player it has come for).
	 */
	record Flight(String key, String kind, String side, int faction, Vec3 home, Vec3 dest, int leg, long since,
			Optional<UUID> mother) {
		static final Codec<Flight> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("key").forGetter(Flight::key),
				Codec.STRING.fieldOf("kind").forGetter(Flight::kind),
				Codec.STRING.fieldOf("side").forGetter(Flight::side),
				Codec.INT.fieldOf("faction").forGetter(Flight::faction),
				Vec3.CODEC.fieldOf("home").forGetter(Flight::home),
				Vec3.CODEC.fieldOf("dest").forGetter(Flight::dest),
				Codec.INT.optionalFieldOf("leg", 0).forGetter(Flight::leg),
				Codec.LONG.optionalFieldOf("since", 0L).forGetter(Flight::since),
				UUIDUtil.CODEC.optionalFieldOf("mother").forGetter(Flight::mother))
			.apply(i, Flight::new));

		boolean pirate() {
			return Crew.Side.PIRATE.name().equals(this.side);
		}

		Flight onLeg(int leg, long since) {
			return new Flight(this.key, this.kind, this.side, this.faction, this.home, this.dest, leg, since, this.mother);
		}
	}

	/** A craft's flight. */
	public static final AttachmentType<Flight> FLIGHT = AttachmentRegistry.create(JaymosKingdoms.id("aircraft_flight"),
		builder -> builder.persistent(Flight.CODEC));
	/** A pilot of ours (its flight's key): it takes the pilot's seat. */
	public static final AttachmentType<String> PILOT = AttachmentRegistry.create(JaymosKingdoms.id("aircraft_pilot"),
		builder -> builder.persistent(Codec.STRING));

	/** What the pilot is about, not saved: its foe, its run, where it's making for, its ground, its next shots. */
	private static final class Steer {
		@Nullable Entity foe;
		boolean breaking;
		long breakSince;
		Vec3 aim = Vec3.ZERO;
		double aimY;
		double floor = Double.NEGATIVE_INFINITY;
		boolean fighting;
		long nextShot, nextSide;
		boolean engineCut;
	}

	/** Flight key → its craft, while loaded. */
	private static final Map<String, UUID> LIVE = new HashMap<>();
	/** Craft → its pilot's steer, while loaded. */
	private static final Map<UUID, Steer> STEERS = new HashMap<>();
	/** Flight key → the tick before which it isn't put out again. */
	private static final Map<String, Long> NOT_BEFORE = new HashMap<>();

	private AircraftFlights() {
	}

	static void register() {
		if (!AircraftCompat.LOADED) {
			return;
		}
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			Flight f = entity.getAttached(FLIGHT);
			if (f == null) {
				return;
			}
			UUID other = LIVE.get(f.key());
			if (other != null && !other.equals(entity.getUUID()) && level.getEntity(other) != null) {
				// (put out again while this one lay unloaded: this one is put away)
				stowNextTick(entity);
				return;
			}
			LIVE.put(f.key(), entity.getUUID());
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			Flight f = entity.getAttached(FLIGHT);
			if (f == null) {
				return;
			}
			STEERS.remove(entity.getUUID());
			if (entity.getUUID().equals(LIVE.get(f.key()))) {
				LIVE.remove(f.key());
				if (entity.getRemovalReason() != null && entity.getRemovalReason().shouldDestroy()) {
					// shot down or broken up (a craft put away was taken off the books first): another only after a while
					NOT_BEFORE.put(f.key(), level.getGameTime() + (WING.equals(f.kind()) ? REWING : CARGO_GAP));
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!PENDING_STOW.isEmpty()) {
				for (Entity e : List.copyOf(PENDING_STOW)) {
					stow(e);
				}
				PENDING_STOW.clear();
			}
			ServerLevel level = Factions.level(server);
			if (level.getGameTime() % UPKEEP_EVERY == 17) {
				upkeep(level);
			}
		});
	}

	private static final List<Entity> PENDING_STOW = new ArrayList<>();

	private static void stowNextTick(Entity craft) {
		PENDING_STOW.add(craft);
	}

	/** Puts {@code craft} away with everyone of ours aboard (a player aboard is set down). */
	static void stow(Entity craft) {
		Flight f = craft.getAttached(FLIGHT);
		if (f != null && craft.getUUID().equals(LIVE.get(f.key()))) {
			LIVE.remove(f.key());
		}
		for (Entity e : List.copyOf(craft.getPassengers())) {
			if (e.hasAttached(PILOT)) {
				e.discard();
			} else {
				e.stopRiding();
			}
		}
		STEERS.remove(craft.getUUID());
		craft.discard();
	}

	/** Whether {@code passenger} is a pilot of ours (it takes the pilot's seat). */
	public static boolean pilot(Entity passenger) {
		return passenger.hasAttached(PILOT);
	}

	// ---- upkeep ----------------------------------------------------------------------------------------------------

	private static void upkeep(ServerLevel level) {
		MinecraftServer server = level.getServer();
		long now = level.getGameTime();
		NOT_BEFORE.values().removeIf(t -> t < now);
		// out of every player's sight: put away
		for (UUID id : List.copyOf(LIVE.values())) {
			Entity craft = level.getEntity(id);
			if (craft != null && !Raids.playerNear(level, craft.blockPosition(), STOW)) {
				Flight f = craft.getAttached(FLIGHT);
				stow(craft);
				if (f != null) {
					NOT_BEFORE.put(f.key(), now + (CARGO.equals(f.kind()) ? CARGO_GAP : RELAUNCH));
				}
			}
		}
		RandomSource random = level.getRandom();
		List<SteamTowns.Town> towns = SteamTowns.all(level);
		for (SteamTowns.Town town : towns) {
			Faction tf = Factions.get(server, town.id());
			if (tf == null || tf.fallen() || !level.isPositionEntityTicking(tf.seat()) || !Raids.playerNear(level, tf.seat(), PLAYER_NEAR)) {
				continue;
			}
			String patrol = "town:" + town.id() + ":patrol";
			if (free(patrol, now) && random.nextFloat() < PATROL_CHANCE) {
				launchPatrol(level, tf, patrol);
			}
			String cargo = "town:" + town.id() + ":cargo";
			if (towns.size() > 1 && free(cargo, now) && random.nextFloat() < CARGO_CHANCE) {
				SteamTowns.Town from = towns.get(random.nextInt(towns.size()));
				Faction ff = from.id() == town.id() ? null : Factions.get(server, from.id());
				if (ff != null) {
					launchCargo(level, tf, ff, cargo);
				}
			}
		}
		for (AirPatrols.Patrol p : level.getAttachedOrElse(AirPatrols.PATROLS, Map.<String, AirPatrols.Patrol>of()).values()) {
			if (p.ship().isPresent() && level.getEntity(p.ship().get()) instanceof Ship s) {
				wing(level, s, now);
			}
		}
		for (SkyPirates.Cove c : level.getAttachedOrElse(SkyPirates.COVES, Map.<String, SkyPirates.Cove>of()).values()) {
			if (c.ship().isPresent() && level.getEntity(c.ship().get()) instanceof Ship s) {
				wing(level, s, now);
			}
		}
	}

	private static boolean free(String key, long now) {
		return !LIVE.containsKey(key) && NOT_BEFORE.getOrDefault(key, Long.MIN_VALUE) < now;
	}

	/** A spot {@code from} out from {@code centre} along {@code angle}, {@code up} over the higher of it and the ground; null if loaded, ticking and out of sight it isn't. */
	private static @Nullable Vec3 spot(ServerLevel level, Vec3 centre, double angle, double from, double up) {
		int x = Mth.floor(centre.x + Math.cos(angle) * from), z = Mth.floor(centre.z + Math.sin(angle) * from);
		BlockPos column = new BlockPos(x, 0, z);
		if (!level.isPositionEntityTicking(column)) {
			return null;
		}
		int ground = Stacked.top(level, Heightmap.Types.MOTION_BLOCKING, x, z, Mth.floor(centre.y));
		Vec3 at = new Vec3(x + 0.5, Math.max(ground + CLEAR, centre.y + up), z + 0.5);
		return Raids.playerNear(level, BlockPos.containing(at), LAUNCH_HIDE) ? null : at;
	}

	private static void launchPatrol(ServerLevel level, Faction town, String key) {
		Vec3 seat = Vec3.atCenterOf(town.seat());
		RandomSource random = level.getRandom();
		for (int tries = 0; tries < 4; tries++) {
			double a = random.nextDouble() * Math.PI * 2.0;
			Vec3 at = spot(level, seat, a, ROUND + 16.0, ROUND_UP);
			if (at != null) {
				Flight f = new Flight(key, PATROL, Crew.Side.MERCHANT.name(), town.id(), seat, seat, 0, level.getGameTime(), Optional.empty());
				launch(level, "gyrodyne", at, (float) (a * Mth.RAD_TO_DEG), f, town, false);
				return;
			}
		}
	}

	private static void launchCargo(ServerLevel level, Faction to, Faction from, String key) {
		Vec3 seat = Vec3.atCenterOf(to.seat()), other = Vec3.atCenterOf(from.seat());
		double a = Math.atan2(other.z - seat.z, other.x - seat.x);
		Vec3 at = spot(level, seat, a, CARGO_FROM, CARGO_UP);
		if (at == null) {
			return;
		}
		Flight f = new Flight(key, CARGO, Crew.Side.MERCHANT.name(), to.id(), seat, other, IN, level.getGameTime(), Optional.empty());
		Entity craft = launch(level, "cargo_airship", at, (float) (a * Mth.RAD_TO_DEG) + 90.0F, f, to, false);
		if (craft instanceof Container hold) {
			cargo(level, craft, hold);
		}
	}

	/** {@code mother} under way with a player about takes on a wing, if she hasn't one and hasn't lost one lately. */
	private static void wing(ServerLevel level, Ship mother, long now) {
		Crew crew = mother.crew;
		String key = "wing:" + mother.getUUID();
		if (crew == null || mother.isRemoved() || !free(key, now) || mother.getDeltaMovement().horizontalDistance() < 0.05
			|| !Raids.playerNear(level, mother.blockPosition(), PLAYER_NEAR)) {
			return;
		}
		Faction faction = Factions.get(level.getServer(), crew.faction);
		if (faction == null) {
			return;
		}
		boolean pirate = crew.side == Crew.Side.PIRATE || SkyShips.PIRATE.equals(crew.flag);
		double astern = (mother.getYRot() + 90.0F) * Mth.DEG_TO_RAD + Math.PI;
		Vec3 at = spot(level, mother.position(), astern, WING_FROM, 0.0);
		if (at == null) {
			return;
		}
		Vec3 home = Vec3.atCenterOf(pirate ? crew.home : faction.seat());
		Flight f = new Flight(key, WING, (pirate ? Crew.Side.PIRATE : Crew.Side.NAVY).name(), faction.id(), home, home, 0, now,
			Optional.of(mother.getUUID()));
		boolean warship = level.getRandom().nextInt(WARSHIP_ONE_IN) == 0;
		launch(level, warship ? "warship" : "gyrodyne", at, mother.getYRot(), f, faction, pirate);
	}

	/** Puts out a craft of his ({@code type}) at {@code at} with its pilot (and a turret gunner on a warship); null if it couldn't be. */
	private static @Nullable Entity launch(ServerLevel level, String type, Vec3 at, float yaw, Flight f, Faction faction, boolean pirate) {
		EntityType<?> kind = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.fromNamespaceAndPath(AircraftCompat.MOD, type)).orElse(null);
		if (kind == null) {
			return null;
		}
		Entity craft = kind.create(level, EntitySpawnReason.EVENT);
		if (craft == null) {
			return null;
		}
		craft.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		craft.setAttached(FLIGHT, f);
		stock(level, craft, type, faction, pirate);
		if (!level.addFreshEntity(craft)) {
			return null;
		}
		Crew.Side side = Crew.Side.valueOf(f.side());
		LivingEntity pilot = hand(level, craft, faction, side, pirate ? Pirates.DECKHAND : Folk.GUARD, f.key());
		if (pilot == null) {
			craft.discard();
			return null;
		}
		if ("warship".equals(type)) {
			hand(level, craft, faction, side, pirate ? Pirates.GUNNER : Folk.ARCHER, f.key());
		}
		LIVE.put(f.key(), craft.getUUID());
		engine(craft, 1.0F);
		JaymosKingdoms.LOGGER.debug("{} put out a {} ({})", faction.name(), type, f.key());
		return craft;
	}

	/**
	 * (From {@link SquadMounts}) Puts {@code crew} (a pilot, and his gunner if there are two) in a gyrodyne of the hit
	 * squad's, {@link #RAID_UP} blocks over the pilot, come for {@code wanted}. False (and nobody moved) if it couldn't be.
	 */
	static boolean raider(ServerLevel level, List<Mob> crew, ServerPlayer wanted, RandomSource random) {
		if (!AircraftCompat.LOADED || crew.isEmpty()) {
			return false;
		}
		EntityType<?> kind = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.fromNamespaceAndPath(AircraftCompat.MOD, "gyrodyne")).orElse(null);
		Entity craft = kind == null ? null : kind.create(level, EntitySpawnReason.EVENT);
		if (craft == null) {
			return false;
		}
		Mob first = crew.getFirst();
		Vec3 at = first.position().add(0.0, RAID_UP, 0.0);
		craft.snapTo(at.x, at.y, at.z, first.getYRot(), 0.0F);
		if (!level.noCollision(craft)) {
			craft.discard();
			return false;
		}
		String key = RAID + ":" + craft.getUUID();
		craft.setAttached(FLIGHT, new Flight(key, RAID, RAIDERS, -1, first.position(), wanted.position(), 0, level.getGameTime(),
			Optional.of(wanted.getUUID())));
		stockRaider(level, craft, random.nextFloat() < CANNON_CHANCE);
		if (!level.addFreshEntity(craft)) {
			return false;
		}
		for (Mob m : crew) {
			m.setAttached(PILOT, key);
			m.setPersistenceRequired();
			m.startRiding(craft, true, false);
		}
		LIVE.put(key, craft.getUUID());
		engine(craft, 1.0F);
		return true;
	}

	/** A raider's stores: coke, a rotary cannon (and powder for it) or a heavy crossbow (and arrows), the illagers' banner, grey. */
	private static void stockRaider(ServerLevel level, Entity craft, boolean cannon) {
		if (!(craft instanceof Container hold)) {
			return;
		}
		for (int i : slots(craft, "boiler")) {
			hold.setItem(i, coke(32));
		}
		for (int i : slots(craft, "weapon")) {
			hold.setItem(i, item(cannon ? "rotary_cannon" : "heavy_crossbow"));
		}
		List<Integer> stores = slots(craft, "inventory");
		if (!stores.isEmpty()) {
			hold.setItem(stores.getFirst(), cannon ? new ItemStack(Items.GUNPOWDER, 16) : new ItemStack(Items.ARROW, 32));
		}
		ItemStack banner = Raid.getOminousBannerInstance(level.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN));
		for (int i : slots(craft, "banner")) {
			hold.setItem(i, banner.copy());
		}
		for (int i : slots(craft, "dye")) {
			hold.setItem(i, new ItemStack(Items.DYE.pick(DyeColor.GRAY)));
		}
		dye(craft, DyeColor.GRAY.getTextureDiffuseColor() & 0xFFFFFF);
	}

	/** Whether its weapon slot holds a rotary cannon. */
	private static boolean cannon(Entity craft) {
		if (!(craft instanceof Container hold)) {
			return false;
		}
		for (int i : slots(craft, "weapon")) {
			if (Identifier.fromNamespaceAndPath(AircraftCompat.MOD, "rotary_cannon").equals(BuiltInRegistries.ITEM.getKey(hold.getItem(i).getItem()))) {
				return true;
			}
		}
		return false;
	}

	/** One of {@code faction}'s folk (with MCA, one of its villagers in the gear for it) aboard {@code craft}; null if one couldn't be. */
	private static @Nullable LivingEntity hand(ServerLevel level, Entity craft, Faction faction, Crew.Side side, int role, String key) {
		Folk folk = JaymosKingdoms.FOLK.create(level, EntitySpawnReason.EVENT);
		if (folk == null) {
			return null;
		}
		folk.snapTo(craft.getX(), craft.getY(), craft.getZ(), craft.getYRot(), 0.0F);
		folk.setup(role, faction, faction.seat(), 256);
		LivingEntity hand = Crewmen.villager(level, folk, side);
		if (hand != null) {
			// (the folk was only ever its pattern: never in the world)
			folk.discard();
		} else {
			hand = folk;
		}
		hand.setAttached(PILOT, key);
		if (hand instanceof Mob mob) {
			mob.setPersistenceRequired();
		}
		if (hand == folk) {
			level.addFreshEntity(folk);
		}
		if (!hand.startRiding(craft, true, false)) {
			hand.discard();
			return null;
		}
		return hand;
	}

	// ---- stores and colours --------------------------------------------------------------------------------------

	/** Fuel in its boilers, a crossbow in its weapon mounts and arrows for it, and its side's colours. */
	private static void stock(ServerLevel level, Entity craft, String type, Faction faction, boolean pirate) {
		if (!(craft instanceof Container hold)) {
			return;
		}
		for (int i : slots(craft, "boiler")) {
			hold.setItem(i, coke(32));
		}
		if (!"cargo_airship".equals(type)) {
			for (int i : slots(craft, "weapon")) {
				hold.setItem(i, item("heavy_crossbow"));
			}
			List<Integer> stores = slots(craft, "inventory");
			if (!stores.isEmpty()) {
				hold.setItem(stores.getFirst(), new ItemStack(Items.ARROW, "warship".equals(type) ? 64 : 32));
			}
		}
		DyeColor colour = pirate ? DyeColor.BLACK : faction.color();
		ItemStack banner = pirate ? skull(level) : Outfits.banner(level, faction);
		for (int i : slots(craft, "banner")) {
			hold.setItem(i, banner.copy());
		}
		for (int i : slots(craft, "dye")) {
			hold.setItem(i, new ItemStack(Items.DYE.pick(colour)));
		}
		dye(craft, colour.getTextureDiffuseColor() & 0xFFFFFF);
	}

	/** A black banner with a white skull: a sky pirate's. */
	private static ItemStack skull(ServerLevel level) {
		ItemStack banner = new ItemStack(Items.BANNER.pick(DyeColor.BLACK));
		Registry<BannerPattern> patterns = level.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN);
		patterns.get(BannerPatterns.SKULL).ifPresent(p -> banner.set(DataComponents.BANNER_PATTERNS,
			new BannerPatternLayers.Builder().add(p, DyeColor.WHITE).build()));
		return banner;
	}

	/** A chest's worth of the steam towns' goods in her hold. */
	private static void cargo(ServerLevel level, Entity craft, Container hold) {
		RandomSource random = level.getRandom();
		List<ItemStack> goods = List.of(coke(64), new ItemStack(Items.IRON_INGOT, 32),
			new ItemStack(Items.COPPER_INGOT, 48), new ItemStack(Items.COAL, 64), new ItemStack(Items.REDSTONE, 32),
			new ItemStack(Items.BREAD, 32), new ItemStack(Items.WOOL.pick(DyeColor.WHITE), 32), new ItemStack(Items.GLASS, 48),
			new ItemStack(Items.BRICKS, 48), new ItemStack(Items.LEATHER, 16), new ItemStack(Items.PAPER, 48), new ItemStack(Items.LANTERN, 8));
		List<Integer> stores = slots(craft, "inventory");
		int n = Math.min(stores.size(), 12 + random.nextInt(9));
		for (int k = 0; k < n; k++) {
			ItemStack stack = goods.get(random.nextInt(goods.size()));
			if (!stack.isEmpty()) {
				hold.setItem(stores.get(k), stack.copy());
			}
		}
	}

	/** Coke (coal without Powers). */
	private static ItemStack coke(int n) {
		ItemStack coke = Spoils.powers("coal_coke");
		return (coke.isEmpty() ? new ItemStack(Items.COAL) : coke).copyWithCount(n);
	}

	private static ItemStack item(String path) {
		return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath(AircraftCompat.MOD, path)).map(ItemStack::new).orElse(ItemStack.EMPTY);
	}

	// ---- flying it -------------------------------------------------------------------------------------------------

	/**
	 * (From {@code AircraftPilotMixin}, every tick on the server, right after his pilot code zeroed the controls) The
	 * controls for {@code craft}'s pilot of ours (sideways, up, forward; each -1 to 1), or null if it isn't one of our
	 * flights.
	 */
	public static float @Nullable [] steer(ServerLevel level, Entity craft) {
		Flight f = craft.getAttached(FLIGHT);
		if (f == null) {
			return null;
		}
		Steer s = STEERS.computeIfAbsent(craft.getUUID(), k -> new Steer());
		LivingEntity pilot = craft.getControllingPassenger();
		if (pilot instanceof ServerPlayer) {
			// a player in the pilot's seat: it's theirs now
			craft.removeAttached(FLIGHT);
			if (craft.getUUID().equals(LIVE.get(f.key()))) {
				LIVE.remove(f.key());
			}
			STEERS.remove(craft.getUUID());
			return null;
		}
		if (pilot == null || !pilot.isAlive() || !pilot.hasAttached(PILOT) || Downed.isDowned(pilot)) {
			// nobody at the controls: the engine is cut and down it goes
			if (!s.engineCut) {
				engine(craft, 0.0F);
				s.engineCut = true;
			}
			return new float[] {0.0F, 0.0F, 0.0F};
		}
		long now = level.getGameTime();
		if ((now + craft.getId()) % 20 == 0) {
			think(level, craft, f, s, pilot, now);
		}
		if ((now + craft.getId()) % 10 == 0) {
			s.floor = ground(level, craft) + (s.fighting ? CLEAR_FIGHT : CLEAR);
		}
		if (s.foe != null && s.fighting) {
			shoot(level, craft, s, pilot, now);
		}
		return controls(craft, s);
	}

	/** Its controls for making for {@code s.aim} at {@code s.aimY} (kept over its ground). */
	private static float[] controls(Entity craft, Steer s) {
		double dx = s.aim.x - craft.getX(), dz = s.aim.z - craft.getZ();
		double flat = Math.sqrt(dx * dx + dz * dz);
		float want = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		float off = Mth.wrapDegrees(want - craft.getYRot());
		// (his sideways control turns it left for plus)
		float side = flat < 1.5 ? 0.0F : Mth.clamp(-off / 25.0F, -1.0F, 1.0F);
		double height = Math.max(s.aimY, s.floor);
		float up = Mth.clamp((float) (height - craft.getY()) / 3.0F, -1.0F, 1.0F);
		Vec3 ahead = Vec3.directionFromRotation(0.0F, craft.getYRot());
		double speed = craft.getDeltaMovement().dot(ahead);
		double wanted = Math.min(CRUISE, flat / EASE) * (Math.abs(off) > 70.0F ? 0.3 : 1.0);
		float forward = Mth.clamp((float) ((wanted - speed) * 5.0), -1.0F, 1.0F);
		return new float[] {side, up, forward};
	}

	/** Once a second: its engine kept on, its foe, and where it makes for. */
	private static void think(ServerLevel level, Entity craft, Flight f, Steer s, LivingEntity pilot, long now) {
		engine(craft, 1.0F);
		s.engineCut = false;
		boolean gyro = isType(craft, "gyrodyne");
		switch (f.kind()) {
			case CARGO -> {
				s.foe = null;
				s.fighting = false;
				cargoLeg(level, craft, f, s, now);
			}
			case WING -> {
				Ship mother = f.mother().isPresent() && level.getEntity(f.mother().get()) instanceof Ship m && !m.isRemoved() ? m : null;
				Vec3 guard = mother != null ? mother.position() : f.home();
				Entity foe = mother != null && mother.crew != null && mother.crew.target >= 0 ? level.getEntity(mother.crew.target) : null;
				if (foe == null || !foe.isAlive() || foe.distanceToSqr(craft) > LOSE * LOSE) {
					foe = foe(level, craft, f, s, pilot, guard);
				}
				if (foe != null) {
					attack(craft, s, foe, gyro, now);
				} else if (mother != null) {
					s.foe = null;
					s.fighting = false;
					// on station off her quarter
					float yaw = mother.getYRot() * Mth.DEG_TO_RAD;
					Vec3 back = new Vec3(Mth.sin(yaw), 0.0, -Mth.cos(yaw)).scale(STATION_BACK);
					Vec3 abeam = new Vec3(Mth.cos(yaw), 0.0, Mth.sin(yaw)).scale(isType(craft, "warship") ? -STATION_SIDE : STATION_SIDE);
					s.aim = mother.position().add(back).add(abeam);
					s.aimY = mother.getY() + STATION_UP;
				} else {
					// she's gone: home
					s.foe = null;
					s.fighting = false;
					s.aim = f.home();
					s.aimY = f.home().y + ROUND_UP;
				}
			}
			case RAID -> {
				Entity wanted = f.mother().map(level::getEntity).orElse(null);
				Entity foe = wanted != null && foe(f, craft, wanted) && wanted.distanceToSqr(craft) < LEASH * LEASH ? wanted : null;
				if (foe == null) {
					foe = foe(level, craft, f, s, pilot, wanted != null ? wanted.position() : f.home());
				}
				if (foe != null) {
					attack(craft, s, foe, true, now);
				} else {
					s.foe = null;
					s.fighting = false;
					s.aim = circling(craft, f.home(), ROUND);
					s.aimY = f.home().y + ROUND_UP;
				}
			}
			default -> {
				Entity foe = foe(level, craft, f, s, pilot, f.home());
				if (foe != null) {
					attack(craft, s, foe, gyro, now);
				} else {
					s.foe = null;
					s.fighting = false;
					s.aim = circling(craft, f.home(), ROUND);
					s.aimY = f.home().y + ROUND_UP;
				}
			}
		}
	}

	private static void cargoLeg(ServerLevel level, Entity craft, Flight f, Steer s, long now) {
		switch (f.leg()) {
			case IN -> {
				s.aim = f.home();
				double flat = Math.hypot(f.home().x - craft.getX(), f.home().z - craft.getZ());
				s.aimY = f.home().y + (flat < CARGO_FROM / 2.0 ? HANG_UP : CARGO_UP);
				if (flat < OVER) {
					craft.setAttached(FLIGHT, f.onLeg(HANG, now));
				}
			}
			case HANG -> {
				s.aim = f.home();
				s.aimY = f.home().y + HANG_UP;
				if (now - f.since() > HANG_TICKS) {
					craft.setAttached(FLIGHT, f.onLeg(ON, now));
				}
			}
			default -> {
				s.aim = f.dest();
				s.aimY = Math.max(f.home().y, f.dest().y) + CARGO_UP;
			}
		}
	}

	/** Goes for {@code foe}: a gyrodyne in runs at it, a warship circling it. */
	private static void attack(Entity craft, Steer s, Entity foe, boolean gyro, long now) {
		if (s.foe != foe) {
			s.breaking = false;
		}
		s.foe = foe;
		s.fighting = true;
		Vec3 at = foe.position();
		if (gyro) {
			double d = Math.sqrt(craft.distanceToSqr(at));
			if (!s.breaking && d < BREAK) {
				s.breaking = true;
				s.breakSince = now;
			} else if (s.breaking && (d > AGAIN || now - s.breakSince > 100)) {
				s.breaking = false;
			}
			if (s.breaking) {
				Vec3 on = Vec3.directionFromRotation(0.0F, craft.getYRot()).scale(AGAIN + 10.0);
				s.aim = at.add(on);
				s.aimY = at.y + RUN_UP + 8.0;
			} else {
				s.aim = at;
				s.aimY = at.y + RUN_UP;
			}
		} else {
			s.aim = circling(craft, at, CIRCLE);
			s.aimY = at.y + CIRCLE_UP;
		}
	}

	/** The point ahead of it on the ring {@code radius} round {@code mark}. */
	private static Vec3 circling(Entity craft, Vec3 mark, double radius) {
		double a = Math.atan2(craft.getZ() - mark.z, craft.getX() - mark.x) + 0.5;
		return new Vec3(mark.x + Math.cos(a) * radius, mark.y, mark.z + Math.sin(a) * radius);
	}

	/** The nearest foe in its lookout's reach, not too far from what it guards; its old foe while it's still in reach. */
	private static @Nullable Entity foe(ServerLevel level, Entity craft, Flight f, Steer s, LivingEntity pilot, Vec3 guard) {
		if (craft.distanceToSqr(guard) > LEASH * LEASH) {
			return null;
		}
		if (s.foe != null && s.foe.isAlive() && !s.foe.isRemoved() && s.foe.level() == level && s.foe.distanceToSqr(craft) < LOSE * LOSE
			&& foe(f, craft, s.foe)) {
			return s.foe;
		}
		LivingEntity grudge = pilot.getLastHurtByMob();
		if (grudge != null && grudge.isAlive() && pilot.tickCount - pilot.getLastHurtByMobTimestamp() < GRUDGE
			&& grudge.distanceToSqr(craft) < LOSE * LOSE && !grudge.hasAttached(PILOT)) {
			return grudge;
		}
		Entity best = null;
		double bestD = SPOT * SPOT;
		for (Entity e : level.getEntities(craft, new AABB(craft.blockPosition()).inflate(SPOT), e -> foe(f, craft, e))) {
			double d = e.distanceToSqr(craft);
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	/** Whether {@code e} is a foe to a flight of {@code f}'s side. */
	private static boolean foe(Flight f, Entity craft, Entity e) {
		if (!e.isAlive() || e.getRootVehicle() == craft.getRootVehicle()) {
			return false;
		}
		Flight theirs = e.getAttached(FLIGHT);
		if (RAID.equals(f.kind())) {
			if (e instanceof ServerPlayer p) {
				return !p.isCreative() && !p.isSpectator() && f.mother().filter(p.getUUID()::equals).isPresent();
			}
			return theirs != null && !theirs.pirate() && !RAID.equals(theirs.kind());
		}
		if (f.pirate()) {
			if (e instanceof ServerPlayer p) {
				return !p.isCreative() && !p.isSpectator();
			}
			if (theirs != null) {
				return !theirs.pirate();
			}
			return e instanceof Ship sh && sh.crew != null && SkyShips.PATROL.equals(sh.crew.flag);
		}
		if (theirs != null) {
			return theirs.pirate() || RAID.equals(theirs.kind());
		}
		return e instanceof Ship sh && sh.crew != null && SkyShips.PIRATE.equals(sh.crew.flag);
	}

	/** Its shots at its foe: a gyrodyne's forward crossbow when the foe is off its nose; a warship's turret and mounts. */
	private static void shoot(ServerLevel level, Entity craft, Steer s, LivingEntity pilot, long now) {
		Entity foe = s.foe;
		if (foe == null || now < s.nextShot) {
			return;
		}
		Vec3 from = craft.position().add(0.0, 1.0, 0.0);
		Vec3 at = foe.getBoundingBox().getCenter();
		double d = from.distanceTo(at);
		if (d > SHOT_REACH) {
			return;
		}
		at = at.add(foe.getDeltaMovement().scale(d / ARROW_SPEED));
		Vec3 way = at.subtract(from).normalize();
		LivingEntity gunner = craft.getPassengers().size() > 1 && craft.getPassengers().get(1) instanceof LivingEntity g ? g : pilot;
		if (!gunner.hasLineOfSight(foe) && !pilot.hasLineOfSight(foe)) {
			return;
		}
		s.nextShot = now + SHOT_GAP;
		Vector3f dir = new Vector3f((float) way.x, (float) way.y, (float) way.z);
		if (isType(craft, "warship")) {
			// the turret gunner swings it round onto the foe
			float yaw = (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90.0F;
			float pitch = (float) -(Mth.atan2(way.y, Math.hypot(way.x, way.z)) * Mth.RAD_TO_DEG);
			gunner.setYRot(yaw);
			gunner.setYHeadRot(yaw);
			gunner.setXRot(pitch);
			fire(craft, -1, -1, dir);
			if (now < s.nextSide) {
				return;
			}
			s.nextSide = now + SIDE_GAP;
		} else if (cannon(craft)) {
			// a rotary cannon on the turret behind: the gunner swings it round, and it fires quick
			float yaw = (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90.0F;
			gunner.setYRot(yaw);
			gunner.setYHeadRot(yaw);
			gunner.setXRot((float) -(Mth.atan2(way.y, Math.hypot(way.x, way.z)) * Mth.RAD_TO_DEG));
			s.nextShot = now + CANNON_GAP;
		} else {
			Vec3 nose = Vec3.directionFromRotation(0.0F, craft.getYRot());
			double flatDot = (nose.x * way.x + nose.z * way.z) / Math.max(1.0E-4, Math.hypot(way.x, way.z));
			if (flatDot < Math.cos(NOSE * Mth.DEG_TO_RAD)) {
				return;
			}
		}
		Map<?, ?> weapons = weapons(craft);
		if (weapons == null) {
			return;
		}
		for (Map.Entry<?, ?> entry : weapons.entrySet()) {
			if (entry.getKey() instanceof Integer slot && entry.getValue() instanceof List<?> list) {
				for (int i = 0; i < list.size(); i++) {
					fire(craft, slot, i, new Vector3f(dir));
				}
			}
		}
	}

	/** The highest ground under it and ahead (8, 16 and 24 blocks), in loaded chunks only; over the Cloud Sea, the clouds and decks under it, not an Aether island overhead ({@link Stacked#top}). */
	private static double ground(ServerLevel level, Entity craft) {
		Vec3 ahead = Vec3.directionFromRotation(0.0F, craft.getYRot());
		double top = Double.NEGATIVE_INFINITY;
		for (int k = 0; k <= 24; k += 8) {
			int x = Mth.floor(craft.getX() + ahead.x * k), z = Mth.floor(craft.getZ() + ahead.z * k);
			if (level.hasChunk(x >> 4, z >> 4)) {
				top = Math.max(top, Stacked.top(level, Heightmap.Types.MOTION_BLOCKING, x, z, craft.getBlockY()));
			}
		}
		return top;
	}

	private static boolean isType(Entity craft, String path) {
		return BuiltInRegistries.ENTITY_TYPE.getKey(craft.getType()).getPath().equals(path);
	}

	// ---- his code, by reflection ---------------------------------------------------------------------------------

	private static @Nullable MethodHandle setEngine, setDye, describe, slotsOf, indexOf, getWeapons, fireWeapon;
	private static boolean looked;

	private static void look() {
		looked = true;
		try {
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			Class<?> engine = Class.forName("immersive_aircraft.entity.EngineVehicle");
			Class<?> dyeable = Class.forName("immersive_aircraft.entity.DyeableVehicleEntity");
			Class<?> inventory = Class.forName("immersive_aircraft.entity.InventoryVehicleEntity");
			Class<?> description = Class.forName("immersive_aircraft.entity.inventory.VehicleInventoryDescription");
			Class<?> slot = Class.forName("immersive_aircraft.entity.inventory.slots.SlotDescription");
			setEngine = lookup.findVirtual(engine, "setEngineTarget", MethodType.methodType(void.class, float.class));
			setDye = lookup.findVirtual(dyeable, "setDyeColor", MethodType.methodType(void.class, int.class));
			describe = lookup.findVirtual(inventory, "getInventoryDescription", MethodType.methodType(description));
			slotsOf = lookup.findVirtual(description, "getSlots", MethodType.methodType(List.class, String.class));
			indexOf = lookup.findVirtual(slot, "index", MethodType.methodType(int.class));
			getWeapons = lookup.findVirtual(inventory, "getWeapons", MethodType.methodType(Map.class));
			fireWeapon = lookup.findVirtual(inventory, "fireWeapon", MethodType.methodType(void.class, int.class, int.class, Vector3f.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			setEngine = null;
			JaymosKingdoms.LOGGER.warn("Immersive Aircraft's controls couldn't be reached for our pilots: {}", e.toString());
		}
	}

	private static void engine(Entity craft, float target) {
		if (!looked) {
			look();
		}
		if (setEngine != null) {
			try {
				setEngine.invoke(craft, target);
			} catch (Throwable e) {
				// (not one with an engine)
			}
		}
	}

	private static void dye(Entity craft, int rgb) {
		if (!looked) {
			look();
		}
		if (setDye != null) {
			try {
				setDye.invoke(craft, rgb);
			} catch (Throwable e) {
				// (not a dyeable one)
			}
		}
	}

	/** The indices of its slots of {@code type} (boiler, weapon, inventory, banner, dye). */
	static List<Integer> slots(Entity craft, String type) {
		if (!looked) {
			look();
		}
		List<Integer> out = new ArrayList<>();
		if (describe == null || slotsOf == null || indexOf == null) {
			return out;
		}
		try {
			for (Object slot : (List<?>) slotsOf.invoke(describe.invoke(craft), type)) {
				out.add((int) indexOf.invoke(slot));
			}
		} catch (Throwable e) {
			out.clear();
		}
		return out;
	}

	private static @Nullable Map<?, ?> weapons(Entity craft) {
		if (getWeapons == null) {
			return null;
		}
		try {
			return (Map<?, ?>) getWeapons.invoke(craft);
		} catch (Throwable e) {
			return null;
		}
	}

	private static void fire(Entity craft, int slot, int index, Vector3f dir) {
		if (fireWeapon == null) {
			return;
		}
		try {
			fireWeapon.invoke(craft, slot, index, dir);
		} catch (Throwable e) {
			// (nothing mounted there)
		}
	}
}
