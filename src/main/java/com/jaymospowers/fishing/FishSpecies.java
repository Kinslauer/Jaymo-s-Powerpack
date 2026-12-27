package com.jaymospowers.fishing;

import com.jaymospowers.JaymosPowers;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Track C: registers every new species of ours: its entity ({@link WildFish}, or a {@link Critter} for the walkers and the
 * jellyfish), its spawns (each in the waters and climate of its kind, {@link Species#livesIn}), a spawn egg, and its raw and
 * cooked items (a big shark has none: it's cut up on the shore into shark meat, and its jaw kept, {@link #SHARK_JAW}).
 */
public final class FishSpecies {
	/** Food: raw fish and shellfish, then cooked white fish, oily fish and shellfish. */
	static final int RAW_FOOD = 2, SHELL_RAW_FOOD = 1, WHITE_FOOD = 5, OILY_FOOD = 6, SHELL_FOOD = 4;
	static final float RAW_SAT = 0.1F, COOKED_SAT = 0.6F, OILY_SAT = 0.8F;
	/** Health of a fish at its usual weight: a cod's 3, growing with the weight, at most this. */
	static final double HEALTH_MOST = 40.0;
	/** Cave fish live only in pools this far (blocks) under the sea's level. */
	static final int CAVE_DEPTH = 30;

	/** A highland fish's water lies this far (blocks) over the sea's level, away from the mountains and hills. */
	static final int HIGH_WATER = 40;
	/** Low water counts as highland this near (blocks) to mountains or hills, looked for at this step: the streams that come down from them. */
	static final int HILLS_NEAR = 96, HILLS_STEP = 32;
	/** A big body needs this much water over and under it, and to each side (blocks). */
	static final int ROOM_UP = 1, ROOM_DOWN = 2, ROOM_SIDE = 1;

	private static final Map<EntityType<?>, Species> BY_TYPE = new HashMap<>();
	private static final Map<Species, EntityType<?>> TYPES = new EnumMap<>(Species.class);
	private static final Map<Species, Item> RAW = new EnumMap<>(Species.class);
	private static final Map<Species, Item> COOKED = new EnumMap<>(Species.class);
	private static final Map<Item, Species> BY_ITEM = new HashMap<>();
	/** A big shark's jaw: the trophy kept from one cut up on the shore (carries the catch, so it mounts on a plaque). */
	public static Item SHARK_JAW;
	/** A bucket carrying a shark pup with its species and exact weight preserved. */
	public static Item SHARK_PUP_BUCKET;

	private FishSpecies() {
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STARTED.register(FishSpecies::checkWaters);
		for (Species sp : Species.values()) {
			if (!sp.ours()) {
				continue;
			}
			EntityType<?> type = sp.walker() || sp == Species.JELLYFISH ? critter(sp) : fish(sp);
			BY_TYPE.put(type, sp);
			TYPES.put(sp, type);
			ResourceKey<Item> egg = ResourceKey.create(Registries.ITEM, JaymosPowers.id(sp.id + "_spawn_egg"));
			Item eggItem = Registry.register(BuiltInRegistries.ITEM, egg, new SpawnEggItem(new Item.Properties().setId(egg).spawnEgg(type)));
			CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> output.accept(eggItem));
			if (sp.fillet != Species.Fillet.NONE) {
				boolean shell = sp.fillet == Species.Fillet.SHELL;
				Item raw = food(sp.id, shell ? SHELL_RAW_FOOD : RAW_FOOD, RAW_SAT);
				Item cooked = food("cooked_" + sp.id, shell ? SHELL_FOOD : sp.fillet == Species.Fillet.OILY ? OILY_FOOD : WHITE_FOOD,
					sp.fillet == Species.Fillet.OILY ? OILY_SAT : COOKED_SAT);
				RAW.put(sp, raw);
				COOKED.put(sp, cooked);
				BY_ITEM.put(raw, sp);
				Tackle.liveBait(raw, sp);
			} else if (sp == Species.JELLYFISH) {
				ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(sp.id));
				Item jelly = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key)));
				RAW.put(sp, jelly);
				BY_ITEM.put(jelly, sp);
			}
		}
		ResourceKey<Item> jaw = ResourceKey.create(Registries.ITEM, JaymosPowers.id("shark_jaw"));
		SHARK_JAW = Registry.register(BuiltInRegistries.ITEM, jaw, new Item(new Item.Properties().setId(jaw).stacksTo(1)));
		com.jaymospowers.breeding.Breeding.registerTrait(JaymosPowers.id("shark_pup"), (level, a, b, child, spec) -> {
			if (child instanceof WildFish pup) {
				pup.makePup(level);
			}
		});
		ResourceKey<Item> pupBucket = ResourceKey.create(Registries.ITEM, JaymosPowers.id("shark_pup_bucket"));
		SHARK_PUP_BUCKET = Registry.register(BuiltInRegistries.ITEM, pupBucket,
			new SharkPupBucketItem(new Item.Properties().setId(pupBucket).stacksTo(1)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output ->
			output.insertAfter(net.minecraft.world.item.Items.COD_BUCKET, SHARK_PUP_BUCKET));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(output -> {
			for (Species sp : Species.values()) {
				if (RAW.containsKey(sp)) {
					output.accept(RAW.get(sp));
				}
				if (COOKED.containsKey(sp)) {
					output.accept(COOKED.get(sp));
				}
			}
		});
	}

	private static EntityType<WildFish> fish(Species sp) {
		SpeciesSizes.Size size = SpeciesSizes.ALL.get(sp.id);
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id(sp.id));
		EntityType<WildFish> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
			(sp.lava() ? EntityType.Builder.<WildFish>of(LavaFish::new, MobCategory.WATER_AMBIENT).fireImmune()
				: sp.cloud() ? EntityType.Builder.<WildFish>of(CloudFish::new, category(sp))
				: EntityType.Builder.<WildFish>of(WildFish::new, category(sp))).sized(size.width(), size.height())
				.eyeHeight(size.height() * 0.6F).clientTrackingRange(sp.big() ? 8 : 4).build(key));
		var attrs = AbstractFish.createAttributes().add(Attributes.MAX_HEALTH, health(sp))
			.add(Attributes.MOVEMENT_SPEED, sp.big() ? 1.1 : 0.8);
		if (sp.sharkish() && sp.big()) {
			attrs.add(Attributes.ATTACK_DAMAGE, sharkDamage(sp));
		}
		FabricDefaultAttributeRegistry.register(type, attrs);
		SpawnPlacements.register(type, sp.lava() ? SpawnPlacementTypes.IN_LAVA : sp.cloud() ? SpawnPlacementTypes.NO_RESTRICTIONS : SpawnPlacementTypes.IN_WATER,
			Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, FishSpecies::canSpawn);
		spawns(sp, type);
		return type;
	}

	private static EntityType<Critter> critter(Species sp) {
		SpeciesSizes.Size size = SpeciesSizes.ALL.get(sp.id);
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id(sp.id));
		EntityType<Critter> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
			EntityType.Builder.<Critter>of(Critter::new, category(sp)).sized(size.width(), size.height())
				.eyeHeight(size.height() * 0.6F).clientTrackingRange(4).build(key));
		FabricDefaultAttributeRegistry.register(type, Mob.createMobAttributes().add(Attributes.MAX_HEALTH, health(sp))
			.add(Attributes.MOVEMENT_SPEED, 0.3));
		SpawnPlacements.register(type, SpawnPlacementTypes.IN_WATER, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, FishSpecies::canSpawn);
		spawns(sp, type);
		return type;
	}

	private static double health(Species sp) {
		return Math.min(HEALTH_MOST, Math.max(2.0, 3.0 * Math.cbrt(sp.usualKg() / 4.0) * (sp.big() ? 2.0 : 1.0)));
	}

	private static double sharkDamage(Species sp) {
		return sp == Species.GREAT_WHITE ? 8.0 : sp == Species.TIGER_SHARK || sp == Species.HAMMERHEAD ? 7.0 : 6.0;
	}

	private static void spawns(Species sp, EntityType<? extends Mob> type) {
		if (sp.cloud()) {
			// (nothing the spawner looks for is out in the open air: CloudFishing brings them by)
			return;
		}
		BiomeModifications.addSpawn(ctx -> ctx.canGenerateIn(sp.lava() ? LevelStem.NETHER : LevelStem.OVERWORLD) && sp.livesIn(ctx.getBiomeHolder()),
			category(sp), type, sp.spawnWeight, Math.max(1, sp.schoolMin), Math.max(1, sp.schoolMax));
	}

	/**
	 * The spawn category a species counts against. Cave pool fish are underground water creatures, as the glow squid is, so
	 * they don't take the sea's and rivers' fish places (each player's water-ambient cap counts every fish within eight
	 * chunks, cave pools under the land included). Cloud fish are creatures of the air, as bats are: over a stacked world's sea
	 * they'd take its fish places too.
	 */
	private static MobCategory category(Species sp) {
		return sp.water == Species.Water.CAVE ? MobCategory.UNDERGROUND_WATER_CREATURE : sp.cloud() ? MobCategory.AMBIENT : MobCategory.WATER_AMBIENT;
	}

	/**
	 * Fresh water anywhere it's at least two deep and open to the sky (rivers, lakes, mountain tarns: never an aquifer
	 * underground, where no one sees them and they'd fill the fish cap), the sea no deeper than vanilla's fish go and
	 * still lit by the sky (a walker's bed in the shallows); walkers on the bed, everyone else in open water.
	 */
	private static <T extends Mob> boolean canSpawn(EntityType<T> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos,
		RandomSource random) {
		Species sp = BY_TYPE.get(type);
		if (sp != null && sp.lava()) {
			return LavaFish.canSpawn(level, pos);
		}
		if (sp != null && sp.cloud()) {
			return CloudFishing.sky(level.getLevel(), pos);
		}
		if (sp == null || !level.getFluidState(pos).is(FluidTags.WATER)) {
			return false;
		}
		if (sp.water == Species.Water.CAVE) {
			// cave pools only: deep under the sea's level, and no sky light reaches them
			return level.getFluidState(pos.below()).is(FluidTags.WATER) && pos.getY() <= level.getSeaLevel() - CAVE_DEPTH
				&& level.getBrightness(LightLayer.SKY, pos) == 0;
		}
		if (level.getBrightness(LightLayer.SKY, pos) == 0) {
			return false;
		}
		if (sp.walker()) {
			return !level.getFluidState(pos.below()).is(FluidTags.WATER) && level.getBlockState(pos.below()).isSolid();
		}
		if (!level.getFluidState(pos.below()).is(FluidTags.WATER)) {
			return false;
		}
		if (sp.highland() && pos.getY() < level.getSeaLevel() + HIGH_WATER && !nearHills(level, pos)) {
			return false;
		}
		if (sp.room() && !roomy(level, pos)) {
			return false;
		}
		if (sp.water == Species.Water.SEA) {
			int sea = level.getSeaLevel();
			return pos.getY() <= sea && pos.getY() >= sea - (sp.deep() ? 40 : 20);
		}
		return true;
	}

	/** Mountains or hills here or within {@link #HILLS_NEAR} (asked of the world's noise, so no chunk is loaded or waited for). */
	private static boolean nearHills(ServerLevelAccessor level, BlockPos pos) {
		for (int far = 0; far <= HILLS_NEAR; far += HILLS_STEP) {
			for (int i = 0; i < (far == 0 ? 1 : 8); i++) {
				double a = Math.PI / 4.0 * i;
				Holder<Biome> biome = level.getLevel().getUncachedNoiseBiome(QuartPos.fromBlock(pos.getX() + (int) (Math.cos(a) * far)),
					QuartPos.fromBlock(pos.getY()), QuartPos.fromBlock(pos.getZ() + (int) (Math.sin(a) * far)));
				if (biome.is(BiomeTags.IS_MOUNTAIN) || biome.is(BiomeTags.IS_HILL)) {
					return true;
				}
			}
		}
		return false;
	}

	/** Logs every species that none of this world's biomes could hold, so a fish that can never appear is noticed. */
	private static void checkWaters(MinecraftServer server) {
		var biomes = server.overworld().getChunkSource().getGenerator().getBiomeSource().possibleBiomes();
		for (Species sp : TYPES.keySet()) {
			if (!sp.lava() && !sp.cloud() && biomes.stream().noneMatch(sp::livesIn)) {
				JaymosPowers.LOGGER.warn("No biome of this world can hold the fish {}: it will never spawn", sp.id);
			}
		}
	}

	private static boolean roomy(ServerLevelAccessor level, BlockPos pos) {
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-ROOM_SIDE, -ROOM_DOWN, -ROOM_SIDE), pos.offset(ROOM_SIDE, ROOM_UP, ROOM_SIDE))) {
			if (!level.getFluidState(p).is(FluidTags.WATER)) {
				return false;
			}
		}
		return true;
	}

	private static Item food(String id, int nutrition, float saturation) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key)
			.food(new FoodProperties.Builder().nutrition(nutrition).saturationModifier(saturation).build(), Consumables.DEFAULT_FOOD)));
	}

	/** The species of an entity type of ours, or null. */
	public static @Nullable Species of(EntityType<?> type) {
		return BY_TYPE.get(type);
	}

	/** Our entity type for {@code sp}, or null (the first six aren't ours). */
	public static @Nullable EntityType<?> type(Species sp) {
		return TYPES.get(sp);
	}

	/** The raw item a landed {@code sp} is, or null. */
	public static @Nullable Item raw(Species sp) {
		return RAW.get(sp);
	}

	/** Which of our species {@code item} is (raw), or null. */
	public static @Nullable Species ofItem(Item item) {
		return BY_ITEM.get(item);
	}

	public static Map<Species, EntityType<?>> types() {
		return TYPES;
	}
}
