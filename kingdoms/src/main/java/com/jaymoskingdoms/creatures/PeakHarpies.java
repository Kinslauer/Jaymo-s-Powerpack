package com.jaymoskingdoms.creatures;

import com.jaymoskingdoms.JaymosKingdoms;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The peak harpies (Mythos track k3, {@link PeakHarpy}): their entity, sounds (Mythos &amp; Mortals', MIT), spawn egg and
 * where they are met. They spawn on their own in {@link #HAUNTS} (jagged and stony peaks, windswept hills: Mythos'
 * biomes) at {@link #WEIGHT}, one or two at a time, and keep nests there ({@code worldgen/structure/peak_harpy_nest}). The
 * towns nearest those heights roof their animal pens ({@link PenRoofs}).
 */
public final class PeakHarpies {
	/** Where they live: their spawns, their nests, and the towns that roof their pens near them. */
	public static final TagKey<Biome> HAUNTS = TagKey.create(Registries.BIOME, JaymosKingdoms.id("peak_harpy_haunts"));
	/** Mythos' spawn weight and group. */
	static final int WEIGHT = 6, GROUP_MIN = 1, GROUP_MAX = 2;

	public static EntityType<PeakHarpy> PEAK_HARPY;
	public static Item PEAK_HARPY_EGG;
	public static SoundEvent AMBIENT, ATTACK, DEATH, DIVE_RETURN, FLY, GRAB, HURT, LANDING, STEP;

	private PeakHarpies() {
	}

	public static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("peak_harpy"));
		PEAK_HARPY = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.of(PeakHarpy::new, MobCategory.MONSTER)
			.sized(0.9F, 1.5F).clientTrackingRange(10).build(key));
		FabricDefaultAttributeRegistry.register(PEAK_HARPY, PeakHarpy.createAttributes());
		SpawnPlacements.register(PEAK_HARPY, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, PeakHarpy::canSpawn);
		BiomeModifications.addSpawn(BiomeSelectors.tag(HAUNTS), MobCategory.MONSTER, PEAK_HARPY, WEIGHT, GROUP_MIN, GROUP_MAX);

		AMBIENT = sound("ambient");
		ATTACK = sound("attack");
		DEATH = sound("death");
		DIVE_RETURN = sound("dive_return");
		FLY = sound("fly");
		GRAB = sound("grab");
		HURT = sound("hurt");
		LANDING = sound("landing");
		STEP = sound("step");

		ResourceKey<Item> egg = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("peak_harpy_spawn_egg"));
		PEAK_HARPY_EGG = Registry.register(BuiltInRegistries.ITEM, egg, new SpawnEggItem(new Item.Properties().spawnEgg(PEAK_HARPY).setId(egg)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> output.accept(PEAK_HARPY_EGG));
	}

	private static SoundEvent sound(String name) {
		Identifier id = JaymosKingdoms.id("peak_harpy." + name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}
}
