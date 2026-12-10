package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Tide tables (the Solar day plan's T5, Andy's picks of 2026-12-09), from Powers' tide model through {@link PowersCompat}:
 * <ul>
 * <li>The almanac ({@link com.jaymoskingdoms.disasters.Almanac}) reads the tides too, on a sea that answers the Pale Moon:
 * the next high water, whether the tides run on their springs or neaps, and how many days to the next king tide.</li>
 * <li>A Tideborn elder (grown {@link CourtWizards#ELDER_DAYS} days) asked about the tides ({@link #ANSWER}) hands over a
 * written tide table for the next {@link #BOOK_DAYS} days: each day's high waters, springs or neaps, and the king tides. Once
 * a home day to each player, and never to one they hold a grudge against: one who is brawling with them, one they like
 * less than not at all (MCA hearts below zero), or one a Tideborn saw fishing within {@link #GRUDGE_DAYS} days
 * ({@link TideFishing}).</li>
 * </ul>
 * Being a book, the table is what the tides were going to do when it was written: it goes out of date like any printed one.
 */
public final class TideTables {
	public static final String ANSWER = "jaymoskingdoms_tides";
	/** Days a written tide table covers, and how many days a Tideborn remembers seeing you fish. */
	static final int BOOK_DAYS = 8, GRUDGE_DAYS = 3;
	/** Days set out on each page of the book. */
	static final int DAYS_A_PAGE = 4;
	/** Tides run this small or less ({@code Solar.homeRange}) at the neaps. */
	static final double NEAPS = 0.8;
	static final long HOME_DAY = 24000L;

	/** The home day (counted from the clock) each player last had a table from an elder. */
	static final AttachmentType<Long> LAST_TABLE = AttachmentRegistry.create(JaymosKingdoms.id("tide_table_day"),
		builder -> builder.persistent(Codec.LONG));

	/** Game time a Tideborn last saw each player fish (kept while the server runs). */
	private static final Map<UUID, Long> SEEN_FISHING = new HashMap<>();

	private TideTables() {
	}

	static void register() {
		// loads the class (and its attachment) before any world is read
		JaymosKingdoms.LOGGER.debug("Tide tables ready ({})", LAST_TABLE.identifier());
	}

	// ---------------------------------------------------------------- the almanac

	/** The almanac's tide lines for {@code level} now; none where the sea doesn't answer the moon, or without Powers. */
	public static List<Component> almanac(ServerLevel level) {
		if (!PowersCompat.tidal(level)) {
			return List.of();
		}
		long clock = level.getOverworldClockTime();
		long[] high = PowersCompat.highWaters(clock, clock + HOME_DAY);
		Component when = high.length == 0 ? Component.literal("-") : at(high[0], clock);
		return List.of(Component.translatable("tides.jaymoskingdoms.almanac.high", when, size(clock)),
			Component.translatable("tides.jaymoskingdoms.almanac." + kingKey(clock), kingDays(clock)));
	}

	/** Springs, neaps or between, at home clock time {@code clock}. */
	private static Component size(long clock) {
		return Component.translatable(PowersCompat.springTideAt(clock) ? "tides.jaymoskingdoms.springs"
			: PowersCompat.tideRange(clock) <= NEAPS ? "tides.jaymoskingdoms.neaps" : "tides.jaymoskingdoms.middling");
	}

	private static String kingKey(long clock) {
		long king = PowersCompat.nextKingTide(clock);
		return king < 0 ? "no_king" : king <= clock ? "king_now" : "king";
	}

	private static long kingDays(long clock) {
		long king = PowersCompat.nextKingTide(clock);
		return Math.max(1L, Math.round((king - clock) / (double) HOME_DAY));
	}

	/** Home clock time {@code at} as an hour (06:00 at sunrise), today, tomorrow or a day named by how far off it is. */
	private static Component at(long at, long now) {
		long ofDay = Math.floorMod(at, HOME_DAY);
		int minutes = (int) ((ofDay * 1440L / HOME_DAY + 360L) % 1440L);
		String hour = String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60 / 15 * 15);
		long days = dayOf(at) - dayOf(now);
		return days <= 0 ? Component.translatable("tides.jaymoskingdoms.today", hour)
			: days == 1 ? Component.translatable("tides.jaymoskingdoms.tomorrow", hour)
			: Component.translatable("tides.jaymoskingdoms.in_days", hour, days);
	}

	/** The calendar day (midnight to midnight) of home clock time {@code clock}. */
	private static long dayOf(long clock) {
		return Math.floorDiv(clock + 6000L, HOME_DAY);
	}

	// ---------------------------------------------------------------- the elders' tables

	/** {@code e} is a Tideborn elder, on a world whose sea answers the moon (and Powers is there to reckon it). */
	public static boolean canAsk(@Nullable Entity e) {
		return e instanceof Villager v && !v.isBaby() && v instanceof Aging aging && v.level() instanceof ServerLevel level
			&& VillagerHeritage.of(v) == Heritage.Kind.TIDEBORN && CourtWizards.isElder(level, aging) && PowersCompat.tidal(level);
	}

	/** A Tideborn saw {@code player} fishing ({@link TideFishing#fished}). */
	static void sawFishing(ServerPlayer player, ServerLevel level) {
		SEEN_FISHING.put(player.getUUID(), level.getGameTime());
	}

	/** Asked about the tides: the elder hands over a table, or says why not. */
	public static void answer(ServerPlayer player, LivingEntity elder, java.util.function.Consumer<Component> say) {
		if (!(elder.level() instanceof ServerLevel level) || !(elder instanceof Villager villager)) {
			return;
		}
		long clock = level.getOverworldClockTime();
		Long seen = SEEN_FISHING.get(player.getUUID());
		boolean grudge = Retaliation.brawlingWith(elder, player) || McaBridge.heartsOf(villager, player) < 0
			|| seen != null && level.getGameTime() - seen < GRUDGE_DAYS * HOME_DAY;
		if (grudge) {
			say.accept(Component.translatable("tides.jaymoskingdoms.elder.refuse." + level.getRandom().nextInt(3)));
			return;
		}
		Long last = player.getAttached(LAST_TABLE);
		long today = dayOf(clock);
		if (last != null && last == today) {
			// already had today's: the elder tells the next high water instead
			long[] high = PowersCompat.highWaters(clock, clock + HOME_DAY);
			say.accept(Component.translatable("tides.jaymoskingdoms.elder.again",
				high.length == 0 ? Component.literal("-") : at(high[0], clock)));
			return;
		}
		player.setAttached(LAST_TABLE, today);
		ItemStack book = book(clock, elder.getName().getString());
		if (!player.getInventory().add(book)) {
			player.drop(book, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 1.0F);
		say.accept(Component.translatable("tides.jaymoskingdoms.elder.give." + level.getRandom().nextInt(3)));
	}

	/** A written tide table for the {@link #BOOK_DAYS} days from {@code clock}, signed by {@code author}. */
	static ItemStack book(long clock, String author) {
		long first = dayOf(clock);
		long start = first * HOME_DAY - 6000L, end = start + BOOK_DAYS * HOME_DAY;
		long[] highs = PowersCompat.highWaters(start, end);
		List<Filterable<Component>> pages = new ArrayList<>();
		net.minecraft.network.chat.MutableComponent page = Component.empty();
		for (int d = 0; d < BOOK_DAYS; d++) {
			long dayStart = start + d * HOME_DAY, dayEnd = dayStart + HOME_DAY;
			List<String> hours = new ArrayList<>();
			for (long t : highs) {
				if (t >= dayStart && t < dayEnd) {
					long ofDay = Math.floorMod(t, HOME_DAY);
					int minutes = (int) ((ofDay * 1440L / HOME_DAY + 360L) % 1440L);
					hours.add(String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60 / 15 * 15));
				}
			}
			long noon = dayStart + 12000L;
			Component day = d == 0 ? Component.translatable("tides.jaymoskingdoms.book.today")
				: d == 1 ? Component.translatable("tides.jaymoskingdoms.book.tomorrow")
				: Component.translatable("tides.jaymoskingdoms.book.day", d);
			page.append(Component.translatable("tides.jaymoskingdoms.book.line", day, String.join(", ", hours), size(noon)));
			page.append("\n");
			if ((d + 1) % DAYS_A_PAGE == 0) {
				pages.add(Filterable.passThrough(page));
				page = Component.empty();
			}
		}
		pages.add(Filterable.passThrough(Component.translatable("tides.jaymoskingdoms.book." + kingKey(clock), kingDays(clock))));
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Tide Table"), author, 0, pages, true));
		return book;
	}
}
