package com.jaymoskitchen.client.hands;

import com.jaymoskitchen.ModItems;
import com.jaymoskitchen.client.hud.HudStyle;
import com.jaymoskitchen.client.hud.HudZones;
import com.jaymoskitchen.cooking.Dish;
import com.jaymoskitchen.cooking.Station;
import com.jaymoskitchen.cooking.Step;
import com.jaymoskitchen.cooking.hands.HandsOn;
import com.jaymoskitchen.cooking.hands.Pick;
import com.jaymoskitchen.net.Payloads.HandsSync;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * The recipe book (Hands-On Delight's, picked by Andy), open beside the crosshair while you sneak at a cooking station with
 * nothing going on it: what you can make there from your pockets and what lies on it, what you're one thing short of (and
 * what that thing is), and for the dish the station has picked, what goes in and the tool it's cooked with.
 */
final class RecipeBook {
	static final int WIDTH = 170, PAD = 4, LINE = 10, SLOT = 16;
	/** Most dishes listed as ready, and as one short. */
	static final int MOST_READY = 4, MOST_SHORT = 3;
	/** The book's page and its rim. */
	static final int PAGE = 0xD0362716, RIM = 0xFF8A6A3C;

	private RecipeBook() {
	}

	private record Short(Dish dish, Step missing) {
	}

	static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (!HandsOn.clientOn || player == null || minecraft.level == null || minecraft.gui.screen() != null || !player.isShiftKeyDown()
			|| !(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
			return;
		}
		BlockPos pos = HandsClient.stationOf(minecraft, hit.getBlockPos());
		Station station = Station.of(minecraft.level, pos);
		if (station == null || station == Station.BOARD) {
			return;
		}
		HandsClient.View view = HandsClient.VIEWS.get(pos);
		HandsSync sync = view == null ? null : view.sync();
		if (sync != null && sync.phase() == HandsSync.PHASE_RUNNING) {
			return;
		}
		Map<Item, Integer> pool = pool(player.getInventory(), sync == null ? List.of() : sync.placed());
		List<Dish> ready = new ArrayList<>();
		List<Short> nearly = new ArrayList<>();
		for (Dish dish : station.dishes()) {
			if (!dish.available()) {
				continue;
			}
			List<Step> missing = missing(pool, dish.ingredients());
			if (missing.isEmpty()) {
				ready.add(dish);
			} else if (missing.size() == 1) {
				nearly.add(new Short(dish, missing.get(0)));
			}
		}
		Dish picked = sync != null && sync.phase() == HandsSync.PHASE_STAGING && sync.picks() > 0 ? Dish.byIndex(sync.dish()) : null;
		Font font = minecraft.font;
		// (what one's short of, on more than one line if it's long)
		List<FormattedCharSequence> needs = new ArrayList<>();
		for (Short s : nearly.subList(0, Math.min(MOST_SHORT, nearly.size()))) {
			needs.addAll(font.split(Component.translatable("hud.jaymoskitchen.book.needs", name(s.dish()), Component.translatable(s.missing().translationKey())),
				WIDTH - PAD * 2 - 4));
		}
		int lines = 1 + 1 + Math.max(1, Math.min(MOST_READY, ready.size())) + (ready.size() > MOST_READY ? 1 : 0)
			+ (nearly.isEmpty() ? 0 : 1 + needs.size());
		int height = PAD * 2 + lines * LINE + (picked != null ? 2 + LINE + SLOT + LINE : 0);
		int[] at = HudZones.place(HudZones.INSPECT, "jaymoskitchen:recipe_book", 0, WIDTH, height);
		if (at == null) {
			return;
		}
		HudStyle.plate(graphics, at[0], at[1], WIDTH, height, PAGE, RIM);
		int x = at[0] + PAD;
		int y = at[1] + PAD;
		HudStyle.text(graphics, font, Component.translatable("hud.jaymoskitchen.book.title", Component.translatable(station.translationKey())), x, y,
			HudStyle.GOLD);
		y += LINE;
		HudStyle.text(graphics, font, Component.translatable("hud.jaymoskitchen.book.ready"), x, y, HudStyle.DIM);
		y += LINE;
		if (ready.isEmpty()) {
			HudStyle.text(graphics, font, Component.translatable("hud.jaymoskitchen.book.none"), x + 4, y, HudStyle.HINT);
			y += LINE;
		}
		for (int i = 0; i < Math.min(MOST_READY, ready.size()); i++) {
			HudStyle.text(graphics, font, name(ready.get(i)), x + 4, y, HudStyle.TEXT);
			y += LINE;
		}
		if (ready.size() > MOST_READY) {
			HudStyle.text(graphics, font, Component.translatable("hud.jaymoskitchen.book.more", ready.size() - MOST_READY), x + 4, y, HudStyle.HINT);
			y += LINE;
		}
		if (!nearly.isEmpty()) {
			HudStyle.text(graphics, font, Component.translatable("hud.jaymoskitchen.book.short"), x, y, HudStyle.DIM);
			y += LINE;
			for (FormattedCharSequence line : needs) {
				graphics.text(font, line, x + 4, y, HudStyle.TEXT, true);
				y += LINE;
			}
		}
		if (picked != null) {
			y += 2;
			HudStyle.text(graphics, font, Component.translatable("hud.jaymoskitchen.book.picked", name(picked)), x, y, HudStyle.GOLD);
			y += LINE;
			int px = x;
			for (Map.Entry<Step, Integer> need : picked.ingredients().entrySet()) {
				if (px + SLOT > x + WIDTH - PAD * 2) {
					break;
				}
				ItemStack icon = need.getKey().icon(need.getValue());
				graphics.item(icon, px, y);
				graphics.itemDecorations(font, icon, px, y, null);
				px += SLOT + 1;
			}
			y += SLOT;
			Pick pick = Pick.of(picked, station);
			HudStyle.text(graphics, font, Component.translatable("hud.jaymoskitchen.book.tool", Component.translatable(pick.kind().tool().translationKey())), x, y,
				HudStyle.DIM);
		}
	}

