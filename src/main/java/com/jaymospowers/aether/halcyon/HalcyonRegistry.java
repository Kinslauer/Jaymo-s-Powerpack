package com.jaymospowers.aether.halcyon;

import com.jaymospowers.JaymosPowers;
import java.util.function.Function;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

/**
 * (Evenfall patch 4) Halcyon's fight, registered: the whale, Malgrin, its young and its shards, the whalesong horn and
 * Malgrin's eye. The rest is {@link HalcyonDirector} (the bell, the fight, who may ride) and {@link HalcyonNet}.
 */
public final class HalcyonRegistry {
	public static EntityType<Halcyon> HALCYON;
	public static EntityType<Malgrin> MALGRIN;
	public static EntityType<Gloamling> GLOAMLING;
	public static EntityType<MalgrinShard> SHARD;
	public static Item WHALESONG_HORN, MALGRIN_EYE;

	private HalcyonRegistry() {
	}

	/** Called from {@code JaymosPowers}. */
	public static void init() {
		HALCYON = type("halcyon", EntityType.Builder.of(Halcyon::new, MobCategory.MISC).sized(6.0F, 6.0F).fireImmune().noLootTable()
			.clientTrackingRange(32).updateInterval(1));
		MALGRIN = type("malgrin", EntityType.Builder.of(Malgrin::new, MobCategory.MONSTER).sized(6.0F, 9.5F).fireImmune()
			.clientTrackingRange(32).updateInterval(1));
		GLOAMLING = type("gloamling", EntityType.Builder.of(Gloamling::new, MobCategory.MONSTER).sized(0.8F, 0.6F).clientTrackingRange(10).updateInterval(1));
		SHARD = type("malgrin_shard", EntityType.Builder.<MalgrinShard>of(MalgrinShard::new, MobCategory.MISC).noLootTable().sized(0.3F, 0.3F)
			.clientTrackingRange(6).updateInterval(1));
		FabricDefaultAttributeRegistry.register(HALCYON, Halcyon.createAttributes());
		FabricDefaultAttributeRegistry.register(MALGRIN, Malgrin.createAttributes());
		FabricDefaultAttributeRegistry.register(GLOAMLING, Gloamling.createAttributes());
		WHALESONG_HORN = item("whalesong_horn", WhalesongHornItem::new, new Item.Properties().stacksTo(1).rarity(Rarity.RARE));
		MALGRIN_EYE = item("malgrin_eye", Item::new, new Item.Properties().rarity(Rarity.RARE));
		// the horn and the eye sit in "The Aether" creative tab, for testing; in play they come only from freeing her
		CreativeModeTabEvents.modifyOutputEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB, JaymosPowers.id("aether"))).register(output -> {
			output.accept(WHALESONG_HORN);
			output.accept(MALGRIN_EYE);
		});
		HalcyonNet.register();
		HalcyonDirector.init();
	}

	private static <T extends Entity> EntityType<T> type(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	private static Item item(String id, Function<Item.Properties, Item> factory, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
	}
}
