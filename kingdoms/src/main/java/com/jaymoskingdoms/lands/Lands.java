package com.jaymoskingdoms.lands;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.blossomland.BlossomAnimals;
import com.jaymoskingdoms.noise.FastNoiseLite;
import com.jaymoskingdoms.seas.Mohknee;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

/**
 * Four new lands (docs/Climate-Plan.md, track E), each its own biome in {@code data/jaymoskingdoms/worldgen/biome}:
 * <ul>
 * <li><b>Steam valley</b> ({@link #STEAM_VALLEY}), a rare cold-mountain valley on Mohknee: pools of hot water on terraces of
 * calcite ({@link LandFeatures.SpringTerrace}), each over a magma floor so that bathing in it really warms the body
 * ({@code BodyHeat.hotSpring}). Its base temperature is held out of the seasons' reach, so it is mild all winter.</li>
 * <li><b>Ashlands</b> ({@link #ASHLANDS}), a black-sand land on Mohknee with lava vents, ash and rich ore. Very hot: it
 * is harsh land for foes ({@code HarshLands} reads it as {@link #VOLCANIC_TEMPERATURE} whatever the climate map says).
 * Black sand dug there gives Mohknee's iron sand ({@code BlossomSteel}).</li>
 * <li><b>Salt pans</b> ({@link #SALT_PANS}), white crusts of salt in the home continent's dry hot belt (desert country).
 * The crust gives Kitchen's salt, which cures meat; salty food parches the eater ({@link SaltyFood}).</li>
 * <li><b>Steppe</b> ({@link #STEPPE}), dry cold grassland on the home continent: mild days, bitter nights.</li>
 * </ul>
 * Two more lie on the home continent only, the Volcanic family (otherworld-12a; {@code volcanic.Volcanic}): the <b>cinder fields</b>
 * ({@link #CINDER_FIELDS}), ash over coarse earth with vents and now and then a cone, and the <b>smoking crags</b>
 * ({@link #SMOKING_CRAGS}), black highland round them. Both are rare, and never near the world's centre.
 * And two more, the Savage family (otherworld-12b; {@code savage.Savage}): the <b>thornwild</b> ({@link #THORNWILD}), an overgrown
 * thicket lowland on the jungle's dry edge, and the <b>mound veld</b> ({@link #MOUND_VELD}), savanna of termite towers.
 * <b>Where they lie.</b> The Overworld's biome points are the game's own ({@code OverworldBiomeBuilder}); Fabric has no
 * Overworld biome API in 26.3. So {@code mixin.OverworldBiomeBuilderMixin} registers the four biomes with points no climate
 * ever reaches (so they join the biome source's possible biomes, with their features and structures' checks), and
 * {@code mixin.MultiNoiseBiomeSourceMixin} wraps the source's resolvers with {@link #pick}: where the game picked one of a
 * land's host biomes and a slow noise of ours stands high, the land takes its place. Caves, seas, rivers and beaches are
 * never hosts, so caves and the climate map are as they were. The noises are fixed (the same layout in every world); the
 * climate they sit on is the world's own.
 */
public final class Lands {
	public static final ResourceKey<Biome> STEAM_VALLEY = key("steam_valley"), ASHLANDS = key("ashlands"), SALT_PANS = key("salt_desert"),
		STEPPE = key("steppe_plains"), CINDER_FIELDS = key("cinder_fields"), SMOKING_CRAGS = key("smoking_crags"),
		THORNWILD = key("thornwild"), MOUND_VELD = key("mound_veld"),
		BANNER_MEADOWS = key("banner_meadows"), PLUME_PLAINS = key("plume_plains"), HIGH_FIR_WOODS = key("high_fir_woods"),
		RIMELEAF_WOODS = key("rimeleaf_woods"), SPIDER_LILY_VALE = key("spider_lily_vale");
	static final ResourceKey<Biome>[] ALL = keys(STEAM_VALLEY, ASHLANDS, SALT_PANS, STEPPE, CINDER_FIELDS, SMOKING_CRAGS, THORNWILD, MOUND_VELD,
		BANNER_MEADOWS, PLUME_PLAINS, HIGH_FIR_WOODS, RIMELEAF_WOODS, SPIDER_LILY_VALE);

