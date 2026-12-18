// Ported from The Nethermaw by Silas Morrow (MIT; see licenses/nethermaw-MIT.txt).
package com.jaymoskingdoms.nethermaw;

import com.jaymoskingdoms.JaymosKingdoms;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import org.slf4j.Logger;

/**
 * The Nethermaw: a passive lava leviathan, some thirty blocks long, that cruises the Nether's great lava seas with a
 * back you can ride (its pieces, {@link NethermawSegmentEntity}, are the deck), noses up to the shore now and then to let
 * folk on and off, and with eight seconds of warning dives and comes up again elsewhere. It surfaces on its own near
 * players on any big enough lava sea ({@link NethermawSpawner}), in the Nether and in a stacked world's Nether band.
 */
public final class Nethermaws {
	static final Logger LOGGER = JaymosKingdoms.LOGGER;

	public static EntityType<NethermawEntity> NETHERMAW;
	public static EntityType<NethermawSegmentEntity> NETHERMAW_SEGMENT;
	public static Item NETHERMAW_SPAWN_EGG;
	public static SoundEvent CALL, QUICK, WARNING, GRUMBLE, BREACH, RUMBLE;

	private Nethermaws() {
	}

	static Identifier id(String path) {
		return JaymosKingdoms.id(path);
	}

	public static void register() {
		NETHERMAW = type("nethermaw", EntityType.Builder.of(NethermawEntity::new, MobCategory.MISC)
			.sized(8.0F, 4.0F).clientTrackingRange(12).updateInterval(1).fireImmune());
		NETHERMAW_SEGMENT = type("nethermaw_segment", EntityType.Builder.<NethermawSegmentEntity>of(NethermawSegmentEntity::new, MobCategory.MISC)
			.noLootTable().sized(3.0F, 2.75F).clientTrackingRange(12).updateInterval(20).fireImmune().noSummon());
		FabricDefaultAttributeRegistry.register(NETHERMAW, NethermawEntity.createNethermawAttributes());
		ResourceKey<Item> egg = ResourceKey.create(Registries.ITEM, id("nethermaw_spawn_egg"));
		NETHERMAW_SPAWN_EGG = Registry.register(BuiltInRegistries.ITEM, egg, new SpawnEggItem(new Item.Properties().setId(egg).spawnEgg(NETHERMAW)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> output.insertAfter(Items.MAGMA_CUBE_SPAWN_EGG, NETHERMAW_SPAWN_EGG));
		CALL = sound("call");
		QUICK = sound("quick");
		WARNING = sound("warning");
		GRUMBLE = sound("grumble");
		BREACH = sound("breach");
		RUMBLE = sound("rumble");
		NethermawEntity.applyConfig(NethermawConfig.get());
		NethermawTalk.register();
		CommandRegistrationCallback.EVENT.register(NethermawCommand::register);
		ServerTickEvents.END_LEVEL_TICK.register(NethermawSpawner::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			NethermawSpawner.reset();
			NethermawPower.reset();
		});
	}

	private static <T extends net.minecraft.world.entity.Entity> EntityType<T> type(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	private static SoundEvent sound(String name) {
		Identifier id = id("entity.nethermaw." + name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}
}
