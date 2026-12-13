package com.jaymoskingdoms.soulslike;

import com.jaymoskingdoms.soulslike.FrenziedShade.Move;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Frenzied Shade's fighting, as Soulslike Weaponry's {@code NightShadeGoal}: it drifts round its foe between moves,
 * then sweeps in with one. Its copies hit for about a third as hard.
 */
class FrenziedShadeGoal extends Goal {
	/** Its rest between moves (ticks). */
	static final int COOLDOWN = 10;
	/** How hard a copy hits, of the original's blow. */
	static final float COPY_DAMAGE = 0.35F;

	private final FrenziedShade shade;
	private int cooldown, status;

	FrenziedShadeGoal(FrenziedShade shade) {
		this.shade = shade;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		LivingEntity target = this.shade.getTarget();
		return target != null && target.isAlive() && this.shade.canAttack(target) && this.shade.getRandom().nextInt(7) == 0 && !this.shade.rising();
	}

	@Override
	public boolean canContinueToUse() {
		return this.shade.charging && this.shade.getTarget() != null && this.shade.getTarget().isAlive();
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void start() {
		LivingEntity target = this.shade.getTarget();
		if (target != null) {
			Vec3 eye = target.getEyePosition();
			this.shade.getMoveControl().setWantedPosition(eye.x, eye.y, eye.z, 1.0);
			this.shade.charging = true;
		}
	}

	@Override
	public void stop() {
		this.shade.charging = false;
		this.reset(0.0F);
	}

	private void reset(float scale) {
		this.status = 0;
		this.cooldown = (int) Math.floor(COOLDOWN * scale);
		if (this.shade.move() != Move.SPLIT && this.shade.move() != Move.DEATH && !this.shade.rising()) {
			this.shade.setMove(Move.IDLE);
		}
	}

	private float damage(float base) {
		return base * (this.shade.isCopy() ? COPY_DAMAGE : 1.0F);
	}

	private void strike(ServerLevel level, LivingEntity target, float base) {
		if (!(target instanceof FrenziedShade)) {
			target.hurtServer(level, this.shade.damageSources().mobAttack(this.shade), this.damage(base));
		}
	}

	private void pick() {
		Move move = Move.values()[this.shade.getRandom().nextInt(Move.values().length)];
		switch (move) {
			case CHARGE, PLUNGE, BIG_SWIPES -> {
				this.shade.charging = true;
				this.shade.setMove(move);
			}
			case THROW_MOONLIGHT, SHADOW_ORBS -> {
				if (!this.shade.inWall()) {
					this.shade.charging = true;
					this.shade.setMove(move);
				}
			}
			default -> this.shade.setMove(Move.IDLE);
		}
	}

	@Override
	public void tick() {
		if (this.shade.isDeadOrDying() || this.shade.move() == Move.SPLIT || this.shade.rising() || !(this.shade.level() instanceof ServerLevel level)) {
			return;
		}
		this.cooldown--;
		LivingEntity target = this.shade.getTarget();
		if (target == null) {
			return;
		}
		Vec3 eye = target.getEyePosition();
		if (this.cooldown > 0) {
			this.shade.setMove(Move.IDLE);
			this.drift(eye);
		}
		if (this.cooldown < 0 && this.shade.move() == Move.IDLE) {
			this.pick();
			this.shade.getMoveControl().setWantedPosition(eye.x, eye.y, eye.z, 1.0);
		}
		switch (this.shade.move()) {
			case BIG_SWIPES -> this.bigSwipes(level, target);
			case CHARGE -> this.charge(level, target);
			case PLUNGE -> this.plunge(level, target);
			case THROW_MOONLIGHT -> this.throwMoonlight(level, target);
			case SHADOW_ORBS -> {
				this.shade.getNavigation().stop();
				this.shadowOrbs(level, target);
			}
			default -> {
			}
		}
	}

	/** Drifts to somewhere round its foe, up to thirty blocks off. */
	private void drift(Vec3 eye) {
		this.shade.getMoveControl().setWantedPosition(eye.x + this.shade.getRandom().nextInt(60) - 30, eye.y + this.shade.getRandom().nextInt(20) - 10,
			eye.z + this.shade.getRandom().nextInt(60) - 30, 1.5);
	}

	/** Two great swipes across where its foe stood. */
	private void bigSwipes(ServerLevel level, LivingEntity target) {
		this.status++;
		if (this.status == 1) {
			this.shade.aimAt = target.blockPosition();
		}
		BlockPos pos = this.shade.aimAt;
		if (OldChampion.set(pos)) {
			this.shade.getLookControl().setLookAt(pos.getX(), pos.getY(), pos.getZ());
			this.shade.getMoveControl().setWantedPosition(pos.getX() + 2.5, pos.getY() + 2.0, pos.getZ() + 0.5, 3.0);
			if (this.status == 9 || this.status == 16) {
				level.playSound(null, target.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 1.0F, 1.0F);
				for (int i = 0; i < 3; i++) {
					level.sendParticles(ParticleTypes.GLOW, pos.getX(), pos.getY() + 0.3 + i / 1.5, pos.getZ(), 20, 0.0, 0.0, 1.0, 0.0);
				}
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(2.0), e -> e != this.shade)) {
					this.strike(level, e, 20.0F);
					e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 3), this.shade);
				}
			}
		}
		if (this.status >= 22) {
			this.reset(1.0F);
		}
	}

	/** Darts off, then flies through its foe, cutting all it passes. */
	private void charge(ServerLevel level, LivingEntity target) {
		this.status++;
		Vec3 eye = target.getEyePosition();
		if (this.status == 1) {
			this.drift(eye);
		} else {
			this.shade.getMoveControl().setWantedPosition(eye.x, eye.y, eye.z, 1.0);
		}
		if (this.status > 6 && this.status % 2 == 0 && this.status <= 14) {
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.shade.getBoundingBox().inflate(1.0), e -> e != this.shade)) {
				this.strike(level, e, this.status == 14 ? 18.0F : 12.0F);
			}
		}
		if (this.status >= 20) {
			this.reset(1.0F);
		}
	}

	/** Rises high over where its foe stood, then plunges down there. */
	private void plunge(ServerLevel level, LivingEntity target) {
		this.status++;
		if (this.status == 1) {
			this.shade.aimAt = target.blockPosition();
		}
		BlockPos pos = this.shade.aimAt;
		if (OldChampion.set(pos)) {
			this.shade.getLookControl().setLookAt(pos.getX(), pos.getY(), pos.getZ());
			if (this.status < 10) {
				this.shade.getMoveControl().setWantedPosition(pos.getX(), pos.getY() + 10.0, pos.getZ(), 3.0);
			}
			if (this.status > 10) {
				this.shade.getMoveControl().setWantedPosition(pos.getX(), pos.getY(), pos.getZ(), 4.0);
				if (this.status == 16) {
					level.sendParticles(ParticleTypes.LARGE_SMOKE, this.shade.getX(), this.shade.getY(), this.shade.getZ(), 300, 1.5, 1.0, 1.5, 0.1);
					level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.shade.getX(), this.shade.getY(), this.shade.getZ(), 300, 1.5, 1.0, 1.5, 0.1);
					level.playSound(null, this.shade.blockPosition(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 0.8F, 1.0F);
					for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(3.0), e -> e != this.shade)) {
						this.strike(level, e, 25.0F);
						e.knockback(2.0, this.shade.getX() - e.getX(), this.shade.getZ() - e.getZ(), this.shade.damageSources().mobAttack(this.shade), 0.0F);
					}
				}
			}
		}
		if (this.status >= 22) {
			this.reset(1.0F);
		}
	}

	private Vec3 aim(LivingEntity target) {
		return new Vec3(target.getX() - this.shade.getX(), target.getY(0.5) - this.shade.getY(1.0), target.getZ() - this.shade.getZ());
	}

	/** Throws an upright blade of moonlight at its foe. */
	private void throwMoonlight(ServerLevel level, LivingEntity target) {
		this.status++;
		this.shade.getLookControl().setLookAt(target);
		this.shade.getNavigation().stop();
		if (this.status == 6) {
			level.playSound(null, this.shade.blockPosition(), Souls.MOONLIGHT_BIG, SoundSource.HOSTILE, 1.0F, 0.75F);
			Moonlight blade = new Moonlight(Souls.MOONLIGHT_WAVE, level, this.shade, this.damage(25.0F), Moonlight.WAVE_LIFE, Moonlight.WAVE_BURST);
			blade.setPos(this.shade.getX(), this.shade.getEyeY(), this.shade.getZ());
			blade.shoot(this.aim(target), 1.5);
			level.addFreshEntity(blade);
		}
		if (this.status >= 10) {
			this.reset(1.0F);
		}
	}

	/** Sprays shadow orbs at its foe, then hurls a great moonlight wave after them. */
	private void shadowOrbs(ServerLevel level, LivingEntity target) {
		this.status++;
		this.shade.getLookControl().setLookAt(target);
		Vec3 aim = this.aim(target);
		if (this.status >= 6 && this.status <= 15) {
			level.playSound(null, this.shade.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 1.0F, 1.0F);
			ShadowOrb orb = new ShadowOrb(level, this.shade, aim, null);
			orb.setPos(this.shade.getX(), this.shade.getEyeY(), this.shade.getZ());
			orb.shoot(aim.x, aim.y, aim.z, 2.0F, 1.0F);
			level.addFreshEntity(orb);
		}
		if (this.status == 16) {
			level.playSound(null, this.shade.blockPosition(), Souls.MOONLIGHT_BIG, SoundSource.HOSTILE, 1.0F, 1.0F);
			Moonlight wave = new Moonlight(Souls.MOONLIGHT, level, this.shade, this.damage(18.0F), Moonlight.BIG_LIFE, Moonlight.BIG_BURST);
			wave.setPos(this.shade.getX(), this.shade.getEyeY(), this.shade.getZ());
			wave.shoot(aim, 2.0);
			level.addFreshEntity(wave);
		}
		if (this.status >= 25) {
			this.reset(1.0F);
		}
	}
}