	// ---- tuning ----
	/** A slow noise's value (about -0.8 to 0.8) a land needs, which sets its share of its host biomes, and the noise's blocks per wave. */
	static final double SPRING_FROM = 0.22, SPRING_WAVE = 260.0;
	static final double VOLCANO_FROM = 0.51, VOLCANO_WAVE = 900.0;
	static final double SALT_FROM = 0.33, SALT_WAVE = 450.0;
	static final double STEPPE_FROM = 0.05, STEPPE_WAVE = 800.0;
	/** The cinder country's noise value: the crags take their (lower) edge of it, the fields stand a little higher, so the crags ring the fields. */
	static final double CRAGS_FROM = 0.5, CINDER_FROM = 0.58, CINDER_WAVE = 700.0;
	/** The savage lowlands (otherworld-12b): the mound veld takes its (lower) edge of its noise in savanna, the thornwild its edge of another in sparse jungle and what the veld leaves of savanna. */
	static final double MOUND_FROM = 0.1, MOUND_WAVE = 650.0, THORN_FROM = 0.2, THORN_WAVE = 550.0;
	/** The savage lowlands keep this many blocks (each way) from the world's centre, and lie inland. */
	static final int SAVAGE_CLEAR = 700;
	static final float SAVAGE_INLAND = 0.1F;
	/** The cinder country keeps this many blocks (each way) from the world's centre, where the realms start. */
	static final int CINDER_CLEAR = 900;
	/** The continentalness a land needs (inland): past the coast and its beaches. */
	static final float VOLCANO_INLAND = 0.1F, STEPPE_INLAND = 0.15F, CINDER_INLAND = 0.2F;
	/** The salt pans lie on flat ground: the erosion at least this. */
	static final float SALT_FLAT = -0.1F;
	/** HarshLands reads the ashlands as this warm (the game's -1 to 1): two steps harsher than the temperate lands. */
	public static final float VOLCANIC_TEMPERATURE = 0.7F;
	/** HarshLands reads the savage lowlands (thornwild, mound veld) at least this warm, as the savanna they are cut from: one step harsher than the temperate lands. */
	public static final float SAVAGE_TEMPERATURE = 0.5F;
	/** The steppe's night under the open sky takes this much more body heat than a mild land's (BodyHeat.DRY_NIGHT less NIGHT: dry land loses more). */
	static final double STEPPE_NIGHT = -20.0;
	/** Snow monkeys in the steam valley: weight and troop size. */
	static final int MONKEY_WEIGHT = 6, MONKEY_MIN = 3, MONKEY_MAX = 5;
	/** The parameter points the biomes are parked at (depth, which no biome is looked up at). */
	static final float PARKED_DEPTH = 60.0F;

	/** What each land is dropped over: the game's own biomes that stand where it may lie. */
	private static final Set<ResourceKey<Biome>> SPRING_HOSTS = Set.of(Biomes.SNOWY_SLOPES, Biomes.GROVE, Biomes.SNOWY_TAIGA, Biomes.TAIGA,
		Biomes.OLD_GROWTH_PINE_TAIGA, Biomes.OLD_GROWTH_SPRUCE_TAIGA);
	private static final Set<ResourceKey<Biome>> VOLCANO_HOSTS = Set.of(Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS, Biomes.FOREST, Biomes.FLOWER_FOREST,
		Biomes.BIRCH_FOREST, Biomes.OLD_GROWTH_BIRCH_FOREST, Biomes.DARK_FOREST, Biomes.TAIGA, Biomes.SNOWY_TAIGA, Biomes.OLD_GROWTH_PINE_TAIGA,
		Biomes.OLD_GROWTH_SPRUCE_TAIGA, Biomes.MEADOW, Biomes.CHERRY_GROVE, Biomes.GROVE, Biomes.SNOWY_SLOPES, Biomes.SNOWY_PLAINS,
		Biomes.WINDSWEPT_HILLS, Biomes.WINDSWEPT_GRAVELLY_HILLS, Biomes.WINDSWEPT_FOREST, Biomes.STONY_PEAKS, Biomes.JAGGED_PEAKS, Biomes.FROZEN_PEAKS);
	private static final Set<ResourceKey<Biome>> STEPPE_HOSTS = Set.of(Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS);
	private static final Set<ResourceKey<Biome>> CINDER_HOSTS = Set.of(Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS, Biomes.FOREST, Biomes.BIRCH_FOREST,
		Biomes.TAIGA, Biomes.SAVANNA, Biomes.MEADOW);
	private static final Set<ResourceKey<Biome>> CRAG_HOSTS = Set.of(Biomes.WINDSWEPT_HILLS, Biomes.WINDSWEPT_GRAVELLY_HILLS, Biomes.WINDSWEPT_FOREST,
		Biomes.WINDSWEPT_SAVANNA, Biomes.STONY_PEAKS, Biomes.JAGGED_PEAKS, Biomes.SAVANNA_PLATEAU);

