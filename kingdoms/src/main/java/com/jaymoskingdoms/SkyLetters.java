package com.jaymoskingdoms;

import com.jaymoskingdoms.astronomy.FallPages;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * What those who watch the sky write to you (Andy's Sky-watchers picks, 2026-12-30), brought as any letter is ({@link Post#letter}):
 * <ul>
 * <li><b>A worry</b>, some days before a world shows: two lights are drawing together ({@link SkyWord#signs}). Now and then for nothing at
 * all, more often from a stargazer than a hermit, and then a few days later they say they're sorry.</li>
 * <li><b>The night it shows</b>, over ours or another world round our sun: what it is, how long it takes and what it does on its way, as the
 * old charts have it. Nobody's wrong about one that's there. The ones nobody sees in time catch them out as well, and they say so.</li>
 * <li><b>The Farwatch's post</b> writes of the worlds too far off to see from home, to whoever has been to them ({@link #post}).</li>
 * </ul>
 * Tell a hermit what you saw on one ({@link #told}), and the letters say who's on it as well. A hermit you've met writes to you by name; before that it's one you've never heard of.
 */
public final class SkyLetters {
	/** How often it's thought about (ticks). */
	private static final int EVERY = 200;
	/** A worry over nothing comes after a wait of this many days and up to so many more, with nothing falling; it's taken back after this long. */
	static final int WRONG_LEAST = 12, WRONG_MORE = 18, SORRY = 2 * SkyWord.DAY;
	/** How often a true worry comes from a stargazer, and a false one. */
	private static final float GAZER_RIGHT = 0.2F, GAZER_WRONG = 0.7F;
	/** Variants of each part of a letter; the names of those you've never met. */
	static final int LINES = 2, NAMES = 4;
	private static final String K = "letter.jaymoskingdoms.sky.";
	private static final List<String> WHERE = List.of("sky", "sea", "oak");

	/**
	 * How it stands: the number of the last thing there was to write of; that of the worry that's on now (0: none), and whether it's over
	 * nothing; that of the last apology; each world that something is falling on, and its number; and how long (ticks) till the next worry over
	 * nothing, or till this one is taken back (0: not settled yet).
	 */
	record Kept(int last, int worry, boolean wrong, int sorry, Map<String, Integer> falls, int till) {
		static final Kept NONE = new Kept(0, 0, false, 0, Map.of(), 0);
		static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("last", 0).forGetter(Kept::last),
			Codec.INT.optionalFieldOf("worry", 0).forGetter(Kept::worry),
			Codec.BOOL.optionalFieldOf("wrong", false).forGetter(Kept::wrong),
			Codec.INT.optionalFieldOf("sorry", 0).forGetter(Kept::sorry),
			Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("falls", Map.of()).forGetter(Kept::falls),
			Codec.INT.optionalFieldOf("wait", 0).forGetter(Kept::till)).apply(i, Kept::new));
	}

	/** On the Overworld. */
	static final AttachmentType<Kept> KEPT = AttachmentRegistry.create(JaymosKingdoms.id("sky_letters"), b -> b.persistent(Kept.CODEC));
	/** On a player: the number of the last thing they've been written to about. */
	static final AttachmentType<Integer> WRITTEN = AttachmentRegistry.create(JaymosKingdoms.id("sky_letters_written"), b -> b.persistent(Codec.INT).copyOnDeath());

	/** A hermit who knows you: their name, and where they live ({@code sky}, {@code sea} or {@code oak}). */
	record Friend(String name, String where) {
		static final Codec<Friend> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("name").forGetter(Friend::name),
			Codec.STRING.fieldOf("where").forGetter(Friend::where)).apply(i, Friend::new));
	}

	/** On a player: the last hermit they met. */
	static final AttachmentType<Friend> FRIEND = AttachmentRegistry.create(JaymosKingdoms.id("sky_hermit_met"), b -> b.persistent(Friend.CODEC).copyOnDeath());

	/** On a player: the kinds of falling world they've told a hermit of, a bit each ({@link #told}). */
	static final AttachmentType<Integer> TOLD = AttachmentRegistry.create(JaymosKingdoms.id("sky_hermits_told"), b -> b.persistent(Codec.INT).copyOnDeath());
	/** How many kinds of falling world there are (Powers' {@code Incursion.Kind}). */
	static final int KINDS = 4;

	private SkyLetters() {
	}

	// ---- what you saw up there -------------------------------------------------------------------------------------------

	/** The kinds of falling world {@code player} knows the people of: they've stood on it, or had it in a telescope ({@link FallPages}). */
	private static int seen(ServerPlayer player) {
		int seen = SkyWord.walked(player);
		for (FallPages.Page page : FallPages.of(player)) {
			seen |= page.kind() >= 0 && page.kind() < KINDS ? 1 << page.kind() : 0;
		}
		return seen;
	}

	/** A kind {@code player} has seen and told no hermit of, that of {@code fall} first; -1 with none. */
	static int untold(ServerPlayer player, SkyWord.@Nullable Fall fall) {
		int left = seen(player) & ~player.getAttachedOrElse(TOLD, 0);
		return left == 0 ? -1 : fall != null && fall.kind() >= 0 && (left & 1 << fall.kind()) != 0 ? fall.kind() : Integer.numberOfTrailingZeros(left);
	}

	/** {@code player} tells {@code hermit} all they saw up there: from now on the letters say who's on it ({@link #write}). */
	static void told(ServerPlayer player, LivingEntity hermit) {
		player.setAttached(TOLD, player.getAttachedOrElse(TOLD, 0) | seen(player));
		if (!player.hasAttached(FRIEND)) {
			met(player, hermit);
		}
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("sky letters attachments: {} {} {} {}", KEPT, WRITTEN, FRIEND, TOLD);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY == 0 && !server.getPlayerList().getPlayers().isEmpty() && SkyWord.ready()) {
				tick(server);
			}
		});
	}

	/** {@code player} has met {@code hermit}, who'll write. */
	static void met(ServerPlayer player, LivingEntity hermit) {
		player.setAttached(FRIEND, new Friend(hermit.getName().getString(), where(Hermits.story(hermit))));
	}

	/** Where a hermit of {@code story} ({@link Hermits#story}) lives: {@code sky}, {@code sea} or {@code oak}. */
	static String where(String story) {
		return story.startsWith("sea_") ? "sea" : story.startsWith("oak_") ? "oak" : "sky";
	}

	// ---- when ------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel home = Factions.level(server);
		List<SkyWord.Fall> falls = SkyWord.falls(server);
		Kept was = home.getAttachedOrElse(KEPT, Kept.NONE);
		Kept now = next(was, falls.stream().map(SkyWord.Fall::target).toList(), SkyWord.signs(server), SkyWord.counting(server), home.getRandom());
		if (!now.equals(was)) {
			home.setAttached(KEPT, now);
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator()) {
				continue;
			}
			int written = player.getAttachedOrElse(WRITTEN, 0);
			if (written >= now.last()) {
				continue;
			}
			if (now.sorry() > written && written >= now.sorry() - 1) {
				// (only to somebody who was worried)
				write(player, "sorry", null);
			}
			if (now.worry() > written) {
				write(player, now.wrong() ? "wrong" : "worry", null);
			}
			for (SkyWord.Fall fall : falls) {
				if (now.falls().getOrDefault(Integer.toString(fall.target()), 0) > written) {
					write(player, "shows", fall);
				}
			}
			player.setAttached(WRITTEN, now.last());
		}
	}

	/**
	 * {@code k}, {@link #EVERY} ticks on: something is falling on each of {@code falls}; {@code signs} that one soon will; {@code counting} once
	 * worlds have begun to come at all.
	 */
	static Kept next(Kept k, List<Integer> falls, boolean signs, boolean counting, RandomSource random) {
		if (!falls.isEmpty()) {
			int last = k.last();
			Map<String, Integer> on = new HashMap<>();
			for (int world : falls) {
				String key = Integer.toString(world);
				Integer had = k.falls().get(key);
				on.put(key, had != null ? had : ++last);
			}
			return new Kept(last, 0, false, k.sorry(), Map.copyOf(on), 0);
		}
		if (signs) {
			return k.worry() != 0 && !k.wrong() ? k.falls().isEmpty() ? k : new Kept(k.last(), k.worry(), false, k.sorry(), Map.of(), 0)
				: new Kept(k.last() + 1, k.last() + 1, false, k.sorry(), Map.of(), 0);
		}
		if (k.wrong()) {
			return k.till() > EVERY ? new Kept(k.last(), k.worry(), true, k.sorry(), Map.of(), k.till() - EVERY)
				: new Kept(k.last() + 1, 0, false, k.last() + 1, Map.of(), 0);
		}
		if (!counting) {
			return k.falls().isEmpty() && k.worry() == 0 ? k : new Kept(k.last(), 0, false, k.sorry(), Map.of(), 0);
		}
		if (k.till() == 0) {
			return new Kept(k.last(), 0, false, k.sorry(), Map.of(), (WRONG_LEAST + random.nextInt(WRONG_MORE + 1)) * SkyWord.DAY);
		}
		return k.till() > EVERY ? new Kept(k.last(), 0, false, k.sorry(), Map.of(), k.till() - EVERY)
			: new Kept(k.last() + 1, k.last() + 1, true, k.sorry(), Map.of(), SORRY);
	}

	// ---- what ------------------------------------------------------------------------------------------------------------

	/** A letter to {@code player}: a {@code worry} (or one that's {@code wrong}), that they're {@code sorry}, or that {@code fall} {@code shows}. */
	static void write(ServerPlayer player, String what, SkyWord.@Nullable Fall fall) {
		RandomSource random = player.getRandom();
		boolean worry = what.equals("worry") || what.equals("wrong");
		boolean gazer = worry && random.nextFloat() < (what.equals("wrong") ? GAZER_WRONG : GAZER_RIGHT);
		if (gazer || what.equals("sorry") && Boolean.TRUE.equals(player.removeAttached(FROM_GAZER))) {
			if (worry) {
				player.setAttached(FROM_GAZER, true);
			}
			String part = worry ? "worry" : "sorry";
			send(player, Component.translatable(K + "from.gazer"), List.of(line("gazer." + part, random)));
			return;
		}
		Friend friend = player.getAttached(FRIEND);
		String where = friend != null ? friend.where() : WHERE.get(random.nextInt(WHERE.size()));
		Component name = friend != null ? Component.literal(friend.name()) : Component.translatable(K + "name." + random.nextInt(NAMES));
		List<Component> lines = new ArrayList<>();
		lines.add(line((friend != null ? "friend." : "stranger.") + where, random));
		if (fall == null) {
			lines.add(line(worry ? "worry." + where : "sorry." + where, random));
		} else {
			lines.add(fall.home() ? line(fall.stage() > 1 || fall.left() < 5 * SkyWord.DAY / 2 ? "late.home" : "shows.home", random)
				: Component.translatable(K + (fall.stage() > 1 || fall.left() < 5 * SkyWord.DAY / 2 ? "late.world." : "shows.world.") + random.nextInt(LINES), SkyWord.name(fall.target())));
			if (player.getAttachedOrElse(TOLD, 0) != 0 && fall.kind() >= 0 && fall.kind() < KINDS) {
				// (nobody at home had ever thought to look for people on one, before somebody told them)
				lines.add(line("who." + fall.kind(), random));
			}
			lines.add(line(fall.home() ? "guide.home" : "guide.world", random));
		}
		send(player, Component.translatable(K + "from." + where, name), lines);
	}

	/** {@code player}'s friend among the hermits is dead by the great gun: one of the others writes, and nobody they know is left to. */
	static void lost(ServerPlayer player, String name) {
		player.removeAttached(FRIEND);
		RandomSource random = player.getRandom();
		String where = WHERE.get(random.nextInt(WHERE.size()));
		send(player, Component.translatable(K + "from." + where, Component.translatable(K + "name." + random.nextInt(NAMES))), List.of(Component.translatable(K + "lost." + random.nextInt(LINES), name)));
	}

	/** On a player: the last worry they were sent was a stargazer's, so it's a stargazer who's sorry. */
	static final AttachmentType<Boolean> FROM_GAZER = AttachmentRegistry.create(JaymosKingdoms.id("sky_letter_from_gazer"), b -> b.persistent(Codec.BOOL).copyOnDeath());

	private static Component line(String key, RandomSource random) {
		return Component.translatable(K + key + "." + random.nextInt(LINES));
	}

	private static void send(ServerPlayer player, Component from, List<Component> lines) {
		ItemStack letter = Post.sealed(player, from, lines, null);
		if (player.level().dimension() == Level.OVERWORLD) {
			Post.later(player.getUUID(), letter);
			return;
		}
		// (no bird flies that far: it's come out with the Farwatch's own, and is there in your pack)
		player.getInventory().placeItemBackInInventory(letter, Prediction.SERVER_ONLY);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, 0.9F);
	}

	/**
	 * Called by Jaymo's Powers (by name), where it once had a red line in chat: the Farwatch's post writes to {@code player} of {@code world}, on
	 * the Far Shore or by a sun of its own ({@code kind}: {@code shore} or {@code other_sun}): it's {@code seen}, it's {@code closing}, the world
	 * is {@code lost}, or it was the last of them and it's {@code dark}. True: it's written.
	 */
	public static boolean post(ServerPlayer player, String kind, String what, Component world) {
		send(player, Component.translatable(K + "from.post"), List.of(Component.translatable(K + "post." + kind + "." + what, world), line("post.after." + (what.equals("seen") || what.equals("closing") ? "coming" : "gone"), player.getRandom())));
		return true;
	}

	/** An operator's {@code /skywatch letter <which>}: that letter, to whoever asks. */
	static LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("letter").then(Commands.argument("which", StringArgumentType.word())
			.suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("worry", "wrong", "sorry", "home", "world", "late", "post"), b))
			.executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				switch (StringArgumentType.getString(c, "which")) {
					case "home" -> write(player, "shows", new SkyWord.Fall(SkyWord.HOME, 0, 1, 4 * SkyWord.DAY));
					case "late" -> write(player, "shows", new SkyWord.Fall(SkyWord.HOME, 0, 2, 2 * SkyWord.DAY));
					case "world" -> write(player, "shows", new SkyWord.Fall(1, 0, 1, 4 * SkyWord.DAY));
					case "post" -> post(player, "shore", "seen", SkyWord.name(1));
					case "wrong" -> write(player, "wrong", null);
					case "sorry" -> write(player, "sorry", null);
					default -> write(player, "worry", null);
				}
				return 1;
			}));
	}
}
