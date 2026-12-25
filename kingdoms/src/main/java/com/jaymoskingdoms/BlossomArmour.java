package com.jaymoskingdoms;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** Mohknee's lamellar, road clothes and standards. One chest item carries the whole suit, including its moving skirt. */
public final class BlossomArmour {
	public record Look(String model, Identifier texture, String kind) {}

	public static final Map<Item, Look> LOOKS = new LinkedHashMap<>();
	private static final ArmorMaterial STEEL = Armory.material("blossom_steel", 26, 1, 0, 7, 3, 12,
		SoundEvents.ARMOR_EQUIP_CHAIN, 1.0F, 0, Armory.STEEL_INGOTS);
	private static final ArmorMaterial CLOTH = Armory.material("blossom_cloth", 8, 1, 0, 3, 0, 12,
		SoundEvents.ARMOR_EQUIP_LEATHER, 0, 0, ItemTags.REPAIRS_LEATHER_ARMOR);

	private BlossomArmour() {}

	static void register(List<Item> all) {
		// The same conversion that bakes the limbs writes this catalogue. No client classes on the server.
		try (var reader = new InputStreamReader(Objects.requireNonNull(BlossomArmour.class.getResourceAsStream("/blossom_armour.json")),
			StandardCharsets.UTF_8)) {
			JsonParser.parseReader(reader).getAsJsonObject().entrySet().forEach(entry -> {
				String name = entry.getKey();
				var piece = entry.getValue().getAsJsonObject();
				String kind = piece.get("kind").getAsString();
				Identifier id = JaymosKingdoms.id(name);
				ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
				Item.Properties properties = new Item.Properties().setId(key);
				if (kind.equals("mask") || kind.equals("mino") || kind.equals("banner")) {
					properties.component(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymoskingdoms.blossom_wear." + kind))));
				}
				// The masks and mino share the source's spare feet slot so the kabuto can stay on.
				Item item = switch (kind) {
					case "helm" -> new Item(properties.humanoidArmor(STEEL, ArmorType.HELMET));
					case "mask" -> new Item(properties.humanoidArmor(STEEL, ArmorType.BOOTS));
					case "suit" -> new Item(properties.humanoidArmor(STEEL, ArmorType.CHESTPLATE));
					case "robes" -> new Item(properties.humanoidArmor(CLOTH, ArmorType.CHESTPLATE));
					case "mino" -> new Item(properties.humanoidArmor(CLOTH, ArmorType.BOOTS));
					case "banner" -> standard(id, properties);
					default -> throw new IllegalArgumentException(kind);
				};
				all.add(Registry.register(BuiltInRegistries.ITEM, key, item));
				LOOKS.put(item, new Look(piece.get("model").getAsString(), JaymosKingdoms.id("textures/entity/bb/blossom/" + name + ".png"), kind));
			});
		} catch (IOException e) {
			throw new IllegalStateException("Cannot load Blossom armour", e);
		}
	}

	private static Item standard(Identifier id, Item.Properties properties) {
		var key = ResourceKey.create(Registries.BLOCK, id);
		var block = Registry.register(BuiltInRegistries.BLOCK, key, new Sashimono(BlockBehaviour.Properties.of().setId(key)
			.strength(0.8F).sound(SoundType.WOOD).noCollision().noOcclusion()));
		var worn = Equippable.builder(EquipmentSlot.LEGS).setAsset(ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKingdoms.id("sashimono")))
			.setDamageOnHurt(false).build();
		return new DoubleHighBlockItem(block, properties.stacksTo(1).component(DataComponents.EQUIPPABLE, worn));
	}
}
