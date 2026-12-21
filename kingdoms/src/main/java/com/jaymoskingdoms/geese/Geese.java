package com.jaymoskingdoms.geese;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The wild goose ({@link WildGoose}) and what comes with it: its spawn egg, the raw and roast goose, its calls, and where it
 * lives. Its shape, sheet, icons, loot, recipes and calls are made by {@code kingdoms/tools/gen_wild_geese.py}.
 * <ul>
 * <li><b>Where:</b> the lands that have seasons (Kitchen's temperate lands: plains, meadows, forests, swamps and their
 * rivers), from spring to autumn, in small groups on the ground ({@link #checkSpawn}).</li>
 * <li><b>Not in winter:</b> a wild goose loaded in a land with seasons in winter has gone south and is let go; so is one
 * that was flying off for good ({@link WildGoose#leaving}) when it was saved, and one left in the hot lands after winter
 * and early spring ({@link Migration#goneNorth}).</li>
 * <li><b>The year:</b> gathering, leaving in Vs, wintering and coming back ({@link Migration}).</li>
 * </ul>
 */
public final class Geese {
	public static EntityType<WildGoose> WILD_GOOSE;
	public static Item RAW_GOOSE, COOKED_GOOSE;
	public static SoundEvent HONK, HURT, DEATH;
	/** Natural spawning: weight and group size among the lands with seasons. */
	static final int SPAWN_WEIGHT = 4, SPAWN_LEAST = 3, SPAWN_MOST = 6;

	private Geese() {
	}

	public static void register() {
		HONK = sound("wild_goose.honk");
		HURT = sound("wild_goose.hurt");
		DEATH = sound("wild_goose.death");
		WILD_GOOSE = com.jaymoskingdoms.beasts.Beasts.type("wild_goose", EntityType.Builder.of(WildGoose::new, MobCategory.CREATURE).sized(0.6F, 1.0F)
			.clientTrackingRange(10), WildGoose.createAttributes());
		SpawnPlacements.register(WILD_GOOSE, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Geese::checkSpawn);
		BiomeModifications.addSpawn(BiomeSelectors.includeByKey(Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS, Biomes.MEADOW, Biomes.RIVER, Biomes.SWAMP,
			Biomes.FOREST, Biomes.FLOWER_FOREST, Biomes.BIRCH_FOREST), MobCategory.CREATURE, WILD_GOOSE, SPAWN_WEIGHT, SPAWN_LEAST, SPAWN_MOST);
		RAW_GOOSE = item("raw_goose", new Item.Properties().food(new FoodProperties.Builder().nutrition(3).saturationModifier(0.3F).build()));
		COOKED_GOOSE = item("cooked_goose", new Item.Properties().food(new FoodProperties.Builder().nutrition(7).saturationModifier(0.7F).build()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(output -> {
			output.accept(RAW_GOOSE);
			output.accept(COOKED_GOOSE);
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof WildGoose goose && goose.isAlive() && !goose.isPersistenceRequired() && !goose.hasCustomName() && !goose.isLeashed()
				&& (goose.leaving() || winterHere(level, goose.blockPosition()) || Migration.goneNorth(level, goose.blockPosition()))) {
				// (gone south, or back north from the hot lands)
				goose.discard();
			}
		});
		Migration.register();
	}

	/** Winter in a land with seasons, where no wild goose stays. */
	static boolean winterHere(ServerLevel level, BlockPos pos) {
		return "winter".equals(KitchenCompat.season(level)) && KitchenCompat.temperate(level.getBiome(pos).value().getBaseTemperature());
	}

	/** Animal ground, in a land with seasons, and not in winter (or anywhere, in a world with no seasons). */
	public static boolean checkSpawn(EntityType<? extends Animal> type, LevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (!Animal.checkAnimalSpawnRules(type, level, reason, pos, random)) {
			return false;
		}
		if (!(level instanceof ServerLevelAccessor accessor) || KitchenCompat.season(accessor.getLevel()) == null) {
			return true;
		}
		return KitchenCompat.temperate(level.getBiome(pos).value().getBaseTemperature()) && !winterHere(accessor.getLevel(), pos);
	}

	private static SoundEvent sound(String name) {
		Identifier id = JaymosKingdoms.id(name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	private static Item item(String name, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
	}
}
