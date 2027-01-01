package com.jaymoskingdoms;

import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * Townsfolk on the last day under a falling world, when its pull is strong enough to take a person (Jaymo's Powers' {@code
 * incursion.Swept}, which calls these by name). They go in and stay in; whoever is out of doors is Powers' to lift. Here are
 * the going in, what they cry out, and the thanks for a catch.
 */
public final class UpfallFolk {
	/** Folk this near a player go in (blocks), and keep in this long at a time (ticks). */
	private static final double RANGE = 48.0;
	private static final long STAY_IN = 300L;
	/** Lines (lang {@code talk.jaymoskingdoms.upfall_<what>.<n>}) of each kind, heard this far; one in so many looks somebody calls the rest in. */
	private static final int LINES = 4, CALLS = 5;
	private static final double HEARD = 32.0;
	/** What a town thinks better of you by for a catch. */
	private static final int THANKS = 15;

	private UpfallFolk() {
	}

	/** The folk round {@code p} go in under a roof and stay there; those {@code steady} holds down go about their day. */
	public static void hide(ServerLevel level, ServerPlayer p, Predicate<Entity> steady) {
		long now = level.getGameTime();
		RandomSource random = level.getRandom();
		boolean called = random.nextInt(CALLS) != 0;
		for (Villager v : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(RANGE, 24.0, RANGE),
			v -> v.isAlive() && !v.isSleeping() && !v.isNoGravity() && !v.isPassenger() && !Downed.isDowned(v) && !HermitGunner.is(v) && !steady.test(v))) {
			if (!level.canSeeSky(v.blockPosition().above())) {
				// (in already: it stays, and isn't frightened)
				Frights.cover(level, v, v.blockPosition(), now + STAY_IN, false);
				continue;
			}
			BlockPos to = Frights.runningTo(v.getUUID());
			if (to == null || level.canSeeSky(to.above())) {
				to = TakeCover.roof(level, v, now);
			}
			if (to == null) {
				continue;
			}
			Frights.takeCover(level, v, to, now + STAY_IN);
			BehaviorUtils.setWalkAndLookTargetMemories(v, to, 0.85F, 1);
			if (!called && !v.isBaby()) {
				called = true;
				say(level, v, "in");
			}
		}
	}

	/** {@code who} says something of the kind {@code what}: {@code in} (get inside), {@code hold} (holding on), {@code gone} (carried off), {@code thanks}. */
	public static void say(ServerLevel level, LivingEntity who, String what) {
		Speech.say(level, who, Component.translatable("talk.jaymoskingdoms.upfall_" + what + "." + level.getRandom().nextInt(LINES)),
			what.equals("thanks") ? Speech.GOLD : Speech.RED, HEARD);
	}

	/** {@code player} caught {@code who} as they fell: thanks, and their town hears of it. */
	public static void caught(ServerLevel level, LivingEntity who, ServerPlayer player) {
		say(level, who, "thanks");
		Faction town = Factions.at(level.getServer(), level, player.blockPosition());
		if (town != null) {
			Reputation.change(player, town, THANKS);
		}
	}
}
