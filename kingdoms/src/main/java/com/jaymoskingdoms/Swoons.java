package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import org.jspecify.annotations.Nullable;

/**
 * Andy's pick r6 (2026-12-15): folk go down from causes of their own, not only from a road's robbers. Now and then, within
 * sight of a player in a town, someone with a reason to drops where they stand: worked off their feet in the working hours,
 * gone too long without food or drink ({@link Needs}), the midday sun in a hot land, a sickness (more often in a town with the
 * plague), or the drink at a tavern or a festival's toasts after dark. They say so as they go ({@code swoon.jaymoskingdoms.
 * <cause>.N}), the cause is kept ({@link DownCauses}), and they lie out ({@link PowersCompat#knockOut}) until someone gets them
 * up or they come round on their own. Got up by you, they have the rescue conversation ({@link RescueTalk}), and what got them
 * down can become something you do for them ({@link CauseErrands}).
 */
public final class Swoons {
	/** How often each player is looked at (ticks), how long at the least between swoons near the same player, and the first. */
	static final int LOOK_EVERY = 200, BETWEEN = 20 * 60 * 18, FIRST = 20 * 60 * 6;
	/** The chance, each look once it's due, that someone near goes down. */
	static final float CHANCE = 0.08F;
	/** How near (blocks), and not too near (you'd have seen it coming). */
	static final double NEAR = 24.0, NOT_NEARER = 5.0;
	/** How long they lie out if nobody gets them up (ticks): two to four minutes. */
	static final int OUT = 20 * 120, OUT_MORE = 20 * 120;
	/** A hot land's least temperature; a sickness's chance against the others, and in a town with the plague. */
	static final float HOT = 1.0F, SICK = 0.15F, SICK_PLAGUE = 0.5F;
	static final int LINES = 3;

	/** How long one who's just swooned is left for the player who saw it before the townsfolk come to tend them (ticks). */
	static final int YOURS_FIRST = 20 * 40;

	/** When each player was last near a swoon (game time). */
	private static final Map<UUID, Long> LAST = new HashMap<>();
	/** Who swooned, and when (game time). */
	private static final Map<UUID, Long> SWOONED = new HashMap<>();

	private Swoons() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Swoons::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
			LAST.clear();
			SWOONED.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % LOOK_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!Loaded.under(player)) {
				continue;
			}
			if (player.isSpectator() || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}
			long now = level.getGameTime();
			Long last = LAST.get(player.getUUID());
			if (last == null) {
				LAST.put(player.getUUID(), now - BETWEEN + FIRST);
				continue;
			}
			if (now - last < BETWEEN || level.getRandom().nextFloat() >= CHANCE) {
				continue;
			}
			if (swoon(level, player)) {
				LAST.put(player.getUUID(), now);
			}
		}
	}

	/** Someone near {@code player} with a reason to goes down; whether anyone did. */
	private static boolean swoon(ServerLevel level, ServerPlayer player) {
		List<Villager> near = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(NEAR),
			v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && v.distanceTo(player) > NOT_NEARER && v.hasLineOfSight(player)
				&& !Downed.isDowned(v) && !TalkThreads.busy(v) && !Conversations.busy(v) && Recollections.rememberer(v)
				&& DownCauses.inTown(v));
		java.util.Collections.shuffle(near, new java.util.Random(level.getRandom().nextLong()));
		for (Villager v : near) {
			DownCauses.Cause cause = cause(level, v);
			if (cause == null) {
				continue;
			}
			if (!PowersCompat.knockOut(level, v, OUT + level.getRandom().nextInt(OUT_MORE))) {
				return false;
			}
			DownCauses.set(v, cause);
			SWOONED.put(v.getUUID(), level.getGameTime());
			// (to the one who sees it, so it shows over their head: words said aloud to nobody show as dots)
			Speech.sayTo(level, v, player, Component.translatable("swoon.jaymoskingdoms." + cause.key() + "." + level.getRandom().nextInt(LINES)),
				Speech.YELLOW);
			return true;
		}
		return false;
	}

	/** {@code body} swooned in front of a player only just now: theirs to see to first ({@code Downed} keeps the townsfolk off). */
	static boolean fresh(net.minecraft.world.entity.Entity body) {
		Long at = SWOONED.get(body.getUUID());
		if (at == null) {
			return false;
		}
		if (body.level().getGameTime() - at > YOURS_FIRST) {
			SWOONED.remove(body.getUUID());
			return false;
		}
		return true;
	}

	/** What would put {@code v} down now, if anything. */
	static DownCauses.@Nullable Cause cause(ServerLevel level, Villager v) {
		RandomSource random = level.getRandom();
		long time = level.getOverworldClockTime() % 24000L;
		boolean day = time < 12000L;
		Needs.Need need = Needs.pressing(v);
		if (need == Needs.Need.HUNGER) {
			return DownCauses.Cause.HUNGER;
		}
		if (need == Needs.Need.THIRST) {
			return DownCauses.Cause.THIRST;
		}
		if (!day && (Festivals.toasting(v) || Remedies.inTavern(level, v))) {
			return DownCauses.Cause.DRINK;
		}
		Faction f = Factions.at(level.getServer(), level, v.blockPosition());
		boolean plague = f != null && TownTroubles.has(level.getServer(), f.id(), TownTroubles.PLAGUE);
		if (random.nextFloat() < (plague ? SICK_PLAGUE : SICK)) {
			return DownCauses.Cause.SICK;
		}
		if (day && time >= 4000L && time < 8000L && level.canSeeSky(v.blockPosition().above())
			&& level.getBiome(v.blockPosition()).value().getBaseTemperature() >= HOT) {
			return DownCauses.Cause.HEAT;
		}
		boolean working = !v.getVillagerData().profession().is(VillagerProfession.NONE) && !v.getVillagerData().profession().is(VillagerProfession.NITWIT);
		if (working && time >= 2000L && time < 9000L) {
			return DownCauses.Cause.OVERWORK;
		}
		return null;
	}
}
