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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Expands {@link ClericHeals} and {@link TownTrades} healers with peaceful daily rounds checking on bruised villagers
 * and tending frightened townsfolk sheltering indoors during or after a raid.
 */
public final class ClericRounds {
	static final int EVERY = 20;
	static final double WATCHED = 72.0, SCAN = 28.0, REACH = 2.6;
	static final float WALK = 0.58F;
	/** Bruised threshold (below full health, above ClericHeals.BADLY combat splash threshold). */
	static final float BRUISED = 0.95F, HEAL_AMOUNT = 5.0F;
	/** How long after a raid ends clerics continue shelter-care visits (ticks). */
	static final long POST_RAID_TICKS = 1800L;
	static final long VISIT_GAP = 240L, TRIP_MAX = 400L;
	static final int HEAL_COLOR = 0x8CF2A6;

	private static final class Round {
		final UUID patientId;
		final boolean shelterCare;
		final long started;

		Round(UUID patientId, boolean shelterCare, long started) {
			this.patientId = patientId;
			this.shelterCare = shelterCare;
			this.started = started;
		}
	}

	private static final Map<UUID, Round> ROUNDS = new HashMap<>();
	private static final Map<UUID, Long> LAST_VISIT = new HashMap<>();
	/** Settlement id -> game time a raid was last seen active on it. */
	private static final Map<Integer, Long> LAST_RAID = new HashMap<>();

	private ClericRounds() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ClericRounds::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ROUNDS.clear();
			LAST_VISIT.clear();
			LAST_RAID.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		long tod = Royals.timeOfDay(level);
		boolean day = tod >= 1000L && tod < 12000L;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			boolean raidedNow = Raids.raided(f.id()) || Economy.underAttack(server, f);
			if (raidedNow) {
				LAST_RAID.put(f.id(), now);
			}
			boolean raidCare = raidedNow || (now - LAST_RAID.getOrDefault(f.id(), -POST_RAID_TICKS * 2) <= POST_RAID_TICKS);
			if (!day && !raidCare) {
				continue;
			}
			for (Villager cleric : level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(WATCHED),
				v -> v.isAlive() && !v.isBaby() && !Downed.isDowned(v)
					&& (v.getVillagerData().profession().is(VillagerProfession.CLERIC) || TownTrades.healer(v)))) {
				Round round = ROUNDS.get(cleric.getUUID());
				if (round != null) {
					stepRound(level, cleric, round, now);
				} else if (now >= LAST_VISIT.getOrDefault(cleric.getUUID(), 0L) && Routines.idle(cleric)) {
					startRound(level, cleric, raidCare, now);
				}
			}
		}
	}

	private static void startRound(ServerLevel level, Villager cleric, boolean raidCare, long now) {
		LivingEntity patient = findPatient(level, cleric, raidCare);
		if (patient == null) {
			return;
		}
		boolean shelter = raidCare && (Frights.afraid(patient.getUUID()) || !level.canSeeSky(patient.blockPosition().above()));
		ROUNDS.put(cleric.getUUID(), new Round(patient.getUUID(), shelter, now));
	}

	private static @Nullable LivingEntity findPatient(ServerLevel level, Villager cleric, boolean raidCare) {
		LivingEntity best = null;
		double bestScore = Double.MAX_VALUE;
		List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, cleric.getBoundingBox().inflate(SCAN),
			e -> e != cleric && e.isAlive() && (e instanceof Villager || Downed.isGuard(e)) && !Downed.isDowned(e));
		for (LivingEntity e : near) {
			float share = e.getHealth() / e.getMaxHealth();
			boolean sheltered = raidCare && e instanceof Villager && (Frights.afraid(e.getUUID()) || !level.canSeeSky(e.blockPosition().above()));
			boolean bruised = share < BRUISED;
			if (!bruised && !sheltered) {
				continue;
			}
			// Prioritize bruised folk, then sheltered folk during/after raids
			double score = cleric.distanceToSqr(e) + (bruised ? 0.0 : 200.0);
			if (score < bestScore) {
				bestScore = score;
				best = e;
			}
		}
		return best;
	}

	private static void stepRound(ServerLevel level, Villager cleric, Round round, long now) {
		if (now - round.started > TRIP_MAX || Downed.isDowned(cleric)
			|| !(level.getEntity(round.patientId) instanceof LivingEntity patient) || !patient.isAlive()) {
			ROUNDS.remove(cleric.getUUID());
			return;
		}
		if (cleric.distanceToSqr(patient) > REACH * REACH) {
			BehaviorUtils.setWalkAndLookTargetMemories(cleric, patient.blockPosition(), WALK, 1);
			return;
		}
		cleric.getNavigation().stop();
		cleric.getLookControl().setLookAt(patient, 30.0F, 30.0F);
		cleric.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		patient.heal(HEAL_AMOUNT);
		patient.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 0, true, false));
		level.sendParticles(Fx.mote(HEAL_COLOR, 0.45F), patient.getX(), patient.getY() + 1.2, patient.getZ(), 8, 0.3, 0.35, 0.3, 0.02);
		level.playSound(null, patient.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.55F, 1.3F);
		Speech.say(level, cleric, Component.translatable(
			round.shelterCare ? "speech.jaymoskingdoms.cleric.shelter_care" : "speech.jaymoskingdoms.cleric.rounds"),
			Speech.WHITE, 14.0);
		ROUNDS.remove(cleric.getUUID());
		LAST_VISIT.put(cleric.getUUID(), now + VISIT_GAP);
	}
}
