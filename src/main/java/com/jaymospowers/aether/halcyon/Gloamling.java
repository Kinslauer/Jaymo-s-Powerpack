package com.jaymospowers.aether.halcyon;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * (Evenfall patch 4) Malgrin's young, from Duskreach's gloamling: small, quick biters it calls up out of Halcyon's back
 * ({@code Malgrin} "spawn"). They ride the deck as players do ({@link HalcyonDeck#carry}) and are gone if they fall far.
 */
public class Gloamling extends Monster {
	public Gloamling(EntityType<? extends Gloamling> type, Level level) {
		super(type, level);
		this.xpReward = 3;
	}

	public static Builder createAttributes() {
		return Monster.createMonsterAttributes()
			.add(Attributes.MAX_HEALTH, 8.0)
			.add(Attributes.MOVEMENT_SPEED, 0.32)
			.add(Attributes.ATTACK_DAMAGE, 3.0)
			.add(Attributes.FOLLOW_RANGE, 32.0);
	}

	protected void registerGoals() {
		this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.15, true));
		this.goalSelector.addGoal(6, new RandomStrollGoal(this, 0.8));
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12.0F));
		this.targetSelector.addGoal(1, new NearestAttackableTargetGoal(this, Player.class, false));
	}

	@Override
	public void tick() {
		if (!this.level().isClientSide()) {
			HalcyonDeck.carry(this);
		}

		super.tick();
		if (this.level().isClientSide() && this.random.nextInt(6) == 0) {
			this.level().addParticle(Halcyon.ROT, this.getRandomX(0.5), this.getY() + 0.3, this.getRandomZ(0.5), 0.0, 0.02, 0.0);
		}

		if (!this.level().isClientSide() && this.fallDistance > 40.0) {
			this.discard();
		}
	}

	@Nullable
	protected SoundEvent getAmbientSound() {
		return HalcyonSounds.GLOAMLING_AMBIENT;
	}

	@Nullable
	protected SoundEvent getHurtSound(DamageSource source) {
		return HalcyonSounds.GLOAMLING_HURT;
	}

	@Nullable
	protected SoundEvent getDeathSound() {
		return HalcyonSounds.GLOAMLING_DEATH;
	}

	@Override
	public boolean causeFallDamage(double fallDistance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distSqr) {
		return distSqr > 9216.0;
	}
}
