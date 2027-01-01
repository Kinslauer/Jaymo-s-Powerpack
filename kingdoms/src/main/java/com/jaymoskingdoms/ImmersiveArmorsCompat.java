package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.faith.Patrons;
import com.jaymoskingdoms.player.faith.RealmFaiths;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * Immersive Armors (mod id {@value #MOD}, Conczin / Luke100000, GPL-3.0-only, shipped untouched) wired into Kingdoms by
 * registry id with no compile dependency. Slime Armor is disabled in Powers ({@code ImmersiveArmorsRules}); the nine
 * enabled sets are placed where they belong in the world:
 * <ul>
 * <li><b>Steampunk</b> ({@link #STEAMPUNK}): Steam Town guards wear varied mixed pieces of the set (1 to 3 slots per
 * guard, hashed per guard so no two all wear the same full suit), and Steam Town engineers and armourers sell it;</li>
 * <li><b>Prismarine</b> ({@link #PRISMARINE}): Tideborn haven guards and armourers;</li>
 * <li><b>Warrior</b> ({@link #WARRIOR}) and <b>Bone</b> ({@link #BONE}): human barbarian camp raiders (Warrior in cold
 * and temperate camps, Bone in dry and wild camps), and northern armourers sell Warrior;</li>
 * <li><b>Divine</b> ({@link #DIVINE}): ceremonial blessed gear for Faith-creed realm leaders and sworn-faithful
 * armourers;</li>
 * <li><b>Heavy</b> ({@link #HEAVY}): iron-rich realm veterans and armourers;</li>
 * <li><b>Wooden</b> ({@link #WOODEN}): village militia and village armourers;</li>
 * <li><b>Robe</b> ({@link #ROBE}): realm and village shepherds;</li>
 * <li><b>Wither</b> ({@link #WITHER}): rare high-tier undead spawn pieces ({@link MonsterGear}); its retaliation fires
 * every 3rd hit ({@code WitherThirdHitMixin}).</li>
 * </ul>
 */
public final class ImmersiveArmorsCompat {
	public static final String MOD = "immersive_armors";
	static final boolean LOADED = FabricLoader.getInstance().isModLoaded(MOD);

	public static final String WOODEN = "wooden", BONE = "bone", WITHER = "wither", WARRIOR = "warrior",
		HEAVY = "heavy", ROBE = "robe", DIVINE = "divine", PRISMARINE = "prismarine", STEAMPUNK = "steampunk";

	/** Prices per piece (helm, chestplate, leggings, boots) in emeralds' worth for armourer and shepherd stalls. */
	static final int[] WOODEN_PRICE = {2, 3, 3, 2};
	static final int[] BONE_PRICE = {4, 6, 5, 3};
	static final int[] WARRIOR_PRICE = {8, 13, 11, 7};
	static final int[] HEAVY_PRICE = {10, 16, 14, 9};
	static final int[] ROBE_PRICE = {5, 8, 7, 4};
	static final int[] PRISMARINE_PRICE = {9, 14, 12, 8};
	static final int[] STEAMPUNK_PRICE = {10, 16, 14, 9};
	static final int[] DIVINE_PRICE = {18, 28, 24, 16};

	/** Share of barbarian raiders that wear a piece of Warrior or Bone armour, and chance per slot for a second piece. */
	static final float RAIDER_CHANCE = 0.45F, RAIDER_EXTRA_SLOT = 0.35F;
	/** Chance a high-tier undead mob spawns in Bone (tier 3+) or Wither (tier 4) armour pieces. */
	static final float UNDEAD_BONE_CHANCE = 0.10F, UNDEAD_WITHER_CHANCE = 0.06F;
	/** Minimum favour tier for a sworn follower to buy Divine armour from a Faith-creed realm's armourer. */
	static final int DIVINE_FAVOUR_TIER = 2;

	private static final int USES = 3, XP = 6;
	private static final float PRICE_MULT = 0.05F;
	private static final String[] PIECES = {"_helmet", "_chestplate", "_leggings", "_boots"};
	static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	private ImmersiveArmorsCompat() {
	}

	/** Piece {@code slot} (0 helm to 3 boots) of {@code set}, or empty when Immersive Armors isn't loaded. */
	public static Optional<Item> piece(String set, int slot) {
		if (!LOADED || set == null || slot < 0 || slot >= PIECES.length) {
			return Optional.empty();
		}
		return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath(MOD, set + PIECES[slot]));
	}

	/**
	 * Which Steampunk pieces a Steam Town guard wears: a deterministic 1-to-3 slot subset (bitmask 1..14) per guard so
	 * every guard wears varied parts of the set alongside regular kit rather than identical full suits.
	 */
	static boolean steampunkSlot(long mobHash, int slot) {
		int mask = 1 + Math.floorMod((int) (mobHash ^ (mobHash >>> 32)), 14);
		return (mask & (1 << slot)) != 0;
	}

	/** Dresses a human barbarian camp raider in 1 or 2 pieces of Warrior (cold/temperate) or Bone (dry/wild) armour. */
	static void dressRaider(Folk folk, Climate climate) {
		if (!LOADED) {
			return;
		}
		int h = folk.getUUID().hashCode();
		if (Math.floorMod(h >>> 6, 1000) / 1000.0F >= RAIDER_CHANCE) {
			return;
		}
		String set = climate == Climate.SAVANNA || climate == Climate.DESERT || climate == Climate.BADLANDS || climate == Climate.SWAMP
			? BONE : WARRIOR;
		int primary = Math.floorMod(h >>> 16, 4);
		putIfEmptyOrLeather(folk, primary, set);
		if (Math.floorMod(h >>> 20, 1000) / 1000.0F < RAIDER_EXTRA_SLOT) {
			int secondary = (primary + 1 + Math.floorMod(h >>> 24, 3)) % 4;
			putIfEmptyOrLeather(folk, secondary, set);
		}
	}

	private static void putIfEmptyOrLeather(Folk folk, int slotIndex, String set) {
		EquipmentSlot slot = SLOTS[slotIndex];
		ItemStack cur = folk.getItemBySlot(slot);
		if (!cur.isEmpty() && !isLeather(cur)) {
			return;
		}
		piece(set, slotIndex).ifPresent(item -> folk.setItemSlot(slot, new ItemStack(item)));
	}

	private static boolean isLeather(ItemStack stack) {
		return stack.is(Items.LEATHER_HELMET) || stack.is(Items.LEATHER_CHESTPLATE)
			|| stack.is(Items.LEATHER_LEGGINGS) || stack.is(Items.LEATHER_BOOTS);
	}

	/** Optional undead set pick for {@link MonsterGear} at high world tiers (Bone at tier 3+, Wither at tier 4). */
	public static String undeadSet(int tier, RandomSource random) {
		if (!LOADED || tier < 3) {
			return null;
		}
		if (tier >= 4 && random.nextFloat() < UNDEAD_WITHER_CHANCE) {
			return WITHER;
		}
		if (random.nextFloat() < UNDEAD_BONE_CHANCE) {
			return BONE;
		}
		return null;
	}

	/** Offers added to a settlement's armourer ({@link FrontierWear}) by its faction, land and faith. */
	static void armourer(MinecraftServer server, Faction f, Player player, MerchantOffers offers) {
		if (!LOADED) {
			return;
		}
		ServerLevel level = Factions.level(server);
		if (level == null) {
			return;
		}
		if (SteamTowns.get(level, f.id()) != null) {
			sellSet(offers, STEAMPUNK, STEAMPUNK_PRICE);
			return;
		}
		if (Heritage.Kind.TIDEBORN.key().equals(Havens.of(server, f))) {
			sellSet(offers, PRISMARINE, PRISMARINE_PRICE);
			return;
		}
		if (f.type() == FactionType.VILLAGE) {
			sellSet(offers, WOODEN, WOODEN_PRICE);
			return;
		}
		if (!f.type().isRealm()) {
			return;
		}
		Climate land = Climate.at(level, f.seat());
		if (land == Climate.TAIGA || land == Climate.SNOWY) {
			sellSet(offers, WARRIOR, WARRIOR_PRICE);
		}
		if (IronVeins.near(level, f)) {
			sellSet(offers, HEAVY, HEAVY_PRICE);
		}
		Patron patron = RealmFaiths.patron(server, f);
		boolean divine = GreatWars.creed(server, f) == GreatWars.Creed.FAITH
			&& patron != null && Patrons.blessed(player, patron, DIVINE_FAVOUR_TIER);
		counter(offers, DIVINE, DIVINE_PRICE, divine);
	}

	/** Dyeable wool robes added to a settlement's shepherd stall ({@link FrontierWear}). */
	static void shepherd(MerchantOffers offers) {
		if (!LOADED) {
			return;
		}
		sellSet(offers, ROBE, ROBE_PRICE);
	}

	/** Adds Steampunk helm and chestplate to a Steam Town engineer's stall ({@link SteamTrades}). */
	static void steamEngineer(java.util.List<MerchantOffer> out) {
		if (!LOADED) {
			return;
		}
		for (int i = 0; i < 2; i++) {
			int price = STEAMPUNK_PRICE[i];
			piece(STEAMPUNK, i).ifPresent(item -> out.add(new MerchantOffer(
				new ItemCost(Items.EMERALD, price), new ItemStack(item), USES, XP, PRICE_MULT)));
		}
	}

	private static void sellSet(MerchantOffers offers, String set, int[] prices) {
		counter(offers, set, prices, true);
	}

	private static void counter(MerchantOffers offers, String set, int[] prices, boolean sold) {
		for (int i = 0; i < PIECES.length; i++) {
			int price = prices[i];
			piece(set, i).ifPresent(item -> {
				boolean there = offers.stream().anyMatch(o -> o.getResult().is(item));
				if (sold && !there) {
					offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, price), new ItemStack(item), USES, XP, PRICE_MULT));
				} else if (!sold && there) {
					offers.removeIf(o -> o.getResult().is(item));
				}
			});
		}
	}

	/** Whether {@code mob} is already wearing a piece of {@code set} in {@code slot}. */
	static boolean wears(Mob mob, String set, int slot) {
		return piece(set, slot).filter(mob.getItemBySlot(SLOTS[slot])::is).isPresent();
	}
}
