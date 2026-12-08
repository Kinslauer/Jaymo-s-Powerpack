package com.jaymoskingdoms;

import com.jaymoskingdoms.Feasts.Feast;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

/**
 * Wayfarers keep the feasts (Wayfarers part 5, Andy's picks c2, c3, c5-c7 of 2026-12-08; {@link Feasts}). On a feast day the
 * wayfarers who live with you spend their free hours at your Home landmark keeping it, and visitors join them there: they
 * wear the day's piece, dance, eat, raise a toast and keep its customs, and say so in their own voices. The first to find
 * you there gives you the day's piece to wear ({@link #PIECE}). At Midwinter and Christmas each brings you a small gift of
 * their own ({@link #GIFTS}).
 * <p>
 * Each of the cast has a birthday ({@link #BIRTHDAYS}, a day of the game year). On it they tell you when you're near, and a
 * gift you give them counts three times over ({@link #BIRTHDAY_TIMES}), and they say so.
 */
public final class WayfarerFeasts {
	/** How near the Home landmark counts as at the feast (blocks), how near the host must be to be given things. */
	static final double AT_FEAST = 6.0, GIVE_RANGE = 6.0;
	/** The chance each second at the feast of doing something, of keeping the day's custom, and of a line (one in this many). */
	static final float ACT_CHANCE = 0.4F, CUSTOM_CHANCE = 0.35F;
	static final int SAY_ODDS = 45;
	/** How much more a gift counts on a wayfarer's birthday. */
	static final int BIRTHDAY_TIMES = 3;
	/** How near the host must be for a wayfarer to tell them it's their birthday. */
	static final double BIRTHDAY_TELL = 10.0;
	/** Lines each moment has, by voice ({@code wayfarer.jaymoskingdoms.<voice>.<moment>.<n>}); one for each feast. */
	static final int PIECE_LINES = 2, GIFT_LINES = 2, BIRTHDAY_LINES = 1, THANKS_LINES = 2, FEAST_LINES = 1;

	/** Each of the cast's birthday: the day of the game year (0..83), none on a feast or a season's first day. */
	static final Map<String, Integer> BIRTHDAYS = Map.ofEntries(
		Map.entry("bertrand", 15), Map.entry("maud", 28), Map.entry("corwin", 37), Map.entry("rosamund", 47), Map.entry("wren", 60),
		Map.entry("margery", 78), Map.entry("tansy", 5), Map.entry("linnet", 2), Map.entry("odo", 8), Map.entry("hazel", 13),
		Map.entry("gideon", 19), Map.entry("mabel", 22), Map.entry("aldous", 24), Map.entry("agnes", 33), Map.entry("rowena", 40),
		Map.entry("elspeth", 44), Map.entry("piers", 50), Map.entry("kit", 55), Map.entry("lambert", 58), Map.entry("beatrix", 64),
		Map.entry("brennan", 66), Map.entry("edmund", 70), Map.entry("jory", 75), Map.entry("silas", 81));

	/** What each of the cast gives their host at Midwinter and Christmas. */
	static final Map<String, Supplier<ItemStack>> GIFTS = Map.ofEntries(
		Map.entry("bertrand", () -> new ItemStack(Items.IRON_INGOT, 3)),
		Map.entry("maud", () -> new ItemStack(Items.HONEY_BOTTLE, 2)),
		Map.entry("corwin", () -> new ItemStack(Items.MAP)),
		Map.entry("rosamund", () -> new ItemStack(Items.BOOK)),
		Map.entry("wren", () -> new ItemStack(Items.BONE, 4)),
		Map.entry("margery", () -> new ItemStack(Items.CANDLE, 2)),
		Map.entry("tansy", () -> new ItemStack(Items.COD, 3)),
		Map.entry("linnet", () -> new ItemStack(Items.NOTE_BLOCK)),
		Map.entry("odo", () -> new ItemStack(Items.PUMPKIN_PIE, 2)),
		Map.entry("hazel", () -> new ItemStack(Items.SWEET_BERRIES, 6)),
		Map.entry("gideon", () -> new ItemStack(Items.LEATHER, 4)),
		Map.entry("aldous", () -> new ItemStack(Items.WRITABLE_BOOK)),
		Map.entry("brennan", () -> new ItemStack(Items.COOKED_RABBIT, 3)),
		Map.entry("agnes", () -> new ItemStack(Items.COOKED_BEEF, 2)),
		Map.entry("rowena", () -> new ItemStack(Items.GOLD_NUGGET, 4)),
		Map.entry("elspeth", () -> new ItemStack(Items.GLISTERING_MELON_SLICE)),
		Map.entry("piers", () -> new ItemStack(Items.COOKIE, 4)),
		Map.entry("kit", () -> new ItemStack(Items.COMPASS)),
		Map.entry("lambert", () -> new ItemStack(Items.AMETHYST_SHARD, 2)),
		Map.entry("beatrix", () -> new ItemStack(Items.CLOCK)),
		Map.entry("edmund", () -> new ItemStack(Items.LANTERN)),
		Map.entry("jory", () -> new ItemStack(Items.LEAD)),
		Map.entry("mabel", () -> new ItemStack(Items.STRING, 4)),
		Map.entry("silas", () -> new ItemStack(Items.SOUL_LANTERN)));

