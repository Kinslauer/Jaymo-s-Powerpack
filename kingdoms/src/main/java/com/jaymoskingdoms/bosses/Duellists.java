package com.jaymoskingdoms.bosses;

import com.jaymoskingdoms.Bloodshed;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Drummers;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Temperaments;
import com.jaymoskingdoms.fight.combat.Dread;
import com.jaymoskingdoms.fight.tactics.Blows;
import com.jaymoskingdoms.fight.tactics.BreakOff;
import com.jaymoskingdoms.fight.tactics.ClosingLunge;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.fight.tactics.FightRules;
import com.jaymoskingdoms.fight.tactics.FightSkill;
import com.jaymoskingdoms.fight.tactics.FightStances;
import com.jaymoskingdoms.fight.tactics.FighterPosture;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.fight.tactics.MobShields;
import com.jaymoskingdoms.fight.tactics.NpcDodge;
import com.jaymoskingdoms.forms.FriendlyBouts;
import com.jaymoskingdoms.player.gear.WeaponForms;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Duellists (docs/BossRise-Plan.md, patch 1). Andy, on the pick list's "guards with real movesets": "PLEASE, this is
 * the MOST IMPORTANT part of the modpack, we NEED good combat". What goes on round the blow, for every armed person, illager and
 * skeleton that fights hand to hand ({@link ClosingLunge#fighter}; friend and foe alike), whether its blows are the game's own or
 * Powers' strokes. The idea of mobs that fight like duellists is Epic Fight's and its add-ons' (ideas only: our own code). Each
 * has its own switch ({@link FightRules}).
 * <ul>
 * <li><b>Circling.</b> After a blow of its own a fighter doesn't stand and trade: it goes round to a side for a moment
 * ({@link #CIRCLE_PUSH}). Anyone behind a shield keeps walking in.</li>
 * <li><b>Stepping back.</b> Or it steps right out of reach first ({@link #stepsBack}; {@link Blows#space} walks it there): the
 * careful ({@link #careful}) most often, the reckless and the shield-bearer never, and a leader with a band still about him fights
 * carefully too. Nobody steps off a ledge, into water or into fire for it.</li>
 * <li><b>Closing blows.</b> From out of reach a fighter may leap in to strike: a class of its own ({@link ClosingLunge}).</li>
 * <li><b>Punishing.</b> Eat or drink within a fighter's reach, or turn your back on it there, and it drops its guard and strikes at
 * once ({@link #punish}); from further off it lunges.</li>
 * <li><b>Flinching.</b> A hard enough blow ({@link #FLINCH_SHARE} of its health, more for a veteran; any two-handed weapon's blow)
 * puts off a fighter's next ({@link Blows#putOff}), and spoils a lunge it is drawn back for. Bosses never flinch.</li>
 * <li><b>Losing heart.</b> When a raid captain falls to a player, the nerve of those with him is tried by temperament
 * ({@link #nerve}): the timid break and run, the brave never do. (A band that loses too many runs by {@link Bloodshed}, and a
 * camp whose chief falls breaks up by itself.)</li>
 * <li><b>Coming round</b> (Hellish Quart picks, 2026-12-12). A skilled duellist ({@link #skilled}) doesn't walk straight
 * at its foe: from {@link #SPIRAL_GAP} blocks in to striking range it comes round, one way and then the other
 * ({@link #SPIRAL_SIDE}).</li>
 * </ul>
 * One waiting its turn in a crowd does none of it: it holds its spot. Zombies and their kin have no footwork: they only ever walk at you.
 */
public final class Duellists {
	/** Footwork only while its melee was on its foe this lately (ticks), and only round a blow this fresh. */
	private static final int ENGAGED_TICKS = 2;
	/** Circling: the sideways push each tick, how long a circle lasts (ticks, at least and at most), within this gap. */
	static final double CIRCLE_PUSH = 0.045;
	static final int CIRCLE_MIN = 10, CIRCLE_MAX = 24;
	static final double CIRCLE_GAP = 4.0;
	/**
	 * (Hellish Quart picks) A skilled duellist ({@link #skilled}) comes in round its foe, not straight at it: the sideways
	 * distance per block forward, from how far it starts and how near it stops (blocks), and how long it keeps one way round (ticks).
	 */
	static final double SPIRAL_SIDE = 0.5, SPIRAL_GAP = 6.0, SPIRAL_IN = 1.8;
	static final int SPIRAL_TURN_MIN = 40, SPIRAL_TURN_SPREAD = 40;
	/** One walking somewhere further than this from its foe (blocks) has a place to be, and isn't drawn off round them. */
	private static final double HEADED = 2.5;
	/** The step back is taken within this gap: how often the careful take it after a blow, and everyone else. */
	static final double BACK_GAP = 3.5;
	static final float BACK_CAREFUL = 0.7F, BACK_PLAIN = 0.2F;
	/** Punishing: the wait between two (ticks), how far behind you it must be (the dot of your look and the way to it), how far past its reach. */
	static final int PUNISH_COOLDOWN = 50;
	static final double BACK_TURNED = -0.4, PUNISH_SPARE = 1.0;
	/** Flinch: the share of its health one blow must take, for a plain fighter and a veteran. */
	static final float FLINCH_SHARE = 0.2F, FLINCH_VETERAN_SHARE = 0.35F;
	/** One of Powers' strokes under way is broken off by it, this long (ticks). */
	private static final int STROKE_STUN = 2;
	/** A leader counts as having a band with this many of his side fighting within this range. */
	static final int BAND_SIZE = 2;
	static final double BAND_RANGE = 10.0;
	/** The nerve test when a raid captain falls: how far it reaches. */
	static final double NERVE_RANGE = 16.0;

	private static final class Duel {
		long seen, blow = Long.MIN_VALUE / 2, circleUntil, nextTurnAbout;
		double side = 1.0;
	}

	private static final Map<Mob, Duel> DUELS = new WeakHashMap<>();
	/** When a fighter may next punish an opening. */
	private static final Map<Mob, Long> PUNISHED = new WeakHashMap<>();

	private Duellists() {
	}

	public static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register(Duellists::afterDamage);
		ServerLivingEntityEvents.AFTER_DEATH.register(Duellists::afterDeath);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DUELS.clear();
			PUNISHED.clear();
		});
	}

	/** {@code mob}'s melee is on its foe this tick, with its guard down and its turn come (the game's melee goal, and a villager whose own mind is in charge). */
	public static void engaged(Mob mob) {
		if (ClosingLunge.fighter(mob) && !Comrades.busy(mob) && !FriendlyBouts.in(mob.getUUID())) {
			DUELS.computeIfAbsent(mob, m -> new Duel()).seen = mob.level().getGameTime();
		}
	}

	/** ({@code NpcStaminaMixin}, after each step of its mind) Its footwork. */
	public static void aiStep(Mob mob) {
		Duel duel = DUELS.isEmpty() ? null : DUELS.get(mob);
		if (duel == null || !(mob.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		LivingEntity target = Comrades.target(mob);
		if (now - duel.seen > ENGAGED_TICKS || target == null || !target.isAlive() || target.level() != level) {
			return;
		}
		boolean shield = MobShields.guarding(mob) || mob.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS);
		long blow = Blows.lastBlow(mob);
		if (blow > duel.blow) {
			// its own blow is done: round to a side
			duel.blow = blow;
			if (now - blow <= ENGAGED_TICKS && !shield && FightRules.on(mob, FightRules.CIRCLING)) {
				duel.side = mob.getRandom().nextBoolean() ? 1.0 : -1.0;
				duel.circleUntil = now + CIRCLE_MIN + mob.getRandom().nextInt(CIRCLE_MAX - CIRCLE_MIN + 1);
			}
		}
		if (shield || mob.isNoAi() || mob.isPassenger() || !mob.onGround() || mob.isInWater() || Downed.isDowned(mob) || ClosingLunge.waiting(mob)
			|| PowersCompat.striking(mob) || Blows.backing(mob) || FightStances.breathing(mob) || FightStances.edging(mob) || NpcDodge.rolling(mob)
			|| FighterPosture.reeling(mob) || BossTurns.busy(mob)) {
			return;
		}
		double gap = MobCombat.gap(mob, target);
		if (now < duel.circleUntil) {
			// between blows, facing the foe
			if (gap <= CIRCLE_GAP) {
				round(level, mob, target, duel, false);
			}
			return;
		}
		// (Hellish Quart picks, Andy, 2026-12-12: "Every skilled duellist circles") on the way in, round the foe, now one way and
		// now the other, as Marta does; inside striking range it comes at you as before
		BlockPos to = mob.getNavigation().getTargetPos();
		if (gap > SPIRAL_IN && gap <= SPIRAL_GAP && skilled(mob) && to != null && to.closerToCenterThan(target.position(), HEADED)
			&& mob.getSensing().hasLineOfSight(target) && FightRules.on(mob, FightRules.COMING_ROUND)) {
			if (now >= duel.nextTurnAbout) {
				duel.side = mob.getRandom().nextBoolean() ? 1.0 : -1.0;
				duel.nextTurnAbout = now + SPIRAL_TURN_MIN + mob.getRandom().nextInt(SPIRAL_TURN_SPREAD + 1);
			}
			round(level, mob, target, duel, true);
		}
	}

	/** Circle after a blow, or steer the approach round the foe while closing in. */
	private static void round(ServerLevel level, Mob mob, LivingEntity target, Duel duel, boolean closing) {
		Vec3 to = flat(target.position().subtract(mob.position()));
		if (to == null) {
			return;
		}
		Vec3 across = new Vec3(-to.z, 0.0, to.x).scale(duel.side);
		Vec3 way = closing ? to.add(across.scale(SPIRAL_SIDE)).normalize() : across;
		if (!footing(level, mob, way, 1.0)) {
			across = across.scale(-1.0);
			way = closing ? to.add(across.scale(SPIRAL_SIDE)).normalize() : across;
			if (!footing(level, mob, way, 1.0)) {
				return;
			}
			duel.side = -duel.side;
		}
		if (closing) {
			// Navigation aims back at the next path node every tick. Turn the forward step itself
			// while leaving the path, walking speed and any knockback alone.
			if (mob.zza <= 0.0F || mob.xxa != 0.0F || mob.hurtTime > 0) {
				return;
			}
			mob.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
		} else {
			mob.setDeltaMovement(mob.getDeltaMovement().add(way.scale(CIRCLE_PUSH)));
		}
		mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
	}

	/** Whether {@code mob}, its blow at {@code foe} just done, steps right out of reach (asked once a blow, by {@link Blows#space}). */
	public static boolean stepsBack(ServerLevel level, Mob mob, LivingEntity foe) {
		return FightRules.on(mob, FightRules.STEPPING_BACK) && ClosingLunge.fighter(mob) && !reckless(mob) && !mob.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS)
			&& !MobShields.guarding(mob) && MobCombat.gap(mob, foe) <= BACK_GAP && !FightStances.breathing(mob) && !FriendlyBouts.in(mob.getUUID()) && !BossTurns.busy(mob)
			&& mob.getRandom().nextFloat() < (careful(mob) || leaderWithBand(level, mob) ? BACK_CAREFUL : BACK_PLAIN);
	}

	/** {@code target} eating, drinking or with their back turned, within {@code mob}'s reach or a step of it: its guard comes down and its blow comes at once. */
	public static void punish(Mob mob, LivingEntity target) {
		// (not while they are still proof against another blow from the last: it would be spent for nothing)
		if (!(target instanceof Player player) || player.damageCooldownTime > 10 || !FightRules.on(mob, FightRules.PUNISHING) || MobCombat.gap(mob, player) > Blows.hitReach(mob) + PUNISH_SPARE) {
			return;
		}
		long now = mob.level().getGameTime();
		if (now >= PUNISHED.getOrDefault(mob, Long.MIN_VALUE) && ClosingLunge.fighter(mob) && !ClosingLunge.waiting(mob) && !FightStances.breathing(mob)
			&& !FriendlyBouts.in(mob.getUUID()) && opening(mob, player) && MobShields.hurry(mob)) {
			PUNISHED.put(mob, now + PUNISH_COOLDOWN);
		}
	}

	/** A player who has left themselves open to {@code mob}: eating or drinking, or with their back to it. */
	public static boolean opening(Mob mob, Player player) {
		if (player.isCreative() || player.isSpectator() || !mob.getSensing().hasLineOfSight(player)) {
			return false;
		}
		if (player.isUsingItem() && player.getUseItem().has(DataComponents.CONSUMABLE)) {
			return true;
		}
		Vec3 to = flat(mob.position().subtract(player.position()));
		Vec3 look = flat(player.getLookAngle());
		return to != null && look != null && look.dot(to) < BACK_TURNED;
	}

	/** (Hellish Quart picks) A skilled duellist, who circles on the way in: a person, veteran or better, and not reckless. */
	public static boolean skilled(Mob mob) {
		return FightStances.person(mob) && FightSkill.atLeast(mob, FightSkill.VETERAN) && !reckless(mob);
	}

	/** Fighters who step back out of reach: the timid, the suspicious and the gloomy, and anyone who knows a weapon's whole form. */
	public static boolean careful(Mob mob) {
		return Temperaments.is(mob, Temperaments.Temperament.TIMID) || Temperaments.is(mob, Temperaments.Temperament.SUSPICIOUS)
			|| Temperaments.is(mob, Temperaments.Temperament.GLOOMY) || WeaponForms.experienced(mob) && !reckless(mob);
	}

	/** Fighters who never give ground: the hotheaded, the brave and the spiteful. */
	public static boolean reckless(Mob mob) {
		return Temperaments.is(mob, Temperaments.Temperament.HOTHEADED) || Temperaments.is(mob, Temperaments.Temperament.BRAVE)
			|| Temperaments.is(mob, Temperaments.Temperament.SPITEFUL);
	}

	/** A chief, a ruler or a raid captain. */
	public static boolean leader(Mob mob) {
		return mob instanceof Folk folk && folk.leader() || mob instanceof Raider raider && raider.isCaptain();
	}

	/** A leader with at least {@link #BAND_SIZE} of his own side still fighting near him. */
	public static boolean leaderWithBand(ServerLevel level, Mob mob) {
		if (!leader(mob)) {
			return false;
		}
		String side = Comrades.side(mob);
		return level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(BAND_RANGE),
			other -> other != mob && other.isAlive() && other.getTarget() != null && side.equals(Comrades.side(other))).size() >= BAND_SIZE;
	}

	/** Ground to stand on {@code reach} blocks along {@code way}: nothing in the way at the feet, something under them, no water, no fire by it. */
	public static boolean footing(ServerLevel level, Mob mob, Vec3 way, double reach) {
		BlockPos at = BlockPos.containing(mob.getX() + way.x * reach, mob.getY() + 0.2, mob.getZ() + way.z * reach);
		return level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getFluidState(at).isEmpty()
			&& !level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty() && !BreakOff.harmful(level, at);
	}

	/** {@code v} flattened and of length one, or null when it has no length on the ground. */
	public static @Nullable Vec3 flat(Vec3 v) {
		Vec3 ground = new Vec3(v.x, 0.0, v.z);
		return ground.lengthSqr() < 1.0E-4 ? null : ground.normalize();
	}

	/** Whether a fighter drawn back who has lost {@code harm} health since is put off its blow. Bosses never are. */
	public static boolean flinches(Mob mob, float harm) {
		return harm > 0.0F && !BossBars.boss(mob) && harm >= mob.getMaxHealth() * (WeaponForms.experienced(mob) ? FLINCH_VETERAN_SHARE : FLINCH_SHARE);
	}

	/** The flinch: a hard blow from a player's own hand puts off a fighter's next. */
	private static void afterDamage(LivingEntity entity, DamageSource source, float base, float taken, boolean blocked) {
		if (blocked || taken <= 0.0F || !(entity instanceof Mob mob) || !(mob.level() instanceof ServerLevel level) || !mob.isAlive()
			|| !(source.getEntity() instanceof Player player) || source.getDirectEntity() != player || !FightRules.on(mob, FightRules.FLINCHING)) {
			return;
		}
		// (a lunge is spoiled by ClosingLunge itself)
		if (BossBars.boss(mob) || ClosingLunge.busy(mob) || !ClosingLunge.fighter(mob) || Comrades.target(mob) == null
			|| !flinches(mob, taken) && !Blows.twoHanded(player.getMainHandItem()) || !Blows.putOff(mob)) {
			return;
		}
		if (PowersCompat.striking(mob)) {
			PowersCompat.stun(mob, STROKE_STUN);
		}
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, mob.getSoundSource(), 0.8F, 0.7F);
		level.sendParticles(ParticleTypes.CRIT, mob.getX(), mob.getY(0.7), mob.getZ(), 6, 0.2, 0.2, 0.2, 0.1);
	}

	/** A raid captain killed by a player: those of his side near enough to see it are tried ({@link #nerve}). */
	private static void afterDeath(LivingEntity entity, DamageSource source) {
		// (by the flag alone: his banner, the other half of a captain, has dropped by now)
		if (!(entity instanceof Raider fallen) || !fallen.isPatrolLeader() || !(fallen.level() instanceof ServerLevel level)
			|| !(source.getEntity() instanceof ServerPlayer killer) || !FightRules.on(fallen, FightRules.LOSING_HEART)) {
			return;
		}
		String side = Comrades.side(fallen);
		for (PathfinderMob other : level.getEntitiesOfClass(PathfinderMob.class, fallen.getBoundingBox().inflate(NERVE_RANGE),
			m -> m != fallen && m.isAlive() && !leader(m) && side.equals(Comrades.side(m)))) {
			if (!Bloodshed.routed(other) && !Dread.frightened(other) && !Downed.isDowned(other) && !Drummers.heartened(other)
				&& other.getRandom().nextFloat() < nerve(other)) {
				Bloodshed.rout(level, other, killer);
			}
		}
	}

	/** The chance a fighter breaks and runs when its leader falls, by temperament. */
	static float nerve(Mob mob) {
		Temperaments.Temperament t = Temperaments.of(mob);
		if (t == null) {
			return 0.0F;
		}
		return switch (t) {
			case TIMID -> 1.0F;
			case GLOOMY, SUSPICIOUS -> 0.6F;
			case GREEDY -> 0.4F;
			case BRAVE, HOTHEADED, PROUD, DUTIFUL, SPITEFUL -> 0.0F;
			default -> 0.15F;
		};
	}
}
