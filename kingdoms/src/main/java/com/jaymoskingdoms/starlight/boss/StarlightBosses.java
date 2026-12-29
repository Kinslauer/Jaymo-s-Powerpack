package com.jaymoskingdoms.starlight.boss;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.WorldTiers;
import com.jaymoskingdoms.beasts.Beasts;
import java.util.Set;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/** Eternal Starlight's bosses (MIT, LeoMinecraftModding): their types, spawners and sounds. */
public final class StarlightBosses {
	public static EntityType<TheGatekeeper> THE_GATEKEEPER;
	public static EntityType<FalseGatekeeper> FALSE_GATEKEEPER;
	public static EntityType<GatekeeperFireball> GATEKEEPER_FIREBALL;
	public static EntityType<GauntletMissile> GAUNTLET_MISSILE;
	public static EntityType<MysticBolt> MYSTIC_BOLT;
	public static EntityType<GatekeeperImage> GATEKEEPER_IMAGE;
	public static BossSpawnerBlock GATEKEEPER_SPAWNER;
	public static BlockEntityType<BossSpawnerBlock.Spawner> SPAWNER_ENTITY;
	public static SoundEvent GATEKEEPER_PARRY;

	private StarlightBosses() {
	}

	public static void register() {
		THE_GATEKEEPER = Beasts.type("the_gatekeeper", EntityType.Builder.of(TheGatekeeper::new, MobCategory.MONSTER).sized(0.6F, 1.8F)
			.clientTrackingRange(10), TheGatekeeper.createAttributes());
		GATEKEEPER_FIREBALL = type("gatekeeper_fireball", EntityType.Builder.<GatekeeperFireball>of(GatekeeperFireball::new, MobCategory.MISC)
			.sized(1.0F, 1.0F).clientTrackingRange(4).updateInterval(1));
		// (called into his fight and gone with it: never saved)
		FALSE_GATEKEEPER = type("false_gatekeeper", EntityType.Builder.of(FalseGatekeeper::new, MobCategory.MONSTER).sized(0.6F, 1.8F).noSave().noLootTable()
			.clientTrackingRange(10));
		FabricDefaultAttributeRegistry.register(FALSE_GATEKEEPER, FalseGatekeeper.createAttributes());
		GATEKEEPER_IMAGE = type("gatekeeper_image", EntityType.Builder.of(GatekeeperImage::new, MobCategory.MONSTER).sized(0.6F, 1.8F).noSave().noLootTable()
			.clientTrackingRange(10));
		FabricDefaultAttributeRegistry.register(GATEKEEPER_IMAGE, GatekeeperImage.createAttributes());
		GAUNTLET_MISSILE = type("gauntlet_missile", EntityType.Builder.<GauntletMissile>of(GauntletMissile::new, MobCategory.MISC).sized(0.3F, 0.3F)
			.noSave().clientTrackingRange(4).updateInterval(1));
		MYSTIC_BOLT = type("mystic_bolt", EntityType.Builder.<MysticBolt>of(MysticBolt::new, MobCategory.MISC).sized(0.3F, 0.3F)
			.noSave().clientTrackingRange(4).updateInterval(1));
		GATEKEEPER_SPAWNER = spawner("the_gatekeeper_spawner", () -> THE_GATEKEEPER, WorldTiers.Tier.HEARTH);
		SPAWNER_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosKingdoms.id("starlight_boss_spawner"),
			new BlockEntityType<>(BossSpawnerBlock.Spawner::new, Set.of(GATEKEEPER_SPAWNER)));
		GATEKEEPER_PARRY = sound("the_gatekeeper_parry");
		GatekeeperTalk.register();
	}

	private static BossSpawnerBlock spawner(String name, Supplier<EntityType<? extends Mob>> boss, WorldTiers.Tier tier) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name));
		BlockBehaviour.Properties props = BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(-1.0F, 3600000.0F).noLootTable()
			.noOcclusion().sound(SoundType.METAL).pushReaction(PushReaction.IMMOVEABLE).setId(key);
		return Registry.register(BuiltInRegistries.BLOCK, key, new BossSpawnerBlock(props, boss, tier));
	}

	private static <T extends Entity> EntityType<T> type(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	private static SoundEvent sound(String name) {
		Identifier id = JaymosKingdoms.id(name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}
}