	/**
	 * What a player has been given at the feasts: "piece|feast" and "gift|feast|wayfarer" → the feast's stamp
	 * ({@link Feasts#stamp}), so each is given once a feast.
	 */
	static final AttachmentType<Map<String, Long>> GIVEN = AttachmentRegistry.create(JaymosKingdoms.id("feast_given"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());

	/** "player|wayfarer|day": told it's their birthday. */
	private static final Set<String> TOLD = new HashSet<>();

	private WayfarerFeasts() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TOLD.clear());
	}

	/** The feast being kept just now (its day, within its hours), or null. */
	static @Nullable Feast keeping(ServerLevel level) {
		return Feasts.keeping(level) ? Feasts.today(level) : null;
	}

	/**
	 * One second of {@code v} ({@code w}) keeping {@code feast} at their host's Home landmark {@code home}: the piece on,
	 * dancing, eating, a toast, the day's custom, a line now and then; and, the host near, the day's piece and gift.
	 */
	static void keep(ServerLevel level, Wayfarers.Wayfarer w, Wayfarers.Stay s, Villager v, Feast feast, BlockPos home) {
		RandomSource random = level.getRandom();
		Feasts.lend(v, feast);
		if (random.nextFloat() < ACT_CHANCE) {
			if (random.nextFloat() < CUSTOM_CHANCE) {
				Feasts.flourish(level, v, home, feast, random);
			} else {
				switch (random.nextInt(3)) {
					case 0 -> {
						// (a turn about the landmark)
						v.getJumpControl().jump();
						v.setYRot(v.getYRot() + 45.0F + random.nextInt(90));
						v.setYHeadRot(v.getYRot());
						level.sendParticles(ParticleTypes.NOTE, v.getX(), v.getY() + 2.2, v.getZ(), 1, 0.3, 0.0, 0.3, random.nextInt(24) / 24.0);
					}
					case 1 -> {
						v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						level.sendParticles(new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM, feastFood(feast)),
							v.getX(), v.getEyeY() - 0.2, v.getZ(), 6, 0.1, 0.1, 0.1, 0.05);
						level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.5F, 1.0F);
					}
					default -> {
						v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						level.sendParticles(ParticleTypes.HAPPY_VILLAGER, v.getX(), v.getEyeY() + 0.4, v.getZ(), 3, 0.2, 0.1, 0.2, 0.0);
						level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.GENERIC_DRINK.value(), SoundSource.NEUTRAL, 0.5F, 1.0F);
					}
				}
			}
		}
		// (Midsummer's bonfire burns at the landmark through the evening while anyone keeps it)
		if (feast == Feast.MIDSUMMER && Royals.timeOfDay(level) >= Festivals.DUSK - 1000L) {
			Feasts.bonfire(level, home, random);
		}
		if (random.nextInt(SAY_ODDS) == 0 && level.getNearestPlayer(v, Wayfarers.SPEECH_RANGE) != null) {
			Speech.say(level, v, line(w, "feast." + feast.key(), FEAST_LINES, random), Speech.GOLD, Wayfarers.SPEECH_RANGE);
		}
		java.util.UUID hostId = Wayfarers.hostId(s);
		ServerPlayer host = hostId == null ? null : level.getServer().getPlayerList().getPlayer(hostId);
		if (host != null && host.level() == level && !host.isSpectator() && v.distanceToSqr(host) <= GIVE_RANGE * GIVE_RANGE) {
			give(level, w, v, host, feast);
		}
	}

	/** What they eat at {@code feast}, for the crumbs. */
	private static net.minecraft.world.item.Item feastFood(Feast feast) {
		return switch (feast) {
			case SOWING -> Items.BREAD;
			case MIDSUMMER -> Items.SWEET_BERRIES;
			case WICKED_HARVEST, HALLOWEEN -> Items.PUMPKIN_PIE;
			case MIDWINTER, CHRISTMAS -> Items.COOKIE;
			case NEW_YEAR -> Items.CAKE;
		};
	}

	/** The host near: the day's piece (from the first of them to find the host), and at a giving feast each one's gift. */
	private static void give(ServerLevel level, Wayfarers.Wayfarer w, Villager v, ServerPlayer host, Feast feast) {
		long stamp = Feasts.stamp(level, feast);
		Map<String, Long> given = host.getAttachedOrElse(GIVEN, Map.of());
		String piece = "piece|" + feast.key();
		String gift = "gift|" + feast.key() + "|" + w.id();
		ItemStack hand = null;
		String moment = null;
		int lines = 0;
		String key = null;
		if (!Long.valueOf(stamp).equals(given.get(piece))) {
			hand = Feasts.piece(feast);
			moment = "piece";
			lines = PIECE_LINES;
			key = piece;
		} else if (feast.giving() && !Long.valueOf(stamp).equals(given.get(gift)) && GIFTS.containsKey(w.id())) {
			hand = GIFTS.get(w.id()).get();
			moment = "gift";
			lines = GIFT_LINES;
			key = gift;
		}
		if (hand == null) {
			return;
		}
		Map<String, Long> out = new HashMap<>(given);
		out.put(key, stamp);
		host.setAttached(GIVEN, out);
		v.getLookControl().setLookAt(host);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (!host.getInventory().add(hand)) {
			host.drop(hand, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		level.playSound(null, host.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.4F, 1.2F);
		Speech.sayTo(level, v, host, line(w, moment, lines, level.getRandom()), Speech.GOLD);
	}

	private static Component line(Wayfarers.Wayfarer w, String moment, int lines, RandomSource random) {
		return Component.translatable(Wayfarers.voiceKey(w, moment, random.nextInt(lines)));
	}

	// ---- birthdays ------------------------------------------------------------------------------------------------------

	/** Today is {@code w}'s birthday. */
	static boolean birthday(ServerLevel level, Wayfarers.Wayfarer w) {
		Integer day = BIRTHDAYS.get(w.id());
		return day != null && Feasts.dayOfYear(level) == day;
	}

	/** On their birthday, a wayfarer tells their host (or a visitor's host) once, when near. */
	static void tell(ServerLevel level, Wayfarers.Wayfarer w, Wayfarers.Stay s, Villager v) {
		if (!birthday(level, w)) {
			return;
		}
		java.util.UUID hostId = Wayfarers.hostId(s);
		ServerPlayer host = hostId == null ? null : level.getServer().getPlayerList().getPlayer(hostId);
		if (host == null || host.level() != level || v.distanceToSqr(host) > BIRTHDAY_TELL * BIRTHDAY_TELL) {
			return;
		}
		if (TOLD.add(host.getUUID() + "|" + w.id() + "|" + Festivals.day(level))) {
			v.getLookControl().setLookAt(host);
			Speech.sayTo(level, v, host, line(w, "birthday", BIRTHDAY_LINES, level.getRandom()), Speech.GOLD);
		}
	}

	/**
	 * (from {@link Likes#gifted}) {@code player} gave {@code who} something worth {@code counted} hearts all told: on a wayfarer's
	 * birthday it counts {@link #BIRTHDAY_TIMES} over (the rest given here), and they say so.
	 */
	static void gifted(Villager who, ServerPlayer player, int counted) {
		if (counted <= 0 || !Wayfarers.is(who) || !(who.level() instanceof ServerLevel level)) {
			return;
		}
		Wayfarers.Wayfarer w = Wayfarers.cast(who);
		if (w == null || !birthday(level, w)) {
			return;
		}
		McaCompat.hearts(who, player, counted * (BIRTHDAY_TIMES - 1));
		level.sendParticles(ParticleTypes.HEART, who.getX(), who.getEyeY() + 0.4, who.getZ(), 5, 0.4, 0.2, 0.4, 0.0);
		Speech.sayTo(level, who, player, line(w, "birthday_thanks", THANKS_LINES, level.getRandom()), Speech.GOLD);
	}
}
