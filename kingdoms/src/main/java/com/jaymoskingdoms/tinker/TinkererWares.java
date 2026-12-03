package com.jaymoskingdoms.tinker;

import com.jaymoskingdoms.Currencies;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * The Mad Tinkerer's bench wares on the road (Andy, 2026-12-03): hoverboards, bomb gliders, Ki Cells and Rig parts (the Core too), sold to
 * anyone (his gadgets stay a Tinkerer's only, {@link MimicBench#shop}). One or two of each a visit, kept on him, priced in
 * emeralds and shown in the coin of where he stands ({@link Currencies#localize}). Jaymo's Powers opens it by reflection
 * from his road talk ({@code TinkererVisits.wares}).
 */
public final class TinkererWares {
	/** What he sells, and its price in emeralds. */
	private record Ware(String id, int price) {
	}

	private static final List<Ware> WARES = List.of(
		new Ware("jaymospowers:hoverboard", 24),
		new Ware("jaymospowers:bomb_glider", 18),
		new Ware("jaymospowers:ki_cell", 4),
		new Ware("jaymospowers:rig_helm", 16),
		new Ware("jaymospowers:rig_core", 32),
		new Ware("jaymospowers:rig_arms", 16),
		new Ware("jaymospowers:rig_thrusters", 20));
	/** How many of each he brings on a visit. */
	public static final int STOCK_MIN = 1, STOCK_MAX = 2;
	/** How far you may stand from him to buy. */
	public static final double RANGE = 8.0;

	/** What he still has of each ware (by id), this visit; set the first time anyone asks. */
	public static final AttachmentType<Map<String, Integer>> STOCK = AttachmentRegistry.create(JaymosKingdoms.id("tinkerer_wares"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));

	/** An open counter: whose, and the ware behind each offer. */
	private record Session(Villager merchant, List<String> ids) {
	}

	private static final Map<UUID, Session> SESSIONS = new HashMap<>();

	private TinkererWares() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 10 == 0 && !SESSIONS.isEmpty()) {
				settleAll(false);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> settleAll(true));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SESSIONS.clear());
	}

	/**
	 * (Jaymo's Powers calls this by reflection.) Opens his counter for {@code player}: each ware he still has, as many as he
	 * has. False (nothing opens) if he isn't a villager, is busy with someone else, is too far, or has sold out.
	 */
	public static boolean open(ServerPlayer player, LivingEntity npc) {
		if (!(npc instanceof Villager v) || !v.isAlive() || v.level() != player.level() || v.distanceTo(player) > RANGE
			|| v.getTradingPlayer() != null && v.getTradingPlayer() != player) {
			return false;
		}
		Map<String, Integer> stock = v.getAttached(STOCK);
		if (stock == null) {
			stock = new HashMap<>();
			for (Ware w : WARES) {
				stock.put(w.id(), STOCK_MIN + v.getRandom().nextInt(STOCK_MAX - STOCK_MIN + 1));
			}
			v.setAttached(STOCK, stock);
		}
		MerchantOffers offers = v.getOffers();
		offers.clear();
		List<String> ids = new ArrayList<>();
		for (Ware w : WARES) {
			Item item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(w.id())).orElse(null);
			int left = stock.getOrDefault(w.id(), 0);
			if (item == null || item == Items.AIR || left <= 0) {
				continue;
			}
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, w.price()), new ItemStack(item), left, 0, 0.0F));
			ids.add(w.id());
		}
		if (offers.isEmpty()) {
			return false;
		}
		Currencies.localize(v, player);
		SESSIONS.put(v.getUUID(), new Session(v, ids));
		v.setTradingPlayer(player);
		v.openTradingScreen(player, v.getDisplayName(), 1);
		return true;
	}

	/** Every open counter booked against his stock; a shut one (or {@code all}) is cleared, so nothing sells from it after. */
	private static void settleAll(boolean all) {
		for (Iterator<Session> it = SESSIONS.values().iterator(); it.hasNext();) {
			Session s = it.next();
			Villager v = s.merchant();
			MerchantOffers offers = v.getOffers();
			Map<String, Integer> stock = new HashMap<>(v.getAttachedOrElse(STOCK, Map.of()));
			for (int i = 0; i < offers.size() && i < s.ids().size(); i++) {
				MerchantOffer o = offers.get(i);
				stock.put(s.ids().get(i), Math.max(0, o.getMaxUses() - o.getUses()));
			}
			v.setAttached(STOCK, stock);
			if (all || !v.isAlive() || v.getTradingPlayer() == null) {
				offers.clear();
				it.remove();
			}
		}
	}
}
