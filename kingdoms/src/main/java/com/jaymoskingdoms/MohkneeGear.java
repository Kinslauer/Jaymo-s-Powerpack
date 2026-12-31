package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.ShieldBearers;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;

/**
 * What a Mohknee tribe wears and carries besides its red iron axes (otherworld-1, Andy 2026-12-05):
 * <ul>
 * <li>The <b>red iron shield</b>: a wooden shield rimmed with red iron. A vanilla shield's numbers and a little more
 * durability. A raider carries one now and then ({@link #SHIELD_ONE_IN}), the chief always ({@link #arm}).</li>
 * <li>The <b>riveted hide</b> set (cap, coat, leggings, boots): hide with red iron rivets, between leather and chain.
 * It carries the tribe's marks as a second, dyeable layer: ochre when undyed, and on a raider the colour of the tribe's
 * banner ({@link #wear}). A player can dye their own, as leather.</li>
 * </ul>
 * The art is {@code tools/gen_red_ironstone.py}'s; the shield is drawn by {@code RedIronShieldRenderer} on the client.
 */
public final class MohkneeGear {
	// ================================================================================================================
	// Tuning
	/** A raider carries a red iron shield one time in this many (the chief always does). */
	static final int SHIELD_ONE_IN = 3;
	/** The red iron shield's durability: vanilla's 336 and a little more. */
	static final int SHIELD_DURABILITY = 400;
	/** A vanilla shield's raise delay, and its block of everything within the arc. */
	static final float SHIELD_DELAY = 0.25F;
	/** The riveted hide's numbers: between leather (5; 1 2 3 1) and chain (15; 1 4 5 2). Durability multiplier, enchantability. */
	static final int HIDE_DURABILITY = 10, HIDE_ENCHANTABILITY = 13;
	/** Defence by piece: boots, leggings, chestplate, helmet, and a horse's body. */
	static final int HIDE_BOOTS = 1, HIDE_LEGGINGS = 3, HIDE_CHESTPLATE = 4, HIDE_HELMET = 1, HIDE_BODY = 4;
	/** The marks' colour on a coat nobody has dyed (tools/gen_red_ironstone.py's OCHRE). */
	static final int OCHRE = 0xCC7722;
	/** One raider in this many wears the hide cap (as the plain leather cap before it). */
	static final int CAP_ONE_IN = 3;
	// ================================================================================================================

	/** What mends the hide: leather or a red iron ingot ({@code tags/item/riveted_hide_repairs.json}). */
	static final TagKey<Item> HIDE_MENDS = TagKey.create(Registries.ITEM, JaymosKingdoms.id("riveted_hide_repairs"));
	static final ArmorMaterial HIDE = new ArmorMaterial(HIDE_DURABILITY, net.minecraft.world.item.equipment.ArmorMaterials.makeDefense(
		HIDE_BOOTS, HIDE_LEGGINGS, HIDE_CHESTPLATE, HIDE_HELMET, HIDE_BODY), HIDE_ENCHANTABILITY, SoundEvents.ARMOR_EQUIP_LEATHER, 0.0F, 0.0F,
		HIDE_MENDS, ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKingdoms.id("riveted_hide")));

	public static Item SHIELD;
	/** The four pieces by {@link ArmorType}. */
	public static final Map<ArmorType, Item> PIECES = new LinkedHashMap<>();

	private MohkneeGear() {
	}

	static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("red_iron_shield"));
		SHIELD = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key)
			.durability(SHIELD_DURABILITY)
			.repairable(RedIronstone.MENDS)
			.equippableUnswappable(EquipmentSlot.OFFHAND)
			.delayedComponent(DataComponents.BLOCKS_ATTACKS, context -> new BlocksAttacks(SHIELD_DELAY, 1.0F,
				List.of(new BlocksAttacks.DamageReduction(90.0F, Optional.empty(), 0.0F, 1.0F)),
				new BlocksAttacks.ItemDamageFunction(3.0F, 1.0F, 1.0F),
				Optional.of(context.getOrThrow(DamageTypeTags.BYPASSES_SHIELD)),
				Optional.of(SoundEvents.SHIELD_BLOCK),
				Optional.of(SoundEvents.SHIELD_BREAK)))
			.component(DataComponents.BREAK_SOUND, SoundEvents.SHIELD_BREAK)));
		for (ArmorType type : new ArmorType[] {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS}) {
			ResourceKey<Item> pieceKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("riveted_hide_" + type.getName()));
			PIECES.put(type, Registry.register(BuiltInRegistries.ITEM, pieceKey, new Item(new Item.Properties().setId(pieceKey)
				.humanoidArmor(HIDE, type).component(DataComponents.DYED_COLOR, new DyedItemColor(OCHRE)))));
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			output.insertAfter(Items.SHIELD, SHIELD);
			Item after = Items.LEATHER_BOOTS;
			for (Item piece : PIECES.values()) {
				output.insertAfter(after, piece);
				after = piece;
			}
		});
	}

	/** {@code stack} is one of the riveted hide pieces. */
	static boolean isHide(ItemStack stack) {
		return PIECES.containsValue(stack.getItem());
	}

	/** One piece of the hide set, marked in {@code tribe} (the colour of its banner). */
	static ItemStack wear(ArmorType type, DyeColor tribe) {
		ItemStack piece = new ItemStack(PIECES.get(type));
		piece.set(DataComponents.DYED_COLOR, new DyedItemColor(tribe.getTextureDiffuseColor() & 0xFFFFFF));
		return piece;
	}

	/**
	 * A Mohknee raider's dress: the riveted hide coat and leggings in his tribe's marks, and a hide cap on some. (The
	 * chief keeps his own furs and plate, {@link RedIronstone#arm}.)
	 */
	static void dress(Mob mob, DyeColor tribe) {
		mob.setItemSlot(EquipmentSlot.CHEST, wear(ArmorType.CHESTPLATE, tribe));
		mob.setItemSlot(EquipmentSlot.LEGS, wear(ArmorType.LEGGINGS, tribe));
		mob.setItemSlot(EquipmentSlot.HEAD, mob.getRandom().nextInt(CAP_ONE_IN) == 0 ? wear(ArmorType.HELMET, tribe) : ItemStack.EMPTY);
	}

	/** A red iron shield in the off hand: a battered one, as the wild's shields are ({@link ShieldBearers#WORN_MIN}). */
	static void shield(Mob mob) {
		ItemStack shield = new ItemStack(SHIELD);
		int max = shield.getMaxDamage();
		shield.setDamageValue(Math.round(max * (ShieldBearers.WORN_MIN * mob.getRandom().nextFloat())));
		mob.setItemSlot(EquipmentSlot.OFFHAND, shield);
	}

	/** {@link #shield} in place of any plain one, if {@code mob} fights one-handed ({@link ShieldBearers#canBear}). */
	static void shieldIfBearing(Mob mob) {
		ItemStack plain = mob.getOffhandItem();
		mob.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		if (ShieldBearers.canBear(mob)) {
			shield(mob);
		} else {
			mob.setItemSlot(EquipmentSlot.OFFHAND, plain);
		}
	}
}
