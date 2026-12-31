package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.Barbarians;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * Andy's busy-fighting pick f1 (2026-12-08, after a villager walked at him "busy (fighting)" with nobody to fight): one of
 * the settlement's everyday people (a villager or a civilian of its folk, not a guard, soldier or raider) set on a foe
 * drops it once it's dead, down, more than {@link #GIVE_UP} blocks off, or out of their sight for {@link #UNSEEN_TICKS},
 * and goes back to their day. Guards and soldiers keep after a foe that is still on its feet, so chases and arrests go on
 * as before. A scrap ({@link Retaliation}) lets go by the same measure on its own.
 */
public final class FoeDrop {
	// ===== the knobs ================================================================================================
	/** Ticks between looks; how far around each player (blocks) people are looked over. */
	static final int EVERY = 20;
	static final double AROUND = 64.0;
	/** A foe farther than this (blocks) is let go; one out of sight this long (ticks) too. */
	static final double GIVE_UP = 16.0;
	static final long UNSEEN_TICKS = 20L * 10;
	// ================================================================================================================

	/** Who → when they last had sight of their foe. */
	private static final Map<Mob, Long> SEEN = new WeakHashMap<>();

	private FoeDrop() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(FoeDrop::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SEEN.clear());
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		java.util.Set<UUID> looked = new java.util.HashSet<>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!(player.level() instanceof ServerLevel level)) {
				continue;
			}
			long now = level.getGameTime();
			for (PathfinderMob mob : level.getEntitiesOfClass(PathfinderMob.class, player.getBoundingBox().inflate(AROUND),
				m -> m.isAlive() && civilian(m))) {
				if (!looked.add(mob.getUUID())) {
					continue;
				}
				LivingEntity foe = Comrades.target(mob);
				if (foe == null) {
					SEEN.remove(mob);
					continue;
				}
				String why = why(mob, foe, now);
				if (why != null) {
					SEEN.remove(mob);
					Comrades.stand(mob);
					mob.setAggressive(false);
					JaymosKingdoms.LOGGER.debug("[busy fighting] {} let {} go: {}", mob.getName().getString(), foe.getName().getString(), why);
				}
			}
		}
	}

	/** Why {@code mob} lets {@code foe} go just now, or null if the fight is still on. */
	private static String why(Mob mob, LivingEntity foe, long now) {
		if (!foe.isAlive() || foe.isRemoved() || foe.level() != mob.level()) {
			return "gone";
		}
		if (Downed.isDowned(foe)) {
			return "down";
		}
		if (mob.distanceTo(foe) > GIVE_UP) {
			return "too far";
		}
		if (mob.hasLineOfSight(foe)) {
			SEEN.put(mob, now);
			return null;
		}
		long seen = SEEN.computeIfAbsent(mob, k -> now);
		return now - seen > UNSEEN_TICKS ? "out of sight" : null;
	}

	/** One of the everyday people: a villager or folk who isn't a guard, a soldier or a raider. */
	private static boolean civilian(PathfinderMob mob) {
		if (mob.isBaby() || Downed.isGuard(mob)) {
			return false;
		}
		if (mob instanceof Villager v) {
			return !McaCompat.isGuard(v);
		}
		return mob instanceof Folk folk && !folk.combatant() && !Barbarians.isRaider(folk);
	}
}