	private static Component name(Dish dish) {
		return Component.translatable(ModItems.dish(dish).getDescriptionId());
	}

	/** What there is to cook with: the pockets, and what lies on the station. */
	private static Map<Item, Integer> pool(Inventory inventory, List<ItemStack> placed) {
		Map<Item, Integer> pool = new HashMap<>();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (!stack.isEmpty()) {
				pool.merge(stack.getItem(), stack.getCount(), Integer::sum);
			}
		}
		for (ItemStack stack : placed) {
			pool.merge(stack.getItem(), stack.getCount(), Integer::sum);
		}
		return pool;
	}

	/**
	 * The ingredients not covered by {@code pool} (each counted once, however many short), the pickiest first, as the cooking
	 * itself takes them (so the one peach goes to the Peach ingredient, not to "any fruit").
	 */
	private static List<Step> missing(Map<Item, Integer> pool, Map<Step, Integer> need) {
		Map<Item, Integer> left = new HashMap<>(pool);
		List<Map.Entry<Step, Integer>> order = new ArrayList<>(need.entrySet());
		order.sort(Comparator.comparingInt(entry -> entry.getKey().items().size()));
		List<Step> missing = new ArrayList<>();
		for (Map.Entry<Step, Integer> entry : order) {
			int want = entry.getValue();
			for (Item item : entry.getKey().items()) {
				int have = left.getOrDefault(item, 0);
				int take = Math.min(have, want);
				if (take > 0) {
					left.put(item, have - take);
					want -= take;
				}
				if (want == 0) {
					break;
				}
			}
			if (want > 0) {
				missing.add(entry.getKey());
			}
		}
		return missing;
	}
}
