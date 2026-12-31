package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-01): "she called for help, then gave a friendly remark, and walked away, she should have run for help".
 * Someone you threaten runs to the nearest guard ({@link #LOOK}) and tells them, and the guard runs over and warns you off;
 * with no guard about they run from you and hide ({@link Frights#scare}). A guard you threaten doesn't run: they face you.
 * Either way they've no kind word for you for a while ({@link #upset}).
 */
public final class RunForHelp {
	/** A guard is looked for this near (blocks); how near counts as there; a run (or the guard's answer) is given up after this long (ticks). */
	static final double LOOK = 64.0, TOLD = 3.0, FACED = 4.0;
	static final long GIVE_UP = 600L;
	/** How long one who was threatened has no small talk for you (ticks). */
	static final long UPSET = 6000L;
	static final int EVERY = 5;
	static final double RUN = 1.25;

	/** Who runs, to whom, about whom; {@code answering}: a guard on the way to the player. */
	private record Run(UUID to, UUID player, boolean answering, long until) {
	}

	private static final Map<UUID, Run> RUNS = new HashMap<>();
	/** "mob/player" and till when they're upset with them. */
	private static final Map<String, Long> UPSETS = new HashMap<>();

	private RunForHelp() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(RunForHelp::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RUNS.clear();
			UPSETS.clear();
		});
	}

	/** {@code mob} was threatened by {@code player}. */
	static void threatened(ServerLevel level, Mob mob, ServerPlayer player) {
		long now = level.getGameTime();
		UPSETS.put(mob.getUUID() + "/" + player.getUUID(), now + UPSET);
		if (Downed.isGuard(mob)) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
			return;
		}
		LivingEntity guard = guard(level, mob);
		if (guard != null) {
			RUNS.put(mob.getUUID(), new Run(guard.getUUID(), player.getUUID(), false, now + GIVE_UP));
		} else if (mob instanceof Villager v) {
			Frights.scare(level, v, player.position());
		}
	}

	/** Whether {@code mob} has no kind word for {@code player} just now. */
	static boolean upset(Mob mob, ServerPlayer player) {
		Long until = UPSETS.get(mob.getUUID() + "/" + player.getUUID());
		return until != null && until > mob.level().getGameTime();
	}

	/** {@code mob} is running for help, or a guard on the way to whoever they told of: their brain waits ({@link Workers#step}). */
	public static boolean running(Entity mob) {
		return RUNS.containsKey(mob.getUUID());
	}

	private static @Nullable LivingEntity guard(ServerLevel level, Mob from) {
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, from.getBoundingBox().inflate(LOOK, 24.0, LOOK),
			x -> x != from && x.isAlive() && Downed.isGuard(x) && !Downed.isDowned(x) && !x.isSleeping() && !x.isPassenger() && x.getTarget() == null
				&& !(x instanceof Worker w && WarParties.isSoldier(w)) && !running(x))) {
			double d = m.distanceToSqr(from);
			if (d < bestD) {
				bestD = d;
				best = m;
			}
		}
		return best;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		if (!UPSETS.isEmpty() && server.getTickCount() % 1200 == 0) {
			UPSETS.values().removeIf(until -> until < server.overworld().getGameTime());
		}
		Map<UUID, Run> begun = new HashMap<>();
		for (Iterator<Map.Entry<UUID, Run>> it = RUNS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Run> e = it.next();
			Run run = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(run.player());
			if (player == null || !(player.level() instanceof ServerLevel level) || !(level.getEntity(e.getKey()) instanceof PathfinderMob mob) || !mob.isAlive()
				|| Downed.isDowned(mob) || mob.getTarget() != null || level.getGameTime() > run.until()
				|| !(level.getEntity(run.to()) instanceof LivingEntity to) || !to.isAlive()) {
				it.remove();
				continue;
			}
			if (FightToSafety.turned(mob)) {
				// (caught on the way: fighting its way out first, FightToSafety; the run goes on after)
				continue;
			}
			double near = run.answering() ? FACED : TOLD;
			mob.getLookControl().setLookAt(to, 30.0F, 30.0F);
			if (mob.distanceToSqr(to) > near * near) {
				mob.getNavigation().moveTo(to, RUN);
				continue;
			}
			mob.getNavigation().stop();
			it.remove();
			if (run.answering()) {
				Speech.say(level, mob, Component.translatable("run_for_help.jaymoskingdoms.guard." + mob.getRandom().nextInt(2)), Speech.YELLOW, 16.0);
			} else {
				Speech.say(level, mob, Component.translatable("run_for_help.jaymoskingdoms.told." + mob.getRandom().nextInt(2)), Speech.RED, 16.0);
				UPSETS.put(to.getUUID() + "/" + player.getUUID(), level.getGameTime() + UPSET);
				begun.put(to.getUUID(), new Run(player.getUUID(), player.getUUID(), true, level.getGameTime() + GIVE_UP));
			}
		}
		RUNS.putAll(begun);
	}
}
