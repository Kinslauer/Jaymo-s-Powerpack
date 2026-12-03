package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * The trade cities' bank ({@link TradeCities}), after Celestial Ascent's {@code Bank} by lonitys (GNU GPL v3; see
 * {@code licenses/celestialascent/NOTICE}), in culture coin where the source had its own: one house for all the free
 * cities, so what is put in at one is there at every other. Banking is done in talk with a banker at the counter (use the
 * counter, or ask for "Banking" in talk): deposit what you carry (weighed as the city takes it, {@link Money#count}),
 * withdraw in the city's own coin. The books pay {@link #INTEREST} every {@link #INTEREST_DAYS} days on up to
 * {@link #INTEREST_CAP} emeralds' worth, worked out whenever the account is looked at. The market stalls pay their takings
 * in here ({@link ShopStalls}).
 * <p>
 * Unlike a realm's bank ({@link Banks}) it lends nothing and can't fall: a free city keeps its coin to itself. A player who
 * dies for good leaves their balance to their next of kin among players, or with none to the bank ({@link #reborn}).
 */
public final class CityBank {
	/** Interest: this share every this many days, on up to this many emeralds' worth. */
	static final int INTEREST_DAYS = 7;
	static final double INTEREST = 0.02;
	static final long INTEREST_CAP = 500L;
	/** A banker this near the counter (blocks) serves at it. */
	static final double COUNTER = 6.0;
	/** The fixed sums a withdrawal offers (emeralds' worth). */
	static final long[] SUMS = {10L, 50L};

	/** One account: its balance (milli) and the day interest was last worked out to. */
	record Account(long milli, long day) {
		static final Codec<Account> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("milli").forGetter(Account::milli), Codec.LONG.fieldOf("day").forGetter(Account::day)).apply(i, Account::new));
	}

	/** Every account, by player. */
	static final AttachmentType<Map<String, Account>> BOOKS = AttachmentRegistry.create(JaymosKingdoms.id("trade_city_bank"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Account.CODEC)));

	private CityBank() {
	}

	static void register() {
		// (BOOKS is made as the class loads, which must be before a world's saved books are read)
		JaymosKingdoms.LOGGER.debug("trade city bank: {}", BOOKS);
	}

	private static Map<String, Account> books(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(BOOKS, Map.of());
	}

	private static void put(MinecraftServer server, UUID player, long milli, long day) {
		Map<String, Account> b = new HashMap<>(books(server));
		if (milli <= 0L) {
			b.remove(player.toString());
		} else {
			b.put(player.toString(), new Account(milli, day));
		}
		server.overworld().setAttached(BOOKS, Map.copyOf(b));
	}

	/** {@code player}'s account as it stands (no interest worked in), for an op's restore of a dead character ({@link KeptLives}). */
	static net.minecraft.nbt.CompoundTag kept(MinecraftServer server, UUID player) {
		net.minecraft.nbt.CompoundTag out = new net.minecraft.nbt.CompoundTag();
		Account a = books(server).get(player.toString());
		if (a != null) {
			out.putLong("milli", a.milli());
			out.putLong("day", a.day());
		}
		return out;
	}

	/** (An op's restore, {@link KeptLives}) {@code player}'s account as {@link #kept} took it. What an heir was paid stays theirs. */
	static void bringBack(MinecraftServer server, UUID player, net.minecraft.nbt.CompoundTag kept) {
		put(server, player, kept.getLongOr("milli", 0L), kept.getLongOr("day", 0L));
	}

	/** {@code player}'s balance (milli), with the interest owed to them since it was last looked at put in. */
	static long balance(MinecraftServer server, UUID player) {
		Account a = books(server).get(player.toString());
		long today = Quests.day(server.overworld());
		if (a == null) {
			return 0L;
		}
		long periods = Math.max(0L, (today - a.day()) / INTEREST_DAYS);
		if (periods <= 0L) {
			return a.milli();
		}
		long milli = a.milli();
		for (long i = 0; i < Math.min(periods, 520L); i++) {
			milli += (long)(Math.min(milli, Money.worth(INTEREST_CAP)) * INTEREST);
		}
		put(server, player, milli, a.day() + periods * INTEREST_DAYS);
		return milli;
	}

	/** Puts {@code milli} to {@code player}'s account (a stall's takings, a stall's goods sold off). */
	static void credit(MinecraftServer server, UUID player, long milli) {
		if (milli <= 0L) {
			return;
		}
		long had = balance(server, player);
		Account a = books(server).get(player.toString());
		put(server, player, had + milli, a != null ? a.day() : Quests.day(server.overworld()));
	}

	/** Takes up to {@code milli} from {@code player}'s account; how much was taken. */
	static long debit(MinecraftServer server, UUID player, long milli) {
		long had = balance(server, player);
		long take = Math.max(0L, Math.min(had, milli));
		Account a = books(server).get(player.toString());
		if (take > 0L && a != null) {
			put(server, player, had - take, a.day());
		}
		return take;
	}

	/** {@code player} has died for good: their balance goes to {@code heir} (a player of their family), or with none to the bank. */
	static void reborn(ServerPlayer player, @Nullable UUID heir) {
		MinecraftServer server = player.level().getServer();
		long had = balance(server, player.getUUID());
		if (had <= 0L) {
			return;
		}
		put(server, player.getUUID(), 0L, 0L);
		if (heir != null) {
			credit(server, heir, had);
		}
	}

	// ---- the counter -----------------------------------------------------------------------------------------------------------

	/** {@code player} used the bank counter at {@code pos}: the banker there sees to them. */
	static void atCounter(ServerLevel level, ServerPlayer player, BlockPos pos) {
		LivingEntity banker = TradeCities.nearest(level, pos, TradeCities.Role.BANKER, COUNTER);
		if (banker == null) {
			player.sendOverlayMessage(Component.translatable("trade_city.jaymoskingdoms.bank.unattended"));
			return;
		}
		talk(player, banker);
	}

	/** Whether {@code teller} is a trade city's banker (MCA's talk menu shows "Banking", {@link Banks#canAsk}). */
	static boolean teller(LivingEntity teller) {
		return TradeCities.is(teller, TradeCities.Role.BANKER) && teller.isAlive() && !Downed.isDowned(teller);
	}

	/** Banking, in talk with {@code banker}. */
	static void talk(ServerPlayer player, LivingEntity banker) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		MinecraftServer server = level.getServer();
		UUID me = player.getUUID();
		BlockPos at = banker.blockPosition();
		long balance = balance(server, me);
		long carried = Money.count(player, (Faction)null);
		List<Component> options = new ArrayList<>();
		List<Boolean> enabled = new ArrayList<>();
		List<Runnable> picks = new ArrayList<>();
		option(options, enabled, picks, Component.translatable("bank.jaymoskingdoms.deposit_all", Money.text(level, at, carried)), carried > 0L,
			() -> deposit(player, carried));
		option(options, enabled, picks, Component.translatable("bank.jaymoskingdoms.deposit_half", Money.text(level, at, carried / 2)), carried / 2 > 0L,
			() -> deposit(player, carried / 2));
		for (long n : SUMS) {
			long milli = Money.worth(n);
			option(options, enabled, picks, Component.translatable("bank.jaymoskingdoms.withdraw", Money.text(level, at, milli)), balance >= milli,
				() -> withdraw(player, milli));
		}
		option(options, enabled, picks, Component.translatable("bank.jaymoskingdoms.withdraw_all", Money.text(level, at, balance)), balance > 0L,
			() -> withdraw(player, balance));
		options.add(Component.translatable("bank.jaymoskingdoms.leave"));
		enabled.add(true);
		Component words = Component.translatable("trade_city.jaymoskingdoms.bank.greet", Money.text(level, at, balance),
			Math.round(INTEREST * 100.0), INTEREST_DAYS);
		ZFighterFolk.ask(player, banker, words, options, enabled, pick -> {
			if (pick >= 0 && pick < picks.size() && teller(banker)) {
				picks.get(pick).run();
				level.playSound(null, banker.blockPosition(), SoundEvents.VILLAGER_TRADE, SoundSource.NEUTRAL, 0.7F, 1.0F);
			}
		});
	}

	private static void option(List<Component> options, List<Boolean> enabled, List<Runnable> picks, Component label, boolean on, Runnable pick) {
		options.add(label);
		enabled.add(on);
		picks.add(pick);
	}

	private static void tell(ServerPlayer player, String key, Object... args) {
		player.sendSystemMessage(Component.translatable("bank.jaymoskingdoms." + key, args).withStyle(ChatFormatting.GOLD));
	}

	private static void deposit(ServerPlayer player, long milli) {
		MinecraftServer server = player.level().getServer();
		if (milli <= 0L || !Money.charge(player, milli)) {
			return;
		}
		credit(server, player.getUUID(), milli);
		tell(player, "deposited", Money.text(player, milli), Money.text(player, balance(server, player.getUUID())));
	}

	private static void withdraw(ServerPlayer player, long milli) {
		MinecraftServer server = player.level().getServer();
		long take = debit(server, player.getUUID(), milli);
		if (take <= 0L) {
			return;
		}
		Money.pay(player, take);
		tell(player, "withdrew", Money.text(player, take), Money.text(player, balance(server, player.getUUID())));
	}
}