	/** The five Mohknee wilds (ck-4): slow noises that split Mohknee's forests, highlands and plains while leaving cherry groves intact. */
	static final double MOHKNEE_WAVE = 420.0, FIR_FROM = 0.05, RIME_FROM = 0.0, VALE_FROM = 0.25, PLUME_FROM = 0.1, MEADOW_FROM = -0.15;
	private static final Set<ResourceKey<Biome>> RIME_HOSTS = Set.of(Biomes.SNOWY_TAIGA, Biomes.SNOWY_SLOPES, Biomes.GROVE, Biomes.WINDSWEPT_FOREST);
	private static final Set<ResourceKey<Biome>> FIR_HOSTS = Set.of(Biomes.FOREST, Biomes.TAIGA, Biomes.OLD_GROWTH_PINE_TAIGA, Biomes.OLD_GROWTH_SPRUCE_TAIGA, Biomes.DARK_FOREST);
	private static final Set<ResourceKey<Biome>> VALE_HOSTS = Set.of(Biomes.BIRCH_FOREST, Biomes.OLD_GROWTH_BIRCH_FOREST, Biomes.FLOWER_FOREST, Biomes.FOREST);
	private static final Set<ResourceKey<Biome>> MEADOW_HOSTS = Set.of(Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS, Biomes.MEADOW);
	private static final SimplexNoise MOHKNEE_WOODS_NOISE = new SimplexNoise(new LegacyRandomSource(0xB105501L)),
		MOHKNEE_PLAINS_NOISE = new SimplexNoise(new LegacyRandomSource(0xB105502L)),
		MOHKNEE_VALE_NOISE = new SimplexNoise(new LegacyRandomSource(0xB105503L));

	private static final Set<ResourceKey<Biome>> VELD_HOSTS = Set.of(Biomes.SAVANNA),
		THORN_HOSTS = Set.of(Biomes.SAVANNA, Biomes.SPARSE_JUNGLE);

	private static final SimplexNoise SPRING_NOISE = new SimplexNoise(new LegacyRandomSource(0x57EA4L)),
		VOLCANO_NOISE = new SimplexNoise(new LegacyRandomSource(0xA5411L)), SALT_NOISE = new SimplexNoise(new LegacyRandomSource(0x5A17L)),
		STEPPE_NOISE = new SimplexNoise(new LegacyRandomSource(0x57E99EL)), CINDER_NOISE = new SimplexNoise(new LegacyRandomSource(0xC1DE45L)),
		MOUND_NOISE = new SimplexNoise(new LegacyRandomSource(0x30D0E1L)), THORN_NOISE = new SimplexNoise(new LegacyRandomSource(0x7404A3L));

	private Lands() {
	}

	@SafeVarargs
	private static ResourceKey<Biome>[] keys(ResourceKey<Biome>... keys) {
		return keys;
	}

	private static ResourceKey<Biome> key(String name) {
		return ResourceKey.create(Registries.BIOME, JaymosKingdoms.id(name));
	}

	public static void register() {
		LandBlocks.register();
		LandFeatures.register();
		// the snow monkeys of the cherry hills bathe in the steam valley's pools
		BiomeModifications.addSpawn(BiomeSelectors.includeByKey(STEAM_VALLEY), MobCategory.CREATURE, BlossomAnimals.SNOW_MONKEY, MONKEY_WEIGHT, MONKEY_MIN, MONKEY_MAX);
		if (FabricLoader.getInstance().isModLoaded("jaymoskitchen")) {
			try {
				// the steppe's night: dry land loses more body heat than its biome temperature says (BodyHeat takes DRY_NIGHT only above 1.5)
				Class.forName("com.jaymoskitchen.climate.BodyHeat").getMethod("addWeather", ToDoubleFunction.class)
					.invoke(null, (ToDoubleFunction<ServerPlayer>) Lands::nightFrost);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for the steppe's cold nights: {}", e.toString());
			}
		}
	}

