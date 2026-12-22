package com.jaymospowers.power.nanite.mob;

import com.jaymospowers.power.nanite.NaniteBody;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The Nanite Swarm (see NaniteSwarm): its kind and its spawn egg. It never comes into the world on its own (Andy's
 * nanite mob picks s1): wild nanites only fall from the sky.
 */
public final class Swarms {
	private Swarms() {
	}

	public static final EntityType<NaniteSwarm> NANITE_SWARM = register("nanite_swarm",
		FabricEntityType.Builder.createMob(NaniteSwarm::new, MobCategory.MONSTER, mob -> mob
				.spawnPlacement(SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, NaniteSwarm::canSpawn)
				.defaultAttributes(NaniteSwarm::createAttributes))
			.sized(0.9F, 0.9F).eyeHeight(0.45F).clientTrackingRange(8).noLootTable().notInPeaceful()); // (Peaceful sweeps it away, as any monster)

	public static final Item NANITE_SWARM_SPAWN_EGG = item("nanite_swarm_spawn_egg", com.jaymospowers.power.nanite.Versions.spawnEgg(new Item.Properties(), NANITE_SWARM));

	private static <T extends net.minecraft.world.entity.Entity> EntityType<T> register(final String name, final EntityType.Builder<T> builder) {
		final ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	private static Item item(final String name, final Item.Properties properties) {
		final ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, name));
		return Registry.register(BuiltInRegistries.ITEM, key, new SpawnEggItem(properties.setId(key)));
	}

	public static void init() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> output.accept(NANITE_SWARM_SPAWN_EGG));
	}
}
