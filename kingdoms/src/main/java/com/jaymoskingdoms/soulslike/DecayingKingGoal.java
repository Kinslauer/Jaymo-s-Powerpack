package com.jaymoskingdoms.soulslike;

import com.jaymoskingdoms.soulslike.DecayingKing.Move;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The Decaying King's fighting: picks his moves and plays them out, as Soulslike Weaponry's {@code AccursedLordGoal} does. */
class DecayingKingGoal extends Goal {
	/** His rest between moves and between his close specials (ticks), before the cut for each foe on him. */
	static final int ATTACK_COOLDOWN = 20, SPECIAL_COOLDOWN = 60;
	/** Squared reaches: close specials, the sword slam, and the nearest a foe may be to be pulled. */
	static final double SPECIAL_REACH_SQ = 30.0, SLAM_REACH_SQ = 40.0, PULL_MIN_SQ = 60.0;
	/** How long the hand slam's lava stays (ticks), and the first ring's radius. */
	static final int LAVA_TICKS = 30, LAVA_FIRST_RING = 4;
	/** Shots in each spray of the barrage. */
	static final int SPRAY = 8;
	/** How long a shadow orb's wither lasts (ticks). */
	static final int ORB_WITHER_TICKS = 150;

	private final DecayingKing king;
	private int attackCooldown, specialCooldown, status, unseenTicks, lavaRing = LAVA_FIRST_RING, lavaTimer;
	private BlockPos slamAt;

	DecayingKingGoal(DecayingKing king) {
		this.king = king;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		LivingEntity target = this.king.getTarget();
		return this.king.fighting() && target != null && target.isAlive() && this.king.canAttack(target);
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void stop() {
		if (this.king.fighting()) {
			this.king.setMove(Move.IDLE);
		}
		this.attackCooldown = 10;
		this.status = 0;
		this.slamAt = null;
		this.king.clearLava();
		this.lavaRing = LAVA_FIRST_RING;
		this.lavaTimer = 0;
		this.king.setAggressive(false);
	}

	private void restAttack(float scale) {
		this.status = 0;
		this.slamAt = null;
		this.attackCooldown = (int) Math.floor(ATTACK_COOLDOWN * scale) - this.king.attackersCut();
	}

	private void restSpecial(float scale) {
		this.specialCooldown = (int) Math.floor(SPECIAL_COOLDOWN * scale) - this.king.attackersCut();
	}

	private double follow() {
		return this.king.getAttributeValue(Attributes.FOLLOW_RANGE);
	}

	/** Strikes one foe; when it lands he heals a fifth of it, and more for each foe on him. */
	private void strike(ServerLevel level, LivingEntity target, float amount) {
		if (target.hurtServer(level, this.king.damageSources().mobAttack(this.king), amount)) {
			this.king.heal(amount / 5.0F + this.king.attackers().size() * 2);
		}
	}

	/** Picks his next move; one that doesn't suit how far his foe stands waits as idle for another try. */
	private void pick(LivingEntity target) {
		if (target == null) {
			this.king.setMove(Move.IDLE);
			return;
		}
		Move move = Move.values()[this.king.getRandom().nextInt(Move.values().length)];
		if (move == Move.DEATH || move == Move.RISE || move == Move.IDLE) {
			move = Move.SWORD_SLAM;
		}
		double dist = this.king.distanceToSqr(target);
		double follow = this.follow() * this.follow();
		switch (move) {
			case FIREBALLS, SHADOW_ORBS -> {
				if (dist < follow) {
					this.king.setMove(move);
				}
			}
			case HAND_SLAM, HEATWAVE, SPIN -> {
				if (dist < SPECIAL_REACH_SQ && this.specialCooldown < 0) {
					this.king.setMove(move);
				} else if (this.attackCooldown < -30 || this.specialCooldown > 10) {
					this.king.setMove(Move.IDLE);
				}
			}
			case PULL -> {
				if (dist < follow * 2.0 && dist > PULL_MIN_SQ) {
					this.king.setMove(move);
				}
			}
			case SWORD_SLAM -> {
				if (dist < SLAM_REACH_SQ && this.slamAt == null) {
					this.slamAt = target.blockPosition();
					this.king.setMove(move);
				} else if (this.attackCooldown < -30) {
					this.king.setMove(Move.IDLE);
				}
			}
			default -> this.king.setMove(Move.IDLE);
		}
	}

	@Override
	public void tick() {
		this.attackCooldown--;
		this.specialCooldown--;
		if (this.lavaTimer > 0 && --this.lavaTimer <= 0) {
			this.king.clearLava();
		}
		LivingEntity target = this.king.getTarget();
		if (target == null || !this.king.fighting() || !(this.king.level() instanceof ServerLevel level)) {
			return;
		}
		this.king.setAggressive(true);
		this.king.getLookControl().setLookAt(target.getX(), target.getEyeY(), target.getZ());
		this.unseenTicks = this.king.getSensing().hasLineOfSight(target) ? 0 : this.unseenTicks + 1;
		double dist = this.king.distanceToSqr(target);
		if (this.attackCooldown > 0) {
			this.king.setMove(Move.IDLE);
		}
		if (this.attackCooldown < 0 && this.king.move() == Move.IDLE) {
			this.pick(target);
		}
		switch (this.king.move()) {
			case FIREBALLS -> this.barrage(level, target, dist, false);
			case SHADOW_ORBS -> this.barrage(level, target, dist, true);
			case HEATWAVE -> this.heatWave(level);
			case PULL -> this.pull(level, target);
			case SPIN -> this.spin(level);
			case SWORD_SLAM -> this.swordSlam(level);
			case HAND_SLAM -> this.handSlam(level);
			default -> this.king.setMove(Move.IDLE);
		}
		if (this.unseenTicks < 5) {
			this.king.getMoveControl().setWantedPosition(target.getX(), target.getY(), target.getZ(), 1.0);
		}
	}

	/** Slams his hand thrice, each time ringing the floor round him with lava a step wider. */
	private void handSlam(ServerLevel level) {
		this.status++;
		if (this.status == 13 || this.status == 18 || this.status == 24) {
			this.lavaRing(level, this.lavaRing++);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.king.getX(), this.king.getY() + 0.2, this.king.getZ(), 120, 2.0, 0.2, 2.0, 0.1);
			level.playSound(null, this.king.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.0F, 1.0F);
		}
		if (this.status >= 25) {
			this.restAttack(0.5F);
			this.restSpecial(1.2F);
			this.pick(this.king.getTarget());
			this.lavaRing = LAVA_FIRST_RING;
		}
	}

