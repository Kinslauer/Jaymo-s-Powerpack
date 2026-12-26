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
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.jspecify.annotations.Nullable;

/**
 * theblackchimera's worn pieces. His Chimera's Knights (blossom_armour.json, tools/chimera_armour.py): Mohknee's lamellar,
 * road clothes and standards, one chest item carrying the whole suit and its moving skirt. His Epic Knights
 * (eastern_armour.json, tools/chimera_eastern.py): the samurai's and the ashigaru's armour with its own leggings, the steppe's,
 * the Saracens' and the mountain pattern, and the helms, coats and cloaks the Java Epic Knights hasn't got. His road folk's own clothes (road_armour.json,
 * tools/chimera_folk.py): the bandits' rags, the monks' habits. What a piece is
 * made of is the name of its equipment asset, and Jaymo's Powers' smithing anvil reads that: {@code blossom_steel} takes
 * folded steel, {@code knights_steel} steel, {@code knights_iron} iron. Cloth is sewn by a tailor ({@link TailorWear}).
 */
public final class BlossomArmour {
	/** A piece's baked shape, its skin, the part of the skin that takes a dye (or null), and what kind of piece it is. */
	public record Look(String model, Identifier texture, @Nullable Identifier dyed, String kind) {
		/** Worn over the chest: it gives where the wearer's body does. */
		public boolean overChest() {
			return this.kind.equals("suit") || this.kind.equals("robes") || this.kind.equals("coat");
		}
	}

	public static final Map<Item, Look> LOOKS = new LinkedHashMap<>();
	private static final ArmorMaterial STEEL = Armory.material("blossom_steel", 26, 1, 5, 7, 3, 12,
		SoundEvents.ARMOR_EQUIP_CHAIN, 1.0F, 0, Armory.STEEL_INGOTS);
	private static final ArmorMaterial CLOTH = Armory.material("blossom_cloth", 8, 1, 2, 3, 1, 12,
		SoundEvents.ARMOR_EQUIP_LEATHER, 0, 0, ItemTags.REPAIRS_LEATHER_ARMOR);
	private static final TagKey<Item> ASHIGARU_REPAIRS = TagKey.create(Registries.ITEM, JaymosKingdoms.id("ashigaru_repairs"));
	private static final TagKey<Item> MOUNTAIN_REPAIRS = TagKey.create(Registries.ITEM, JaymosKingdoms.id("mountain_pattern_repairs"));
	/** What the eastern and medieval pieces are made of, by the catalogue's "stuff". The levy's three weights are iron, and stay under it or level with it. */
	private static final Map<String, ArmorMaterial> STUFF = Map.of(
		"samurai", STEEL,
		"cloth", CLOTH,
		"ashigaru_light", Armory.material("knights_iron", 12, 1, 3, 4, 2, 10, SoundEvents.ARMOR_EQUIP_CHAIN, 0, 0, ASHIGARU_REPAIRS),
		"ashigaru", Armory.material("knights_iron", 15, 1, 4, 5, 2, 10, SoundEvents.ARMOR_EQUIP_CHAIN, 0, 0, ASHIGARU_REPAIRS),
		"ashigaru_heavy", Armory.material("knights_iron", 18, 1, 4, 6, 2, 10, SoundEvents.ARMOR_EQUIP_CHAIN, 0.5F, 0, ASHIGARU_REPAIRS),
		"iron", Armory.material("knights_iron", 18, 1, 5, 6, 2, 10, SoundEvents.ARMOR_EQUIP_CHAIN, 0.5F, 0, ItemTags.REPAIRS_IRON_ARMOR),
		"steppe", Armory.material("knights_steel", 24, 1, 5, 7, 3, 12, SoundEvents.ARMOR_EQUIP_CHAIN, 1.0F, 0, Armory.STEEL_INGOTS),
		"mountain", Armory.material("knights_steel", 28, 3, 6, 7, 3, 10, SoundEvents.ARMOR_EQUIP_IRON, 2.0F, 0.05F, MOUNTAIN_REPAIRS),
		"plate", Armory.material("knights_steel", 28, 3, 6, 7, 3, 10, SoundEvents.ARMOR_EQUIP_IRON, 2.0F, 0.05F, Armory.STEEL_INGOTS));

	private BlossomArmour() {}

	static void register(List<Item> all) {
		register("/blossom_armour.json", all);
		register("/eastern_armour.json", all);
		register("/road_armour.json", all);
	}

	private static void register(String catalogue, List<Item> all) {
		// The same conversion that bakes the limbs writes this catalogue. No client classes on the server.
		try (var reader = new InputStreamReader(Objects.requireNonNull(BlossomArmour.class.getResourceAsStream(catalogue)),
			StandardCharsets.UTF_8)) {
			JsonParser.parseReader(reader).getAsJsonObject().entrySet().forEach(entry -> {
				String name = entry.getKey();
				var piece = entry.getValue().getAsJsonObject();
				String kind = piece.get("kind").getAsString();
				Identifier id = JaymosKingdoms.id(name);
				ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
				Item.Properties properties = new Item.Properties().setId(key);
				ArmorMaterial stuff = piece.has("stuff") ? Objects.requireNonNull(STUFF.get(piece.get("stuff").getAsString())) : null;
				if (kind.equals("mask") || kind.equals("mino") || kind.equals("coat") || kind.equals("banner")) {
					properties.component(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymoskingdoms.blossom_wear." + kind))));
				}
				// The masks, the mino and the coats share the source's spare feet slot so the kabuto and armour can stay on.
				Item item = switch (kind) {
					case "helm" -> new Item(properties.humanoidArmor(Objects.requireNonNullElse(stuff, STEEL), ArmorType.HELMET));
					case "hat" -> new Item(properties.humanoidArmor(CLOTH, ArmorType.HELMET));
					case "mask" -> new Item(properties.humanoidArmor(STEEL, ArmorType.BOOTS));
					case "suit" -> new Item(properties.humanoidArmor(Objects.requireNonNullElse(stuff, STEEL), ArmorType.CHESTPLATE));
					case "robes" -> new Item(properties.humanoidArmor(CLOTH, ArmorType.CHESTPLATE));
					case "legs" -> new Item(properties.humanoidArmor(Objects.requireNonNull(stuff), ArmorType.LEGGINGS));
					case "mino", "coat" -> new Item(properties.humanoidArmor(CLOTH, ArmorType.BOOTS));
					case "banner" -> standard(id, properties);
					default -> throw new IllegalArgumentException(kind);
				};
				all.add(Registry.register(BuiltInRegistries.ITEM, key, item));
				LOOKS.put(item, new Look(piece.get("model").getAsString(), skin(name), piece.has("dyed") ? skin(name + "_dyed") : null, kind));
			});
		} catch (IOException e) {
			throw new IllegalStateException("Cannot load Blossom armour", e);
		}
	}

	private static Identifier skin(String name) {
		return JaymosKingdoms.id("textures/entity/bb/blossom/" + name + ".png");
	}

	/** One of these pieces by its id, or empty where there is none by that name. */
	static ItemStack piece(String name) {
		return BuiltInRegistries.ITEM.getOptional(JaymosKingdoms.id(name)).filter(LOOKS::containsKey).map(ItemStack::new).orElse(ItemStack.EMPTY);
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
