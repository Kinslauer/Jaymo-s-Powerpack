package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Hunter's Road, patch 8, "E4": a tailor sews the hunter's leathers and the alchemist's coat (Jaymo's Powers' armour sets,
 * found by id; without Powers there is nothing to sew). The Sew Armour button on a tailor's page ({@code McaScreensMixin})
 * asks which set, then which piece, and each piece costs silver at {@link Tailors#price} (a set's cheapest price is
 * {@link #LEATHERS_BASE} or {@link #COAT_BASE}): cheaper the better they like you. The pieces have no grid recipe.
 * <p>
 * The lightning robes too (the storm's, {@code storm.StormGear}; there only with Spell Engine), for {@link #ROBE_BASE}
 * silver and the copper ingots woven into each piece ({@link #ROBE_COPPER}: a hood 1, a robe 3, trousers 3, boots 2), which
 * you bring. The netherite robes are a smithing upgrade of these.
 */
public final class TailorWear {
	/** The MCA command (the button's id, less "gui.button."). */
	public static final String COMMAND = "tailor_wear";
	/** The cheapest tailor's price (silver) for one piece of the leathers and of the coat. */
	static final int LEATHERS_BASE = 8, COAT_BASE = 12, ROBE_BASE = 14;
	/** The copper ingots a lightning robe piece takes, head to feet. */
	static final int[] ROBE_COPPER = {1, 3, 3, 2};

	/** A set a tailor sews: its id namespace and stem, its pieces' names, the cheapest price of a piece, and copper ingots a piece (or null). */
	private record Set(String namespace, String stem, String[] parts, int base, int @Nullable [] copper) {
		/** The piece by the set's stem and the part's name, or, in a set of odd pieces, by its own id. */
		Item piece(String part) {
			return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath(this.namespace, this.stem + "_" + part))
				.or(() -> BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath(this.namespace, part))).orElse(null);
		}

		int copper(String part) {
			if (this.copper == null) {
				return 0;
			}
			for (int i = 0; i < this.parts.length; i++) {
				if (this.parts[i].equals(part)) {
					return this.copper[i];
				}
			}
			return 0;
		}
	}

	private static final String[] PARTS = {"helmet", "chestplate", "leggings", "boots"};
	/** The cloth among theblackchimera's eastern pieces that comes in one make, and his cowl and tunic. */
	private static final String[] EASTERN = {"ninja_armour", "ninja_leggings", "headband", "tengu_mask", "roningasa", "sandogasa", "toroigasa",
		"travellers_robe", "travellers_leggings", "mongol_deel", "hooded_cowl", "tunic"};
	private static final List<Set> SETS = List.of(new Set("jaymospowers", "hunters_leathers", PARTS, LEATHERS_BASE, null),
		new Set(JaymosKingdoms.MOD_ID, "ronin", sewn("ronin_"), LEATHERS_BASE, null),
		new Set(JaymosKingdoms.MOD_ID, "sashimono", sewn("sashimono_"), LEATHERS_BASE, null),
		new Set(JaymosKingdoms.MOD_ID, "guardian_habit", sewn("guardian_habit_"), LEATHERS_BASE, null),
		new Set(JaymosKingdoms.MOD_ID, "road_rags", sewn("road_rags_"), LEATHERS_BASE, null),
		new Set(JaymosKingdoms.MOD_ID, "eastern", EASTERN, LEATHERS_BASE, null),
		blossom("jinbaori"), blossom("cloak"), blossom("surcoat_black_dragon"), blossom("surcoat_black_eagle"), blossom("surcoat_cross"),
		new Set("jaymospowers", "alchemists_coat", PARTS, COAT_BASE, null),
		new Set(JaymosKingdoms.MOD_ID, "lightning_robe", new String[] {"head", "chest", "legs", "feet"}, ROBE_BASE, ROBE_COPPER));

	/** One of theblackchimera's coats in every colour he made it. */
	private static Set blossom(String stem) {
		return new Set(JaymosKingdoms.MOD_ID, stem, sewn(stem + "_"), LEATHERS_BASE, null);
	}

	private static String[] sewn(String prefix) {
		return BlossomArmour.LOOKS.keySet().stream().map(item -> BuiltInRegistries.ITEM.getKey(item).getPath())
			.filter(id -> id.startsWith(prefix)).map(id -> id.substring(prefix.length())).toArray(String[]::new);
	}

	private TailorWear() {
	}

	/** The Sew Armour button: which set, then which piece. */
	public static void ask(ServerPlayer player, Villager villager) {
		ServerLevel level = (ServerLevel)villager.level();
		if (!Tailors.is(villager)) {
			Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.not"), Speech.WHITE);
			return;
		}
		List<Set> sets = new ArrayList<>();
		for (Set set : SETS) {
			if (set.piece(set.parts()[0]) != null) {
				sets.add(set);
			}
		}
		if (sets.isEmpty()) {
			Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.no_hats"), Speech.WHITE);
			return;
		}
		List<Component> options = new ArrayList<>();
		List<Boolean> enabled = new ArrayList<>();
		for (Set set : sets) {
			options.add(Component.translatable("tailor.jaymoskingdoms.wear_set." + set.stem()));
			enabled.add(true);
		}
		options.add(Component.translatable("talk.jaymoskingdoms.errands.leave"));
		enabled.add(true);
		ZFighterFolk.ask(player, villager, Component.translatable("tailor.jaymoskingdoms.wear_which"), options, enabled, pick -> {
			if (pick >= 0 && pick < sets.size()) {
				pieces(player, villager, sets.get(pick));
			}
		});
	}

	private static void pieces(ServerPlayer player, Villager villager, Set set) {
		List<Item> items = new ArrayList<>();
		List<Integer> copper = new ArrayList<>();
		List<Component> options = new ArrayList<>();
		List<Boolean> enabled = new ArrayList<>();
		int price = Tailors.price(villager, player, set.base());
		for (String part : set.parts()) {
			Item item = set.piece(part);
			if (item != null) {
				items.add(item);
				copper.add(set.copper(part));
				options.add(set.copper(part) > 0
					? Component.translatable("tailor.jaymoskingdoms.robe_option", new ItemStack(item).getHoverName(), price, set.copper(part))
					: Component.translatable("tailor.jaymoskingdoms.hat_option", new ItemStack(item).getHoverName(), price));
				enabled.add(true);
			}
		}
		options.add(Component.translatable("talk.jaymoskingdoms.errands.leave"));
		enabled.add(true);
		ZFighterFolk.ask(player, villager, Component.translatable("tailor.jaymoskingdoms.wear_fee", price), options, enabled, pick -> {
			if (pick >= 0 && pick < items.size()) {
				sell(player, villager, items.get(pick), price, copper.get(pick));
			}
		});
	}

	private static void sell(ServerPlayer player, Villager villager, Item piece, int price, int copper) {
		ServerLevel level = (ServerLevel)villager.level();
		if (!player.isCreative()) {
			if (copper > 0 && player.getInventory().countItem(Items.COPPER_INGOT) < copper) {
				Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.robe_no_copper", copper), Speech.WHITE);
				return;
			}
			if (!Money.canPay(player, Money.worth(price))) {
				Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.hat_cant_pay", price), Speech.WHITE);
				return;
			}
			Money.charge(player, Money.worth(price));
			takeCopper(player, copper);
		}
		ItemStack stack = new ItemStack(piece);
		Component name = stack.getHoverName();
		player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
		Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.hat_sold", name, price), Speech.WHITE);
	}

	private static void takeCopper(ServerPlayer player, int count) {
		for (int i = 0; i < player.getInventory().getContainerSize() && count > 0; i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (stack.is(Items.COPPER_INGOT)) {
				int take = Math.min(count, stack.getCount());
				stack.shrink(take);
				count -= take;
			}
		}
	}
}
