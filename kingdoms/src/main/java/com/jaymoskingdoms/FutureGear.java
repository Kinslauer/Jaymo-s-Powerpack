package com.jaymoskingdoms;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import org.jspecify.annotations.Nullable;

/**
 * The 3D gear the future's people wear over their crew's clothes ({@link FutureWear}; Andy's picks on the tactical gear
 * picks page, 2026-12-18: helmets, carriers, masks, night vision and packs as worn pieces, one colour per crew, future
 * only, taken only by looting the body). Drawn by Armor Model API from {@code geo/future/} and
 * {@code textures/armor/future/} ({@code FutureGearClient}), painted by {@code tools/gen_future_gear.py}:
 * <ul>
 * <li>the militia's, olive: a helmet, a night-vision helmet, a pack rig, and a sergeant's helmet and vest; their plate
 * carrier is Powers' own ({@link #POWERS_CARRIER}), drawn in the same olive;</li>
 * <li>the raiders', black: a balaclava, a goggled helmet, a plate carrier, a chest rig, an aramid vest, and a breaching
 * helmet and vest for their heavies;</li>
 * <li>the holdouts' odd pieces: an old gas mask, a respirator, a padded vest, a covert vest.</li>
 * </ul>
 * None of it is made anywhere, sold or in a creative tab, and JEI leaves it out ({@code FutureGearJei}): it comes only
 * off the future's people, from their bodies (worn pieces never drop on their own, {@link FutureWear#gear}).
 */
public final class FutureGear {
	/** Powers' plate carrier (GunGear.PLATE_CARRIER): the militia's carrier, drawn with their olive one. */
	public static final Identifier POWERS_CARRIER = Identifier.fromNamespaceAndPath("jaymospowers", "plate_carrier");

	/** Who wears a piece. */
	public enum Crew {
		MILITIA, RAIDERS, HOLDOUTS
	}

	/**
	 * Every piece: its id (also its skin's name), slot, crew, armour, toughness, how many uses per point of the slot's
	 * durability, and its model ({@code geo/future/<model>.geo.json}). A soft piece mends with leather, a plated one with iron.
	 */
	public enum Piece {
		MILITIA_HELMET("militia_helmet", ArmorType.HELMET, Crew.MILITIA, 2, 0.0F, true, "militia_helmet"),
		NIGHT_VISION_HELMET("night_vision_helmet", ArmorType.HELMET, Crew.MILITIA, 2, 0.0F, true, "night_vision_helmet"),
		FIELD_PACK_RIG("field_pack_rig", ArmorType.CHESTPLATE, Crew.MILITIA, 5, 2.0F, true, "field_pack_rig"),
		SERGEANT_HELMET("sergeant_helmet", ArmorType.HELMET, Crew.MILITIA, 2, 1.0F, true, "field_kit"),
		SERGEANT_VEST("sergeant_vest", ArmorType.CHESTPLATE, Crew.MILITIA, 5, 2.0F, true, "field_kit"),
		BALACLAVA("balaclava", ArmorType.HELMET, Crew.RAIDERS, 0, 0.0F, false, "balaclava"),
		GOGGLED_HELMET("goggled_helmet", ArmorType.HELMET, Crew.RAIDERS, 2, 0.0F, true, "goggled_helmet"),
		BLACK_PLATE_CARRIER("black_plate_carrier", ArmorType.CHESTPLATE, Crew.RAIDERS, 5, 2.0F, true, "black_plate_carrier"),
		CHEST_RIG("chest_rig", ArmorType.CHESTPLATE, Crew.RAIDERS, 1, 0.0F, false, "chest_rig"),
		ARAMID_VEST("aramid_vest", ArmorType.CHESTPLATE, Crew.RAIDERS, 4, 0.0F, false, "aramid_vest"),
		BREACHING_HELMET("breaching_helmet", ArmorType.HELMET, Crew.RAIDERS, 3, 1.0F, true, "field_kit"),
		BREACHING_VEST("breaching_vest", ArmorType.CHESTPLATE, Crew.RAIDERS, 6, 2.0F, true, "field_kit"),
		OLD_GAS_MASK("old_gas_mask", ArmorType.HELMET, Crew.HOLDOUTS, 1, 0.0F, false, "old_gas_mask"),
		RESPIRATOR("respirator", ArmorType.HELMET, Crew.HOLDOUTS, 1, 0.0F, false, "respirator"),
		PADDED_VEST("padded_vest", ArmorType.CHESTPLATE, Crew.HOLDOUTS, 4, 0.0F, false, "padded_vest"),
		COVERT_VEST("covert_vest", ArmorType.CHESTPLATE, Crew.HOLDOUTS, 3, 0.0F, false, "covert_vest");

		public final String id;
		public final ArmorType type;
		public final Crew crew;
		final int armor;
		final float toughness;
		final boolean plated;
		public final String model;
		@Nullable Item item;

		Piece(String id, ArmorType type, Crew crew, int armor, float toughness, boolean plated, String model) {
			this.id = id;
			this.type = type;
			this.crew = crew;
			this.armor = armor;
			this.toughness = toughness;
			this.plated = plated;
			this.model = model;
		}

		public @Nullable Item item() {
			return item;
		}

		/** A new one, or empty before the items are registered. */
		public ItemStack stack() {
			return item == null ? ItemStack.EMPTY : new ItemStack(item);
		}
	}

	/** Durability per point of the slot's base (as Powers' carrier: 18, so a vest lasts 288 hits). */
	static final int DURABILITY = 18, ENCHANTABILITY = 10;

	static final Map<Item, Piece> BY_ITEM = new LinkedHashMap<>();

	private FutureGear() {
	}

	static void register() {
		for (Piece piece : Piece.values()) {
			ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(piece.id));
			Item item = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).humanoidArmor(material(piece), piece.type)));
			piece.item = item;
			BY_ITEM.put(item, piece);
		}
	}

	private static ArmorMaterial material(Piece piece) {
		Map<ArmorType, Integer> defense = new EnumMap<>(ArmorType.class);
		for (ArmorType type : ArmorType.values()) {
			defense.put(type, type == piece.type ? piece.armor : 0);
		}
		ResourceKey<EquipmentAsset> asset = ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKingdoms.id("future_" + piece.id));
		Holder<SoundEvent> sound = piece.plated ? SoundEvents.ARMOR_EQUIP_IRON : SoundEvents.ARMOR_EQUIP_LEATHER;
		TagKey<Item> repair = piece.plated ? ItemTags.REPAIRS_IRON_ARMOR : ItemTags.REPAIRS_LEATHER_ARMOR;
		return new ArmorMaterial(DURABILITY, defense, ENCHANTABILITY, sound, piece.toughness, 0.0F, repair, asset);
	}

	/** Powers' plate carrier, if Powers is here. */
	public static Optional<Item> powersCarrier() {
		return BuiltInRegistries.ITEM.getOptional(POWERS_CARRIER);
	}

	/** {@code stack} is one of these pieces, or Powers' plate carrier. */
	public static boolean is(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		return BY_ITEM.containsKey(stack.getItem()) || POWERS_CARRIER.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
	}

	/** {@code wearer} has a piece of this gear on in {@code slot}. */
	static boolean wears(LivingEntity wearer, EquipmentSlot slot) {
		return is(wearer.getItemBySlot(slot));
	}
}
