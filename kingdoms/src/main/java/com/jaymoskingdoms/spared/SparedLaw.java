package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.spared.Spared.Side;
import com.jaymoskingdoms.spared.SparedBook.Standing;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;

/**
 * The two laws of the {@link Spared} and where a player stands with each. East of the line everybody with a gift signs the Roll or is wanted;
 * signed, the guards let you be and there's paid work, and the list has your name on it. West of it there are two rules, hurt nobody
 * and help when you can: take them up and you're one of theirs. Their hunters come only for somebody gifted who's killed somebody who
 * wasn't.
 */
public final class SparedLaw {
	/** What a job done pays (in the coins of the land), and how many of what's on the roads at night it takes. */
	private static final int PAY = 12, CLEARS = 6;
	/** The west's hunters let it go after this many jobs done for the free town. */
	private static final int FORGIVEN = 3;

	private SparedLaw() {
	}

	/** Whether {@code player} has a gift, as that land counts them. */
	public static boolean gifted(ServerPlayer player) {
		return PowersCompat.power(player) != null;
	}

	/** Whether {@code side} goes for {@code player} on sight. */
	static boolean wants(Side side, ServerPlayer player) {
		Standing now = SparedBook.of(player);
		return side == Side.EAST ? now.wanted : now.hunted;
	}

	/** {@code player} puts their name on the Roll. */
	static void sign(ServerPlayer player) {
		Standing now = SparedBook.of(player);
		now.signed = true;
		now.wanted = false;
		now.side = Side.EAST;
		now.save(player);
		SparedFolk.anger(Side.EAST, player, 0L);
		say(player, "signed", ChatFormatting.GOLD);
	}

	/** Takes their name off it again, which is against the law. */
	static void strike(ServerPlayer player) {
		Standing now = SparedBook.of(player);
		now.signed = false;
		now.wanted = true;
		now.side = now.side == Side.EAST ? null : now.side;
		now.job = "";
		now.save(player);
		say(player, "wanted", ChatFormatting.RED);
	}

	/** {@code player} is one of the free town's from now on. */
	static void join(ServerPlayer player) {
		Standing now = SparedBook.of(player);
		now.side = Side.WEST;
		now.job = "";
		now.save(player);
		say(player, "joined", ChatFormatting.GREEN);
	}

	static void say(ServerPlayer player, String what, ChatFormatting colour) {
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.spared." + what).withStyle(colour));
	}

	// ---------------------------------------------------------------- work

	/** Whether {@code player} can take a job today. */
	static boolean work(ServerLevel level, ServerPlayer player) {
		Standing now = SparedBook.of(player);
		return now.job.isEmpty() && now.jobDay != day(level);
	}

	static long day(ServerLevel level) {
		return level.getServer().overworld().getOverworldClockTime() / 24000L;
	}

	static void take(ServerPlayer player, String job) {
		Standing now = SparedBook.of(player);
		now.job = job;
		now.done = 0;
		now.jobDay = day(player.level());
		now.save(player);
	}

	/** How much of {@code job} is still to do. */
	static int left(Standing now) {
		return now.job.startsWith("road") ? Math.max(0, CLEARS - now.done) : now.done > 0 ? 0 : 1;
	}

	/** {@code player} has done what they said they would, for {@code side}: paid in the east, thanked in the west. */
	static void done(ServerPlayer player, Side side) {
		Standing now = SparedBook.of(player);
		now.job = "";
		now.done = 0;
		if (side == Side.EAST) {
			now.east++;
			Money.pay(player, Money.worth(PAY));
		} else {
			now.west++;
			player.heal(player.getMaxHealth());
			if (now.hunted && now.west >= FORGIVEN) {
				now.hunted = false;
				now.blood = 0;
			}
		}
		now.save(player);
	}

	// ---------------------------------------------------------------- blood

	/** {@code player} has killed one of that land's people. */
	static void killed(ServerLevel level, ServerPlayer player, LivingEntity dead, SparedFolk.Post post) {
		if (player.isCreative()) {
			return;
		}
		Standing now = SparedBook.of(player);
		if (post.side() == Side.EAST) {
			now.wanted = true;
			now.signed = false;
		}
		if (gifted(player) && PowersCompat.gift(dead) == null) {
			now.blood++;
			if (!now.hunted) {
				now.hunted = true;
				say(player, "hunted", ChatFormatting.RED);
			}
		}
		if (now.side == post.side()) {
			now.side = null;
		}
		now.save(player);
	}

	/** Something that walks the roads at night is dead: whoever's paid to see to it has done one more. */
	static void slew(LivingEntity dead, DamageSource source) {
		if (dead instanceof Enemy && Spared.in(dead.level()) && source.getEntity() instanceof ServerPlayer player) {
			Standing now = SparedBook.of(player);
			if (now.job.startsWith("road") && now.done < CLEARS) {
				now.done++;
				now.save(player);
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.spared.road", now.done, CLEARS).withStyle(ChatFormatting.YELLOW));
			}
		}
	}
}
