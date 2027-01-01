package com.jaymoskingdoms;

import com.jaymoskingdoms.Temperaments.Temperament;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.world.animals.Pets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * The people calmed when you stand down (Andy, 2026-12-17: "holstering during a fight, or exiting combat mode should calm
 * those who can be, like npcs or friendly pets"). Standing down is Jaymo's Powers' ({@code fight.StandDown}): combat mode
 * put off by your own hand, or a weapon put away by Tab's bare hands with combat mode off, and it lasts till your next blow,
 * combat mode back on, or (bare hands) a weapon back in hand. Powers settles your own pets and the wild beasts; here, within
 * {@link #RANGE}, each of the people makes up their mind at their own pace, all within {@link #WAIT} (Andy: "up to 5s"; the
 * timid at once, the hotheaded last: {@link #delay}), once each time you stand down. Andy's picks:
 * <ul>
 * <li><b>A scrap you started</b> (you struck them, {@link Retaliation}): a chance by their nature, the odds a Stand down on
 * the hail wheel gets ({@link Hails#yieldingCaught}, {@link Hails#yieldingFaced}); taken, they let it go and go back to
 * their day. A seen assault is still a crime, and they remember the blow.</li>
 * <li><b>A scrap they started</b> (a hothead's, one picked over words): a chance by their nature too ({@link #calming}: the
 * timid and kindhearted mostly, the proud, spiteful and hotheaded seldom). A new way out of Andy's 2026-12-02 ruling that
 * they stay hostile till beaten, disarmed or unable to reach you.</li>
 * <li><b>Foes set on you</b> (bandits, raiders, orc and barbarian camps, illagers): one roll, at the odds a Greet parley
 * gets with one already set on you ({@link Hails#parleying}, halved); taken, it's a truce as a parley's.</li>
 * <li><b>Squared up or tense with you</b>: squaring up ends, and the tension drops a step ({@link Hails#ease}).</li>
 * <li><b>Running from your drawn weapon in town</b> ({@link ArmedFright}): they stop running once you've holstered where
 * they can see you.</li>
 * <li><b>A villager's dog set on you</b> ({@link Pets}): it calms along with its villager: once they've let it go, or at
 * once if they weren't in it. That holds for as long as you stay stood down.</li>
 * <li><b>Guards</b> ({@link Downed#isGuard}): never. The law keeps on.</li>
 * </ul>
 * Each one calmed says a line over their head; one who won't have it says so. Your followers on the Fight order break off
 * while you're stood down ({@link Followers}). Not calmed at all: one who has seen you fight with the shield you still hold,
 * and one you struck within two minutes of calming them, for five minutes after ({@link PowersCompat#mayCalm}). That blow is
 * remembered as a threat ({@link Recollections.Kind#THREATENED}).
 */
public final class HolsterCalm {
	// ===== the knobs ================================================================================================
	/** How far (blocks) round you standing down reaches, and how often (ticks) it is looked at. */
	static final double RANGE = 24.0;
	static final int EVERY = 5;
	/** The quickest make up their minds this soon (ticks), and the last by this long (Andy: "up to 5s"). */
	static final int FIRST = 10, WAIT = 100;
	/** A village dog settles this long (ticks) after its villager has let the fight go. */
	static final int DOG_WAIT = 20;
	/** Someone running from your weapon sees you holster within this (blocks). */
	static final double SEEN = 32.0;
	/** A blow this soon (ticks) after calming them is remembered as a threat. */
	static final long TRUST_TICKS = 20L * 120;
	/** Lines (lang {@code hail.jaymoskingdoms.holster.<kind>.N}). */
	static final int LINES = 4;
	// ================================================================================================================

	/** Jaymo's Powers' bleeding damage. */
	private static final ResourceKey<DamageType> BLEEDING = ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.fromNamespaceAndPath("jaymospowers", "bleeding"));

	/** What a stand-down is to one near. */
	private enum Kind {
		/** In a scrap you started. */
		SCRAP,
		/** In a scrap they started. */
		THEIRS,
		/** Set on you: a foe. */
		FOE,
		/** Squared up or tense with you. */
		TENSE,
		/** Running from your weapon. */
		FRIGHT
	}

	/** Player → the game time of the stand-down being looked at (a new one starts afresh). */
	private static final Map<UUID, Long> SINCE = new HashMap<>();
	/** Player → each one near → when they make up their mind. */
	private static final Map<UUID, Map<UUID, Long>> DUE = new HashMap<>();
	/** Player → those who have made up their minds this time. */
	private static final Map<UUID, Set<UUID>> DONE = new HashMap<>();
	/** One calmed → each player → when (a blow soon after is remembered as a threat). */
	private static final Map<UUID, Map<UUID, Long>> CALMED = new HashMap<>();

	private HolsterCalm() {
	}

	static void register() {
		PowersCompat.bleedsAreNoBlows();
		ServerTickEvents.END_SERVER_TICK.register(HolsterCalm::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			// (a wound from before still bleeding is no new blow)
			if (source.getEntity() instanceof ServerPlayer player && entity != player && !CombatArts.bleedTick() && !source.is(BLEEDING)) {
				struck(player, entity);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SINCE.clear();
			DUE.clear();
			DONE.clear();
			CALMED.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		if (server.getTickCount() % 1200 == 0) {
			long now = server.overworld().getGameTime();
			CALMED.values().removeIf(m -> {
				m.values().removeIf(at -> now - at > TRUST_TICKS);
				return m.isEmpty();
			});
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			long since = PowersCompat.standDownSince(player);
			if (since < 0L || !player.isAlive() || player.isSpectator()) {
				if (SINCE.remove(id) != null) {
					DUE.remove(id);
					DONE.remove(id);
				}
				continue;
			}
			Long was = SINCE.put(id, since);
			if (was == null || was != since) {
				DUE.remove(id);
				DONE.remove(id);
			}
			look(player.level(), player, since);
		}
	}

	private static void look(ServerLevel level, ServerPlayer player, long since) {
		long now = level.getGameTime();
		boolean deciding = now - since <= WAIT + EVERY;
		Map<UUID, Long> due = DUE.computeIfAbsent(player.getUUID(), k -> new HashMap<>());
		Set<UUID> done = DONE.computeIfAbsent(player.getUUID(), k -> new HashSet<>());
		for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(RANGE), Mob::isAlive)) {
			if (mob instanceof TamableAnimal pet && Pets.villagePet(pet)) {
				dog(level, player, pet, due, now);
				continue;
			}
			if (!deciding || done.contains(mob.getUUID())) {
				continue;
			}
			Kind kind = kind(player, mob);
			if (kind == null) {
				continue;
			}
			long at = due.computeIfAbsent(mob.getUUID(), k -> now + delay(level, mob));
			if (now < at) {
				continue;
			}
			done.add(mob.getUUID());
			decide(level, player, mob, kind);
		}
	}

	/** What {@code player} standing down is to {@code mob}: null for nothing (a monster, a guard, one at peace with them). */
	private static @Nullable Kind kind(ServerPlayer player, Mob mob) {
		if (!Temperaments.humanoid(mob) || mob instanceof AbstractPiglin || mob.isSleeping() || Downed.isDowned(mob) || Captives.bound(mob)) {
			// (a piglin keeps its anger, as the bees, endermen and golems do: Powers' StandDown)
			return null;
		}
		if (Downed.isGuard(mob)) {
			// (Andy's pick n4) the law keeps on
			return null;
		}
		if (Retaliation.brawlingWith(mob, player)) {
			return Retaliation.theirs(player) ? Kind.THEIRS : Kind.SCRAP;
		}
		if (Comrades.target(mob) == player) {
			return Kind.FOE;
		}
		if (mob instanceof Villager v && ArmedFright.scaredBy(v, player)) {
			return v.distanceTo(player) <= SEEN && v.hasLineOfSight(player) ? Kind.FRIGHT : null;
		}
		return !mob.isBaby() && Hails.tense(mob, player) ? Kind.TENSE : null;
	}

	/** How long (ticks) {@code mob} takes to make up their mind: the timid at once, the hotheaded last, all within {@link #WAIT}. */
	private static int delay(ServerLevel level, Mob mob) {
		Temperament t = Temperaments.of(mob);
		int by = t == null ? 40 : switch (t) {
			case TIMID -> 0;
			case KINDHEARTED -> 8;
			case CHEERFUL -> 16;
			case DEVOUT -> 24;
			case GLOOMY -> 32;
			case GREEDY -> 40;
			case DUTIFUL -> 48;
			case SUSPICIOUS -> 56;
			case BRAVE -> 64;
			case PROUD -> 72;
			case SPITEFUL -> 78;
			case HOTHEADED -> 84;
		};
		return Math.min(WAIT, FIRST + by + level.getRandom().nextInt(7));
	}

	/** The chance one in a scrap they started lets it go when you stand down, by nature (Andy's pick n2). */
	public static float calming(@Nullable Temperament t) {
		return t == null ? 0.4F : switch (t) {
			case TIMID -> 0.8F;
			case KINDHEARTED -> 0.75F;
			case CHEERFUL -> 0.6F;
			case DEVOUT -> 0.55F;
			case GLOOMY, GREEDY -> 0.45F;
			case DUTIFUL, SUSPICIOUS -> 0.35F;
			case BRAVE -> 0.3F;
			case PROUD -> 0.15F;
			case SPITEFUL, HOTHEADED -> 0.1F;
		};
	}

	private static void decide(ServerLevel level, ServerPlayer player, Mob mob, Kind kind) {
		if (!PowersCompat.mayCalm(mob, player)) {
			// (they've seen the shield you still hold used as a weapon, or you struck them after they last calmed)
			say(level, player, mob, kind == Kind.FRIGHT || kind == Kind.TENSE ? null : "no", Speech.RED);
			return;
		}
		Temperament t = Temperaments.of(mob);
		switch (kind) {
			case SCRAP, THEIRS -> {
				float chance;
				if (kind == Kind.SCRAP) {
					// (Andy's pick n1) Stand down's odds: the drop on them, or face to face, and likelier hurt
					chance = Hails.caught(player, mob) ? Hails.yieldingCaught(t) : Hails.yieldingFaced(t);
					if (mob.getHealth() < mob.getMaxHealth() * 0.5F) {
						chance += Hails.HURT_YIELD;
					}
				} else {
					chance = calming(t);
				}
				if (level.getRandom().nextFloat() < chance) {
					Retaliation.letGo(player, level, mob);
					calmed(level, player, mob, "calm");
				} else {
					say(level, player, mob, "no", Speech.RED);
				}
			}
			case FOE -> {
				// (Andy's pick n5) one roll at a Greet parley's odds with one already set on you
				if (level.getRandom().nextFloat() < Hails.parleying(t) * 0.5F) {
					Hails.parleyTaken(mob, player);
					Retaliation.letGo(player, level, mob);
					calmed(level, player, mob, "truce");
				} else {
					say(level, player, mob, "no", Speech.RED);
				}
			}
			case TENSE -> {
				if (Hails.ease(mob, player)) {
					PowersCompat.calmedBy(mob, player);
					remember(mob, player);
					say(level, player, mob, "ease", Speech.WHITE);
				}
			}
			case FRIGHT -> {
				Villager v = (Villager)mob;
				ArmedFright.calmed(v);
				v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				PowersCompat.calmedBy(mob, player);
				say(level, player, mob, "fright", Speech.WHITE);
			}
		}
	}

	/** {@code mob} let the fight go: back to their day, a line, and a blow soon after is treachery. */
	private static void calmed(ServerLevel level, ServerPlayer player, Mob mob, String line) {
		Hails.settle(mob, player);
		PowersCompat.calmedBy(mob, player);
		remember(mob, player);
		say(level, player, mob, line, Speech.WHITE);
	}

	private static void remember(Mob mob, ServerPlayer player) {
		CALMED.computeIfAbsent(mob.getUUID(), k -> new HashMap<>()).put(player.getUUID(), mob.level().getGameTime());
	}

	private static void say(ServerLevel level, ServerPlayer player, Mob mob, @Nullable String kind, int color) {
		if (kind != null) {
			Hails.sayTo(level, player, mob, "holster." + kind + "." + level.getRandom().nextInt(LINES), color);
		}
	}

	/**
	 * A villager's dog set on {@code player}: once its villager is out of the fight (let it go, or never in it), it settles
	 * {@link #DOG_WAIT} later, with a low whine.
	 */
	private static void dog(ServerLevel level, ServerPlayer player, TamableAnimal pet, Map<UUID, Long> due, long now) {
		LivingEntity target = pet.getTarget();
		boolean angry = target == player || pet instanceof NeutralMob n && n.getPersistentAngerTarget() != null
			&& player.getUUID().equals(n.getPersistentAngerTarget().getUUID());
		LivingEntity owner = pet.getOwner();
		if (!angry || owner != null && (Retaliation.brawlingWith(owner, player) || owner instanceof Mob m && Comrades.target(m) == player)) {
			due.remove(pet.getUUID());
			return;
		}
		long at = due.computeIfAbsent(pet.getUUID(), k -> now + DOG_WAIT);
		if (now < at || !PowersCompat.mayCalm(pet, player)) {
			return;
		}
		due.remove(pet.getUUID());
		pet.setTarget(null);
		if (pet instanceof NeutralMob n) {
			n.stopBeingAngry();
		}
		pet.setLastHurtByMob(null);
		pet.setAggressive(false);
		pet.getNavigation().stop();
		PowersCompat.calmedBy(pet, player);
		if (pet instanceof Wolf wolf) {
			net.minecraft.world.entity.animal.wolf.WolfSoundVariant sounds = SoundEvents.WOLF_SOUNDS.get(net.minecraft.world.entity.animal.wolf.WolfSoundVariants.SoundSet.CLASSIC);
			level.playSound(null, wolf.getX(), wolf.getY(), wolf.getZ(), (wolf.isBaby() ? sounds.babySounds() : sounds.adultSounds()).whineSound().value(),
				SoundSource.NEUTRAL, 0.6F, 0.85F);
		} else {
			pet.playAmbientSound();
		}
	}

	/** {@code player} struck {@code entity}: if they calmed them lately, it's remembered as a threat. */
	private static void struck(ServerPlayer player, LivingEntity entity) {
		Map<UUID, Long> calmed = CALMED.get(entity.getUUID());
		Long at = calmed == null ? null : calmed.remove(player.getUUID());
		if (at != null && entity.level().getGameTime() - at <= TRUST_TICKS && Recollections.rememberer(entity)) {
			Recollections.remember(entity, player, Recollections.Kind.THREATENED, Component.empty());
		}
	}
}
