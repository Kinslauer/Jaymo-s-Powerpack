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

/**
 * Hunter's Road, patch 8, "E4": a tailor sews the hunter's leathers and the alchemist's coat (Jaymo's Powers' armour sets,
 * found by id; without Powers there is nothing to sew). The Sew Armour button on a tailor's page ({@code McaScreensMixin})
 * asks which set, then which piece, and each piece costs silver at {@link Tailors#price} (a set's cheapest price is
 * {@link #LEATHERS_BASE} or {@link #COAT_BASE}): cheaper the better they like you. The pieces have no grid recipe.
 */
public final class TailorWear {
	/** The MCA command (the button's id, less "gui.button."). */
	public static final String COMMAND = "tailor_wear";
	/** The cheapest tailor's price (silver) for one piece of the leathers and of the coat. */
	static final int LEATHERS_BASE = 8, COAT_BASE = 12;

	/** A set a tailor sews: its Powers id stem and the cheapest price of a piece. */
	private record Set(String stem, int base) {
		Item piece(String part) {
			return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("jaymospowers", this.stem + "_" + part)).orElse(null);
		}
	}

	private static final List<Set> SETS = List.of(new Set("hunters_leathers", LEATHERS_BASE), new Set("alchemists_coat", COAT_BASE));
	private static final String[] PARTS = {"helmet", "chestplate", "leggings", "boots"};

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
			if (set.piece(PARTS[0]) != null) {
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
		List<Component> options = new ArrayList<>();
		List<Boolean> enabled = new ArrayList<>();
		int price = Tailors.price(villager, player, set.base());
		for (String part : PARTS) {
			Item item = set.piece(part);
			if (item != null) {
				items.add(item);
				options.add(Component.translatable("tailor.jaymoskingdoms.hat_option", new ItemStack(item).getHoverName(), price));
				enabled.add(true);
			}
		}
		options.add(Component.translatable("talk.jaymoskingdoms.errands.leave"));
		enabled.add(true);
		ZFighterFolk.ask(player, villager, Component.translatable("tailor.jaymoskingdoms.wear_fee", price), options, enabled, pick -> {
			if (pick >= 0 && pick < items.size()) {
				sell(player, villager, items.get(pick), price);
			}
		});
	}

	private static void sell(ServerPlayer player, Villager villager, Item piece, int price) {
		ServerLevel level = (ServerLevel)villager.level();
		if (!player.isCreative()) {
			if (!Money.canPay(player, Money.worth(price))) {
				Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.hat_cant_pay", price), Speech.WHITE);
				return;
			}
			Money.charge(player, Money.worth(price));
		}
		ItemStack stack = new ItemStack(piece);
		Component name = stack.getHoverName();
		player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
		Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.hat_sold", name, price), Speech.WHITE);
	}
}
