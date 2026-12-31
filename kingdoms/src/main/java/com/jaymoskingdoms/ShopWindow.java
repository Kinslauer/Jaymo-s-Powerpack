package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Fear;
import com.jaymoskingdoms.mixin.VillagerPricesInvoker;
import com.jaymoskingdoms.money.Money;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.jspecify.annotations.Nullable;

/**
 * The shop window (Andy's shop picks, 2026-12-27): whoever keeps a real shop, a villager whose trade is plied in one of a
 * settlement's {@link #SHOPS shop buildings}, sells from a window of their own: what's for sale on one side, what they'll
 * buy on the other, how many are left, their words along the bottom, and the three moves of {@link Persuasion} as buttons.
 * Farmers, road folk and anyone else keep the game's plain trade screen.
 *
 * <p>The game's own trade menu stays open underneath, so every price rule, the purse and what a trade sets off work as
 * they always did: the window only shows its offers and asks the server to buy ({@link Buy}) or haggle ({@link Haggle}).
 */
public final class ShopWindow {
	/** The buildings that are shops, by their entry's id. Each has its name at {@code shop.jaymoskingdoms.<id>}. */
	static final Set<String> SHOPS = Set.of("smithy", "mason", "cookhouse", "butcher", "fishery", "herbalist_stall", "market", "stall", "tavern", "tannery",
		"hunting_lodge", "infirmary", "studio", "library", "stable", "shop_general", "shop_baker", "shop_tailor", "shop_apothecary",
		"shop_arms", "shop_pawn", "shop_books", "shop_jewels");
	/** The most of one thing bought at a go. */
	public static final int MOST = 64;
	/** How far the keeper may be from the buyer (blocks). */
	private static final double REACH = 10.0;
	/** How many ways there are to say each thing ({@code shop.jaymoskingdoms.say.<kind>.<n>}). */
	private static final int LINES = 4;

