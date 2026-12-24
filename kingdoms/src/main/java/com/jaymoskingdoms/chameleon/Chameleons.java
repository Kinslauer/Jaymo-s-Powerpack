package com.jaymoskingdoms.chameleon;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.Beasts;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Cold Sweat's chameleon and its molt armour (Andy's Cold Sweat picks, 2026-12-24), ported from Cold Sweat by Mikul
 * (GPL-3.0, an unofficial port with his blessing; {@code licenses/cold-sweat/}).
 * <ul>
 * <li>The {@link Chameleon}: in jungles (Cold Sweat's weights: jungle and bamboo jungle 80, sparse jungle 35, desert 1),
 * alone.</li>
 * <li><b>Chameleon molt</b> ({@code c:scales/chameleon}): the skin it sheds (pull it off when it's loose, or it flakes
 * away) and drops. Four pieces of <b>molt armour</b> sewn from it (Cold Sweat's numbers: defence 2, 6, 5, 2, durability
 * 12, enchantability 15) adapt to the land: they keep the cold off in the cold and the heat off in the heat
 * ({@code jaymoskitchen:adaptive_clothing}), and turn red or blue to show it.</li>
 * </ul>
 */
public final class Chameleons {
	public static final TagKey<Item> TAMING = itemTag("chameleon/taming");
	public static final TagKey<Item> FIND_HOT = itemTag("chameleon/find_hot_biomes");
	public static final TagKey<Item> FIND_COLD = itemTag("chameleon/find_cold_biomes");
	public static final TagKey<Item> FIND_HUMID = itemTag("chameleon/find_humid_biomes");
	public static final TagKey<Item> SCALES = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "scales/chameleon"));
	public static final TagKey<EntityType<?>> EATS = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("chameleon_eats"));

	/** Cold Sweat's molt: durability 12, defence helmet 2, chest 6, legs 5, boots 2, enchantability 15. */
	static final ArmorMaterial MOLT_MATERIAL = new ArmorMaterial(12, ArmorMaterials.makeDefense(2, 5, 6, 2, 6), 15,
		SoundEvents.ARMOR_EQUIP_LEATHER, 0.0F, 0.0F, SCALES, ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKingdoms.id("chameleon")));

	/** On a tossed item: the chameleon it was tossed to (not saved). */
	public static final AttachmentType<UUID> RECIPIENT = AttachmentRegistry.create(JaymosKingdoms.id("chameleon_recipient"));

	/** Spawn weights (Cold Sweat's). */
	static final int JUNGLE_WEIGHT = 80, SPARSE_WEIGHT = 35, DESERT_WEIGHT = 1;

	public static EntityType<Chameleon> CHAMELEON;
	public static Item MOLT, HELMET, CHESTPLATE, LEGGINGS, BOOTS;
	public static SoundEvent AMBIENT, HURT, DEATH, FIND, SHED, SHED_READY, SHED_FAIL, TONGUE_IN, TONGUE_OUT;

	/** Work waiting a few ticks on the server thread (game time it's due, and what). */
	private record Later(long due, Runnable run) {
	}

	private static final List<Later> LATER = new ArrayList<>();

	private Chameleons() {
	}

	public static void register() {
		AMBIENT = sound("ambient");
		HURT = sound("hurt");
		DEATH = sound("death");
		FIND = sound("find");
		SHED = sound("shed");
		SHED_READY = sound("shed.ready");
		SHED_FAIL = sound("shed.fail");
		TONGUE_IN = sound("tongue.in");
		TONGUE_OUT = sound("tongue.out");

		CHAMELEON = Beasts.type("chameleon", EntityType.Builder.of(Chameleon::new, MobCategory.CREATURE).sized(0.75F, 0.65F).eyeHeight(0.35F)
			.clientTrackingRange(10), Chameleon.createAttributes());
		SpawnPlacements.register(CHAMELEON, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Animal::checkAnimalSpawnRules);
		BiomeModifications.addSpawn(BiomeSelectors.includeByKey(Biomes.JUNGLE, Biomes.BAMBOO_JUNGLE), MobCategory.CREATURE, CHAMELEON, JUNGLE_WEIGHT, 1, 1);
		BiomeModifications.addSpawn(BiomeSelectors.includeByKey(Biomes.SPARSE_JUNGLE), MobCategory.CREATURE, CHAMELEON, SPARSE_WEIGHT, 1, 1);
		BiomeModifications.addSpawn(BiomeSelectors.includeByKey(Biomes.DESERT), MobCategory.CREATURE, CHAMELEON, DESERT_WEIGHT, 1, 1);

		MOLT = item("chameleon_molt", new Item.Properties());
		HELMET = item("chameleon_helmet", new Item.Properties().humanoidArmor(MOLT_MATERIAL, ArmorType.HELMET));
		CHESTPLATE = item("chameleon_chestplate", new Item.Properties().humanoidArmor(MOLT_MATERIAL, ArmorType.CHESTPLATE));
		LEGGINGS = item("chameleon_leggings", new Item.Properties().humanoidArmor(MOLT_MATERIAL, ArmorType.LEGGINGS));
		BOOTS = item("chameleon_boots", new Item.Properties().humanoidArmor(MOLT_MATERIAL, ArmorType.BOOTS));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> output.accept(MOLT));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			Item after = Items.TURTLE_HELMET;
			for (Item piece : List.of(HELMET, CHESTPLATE, LEGGINGS, BOOTS)) {
				output.insertAfter(after, piece);
				after = piece;
			}
		});

		ServerTickEvents.END_SERVER_TICK.register(Chameleons::tick);
	}

	/** Run {@code run} on the server thread {@code ticks} from now. */
	static void later(MinecraftServer server, int ticks, Runnable run) {
		LATER.add(new Later(server.overworld().getGameTime() + ticks, run));
	}

	private static void tick(MinecraftServer server) {
		if (LATER.isEmpty()) {
			return;
		}
		long now = server.overworld().getGameTime();
		List<Later> due = new ArrayList<>();
		LATER.removeIf(later -> later.due() <= now && due.add(later));
		due.forEach(later -> later.run().run());
	}

	private static TagKey<Item> itemTag(String path) {
		return TagKey.create(Registries.ITEM, JaymosKingdoms.id(path));
	}

	private static SoundEvent sound(String name) {
		Identifier id = JaymosKingdoms.id("chameleon." + name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	private static Item item(String id, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
	}
}
