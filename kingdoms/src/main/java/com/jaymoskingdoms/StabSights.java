package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * An assassin's work as it's seen, never as words in chat (Andy, 2026-12-17: "assassins or any other happening that shows
 * in text like this should only ever be visible in game. so a real stabbing and hysteria if seen"). The one stabbed
 * doubles over, staggers and cries out; everyone who saw it screams and runs, and the first of them cries the town
 * awake ({@link Frights#cry}: the word passed on, the bell, the guards). A poisoned one is seen to be poisoned (green
 * breath, coughing, stumbling), someone near shouts what will draw it, and a guard or a townsman may run a draught to
 * them. A player who can't see any of it only hears it: the screams, the bell.
 */
final class StabSights {
	/** How far a stabbing is seen (in sight only), and how many of those who saw it scream it in words. */
	static final double SEEN = 24.0;
	static final int SCREAMERS = 2;
	/** The stagger: knocked back this hard, and slowed this long (ticks) and this much. */
	static final double STAGGER = 0.55;
	static final int STAGGER_TICKS = 60, STAGGER_SLOW = 2;
	/** Lines of each kind (lang keys .0 to .n-1). */
	static final int CRY_LINES = 3, SCREAM_LINES = 4, PARRY_SCREAM_LINES = 3, HISS_LINES = 3, GASP_LINES = 4,
		SHOUT_LINES = 3, BRING_LINES = 3;
	/** How often (ticks) the poisoned gasp a word, and how often someone near shouts the cure. */
	static final long GASP_EVERY = 160L, SHOUT_EVERY = 400L;
	/** Who shouts the cure: a grown townsman within this, who can see the poisoned. */
	static final double SHOUT_NEAR = 16.0;
	/** Who runs the draught: a guard or townsman within this; it's given once they're this close, or after this long. */
	static final double FETCH_NEAR = 24.0, FETCH_GIVE = 2.5;
	static final long FETCH_TICKS = 300L;
	/** The poisoned's breath: a thin green miasma ({@link Fx}). */
	static final int SICK = 0x7BAF3A;

	private StabSights() {
	}

	/**
	 * {@code victim} is stabbed by {@code a}, in front of whoever's by: {@code cry} is the victim's own cry (a lang key's
	 * stem; null for a player, who cries out in their own voice), and {@code ruler} whether it was a ruler (what they
	 * scream).
	 */
	static void stabbed(ServerLevel level, LivingEntity victim, PathfinderMob a, @Nullable String cry, boolean ruler) {
		RandomSource random = level.getRandom();
		stagger(victim, a);
		if (cry != null) {
			Speech.say(level, victim, Component.translatable(cry + random.nextInt(CRY_LINES)), Speech.RED, Assassins.WITNESS_RANGE);
		}
		level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(), 6, 0.2, 0.2, 0.2, 0.1);
		seen(level, victim, a, ruler ? "assassin.jaymoskingdoms.seen.ruler." : "assassin.jaymoskingdoms.seen.", SCREAM_LINES);
	}

	/** {@code ruler} turned the blade aside: the clang's sparks, and those who saw it scream for the guards. */
	static void parried(ServerLevel level, LivingEntity ruler, PathfinderMob a) {
		Vec3 at = ruler.position().add(a.position()).scale(0.5).add(0.0, ruler.getBbHeight() * 0.6, 0.0);
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 12, 0.15, 0.15, 0.15, 0.3);
		seen(level, ruler, a, "assassin.jaymoskingdoms.seen.parried.", PARRY_SCREAM_LINES);
	}

	/** {@code a} says a word to his mark as he strikes ({@code player}, who feels the blade go in, and hears it). */
	static void hiss(ServerLevel level, PathfinderMob a, ServerPlayer player) {
		Speech.say(level, a, Component.translatable("assassin.jaymoskingdoms.hiss." + level.getRandom().nextInt(HISS_LINES)), Speech.RED, 12.0);
		player.connection.send(new ClientboundSoundPacket(Holder.direct(SoundEvents.WARDEN_HEARTBEAT), SoundSource.PLAYERS, player.getX(), player.getEyeY(),
			player.getZ(), 1.0F, 0.7F, player.getRandom().nextLong()));
	}

	/** Knocked back off the blade and bent over it a moment. */
	private static void stagger(LivingEntity victim, PathfinderMob a) {
		Vec3 off = victim.position().subtract(a.position()).multiply(1.0, 0.0, 1.0);
		if (off.lengthSqr() > 1.0E-4) {
			off = off.normalize().scale(STAGGER);
			victim.push(off.x, 0.1, off.z);
			victim.needsSync = true;
		}
		victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, STAGGER_TICKS, STAGGER_SLOW, false, false));
	}

	/**
	 * Everyone of the town who saw {@code victim} struck (in sight, within {@link #SEEN}): the nearest few scream it
	 * ({@code key} lines), the first cries the town awake, and the rest who aren't guards or the brave run from it.
	 */
	private static void seen(ServerLevel level, LivingEntity victim, PathfinderMob a, String key, int lines) {
		List<Villager> saw = new ArrayList<>(level.getEntitiesOfClass(Villager.class, victim.getBoundingBox().inflate(SEEN),
			v -> v != victim && v != a && v.isAlive() && !v.isSleeping() && !Downed.isDowned(v)
				&& v.distanceToSqr(victim) <= SEEN * SEEN && (v.hasLineOfSight(victim) || v.hasLineOfSight(a))));
		saw.sort(Comparator.comparingDouble(v -> v.distanceToSqr(victim)));
		RandomSource random = level.getRandom();
		// (the one struck cries it first, if they're one of the town; else the nearest who saw it)
		LivingEntity crier = victim instanceof Villager ? victim : saw.stream().filter(v -> !v.isBaby()).findFirst().orElse(null);
		if (crier != null) {
			Frights.cry(level, crier, a);
		}
		int screamed = 0;
		for (Villager v : saw) {
			if (v != crier && !v.isBaby() && screamed < SCREAMERS) {
				Speech.say(level, v, Component.translatable(key + random.nextInt(lines)), Speech.RED, Frights.SHOUT * 2.0);
				level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 1.0F, 1.5F);
				screamed++;
			}
			if (!Downed.isGuard(v) && !Temperaments.fearless(v) && !Frights.standsFirm(level.getServer(), v)) {
				Frights.scare(level, v, victim.position());
			}
		}
	}

	// ---- the poison, shown ---------------------------------------------------------------------------------------------

	/**
	 * Each second of {@code p}'s poison in {@code ruler}: green breath and the sick sweat, a cough, a stumble, now and then
	 * a gasped word; and someone near shouts what will draw it.
	 */
	static void poisoned(ServerLevel level, PathfinderMob ruler, Assassins.Plot p, long now) {
		RandomSource random = level.getRandom();
		Vec3 mouth = ruler.getEyePosition().add(ruler.getLookAngle().scale(0.3));
		level.sendParticles(Fx.miasma(SICK, 0.5F), mouth.x, mouth.y - 0.1, mouth.z, 5, 0.1, 0.05, 0.1, 0.0);
		level.sendParticles(ParticleTypes.ITEM_SLIME, ruler.getX(), ruler.getY() + 1.4, ruler.getZ(), 3, 0.3, 0.4, 0.3, 0.0);
		ruler.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 0, false, false));
		if (random.nextInt(3) == 0) {
			// a cough
			level.playSound(null, ruler.blockPosition(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 0.7F, 0.55F + random.nextFloat() * 0.1F);
		}
		if (random.nextInt(4) == 0 && ruler.onGround() && ruler.getNavigation().isDone()) {
			// a stumble
			ruler.push((random.nextDouble() - 0.5) * 0.3, 0.0, (random.nextDouble() - 0.5) * 0.3);
			ruler.needsSync = true;
		}
		if (now >= p.gaspAt) {
			p.gaspAt = now + GASP_EVERY + random.nextInt(60);
			Speech.say(level, ruler, Component.translatable("assassin.jaymoskingdoms.poison.gasp." + random.nextInt(GASP_LINES)), Speech.RED, 16.0);
		}
		if (now >= p.shoutAt) {
			p.shoutAt = now + SHOUT_EVERY;
			Villager by = nearest(level, ruler, SHOUT_NEAR, v -> !v.isBaby() && v.hasLineOfSight(ruler));
			if (by != null) {
				Speech.say(level, by, Component.translatable("assassin.jaymoskingdoms.cure.shout." + random.nextInt(SHOUT_LINES)), Speech.GOLD, Frights.SHOUT * 2.0);
			}
		}
	}

	/**
	 * The draught's coming: a guard or a townsman near {@code ruler} runs it over (true while they're on their way), or,
	 * with nobody near, the physician's already there (false: purge now).
	 */
	static boolean fetching(ServerLevel level, PathfinderMob ruler, Assassins.Plot p, long now) {
		Mob fetcher = p.fetcher != null && level.getEntity(p.fetcher) instanceof Mob m && m.isAlive() && !Downed.isDowned(m) ? m : null;
		if (fetcher == null && p.fetcher == null) {
			Villager v = nearest(level, ruler, FETCH_NEAR, x -> !x.isBaby());
			if (v == null) {
				return false;
			}
			fetcher = v;
			p.fetcher = v.getUUID();
			p.fetchUntil = now + FETCH_TICKS;
		}
		if (fetcher == null) {
			// (the one running it fell on the way: the physician's, then)
			return false;
		}
		if (fetcher.distanceTo(ruler) > FETCH_GIVE && now < p.fetchUntil) {
			if (fetcher.tickCount % 10 == 0 || fetcher.getNavigation().isDone()) {
				fetcher.getNavigation().moveTo(ruler, 1.0);
			}
			return true;
		}
		fetcher.getNavigation().stop();
		fetcher.getLookControl().setLookAt(ruler, 30.0F, 30.0F);
		Speech.say(level, fetcher, Component.translatable("assassin.jaymoskingdoms.purged.brings." + level.getRandom().nextInt(BRING_LINES)), Speech.GOLD, 16.0);
		return false;
	}

	/** The draught drunk: the sound of it, and the sickness leaves their breath. */
	static void purged(ServerLevel level, LivingEntity ruler) {
		level.playSound(null, ruler.blockPosition(), SoundEvents.GENERIC_DRINK.value(), SoundSource.NEUTRAL, 1.0F, 1.0F);
		level.sendParticles(ParticleTypes.HAPPY_VILLAGER, ruler.getX(), ruler.getY() + 1.6, ruler.getZ(), 8, 0.4, 0.4, 0.4, 0.0);
	}

	private static @Nullable Villager nearest(ServerLevel level, LivingEntity at, double range, java.util.function.Predicate<Villager> test) {
		Villager best = null;
		double bestD = range * range;
		for (Villager v : level.getEntitiesOfClass(Villager.class, at.getBoundingBox().inflate(range),
			v -> v != at && v.isAlive() && !v.isSleeping() && !Downed.isDowned(v) && !Assassins.is(v) && FireAlarm.townsfolk(v) && test.test(v))) {
			double d = v.distanceToSqr(at);
			if (d < bestD) {
				bestD = d;
				best = v;
			}
		}
		return best;
	}

	// ---- a rogue's eye ------------------------------------------------------------------------------------------------

	/**
	 * {@code player}, a rogue, has seen what the stranger is: only they see the glint of the blade at his wrist and hear
	 * the hush, and he says a quiet word to them that isn't small talk.
	 */
	static void known(ServerLevel level, ServerPlayer player, PathfinderMob stranger) {
		Vec3 wrist = stranger.position().add(0.0, stranger.getBbHeight() * 0.45, 0.0).add(stranger.getLookAngle().yRot((float)Math.PI / 2.0F).scale(0.35));
		level.sendParticles(player, ParticleTypes.ENCHANTED_HIT, true, false, wrist.x, wrist.y, wrist.z, 4, 0.05, 0.05, 0.05, 0.0);
		player.connection.send(new ClientboundSoundPacket(SoundEvents.AMBIENT_CAVE, SoundSource.HOSTILE, stranger.getX(), stranger.getY(), stranger.getZ(),
			0.5F, 1.4F, player.getRandom().nextLong()));
		Speech.say(level, stranger, Component.translatable("assassin.jaymoskingdoms.stranger.known.says." + level.getRandom().nextInt(3)), Speech.RED, 4.0);
	}
}