	/** Body heat taken from a player under the open sky of the steppe at night. */
	static double nightFrost(ServerPlayer player) {
		var level = player.level();
		BlockPos head = BlockPos.containing(player.getEyePosition());
		if (level.isBrightOutside() || !level.canSeeSky(head) || !level.getBiome(player.blockPosition()).is(STEPPE)) {
			return 0.0;
		}
		return STEPPE_NIGHT;
	}

	// ---- where the lands lie ----

	/**
	 * A slow noise at block (x, z), two octaves, about -0.8 to 0.8. The place it is read at is first pushed about by
	 * FastNoiseLite's domain warp ({@link #EDGES}), so a land's edge wanders in bays and spits instead of the smooth round
	 * blobs a bare simplex threshold gives; the lands still lie where they did, give or take a few dozen blocks.
	 */
	static double field(SimplexNoise noise, double x, double z, double wave) {
		double s = 1.0 / wave;
		FastNoiseLite.Vector2 at = new FastNoiseLite.Vector2(x * s, z * s);
		EDGES.DomainWarp(at);
		return 0.75 * noise.get(at.x, at.y) + 0.25 * noise.get(at.x * 2.7, at.y * 2.7);
	}

	/**
	 * The lands' edge warp, in waves of each land's noise: three wiggles a wave, pushing up to about an eighth of a wave,
	 * a second finer layer on the first. Fixed like the noises (the same in every world) and only read, so the worldgen
	 * threads share it.
	 */
	private static final FastNoiseLite EDGES = edges();

	private static FastNoiseLite edges() {
		FastNoiseLite warp = new FastNoiseLite(0x1A4D5);
		warp.SetDomainWarpType(FastNoiseLite.DomainWarpType.OpenSimplex2Reduced);
		warp.SetFrequency(3.0F);
		warp.SetDomainWarpAmp(0.12F);
		warp.SetFractalType(FastNoiseLite.FractalType.DomainWarpProgressive);
		warp.SetFractalOctaves(2);
		return warp;
	}

	/** The block of a quart position (its middle). */
	static int block(int quart) {
		return (quart << 2) + 2;
	}

	/** Whether the ashlands lie at block (x, z) of Mohknee, given the climate's continentalness there (quantized). */
	public static boolean volcanic(int x, int z, long continentalness) {
		return Mohknee.on(x, z) && field(VOLCANO_NOISE, x, z, VOLCANO_WAVE) > VOLCANO_FROM
			&& Climate.unquantizeCoord(continentalness) > VOLCANO_INLAND;
	}

