package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.wild.FedPredators;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * An eagle after something ({@link EagleMind}): it beats up to a height with a clear line down, folds and stoops, faster and
 * faster, and hits as hard as it's going. What it can lift it takes hold of instead, and climbs with it {@link #LIFT_UP} blocks
 * and lets go; or, with chicks at home, carries it to the nest. What dies lies where it fell (Jaymo's Kitchen makes it a
 * body), and the eagle comes down to it to eat. Anyone it has driven off or can't get at, it lets be.
 */
final class EagleHunt extends Goal implements EagleMind.Ours {
	/** Where it stoops from: this far over its quarry and this far off to the side (blocks), and the tries at a clear spot. */
	static final double HIGH = 9.0, HIGH_MORE = 6.0, SIDE = 5.0, SIDE_MORE = 5.0;
	static final int TRIES = 6;
	/** The stoop's gain each tick, the longest it lasts (ticks), and how near it strikes (blocks). */
	static final double GAIN = 0.06, REACH = 0.7;
	static final int STOOP_TICKS = 60;
	/** Primal's blow: its strike and this for each block a tick, squared; its strike counts for no more than the last. */
	static final double PER_SPEED = 6.0, STRIKE_MOST = 3.0;
	/** How high it carries what it lifts, how far on (blocks; Primal's), how fast it climbs with it, and the longest it takes to its nest (ticks). */
	static final double LIFT_UP = 20.0, LIFT_ON = 10.0, LIFT_PACE = 0.32;
	static final int CARRY_TICKS = 400;
	/** How often it comes round again at one it hasn't got, how long at most in all (ticks), and what health makes it break off. */
	static final int PASSES = 8, LONGEST = 20 * 90;
	static final float BROKEN = 0.3F;
	/** Eating (ticks), and how long it tries to get down to it. */
	static final int MEAL_TICKS = 120, TO_MEAL = 200;
	/** What a meal does for a chick (seconds older) and for the eater (health). */
	static final int GROWN_BY = 120;
	static final float HEALED = 6.0F;

	private enum Phase {
		CLIMB, STOOP, PULL_UP, CARRY, WATCH, MEAL
	}

	private final EagleMind mind;
	private final Mob mob;
	private Phase phase = Phase.CLIMB;
	private @Nullable LivingEntity quarry;
	private @Nullable Vec3 spot;
	private Vec3 meal = Vec3.ZERO;
	private @Nullable BlockPos home;
	private int inPhase, ticks, passes;
	private double speed;
	/** It has had its quarry up and dropped it: the next pass strikes (a chicken takes no harm from the fall). */
	private boolean lifted;

