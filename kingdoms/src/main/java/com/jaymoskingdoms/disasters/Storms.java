package com.jaymoskingdoms.disasters;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.6.12) Storm fronts. Now and then a storm cell forms a long way off, upwind of someone, and drifts across the land
 * with the wind: rain and thunder fall only under it (a mixin on {@link Level}'s weather asks {@link #cover}), and its
 * lightning strikes only there. Every few days ({@link Disasters#DISASTER_DAYS}) the cell is a supercell, and as it
 * nears people it can put down a {@link Tornado}. In a dry land it's a dust devil instead.
 *
 * <p>With {@link Disasters#WEATHER_FRONTS} on (the default) these cells are all the weather there is: vanilla's world-wide
 * rain, snow and thunder fall only under a cell ({@code LevelWeatherMixin}, {@code ServerLevelFrontsMixin}). Vanilla's weather clock
 * still runs, and the seasons still stretch it (Kitchen's {@code SeasonalWeather}), but a spell of its rain now means a
 * wet spell ({@link #WET_SPELL}): cells form far more often while it lasts, and mostly thunderstorms while it thunders. Rain
 * comes in from upwind, so a clear sky overhead is really clear, and a storm can be watched coming.
 *
 * <p>The cells live only in memory: after a restart the sky is clear of them.
 */
public final class Storms {
	/** How often we think about forming a cell (ticks). */
	static final int ROLL_TICKS = 200;
	/** On average, an ordinary storm cell this often (days), near someone. */
	static final double RAIN_CELL_DAYS = 1.5;
	/** Where a cell forms: this far upwind of the one it's for, give or take {@link #SPAWN_JITTER} across the wind. */
	static final double SPAWN_DISTANCE = 300.0, SPAWN_JITTER = 70.0;
	/** A dust devil forms this far from the one it's for. */
	static final double DEVIL_MIN = 40.0, DEVIL_MAX = 70.0;
	/** Cells' radii (rain, thunder, supercell). */
	static final float[] RADIUS_MIN = {70.0F, 80.0F, 110.0F}, RADIUS_MAX = {110.0F, 130.0F, 170.0F};
	/** How long a cell takes to gather (and to break up) (ticks). */
	static final int GATHER_TICKS = 1200;
	/** Rain fades out over this many blocks past a cell's edge. */
	static final double EDGE = 40.0;
	/** Lightning: one strike per this many ticks under a thunderstorm, and under a supercell. */
	static final int STRIKE_THUNDER = 140, STRIKE_SUPERCELL = 60;
	/** (0.7.120) A storm's bolt lights a fire only this often, and then only where it struck (no sparks around it, and
	 * none from its after-flashes): every bolt lighting five fires burnt whole forests down. */
	public static final float STRIKE_FIRE_CHANCE = 0.25F;
	/** The chance a storm's bolt that strikes sand leaves a fulgurite. */
	static final float FULGURITE = 0.5F;

	/** The entity tag a storm cell's bolts carry, so {@code LightningBoltMixin} tames their fire. */
	public static final String BOLT_TAG = "jaymoskingdoms.storm_bolt";
	/** A supercell puts down its tornado once it's this close to someone (and gathered); the chance each roll. */
	static final double TOUCHDOWN_NEAR = 170.0;
	static final float TOUCHDOWN_CHANCE = 0.3F;
	/** (0.7.2) Only this share of the supercells that come on their own can put down a tornado at all (the rest just
	 * storm): about one tornado every 60 days at the default {@link Disasters#DISASTER_DAYS}. */
	static final float TORNADO_SUPERCELLS = 0.1F;
	/** The odds a supercell's tornado is a monster. */
	static final float MONSTER_CHANCE = 0.2F;
	/** The wind's drift speed (blocks/tick) range, and how far its heading wanders per tick (radians). */
	static final float WIND_MIN = 0.045F, WIND_MAX = 0.08F, WIND_WANDER = 0.002F;
	/** Players hear about a forming supercell within this distance. */
	static final double NEWS_RANGE = 450.0;
	/** A downpour: the inner share of a cell's radius, once it is this gathered; every thunderstorm and supercell has one, and one rain cell in this many. */
	static final float DOWNPOUR_CORE = 0.5F, DOWNPOUR_GATHERED = 0.6F;
	static final int DOWNPOUR_RAIN_CELLS = 3;
	/** How many cells can be about at once. */
	static final int MOST = 4;
	/** With fronts only: during vanilla's rain, cells form this many times as often (an ordinary cell every few
	 * minutes, near someone, until the sky holds {@link #MOST}), and while it thunders this share of them are thunderstorms. */
	static final double WET_SPELL = 16.0;
	static final float WET_THUNDER = 0.85F;

	static final List<Storm> SERVER = new ArrayList<>();
	/** Solmere's own cells (rain and thunder only: no supercells, tornadoes or dust devils there). */
	static final List<Storm> SOLMERE_SERVER = new ArrayList<>();
	/** The Solmeri's homeworld (Jaymo's Powers'), which has its own storm cells under the same wind. */
	public static final ResourceKey<Level> SOLMERE = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("jaymospowers", "solmere"));
	/** The client's copy (set by the client from {@link StormNet.Sync}, moved on each tick). */
	public static volatile List<Storm> CLIENT = List.of();
	public static volatile List<Tornado> CLIENT_TORNADOES = List.of();
	public static volatile float clientWindAngle, clientWindSpeed;
	/** The client's rain and thunder where its camera is (eased), which the client's sky and rain use. */
	public static volatile float clientRain, clientThunder;
	/** The client's copy of {@link Disasters#WEATHER_FRONTS} ({@link StormNet.Sync}). */
	public static volatile boolean clientFronts = true;
	/** Rain falls on ground this much under a cell's cover. */
	public static final float RAINS = 0.3F;

	static float windAngle = 0.0F, windSpeed = 0.06F;

	/** How hard another world falling on this one pulls the wind its way (0 to 1), and which way that is (radians); on its last day ({@link LastDay}). The client's own too. */
	static float pull, pullAngle;
	public static volatile float clientPull;
	/** How fast the wind comes round to it (radians a tick, at the most). */
	private static final float TURNS = 0.01F;

	/** How hard another world pulls at the wind, as this side has it (0 to 1). */
	public static float pull(Level level) {
		return level.isClientSide() ? clientPull : pull;
	}

	/** (0.7.18) The server's wind: the way it blows toward (radians, toward (cos, sin) in x, z), and how hard, from none
	 * (its least) to 1 (its most). Ships' sails ask this. */
	public static float windAngle() {
		return windAngle;
	}

	/** The client's copy of {@link #windStrength}, 0..1. */
	public static float clientWindStrength() {
		return Mth.clamp((clientWindSpeed - WIND_MIN) / (WIND_MAX - WIND_MIN), 0.0F, 1.0F);
	}

	public static float windStrength() {
		return (windSpeed - WIND_MIN) / (WIND_MAX - WIND_MIN);
	}
	private static int nextId = 1;

	private Storms() {
	}

	static int nextId() {
		return nextId++;
	}

	static void clear() {
		SERVER.clear();
		SOLMERE_SERVER.clear();
		Tornadoes.clear();
	}

	// ---- both sides -----------------------------------------------------------------------------------------------

	/**
	 * Whether the cells are all the weather in {@code level}: the Overworld, with {@link Disasters#WEATHER_FRONTS} on (on the
	 * client, as the server last said). Then vanilla's own rain, snow and thunder don't fall there.
	 */
	public static boolean frontsOnly(Level level) {
		if (level.dimension() == SOLMERE) {
			// (Solmere has no weather of its own: its cells are all of it)
			return true;
		}
		if (level.dimension() != Level.OVERWORLD) {
			return false;
		}
		if (level instanceof ServerLevel server) {
			return Disasters.WEATHER_FRONTS != null && server.getGameRules().get(Disasters.WEATHER_FRONTS);
		}
		return clientFronts;
	}

	/** Whether {@code level} has storm cells: the Overworld and Solmere. */
	public static boolean stormy(Level level) {
		return level.dimension() == Level.OVERWORLD || level.dimension() == SOLMERE;
	}

	/** The cells over {@code level} (on the client, its copy, which is the cells of the world the player is in). */
	static List<Storm> cells(Level level) {
		if (level.isClientSide()) {
			return CLIENT;
		}
		return level.dimension() == SOLMERE ? SOLMERE_SERVER : SERVER;
	}

	/** How much of a storm cell lies over (x, z), 0..1 (on the client, its copy). The Overworld and Solmere. */
	public static float cover(Level level, double x, double z) {
		if (!stormy(level)) {
			return 0.0F;
		}
		List<Storm> storms = cells(level);
		float best = 0.0F;
		for (Storm s : storms) {
			best = Math.max(best, s.over(x, z));
		}
		return best;
	}

	/** How hard a downpour falls at (x, z), 0..1 ({@link Storm#downpour}; on the client, its copy). The Overworld only. */
	public static float downpour(Level level, double x, double z) {
		if (!stormy(level)) {
			return 0.0F;
		}
		List<Storm> storms = cells(level);
		float best = 0.0F;
		for (Storm s : storms) {
			best = Math.max(best, s.downpour(x, z));
		}
		return best;
	}

	/** How much thunder there is over (x, z), 0..1 (a thunderstorm's or supercell's cover). */
	public static float thunder(Level level, double x, double z) {
		if (!stormy(level)) {
			return 0.0F;
		}
		List<Storm> storms = cells(level);
		float best = 0.0F;
		for (Storm s : storms) {
			if (s.kind != Storm.RAIN) {
				best = Math.max(best, s.over(x, z));
			}
		}
		return best;
	}

	/** Whether a thunderstorm is right overhead at (x, z). Jaymo's Powers' Wind asks this (by reflection). */
	public static boolean thunderAt(Level level, double x, double z) {
		return thunder(level, x, z) > 0.6F;
	}

	// ---- the server ------------------------------------------------------------------------------------------------

	static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		RandomSource random = level.getRandom();
		long now = level.getGameTime();
		windAngle += (random.nextFloat() - 0.5F) * 2.0F * WIND_WANDER;
		if (pull > 0.0F) {
			double off = Math.IEEEremainder(pullAngle - windAngle, Math.PI * 2.0);
			windAngle += (float)Mth.clamp(off, -TURNS, TURNS);
		}
		windSpeed = Mth.clamp(windSpeed + (random.nextFloat() - 0.5F) * 0.0004F, WIND_MIN, WIND_MAX);
		if (now % ROLL_TICKS == 0) {
			roll(level, random);
		}
		for (Storm s : SERVER) {
			s.move();
			strike(level, s, random);
			if (s.kind == Storm.SUPERCELL && !s.spawned && now % 100 == 0 && s.strength() > 0.8F) {
				touchdown(level, s, random);
			}
		}
		SERVER.removeIf(s -> s.age >= s.life);
		Tornadoes.tick(level);
		if (now % 10 == 0) {
			StormNet.Sync sync = new StormNet.Sync(windAngle, windSpeed, pull, frontsOnly(level), List.copyOf(SERVER), List.copyOf(Tornadoes.SERVER));
			for (ServerPlayer player : level.players()) {
				ServerPlayNetworking.send(player, sync);
			}
		}
		if (now % 20 == 0) {
			Instruments.readBarometers(level);
		}
		ServerLevel solmere = server.getLevel(SOLMERE);
		if (solmere != null) {
			tickSolmere(solmere, now);
		}
	}

	/**
	 * Solmere's weather, under the same wind: ordinary rain cells and thunderstorms only, formed upwind of whoever is there
	 * about as often as the Overworld's (it has no weather clock, so no wet spells), striking as the Overworld's do.
	 */
	private static void tickSolmere(ServerLevel level, long now) {
		RandomSource random = level.getRandom();
		if (now % ROLL_TICKS == 0 && SOLMERE_SERVER.size() < MOST && !level.players().isEmpty()
			&& random.nextDouble() < ROLL_TICKS / (RAIN_CELL_DAYS * 24000.0)) {
			ServerPlayer target = someone(level, random);
			if (target != null && !dry(level, target.blockPosition())) {
				form(level, target.position(), random.nextFloat() < 0.4F ? Storm.THUNDER : Storm.RAIN, random, true);
			}
		}
		for (Storm s : SOLMERE_SERVER) {
			s.move();
			strike(level, s, random);
		}
		SOLMERE_SERVER.removeIf(s -> s.age >= s.life);
		if (now % 10 == 0) {
			StormNet.Sync sync = new StormNet.Sync(windAngle, windSpeed, 0.0F, true, List.copyOf(SOLMERE_SERVER), List.of());
			for (ServerPlayer player : level.players()) {
				ServerPlayNetworking.send(player, sync);
			}
		}
	}

	/** Maybe a cell forms: a supercell (or dust devil) every few days, an ordinary one more often. */
	private static void roll(ServerLevel level, RandomSource random) {
		if (SERVER.size() >= MOST || level.players().isEmpty()) {
			return;
		}
		int days = level.getGameRules().get(Disasters.DISASTER_DAYS);
		// (0.7.31) a Harvest Moon never brings one
		if (days > 0 && !Calamities.harvestMoon(level) && random.nextDouble() < ROLL_TICKS / (days * 24000.0)) {
			ServerPlayer target = someone(level, random);
			if (target != null) {
				if (dry(level, target.blockPosition())) {
					dustDevil(level, target.position(), random);
				} else {
					Storm cell = form(level, target.position(), Storm.SUPERCELL, random, true);
					// (0.7.2) most never put one down
					cell.spawned = random.nextFloat() >= TORNADO_SUPERCELLS;
				}
			}
			return;
		}
		// with fronts only, vanilla's rain is a wet spell: cells come far more often while it lasts
		boolean fronts = frontsOnly(level), wet = fronts && level.isRaining();
		double often = wet ? WET_SPELL : 1.0;
		if (random.nextDouble() < often * ROLL_TICKS / (RAIN_CELL_DAYS * 24000.0)) {
			ServerPlayer target = someone(level, random);
			if (target != null && !dry(level, target.blockPosition())) {
				float thunder = wet ? (level.isThundering() ? WET_THUNDER : 0.25F) : 0.6F;
				// (with fronts only every cell comes in from upwind, so the rain is seen coming, never out of a clear sky)
				form(level, target.position(), random.nextFloat() < thunder ? Storm.THUNDER : Storm.RAIN, random, fronts);
			}
		}
		// (0.7.513) the Deep Mother's omens: a thunderstorm finds one who turned from her
		ServerPlayer bait = com.jaymoskingdoms.player.faith.Turning.stormBait(level, random, ROLL_TICKS);
		if (bait != null && !dry(level, bait.blockPosition())) {
			form(level, bait.position(), Storm.THUNDER, random, true);
		}
	}

	private static @Nullable ServerPlayer someone(ServerLevel level, RandomSource random) {
		List<ServerPlayer> players = level.players().stream().filter(p -> !p.isSpectator()).toList();
		return players.isEmpty() ? null : players.get(random.nextInt(players.size()));
	}

	/** Whether no rain falls here (a desert, a savanna, badlands): dust devils, not storms. */
	static boolean dry(ServerLevel level, BlockPos pos) {
		return !level.getBiome(pos).value().hasPrecipitation();
	}

	/**
	 * A cell of {@code kind} forms {@link #SPAWN_DISTANCE} upwind of {@code near} (or right over it, for a test) and
	 * drifts toward it with the wind.
	 */
	static Storm form(ServerLevel level, Vec3 near, int kind, RandomSource random, boolean upwind) {
		double wx = Math.cos(windAngle), wz = Math.sin(windAngle);
		double across = (random.nextDouble() - 0.5) * 2.0 * SPAWN_JITTER;
		double back = upwind ? SPAWN_DISTANCE : 0.0;
		double x = near.x - wx * back - wz * across, z = near.z - wz * back + wx * across;
		float speed = windSpeed * (0.85F + random.nextFloat() * 0.3F);
		float radius = Mth.lerp(random.nextFloat(), RADIUS_MIN[kind], RADIUS_MAX[kind]);
		// long enough to cross the land it was made for and on past it
		int life = (int)((back * 2.0 + radius * 2.0) / speed) + GATHER_TICKS;
		Storm s = new Storm(nextId(), kind, x, z, wx * speed, wz * speed, radius, upwind ? 0 : GATHER_TICKS, life);
		cells(level).add(s);
		if (kind == Storm.SUPERCELL) {
			// (no words in chat: whoever's by a player sees it building and says so)
			java.util.List<ServerPlayer> saw = level.players().stream().filter(p -> p.position().distanceToSqr(x, p.getY(), z) < NEWS_RANGE * NEWS_RANGE).toList();
			com.jaymoskingdoms.Heard.remark(level, saw, p -> Component.translatable("heard.jaymoskingdoms.supercell", direction(p.getX(), p.getZ(), x, z)),
				com.jaymoskingdoms.Speech.RED);
		}
		return s;
	}

	/**
	 * A squall at sea ({@code SeaEvents}): a small, quick cell of rain (now and then thunder) racing before the wind from
	 * (x, z), on top of the usual cells. Null if the sky is already full.
	 */
	public static @Nullable Storm squall(ServerLevel level, double x, double z, float radius, int life, RandomSource random) {
		if (SERVER.size() >= MOST + 2) {
			return null;
		}
		double wx = Math.cos(windAngle), wz = Math.sin(windAngle);
		float speed = windSpeed * (2.5F + random.nextFloat());
		// it comes on fast: half gathered as it forms
		Storm s = new Storm(nextId(), random.nextFloat() < 0.3F ? Storm.THUNDER : Storm.RAIN, x, z, wx * speed, wz * speed, radius,
			GATHER_TICKS / 2, life + GATHER_TICKS / 2);
		SERVER.add(s);
		return s;
	}

	/**
	 * A thunderstorm gathering over (x, z) and staying there (a Storm Titan's fight, {@code titans.StormTitan}; a Wind
	 * user's Call the Storm, Jaymo's Powers' {@code WindCallStorm}): it comes on half gathered and doesn't drift. Null if
	 * the sky is already full, or the world has no storms.
	 */
	public static @Nullable Storm over(ServerLevel level, double x, double z, float radius, int life) {
		if (!stormy(level) || cells(level).size() >= MOST + 2) {
			return null;
		}
		Storm s = new Storm(nextId(), Storm.THUNDER, x, z, 0.0, 0.0, radius, GATHER_TICKS / 2, life + GATHER_TICKS / 2);
		cells(level).add(s);
		return s;
	}

	/** A dust devil forms a little way off from {@code near}, crossing the land with the wind. */
	static Tornado dustDevil(ServerLevel level, Vec3 near, RandomSource random) {
		double angle = random.nextDouble() * Math.PI * 2.0;
		double d = Mth.lerp(random.nextDouble(), DEVIL_MIN, DEVIL_MAX);
		return Tornadoes.spawn(level, Tornado.DUST_DEVIL, null, near.x + Math.cos(angle) * d, near.z + Math.sin(angle) * d, random);
	}

	/** The supercell, near enough to someone, may put down its tornado. */
	private static void touchdown(ServerLevel level, Storm s, RandomSource random) {
		boolean near = false;
		for (ServerPlayer p : level.players()) {
			if (p.position().distanceToSqr(s.x, p.getY(), s.z) < TOUCHDOWN_NEAR * TOUCHDOWN_NEAR) {
				near = true;
				break;
			}
		}
		if (!near || random.nextFloat() > TOUCHDOWN_CHANCE) {
			return;
		}
		s.spawned = true;
		int size = random.nextFloat() < MONSTER_CHANCE ? Tornado.MONSTER : Tornado.TORNADO;
		// down on the storm's leading side
		double ahead = s.radius * 0.3, speed = Math.max(1.0E-3, Math.sqrt(s.vx * s.vx + s.vz * s.vz));
		Tornadoes.spawn(level, size, s, s.x + s.vx / speed * ahead, s.z + s.vz / speed * ahead, random);
	}

	/** Lightning under a thunderstorm, now and then, where the land is loaded. */
	private static void strike(ServerLevel level, Storm s, RandomSource random) {
		if (s.kind == Storm.RAIN) {
			return;
		}
		int every = s.kind == Storm.SUPERCELL ? STRIKE_SUPERCELL : STRIKE_THUNDER;
		if (random.nextInt(every) != 0 || random.nextFloat() > s.strength()) {
			return;
		}
		double a = random.nextDouble() * Math.PI * 2.0, r = Math.sqrt(random.nextDouble()) * s.radius * 0.85;
		int x = Mth.floor(s.x + Math.cos(a) * r), z = Mth.floor(s.z + Math.sin(a) * r);
		BlockPos column = new BlockPos(x, level.getMinY(), z);
		if (!com.jaymoskingdoms.Loaded.made(level, column)) {
			return;
		}
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);
		// (0.7.513) a bolt may be drawn to one who turned from the Deep Mother
		BlockPos drawn = com.jaymoskingdoms.player.faith.Turning.boltDrawn(level, s.x, s.z, s.radius, random);
		if (drawn != null) {
			top = drawn;
		}
		// (nd-lightning) in the worst storms it picks the tallest thing about: a tower, a tree, a rider on a hill
		boolean worst = s.kind == Storm.SUPERCELL;
		if (worst && drawn == null) {
			top = HighGround.seek(level, top, random);
		}
		if (level.getBiome(top).value().getPrecipitationAt(top, level.getSeaLevel()) != Biome.Precipitation.RAIN) {
			return;
		}
		// (0.7.509) the Deep Mother's Calm Water keeps the bolts from those at sea
		if (com.jaymoskingdoms.player.faith.Blessings.calmsSea(level, top)) {
			return;
		}
		// a lightning rod nearby takes it ((nd-lightning) in the worst storms, one from further off)
		// (a nanite host with a rod inside them, further off still)
		BlockPos host = com.jaymoskingdoms.PowersCompat.rodHost(level, top);
		if (host != null) {
			top = host;
		}
		BlockPos seekFrom = top;
		BlockPos rod = worst && host == null ? HighGround.rod(level, top) : null;
		if (rod == null && host == null) {
			rod = BlockPos.betweenClosedStream(seekFrom.offset(-8, -6, -8), seekFrom.offset(8, 10, 8))
				.filter(p -> com.jaymoskingdoms.Loaded.made(level, p) && level.getBlockState(p).is(BlockTags.LIGHTNING_RODS)).findFirst().map(BlockPos::immutable).orElse(null);
		}
		LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.EVENT);
		if (bolt != null) {
			bolt.addTag(BOLT_TAG);
			bolt.snapTo(Vec3.atBottomCenterOf(rod != null ? rod.above() : top));
			level.addFreshEntity(bolt);
			// (Disasterpiece picks, n-chaser) a bolt into sand fuses a fulgurite out of it
			if (rod == null && level.getBlockState(top.below()).is(net.minecraft.tags.BlockTags.SAND) && random.nextFloat() < FULGURITE) {
				net.minecraft.world.entity.item.ItemEntity glass = new net.minecraft.world.entity.item.ItemEntity(level, top.getX() + 0.5, top.getY() + 0.1,
					top.getZ() + 0.5, new net.minecraft.world.item.ItemStack(Disasters.FULGURITE));
				glass.setDeltaMovement(0.0, 0.15, 0.0);
				level.addFreshEntity(glass);
			}
		}
	}

	/** How far the storm-chaser's sky reading looks (blocks). */
	static final double READING_RANGE = 640.0;

	/**
	 * (Disasterpiece picks, n-chaser) The storm-chaser's sky reading round {@code pos}: every storm cell within
	 * {@link #READING_RANGE}, what it is, where, and which way it's going, and any funnel down under it.
	 */
	public static List<Component> skyReading(BlockPos pos) {
		List<Component> lines = new ArrayList<>();
		for (Storm s : SERVER) {
			double dx = s.x - pos.getX(), dz = s.z - pos.getZ(), d = Math.sqrt(dx * dx + dz * dz);
			if (d > READING_RANGE) {
				continue;
			}
			Component where = d < s.radius ? Component.translatable("disaster.jaymoskingdoms.reading.over")
				: Component.translatable("disaster.jaymoskingdoms.forecast.there", direction(pos.getX(), pos.getZ(), s.x, s.z), (int)Math.round(d));
			String kind = s.kind == Storm.SUPERCELL ? "supercell" : s.kind == Storm.THUNDER ? "thunder" : "rain";
			lines.add(Component.translatable("disaster.jaymoskingdoms.reading.cell." + kind, where, direction(0.0, 0.0, s.vx, s.vz)));
			for (Tornado t : Tornadoes.SERVER) {
				if (t.storm == s.id && t.size > Tornado.DUST_DEVIL) {
					lines.add(Component.translatable("disaster.jaymoskingdoms.reading.funnel", t.ef));
				}
			}
		}
		return lines;
	}

	/** The nearest supercell within {@code range} of {@code x, z} (the storm-chaser follows one); null if none. */
	public static @Nullable Storm supercellNear(double x, double z, double range) {
		Storm best = null;
		double bestSq = range * range;
		for (Storm s : SERVER) {
			double dx = s.x - x, dz = s.z - z, d = dx * dx + dz * dz;
			if (s.kind == Storm.SUPERCELL && d < bestSq) {
				best = s;
				bestSq = d;
			}
		}
		return best;
	}

	/**
	 * The middle of the thunderstorm or supercell nearest (x, z) in {@code level}, however far, at sea level; null if there is
	 * none. A plain rain cell doesn't count. Jaymo's Powers' storm compass asks this (by reflection).
	 */
	public static @Nullable BlockPos nearestThunder(Level level, double x, double z) {
		if (!stormy(level)) {
			return null;
		}
		Storm best = null;
		double bestSq = Double.MAX_VALUE;
		for (Storm s : cells(level)) {
			double dx = s.x - x, dz = s.z - z, d = dx * dx + dz * dz;
			if (s.kind != Storm.RAIN && d < bestSq) {
				best = s;
				bestSq = d;
			}
		}
		return best == null ? null : BlockPos.containing(best.x, level.getSeaLevel(), best.z);
	}

	/** Which way (x, z) lies from (fromX, fromZ), as a compass word for messages. */
	public static Component direction(double fromX, double fromZ, double x, double z) {
		double angle = Math.toDegrees(Math.atan2(z - fromZ, x - fromX));
		// east is 0°, south 90° (z grows southward)
		String[] names = {"east", "south_east", "south", "south_west", "west", "north_west", "north", "north_east"};
		int i = Math.floorMod(Math.round((float)(angle / 45.0)), 8);
		return Component.translatable("disaster.jaymoskingdoms.dir." + names[i]);
	}
}
