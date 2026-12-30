package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.KingdomsMoney;
import com.jaymospowers.past.PastLuggage;
import com.jaymospowers.power.zfighter.PatrolLaw;
import com.jaymospowers.power.zfighter.PatrolSquad;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldWays.Place;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * What the clerks of the Long Hall are for (Andy's pick, 2026-12-30: "hand in finds for pay, ask for a patroller, settle a warrant"): the one at the
 * front sends you to the right desk, and lights the way.
 * <ul>
 * <li><b>Finds.</b> The clerk buys what's in your hand: the thing you brought home from a day gone by, or something of another world
 * ({@link #FINDS}, {@link #RARE}), so much a day.</li>
 * <li><b>The watch.</b> One of the Patrol comes along with you for a day ({@link PatrolSquad#lend}), whoever you are, if there's no warrant on you.</li>
 * <li><b>Warrants.</b> A warrant, or a fine from out in space, is paid off here.</li>
 * </ul>
 */
final class HoldDesks {
	// ---- tuning ----
	/** What a find is worth, and the thing from a day gone by, by how rare it is (thousandths of a silver), and the most paid out in a day. */
	static final long FIND = KingdomsMoney.worth(1) / 8, RARE_FIND = KingdomsMoney.worth(4), PAST = KingdomsMoney.worth(16), PAST_RARER = KingdomsMoney.worth(8), DAILY = KingdomsMoney.worth(40);
	/** The fine for each crime on a warrant. */
	static final long CRIME = KingdomsMoney.worth(24);
	private static final long DAY = 24000L;
	private static final String KEY = "talk.jaymospowers.hold.", BACK = "talk.jaymospowers.zfighter.back";

	static final TagKey<Item> FINDS = TagKey.create(Registries.ITEM, JaymosPowers.id("farwatch_finds")), RARE = TagKey.create(Registries.ITEM, JaymosPowers.id("farwatch_rare_finds"));

	/** What somebody's been paid for finds, and on which day. */
	record Paid(long day, long much) {
		static final Codec<Paid> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("day").forGetter(Paid::day),
			Codec.LONG.fieldOf("much").forGetter(Paid::much)).apply(i, Paid::new));
	}

	static final AttachmentType<Paid> PAID = AttachmentRegistry.create(JaymosPowers.id("farwatch_finds_paid"), b -> b.persistent(Paid.CODEC).copyOnDeath());

	private HoldDesks() {
	}

	/** {@code player} talks to whoever has post {@code i}, if it's one of these desks. */
	static boolean talk(ServerPlayer player, LivingEntity clerk, int i) {
		switch (i) {
			case HoldPosts.FRONT -> front(player, clerk);
			case HoldPosts.FINDS -> finds(player, clerk, "finds.hello");
			case HoldPosts.WATCH -> watch(player, clerk);
			case HoldPosts.WARRANTS -> warrants(player, clerk);
			case HoldPosts.FILES -> ZFighterNpcs.ask(player, clerk, Component.translatable(KEY + "files." + clerk.getRandom().nextInt(2)), List.of(option("file", true, () -> HoldFile.show(player))));
			case HoldPosts.READER -> {
				return HoldHearing.talk(player, clerk);
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	private static ZFighterNpcs.Option option(String key, boolean may, Runnable pick, Object... args) {
		return ZFighterNpcs.Option.of(KEY + "opt." + key, may, pick, args);
	}

	private static void front(ServerPlayer player, LivingEntity clerk) {
		ZFighterNpcs.ask(player, clerk, Component.translatable(KEY + "front." + clerk.getRandom().nextInt(3)), List.of(
			option("where", true, () -> HoldGuide.ask(player)),
			option("finds", true, () -> HoldGuide.show(player, Place.FINDS)),
			option("watch", true, () -> HoldGuide.show(player, Place.WATCH)),
			option("warrant", true, () -> HoldGuide.show(player, Place.WARRANTS)),
			option("files", true, () -> HoldGuide.show(player, Place.FILES))));
	}

	// ---------------------------------------------------------------- finds

	private static long today(ServerPlayer player) {
		return player.level().getServer().overworld().getGameTime() / DAY;
	}

	/** What's left of the day's money for {@code player}. */
	static long left(ServerPlayer player) {
		Paid paid = player.getAttached(PAID);
		return paid == null || paid.day != today(player) ? DAILY : Math.max(0L, DAILY - paid.much);
	}

	/** Whether {@code stack} is the thing {@code player} last brought home from a day gone by. */
	static boolean past(ServerPlayer player, ItemStack stack) {
		PastLuggage.Taken taken = player.getAttached(PastLuggage.TAKEN);
		return taken != null && !stack.isEmpty() && stack.is(taken.what().getItem());
	}

	/** What one of {@code stack} fetches, or 0. */
	static long each(ItemStack stack) {
		return stack.is(RARE) ? RARE_FIND : stack.is(FINDS) ? FIND : 0L;
	}

	/** What the one thing from a day gone by fetches. */
	static long worth(ItemStack stack) {
		return PAST + PAST_RARER * stack.getRarity().ordinal();
	}

	private static void finds(ServerPlayer player, LivingEntity clerk, String words) {
		ItemStack held = player.getMainHandItem();
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		Runnable back = () -> finds(player, clerk, "finds.more");
		if (past(player, held)) {
			long pays = worth(held);
			int day = player.getAttached(PastLuggage.TAKEN).day();
			options.add(option("past", true, () -> {
				ItemStack now = player.getMainHandItem();
				if (clerk.isAlive() && past(player, now)) {
					now.shrink(1);
					player.removeAttached(PastLuggage.TAKEN);
					pays(player, pays);
				}
				finds(player, clerk, "finds.thanks");
			}, held.getHoverName(), day, KingdomsMoney.text(player, pays)));
		}
		long each = each(held);
		if (each > 0L) {
			int many = (int) Math.min(held.getCount(), left(player) / each);
			options.add(option(many > 0 ? "sell" : "enough", many > 0, () -> {
				ItemStack now = player.getMainHandItem();
				int sold = (int) Math.min(Math.min(many, now.getCount()), left(player) / each);
				if (clerk.isAlive() && each(now) == each && sold > 0) {
					now.shrink(sold);
					Paid paid = player.getAttached(PAID);
					player.setAttached(PAID, new Paid(today(player), (paid == null || paid.day != today(player) ? 0L : paid.much) + each * sold));
					pays(player, each * sold);
				}
				finds(player, clerk, "finds.thanks");
			}, many, held.getHoverName(), KingdomsMoney.text(player, each * many)));
		}
		options.add(option("buys", true, () -> ZFighterNpcs.ask(player, clerk, Component.translatable(KEY + "finds.buys"), List.of(ZFighterNpcs.Option.of(BACK, true, back)))));
		ZFighterNpcs.ask(player, clerk, Component.translatable(KEY + (options.size() == 1 && words.equals("finds.hello") ? "finds.empty" : words)), options);
	}

	private static void pays(ServerPlayer player, long much) {
		KingdomsMoney.pay(player, much);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.4F, 0.8F);
	}

	// ---------------------------------------------------------------- the watch

	private static void watch(ServerPlayer player, LivingEntity clerk) {
		String says = PatrolSquad.has(player) ? "watch.has" : HoldDesks.owes(player) ? "watch.wanted" : "watch.hello";
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		if (PatrolSquad.has(player)) {
			options.add(option("done", true, () -> {
				PatrolSquad.home(player);
				ZFighterNpcs.ask(player, clerk, Component.translatable(KEY + "watch.back"), List.of());
			}));
		} else {
			options.add(option("lend", !owes(player), () -> {
				if (clerk.isAlive() && !owes(player) && PatrolSquad.lend(player)) {
					ZFighterNpcs.ask(player, clerk, Component.translatable(KEY + "watch.given"), List.of());
				}
			}));
		}
		ZFighterNpcs.ask(player, clerk, Component.translatable(KEY + says), options);
	}

	// ---------------------------------------------------------------- warrants

	static boolean owes(ServerPlayer player) {
		return PatrolLaw.fine(player, CRIME) > 0L;
	}

	private static void warrants(ServerPlayer player, LivingEntity clerk) {
		long fine = PatrolLaw.fine(player, CRIME);
		if (fine <= 0L) {
			ZFighterNpcs.ask(player, clerk, Component.translatable(KEY + "warrants.none"), List.of());
			return;
		}
		ZFighterNpcs.ask(player, clerk, Component.translatable(KEY + "warrants.hello", KingdomsMoney.text(player, fine)), List.of(
			option("pay", KingdomsMoney.canPay(player, fine), () -> {
				if (clerk.isAlive() && PatrolLaw.fine(player, CRIME) == fine && KingdomsMoney.charge(player, fine)) {
					PatrolLaw.settles(player);
					ZFighterNpcs.ask(player, clerk, Component.translatable(KEY + "warrants.paid"), List.of());
				}
			}, KingdomsMoney.text(player, fine))));
	}
}
