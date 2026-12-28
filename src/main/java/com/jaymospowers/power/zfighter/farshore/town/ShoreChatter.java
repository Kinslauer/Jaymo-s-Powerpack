package com.jaymospowers.power.zfighter.farshore.town;

import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.farshore.town.ShoreFolk.Who;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PathfinderMob;
import org.jspecify.annotations.Nullable;

/**
 * Two of the survivors who don't share a tongue, trying (Andy: "the npcs should be unable to understand each other either ... and they can
 * learn like you would too"). One says something, and the other answers what they think it was. Each time they have a little more of each
 * other's words, and once there's enough of them the answer is the right one. What a player near by hears is as much as they know of
 * either ({@link ShoreTongue}), so it's a while before you know how badly it's going.
 */
final class ShoreChatter {
	// ---- tuning ----
	private static final int LOOKS_EVERY = 40, LEAST = 500, MORE = 700, ANSWERS = 70;
	private static final double APART = 11.0, HEARS = 15.0;
	/** How many words each has of the other's for one try, and for every day they live side by side; and how much they need to answer rightly. */
	private static final int LEARNS = 12, BY_LIVING = 15;
	private static final double ENOUGH = 0.5;
	/** How many things there are to say. */
	static final int SCENES = 9;
	private static final long DAY = 24000L;

	private record Answer(PathfinderMob from, PathfinderMob to, Who who, Who other, int scene, int at) {
	}

	private static final List<Answer> COMING = new ArrayList<>();
	/** When the next try is, on each level. */
	private static final Map<ServerLevel, Integer> NEXT = new HashMap<>();
	private static long day = -1L;

	private ShoreChatter() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ShoreChatter::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			COMING.clear();
			NEXT.clear();
			day = -1L;
		});
	}

	private static void tick(MinecraftServer server) {
		if (ShoreFolk.ABOUT.isEmpty()) {
			return;
		}
		int now = server.getTickCount();
		if (!COMING.isEmpty()) {
			COMING.removeIf(answer -> {
				if (now < answer.at) {
					return false;
				}
				answers(server, answer);
				return true;
			});
		}
		if (now % LOOKS_EVERY != 0) {
			return;
		}
		long today = server.overworld().getGameTime() / DAY;
		if (today != day) {
			if (day >= 0L) {
				living(server);
			}
			day = today;
		}
		for (Who who : List.of(Who.KEEPER, Who.TWAIN_CHIEF, Who.WORKS_CHIEF)) {
			PathfinderMob one = ShoreFolk.about(who);
			if (one != null && one.level() instanceof ServerLevel level && now >= NEXT.computeIfAbsent(level, l -> now + LEAST / 2)) {
				NEXT.put(level, now + LEAST + level.getRandom().nextInt(MORE));
				tries(level);
			}
		}
	}

	/** Another day side by side: those who are out have picked up a few words. */
	private static void living(MinecraftServer server) {
		for (Who who : ShoreFolk.ABOUT.values()) {
			for (ShoreFolk.People people : ShoreFolk.People.values()) {
				if (!who.camps() || ShoreFolk.ABOUT.values().stream().anyMatch(w -> w.home == who.home && w.people == people)) {
					ShoreTongue.teach(server, who, people.key(), BY_LIVING);
				}
			}
		}
	}

	/** Two of them near each other, of two peoples, with somebody there to hear it. */
	private static void tries(ServerLevel level) {
		List<Map.Entry<PathfinderMob, Who>> here = ShoreFolk.ABOUT.entrySet().stream().filter(e -> e.getKey().level() == level && e.getKey().isAlive() && e.getValue() != Who.BETWEEN
			&& e.getKey().getTarget() == null && !ShoreThrowers.called(level)).toList();
		List<Answer> pairs = new ArrayList<>();
		for (Map.Entry<PathfinderMob, Who> one : here) {
			if (hearer(one.getKey()) == null) {
				continue;
			}
			for (Map.Entry<PathfinderMob, Who> other : here) {
				if (one.getValue().people != other.getValue().people && one.getKey().distanceTo(other.getKey()) < APART) {
					pairs.add(new Answer(one.getKey(), other.getKey(), one.getValue(), other.getValue(), level.getRandom().nextInt(SCENES), level.getServer().getTickCount() + ANSWERS));
				}
			}
		}
		if (pairs.isEmpty()) {
			return;
		}
		Answer pair = pairs.get(level.getRandom().nextInt(pairs.size()));
		pair.from.getLookControl().setLookAt(pair.to, 30.0F, 30.0F);
		says(pair.from, pair.who, "chat." + pair.scene + ".says");
		COMING.add(pair);
	}

	private static void answers(MinecraftServer server, Answer answer) {
		if (!answer.to.isAlive() || answer.to.isRemoved() || !answer.from.isAlive() || answer.to.level() != answer.from.level()) {
			return;
		}
		boolean got = ShoreTongue.knows(server, answer.other, answer.who.people.key()) >= ENOUGH;
		answer.to.getLookControl().setLookAt(answer.from, 30.0F, 30.0F);
		says(answer.to, answer.other, "chat." + answer.scene + (got ? ".right" : ".wrong"));
		if (got && answer.to.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, answer.from.getX(), answer.from.getY() + 1.6, answer.from.getZ(), 4, 0.4, 0.3, 0.4, 0.0);
		}
		ShoreTongue.teach(server, answer.other, answer.who.people.key(), LEARNS);
		ShoreTongue.teach(server, answer.who, answer.other.people.key(), LEARNS);
	}

	/** Said aloud, as whoever is nearest hears it. */
	private static void says(PathfinderMob mob, Who who, String what) {
		ServerPlayer hearer = hearer(mob);
		if (hearer != null) {
			ZFighterKingdoms.say(mob, ShoreTongue.overhear(hearer, who, Component.translatable(ShoreTongue.KEY + what)), ShoreFolkTalk.COLOR, HEARS);
		}
	}

	static @Nullable ServerPlayer hearer(PathfinderMob mob) {
		return mob.level().getNearestPlayer(mob, HEARS) instanceof ServerPlayer player ? player : null;
	}
}
