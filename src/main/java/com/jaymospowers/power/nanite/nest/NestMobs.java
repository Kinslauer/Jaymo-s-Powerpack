package com.jaymospowers.power.nanite.nest;

import com.jaymospowers.power.nanite.NaniteBody;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * A nanite nest's creatures (Nanotech Body's): the Shardling (a crystal star that fires its shards at you) and its Shard,
 * the Sentry (a floating searchlight that calls the Shardlings), and the Lurker (a block of moss with teeth); and round an old
 * nest, two gentle ones: Glimmers and Tumblers. None come into the world on their own: they come up out of a nest's moss (see
 * NaniteNest).
 */
public final class NestMobs {
	private NestMobs() {
	}

	public static final EntityType<Shardling> SHARDLING = register("shardling",
		FabricEntityType.Builder.createMob(Shardling::new, MobCategory.MONSTER, mob -> mob
				.spawnPlacement(SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Shardling::canSpawn)
				.defaultAttributes(Shardling::createAttributes))
			.sized(0.8F, 0.8F).eyeHeight(0.4F).clientTrackingRange(8).notInPeaceful());

	public static final EntityType<Sentry> SENTRY = register("sentry",
		FabricEntityType.Builder.createMob(Sentry::new, MobCategory.MONSTER, mob -> mob
				.spawnPlacement(SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Sentry::canSpawn)
				.defaultAttributes(Sentry::createAttributes))
			.sized(0.9F, 1.1F).eyeHeight(0.55F).clientTrackingRange(10).notInPeaceful());

	public static final EntityType<Lurker> LURKER = register("lurker",
		FabricEntityType.Builder.createMob(Lurker::new, MobCategory.MONSTER, mob -> mob
				.spawnPlacement(SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Lurker::canSpawn)
				.defaultAttributes(Lurker::createAttributes))
			.sized(0.98F, 0.98F).eyeHeight(0.6F).clientTrackingRange(10).notInPeaceful());

	/** The gentle ones, that come out round an old nest (see NaniteNest): they're no part of it, and outlive it. */
	public static final EntityType<Glimmer> GLIMMER = register("glimmer",
		FabricEntityType.Builder.createMob(Glimmer::new, MobCategory.AMBIENT, mob -> mob
				.spawnPlacement(SpawnPlacementTypes.NO_RESTRICTIONS, Heightmap.Types.MOTION_BLOCKING, Glimmer::canSpawn)
				.defaultAttributes(Glimmer::createAttributes))
			.sized(0.3F, 0.3F).eyeHeight(0.15F).clientTrackingRange(8));

	public static final EntityType<Tumbler> TUMBLER = register("tumbler",
		FabricEntityType.Builder.createMob(Tumbler::new, MobCategory.CREATURE, mob -> mob
				.spawnPlacement(SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Tumbler::canSpawn)
				.defaultAttributes(Tumbler::createAttributes))
			.sized(0.8F, 0.8F).eyeHeight(0.5F).clientTrackingRange(10));

	public static final EntityType<Shard> SHARD = register("shard",
		EntityType.Builder.<Shard>of(Shard::new, MobCategory.MISC).sized(0.2F, 0.2F).clientTrackingRange(6).updateInterval(5).noLootTable());

	/** A Shard Arrow in flight (see ShardArrow). */
	public static final EntityType<ShardArrow> SHARD_ARROW = register("shard_arrow",
		EntityType.Builder.<ShardArrow>of(ShardArrow::new, MobCategory.MISC).sized(0.5F, 0.5F).eyeHeight(0.13F).clientTrackingRange(4).updateInterval(20).noLootTable());

	public static final Item SHARDLING_SPAWN_EGG = egg("shardling_spawn_egg", SHARDLING);
	public static final Item SENTRY_SPAWN_EGG = egg("sentry_spawn_egg", SENTRY);
	public static final Item LURKER_SPAWN_EGG = egg("lurker_spawn_egg", LURKER);

	public static final Item GLIMMER_SPAWN_EGG = egg("glimmer_spawn_egg", GLIMMER);
	public static final Item TUMBLER_SPAWN_EGG = egg("tumbler_spawn_egg", TUMBLER);

	/** One of a nest's own creatures, that guard it (not the gentle ones round an old one)? */
	public static boolean is(final Entity entity) {
		return entity instanceof Shardling || entity instanceof Sentry || entity instanceof Lurker;
	}

	private static <T extends Entity> EntityType<T> register(final String name, final EntityType.Builder<T> builder) {
		final ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	private static Item egg(final String name, final EntityType<?> type) {
		final ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, name));
		return Registry.register(BuiltInRegistries.ITEM, key,
			new SpawnEggItem(com.jaymospowers.power.nanite.Versions.spawnEgg(new Item.Properties(), type).setId(key)));
	}

	static void init() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> {
			output.accept(SHARDLING_SPAWN_EGG);
			output.accept(SENTRY_SPAWN_EGG);
			output.accept(LURKER_SPAWN_EGG);
			output.accept(GLIMMER_SPAWN_EGG);
			output.accept(TUMBLER_SPAWN_EGG);
		});
	}
}
