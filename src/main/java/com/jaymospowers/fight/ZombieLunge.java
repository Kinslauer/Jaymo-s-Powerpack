package com.jaymospowers.fight;

import com.jaymospowers.combat.AttackTells;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.mobs.HuskBurrow;
import com.jaymospowers.power.darktide.DarktideStatus;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Andy (2026-11-26): "i really like the lunge the necrophages do, that should extend to our zombies and husks ... meaning
 * you should dodge or parry, but you cant block". The old fight's lunge on the new core ({@code zombie_lunge}, off till Andy
 * has played it): a zombie or husk a few blocks from a player stops, crouches under the violet star and leaps. Touching
 * them is a violet blow ({@link Unparryable#VIOLET}): a held guard won't stop it. Parried it drops sprawled at your feet,
 * dodged it sprawls past.
 *
 * <p>After {@code LungeAttackGoal} in The Conjunction of the Spheres by Tenebris Mors, MIT (see
 * {@code licenses/conjunction-of-the-spheres}): the range band, the leap along the line to the target with a lift, and the
 * cooldown with extra random ticks.
 */
public final class ZombieLunge extends Goal {
	/** The target must be between these distances (blocks) and no more than {@link #MAX_RISE} above. */
	static final double MIN_RANGE = 4.0, MAX_RANGE = 6.0, MAX_RISE = 1.0;
	/** Ticks crouched under the star before the leap; ticks between lunges, and up to this many more at random. */
	static final int WINDUP = 14, COOLDOWN = 80, COOLDOWN_EXTRA = 50;
	/** The leap's lift (blocks a tick), and its speed along the ground: the distance over this, between the two limits. */
	static final double LIFT = 0.42, SPEED_PER_BLOCK = 1.0 / 6.5, MIN_SPEED = 0.5, MAX_SPEED = 0.95;
	/** The wind-up is dropped when the target gets this far off (blocks). */
	static final double DROP_RANGE = 9.0;
	/** The longest a leap is watched for a touch (ticks), the first ticks it can't have landed in yet, and how far past its box it reaches. */
	static final int MAX_FLIGHT = 30, LIFT_OFF = 3;
	static final double TOUCH = 0.3;
	/** Sprawl lengths (ticks): parried, dodged. */
	static final int PARRY_SPRAWL = 30, DODGE_SPRAWL = 25;

	private static final class Flight {
		final LivingEntity target;
		final int start;
		boolean tried;

		Flight(LivingEntity target, int start) {
			this.target = target;
			this.start = start;
		}
	}

	private static final Map<Mob, Flight> FLIGHTS = new IdentityHashMap<>();
	private static final Map<Mob, Integer> SPRAWLED = new IdentityHashMap<>();
	static Boolean test;

	private final PathfinderMob mob;
	private int readyAt;
	private int windup;
	private boolean launched, done;

	public ZombieLunge(PathfinderMob mob) {
		this.mob = mob;
		this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
	}

	public static boolean on() {
		return test != null ? test : FightModules.ZOMBIE_LUNGE && FightModules.UNBLOCKABLE;
	}

	@Override
	public boolean canUse() {
		LivingEntity target = this.mob.getTarget();
		EntityType<?> type = this.mob.getType(); // (not everything made from a zombie: orcs, buds and the like fight their own way)
		if (!on() || type != EntityTypes.ZOMBIE && type != EntityTypes.HUSK && type != EntityTypes.ZOMBIE_VILLAGER || !(target instanceof Player) || !target.isAlive() || this.mob.tickCount < this.readyAt || !this.mob.onGround()
			|| this.mob.isPassenger() || this.mob.isInWater() || !Dismember.canAttack(this.mob) || !Dismember.hasLegs(this.mob)
			|| sprawled(this.mob) || HuskBurrow.hidden(this.mob) || Swing.busy(this.mob) || MonsterBlows.busy(this.mob) || Stagger.reeling(this.mob)
			|| ArmedHumanoids.disabled(this.mob)) {
			return false;
		}
		double distance = this.mob.distanceToSqr(target);
		return distance >= MIN_RANGE * MIN_RANGE && distance <= MAX_RANGE * MAX_RANGE && target.getY() - this.mob.getY() <= MAX_RISE
			&& this.mob.hasLineOfSight(target);
	}

	@Override
	public boolean canContinueToUse() {
		LivingEntity target = this.mob.getTarget();
		return !this.done && target != null && target.isAlive() && !sprawled(this.mob) && !ArmedHumanoids.disabled(this.mob) && !Stagger.reeling(this.mob)
			&& (this.launched || this.mob.distanceToSqr(target) <= DROP_RANGE * DROP_RANGE);
	}

	@Override
	public void start() {
		this.windup = WINDUP;
		this.launched = false;
		this.done = false;
		this.mob.getNavigation().stop();
		this.mob.setPose(Pose.CROUCHING);
		this.mob.setAggressive(true);
		if (this.mob.level() instanceof ServerLevel level) {
			AttackTells.yellow(level, this.mob.getEyePosition().add(0.0, 0.5, 0.0), WINDUP);
		}
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void tick() {
		LivingEntity target = this.mob.getTarget();
		if (target == null) {
			this.done = true;
			return;
		}
		if (this.launched) {
			this.done = !FLIGHTS.containsKey(this.mob) && this.mob.onGround();
			return;
		}
		this.mob.getNavigation().stop();
		this.mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
		this.mob.setAggressive(true);
		if (this.windup-- > 0) {
			return;
		}
		Vec3 along = new Vec3(target.getX() - this.mob.getX(), 0.0, target.getZ() - this.mob.getZ());
		if (along.lengthSqr() < 1.0E-4) {
			this.done = true;
			return;
		}
		double speed = Mth.clamp(along.length() * SPEED_PER_BLOCK, MIN_SPEED, MAX_SPEED);
		along = along.normalize();
		this.mob.setPose(Pose.STANDING);
		this.mob.setDeltaMovement(along.x * speed, LIFT, along.z * speed);
		this.mob.needsSync = true;
		this.mob.playAmbientSound();
		this.launched = true;
		FLIGHTS.put(this.mob, new Flight(target, this.mob.tickCount));
	}

	@Override
	public void stop() {
		if (this.mob.getPose() == Pose.CROUCHING && !sprawled(this.mob)) {
			this.mob.setPose(Pose.STANDING);
		}
		this.readyAt = this.mob.tickCount + COOLDOWN + this.mob.getRandom().nextInt(COOLDOWN_EXTRA + 1);
		this.launched = false;
		this.done = false;
	}

	// ---------------------------------------------------------------- the leap and the sprawl

	static boolean flying(Mob mob) {
		return FLIGHTS.containsKey(mob);
	}

	static boolean sprawled(Mob mob) {
		return SPRAWLED.containsKey(mob);
	}

	static void clear() {
		FLIGHTS.clear();
		SPRAWLED.clear();
	}

	static void tickAll() {
		if (!FLIGHTS.isEmpty()) {
			for (Map.Entry<Mob, Flight> entry : new ArrayList<>(FLIGHTS.entrySet())) {
				watch(entry.getKey(), entry.getValue());
			}
		}
		if (!SPRAWLED.isEmpty()) {
			for (Map.Entry<Mob, Integer> entry : new ArrayList<>(SPRAWLED.entrySet())) {
				Mob mob = entry.getKey();
				if (mob.isRemoved() || !mob.isAlive() || mob.tickCount >= entry.getValue()) {
					SPRAWLED.remove(mob);
					if (mob.getPose() == Pose.CROUCHING) {
						mob.setPose(Pose.STANDING);
					}
				}
			}
		}
	}

	private static void watch(Mob mob, Flight flight) {
		LivingEntity target = flight.target;
		if (!(mob.level() instanceof ServerLevel level) || mob.isRemoved() || !mob.isAlive() || !target.isAlive() || target.level() != mob.level()
			|| mob.tickCount - flight.start > MAX_FLIGHT) {
			FLIGHTS.remove(mob);
			return;
		}
		if (!flight.tried && mob.getBoundingBox().inflate(TOUCH).intersects(target.getBoundingBox())) {
			flight.tried = true;
			mob.swingForAttack(InteractionHand.MAIN_HAND);
			boolean tagged = mob.addTag(Unparryable.VIOLET);
			try {
				mob.doHurtTarget(level, target);
			} finally {
				if (tagged) {
					mob.removeTag(Unparryable.VIOLET);
				}
			}
			if (Guard.justParried(target)) {
				// (it drops at the guard: the parry's own shove is undone)
				FLIGHTS.remove(mob);
				mob.setDeltaMovement(0.0, Math.min(mob.getDeltaMovement().y, 0.0), 0.0);
				mob.needsSync = true;
				sprawl(level, mob, PARRY_SPRAWL);
				return;
			}
		}
		if (!flight.tried) {
			Dodge.slipped(mob, target);
		}
		if (mob.tickCount - flight.start >= LIFT_OFF && mob.onGround()) {
			FLIGHTS.remove(mob);
			if (!flight.tried) {
				sprawl(level, mob, DODGE_SPRAWL);
			}
		}
	}

	private static void sprawl(ServerLevel level, Mob mob, int ticks) {
		SPRAWLED.put(mob, mob.tickCount + ticks);
		DarktideStatus.stun(mob, ticks);
		mob.setPose(Pose.CROUCHING);
		mob.getNavigation().stop();
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_BIG_FALL, mob.getSoundSource(), 0.7F, 0.8F);
		BlockState ground = mob.getBlockStateOn();
		if (!ground.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), mob.getX(), mob.getY() + 0.1, mob.getZ(), 10, 0.3, 0.05, 0.3, 0.1);
		}
	}
}
