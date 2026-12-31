package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.BladeClash;
import com.jaymoskingdoms.night.undead.Thralls;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.Projectile;

/**
 * Andy (2026-11-24): townsfolk "flee if you unsheathe and swing or shoot, or loose an arrow within city limits". A player
 * who swings a weapon ({@link BladeClash#armed}) or looses anything (an arrow, a bolt, a shot) inside a settlement's
 * limits sends the villagers near them who see it running ({@link Frights#scare}); guards and the brave stand ({@link TakeCover}).
 */
public final class ArmedFright {
	/** Villagers this near the player run. */
	static final double NEAR = 24.0;
	/** A settlement's limits: its land, or this near its seat when it has none ({@link Factions#around}). */
	static final double LIMITS = 96.0;
	/** One fright per player at most this often (ticks), so a flurry of swings isn't a flurry of searches. */
	static final int EVERY_TICKS = 20;
	/** A projectile slower than this when it appears was loaded from the ground, not loosed. */
	static final double LOOSED_SPEED_SQR = 0.01;

	private static final Map<UUID, Long> LAST = new HashMap<>();
	/** A villager sent running → the player whose drawn weapon did it ({@link HolsterCalm}: holstering where they see it calms them). */
	private static final Map<UUID, UUID> SCARED_BY = new HashMap<>();

	private ArmedFright() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Projectile shot && shot.getOwner() instanceof ServerPlayer player
				&& shot.getDeltaMovement().lengthSqr() > LOOSED_SPEED_SQR) {
				alarm(level, player);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LAST.clear();
			SCARED_BY.clear();
		});
	}

	/** From the swing mixin: a weapon swung, at a foe or at the air. */
	public static void swung(LivingEntity entity) {
		if (entity instanceof ServerPlayer player && entity.level() instanceof ServerLevel level && BladeClash.armed(player)) {
			alarm(level, player);
		}
	}

	private static void alarm(ServerLevel level, ServerPlayer player) {
		if (player.isCreative() || player.isSpectator()) {
			return;
		}
		long now = level.getGameTime();
		Long last = LAST.get(player.getUUID());
		if (last != null && now - last < EVERY_TICKS) {
			return;
		}
		LAST.put(player.getUUID(), now);
		Faction f = Factions.around(level.getServer(), level, player.blockPosition(), LIMITS);
		if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN) {
			return;
		}
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(NEAR), Villager::isAlive)) {
			if (Temperaments.fearless(v) || BlastFright.standsGround(v) || v.isSleeping() || Downed.isDowned(v)
				|| v.hasAttached(Captives.CAPTIVE) || Thralls.isThrall(v) || !Sightlines.sees(level, v, player, NEAR)) {
				// (Andy, 2026-12-25: "a realistic sightline to react to") only those who see the blade or bow out run
				continue;
			}
			Frights.scare(level, v, player.position());
			SCARED_BY.put(v.getUUID(), player.getUUID());
		}
		SCARED_BY.keySet().removeIf(id -> !Frights.scared(id));
	}

	/** Whether {@code v} is running scared just now from {@code player}'s drawn weapon. */
	static boolean scaredBy(Villager v, ServerPlayer player) {
		return player.getUUID().equals(SCARED_BY.get(v.getUUID())) && Frights.scared(v.getUUID());
	}

	/** {@code v} let go of their fright of {@code player}'s weapon ({@link HolsterCalm}). */
	static void calmed(Villager v) {
		SCARED_BY.remove(v.getUUID());
		Frights.calm(v.getUUID());
	}
}