	EagleHunt(EagleMind mind) {
		this.mind = mind;
		this.mob = mind.mob;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP));
	}

	@Override
	public boolean canUse() {
		LivingEntity target = this.mob.getTarget();
		return target != null && target.isAlive() && !this.mob.isBaby() && !this.mind.dazed() && !this.mob.isPassenger();
	}

	@Override
	public boolean canContinueToUse() {
		if (this.quarry == null || this.mind.dazed() || this.ticks > LONGEST) {
			return false;
		}
		return switch (this.phase) {
			case CARRY -> this.mob.isVehicle() || this.dead();
			case WATCH, MEAL -> true;
			default -> (this.dead() || this.quarry.isAlive() && this.mob.getTarget() == this.quarry && this.passes < PASSES
				&& this.mob.getHealth() > this.mob.getMaxHealth() * BROKEN);
		};
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void start() {
		this.quarry = this.mob.getTarget();
		this.ticks = 0;
		this.passes = 0;
		this.lifted = false;
		this.spot = null;
		this.home = null;
		this.to(Phase.CLIMB);
		this.mob.setAggressive(true);
		this.mob.getNavigation().stop();
		this.mind.takeOff();
	}

	@Override
	public void stop() {
		this.mob.setAggressive(false);
		if (this.mob.isVehicle()) {
			this.mind.letGo();
		}
		if (this.mind.aloft()) {
			this.mind.body.way(EagleBody.Way.FLAPPING);
		}
		if (this.mob.getTarget() == this.quarry && !FedPredators.fed(this.mob)) {
			this.mind.giveUp();
		}
		this.mob.getNavigation().stop();
		this.quarry = null;
	}

	private void to(Phase next) {
		this.phase = next;
		this.inPhase = 0;
		if (this.mind.aloft()) {
			this.mind.body.way(next == Phase.STOOP ? EagleBody.Way.STOOPING : EagleBody.Way.FLAPPING);
		}
	}

	private boolean dead() {
		return this.quarry != null && this.quarry.isDeadOrDying();
	}

	@Override
	public void tick() {
		if (!(this.mob.level() instanceof ServerLevel level) || this.quarry == null) {
			return;
		}
		this.ticks++;
		this.inPhase++;
		if (this.dead() && this.phase != Phase.MEAL) {
			if (!this.quarry.getType().builtInRegistryHolder().is(EagleMind.PREY)) {
				// (it doesn't eat what it fought off)
				this.mob.setTarget(null);
				this.quarry = null;
				return;
			}
			this.fallen();
		}
		switch (this.phase) {
			case CLIMB -> this.climb();
			case STOOP -> this.stoop(level);
			case PULL_UP -> this.pullUp();
			case CARRY -> this.carry(level);
			case WATCH -> this.watch();
			case MEAL -> this.meal(level);
		}
	}

	/** Up to where there's a clear line down onto it. */
	private void climb() {
		Vec3 mark = this.quarry.getBoundingBox().getCenter();
		if (this.spot == null || this.inPhase % 60 == 0) {
			this.spot = this.pick(mark);
			if (this.spot == null) {
				this.passes++;
				if (this.passes >= PASSES) {
					return;
				}
				// (no way down onto it from here: it hangs over the trees and looks again)
				this.spot = this.mind.round(new Vec3(mark.x, Math.max(mark.y, this.mob.getY() - 8.0), mark.z), SIDE + SIDE_MORE, HIGH);
				this.inPhase = 41;
			}
		}
		this.mind.fly(this.spot, this.spot.y > this.mob.getY() + 3.0 ? EagleMind.CLIMB_PACE : EagleMind.ATTACK_PACE);
		if (this.mob.getY() > mark.y + HIGH * 0.6 && this.mob.position().distanceToSqr(this.spot) < 9.0 && this.mind.clear(this.mob.getBoundingBox().getCenter(), mark)) {
			this.speed = EagleMind.ATTACK_PACE;
			this.mob.getNavigation().stop();
			this.to(Phase.STOOP);
			this.mob.level().playSound(null, this.mob.getX(), this.mob.getY(), this.mob.getZ(), PrimalEagles.FLAP, SoundSource.NEUTRAL, 0.6F, 0.7F);
		}
	}

	/** Somewhere up over {@code mark} with a clear line down, each try nearer to straight above it (between walls or trees that's all there is). */
	private @Nullable Vec3 pick(Vec3 mark) {
		for (int i = 0; i < TRIES; i++) {
			double a = this.mob.getRandom().nextDouble() * Math.PI * 2.0, r = (SIDE + this.mob.getRandom().nextDouble() * SIDE_MORE) * (TRIES - i) / TRIES;
			Vec3 at = mark.add(Math.cos(a) * r, HIGH + this.mob.getRandom().nextDouble() * HIGH_MORE, Math.sin(a) * r);
			if (this.mind.clear(mark, at)) {
				return at;
			}
		}
		return null;
	}

	/** Down, faster and faster, a little ahead of it. */
	private void stoop(ServerLevel level) {
		this.speed = Math.min(EagleMind.STOOP_PACE, this.speed + GAIN);
		Vec3 mark = this.quarry.getBoundingBox().getCenter().add(this.quarry.getDeltaMovement().multiply(4.0, 0.0, 4.0));
		// (straight on through: it doesn't slow as it nears)
		Vec3 way = mark.subtract(this.mob.position());
		this.mind.steer(this.mob.position().add(way.normalize().scale(4.0)), this.speed, 0.4);
		if (this.mob.getBoundingBox().inflate(REACH).intersects(this.quarry.getBoundingBox())) {
			this.strike(level);
		} else if (this.inPhase > STOOP_TICKS || this.mob.onGround() || this.mob.horizontalCollision && this.inPhase > 5
			|| this.mob.getY() < mark.y - 1.0) {
			this.passes++;
			this.to(Phase.PULL_UP);
		}
	}

	private void strike(ServerLevel level) {
		double going = this.mob.getDeltaMovement().length();
		boolean prey = this.quarry.getType().builtInRegistryHolder().is(EagleMind.PREY);
		if (!this.lifted && this.mind.canLift(this.quarry) && this.mind.grab(this.quarry)) {
			this.lifted = true;
			if (!prey) {
				this.quarry.hurtServer(level, level.damageSources().mobAttack(this.mob), 1.0F);
			}
			this.home = prey ? this.chicks(level) : null;
			this.meal = this.mob.position();
			this.to(Phase.CARRY);
			return;
		}
		this.lifted = false;
		float blow = (float) (Math.min(STRIKE_MOST, this.mob.getAttributeValue(Attributes.ATTACK_DAMAGE)) + going * going * PER_SPEED);
		this.quarry.hurtServer(level, level.damageSources().mobAttack(this.mob), blow);
		this.mob.playSound(PrimalEagles.FLAP, 0.8F, 1.2F);
		this.passes++;
		this.to(Phase.PULL_UP);
	}

	private void pullUp() {
		Vec3 on = Vec3.directionFromRotation(0.0F, this.mob.getYRot());
		this.mind.steer(this.mob.position().add(on.x * 4.0, 5.0, on.z * 4.0), EagleMind.CLIMB_PACE, 0.2);
		if (this.inPhase > 14) {
			this.spot = null;
			this.to(Phase.CLIMB);
		}
	}

	/** The nest, if chicks wait in it. */
	private @Nullable BlockPos chicks(ServerLevel level) {
		BlockPos nest = this.mind.nest();
		return nest != null && !EagleNests.chicks(level, nest).isEmpty() ? nest : null;
	}

	private void carry(ServerLevel level) {
		if (this.home != null) {
			Vec3 to = Vec3.atBottomCenterOf(this.home).add(0.0, 1.6, 0.0);
			this.mind.fly(to, EagleMind.PACE);
			if (this.mob.position().distanceToSqr(to) < 2.0 || this.inPhase > CARRY_TICKS) {
				this.deliver(level, this.mob.position().distanceToSqr(to) < 9.0);
			}
			return;
		}
		// (up, and on the way it was going)
		Vec3 on = Vec3.directionFromRotation(0.0F, this.mob.getYRot());
		double share = LIFT_ON / LIFT_UP;
		this.mind.steer(this.mob.position().add(on.x * share * 6.0, 6.0, on.z * share * 6.0), LIFT_PACE, 0.2);
		boolean stopped = this.mob.verticalCollision && !this.mob.verticalCollisionBelow;
		if (this.mob.getY() - this.meal.y >= LIFT_UP || stopped || this.inPhase > CARRY_TICKS) {
			this.mind.letGo();
			this.to(Phase.WATCH);
		}
	}

	/** At the nest: the prey is killed there and the chicks have it. */
	private void deliver(ServerLevel level, boolean there) {
		this.mind.letGo();
		if (!there) {
			this.to(Phase.WATCH);
			return;
		}
		this.quarry.hurtServer(level, level.damageSources().mobAttack(this.mob), this.quarry.getMaxHealth() * 4.0F);
		List<Mob> chicks = EagleNests.chicks(level, this.home);
		for (Mob chick : chicks) {
			if (chick instanceof net.minecraft.world.entity.AgeableMob young) {
				young.ageUp(GROWN_BY, true);
			}
			chick.heal(HEALED);
			chick.playSound(PrimalEagles.EAT, 0.8F, 1.6F);
		}
		if (this.dead()) {
			this.fallen();
		} else {
			this.to(Phase.WATCH);
		}
	}

	/** It's dead: the eagle eats where it lies, or where it'll come down. */
	private void fallen() {
		Vec3 at = this.quarry.position();
		this.meal = this.mob.level().clip(new ClipContext(at.add(0.0, 0.3, 0.0), at.subtract(0.0, 48.0, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY,
			this.mob)).getLocation();
		this.to(Phase.MEAL);
	}

	/** It follows down what it let go of. */
	private void watch() {
		if (this.quarry.onGround() || this.quarry.isInWater() || this.inPhase > 100) {
			this.spot = null;
			this.passes++;
			this.mob.setTarget(this.quarry);
			this.to(Phase.CLIMB);
			return;
		}
		this.mind.steer(this.mind.round(this.quarry.position(), 4.0, 6.0), EagleMind.ATTACK_PACE, 0.15);
	}

	/** Down to it, and to eat. */
	private void meal(ServerLevel level) {
		if (this.mind.aloft()) {
			this.mind.fly(this.meal, EagleMind.PACE);
			if (this.mob.onGround() && this.mob.position().distanceToSqr(this.meal) < 6.0) {
				this.mind.land();
				this.inPhase = 0;
			} else if (this.inPhase > TO_MEAL) {
				// (no getting down to it)
				this.mind.giveUp();
				this.quarry = null;
			}
			return;
		}
		this.mob.getLookControl().setLookAt(this.meal.x, this.meal.y, this.meal.z);
		if (this.inPhase % 20 == 10) {
			this.mob.playSound(PrimalEagles.EAT, 0.8F, this.mob.getVoicePitch());
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState()), this.meal.x, this.meal.y + 0.2,
				this.meal.z, 4, 0.15, 0.1, 0.15, 0.02);
		}
		if (this.inPhase > MEAL_TICKS) {
			this.mob.heal(HEALED);
			this.done();
		}
	}

	private void done() {
		FedPredators.feed(this.mob);
		this.mob.setTarget(null);
		this.phase = Phase.CLIMB;
		this.quarry = null;
	}
}