	/**
	 * The biome at quart position ({@code qx, qy, qz}) when the game picked {@code base}: one of our lands in its place where it lies.
	 * {@code ours} maps our biomes' keys to their holders in the biome source.
	 */
	public static Holder<Biome> pick(Holder<Biome> base, int qx, int qy, int qz, Climate.Sampler sampler, Map<ResourceKey<Biome>, Holder<Biome>> ours) {
		ResourceKey<Biome> host = base.unwrapKey().orElse(null);
		if (host == null) {
			return base;
		}
		int x = block(qx), z = block(qz);
		if (Mohknee.on(x, z)) {
			if (SPRING_HOSTS.contains(host) && field(SPRING_NOISE, x, z, SPRING_WAVE) > SPRING_FROM) {
				return ours.getOrDefault(STEAM_VALLEY, base);
			}
			if (VOLCANO_HOSTS.contains(host) && field(VOLCANO_NOISE, x, z, VOLCANO_WAVE) > VOLCANO_FROM
				&& Climate.unquantizeCoord(sampler.sample(qx, qy, qz).continentalness()) > VOLCANO_INLAND) {
				return ours.getOrDefault(ASHLANDS, base);
			}
			if (RIME_HOSTS.contains(host) && field(MOHKNEE_WOODS_NOISE, x, z, MOHKNEE_WAVE) > RIME_FROM) {
				return ours.getOrDefault(RIMELEAF_WOODS, base);
			}
			if (VALE_HOSTS.contains(host) && field(MOHKNEE_VALE_NOISE, x, z, MOHKNEE_WAVE) > VALE_FROM) {
				return ours.getOrDefault(SPIDER_LILY_VALE, base);
			}
			if (FIR_HOSTS.contains(host) && field(MOHKNEE_WOODS_NOISE, x, z, MOHKNEE_WAVE) > FIR_FROM) {
				return ours.getOrDefault(HIGH_FIR_WOODS, base);
			}
			if (MEADOW_HOSTS.contains(host)) {
				double p = field(MOHKNEE_PLAINS_NOISE, x, z, MOHKNEE_WAVE);
				if (p > PLUME_FROM) {
					return ours.getOrDefault(PLUME_PLAINS, base);
				}
				if (p > MEADOW_FROM) {
					return ours.getOrDefault(BANNER_MEADOWS, base);
				}
			}
			return base;
		}
		if (host == Biomes.DESERT && field(SALT_NOISE, x, z, SALT_WAVE) > SALT_FROM
			&& Climate.unquantizeCoord(sampler.sample(qx, qy, qz).erosion()) > SALT_FLAT) {
			return ours.getOrDefault(SALT_PANS, base);
		}
		if (Math.abs(x) > CINDER_CLEAR || Math.abs(z) > CINDER_CLEAR) {
			double cinder = field(CINDER_NOISE, x, z, CINDER_WAVE);
			if (cinder > CRAGS_FROM && (CINDER_HOSTS.contains(host) && cinder > CINDER_FROM || CRAG_HOSTS.contains(host))
				&& Climate.unquantizeCoord(sampler.sample(qx, qy, qz).continentalness()) > CINDER_INLAND) {
				return ours.getOrDefault(CRAG_HOSTS.contains(host) ? SMOKING_CRAGS : CINDER_FIELDS, base);
			}
		}
		if ((Math.abs(x) > SAVAGE_CLEAR || Math.abs(z) > SAVAGE_CLEAR) && Climate.unquantizeCoord(sampler.sample(qx, qy, qz).continentalness()) > SAVAGE_INLAND) {
			if (VELD_HOSTS.contains(host) && field(MOUND_NOISE, x, z, MOUND_WAVE) > MOUND_FROM) {
				return ours.getOrDefault(MOUND_VELD, base);
			}
			if (THORN_HOSTS.contains(host) && field(THORN_NOISE, x, z, THORN_WAVE) > THORN_FROM) {
				return ours.getOrDefault(THORNWILD, base);
			}
		}
		if (STEPPE_HOSTS.contains(host) && field(STEPPE_NOISE, x, z, STEPPE_WAVE) > STEPPE_FROM
			&& Climate.unquantizeCoord(sampler.sample(qx, qy, qz).continentalness()) > STEPPE_INLAND) {
			return ours.getOrDefault(STEPPE, base);
		}
		return base;
	}

	/** Our four biomes' holders among the biome source's possible biomes. */
	public static Map<ResourceKey<Biome>, Holder<Biome>> holders(Set<Holder<Biome>> possible) {
		Map<ResourceKey<Biome>, Holder<Biome>> out = new HashMap<>();
		for (Holder<Biome> holder : possible) {
			holder.unwrapKey().ifPresent(k -> {
				for (ResourceKey<Biome> ours : ALL) {
					if (ours.equals(k)) {
						out.put(k, holder);
					}
				}
			});
		}
		return out;
	}

	/** The points the four biomes are parked at in the Overworld's biome list: nothing is ever looked up there. */
	public static Climate.ParameterPoint parked(int index) {
		return Climate.parameters(0.0F, 0.0F, 0.0F, 0.0F, PARKED_DEPTH + index, 0.0F, 0.0F);
	}

	public static ResourceKey<Biome>[] all() {
		return ALL.clone();
	}

	/**
	 * True on a thread while the game builds its built-in registries' Overworld biome list
	 * ({@code MultiNoiseBiomeSourceParameterLists.bootstrap}, which TaCZ runs at start). Those registries hold only the game's
	 * own biomes, so our lands must stay out of that list or building them fails ("No value registered for key
	 * jaymoskingdoms:salt_desert"). A world's own list is read with the data packs' biomes and still gets them.
	 */
	private static final ThreadLocal<Boolean> BUILT_IN = ThreadLocal.withInitial(() -> false);

	public static void buildingBuiltIn(boolean on) {
		BUILT_IN.set(on);
	}

	public static boolean buildingBuiltIn() {
		return BUILT_IN.get();
	}
}
