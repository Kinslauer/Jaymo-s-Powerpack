package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Classes;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.jspecify.annotations.Nullable;

/**
 * The commissioned officer's armour (Mythos k9, Andy's picks 2026-12-09): Mercenaries &amp; Artificers' Artillerist armour
 * (CC0, cleannrooster; kingdoms/tools/gen_officer_armour.py), its stone, plume and trim in the colour of the realm that
 * gave the commission (the piece's dyed colour). Three tiers: iron, steel (a toughness more) and netherite (smithed from
 * either). Anyone can wear it; a Marksman shoots {@link #RANGED_PER_PIECE} harder for each piece on ({@link #rangedBonus}).
 * <p>
 * Worn by the officers of a realm's guns (one gunner in a battery, {@link #OFFICER_RANGE}) and the captain of a merchant
 * caravan's escort ({@link #TAG}); a realm's armourers sell it, in its colours, to a Marksman it honours
 * ({@link #HONOURED_REP} or better).
 */
public final class OfficerArmour {
	/** Mobs that hold a realm's commission: they wear this armour in its colours. */
	public static final String TAG = "jaymoskingdoms.officer";
	/** A Marksman's ranged damage, more for each piece worn. */
	static final float RANGED_PER_PIECE = 0.03F;
	/** One officer to a battery: a gunner with no officer of its realm this near becomes one. */
	static final double OFFICER_RANGE = 32.0;
	/** The standing ({@link Reputation#word}: honoured) a Marksman needs with a realm to buy its commission. */
	static final int HONOURED_REP = 400;
	/** Emeralds a piece, helmet, chestplate, leggings and boots (by {@link ArmorType#ordinal}). */
	static final int[] IRON_PRICE = {12, 22, 18, 10}, STEEL_PRICE = {16, 28, 24, 14};
	/** The stone's green, as M&amp;A drew it, on a piece no realm has coloured. */
	public static final int UNCOLOURED = 0x9DE09D;

	public enum Tier {
		IRON, STEEL, NETHERITE;

		final String key = this.name().toLowerCase(java.util.Locale.ROOT);
	}

	/** Durability, defence (boots, leggings, chest, helmet), enchantability 20 (M&amp;A's), toughness, knockback resistance. */
	static final ArmorMaterial IRON = material("officer_iron", 20, 3, 6, 8, 3, 0.0F, 0.0F, ItemTags.REPAIRS_IRON_ARMOR);
	static final ArmorMaterial STEEL = material("officer_steel", 28, 3, 6, 8, 3, 1.0F, 0.0F, Armory.STEEL_INGOTS);
	static final ArmorMaterial NETHERITE = material("officer_netherite", 37, 3, 6, 8, 3, 3.0F, 0.1F, ItemTags.REPAIRS_NETHERITE_ARMOR);

	private static final ArmorType[] TYPES = {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS};
	/** Every piece, by tier and type. */
	public static final Map<Tier, Map<ArmorType, Item>> PIECES = new EnumMap<>(Tier.class);

	private OfficerArmour() {
	}

