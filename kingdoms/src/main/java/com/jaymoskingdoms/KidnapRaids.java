package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Kidnapper raid twist: during a settlement raid ({@link Raids}), a designated raider tries to grab a live villager
 * and carry them off toward the raiders' camp rather than only looting chests, creating a live rescue chase for
 * players and town guards.
 * <p>
 * The villager is carried off over the raider's shoulder, kicking and beating at his back (Powers' carry,
 * {@link PowersCompat#npcSnatch}; Andy's carry pick c4), and dropped safely if the kidnapper is killed, downed, or heavily
 * wounded.
 */
public final class KidnapRaids {
	/** Chance a raid picks a kidnapper when entering plunder. */
	static final float KIDNAP_CHANCE = 0.45F;
	static final double SCAN_RANGE = 28.0, GRAB_REACH = 2.4, ANNOUNCE_RANGE = 96.0;
	static final float DROP_HEALTH_SHARE = 0.35F;
	static final int REP_RESCUE = 10;

	private static final class Abduction {
		final UUID victimId;
		final int homeFaction;
		final int campId;
		boolean carrying;

		Abduction(UUID victimId, int homeFaction, int campId) {
			this.victimId = victimId;
			this.homeFaction = homeFaction;
			this.campId = campId;
		}
	}

	/** Raider UUID -> active abduction attempt. */
	private static final Map<UUID, Abduction> ACTIVE = new HashMap<>();
	/** Camp id -> whether this raid already rolled for a kidnapper. */
	private static final Map<Integer, Boolean> ROLLED = new HashMap<>();

	private KidnapRaids() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (!(entity instanceof Mob raider) || !(raider.level() instanceof ServerLevel level)) {
				return;
			}
			Abduction a = ACTIVE.get(raider.getUUID());
			if (a != null && a.carrying && (!raider.isAlive() || Downed.isDowned(raider)
				|| raider.getHealth() <= raider.getMaxHealth() * DROP_HEALTH_SHARE)) {
				ServerPlayer rescuer = source.getEntity() instanceof ServerPlayer sp ? sp : null;
				release(level, raider, a, rescuer);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Mob raider && raider.level() instanceof ServerLevel level) {
				Abduction a = ACTIVE.get(raider.getUUID());
				if (a != null) {
					ServerPlayer rescuer = source.getEntity() instanceof ServerPlayer sp ? sp : null;
					release(level, raider, a, rescuer);
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(KidnapRaids::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ACTIVE.clear();
			ROLLED.clear();
		});
	}

	/** True if {@code raider} is actively carrying off a kidnapped villager. */
	public static boolean carrying(Mob raider) {
		Abduction a = ACTIVE.get(raider.getUUID());
		return a != null && a.carrying;
	}

	/**
	 * Called from {@link Raids} during {@code Phase.PLUNDER} for a free raider.
	 * Returns true while this raider is pursuing or carrying off a villager instead of looting chests.
	 */
	static boolean step(ServerLevel level, Mob raider, Faction target, Faction camp) {
		Abduction a = ACTIVE.get(raider.getUUID());
		if (a == null) {
			if (ROLLED.containsKey(camp.id())) {
				return false;
			}
			ROLLED.put(camp.id(), true);
			if (level.getRandom().nextFloat() > KIDNAP_CHANCE) {
				return false;
			}
			Villager victim = pickVictim(level, raider, target);
			if (victim == null) {
				return false;
			}
			a = new Abduction(victim.getUUID(), target.id(), camp.id());
			ACTIVE.put(raider.getUUID(), a);
		}
		if (!(level.getEntity(a.victimId) instanceof Villager victim) || !victim.isAlive()) {
			ACTIVE.remove(raider.getUUID());
			return false;
		}
		if (!a.carrying) {
			if (raider.distanceToSqr(victim) > GRAB_REACH * GRAB_REACH) {
				raider.getNavigation().moveTo(victim, 1.1);
				return true;
			}
			// (Andy's carry pick c4, 2026-12-19) over the raider's shoulder, kicking and beating at his back as a snatched child
			// does (Powers' carry); sat on his shoulders only without Powers
			if (PowersCompat.npcSnatch(raider, victim) || victim.startRiding(raider, true, true)) {
				a.carrying = true;
				victim.setAttached(CaptiveIdle.DOING, CaptiveIdle.STRAIN);
				raider.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, victim.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 0.9F, 0.9F);
				Speech.say(level, victim, Component.translatable("speech.jaymoskingdoms.raid.kidnap_cry"), Speech.RED, 32.0);
				announceKidnap(level, target, camp, raider);
				// Rally nearby guards onto the kidnapper
				AlarmBells.answer(level, raider.blockPosition(), 48.0, raider, m -> true);
			} else {
				ACTIVE.remove(raider.getUUID());
				return false;
			}
		}
		// Flee toward camp while carrying the villager
		Vec3 home = Vec3.atCenterOf(camp.seat());
		raider.getNavigation().moveTo(home.x, home.y, home.z, 0.95);
		return true;
	}

	/** Clears raid-level kidnapper roll state when a raid ends. */
	static void raidEnded(int campId) {
		ROLLED.remove(campId);
	}

	private static void tick(MinecraftServer server) {
		if (ACTIVE.isEmpty() || server.getTickCount() % 20 != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		for (var e : List.copyOf(ACTIVE.entrySet())) {
			UUID raiderId = e.getKey();
			Abduction a = e.getValue();
			if (!(level.getEntity(raiderId) instanceof Mob raider) || !raider.isAlive() || Downed.isDowned(raider)) {
				if (level.getEntity(raiderId) instanceof Mob gone) {
					PowersCompat.npcLetGo(gone);
				}
				if (level.getEntity(a.victimId) instanceof Villager victim) {
					victim.stopRiding();
					victim.setAttached(CaptiveIdle.DOING, CaptiveIdle.STAND);
				}
				ACTIVE.remove(raiderId);
				continue;
			}
			if (a.carrying) {
				if (!(level.getEntity(a.victimId) instanceof Villager victim) || !victim.isAlive() || !carries(raider, victim)) {
					ACTIVE.remove(raiderId);
					continue;
				}
				if (server.getTickCount() % 80 == 0) {
					Speech.say(level, victim, Component.translatable("speech.jaymoskingdoms.raid.kidnap_cry"), Speech.RED, 24.0);
				}
			}
		}
	}

	/** Whether {@code raider} has {@code victim} over its shoulder (or, without Powers, on its shoulders). */
	private static boolean carries(Mob raider, Villager victim) {
		return PowersCompat.npcDragging(raider) == victim || victim.getVehicle() == raider;
	}

	private static void release(ServerLevel level, Mob raider, Abduction a, @Nullable ServerPlayer rescuer) {
		ACTIVE.remove(raider.getUUID());
		if (level.getEntity(a.victimId) instanceof Villager victim && victim.isAlive()) {
			if (PowersCompat.npcDragging(raider) == victim) {
				PowersCompat.npcLetGo(raider);
			}
			victim.stopRiding();
			victim.setAttached(CaptiveIdle.DOING, CaptiveIdle.STAND);
			Speech.say(level, victim, Component.translatable("speech.jaymoskingdoms.raid.kidnap_rescued"), Speech.GOLD, 24.0);
			if (rescuer != null) {
				Faction home = Factions.get(level.getServer(), a.homeFaction);
				if (home != null && !home.fallen()) {
					Reputation.change(rescuer, home, REP_RESCUE);
				}
				rescuer.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.raid.kidnap_saved", victim.getName()));
			}
		}
	}

	private static @Nullable Villager pickVictim(ServerLevel level, Mob raider, Faction target) {
		Villager best = null;
		double bestD = Double.MAX_VALUE;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(target.seat()).inflate(SCAN_RANGE),
			v -> v.isAlive() && !v.isBaby() && !Downed.isGuard(v) && !Rulers.is(v) && !v.isPassenger()
				&& !Downed.isDowned(v) && !Visitors.is(v) && !Envoys.is(v))) {
			double d = raider.distanceToSqr(v);
			if (d < bestD) {
				bestD = d;
				best = v;
			}
		}
		return best;
	}

	private static void announceKidnap(ServerLevel level, Faction target, Faction camp, Mob raider) {
		Component msg = Component.translatable("message.jaymoskingdoms.raid.kidnap", camp.name(), target.name())
			.withStyle(ChatFormatting.RED);
		// (no words in chat: the town cries it; far off, it's news)
		if (!Heard.shout(level, raider.position(), ANNOUNCE_RANGE, Component.translatable("heard.jaymoskingdoms.raid.kidnap." + level.getRandom().nextInt(3)), Speech.RED)) {
			Post.news(level.getServer(), msg);
		}
	}
}
