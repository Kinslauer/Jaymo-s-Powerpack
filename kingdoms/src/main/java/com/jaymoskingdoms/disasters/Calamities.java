package com.jaymoskingdoms.disasters;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.31) Natural disasters, stage 2: the land's own. Every few days ({@link Disasters#DISASTER_DAYS}, as often as
 * stage 1's supercells) the land under someone brews what suits it:
 * <ul>
 * <li>a <b>sandstorm</b> on sand: a thick orange fog that pushes you with the wind and piles up sand layers;</li>
 * <li>a <b>blizzard</b> in snow: a white-out that piles snow and freezes anyone out in it (leather keeps it off, and a
 * fire close by);</li>
 * <li>a <b>wildfire</b> in dry land (savanna, badlands) after dry lightning: a fire line that runs downwind, with tall
 * smoke. Settlements throw everyone they've got at it ({@code Firefighting}), and it's no crime;</li>
 * <li>anywhere else, a thunderstorm drifting in that drops <b>hail</b>: it stings anyone bareheaded and breaks glass
 * and crops.</li>
 * </ul>
 * Thunderstorms now and then bring hail of their own too. And after long rain, a <b>flood</b>: a river or lake near
 * someone rises a few blocks for a while, then drains (every water block it put down is taken back out, even when the
 * server stops).
 *
 * <p>Kept cheap: sandstorms, blizzards and hail are a handful of numbers sent to the clients, which do the fog and the
 * blowing; the server only works in the few blocks round each player under one.
 */
public final class Calamities {
	/** How often we think about a new one (ticks). */
	static final int ROLL_TICKS = 200;
	/** How long a sandstorm, blizzard or hail shower takes to build (and to die down) (ticks). */
	static final int GATHER_TICKS = 600;
	/** Sandstorms' and blizzards' radii, lifetimes (ticks) and drift (share of the wind). */
	static final float LAND_RADIUS_MIN = 150.0F, LAND_RADIUS_MAX = 230.0F;
	static final int LAND_LIFE_MIN = 6000, LAND_LIFE_MAX = 9600;
	static final float LAND_DRIFT = 0.5F;
	/** Hail: the odds a thunderstorm (a supercell) brings some once it's over someone; how long it lasts; its share of
	 * the storm's radius. */
	static final float HAIL_THUNDER = 0.12F, HAIL_SUPERCELL = 0.4F, HAIL_SHARE = 0.6F;
	static final int HAIL_LIFE_MIN = 1800, HAIL_LIFE_MAX = 3600;
	/** Hail stings a bareheaded player under it this often (chance per half second, at full strength), this hard. */
	static final float HAIL_STING = 0.3F, HAIL_DAMAGE = 1.0F;
	/** Hail breaks glass and crops in the open: tries a tick per player, and the odds a glass block or a crop goes. */
	static final float HAIL_GLASS = 0.03F, HAIL_CROP = 0.12F;
	/** Sand and snow pile up round each player under a storm: tries a tick (the odds), how far round, how deep. */
	static final float PILE_CHANCE = 0.5F;
	static final int PILE_RANGE = 24, SAND_DEEPEST = 3, SNOW_DEEPEST = 4;
	/** A sandstorm's push (blocks/tick², at full strength) on players in the open. */
	static final double SAND_PUSH = 0.012;
	/** A blizzard freezes players in the open: frozen ticks added a tick (the game takes 2 back a tick); a fire this
	 * near keeps you warm. */
	static final int FREEZE_ADD = 2, WARM_RANGE = 4;
	/** Wildfires: how long they burn (ticks), how often the front spreads, how many of its fires spread each time, how
	 * far it runs from where it began, how many burning spots the front keeps. */
	static final int FIRE_LIFE_MIN = 2400, FIRE_LIFE_MAX = 4800, FIRE_SPREAD_EVERY = 8, FIRE_SPREAD = 5, FIRE_FRONT = 48;
	/** A great wildfire throws up a fire whirl ({@link Tornadoes#fireWhirl}): once its front is this many fires, in a wind
	 * at least this strong (0..1), with these odds a second, at most this many in its life. */
	static final int WHIRL_FRONT = 24, WHIRL_ODDS = 60, WHIRLS_MOST = 2;
	static final float WHIRL_WIND = 0.45F;
	static final double FIRE_REACH = 90.0;
	/** Where dry lightning starts one: this far from the one it's for. */
	static final double FIRE_MIN = 45.0, FIRE_MAX = 75.0;
	/** Settlements this near a wildfire fight it all-out. */
	static final double FIRE_ALARM = 120.0;
	/** Floods: after this much rain on someone (ticks), the odds each roll of one; how far round we look for water;
	 * how many blocks the water rises, how far it spreads, the most blocks it puts down, how many a tick, how long it
	 * stands before draining. */
	static final int RAIN_BEFORE_FLOOD = 9000;
	static final float FLOOD_CHANCE = 0.012F;
	static final int FLOOD_LOOK = 40, FLOOD_RISE = 3, FLOOD_RADIUS = 44, FLOOD_MOST = 3000, FLOOD_PER_TICK = 24, FLOOD_HOLD = 3600;
	/** At least this many water columns found to flood (a river or lake, not a puddle). */
	static final int FLOOD_WATER = 8;
	/** Players hear of one within this distance. */
	static final double NEWS_RANGE = 300.0;
	/** How many sandstorms, blizzards and hail showers at once; floods and wildfires. */
	static final int MOST = 4, MOST_FLOODS = 2, MOST_FIRES = 2;
	/** (nd-hailhelm) Hail this strong ({@link Magnitude}) comes down as great stones: this much a hit on the bareheaded; a
	 * helmet turns it and takes this much wear. */
	static final int GIANT_HAIL = Magnitude.GREAT;
	/** The chance a great hailstone that strikes the ground lies there whole, to be picked up. */
	static final float GREAT_HAILSTONE = 0.04F;
	static final float GIANT_DAMAGE = 5.0F;
	static final int GIANT_HELMET_WEAR = 3;
	/** (nd-chains) A blizzard this strong may let go a slope above someone: the odds a tick, at full strength. */
	static final int AVALANCHE_FROM = Magnitude.SEVERE;
	static final float AVALANCHE_CHANCE = 1.0F / 2400.0F;
	/** (Medieval picks) Of the disasters rolled, the share that is one of the great ones when the land suits it (a
	 * volcano, a tsunami, a hurricane, a slide). */
	static final float GREAT_SHARE = 0.25F;
	/** (nd-meteor) How much colder the open air is under a great star's dust ({@link Bolides#veil}). */
	static final double BODY_VEIL = 20.0;

	static final ResourceKey<DamageType> HAIL = ResourceKey.create(Registries.DAMAGE_TYPE, JaymosKingdoms.id("hail"));

