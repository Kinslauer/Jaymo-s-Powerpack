package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The market hall of a free trade city, kept busy (Andy's Storefront pick, 2026-12-27: the trade cities "keep 5 of their
 * 8 stalls run by their own traders when nobody rents them"). The first {@link #KEPT} stalls of a hall each have a trader
 * of the city's behind them, one of the {@link StoreKind storefront} trades, their goods all brought by caravan. Rent one
 * of those stalls and its trader packs up; give it up and one comes back. They come and go only when nobody's near to see.
 *
 * <p>A stall somebody rents is bought from in the shop window too ({@link Rented}, {@link ShopWindow}).
 */
final class CityStalls {
	/** How many of a hall's stalls the city's own traders keep, and what they deal in. */
	static final int KEPT = 5;
	private static final StoreKind[] KINDS = {StoreKind.GENERAL, StoreKind.TAILOR, StoreKind.APOTHECARY, StoreKind.BOOKS, StoreKind.JEWELS};
	private static final int EVERY = 200;
	/** Stalls this near each other are one hall's; a trader this near a stall is its own; nobody comes or goes with a player this near. */
	private static final double HALL = 24.0, OWN = 6.0, SEEN = 16.0;
	/** How far a buyer may be from a stall. */
	private static final double REACH = 8.0;
	static final String TAG = "jaymoskingdoms.city_stall";

	/** Whoever is buying at a rented stall. */
	private static final Map<UUID, Rented> BUYING = new HashMap<>();

	private CityStalls() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CityStalls::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> BUYING.clear());
	}

	/** {@code v} is a trader of a city's, behind a stall of its hall. */
	static boolean is(Villager v) {
		return v.entityTags().contains(TAG);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = server.overworld();
		List<ShopStallEntity> stalls = new ArrayList<>();
		for (ServerPlayer player : level.players()) {
			int cx = player.blockPosition().getX() >> 4, cz = player.blockPosition().getZ() >> 4;
			for (int x = cx - 3; x <= cx + 3; x++) {
				for (int z = cz - 3; z <= cz + 3; z++) {
					LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
					if (chunk == null) {
						continue;
					}
					for (BlockEntity e : chunk.getBlockEntities().values()) {
						if (e instanceof ShopStallEntity stall && !stalls.contains(stall)) {
							stalls.add(stall);
						}
					}
				}
			}
		}
		for (ShopStallEntity stall : stalls) {
			BlockPos pos = stall.getBlockPos();
			int place = place(stall, stalls);
			if (place >= KEPT || !level.isPositionEntityTicking(pos) || TradeCities.coinAt(level, pos) == null) {
				continue;
			}
			Villager v = trader(level, pos);
			if (v != null) {
				if (stall.held()) {
					if (!v.isTrading() && !seen(level, pos)) {
						v.discard();
					}
				} else {
					StoreStock.fill(level, null, KINDS[place], v);
				}
			} else if (!stall.held() && !seen(level, pos)) {
				moveIn(level, stall, KINDS[place]);
			}
		}
	}

	/** Which of its hall's stalls {@code stall} is, always the same one. */
	private static int place(ShopStallEntity stall, List<ShopStallEntity> stalls) {
		return (int)stalls.stream().map(BlockEntity::getBlockPos).filter(p -> p.closerThan(stall.getBlockPos(), HALL) && p.asLong() < stall.getBlockPos().asLong()).count();
	}

	private static boolean seen(ServerLevel level, BlockPos pos) {
		return level.players().stream().anyMatch(p -> !p.isSpectator() && p.blockPosition().closerThan(pos, SEEN));
	}

	/** The city's trader behind the stall at {@code pos}, or null. */
	static @Nullable Villager trader(ServerLevel level, BlockPos pos) {
		return level.getEntitiesOfClass(Villager.class, new AABB(pos).inflate(OWN), v -> v.isAlive() && is(v) && v.hasHome() && v.getHomePosition().closerThan(pos, 2.5)).stream()
			.min(Comparator.comparingDouble(v -> v.distanceToSqr(Vec3.atCenterOf(pos)))).orElse(null);
	}

	private static void moveIn(ServerLevel level, ShopStallEntity stall, StoreKind kind) {
		BlockPos at = behind(level, stall.getBlockPos());
		if (at == null) {
			return;
		}
		var trade = BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(Storefronts.trade(kind));
		Villager v = McaCompat.visitor(level, Vec3.atBottomCenterOf(at), trade.value(), false);
		if (v == null) {
			return;
		}
		HearthVillages.keepTrade(v, trade);
		v.addTag(TradeCities.STAFF_TAG);
		v.addTag(TAG);
		v.setPersistenceRequired();
		v.setHomeTo(at, 1);
		StoreStock.fill(level, null, kind, v);
	}

	/** Room to stand by the stall, behind it if there is. */
	private static @Nullable BlockPos behind(ServerLevel level, BlockPos stall) {
		BlockState s = level.getBlockState(stall);
		List<Direction> ways = new ArrayList<>(List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST));
		if (s.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
			Direction back = s.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
			ways.remove(back);
			ways.addFirst(back);
		}
		for (Direction d : ways) {
			BlockPos p = stall.relative(d);
			if (level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
				&& !level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty()) {
				return p;
			}
		}
		return null;
	}

	/** {@code player} asks to see what the trader behind {@code stall} has. */
	static void browse(ServerPlayer player, Villager v) {
		if (v.isAlive() && !v.isTrading() && !v.isSleeping() && !Downed.isDowned(v)) {
			v.setTradingPlayer(player);
			v.openTradingScreen(player, v.getDisplayName(), 1);
		}
	}

	// ---- a rented stall -------------------------------------------------------------------------------------------------

	/** The rented stall {@code player} is buying at, or null. */
	static @Nullable Rented rented(ServerPlayer player) {
		return BUYING.get(player.getUUID());
	}

	/** Opens somebody's stall to a buyer in the shop window; false if it can't be shown there (its price won't go in two stacks of coin). */
	static boolean open(ServerPlayer player, ShopStallEntity stall) {
		if (BUYING.values().stream().anyMatch(r -> r.stall == stall && r.buyer != player)) {
			return false;
		}
		MerchantOffer offer = offer(TradeCities.coinAt(stall.getLevel(), stall.getBlockPos()), stall.price(), stall.ware().copyWithCount(stall.bundle()), stall.inStock() / stall.bundle());
		if (offer == null) {
			return false;
		}
		MerchantOffers offers = new MerchantOffers();
		offers.add(offer);
		Rented r = new Rented(stall, offers, stall.price(), stall.ware());
		r.setTradingPlayer(player);
		r.openTradingScreen(player, Component.literal(stall.holderName()), 1);
		return true;
	}

	/** {@code ware} for {@code milli} in {@code coin} and bits, {@code most} times; null if that's more than two stacks of coin. */
	static @Nullable MerchantOffer offer(@Nullable Currency coin, long milli, ItemStack ware, int most) {
		Currencies.Pay pay = Currencies.owe(coin == null ? Currency.SILVER : coin, milli);
		if (pay.coins() > 64L || pay.bits() > 64L || pay.coins() + pay.bits() < 1L || ware.isEmpty() || ware.getCount() > ware.getMaxStackSize()) {
			return null;
		}
		ItemCost coins = pay.coins() > 0L ? new ItemCost(pay.coin().item(), (int)pay.coins()) : null, bits = pay.bits() > 0L ? new ItemCost(Currency.BIT.item(), (int)pay.bits()) : null;
		return new MerchantOffer(coins != null ? coins : bits, coins != null ? Optional.ofNullable(bits) : Optional.empty(), ware, 0, most, 0, 0.0F, 0);
	}

	/** Somebody's stall, open to one buyer. */
	static final class Rented implements Merchant {
		final ShopStallEntity stall;
		private final MerchantOffers offers;
		private final long price;
		private final ItemStack ware;
		private @Nullable Player buyer;

		Rented(ShopStallEntity stall, MerchantOffers offers, long price, ItemStack ware) {
			this.stall = stall;
			this.offers = offers;
			this.price = price;
			this.ware = ware;
		}

		@Override
		public void setTradingPlayer(@Nullable Player player) {
			if (this.buyer != null) {
				BUYING.remove(this.buyer.getUUID());
			}
			this.buyer = player;
			if (player != null) {
				BUYING.put(player.getUUID(), this);
			}
		}

		@Override
		public @Nullable Player getTradingPlayer() {
			return this.buyer;
		}

		@Override
		public MerchantOffers getOffers() {
			return this.offers;
		}

		@Override
		public void overrideOffers(MerchantOffers offers) {
		}

		/** One bundle sold: off the stall, and its price into the holder's account. */
		@Override
		public void notifyTrade(MerchantOffer offer) {
			offer.increaseUses();
			if (!(this.stall.getLevel() instanceof ServerLevel level) || this.stall.holder() == null) {
				return;
			}
			int n = this.offers.getFirst().getResult().getCount();
			UUID holder = this.stall.holder();
			this.stall.takeWare(n);
			CityBank.credit(level.getServer(), holder, this.price);
			ServerPlayer seller = level.getServer().getPlayerList().getPlayer(holder);
			if (seller != null) {
				seller.sendOverlayMessage(Component.translatable("trade_city.jaymoskingdoms.stall.sold", n, this.ware.getHoverName(), Money.textPaid(seller, this.price)));
			}
		}

		@Override
		public void notifyTradeUpdated(ItemStack stack) {
		}

		@Override
		public int getVillagerXp() {
			return 0;
		}

		@Override
		public void overrideXp(int xp) {
		}

		@Override
		public boolean showProgressBar() {
			return false;
		}

		@Override
		public SoundEvent getNotifyTradeSound() {
			return SoundEvents.VILLAGER_YES;
		}

		@Override
		public boolean isClientSide() {
			return false;
		}

		/** Shut the moment the stall changes hands, price or goods, or has less out than it says. */
		@Override
		public boolean stillValid(Player player) {
			MerchantOffer offer = this.offers.getFirst();
			return this.buyer == player && !this.stall.isRemoved() && this.stall.held() && this.stall.price() == this.price
				&& player.distanceToSqr(Vec3.atCenterOf(this.stall.getBlockPos())) < REACH * REACH
				&& this.stall.inStock() >= (offer.getMaxUses() - offer.getUses()) * offer.getResult().getCount()
				&& (offer.isOutOfStock() || ItemStack.isSameItemSameComponents(this.stall.ware(), this.ware));
		}

		void sound() {
			if (this.stall.getLevel() instanceof ServerLevel level) {
				level.playSound(null, this.stall.getBlockPos(), SoundEvents.VILLAGER_YES, SoundSource.BLOCKS, 0.6F, 1.2F);
			}
		}
	}
}
