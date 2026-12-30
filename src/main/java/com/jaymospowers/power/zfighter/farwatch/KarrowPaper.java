package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import java.util.Comparator;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import org.jspecify.annotations.Nullable;

/**
 * Karrow took worlds for a living before he was one of the sixteen, and the Patrol still has a warrant out for him. It's the Farwatch's Patrol now, so
 * they pass him in the hall (Andy, 2026-12-30: "Karrow is still wanted by the Patrol, so he and patrollers get awkward talk about it"). Whoever comes by
 * him with a player in earshot has a few words with him about it, now and then. It's the first Karrow's paper: whoever comes after him has none.
 */
final class KarrowPaper {
	// ---- tuning ----
	/** How often it's looked at, how long between lines, and how long till they're at it again (ticks). */
	private static final int EVERY = 100, SPEAKS = 80, AGAIN = 9000;
	private static final double NEAR = 26.0, HEARD = 20.0;
	private static final int TALKS = 5, LINES = 3, COLOR = 0xFFFFFFFF;

	private static @Nullable PathfinderMob karrow, man;
	private static int talk, line, next, last = -1;

	private KarrowPaper() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(KarrowPaper::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			karrow = man = null;
			next = 0;
		});
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (karrow != null) {
			if (now >= next) {
				says(now);
			}
			return;
		}
		if (now % EVERY != 0 || now < next) {
			return;
		}
		PathfinderMob one = Farwatch.ABOUT.get(Farwatch.Who.KARROW);
		if (one == null || !one.isAlive() || one.getTarget() != null || !(one.level() instanceof ServerLevel level) || level.getNearestPlayer(one, HEARD) == null
			|| Farwatch.roll(server).holder(Farwatch.Who.KARROW) != 0) {
			return;
		}
		PathfinderMob by = level.getEntitiesOfClass(PathfinderMob.class, one.getBoundingBox().inflate(NEAR, 5.0, NEAR), mob -> ZFighterPatrol.patrol(mob) && mob.isAlive() && mob.getTarget() == null)
			.stream().min(Comparator.comparingDouble(one::distanceToSqr)).orElse(null);
		if (by == null) {
			return;
		}
		karrow = one;
		man = by;
		talk = Math.floorMod(last + 1 + level.getRandom().nextInt(TALKS - 1), TALKS);
		last = talk;
		line = 0;
		says(now);
	}

	/** The next line: one of the Patrol has the first and the last, he has the one between. */
	private static void says(int now) {
		if (line >= LINES || !karrow.isAlive() || !man.isAlive() || karrow.getTarget() != null || man.getTarget() != null || karrow.level() != man.level()) {
			karrow = man = null;
			next = now + AGAIN;
			return;
		}
		PathfinderMob who = line == 1 ? karrow : man, to = line == 1 ? man : karrow;
		who.getLookControl().setLookAt(to, 30.0F, 30.0F);
		to.getLookControl().setLookAt(who, 30.0F, 30.0F);
		ZFighterKingdoms.say(who, Component.translatable("talk.jaymospowers.farwatch.paper." + talk + "." + line), COLOR, HEARD + NEAR);
		line++;
		next = now + SPEAKS;
	}
}
