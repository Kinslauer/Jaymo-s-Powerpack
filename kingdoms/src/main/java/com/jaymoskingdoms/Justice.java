package com.jaymoskingdoms;

import com.jaymoskingdoms.night.vampires.VampirePlayers;
import com.jaymoskingdoms.night.vampires.Vampires;
import com.jaymoskingdoms.night.werewolves.Lycans;
import com.jaymoskingdoms.player.gear.WeaponDeeds;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;

/**
 * Whether a killing was just ({@link Karma}). Andy (2026-12-02): "wanton murder and unjust killings will weight you toward
 * manifesting the reaper". Only people are judged here (villagers, a realm's folk, players); beasts are {@link Commandments}'
 * acts. Every blow a player lands on a person is noted ({@link Fight}): who started it, and whether the person lay downed.
 * When one of them dies by that player's hand:
 * <ul>
 * <li><b>Fair game</b> carries no blood: a known criminal, an outlaw, a vampire, a player the law hunts, anyone of a realm at
 * war with the killer's, or one who struck first. Cutting down a criminal or an outlaw on their feet is even a little light.</li>
 * <li><b>Murder</b> ({@link #MURDER}): they started it on someone who had done them no harm. A child is far worse
 * ({@link #CHILD}); someone asleep worse ({@link #ASLEEP}).</li>
 * <li><b>Executing the helpless</b>: finishing a downed person who was no fair game adds {@link #HELPLESS}; even one who
 * fought you and lost could have been spared ({@link #SPARED}).</li>
 * <li><b>Killing the law</b>: a guard cut down by one his realm hunts ({@link #LAWMAN}): he was doing his duty.</li>
 * </ul>
 * Being seen doesn't matter: the spirits and the gods see what the guards don't.
 */
public final class Justice {
	/** Blood for a murder, more for a child, more for a sleeper, for a downed one finished, for one who could have been spared, for a guard killed by one he hunted. */
	static final float MURDER = 12.0F, CHILD = 30.0F, ASLEEP = 6.0F, HELPLESS = 4.0F, SPARED = 2.0F, LAWMAN = 10.0F;
	/** Light for a criminal or an outlaw brought down on their feet. */
	static final float JUST = 1.0F;
	/** A fight is remembered this long after its last blow (ticks); someone who struck you this recently started it. */
	static final int FIGHT_TICKS = 20 * 60;

	/** The last fight a person was in with a player: who, whether that player started it, the last blow's time, whether they lay downed for it. */
	private record Fight(UUID attacker, boolean attackerStarted, long at, boolean downed, boolean asleep) {
	}

	private static final Map<UUID, Fight> FIGHTS = new HashMap<>();

	private Justice() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> FIGHTS.clear());
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			note(entity, source);
			return true;
		});
		ServerLivingEntityEvents.AFTER_DEATH.register(Justice::died);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 1200 == 0) {
				long now = server.overworld().getGameTime();
				FIGHTS.values().removeIf(f -> now - f.at > FIGHT_TICKS * 2L);
			}
		});
	}

	/** A person: a villager, one of a realm's folk, or a player. */
	public static boolean person(LivingEntity e) {
		return e instanceof Villager || e instanceof Folk || e instanceof Player;
	}

	private static void note(LivingEntity victim, DamageSource source) {
		if (!(source.getEntity() instanceof ServerPlayer sp) || victim == sp || !person(victim) || !(victim.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		Fight was = FIGHTS.get(victim.getUUID());
		boolean started = was != null && was.attacker.equals(sp.getUUID()) && now - was.at <= FIGHT_TICKS ? was.attackerStarted : !provoked(victim, sp);
		FIGHTS.put(victim.getUUID(), new Fight(sp.getUUID(), started, now, Downed.isDowned(victim), victim.isSleeping()));
	}

	/** {@code victim} had it coming from {@code sp}: they were after them, or struck them within the last minute. */
	private static boolean provoked(LivingEntity victim, ServerPlayer sp) {
		if (victim instanceof Mob m && m.getTarget() == sp) {
			return true;
		}
		return sp.getLastHurtByMob() == victim && sp.tickCount - sp.getLastHurtByMobTimestamp() <= FIGHT_TICKS;
	}

	/** {@code victim} is fair game for {@code killer}: no innocent at all. */
	static boolean fairGame(ServerLevel level, LivingEntity victim, ServerPlayer killer) {
		if (Crooks.fairGame(victim, killer) || Outlaws.is(victim) || Vampires.isVampire(victim) && !VampirePlayers.dhampir(victim) || Lycans.changed(victim)) {
			return true;
		}
		if (victim instanceof ServerPlayer vp && Theft.wantedUntil(vp) > level.getGameTime()) {
			return true;
		}
		Faction f = Factions.at(level.getServer(), level, victim.blockPosition());
		return f != null && Wars.enemy(killer, f);
	}

	private static void died(LivingEntity victim, DamageSource source) {
		Fight fight = FIGHTS.remove(victim.getUUID());
		if (!(source.getEntity() instanceof ServerPlayer killer) || killer == victim || !person(victim) || !(victim.level() instanceof ServerLevel level)) {
			return;
		}
		boolean mine = fight != null && fight.attacker.equals(killer.getUUID()) && level.getGameTime() - fight.at <= FIGHT_TICKS;
		boolean started = mine ? fight.attackerStarted : !provoked(victim, killer);
		boolean downed = mine && fight.downed;
		boolean asleep = mine && fight.asleep || victim.isSleeping();
		if (Downed.isGuard(victim) && Theft.wantedUntil(killer) > level.getGameTime()) {
			// he was doing his duty by one his realm hunts
			Karma.blood(killer, LAWMAN + (downed ? HELPLESS : 0.0F), "lawman");
			return;
		}
		if (fairGame(level, victim, killer)) {
			if (!downed && (Crooks.isCriminal(victim) || Outlaws.is(victim))) {
				Karma.light(killer, JUST, "justice");
			}
			return;
		}
		if (!started) {
			// they fought and lost: no murder, but a downed one could have been spared
			if (downed) {
				Karma.blood(killer, SPARED, "spared");
			}
			return;
		}
		float blood = victim.isBaby() ? CHILD : MURDER;
		if (asleep) {
			blood += ASLEEP;
		}
		if (downed) {
			blood += HELPLESS;
		}
		Karma.blood(killer, blood, victim.isBaby() ? "child" : "murder");
		// the weapon that did it remembers (an innocent on its tally; three stain it)
		WeaponDeeds.innocent(killer, source);
	}
}
