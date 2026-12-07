package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Standing stock orders on a settlement's storehouse ({@link Storage}): target minimums (such as "always keep 16 bread"
 * or "4 iron axes") that guide {@link TownWork} batch priorities and appear in {@link TownLedger}.
 * <p>
 * Managed directly through existing town interactions (no separate screen): sneak-right-clicking a registered storage
 * container with an item in hand bumps its target minimum (wrapping to cleared past the cap); sneak-right-clicking with
 * an empty hand reads out the town's standing stock orders and any shortages.
 */
public final class StockOrders {
	/** Default standing minimums for a town that has not set custom orders yet. */
	static final int DEFAULT_BREAD = 16, DEFAULT_TOOLS = 2, DEFAULT_ARROWS = 16;
	/** Step size and cap when adjusting stackable items vs. single-stack tools/gear at a storehouse chest. */
	static final int STACK_STEP = 8, STACK_MAX = 64;
	static final int GEAR_STEP = 2, GEAR_MAX = 8;
	/** Maximum distinct custom orders per settlement. */
	static final int MAX_ORDERS = 16;

	/** Per faction id (string): item identifier -> target minimum count. Saved on the Overworld. */
	static final AttachmentType<Map<String, Map<String, Integer>>> ORDERS = AttachmentRegistry.create(
		JaymosKingdoms.id("stock_orders"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.unboundedMap(Codec.STRING, Codec.INT))));

	private StockOrders() {
	}

	static void register() {
		java.util.Objects.requireNonNull(ORDERS);
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(world instanceof ServerLevel level)
				|| !(player instanceof ServerPlayer sp) || !sp.isShiftKeyDown() || sp.isSpectator()) {
				return InteractionResult.PASS;
			}
			return onStorehouseUse(level, sp, hit.getBlockPos());
		});
	}

	/** Handles sneaking and using a registered storehouse container to view or adjust standing stock orders. */
	private static InteractionResult onStorehouseUse(ServerLevel level, ServerPlayer player, BlockPos pos) {
		MinecraftServer server = level.getServer();
		Faction f = ownerOfStorage(server, level, pos);
		if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN) {
			return InteractionResult.PASS;
		}
		ItemStack held = player.getMainHandItem();
		if (held.isEmpty()) {
			showSummary(level, player, f);
			return InteractionResult.SUCCESS;
		}
		if (!mayManage(player, f)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.stock.no_rank", f.name()));
			level.playSound(null, pos, SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.5F, 0.9F);
			return InteractionResult.SUCCESS;
		}
		Item item = held.getItem();
		int current = target(server, f.id(), item);
		boolean gear = held.getMaxStackSize() <= 1;
		int step = gear ? GEAR_STEP : STACK_STEP;
		int cap = gear ? GEAR_MAX : STACK_MAX;
		int next = current + step > cap ? 0 : current + step;
		if (next > 0 && orders(server, f.id()).size() >= MAX_ORDERS && current == 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.stock.full", MAX_ORDERS));
			level.playSound(null, pos, SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.5F, 0.9F);
			return InteractionResult.SUCCESS;
		}
		setTarget(server, f.id(), item, next);
		int have = Storage.count(level, f, item);
		if (next == 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.stock.cleared", item.getName(held)));
		} else {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.stock.set", item.getName(held), next, have));
		}
		level.playSound(null, pos, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.PLAYERS, 0.6F, next == 0 ? 0.85F : 1.15F);
		return InteractionResult.SUCCESS;
	}

	private static @Nullable Faction ownerOfStorage(MinecraftServer server, ServerLevel level, BlockPos pos) {
		if (level != Factions.level(server)) {
			return null;
		}
		for (Faction f : Factions.all(server)) {
			if (!f.fallen() && f.holdings().storage().contains(pos)) {
				return f;
			}
		}
		return null;
	}

	private static boolean mayManage(ServerPlayer player, Faction f) {
		if (player.isCreative()) {
			return true;
		}
		if (Crowns.rules(player.level().getServer(), f, player.getUUID())) {
			return true;
		}
		return Storage.mayTake(player, f);
	}

	/** Effective standing orders for {@code factionId}: custom orders if any, else sensible defaults. */
	public static Map<Item, Integer> effective(MinecraftServer server, int factionId) {
		Map<Item, Integer> custom = orders(server, factionId);
		if (!custom.isEmpty()) {
			return custom;
		}
		Map<Item, Integer> defaults = new LinkedHashMap<>();
		defaults.put(Items.BREAD, DEFAULT_BREAD);
		defaults.put(Items.IRON_AXE, DEFAULT_TOOLS);
		defaults.put(Items.IRON_PICKAXE, DEFAULT_TOOLS);
		defaults.put(Items.IRON_HOE, DEFAULT_TOOLS);
		defaults.put(Items.ARROW, DEFAULT_ARROWS);
		return defaults;
	}

	/** Custom standing orders stored for {@code factionId}. */
	public static Map<Item, Integer> orders(MinecraftServer server, int factionId) {
		ServerLevel overworld = Factions.level(server);
		Map<String, Map<String, Integer>> all = overworld.getAttached(ORDERS);
		if (all == null) {
			return Map.of();
		}
		Map<String, Integer> raw = all.get(Integer.toString(factionId));
		if (raw == null || raw.isEmpty()) {
			return Map.of();
		}
		Map<Item, Integer> out = new LinkedHashMap<>();
		for (Map.Entry<String, Integer> e : raw.entrySet()) {
			Identifier id = Identifier.tryParse(e.getKey());
			if (id == null || e.getValue() <= 0) {
				continue;
			}
			Optional<Item> item = BuiltInRegistries.ITEM.getOptional(id);
			item.ifPresent(value -> out.put(value, e.getValue()));
		}
		return out;
	}

	/** Target minimum for {@code item} in {@code factionId}, or 0 if not ordered. */
	public static int target(MinecraftServer server, int factionId, Item item) {
		return effective(server, factionId).getOrDefault(item, 0);
	}

	/** How many more of {@code item} {@code faction} needs to meet its standing order (0 if met or unordered). */
	public static int shortfall(ServerLevel level, @Nullable Faction faction, Item item) {
		if (faction == null || faction.fallen()) {
			return 0;
		}
		int want = target(level.getServer(), faction.id(), item);
		if (want <= 0) {
			return 0;
		}
		int have = Storage.count(level, faction, item);
		return Math.max(0, want - have);
	}

	/** Sets or clears (when {@code min <= 0}) a standing stock order for {@code item} in {@code factionId}. */
	public static void setTarget(MinecraftServer server, int factionId, Item item, int min) {
		ServerLevel overworld = Factions.level(server);
		Map<String, Map<String, Integer>> existing = overworld.getAttached(ORDERS);
		Map<String, Map<String, Integer>> nextAll = new LinkedHashMap<>();
		if (existing != null) {
			for (var e : existing.entrySet()) {
				nextAll.put(e.getKey(), new LinkedHashMap<>(e.getValue()));
			}
		}
		String fKey = Integer.toString(factionId);
		Map<String, Integer> map = nextAll.computeIfAbsent(fKey, k -> new LinkedHashMap<>());
		// Seed defaults into custom map on first edit so players can adjust them rather than losing them
		if (map.isEmpty()) {
			for (var d : effective(server, factionId).entrySet()) {
				map.put(BuiltInRegistries.ITEM.getKey(d.getKey()).toString(), d.getValue());
			}
		}
		String itemKey = BuiltInRegistries.ITEM.getKey(item).toString();
		if (min <= 0) {
			map.remove(itemKey);
		} else {
			map.put(itemKey, min);
		}
		overworld.setAttached(ORDERS, nextAll);
	}

	/** Lines for {@link TownLedger} showing each standing stock order and current storehouse tally. */
	static List<Component> ledger(MinecraftServer server, Faction f) {
		ServerLevel level = Factions.level(server);
		Map<Item, Integer> map = effective(server, f.id());
		List<Component> lines = new ArrayList<>();
		boolean loaded = Storage.loaded(level, f);
		for (var e : map.entrySet()) {
			Item item = e.getKey();
			int target = e.getValue();
			int have = loaded ? Storage.count(level, f, item) : 0;
			ChatFormatting color = !loaded ? ChatFormatting.DARK_GRAY : have < target ? ChatFormatting.DARK_RED : ChatFormatting.DARK_GREEN;
			lines.add(Component.translatable("ledger.jaymoskingdoms.stock.line",
				item.getName(new ItemStack(item)), have, target).withStyle(color));
		}
		return lines;
	}

	private static void showSummary(ServerLevel level, ServerPlayer player, Faction f) {
		Map<Item, Integer> map = effective(level.getServer(), f.id());
		int shortages = 0;
		Component firstShort = null;
		for (var e : map.entrySet()) {
			int have = Storage.count(level, f, e.getKey());
			if (have < e.getValue()) {
				shortages++;
				if (firstShort == null) {
					firstShort = Component.translatable("message.jaymoskingdoms.stock.short_item",
						e.getKey().getName(new ItemStack(e.getKey())), have, e.getValue());
				}
			}
		}
		if (shortages == 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.stock.all_met", f.name(), map.size()));
		} else {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.stock.short_summary", f.name(), shortages, firstShort));
		}
	}
}
