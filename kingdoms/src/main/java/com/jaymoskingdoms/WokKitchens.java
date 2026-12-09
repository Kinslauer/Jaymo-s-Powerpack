package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * Wok & Bowl (docs/WokBowl-Plan.md): the wok menu of Mohknee's cooks, of every Blossom settlement's, and of a mainland
 * harbour town's (Andy: harbour towns serve wok dishes too). Their batches ({@link Meals#batch}) turn the storehouse's
 * real food into Jaymo's Kitchen's fried rice, noodle bowls, buns and rice balls as often as the plain menu, and their
 * wares ({@link Meals#wares}) take in a hot noodle bowl and fried rice. Nothing without Kitchen.
 */
final class WokKitchens {
	/** Bowls of fried rice or noodles in a batch at most; buns and rice balls come two from each lot. */
	static final int BOWLS = 3, PAIRS = 2;
	/** A wok batch is tried before the plain menu one batch in this many. */
	static final int WOK_ONE_IN = 2;

	/** Kitchen's wok dishes, by their item ids, and what the steamer makes (the cook's scene steams these). */
	static final String FRIED_RICE = "fried_rice", NOODLE_BOWL = "noodle_bowl", PORK_BUN = "pork_bun", SWEET_BEAN_BUN = "sweet_bean_bun",
		RICE_BALL = "rice_ball";

	private WokKitchens() {
	}

	/** {@code f} cooks at the wok: on Mohknee, a Blossom settlement anywhere, or a town with a harbour; never without Kitchen. */
	static boolean menu(ServerLevel level, Faction f) {
		if (KitchenCompat.dish(FRIED_RICE) == null) {
			return false;
		}
		if (Navies.harbour(level.getServer(), f.id()) != null) {
			return true;
		}
		return com.jaymoskingdoms.seas.Mohknee.on(level, f.seat()) || BlossomVillages.blossom(level, f);
	}

	/** {@code cooked} is steamed (buns, sticky rice for the rice balls, dumplings): the cook's scene uses the steamer for it. */
	static boolean steamed(Item cooked) {
		Identifier id = BuiltInRegistries.ITEM.getKey(cooked);
		if (!id.getNamespace().equals(KitchenCompat.MOD)) {
			return false;
		}
		String path = id.getPath();
		return path.equals(PORK_BUN) || path.equals(SWEET_BEAN_BUN) || path.equals(RICE_BALL) || path.equals("dumplings")
			|| path.equals("steamed_sticky_rice");
	}

	/** {@code cooked} is one of the wok's or the steamer's dishes. */
	static boolean wokDish(Item cooked) {
		Identifier id = BuiltInRegistries.ITEM.getKey(cooked);
		return id.getNamespace().equals(KitchenCompat.MOD) && (steamed(cooked) || id.getPath().equals(FRIED_RICE) || id.getPath().equals(NOODLE_BOWL)
			|| id.getPath().equals("stir_fry") || id.getPath().equals("stir_fried_noodles"));
	}

	/** A wok cook's batch from the storehouse, starting from a different dish each time (true if they made any). */
	static boolean batch(ServerLevel level, Faction f, RandomSource random) {
		int first = random.nextInt(4);
		for (int i = 0; i < 4; i++) {
			if (dish(level, f, (first + i) % 4)) {
				return true;
			}
		}
		return false;
	}

	private static boolean dish(ServerLevel level, Faction f, int which) {
		return switch (which) {
			// fried rice: a bowl, two rice, an egg and a carrot to each
			case 0 -> bowls(level, f, FRIED_RICE, new Item[] {item("rice"), Items.EGG, Items.CARROT}, new int[] {2, 1, 1}, Items.CARROT);
			// a noodle bowl: two wheat pulled into noodles, a fish for the broth and an egg
			case 1 -> {
				Item fish = Storage.count(level, f, Items.COD) > 0 ? Items.COD : Items.SALMON;
				yield bowls(level, f, NOODLE_BOWL, new Item[] {Items.WHEAT, fish, Items.EGG}, new int[] {2, 1, 1}, Items.WHEAT);
			}
			// buns: wheat for the dough round a porkchop, or soybeans and sugar
			case 2 -> pairs(level, f, PORK_BUN, new Item[] {Items.WHEAT, Items.PORKCHOP}, Items.WHEAT)
				|| pairs(level, f, SWEET_BEAN_BUN, new Item[] {Items.WHEAT, soybeans(), Items.SUGAR}, Items.WHEAT);
			// rice balls: two sticky rice steamed, pressed round a strip of dried kelp
			default -> pairs(level, f, RICE_BALL, new Item[] {item("sticky_rice"), item("sticky_rice"), Items.DRIED_KELP}, item("sticky_rice"));
		};
	}

	/** Up to {@link #BOWLS} bowls of {@code dish}, each from a bowl and {@code counts} of {@code needs}; {@code shown} is what the cook holds. */
	private static boolean bowls(ServerLevel level, Faction f, String dish, Item[] needs, int[] counts, Item shown) {
		Item out = KitchenCompat.dish(dish);
		if (out == null || !Meals.bowl(level, f)) {
			return false;
		}
		int n = Math.min(BOWLS, Storage.count(level, f, Items.BOWL));
		for (int i = 0; i < needs.length; i++) {
			if (needs[i] == Items.AIR) {
				return false;
			}
			n = Math.min(n, Storage.count(level, f, needs[i]) / counts[i]);
		}
		if (n <= 0) {
			return false;
		}
		for (int i = 0; i < needs.length; i++) {
			Storage.take(level, f, needs[i], n * counts[i]);
		}
		Storage.take(level, f, Items.BOWL, n);
		Storage.put(level, f, out, n);
		TownWork.note(shown, out);
		return true;
	}

	/** One lot of {@code needs} (each listed once per item taken) made into two of {@code dish}. */
	private static boolean pairs(ServerLevel level, Faction f, String dish, Item[] needs, Item shown) {
		Item out = KitchenCompat.dish(dish);
		if (out == null) {
			return false;
		}
		Map<Item, Integer> want = new HashMap<>();
		for (Item need : needs) {
			if (need == Items.AIR) {
				return false;
			}
			want.merge(need, 1, Integer::sum);
		}
		for (Map.Entry<Item, Integer> e : want.entrySet()) {
			if (Storage.count(level, f, e.getKey()) < e.getValue()) {
				return false;
			}
		}
		for (Map.Entry<Item, Integer> e : want.entrySet()) {
			Storage.take(level, f, e.getKey(), e.getValue());
		}
		Storage.put(level, f, out, PAIRS);
		TownWork.note(shown, out);
		return true;
	}

	/** A wok cook's own wares beside the plain ones: a hot noodle bowl and a bowl of fried rice, an emerald (more when food is dear). */
	static void wares(MerchantOffers offers, int index) {
		for (String dish : new String[] {NOODLE_BOWL, FRIED_RICE}) {
			Item out = KitchenCompat.dish(dish);
			if (out != null) {
				offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, Math.max(1, index / 100)), new ItemStack(out), Meals.WARES_USES, Meals.WARES_XP,
					0.05F));
			}
		}
	}

	private static Item item(String path) {
		Item item = KitchenCompat.item(path);
		return item == null ? Items.AIR : item;
	}

	/** Psithurism's soybeans, or air without it. */
	private static Item soybeans() {
		return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("psithurism", "soybeans")).orElse(Items.AIR);
	}
}
