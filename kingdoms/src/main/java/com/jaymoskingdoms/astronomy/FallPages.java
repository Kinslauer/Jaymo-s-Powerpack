package com.jaymoskingdoms.astronomy;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.SkyWord;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * The Astronomer's Journal's pages on falling worlds (Andy's Sky-watchers picks, 2026-12-30: "Keep a page for each one"): one for each
 * that its owner has watched through a telescope (Jaymo's Powers' {@code PodScope} calls {@link #watched} by name) or taken a reading of at
 * an armillary sphere ({@link Measurements}). A page says which world it was over, who was on it if they've looked, what each reading gave, and, once it's
 * over, how it ended, wherever its owner was by then ({@link #settle}). Nothing is written without the journal on you; how it ended is.
 */
public final class FallPages {
	// ---- tuning ----
	/** The most pages kept, and the most readings on one (the oldest go first). */
	static final int PAGES = 32, READINGS = 8;
	/** How often open pages are looked over for an ending (ticks). */
	private static final int EVERY = 100;
	private static final int HOUR = 1000, DAY = 24 * HOUR;

	/** Nobody has looked to see who's on it. */
	public static final int UNSEEN = -1;
	/** How one ended: it's still falling, pushed away, broken, it landed, or it was gone and nobody can say how. */
	public static final int FALLING = 0, PUSHED = 1, BROKEN = 2, LANDED = 3, GONE = 4;

	/** A reading at a sphere: the day it was taken, and how long there was then (ticks of play). */
	public record Reading(long day, int left) {
		static final Codec<Reading> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("day").forGetter(Reading::day),
			Codec.INT.fieldOf("left").forGetter(Reading::left)).apply(i, Reading::new));
	}

	/** A page: the world it falls on (as {@link SkyWord.Fall#target}), what it is (Powers' kinds, or {@link #UNSEEN}), when the page was begun (game time), the readings, how it ended and when. */
	public record Page(int target, int kind, long at, List<Reading> readings, int how, long ended) {
		static final Codec<Page> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("target").forGetter(Page::target),
			Codec.INT.optionalFieldOf("kind", UNSEEN).forGetter(Page::kind),
			Codec.LONG.fieldOf("at").forGetter(Page::at),
			Reading.CODEC.listOf().optionalFieldOf("readings", List.of()).forGetter(Page::readings),
			Codec.INT.optionalFieldOf("how", FALLING).forGetter(Page::how),
			Codec.LONG.optionalFieldOf("ended", 0L).forGetter(Page::ended)).apply(i, Page::new));

		public boolean open() {
			return this.how == FALLING;
		}

		/** The day it was begun, as the journal counts them. */
		public long day() {
			return this.at / DAY + 1;
		}

		public long endDay() {
			return this.ended / DAY + 1;
		}

		Page over(int how, long when) {
			return new Page(this.target, this.kind, this.at, this.readings, how, when);
		}
	}

	/** On a player: their pages, in the order begun. Saved, kept through death, synced to them alone. */
	public static final AttachmentType<List<Page>> KEPT = AttachmentRegistry.create(JaymosKingdoms.id("astronomy_falling_worlds"),
		builder -> builder.persistent(Page.CODEC.listOf()).copyOnDeath()
			.syncWith(ByteBufCodecs.fromCodec(Page.CODEC.listOf()), AttachmentSyncPredicate.targetOnly()));

	private FallPages() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY == 0) {
				tick(server);
			}
		});
	}

	/** {@code player}'s pages (empty if none). */
	public static List<Page> of(Player player) {
		return player.getAttachedOrElse(KEPT, List.of());
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			List<Page> had = of(player);
			if (had.stream().anyMatch(Page::open) && SkyWord.ready()) {
				List<SkyWord.Fall> falls = SkyWord.falls(server);
				keep(player, had, settle(had, SkyWord.ended(server), w -> falls.stream().anyMatch(f -> f.target() == w), server.overworld().getGameTime()));
			}
		}
	}

	/** Called by Jaymo's Powers (by name): {@code player} has made out through a telescope what's falling on {@code target}, a world of {@code kind}. True if they'd a journal on them to write it in. */
	public static boolean watched(ServerPlayer player, int target, int kind) {
		if (!AstronomersJournal.carries(player)) {
			return false;
		}
		List<Page> had = of(player);
		keep(player, had, seen(had, target, kind, now(player)));
		return true;
	}

	/** A reading at a sphere of all that's falling, written in {@code player}'s journal. */
	static void counted(ServerPlayer player, List<SkyWord.Fall> falls) {
		List<Page> had = of(player), next = had;
		for (SkyWord.Fall fall : falls) {
			next = read(next, fall.target(), fall.left(), now(player));
		}
		keep(player, had, next);
	}

	private static long now(ServerPlayer player) {
		return player.level().getServer().overworld().getGameTime();
	}

	private static void keep(ServerPlayer player, List<Page> had, List<Page> next) {
		if (!next.equals(had)) {
			player.setAttached(KEPT, next);
		}
	}

	// ---- what goes on them -----------------------------------------------------------------------------------------------

	/** {@code pages} with who's on the one over {@code target} written down. */
	static List<Page> seen(List<Page> pages, int target, int kind, long now) {
		return on(pages, target, now, p -> new Page(p.target, kind, p.at, p.readings, p.how, p.ended));
	}

	/** {@code pages} with a reading of the one over {@code target}: {@code left} to go. One that says the same as the last, to the hour, isn't written twice. */
	static List<Page> read(List<Page> pages, int target, int left, long now) {
		return on(pages, target, now, p -> {
			if (!p.readings.isEmpty() && p.readings.getLast().left() / HOUR == left / HOUR) {
				return p;
			}
			List<Reading> readings = new ArrayList<>(p.readings);
			readings.add(new Reading(now / DAY, left));
			return new Page(p.target, p.kind, p.at, List.copyOf(readings.subList(Math.max(0, readings.size() - READINGS), readings.size())), p.how, p.ended);
		});
	}

	/** {@code change} to the open page on {@code target}, begun now if there's none. */
	private static List<Page> on(List<Page> pages, int target, long now, java.util.function.UnaryOperator<Page> change) {
		List<Page> next = new ArrayList<>(pages);
		for (int i = next.size() - 1; i >= 0; i--) {
			if (next.get(i).open() && next.get(i).target == target) {
				next.set(i, change.apply(next.get(i)));
				return List.copyOf(next);
			}
		}
		next.add(change.apply(new Page(target, UNSEEN, now, List.of(), FALLING, 0L)));
		return List.copyOf(next.subList(Math.max(0, next.size() - PAGES), next.size()));
	}

	/** {@code pages} with how each open one ended, if it has: the first of {@code ended} there since the page was begun; {@link #GONE} if none of them is it and nothing is {@code falling} there. */
	static List<Page> settle(List<Page> pages, List<SkyWord.Ended> ended, Predicate<Integer> falling, long now) {
		return pages.stream().map(p -> {
			if (!p.open()) {
				return p;
			}
			for (SkyWord.Ended e : ended) {
				if (e.target() == p.target && e.at() >= p.at) {
					return p.over(e.how(), e.at());
				}
			}
			return falling.test(p.target) ? p : p.over(GONE, now);
		}).toList();
	}

	// ---- in words --------------------------------------------------------------------------------------------------------

	/** {@code ticks} of play, as a reading gives it: days and hours. */
	public static Component left(int ticks) {
		int days = Math.max(0, ticks) / DAY, hours = Math.max(0, ticks) % DAY / HOUR;
		String k = "gui.jaymoskingdoms.astronomy_journal.left.";
		Component d = days == 1 ? Component.translatable(k + "day") : Component.translatable(k + "days", days);
		Component h = hours == 1 ? Component.translatable(k + "hour") : Component.translatable(k + "hours", hours);
		return days == 0 ? hours == 0 ? Component.translatable(k + "none") : h : hours == 0 ? d : Component.translatable(k + "both", d, h);
	}
}
