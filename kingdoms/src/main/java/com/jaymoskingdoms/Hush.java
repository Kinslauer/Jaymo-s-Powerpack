package com.jaymoskingdoms;

import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * The ] wheel's Shush, for your companions (Andy's pick, 2026-12-03): everyone near who takes your orders
 * ({@link Followers#takesOrders}, within {@link #RANGE}) crouches and keeps quiet for {@link #TICKS}: no words over their
 * heads ({@link Speech#say} skips them) and no grunts and chatter (silent). Shush again to keep them at it; they stand
 * and talk again when it runs out, or if they're hurt.
 */
public final class Hush {
	static final double RANGE = 16.0;
	static final int TICKS = 1200, EVERY = 10;

	/** Who is hushed: until when, and whether they were silent already (so it isn't undone for them). */
	private record Hushed(long until, boolean wasSilent) {
	}

	private static final Map<Mob, Hushed> HUSHED = new WeakHashMap<>();

	private Hush() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Hush::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Map.Entry<Mob, Hushed> e : HUSHED.entrySet()) {
				end(e.getKey(), e.getValue());
			}
			HUSHED.clear();
		});
	}

	/** {@code player} shushed: their companions near crouch and go quiet. */
	public static void shushed(ServerPlayer player) {
		ServerLevel level = player.level();
		long until = level.getGameTime() + TICKS;
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(RANGE),
			v -> v.isAlive() && !v.isSleeping() && v.distanceToSqr(player) <= RANGE * RANGE && Followers.takesOrders(v, player))) {
			Hushed was = HUSHED.get(v);
			HUSHED.put(v, new Hushed(until, was != null ? was.wasSilent : v.isSilent()));
			v.setSilent(true);
			if (v.getPose() == Pose.STANDING) {
				v.setPose(Pose.CROUCHING);
			}
		}
	}

	/** {@code e} is hushed just now (keeps their words to themselves). */
	public static boolean hushed(Entity e) {
		return e instanceof Mob mob && HUSHED.containsKey(mob);
	}

	private static void end(Mob mob, Hushed h) {
		if (!h.wasSilent) {
			mob.setSilent(false);
		}
		if (mob.getPose() == Pose.CROUCHING) {
			mob.setPose(Pose.STANDING);
		}
	}

	private static void tick(MinecraftServer server) {
		if (HUSHED.isEmpty() || server.getTickCount() % EVERY != 0) {
			return;
		}
		for (Iterator<Map.Entry<Mob, Hushed>> it = HUSHED.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Mob, Hushed> e = it.next();
			Mob mob = e.getKey();
			Hushed h = e.getValue();
			if (mob.isRemoved() || !mob.isAlive() || mob.getLastHurtByMob() != null && mob.tickCount - mob.getLastHurtByMobTimestamp() < EVERY
				|| mob.getTarget() != null || mob.level().getGameTime() >= h.until) {
				end(mob, h);
				it.remove();
				continue;
			}
			// (something else may have stood them up: a seat, a sleep, MCA's own poses)
			if (mob.getPose() == Pose.STANDING) {
				mob.setPose(Pose.CROUCHING);
			}
		}
	}
}