	private static ArmorMaterial material(String name, int durability, int boots, int legs, int chest, int helm, float toughness, float knockback,
		net.minecraft.tags.TagKey<Item> repair) {
		ResourceKey<EquipmentAsset> asset = ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKingdoms.id(name));
		return new ArmorMaterial(durability, ArmorMaterials.makeDefense(boots, legs, chest, helm, chest), 20,
			name.endsWith("netherite") ? SoundEvents.ARMOR_EQUIP_NETHERITE : SoundEvents.ARMOR_EQUIP_IRON, toughness, knockback, repair, asset);
	}

	static void register() {
		List<Item> all = new ArrayList<>();
		for (Tier tier : Tier.values()) {
			ArmorMaterial material = tier == Tier.IRON ? IRON : tier == Tier.STEEL ? STEEL : NETHERITE;
			Map<ArmorType, Item> pieces = new LinkedHashMap<>();
			for (ArmorType type : TYPES) {
				ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("officer_" + tier.key + "_" + type.getName()));
				Item.Properties props = new Item.Properties().setId(key).humanoidArmor(material, type);
				if (tier == Tier.NETHERITE) {
					props = props.fireResistant();
				}
				Item item = Registry.register(BuiltInRegistries.ITEM, key, new Item(props));
				pieces.put(type, item);
				all.add(item);
			}
			PIECES.put(tier, pieces);
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			Item after = Items.NETHERITE_BOOTS;
			for (Item item : all) {
				output.insertAfter(after, item);
				after = item;
			}
		});
	}

	/** Whether {@code stack} is a piece of the officer's armour. */
	public static boolean is(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		for (Map<ArmorType, Item> pieces : PIECES.values()) {
			if (pieces.containsValue(stack.getItem())) {
				return true;
			}
		}
		return false;
	}

	/** How many pieces {@code wearer} has on. */
	public static int pieces(LivingEntity wearer) {
		int n = 0;
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			if (is(wearer.getItemBySlot(slot))) {
				n++;
			}
		}
		return n;
	}

	/** What a Marksman's ranged blows are multiplied by for the pieces they wear (1 for anyone else). */
	public static float rangedBonus(ServerPlayer shooter) {
		return Classes.is(shooter, Classes.PlayerClass.MARKSMAN) ? 1.0F + RANGED_PER_PIECE * pieces(shooter) : 1.0F;
	}

	/** One piece in {@code f}'s colours (uncoloured with no realm). */
	public static ItemStack stack(Tier tier, ArmorType type, @Nullable Faction f, @Nullable MinecraftServer server) {
		Item item = PIECES.get(tier).get(type);
		ItemStack stack = item == null ? ItemStack.EMPTY : new ItemStack(item);
		if (!stack.isEmpty()) {
			stack.set(DataComponents.DYED_COLOR, new DyedItemColor(colour(f, server)));
		}
		return stack;
	}

	/** {@code f}'s colour, as its folk wear it. */
	static int colour(@Nullable Faction f, @Nullable MinecraftServer server) {
		return f == null || server == null ? UNCOLOURED : f.styleColor(server).getTextureDiffuseColor() & 0xFFFFFF;
	}

	/** The tier an officer of {@code f} wears: steel for a prosperous realm, else iron. */
	static Tier issued(MinecraftServer server, @Nullable Faction f) {
		return f != null && Wealth.atLeast(server, f, Wealth.Tier.PROSPEROUS) ? Tier.STEEL : Tier.IRON;
	}

	/** The piece an officer of {@code f} wears in {@code slot} (empty for a hand). */
	static ItemStack issue(MinecraftServer server, @Nullable Faction f, EquipmentSlot slot) {
		for (ArmorType type : TYPES) {
			if (type.getSlot() == slot) {
				return stack(issued(server, f), type, f, server);
			}
		}
		return ItemStack.EMPTY;
	}

	/** Puts the whole set on {@code mob} in {@code f}'s colours and marks it an officer; nothing drops but by chance. */
	static void dress(net.minecraft.world.entity.Mob mob, @Nullable Faction f) {
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return;
		}
		mob.addTag(TAG);
		for (ArmorType type : TYPES) {
			mob.setItemSlot(type.getSlot(), stack(issued(server, f), type, f, server));
			mob.setDropChance(type.getSlot(), 0.085F);
		}
	}

	/**
	 * Whether {@code gunner} (a realm's gunner, from {@link FrontierWear#issue}) is its battery's officer: it already is, or
	 * no officer of its realm stands within {@link #OFFICER_RANGE}, and then it becomes one.
	 */
	static boolean officer(LivingEntity gunner) {
		if (gunner.entityTags().contains(TAG)) {
			return true;
		}
		boolean taken = !gunner.level().getEntitiesOfClass(LivingEntity.class, gunner.getBoundingBox().inflate(OFFICER_RANGE),
			e -> e != gunner && e.isAlive() && e.entityTags().contains(TAG) && !e.entityTags().contains(CAPTAIN_TAG)).isEmpty();
		if (taken) {
			return false;
		}
		gunner.addTag(TAG);
		return true;
	}

	/** A caravan escort's captain (an officer, but not of a battery: guns near him still get their own). */
	static final String CAPTAIN_TAG = "jaymoskingdoms.caravan_captain";

	// ---- the commission ----------------------------------------------------------------------------------------------

	/**
	 * (from {@link FrontierWear#offers}, an armourer of {@code f}) the commission on the counter: iron, and steel in a
	 * prosperous realm, in its colours, for a Marksman it honours; off the counter for anyone else.
	 */
	static void armourer(MinecraftServer server, Faction f, Player player, MerchantOffers offers) {
		offers.removeIf(o -> is(o.getResult()));
		if (!f.type().isRealm() || !(player instanceof ServerPlayer sp) || !Classes.is(sp, Classes.PlayerClass.MARKSMAN)
			|| Reputation.get(sp, f.id()) < HONOURED_REP) {
			return;
		}
		for (ArmorType type : TYPES) {
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, IRON_PRICE[type.ordinal()]), stack(Tier.IRON, type, f, server),
				FrontierWear.USES, FrontierWear.XP, FrontierWear.PRICE_MULT));
		}
		if (Wealth.atLeast(server, f, Wealth.Tier.PROSPEROUS)) {
			for (ArmorType type : TYPES) {
				offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, STEEL_PRICE[type.ordinal()]), stack(Tier.STEEL, type, f, server),
					FrontierWear.USES, FrontierWear.XP, FrontierWear.PRICE_MULT));
			}
		}
	}
}
