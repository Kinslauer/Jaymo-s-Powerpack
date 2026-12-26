package com.jaymospowers.power.zfighter.wroth;

import com.jaymospowers.compat.KingdomsCompat;
import java.util.Locale;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The {@link Wroth}'s three sides (Andy, 2026-12-26: "All hostility should now be between Humanoid, Monster, and Nonhuman"; his
 * picks): the human bloods, everybody else who talks (the illagers among them), and the monsters. Each hold is of one side
 * ({@link WrothHolds.Life}). They go for the other two on sight and never for their own, but for the fights over a hold's ladder.
 * Its beasts are on none of them ({@link Wroth#beast}). A Vile soul born there is on the side their blood puts them; anybody only
 * visiting is a stranger to all three.
 */
final class WrothSides {
	// ---- tuning ----
	/** Out of ten holds, so many are human. */
	private static final int HUMANS = 5;
	/** The bloods a hold may be of (Kingdoms' {@code Heritage.Kind} keys), as often as they're named here. */
	private static final String[] HUMAN_BLOODS = {"heartlander", "heartlander", "heartlander", "nightborn", "nightborn", "earthling", "earthling", "stormborn", "dawnborn"};
	private static final String[] OTHER_BLOODS = {"orc", "orc", "orc", "goblin", "goblin", "goblin", "beastfolk", "beastfolk", "stoneborn", "stoneborn", "hornkin",
		"warriorborn", "emberborn", "frostborn"};
	/** One in so many of a hold is of some other blood of the same side. */
	private static final int ODD_ONE = 5;
	/** How near its owner somebody who follows a player comes through (blocks). */
	private static final double WITH = 32.0;

	enum Side {
		HUMAN, OTHER, MONSTER;

		/** On everybody of it who can't be told by looking. */
		String tag() {
			return "jaymospowers_wroth_side_" + this.name().toLowerCase(Locale.ROOT);
		}
	}

	private WrothSides() {
	}

	/** Which side {@code e} is on; null for a beast, and for anybody not from there. */
	static @Nullable Side of(Entity e) {
		if (e instanceof Player player) {
			return player.getAttachedOrElse(Wroth.OF_IT, false) ? blood(player) : null;
		}
		if (e.entityTags().contains(Side.HUMAN.tag())) {
			return Side.HUMAN;
		}
		if (e.entityTags().contains(Side.OTHER.tag()) || illager(e)) {
			return Side.OTHER;
		}
		return Wroth.monster(e) ? Side.MONSTER : null;
	}

	/** The side {@code e}'s blood puts them on (human without Kingdoms, or with no blood of note). */
	static Side blood(LivingEntity e) {
		return KingdomsCompat.humanBlood(e) ? Side.HUMAN : Side.OTHER;
	}

	static boolean illager(Entity e) {
		return e instanceof AbstractIllager || e instanceof Vex;
	}

	/** Whether somebody on {@code mine} goes for {@code other}: anyone on another side, and any stranger, but never a beast. */
	static boolean foes(Side mine, LivingEntity other) {
		if (!other.isAlive() || !(other instanceof Player || other instanceof Mob) || Wroth.beast(other) || WrothBlood.captive(other)
			|| other instanceof Player player && (player.isCreative() || player.isSpectator())) {
			return false;
		}
		return of(other) != mine;
	}

	/** A new hold's side. */
	static Side roll(RandomSource random) {
		return random.nextInt(10) < HUMANS ? Side.HUMAN : Side.OTHER;
	}

	/** The blood most of a new hold of {@code side} is of. */
	static String kin(Side side, RandomSource random) {
		String[] from = side == Side.HUMAN ? HUMAN_BLOODS : OTHER_BLOODS;
		return from[random.nextInt(from.length)];
	}

	/** The blood of one of a hold of {@code side} whose own is {@code kin}. */
	static String one(Side side, String kin, RandomSource random) {
		return kin.isEmpty() || random.nextInt(ODD_ONE) == 0 ? kin(side, random) : kin;
	}

	/** Whether {@code villager}, come in just now, is with a player who's there: they're on that player's side if the player has one. */
	static boolean follows(ServerLevel level, Entity villager) {
		for (ServerPlayer player : level.players()) {
			if (player.distanceTo(villager) < WITH
				&& Boolean.TRUE.equals(KingdomsCompat.call("Followers", "takesOrders", new Class<?>[] {Entity.class, ServerPlayer.class}, false, villager, player))) {
				Side side = of(player);
				if (side != null) {
					villager.addTag(side.tag());
				}
				return true;
			}
		}
		return false;
	}
}