	/**
	 * Server → player: the shop whose trade menu {@code container} just opened (or changed). {@code moves} has a bit set for
	 * each {@link Persuasion.Move} still to be tried today; {@code purse} is what the player carries, in milli.
	 */
	public record Open(int container, int keeper, Component shop, Component who, Component say, long purse, Component purseText, int moves, MerchantOffers offers)
		implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(JaymosKingdoms.id("shop_open"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.container);
				buf.writeVarInt(p.keeper);
				ComponentSerialization.STREAM_CODEC.encode(buf, p.shop);
				ComponentSerialization.STREAM_CODEC.encode(buf, p.who);
				ComponentSerialization.STREAM_CODEC.encode(buf, p.say);
				buf.writeVarLong(p.purse);
				ComponentSerialization.STREAM_CODEC.encode(buf, p.purseText);
				buf.writeVarInt(p.moves);
				MerchantOffers.STREAM_CODEC.encode(buf, p.offers);
			},
			buf -> new Open(buf.readVarInt(), buf.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf),
				ComponentSerialization.STREAM_CODEC.decode(buf), buf.readVarLong(), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readVarInt(),
				MerchantOffers.STREAM_CODEC.decode(buf)));

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/** Player → server: {@code count} of offer {@code offer}, in the trade menu {@code container}. */
	public record Buy(int container, int offer, int count) implements CustomPacketPayload {
		public static final Type<Buy> TYPE = new Type<>(JaymosKingdoms.id("shop_buy"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Buy> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.container);
				buf.writeVarInt(p.offer);
				buf.writeVarInt(p.count);
			},
			buf -> new Buy(buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Buy> type() {
			return TYPE;
		}
	}

	/** Player → server: tries {@link Persuasion.Move} number {@code move} on the keeper. */
	public record Haggle(int container, int move) implements CustomPacketPayload {
		public static final Type<Haggle> TYPE = new Type<>(JaymosKingdoms.id("shop_haggle"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Haggle> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.container);
				buf.writeVarInt(p.move);
			},
			buf -> new Haggle(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Haggle> type() {
			return TYPE;
		}
	}

	private ShopWindow() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Buy.TYPE, Buy.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Haggle.TYPE, Haggle.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Buy.TYPE, (payload, context) -> buy(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(Haggle.TYPE, (payload, context) -> haggle(context.player(), payload));
	}

	// ---- whose shop it is -----------------------------------------------------------------------------------------------

	/** The shop building {@code v} keeps (their job site is in it, or they have none and stand in it), or null if they keep none. */
	static Works.@Nullable Built shopOf(ServerLevel level, Villager v) {
		if (v.isBaby() || Downed.isGuard(v)) {
			return null;
		}
		Faction f = Quests.settlement(level, v);
		if (f == null) {
			return null;
		}
		Optional<GlobalPos> site = v.getBrain().getMemoryInternal(MemoryModuleType.JOB_SITE);
		BlockPos at = site != null && site.isPresent() && site.get().dimension() == level.dimension() ? site.get().pos() : v.blockPosition();
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			if (SHOPS.contains(b.entry()) && inside(b, at)) {
				return b;
			}
		}
		return null;
	}

	private static boolean inside(Works.Built b, BlockPos pos) {
		return pos.getX() >= b.min().getX() && pos.getX() <= b.max().getX() && pos.getY() >= b.min().getY() && pos.getY() <= b.top().getY()
			&& pos.getZ() >= b.min().getZ() && pos.getZ() <= b.max().getZ();
	}

	/** The villager whose trades {@code player} has open, or null. */
	private static @Nullable Villager keeper(ServerPlayer player) {
		for (Villager v : player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(REACH), x -> x.isAlive() && x.getTradingPlayer() == player)) {
			return v;
		}
		return null;
	}

	// ---- the window -----------------------------------------------------------------------------------------------------

	/** (mixin on ServerPlayer.sendMerchantOffers) {@code player} was sent the offers of the trade menu they have open. */
	public static void offered(ServerPlayer player) {
		Villager v = player.containerMenu instanceof MerchantMenu && ServerPlayNetworking.canSend(player, Open.TYPE) ? keeper(player) : null;
		if (v != null) {
			show(player, v, say(player, "welcome"));
		} else if (CityStalls.rented(player) != null) {
			showStall(player, "stall");
		}
	}

	/** Somebody's rented stall in a trade city's hall: nobody to haggle with, only the goods and their price. */
	private static void showStall(ServerPlayer player, String say) {
		CityStalls.Rented stall = CityStalls.rented(player);
		if (stall == null || !(player.containerMenu instanceof MerchantMenu menu) || !ServerPlayNetworking.canSend(player, Open.TYPE)) {
			return;
		}
		long purse = Money.count(player);
		Component who = Component.literal(stall.stall.holderName());
		ServerPlayNetworking.send(player, new Open(menu.containerId, -1, Component.translatable("trade_city.jaymoskingdoms.stall.title_held", who), who, say(player, say), purse,
			Money.text(player, purse), 0, menu.getOffers()));
	}

	/** What {@code v}'s shop goes by, or null if they keep none. */
	private static @Nullable Component name(ServerLevel level, Villager v) {
		if (CaravanHall.is(v)) {
			return Component.translatable("shop.jaymoskingdoms.caravan_hall");
		}
		StoreKind kind = CityStalls.is(v) ? Storefronts.kind(v) : null;
		if (kind != null) {
			return Component.translatable("shop.jaymoskingdoms.city_stall", Component.translatable("storefront.jaymoskingdoms.board." + kind.id));
		}
		Works.Built shop = shopOf(level, v);
		return shop == null ? null : Component.translatable("shop.jaymoskingdoms." + shop.entry());
	}

	private static void show(ServerPlayer player, Villager v, Component say) {
		if (!(v.level() instanceof ServerLevel level) || !(player.containerMenu instanceof MerchantMenu menu) || !ServerPlayNetworking.canSend(player, Open.TYPE)) {
			return;
		}
		Component shop = name(level, v);
		if (shop == null) {
			return;
		}
		int moves = 0;
		if (Persuasion.offers(player, v)) {
			for (Persuasion.Move m : Persuasion.Move.values()) {
				moves |= Persuasion.fresh(player, v, m) ? 1 << m.ordinal() : 0;
			}
		}
		long purse = Money.count(player);
		ServerPlayNetworking.send(player, new Open(menu.containerId, v.getId(), shop,
			Introductions.called(player, v), say, purse, Money.text(player, purse), moves, menu.getOffers()));
	}

	private static Component say(ServerPlayer player, String kind) {
		return Component.translatable("shop.jaymoskingdoms.say." + kind + "." + player.getRandom().nextInt(LINES));
	}

	// ---- buying and haggling --------------------------------------------------------------------------------------------

	private static void buy(ServerPlayer player, Buy ask) {
		Villager v = keeper(player);
		CityStalls.Rented stall = v == null ? CityStalls.rented(player) : null;
		if (v == null && stall == null || !(player.containerMenu instanceof MerchantMenu menu) || menu.containerId != ask.container() || !menu.stillValid(player)) {
			return;
		}
		if (stall != null) {
			boolean any = buy(player, menu, ask.offer(), ask.count()) > 0;
			if (any) {
				stall.sound();
			}
			showStall(player, any ? "stall_bought" : "stall_short");
			return;
		}
		int got = buy(player, menu, ask.offer(), ask.count());
		if (got > 0) {
			player.level().playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.0F);
		}
		show(player, v, say(player, got > 0 ? "bought" : "short"));
	}

	/**
	 * Buys up to {@code count} of offer {@code index} through the game's own trade menu, a trade at a time, as a player would
	 * by hand: the price goes into the payment slots (from the pack, then the purse), the goods come out. How many went through.
	 */
	static int buy(ServerPlayer player, MerchantMenu menu, int index, int count) {
		if (index < 0 || index >= menu.getOffers().size() || !menu.getCarried().isEmpty()) {
			return 0;
		}
		int got = 0;
		for (int i = Math.min(count, MOST); i > 0; i--) {
			MerchantOffer offer = menu.getOffers().get(index);
			if (offer.isOutOfStock()) {
				break;
			}
			menu.setSelectionHint(index);
			menu.tryMoveItems(index);
			ItemStack made = menu.getSlot(2).getItem();
			if (made.isEmpty() || !ItemStack.isSameItemSameComponents(made, offer.getResult())) {
				break;
			}
			menu.clicked(2, 0, ContainerInput.PICKUP, player);
			ItemStack goods = menu.getCarried();
			if (goods.isEmpty()) {
				break;
			}
			menu.setCarried(ItemStack.EMPTY);
			player.getInventory().placeItemBackInInventory(goods, Prediction.SERVER_ONLY);
			got++;
		}
		// (what's left of the price in the payment slots goes back into the pack)
		for (int slot = 0; slot < 2; slot++) {
			menu.clicked(slot, 0, ContainerInput.QUICK_MOVE, player);
		}
		return got;
	}

	private static void haggle(ServerPlayer player, Haggle ask) {
		Villager v = keeper(player);
		if (v == null || !(player.containerMenu instanceof MerchantMenu menu) || menu.containerId != ask.container() || !menu.stillValid(player)
			|| ask.move() < 0 || ask.move() >= Persuasion.Move.values().length || !(v.level() instanceof ServerLevel level) || name(level, v) == null) {
			return;
		}
		Component answer = Persuasion.attempt(player, v, Persuasion.Move.values()[ask.move()]);
		if (answer == null) {
			return;
		}
		if (Fear.of(v) != null || !Persuasion.offers(player, v)) {
			// (frightened off, or done with you: the shop's shut to you for now)
			player.closeContainer();
			return;
		}
		v.getOffers().forEach(MerchantOffer::resetSpecialPriceDiff);
		((VillagerPricesInvoker)v).jaymoskingdoms$prices(player);
		show(player, v, answer);
	}
}