	private void lavaRing(ServerLevel level, int r) {
		for (int theta = 0; theta < 360; theta += 15) {
			double rad = Math.toRadians(theta);
			BlockPos pos = BlockPos.containing(this.king.getX() + r * Math.cos(rad), this.king.getY(), this.king.getZ() + r * Math.sin(rad));
			if (level.getBlockState(pos).isAir()) {
				level.setBlockAndUpdate(pos, Blocks.LAVA.defaultBlockState());
				this.king.lava.add(pos);
			}
		}
		this.lavaTimer = LAVA_TICKS;
	}

	/** Spins his blade, cutting and throwing off all close round him. */
	private void spin(ServerLevel level) {
		this.status++;
		if (this.status >= 7 && this.status <= 40) {
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(this.king.blockPosition()).inflate(6.0), e -> e != this.king)) {
				this.strike(level, e, 10.0F);
				e.knockback(4.0, -(e.getX() - this.king.getX()), -(e.getZ() - this.king.getZ()), this.king.damageSources().mobAttack(this.king), 0.0F);
			}
		}
		if (this.status >= 45) {
			this.restAttack(0.5F);
			this.restSpecial(1.2F);
			this.pick(this.king.getTarget());
		}
	}

	/** Bursts in a wave of heat that throws back and burns all round him. */
	private void heatWave(ServerLevel level) {
		this.status++;
		if (this.status >= 16 && this.status <= 18) {
			if (this.status == 17) {
				level.playSound(null, this.king.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 5.0F, 1.0F);
			}
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(this.king.blockPosition()).inflate(5.0), e -> e != this.king)) {
				e.knockback(10.0, -(e.getX() - this.king.getX()), -(e.getZ() - this.king.getZ()), this.king.damageSources().mobAttack(this.king), 0.0F);
				this.strike(level, e, 50.0F);
			}
			level.sendParticles(ParticleTypes.FLAME, this.king.getX(), this.king.getY() + 0.4, this.king.getZ(), 300, 1.5, 1.5, 1.5, 0.3);
			level.sendParticles(ParticleTypes.LAVA, this.king.getX(), this.king.getY() + 0.1, this.king.getZ(), 40, 2.0, 0.2, 2.0, 0.0);
		}
		if (this.status >= 30) {
			this.restAttack(1.5F);
			this.pick(this.king.getTarget());
			this.restSpecial(1.0F);
		}
	}

	/** Drags his foe in to him. */
	private void pull(ServerLevel level, LivingEntity target) {
		this.status++;
		if (this.status == 20) {
			this.strike(level, target, 5.0F);
			target.knockback(5.0, target.getX() - this.king.getX(), target.getZ() - this.king.getZ(), this.king.damageSources().mobAttack(this.king), 0.0F);
		}
		if (this.status >= 25) {
			this.restAttack(0.25F);
			this.pick(this.king.getTarget());
		}
	}

	/** Brings his blade down where his foe stood when he raised it. */
	private void swordSlam(ServerLevel level) {
		this.status++;
		if (this.slamAt == null) {
			this.restAttack(0.5F);
			return;
		}
		BlockPos at = this.slamAt;
		this.king.getLookControl().setLookAt(at.getX(), at.getY(), at.getZ());
		this.king.getNavigation().stop();
		this.king.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 5, 20));
		if (this.status == 17) {
			level.sendParticles(ParticleTypes.LARGE_SMOKE, at.getX() + 0.5, at.getY() + 0.2, at.getZ() + 0.5, 120, 1.5, 0.2, 1.5, 0.1);
			level.sendParticles(ParticleTypes.FLAME, at.getX() + 0.5, at.getY() + 0.2, at.getZ() + 0.5, 80, 1.5, 0.2, 1.5, 0.1);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at).inflate(3.0), e -> e != this.king)) {
				this.strike(level, e, 30.0F);
				Vec3 v = e.getDeltaMovement();
				e.setDeltaMovement(v.x, 0.3, v.z);
				e.hurtMarked = true;
			}
			level.playSound(null, at, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.0F, 1.0F);
		}
		if (this.status >= 20) {
			this.restAttack(0.5F);
			this.king.getNavigation().stop();
			this.pick(this.king.getTarget());
		}
	}

	/** Sprays fireballs or shadow orbs at his foe, wider the further it stands. */
	private void barrage(ServerLevel level, LivingEntity target, double dist, boolean orbs) {
		this.status++;
		double dx = target.getX() - this.king.getX();
		double dy = target.getY(0.5) - this.king.getY(1.0);
		double dz = target.getZ() - this.king.getZ();
		if (this.status % 2 == 0 && this.status > 8) {
			double spread = Math.sqrt(Math.sqrt(dist)) * 0.5;
			level.playSound(null, this.king.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 2.0F, 1.0F);
			for (int i = 0; i < SPRAY; i++) {
				Vec3 dir = new Vec3(dx + this.king.getRandom().nextGaussian() * spread, dy, dz + this.king.getRandom().nextGaussian() * spread);
				Projectile shot = orbs ? new ShadowOrb(level, this.king, dir, new MobEffectInstance(MobEffects.WITHER, ORB_WITHER_TICKS, 0))
					: new SmallFireball(level, this.king, dir.normalize());
				shot.setPos(shot.getX(), this.king.getY(1.0) - 1.5, shot.getZ());
				level.addFreshEntity(shot);
			}
		}
		if (this.status >= 30) {
			this.restAttack(1.0F);
			this.pick(this.king.getTarget());
		}
	}
}