	/** (0.7.200) Body heat a full blizzard takes off, and a full sandstorm adds. */
	static final double BODY_SNOW = 45.0, BODY_SAND = 25.0;
	static final List<Calamity> SERVER = new ArrayList<>();
	/** The client's copy (set by the client from {@link Sync}, moved on each tick). */
	public static volatile List<Calamity> CLIENT = List.of();
	private static final List<Wildfire> FIRES = new ArrayList<>();
	private static final List<Flood> FLOODS = new ArrayList<>();
	/** Thunderstorms already rolled for hail (or sent in to bring it, true). */
	private static final Map<Integer, Boolean> HAIL_ROLLED = new HashMap<>();
	/** How long it's been raining on each player (ticks, roughly). */
	private static final Map<UUID, Integer> RAINED = new HashMap<>();
	/** Players by a fire (kept warm), checked now and then. */
	private static final Set<UUID> WARM = new HashSet<>();
	private static boolean sentEmpty = true;

	private Calamities() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE, Sync.CODEC);
	}

	/** Every sandstorm, blizzard and hail shower ends; floods drain at once. */
	static void clear(@Nullable ServerLevel level) {
		SERVER.clear();
		FORECASTS.clear();
		SIGNED.clear();
		FIRES.clear();
		HAIL_ROLLED.clear();
		RAINED.clear();
		WARM.clear();
		if (level != null) {
			for (Flood f : FLOODS) {
				f.drainAll(level);
			}
		}
		FLOODS.clear();
	}

	// ---- both sides -----------------------------------------------------------------------------------------------

	/** How much of a {@code kind} lies over (x, z), 0..1 (on the client, its copy). */
	public static float cover(Level level, int kind, double x, double z) {
		if (level.dimension() != Level.OVERWORLD) {
			return 0.0F;
		}
		float best = 0.0F;
		for (Calamity c : level.isClientSide() ? CLIENT : SERVER) {
			if (c.kind == kind) {
				best = Math.max(best, c.over(x, z));
			}
		}
		return best;
	}

	/**
	 * (0.7.200) What the calamity over {@code p} does to their body heat (Kitchen's {@code BodyHeat}, by reflection): a
	 * blizzard freezes, a sandstorm bakes, out in the open; under a roof a little of it.
	 */
	public static double bodyHeat(ServerPlayer p) {
		double x = p.getX(), z = p.getZ();
		float snow = cover(p.level(), Calamity.BLIZZARD, x, z), sand = cover(p.level(), Calamity.SANDSTORM, x, z);
		float veil = p.level() instanceof ServerLevel server ? Bolides.veil(server) : 0.0F;
		double chill = windChill(p);
		if (snow <= 0.05F && sand <= 0.05F && veil <= 0.05F) {
			return -chill;
		}
		double open = p.level().canSeeSky(BlockPos.containing(p.getEyePosition())) ? 1.0 : 0.3;
		return (sand * BODY_SAND - snow * BODY_SNOW - veil * BODY_VEIL) * open - chill;
	}

	/** Wind chill: at most this much body heat lost in a gale, from this wind (Winds' "light") to this one (a gale). */
	static final double WIND_CHILL = 15.0;
	static final float CHILL_FROM = 0.45F, CHILL_FULL = 1.15F;

	/**
	 * (Hoarfrost picks) Wind chill: out in the wind where it's cold enough to snow, the harder it blows on you the colder you
	 * get; in the lee of a hill, wall or wood less ({@code Winds.shelter}), under a roof not at all.
	 */
	static double windChill(ServerPlayer p) {
		if (p.level().dimension() != Level.OVERWORLD) {
			return 0.0;
		}
		BlockPos at = BlockPos.containing(p.getEyePosition());
		if (!p.level().getBiome(at).value().coldEnoughToSnow(at, p.level().getSeaLevel())) {
			return 0.0;
		}
		float blow = Mth.clamp((com.jaymoskingdoms.sailing.Winds.strength(p.level(), p.getX(), p.getZ()) - CHILL_FROM) / (CHILL_FULL - CHILL_FROM), 0.0F, 1.0F);
		if (blow <= 0.0F) {
			return 0.0;
		}
		return WIND_CHILL * blow * Math.min(1.0F, com.jaymoskingdoms.sailing.Winds.shelter(p.level(), p.getX(), p.getEyeY(), p.getZ()));
	}

	/** Whether a wildfire burns near {@code pos}: the settlements there fight it all-out ({@code Firefighting}). */
	public static boolean wildfireNear(BlockPos pos) {
		for (Wildfire f : FIRES) {
			if (f.near(pos, FIRE_ALARM)) {
				return true;
			}
		}
		return false;
	}

	// ---- the server ------------------------------------------------------------------------------------------------

	static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		RandomSource random = level.getRandom();
		long now = level.getGameTime();
		if (now % ROLL_TICKS == 0) {
			roll(level, random);
		}
		hailFromStorms(level, random);
		for (Calamity c : SERVER) {
			if (c.kind == Calamity.HAIL) {
				Storm s = storm(c.storm);
				if (s != null) {
					c.x = s.x;
					c.z = s.z;
					c.vx = s.vx;
					c.vz = s.vz;
				} else {
					c.life = Math.min(c.life, c.age + GATHER_TICKS / 4);
				}
			}
			c.move();
		}
		SERVER.removeIf(c -> c.age >= c.life);
		boolean damage = level.getGameRules().get(Disasters.DISASTER_DAMAGE);
		for (Calamity c : SERVER) {
			if (c.kind == Calamity.QUAKE) {
				Earthquakes.tick(level, c, random, now, damage);
			}
		}
		forecasts(level, now);
		if (!SERVER.isEmpty()) {
			for (ServerPlayer p : level.players()) {
				if (!p.isSpectator()) {
					weather(level, p, random, now, damage);
				}
			}
		}
		FIRES.removeIf(f -> !f.tick(level, random, now, damage));
		FLOODS.removeIf(f -> !f.tick(level));
		if (now % 10 == 0 && (!SERVER.isEmpty() || !sentEmpty)) {
			Sync sync = new Sync(List.copyOf(SERVER));
			for (ServerPlayer p : level.players()) {
				ServerPlayNetworking.send(p, sync);
			}
			sentEmpty = SERVER.isEmpty();
		}
	}

	/** Maybe the land brews something: about as often as a supercell, and what suits the ground under someone. */
	private static void roll(ServerLevel level, RandomSource random) {
		rain(level, random);
		int days = level.getGameRules().get(Disasters.DISASTER_DAYS);
		// (stage 3) a Harvest Moon never brings one; a Blood Moon twice as often
		if (days <= 0 || harvestMoon(level) || random.nextDouble() >= ROLL_TICKS / (days * 24000.0) * (bloodMoon(level) ? 2.0 : 1.0)) {
			return;
		}
		ServerPlayer target = someone(level, random);
		if (target != null && FORECASTS.size() < MOST_FORECASTS) {
			// (stage 3) it's foretold, and comes about half a day later
			BlockPos at = target.blockPosition();
			String kind = random.nextFloat() < (Earthquakes.mountainous(level, at) ? Earthquakes.MOUNTAINS : Earthquakes.ELSEWHERE)
				? "quake" : suits(level, at, random);
			// (medieval picks) now and then one of the great ones, where the land holds it
			if (random.nextFloat() < GREAT_SHARE) {
				String great = greatSuits(level, target, random);
				if (great != null) {
					kind = great;
				}
			}
			FORECASTS.add(new Forecast(kind, at, level.getGameTime() + FORECAST_TICKS));
		}
	}

	/** (Stage 3) A disaster foretold: what, where, and when it comes. Court wizards, the almanac and the Traveller's
	 * Journal tell of it. */
	record Forecast(String kind, BlockPos at, long when) {
	}

	/** (Stage 3) How long before a disaster it's foretold (ticks); how many can be foretold at once; it comes about
	 * whoever is within this distance of where it was foretold then (or not at all). */
	static final long FORECAST_TICKS = 12000L;
	static final int MOST_FORECASTS = 3;
	static final double FORECAST_REACH = 400.0;
	/** (Stage 3) The almanac and the wizards foretell disasters within this distance. */
	public static final double FORETOLD_RANGE = 1200.0;
	private static final List<Forecast> FORECASTS = new ArrayList<>();
	/** (nd-signs) Forecasts whose signs have begun. */
	private static final Set<Forecast> SIGNED = new HashSet<>();

	/** (Testing) Something suited to where {@code p} stands is foretold there, coming in a minute. */
	static void foretellNow(ServerLevel level, ServerPlayer p) {
		BlockPos at = p.blockPosition();
		String kind = Earthquakes.mountainous(level, at) && level.getRandom().nextBoolean() ? "quake" : suits(level, at, level.getRandom());
		FORECASTS.add(new Forecast(kind, at, level.getGameTime() + 1200L));
	}

	/** Foretold disasters whose time has come. */
	private static void forecasts(ServerLevel level, long now) {
		for (java.util.Iterator<Forecast> it = FORECASTS.iterator(); it.hasNext(); ) {
			Forecast f = it.next();
			if (now < f.when()) {
				// (nd-signs) a little before it comes, the animals and the ground know
				if (f.when() - now <= Signs.LEAD && SIGNED.add(f) && !harvestMoon(level)) {
					Signs.before(level, f.at(), f.kind());
				}
				continue;
			}
			it.remove();
			SIGNED.remove(f);
			if (harvestMoon(level)) {
				continue;
			}
			ServerPlayer near = null;
			double best = FORECAST_REACH * FORECAST_REACH;
			for (ServerPlayer p : level.players()) {
				double d = p.blockPosition().distSqr(f.at());
				if (!p.isSpectator() && d < best) {
					best = d;
					near = p;
				}
			}
			if (near != null) {
				start(level, near, f.kind(), level.getRandom());
			}
		}
	}

	/**
	 * (Disasterpiece picks, w-bell) Whether a disaster of one of {@code kinds} (null: any) is foretold within {@code range}
	 * of (x, z), due within {@code lead} ticks.
	 */
	static boolean foretoldSoon(ServerLevel level, java.util.@Nullable Set<String> kinds, double x, double z, double range, long lead) {
		long now = level.getGameTime();
		for (Forecast f : FORECASTS) {
			double dx = f.at().getX() - x, dz = f.at().getZ() - z;
			if ((kinds == null || kinds.contains(f.kind())) && f.when() - now <= lead && dx * dx + dz * dz <= range * range) {
				return true;
			}
		}
		return false;
	}

	/** (w-bell) Whether a quake is shaking (or about to jolt) at (x, z). */
	static boolean shaking(double x, double z) {
		for (Calamity c : SERVER) {
			double dx = c.x - x, dz = c.z - z;
			if (c.kind == Calamity.QUAKE && c.age >= -Earthquakes.JOLT && dx * dx + dz * dz <= c.radius * c.radius) {
				return true;
			}
		}
		return false;
	}

	/** (w-bell) Whether a wildfire is burning within {@code range} of (x, z). */
	static boolean burning(double x, double z, double range) {
		for (Wildfire f : FIRES) {
			double dx = f.x - x, dz = f.z - z, r = range + f.reach;
			if (dx * dx + dz * dz <= r * r) {
				return true;
			}
		}
		return false;
	}

	/** (Stage 3) What's foretold within {@link #FORETOLD_RANGE} of {@code pos}, in words (empty: nothing). */
	public static List<Component> foretold(ServerLevel level, BlockPos pos) {
		List<Component> lines = new ArrayList<>();
		long now = level.getGameTime();
		for (Forecast f : FORECASTS) {
			if (f.at().distSqr(pos) > FORETOLD_RANGE * FORETOLD_RANGE) {
				continue;
			}
			long hours = Math.max(1L, Math.round((f.when() - now) / 1000.0));
			int blocks = (int)Math.round(Math.sqrt(f.at().distSqr(pos)));
			Component where = blocks < 64 ? Component.translatable("disaster.jaymoskingdoms.forecast.here")
				: Component.translatable("disaster.jaymoskingdoms.forecast.there", Storms.direction(pos.getX(), pos.getZ(), f.at().getX(), f.at().getZ()), blocks);
			lines.add(Component.translatable("disaster.jaymoskingdoms.forecast." + f.kind(), where, hours));
		}
		return lines;
	}

	/** (Stage 3) Tonight's moon. */
	static boolean bloodMoon(ServerLevel level) {
		com.jaymoskingdoms.Moons.Moon moon = com.jaymoskingdoms.Moons.now(level.getServer());
		return moon == com.jaymoskingdoms.Moons.Moon.BLOOD || moon == com.jaymoskingdoms.Moons.Moon.SUPER_BLOOD;
	}

	/** (Stage 3) A Harvest Moon is up: no disaster comes (stage 1's supercells wait too). */
	public static boolean harvestMoon(ServerLevel level) {
		return com.jaymoskingdoms.Moons.now(level.getServer()) == com.jaymoskingdoms.Moons.Moon.HARVEST;
	}

	/** What the land at {@code pos} brews: a sandstorm on sand, a blizzard in snow, a wildfire where it's dry, else hail. */
	static String suits(ServerLevel level, BlockPos pos, RandomSource random) {
		Biome biome = level.getBiome(pos).value();
		if (sandy(level, pos, random)) {
			return "sandstorm";
		}
		if (biome.hasPrecipitation() && biome.coldEnoughToSnow(pos, level.getSeaLevel())) {
			return "blizzard";
		}
		if (!biome.hasPrecipitation()) {
			return "wildfire";
		}
		return "hail";
	}

	/**
	 * (Medieval picks) One of the great disasters the land round {@code target} holds, or null: a volcano by a hot peak, a
	 * slide on snowy mountains, a tsunami or a hurricane on a coast.
	 */
	static @Nullable String greatSuits(ServerLevel level, ServerPlayer target, RandomSource random) {
		List<String> can = new ArrayList<>();
		if (Volcanoes.peakNear(level, target.blockPosition()) != null) {
			can.add("volcano");
		}
		if (Avalanches.snowyHills(level, target.blockPosition())) {
			can.add("avalanche");
		}
		if (Tsunamis.coastNear(level, target.blockPosition()) != null) {
			can.add("tsunami");
			can.add("hurricane");
		}
		return can.isEmpty() ? null : can.get(random.nextInt(can.size()));
	}

	/** Starts a {@code kind} ({@code sandstorm}, {@code blizzard}, {@code wildfire}, {@code flood}, {@code hail}; and the
	 * great ones, {@code volcano}, {@code tsunami}, {@code hurricane}, {@code avalanche}) by {@code target}. Whether it
	 * could (a flood needs water near, a wildfire needs block damage on). */
	static boolean start(ServerLevel level, ServerPlayer target, String kind, RandomSource random) {
		switch (kind) {
			case "volcano" -> {
				return Volcanoes.wakeNear(level, target.blockPosition(), 0, false);
			}
			case "tsunami" -> {
				return Tsunamis.toward(level, target.blockPosition(), 0, 1);
			}
			case "hurricane" -> {
				return Hurricanes.start(level, target.position(), 0) != null;
			}
			case "avalanche" -> {
				return Avalanches.near(level, target, 0, random);
			}
			case "quake" -> {
				Calamity c = Earthquakes.start(level, target.position(), 0, random);
				if (c != null) {
					com.jaymoskingdoms.DisasterRelief.struck(level, c.x, c.z, c.radius, "quake", Earthquakes.magnitude(c));
				}
				return c != null;
			}
			case "sandstorm" -> {
				return land(level, target.position(), Calamity.SANDSTORM, random) != null;
			}
			case "blizzard" -> {
				return land(level, target.position(), Calamity.BLIZZARD, random) != null;
			}
			case "wildfire" -> {
				return wildfire(level, target.position(), random);
			}
			case "flood" -> {
				return flood(level, target.blockPosition(), random, 0);
			}
			default -> {
				// a thunderstorm comes in upwind, carrying hail
				Storm s = Storms.form(level, target.position(), Storm.THUNDER, random, true);
				HAIL_ROLLED.put(s.id, true);
				return true;
			}
		}
	}

	private static @Nullable ServerPlayer someone(ServerLevel level, RandomSource random) {
		List<ServerPlayer> players = level.players().stream().filter(p -> !p.isSpectator()).toList();
		return players.isEmpty() ? null : players.get(random.nextInt(players.size()));
	}

	/** Most of the ground round {@code pos} is sand. */
	private static boolean sandy(ServerLevel level, BlockPos pos, RandomSource random) {
		int sand = 0;
		for (int i = 0; i < 7; i++) {
			BlockPos at = i == 0 ? pos : pos.offset(random.nextInt(33) - 16, 0, random.nextInt(33) - 16);
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at).below();
			if (level.getBlockState(top).is(BlockTags.SAND)) {
				sand++;
			}
		}
		return sand >= 4;
	}

	/** A sandstorm or blizzard rolls in over {@code near} from upwind: (nd-tiers) wider, longer, faster and harder by its
	 * magnitude. */
	private static @Nullable Calamity land(ServerLevel level, Vec3 near, int kind, RandomSource random) {
		if (SERVER.size() >= MOST) {
			return null;
		}
		int m = Magnitude.roll(level, random, Magnitude.MINOR);
		double wx = Math.cos(Storms.windAngle), wz = Math.sin(Storms.windAngle);
		float radius = Mth.lerp(random.nextFloat(), LAND_RADIUS_MIN, LAND_RADIUS_MAX) * Magnitude.size(m);
		double back = radius * 0.5;
		float speed = Storms.windSpeed * LAND_DRIFT * Magnitude.speed(m);
		Calamity c = new Calamity(Storms.nextId(), kind, near.x - wx * back, near.z - wz * back, wx * speed, wz * speed, radius, 0,
			Math.round(Mth.nextInt(random, LAND_LIFE_MIN, LAND_LIFE_MAX) * Magnitude.length(m)), -1).magnitude(m);
		SERVER.add(c);
		news(level, c.x, c.z, "disaster.jaymoskingdoms." + Calamity.NAMES[kind]);
		com.jaymoskingdoms.DisasterRelief.struck(level, near.x, near.z, radius, Calamity.NAMES[kind], m);
		return c;
	}

	/** (nd-tiers) The strongest {@code kind} over (x, z) (server), or null. */
	static @Nullable Calamity strongest(int kind, double x, double z) {
		Calamity best = null;
		for (Calamity c : SERVER) {
			if (c.kind == kind && c.over(x, z) > 0.05F && (best == null || c.magnitude > best.magnitude)) {
				best = c;
			}
		}
		return best;
	}

	private static int magnitudeOver(int kind, double x, double z) {
		Calamity c = strongest(kind, x, z);
		return c == null ? Magnitude.MODERATE : c.magnitude;
	}

	/** Players near (x, z) hear of it ({@code key} takes the direction it lies in). */
	private static void news(ServerLevel level, double x, double z, String key) {
		// (no words in chat: whoever's by a player cries it, the way it lies from them; alone, they have what they see)
		java.util.List<ServerPlayer> near = level.players().stream().filter(p -> p.position().distanceToSqr(x, p.getY(), z) < NEWS_RANGE * NEWS_RANGE).toList();
		com.jaymoskingdoms.Heard.remark(level, near, p -> Component.translatable("heard." + key.substring(key.indexOf('.') + 1), Storms.direction(p.getX(), p.getZ(), x, z)),
			com.jaymoskingdoms.Speech.RED);
	}

	private static @Nullable Storm storm(int id) {
		for (Storm s : Storms.SERVER) {
			if (s.id == id) {
				return s;
			}
		}
		return null;
	}

	/** A thunderstorm over someone, built up, may let down hail (once); one sent in for hail always does. */
	private static void hailFromStorms(ServerLevel level, RandomSource random) {
		HAIL_ROLLED.keySet().removeIf(id -> storm(id) == null);
		for (Storm s : Storms.SERVER) {
			if (s.kind == Storm.RAIN || s.strength() < 0.8F || Boolean.FALSE.equals(HAIL_ROLLED.get(s.id))) {
				continue;
			}
			boolean over = false;
			for (ServerPlayer p : level.players()) {
				if (s.over(p.getX(), p.getZ()) > 0.5F) {
					over = true;
					break;
				}
			}
			if (!over) {
				continue;
			}
			boolean sent = Boolean.TRUE.equals(HAIL_ROLLED.get(s.id));
			HAIL_ROLLED.put(s.id, false);
			float odds = s.kind == Storm.SUPERCELL ? HAIL_SUPERCELL : HAIL_THUNDER;
			if ((sent || random.nextFloat() < odds) && SERVER.size() < MOST) {
				// (nd-tiers) a supercell's is the worse; the great ones come down as stones (nd-hailhelm)
				int m = Magnitude.roll(level, random, s.kind == Storm.SUPERCELL ? Magnitude.MODERATE : Magnitude.MINOR);
				SERVER.add(new Calamity(Storms.nextId(), Calamity.HAIL, s.x, s.z, s.vx, s.vz, Math.min(s.radius, s.radius * HAIL_SHARE * Magnitude.size(m)), 0,
					Math.round(Mth.nextInt(random, HAIL_LIFE_MIN, HAIL_LIFE_MAX) * Magnitude.length(m)), s.id).magnitude(m));
				news(level, s.x, s.z, "disaster.jaymoskingdoms.hail");
				com.jaymoskingdoms.DisasterRelief.struck(level, s.x, s.z, s.radius, "hail", m);
			}
		}
	}

	/** What a sandstorm, blizzard or hail does to {@code p} and the ground round them. */
	private static void weather(ServerLevel level, ServerPlayer p, RandomSource random, long now, boolean damage) {
		double x = p.getX(), z = p.getZ();
		float sand = cover(level, Calamity.SANDSTORM, x, z), snow = cover(level, Calamity.BLIZZARD, x, z), hail = cover(level, Calamity.HAIL, x, z);
		if (sand <= 0.05F && snow <= 0.05F && hail <= 0.05F) {
			return;
		}
		boolean open = level.canSeeSky(BlockPos.containing(p.getEyePosition())) && !p.isCreative();
		// (nd-tiers) how strong each is here
		float sandHarm = sand > 0.05F ? Magnitude.harm(magnitudeOver(Calamity.SANDSTORM, x, z)) : 1.0F;
		float snowHarm = snow > 0.05F ? Magnitude.harm(magnitudeOver(Calamity.BLIZZARD, x, z)) : 1.0F;
		int hailM = hail > 0.05F ? magnitudeOver(Calamity.HAIL, x, z) : Magnitude.MINOR;
		if (sand > 0.3F && open && now % 2 == 0 && !p.getAbilities().flying) {
			double push = SAND_PUSH * 2.0 * sand * sandHarm;
			p.push(Math.cos(Storms.windAngle) * push, 0.0, Math.sin(Storms.windAngle) * push);
			p.syncVelocity = true;
		}
		if (snow > 0.3F) {
			if (now % 20 == 0) {
				warmth(level, p);
			}
			if (open && p.canFreeze() && !WARM.contains(p.getUUID())) {
				int add = Math.round((FREEZE_ADD + (now % 2 == 0 ? 1 : 0)) * snowHarm);
				p.setTicksFrozen(Math.min(p.getTicksRequiredToFreeze(), p.getTicksFrozen() + add));
			}
			// (nd-chains) a strong blizzard may let a slope go above them
			if (damage && magnitudeOver(Calamity.BLIZZARD, x, z) >= AVALANCHE_FROM && random.nextFloat() < AVALANCHE_CHANCE * snow) {
				Avalanches.near(level, p, magnitudeOver(Calamity.BLIZZARD, x, z) - 1, random);
			}
		}
		if (hail > 0.4F && open && now % 10 == 0 && random.nextFloat() < HAIL_STING * hail * Math.min(2.0F, Magnitude.harm(hailM))) {
			boolean giant = hailM >= GIANT_HAIL;
			ItemStack helmet = p.getItemBySlot(EquipmentSlot.HEAD);
			if (helmet.isEmpty()) {
				DamageSource source = new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(HAIL));
				p.hurtServer(level, source, giant ? GIANT_DAMAGE : HAIL_DAMAGE * Magnitude.harm(hailM));
				if (giant) {
					level.playSound(null, p.blockPosition().above(), SoundEvents.STONE_HIT, SoundSource.WEATHER, 1.0F, 0.6F);
				}
			} else {
				// (nd-hailhelm) any helmet turns it; a great stone rings off it and dents it
				level.playSound(null, p.blockPosition().above(), giant ? SoundEvents.ANVIL_LAND : SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.WEATHER,
					giant ? 0.35F : 0.6F, giant ? 1.8F : 1.6F);
				if (giant && helmet.isDamageableItem()) {
					helmet.hurtAndBreak(GIANT_HELMET_WEAR, p, EquipmentSlot.HEAD);
				}
			}
		}
		if (hail > 0.4F && hailM >= GIANT_HAIL && now % 20 == 0) {
			giantHail(level, p, random, hail);
		}
		if (!damage) {
			return;
		}
		if (sand > 0.3F && random.nextFloat() < PILE_CHANCE * sand) {
			pile(level, p.blockPosition(), random, Calamity.SANDSTORM);
		}
		if (snow > 0.3F && random.nextFloat() < PILE_CHANCE * snow) {
			pile(level, p.blockPosition(), random, Calamity.BLIZZARD);
		}
		if (hail > 0.4F) {
			batter(level, p.blockPosition(), random);
			if (hailM >= GIANT_HAIL) {
				batter(level, p.blockPosition(), random);
			}
		}
	}

	/** (nd-hailhelm) Great hailstones strike the bareheaded creatures out in the open round {@code p}, and the ground
	 * puffs where they land. */
	private static void giantHail(ServerLevel level, ServerPlayer p, RandomSource random, float hail) {
		DamageSource source = new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(HAIL));
		for (net.minecraft.world.entity.LivingEntity e : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
			p.getBoundingBox().inflate(24.0, 8.0, 24.0), e -> e != p && e.isAlive() && !(e instanceof ServerPlayer))) {
			if (random.nextFloat() < 0.25F * hail && level.canSeeSky(BlockPos.containing(e.getEyePosition()))
				&& e.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
				e.hurtServer(level, source, GIANT_DAMAGE * 0.6F);
			}
		}
		for (int i = 0; i < 3; i++) {
			int x = p.getBlockX() + random.nextInt(25) - 12, z = p.getBlockZ() + random.nextInt(25) - 12;
			if (!com.jaymoskingdoms.Loaded.made(level, x, z)) {
				continue;
			}
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_ICE.defaultBlockState()),
				x + 0.5, y + 0.1, z + 0.5, 6, 0.2, 0.05, 0.2, 0.1);
			level.playSound(null, x + 0.5, y, z + 0.5, SoundEvents.GLASS_HIT, SoundSource.WEATHER, 0.7F, 0.5F);
			// (Disasterpiece picks, n-chaser) now and then one lies there whole, for the storm-chaser
			if (random.nextFloat() < GREAT_HAILSTONE) {
				net.minecraft.world.entity.item.ItemEntity stone = new net.minecraft.world.entity.item.ItemEntity(level, x + 0.5, y + 0.2, z + 0.5,
					new net.minecraft.world.item.ItemStack(Disasters.HAILSTONE));
				stone.setDeltaMovement(0.0, 0.1, 0.0);
				level.addFreshEntity(stone);
			}
		}
	}

	/** Whether a fire, campfire or lava is close by {@code p}. */
	private static void warmth(ServerLevel level, ServerPlayer p) {
		BlockPos at = p.blockPosition();
		boolean warm = BlockPos.betweenClosedStream(at.offset(-WARM_RANGE, -2, -WARM_RANGE), at.offset(WARM_RANGE, 2, WARM_RANGE))
			.anyMatch(q -> {
				BlockState s = level.getBlockState(q);
				return s.is(BlockTags.FIRE) || s.is(BlockTags.CAMPFIRES) || s.is(Blocks.LAVA);
			});
		if (warm) {
			WARM.add(p.getUUID());
		} else {
			WARM.remove(p.getUUID());
		}
	}

	/** A layer of sand (on sand-coloured ground, red sand on red) or snow settles somewhere near {@code near}. */
	private static void pile(ServerLevel level, BlockPos near, RandomSource random, int kind) {
		int x = near.getX() + random.nextInt(PILE_RANGE * 2 + 1) - PILE_RANGE, z = near.getZ() + random.nextInt(PILE_RANGE * 2 + 1) - PILE_RANGE;
		BlockPos column = new BlockPos(x, near.getY(), z);
		if (!com.jaymoskingdoms.Loaded.made(level, column) || cover(level, kind, x + 0.5, z + 0.5) < 0.3F) {
			return;
		}
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
		BlockState here = level.getBlockState(top);
		BlockState under = level.getBlockState(top.below());
		Block layer;
		int deepest;
		if (kind == Calamity.SANDSTORM) {
			layer = under.is(Blocks.RED_SAND) || under.is(Disasters.RED_SAND_LAYER) || under.is(Blocks.TERRACOTTA)
				|| under.is(BlockTags.TERRACOTTA) ? Disasters.RED_SAND_LAYER : Disasters.SAND_LAYER;
			deepest = SAND_DEEPEST;
		} else {
			if (!level.getBiome(top).value().coldEnoughToSnow(top, level.getSeaLevel())) {
				return;
			}
			layer = Blocks.SNOW;
			deepest = SNOW_DEEPEST;
		}
		if (here.is(layer)) {
			int layers = here.getValue(SnowLayerBlock.LAYERS);
			if (layers < deepest) {
				level.setBlock(top, here.setValue(SnowLayerBlock.LAYERS, layers + 1), Block.UPDATE_ALL);
			}
			return;
		}
		// on top of the layer below, if it's a part-filled one of these
		if (under.is(layer)) {
			int layers = under.getValue(SnowLayerBlock.LAYERS);
			if (layers < deepest) {
				level.setBlock(top.below(), under.setValue(SnowLayerBlock.LAYERS, layers + 1), Block.UPDATE_ALL);
			}
			return;
		}
		BlockState fresh = layer.defaultBlockState();
		if ((here.isAir() || here.is(BlockTags.REPLACEABLE) && !here.is(Blocks.WATER)) && here.getFluidState().isEmpty()
			&& fresh.canSurvive(level, top)) {
			level.setBlock(top, fresh, Block.UPDATE_ALL);
		}
	}

	/** Hail on the open ground somewhere near {@code near}: glass may crack and break, crops get beaten down. */
	private static void batter(ServerLevel level, BlockPos near, RandomSource random) {
		int x = near.getX() + random.nextInt(65) - 32, z = near.getZ() + random.nextInt(65) - 32;
		BlockPos column = new BlockPos(x, near.getY(), z);
		if (!com.jaymoskingdoms.Loaded.made(level, column) || cover(level, Calamity.HAIL, x + 0.5, z + 0.5) < 0.4F) {
			return;
		}
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);
		BlockState plant = level.getBlockState(top);
		if (plant.is(BlockTags.CROPS) && random.nextFloat() < HAIL_CROP) {
			level.destroyBlock(top, true);
			return;
		}
		BlockState roof = level.getBlockState(top.below());
		if ((roof.is(ConventionalBlockTags.GLASS_BLOCKS) || roof.is(ConventionalBlockTags.GLASS_PANES)) && random.nextFloat() < HAIL_GLASS) {
			level.destroyBlock(top.below(), false);
		}
	}

	// ---- wildfires --------------------------------------------------------------------------------------------------

	/** Dry lightning strikes upwind of {@code near}, and a wildfire starts there. */
	private static boolean wildfire(ServerLevel level, Vec3 near, RandomSource random) {
		if (FIRES.size() >= MOST_FIRES || !level.getGameRules().get(Disasters.DISASTER_DAMAGE)) {
			return false;
		}
		double a = Storms.windAngle + Math.PI + (random.nextDouble() - 0.5) * 1.6;
		double d = Mth.lerp(random.nextDouble(), FIRE_MIN, FIRE_MAX);
		BlockPos column = BlockPos.containing(near.x + Math.cos(a) * d, near.y, near.z + Math.sin(a) * d);
		if (!com.jaymoskingdoms.Loaded.made(level, column)) {
			return false;
		}
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
		LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.EVENT);
		if (bolt != null) {
			bolt.setVisualOnly(true);
			bolt.snapTo(Vec3.atBottomCenterOf(top));
			level.addFreshEntity(bolt);
		}
		// (nd-tiers) a strong one burns longer, spreads faster and runs further
		int m = Magnitude.roll(level, random, Magnitude.MINOR);
		Wildfire fire = new Wildfire(top.getX() + 0.5, top.getZ() + 0.5, Math.round(Mth.nextInt(level.getRandom(), FIRE_LIFE_MIN, FIRE_LIFE_MAX)
			* Magnitude.length(m)), Math.max(1, Math.round(FIRE_SPREAD * Magnitude.speed(m))), FIRE_REACH * Magnitude.size(m));
		// it catches where the bolt struck, or on the dry grass close by
		for (int i = 0; i < 12 && fire.front.isEmpty(); i++) {
			BlockPos at = i == 0 ? top : level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				top.offset(random.nextInt(9) - 4, 0, random.nextInt(9) - 4));
			fire.ignite(level, at);
		}
		if (fire.front.isEmpty()) {
			return false;
		}
		FIRES.add(fire);
		news(level, fire.x, fire.z, "disaster.jaymoskingdoms.wildfire");
		com.jaymoskingdoms.DisasterRelief.struck(level, fire.x, fire.z, fire.reach, "wildfire", m);
		return true;
	}

	/** (nd-chains) A fire catches at {@code at} (a great star's landing, a volcano's burning cloud) and runs as a wildfire
	 * of {@code m}. Whether it caught. */
	static boolean wildfireAt(ServerLevel level, BlockPos at, int m, RandomSource random) {
		if (FIRES.size() >= MOST_FIRES || !level.getGameRules().get(Disasters.DISASTER_DAMAGE)) {
			return false;
		}
		Wildfire fire = new Wildfire(at.getX() + 0.5, at.getZ() + 0.5, Math.round(Mth.nextInt(random, FIRE_LIFE_MIN, FIRE_LIFE_MAX) * Magnitude.length(m)),
			Math.max(1, Math.round(FIRE_SPREAD * Magnitude.speed(m))), FIRE_REACH * Magnitude.size(m));
		for (int i = 0; i < 16 && fire.front.size() < 3; i++) {
			BlockPos column = at.offset(random.nextInt(13) - 6, 0, random.nextInt(13) - 6);
			if (com.jaymoskingdoms.Loaded.made(level, column)) {
				fire.ignite(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column));
			}
		}
		if (fire.front.isEmpty()) {
			return false;
		}
		FIRES.add(fire);
		// a great disaster's own fire: no word in chat
		com.jaymoskingdoms.DisasterRelief.struck(level, fire.x, fire.z, fire.reach, "wildfire", m, true);
		return true;
	}

	/** A wildfire: a front of burning spots that keeps creeping downwind, lighting the dry grass ahead of it. */
	private static final class Wildfire {
		final double x, z;
		final int life;
		/** (nd-tiers) How many of its fires spread each time, how far it runs from where it began. */
		final int spread;
		final double reach;
		int age;
		/** Fire whirls it has thrown up. */
		int whirls;
		final ArrayDeque<BlockPos> front = new ArrayDeque<>();

		Wildfire(double x, double z, int life, int spread, double reach) {
			this.x = x;
			this.z = z;
			this.life = life;
			this.spread = spread;
			this.reach = reach;
		}

		boolean near(BlockPos pos, double range) {
			for (BlockPos f : front) {
				if (f.closerThan(pos, range)) {
					return true;
				}
			}
			return false;
		}

		/** Sets fire at {@code pos} if it can burn there (grass, plants, wood underfoot). */
		boolean ignite(ServerLevel level, BlockPos pos) {
			BlockState here = level.getBlockState(pos);
			if (!(here.isAir() || here.is(BlockTags.REPLACEABLE)) || !here.getFluidState().isEmpty() || level.isRainingAt(pos)) {
				return false;
			}
			BlockState under = level.getBlockState(pos.below());
			if (!under.is(BlockTags.DIRT) && !under.ignitedByLava()) {
				return false;
			}
			BlockState fire = BaseFireBlock.getState(level, pos);
			if (!fire.canSurvive(level, pos)) {
				return false;
			}
			level.setBlock(pos, fire, Block.UPDATE_ALL);
			front.addLast(pos.immutable());
			while (front.size() > FIRE_FRONT) {
				front.removeFirst();
			}
			return true;
		}

		/** One tick; false when it's burnt out. */
		boolean tick(ServerLevel level, RandomSource random, long now, boolean damage) {
			if (++age >= life || front.isEmpty() || !damage) {
				return false;
			}
			if (now % FIRE_SPREAD_EVERY == 0) {
				List<BlockPos> from = new ArrayList<>(front);
				double wx = Math.cos(Storms.windAngle), wz = Math.sin(Storms.windAngle);
				for (int i = 0; i < spread; i++) {
					BlockPos f = from.get(random.nextInt(from.size()));
					double ahead = 1.0 + random.nextDouble() * 3.0, side = (random.nextDouble() - 0.5) * 5.0;
					double nx = f.getX() + 0.5 + wx * ahead - wz * side, nz = f.getZ() + 0.5 + wz * ahead + wx * side;
					if ((nx - x) * (nx - x) + (nz - z) * (nz - z) > reach * reach) {
						continue;
					}
					BlockPos column = BlockPos.containing(nx, f.getY(), nz);
					if (com.jaymoskingdoms.Loaded.made(level, column)) {
						ignite(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column));
					}
				}
			}
			if (now % 20 == 0) {
				// tall smoke over it, seen from far off
				int puffs = 0;
				for (BlockPos f : front) {
					if (puffs >= 6) {
						break;
					}
					if (random.nextInt(4) == 0) {
						level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, f.getX() + 0.5, f.getY() + 0.5, f.getZ() + 0.5, 2, 0.6, 0.3, 0.6, 0.01);
						puffs++;
					}
				}
				front.removeIf(f -> com.jaymoskingdoms.Loaded.made(level, f) && !level.getBlockState(f).is(BlockTags.FIRE) && random.nextInt(3) == 0);
				// a great fire in a strong wind throws up a whirl of flame off its front
				if (front.size() >= WHIRL_FRONT && whirls < WHIRLS_MOST && Storms.windStrength() >= WHIRL_WIND && random.nextInt(WHIRL_ODDS) == 0) {
					BlockPos at = new ArrayList<>(front).get(random.nextInt(front.size()));
					if (Tornadoes.fireWhirl(level, at.getX() + 0.5, at.getZ() + 0.5, random) != null) {
						whirls++;
					}
				}
			}
			return true;
		}
	}

	// ---- floods -----------------------------------------------------------------------------------------------------

	/** Tallies the rain on each player; after long enough, a flood near one may rise. */
	private static void rain(ServerLevel level, RandomSource random) {
		Set<UUID> here = new HashSet<>();
		for (ServerPlayer p : level.players()) {
			here.add(p.getUUID());
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, p.blockPosition());
			int rained = RAINED.getOrDefault(p.getUUID(), 0);
			rained = level.isRainingAt(top) ? rained + ROLL_TICKS : Math.max(0, rained - ROLL_TICKS * 2);
			if (rained >= RAIN_BEFORE_FLOOD && random.nextFloat() < FLOOD_CHANCE && level.getGameRules().get(Disasters.DISASTER_DAYS) > 0
				&& flood(level, p.blockPosition(), random, 0)) {
				rained = 0;
			}
			RAINED.put(p.getUUID(), rained);
		}
		RAINED.keySet().retainAll(here);
	}

	/** The river, lake or sea nearest {@code near} rises, as strong as {@code m} ({@link Magnitude}; 0: by chance).
	 * Whether there was one. */
	static boolean flood(ServerLevel level, BlockPos near, RandomSource random, int m) {
		return flood(level, near, random, m, false);
	}

	/** The same, {@code quiet}: no word in chat (a hurricane's landfall, the world's ending; the news board carries it). */
	static boolean flood(ServerLevel level, BlockPos near, RandomSource random, int m, boolean quiet) {
		if (FLOODS.size() >= MOST_FLOODS) {
			return false;
		}
		if (m <= 0) {
			m = Magnitude.roll(level, random, Magnitude.MINOR);
		}
		for (Flood f : FLOODS) {
			if (f.center.closerThan(near, f.radius * 2.0)) {
				return false;
			}
		}
		// the water's surface: the most common height among the water columns round about
		Map<Integer, List<BlockPos>> byHeight = new HashMap<>();
		for (int i = 0; i < 500; i++) {
			BlockPos column = near.offset(random.nextInt(FLOOD_LOOK * 2 + 1) - FLOOD_LOOK, 0, random.nextInt(FLOOD_LOOK * 2 + 1) - FLOOD_LOOK);
			if (!com.jaymoskingdoms.Loaded.made(level, column)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column).below();
			if (level.getFluidState(top).isSourceOfType(net.minecraft.world.level.material.Fluids.WATER)
				&& top.getY() >= level.getSeaLevel() - 3 && top.getY() <= level.getSeaLevel() + 48) {
				byHeight.computeIfAbsent(top.getY(), y -> new ArrayList<>()).add(top);
			}
		}
		List<BlockPos> best = null;
		for (List<BlockPos> l : byHeight.values()) {
			if (best == null || l.size() > best.size()) {
				best = l;
			}
		}
		if (best == null || best.size() < FLOOD_WATER) {
			return false;
		}
		BlockPos center = best.get(0);
		double bestD = Double.MAX_VALUE;
		for (BlockPos b : best) {
			double d = b.distSqr(near);
			if (d < bestD) {
				bestD = d;
				center = b;
			}
		}
		Flood flood = new Flood(center, level.getGameRules().get(Disasters.DISASTER_DAMAGE), m);
		FLOODS.add(flood);
		if (!quiet) {
			news(level, center.getX(), center.getZ(), "disaster.jaymoskingdoms.flood");
		}
		com.jaymoskingdoms.DisasterRelief.struck(level, center.getX(), center.getZ(), flood.radius + 20.0, "flood", m, quiet);
		return true;
	}

	/**
	 * A flood: the water at {@link #center}'s height rises {@link #FLOOD_RISE} blocks, a layer at a time, over the low
	 * ground connected to it, stands a while, then drains away (every block it put down taken back out, last first).
	 */
	private static final class Flood {
		final BlockPos center;
		final boolean damage;
		/** (nd-tiers) How many blocks it rises, how far it spreads, the most blocks it puts down, by its magnitude. */
		final int rise, radius, most;
		/** The blocks it has put down (in order), and the next layer's still to put down. */
		final List<BlockPos> placed = new ArrayList<>();
		final ArrayDeque<BlockPos> pending = new ArrayDeque<>();
		/** The layer it's filling (1..{@link #FLOOD_RISE}), and the last layer's blocks (where the next one starts). */
		int layer;
		List<BlockPos> last = new ArrayList<>();
		int hold = FLOOD_HOLD;
		boolean draining;

		Flood(BlockPos center, boolean damage, int m) {
			this.center = center.immutable();
			this.damage = damage;
			this.rise = Mth.clamp(Math.round(FLOOD_RISE * Magnitude.size(m)), 1, 6);
			this.radius = Math.round(FLOOD_RADIUS * Math.min(1.6F, Magnitude.size(m)));
			this.most = Math.round(FLOOD_MOST * Magnitude.size(m));
		}

		/** One tick; false when it has drained. */
		boolean tick(ServerLevel level) {
			if (draining) {
				for (int i = 0; i < FLOOD_PER_TICK && !placed.isEmpty(); i++) {
					drain(level, placed.remove(placed.size() - 1));
				}
				return !placed.isEmpty();
			}
			if (pending.isEmpty()) {
				if (layer < rise && placed.size() < most) {
					nextLayer(level);
				}
				if (pending.isEmpty() && --hold <= 0) {
					draining = true;
				}
				return true;
			}
			for (int i = 0; i < FLOOD_PER_TICK && !pending.isEmpty(); i++) {
				BlockPos pos = pending.removeFirst();
				if (!com.jaymoskingdoms.Loaded.made(level, pos) || !floodable(level, pos)) {
					continue;
				}
				if (!level.getBlockState(pos).isAir()) {
					level.destroyBlock(pos, true);
				}
				level.setBlock(pos, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
				placed.add(pos);
				if (i == 0 && level.getRandom().nextInt(6) == 0) {
					level.playSound(null, pos, SoundEvents.WATER_AMBIENT, SoundSource.BLOCKS, 0.8F, 0.8F);
				}
			}
			return true;
		}

		/** The next layer: every open spot one up from the water, spreading over the flat ground beside it. */
		private void nextLayer(ServerLevel level) {
			layer++;
			int y = center.getY() + layer;
			ArrayDeque<BlockPos> open = new ArrayDeque<>();
			Set<BlockPos> seen = new HashSet<>();
			List<BlockPos> seeds = new ArrayList<>();
			if (layer == 1) {
				// the water's own surface, round about
				for (int dx = -radius; dx <= radius; dx += 1) {
					for (int dz = -radius; dz <= radius; dz += 1) {
						if (dx * dx + dz * dz > radius * radius) {
							continue;
						}
						BlockPos below = new BlockPos(center.getX() + dx, center.getY(), center.getZ() + dz);
						if (com.jaymoskingdoms.Loaded.made(level, below) && level.getFluidState(below).is(FluidTags.WATER)) {
							seeds.add(below.above());
						}
					}
				}
			} else {
				for (BlockPos p : last) {
					seeds.add(p.above());
				}
			}
			for (BlockPos s : seeds) {
				if (seen.add(s)) {
					open.add(s);
				}
			}
			List<BlockPos> fill = new ArrayList<>();
			while (!open.isEmpty() && placed.size() + fill.size() < most) {
				BlockPos p = open.removeFirst();
				if (!com.jaymoskingdoms.Loaded.made(level, p) || !floodable(level, p) || !held(level, p.below())) {
					continue;
				}
				fill.add(p);
				for (Direction d : Direction.Plane.HORIZONTAL) {
					BlockPos n = p.relative(d);
					int dx = n.getX() - center.getX(), dz = n.getZ() - center.getZ();
					if (dx * dx + dz * dz <= radius * radius && n.getY() == y && seen.add(n)) {
						open.add(n);
					}
				}
			}
			pending.addAll(fill);
			last = fill;
		}

		/** Water may go here: air, or (if disasters may break things) grass, flowers and crops. */
		private boolean floodable(ServerLevel level, BlockPos pos) {
			BlockState s = level.getBlockState(pos);
			if (s.isAir()) {
				return true;
			}
			return damage && s.getFluidState().isEmpty() && (s.is(BlockTags.REPLACEABLE) || s.is(BlockTags.CROPS)
				|| s.is(BlockTags.SMALL_FLOWERS)) && !s.is(BlockTags.FIRE);
		}

		/** What's under {@code pos} holds water up: water, or a solid top. */
		private static boolean held(ServerLevel level, BlockPos pos) {
			return level.getFluidState(pos).is(FluidTags.WATER) || level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP);
		}

		private static void drain(ServerLevel level, BlockPos pos) {
			if (level.getBlockState(pos).is(Blocks.WATER)) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
		}

		/** Everything it put down goes, at once (the server's stopping, or an op cleared the skies). */
		void drainAll(ServerLevel level) {
			pending.clear();
			for (int i = placed.size() - 1; i >= 0; i--) {
				drain(level, placed.get(i));
			}
			placed.clear();
		}
	}

	// ---- the network ------------------------------------------------------------------------------------------------

	/** Server → client: every sandstorm, blizzard and hail shower in the Overworld, a few times a second. */
	public record Sync(List<Calamity> calamities) implements CustomPacketPayload {
		public static final Type<Sync> TYPE = new Type<>(JaymosKingdoms.id("calamities"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.calamities.size());
				for (Calamity c : p.calamities) {
					c.write(buf);
				}
			},
			buf -> {
				int n = buf.readVarInt();
				List<Calamity> list = new ArrayList<>(n);
				for (int i = 0; i < n; i++) {
					list.add(Calamity.read(buf));
				}
				return new Sync(list);
			});

		@Override
		public Type<Sync> type() {
			return TYPE;
		}
	}
}
