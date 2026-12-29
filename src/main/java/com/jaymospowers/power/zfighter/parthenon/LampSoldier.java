package com.jaymospowers.power.zfighter.parthenon;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * One of the {@link Parthenon}'s soldiers: scrap on two legs, with one lamp for a face (Andy's pick: "lamp sweeps; stay out of the light to
 * pass; caught, it calls the rest"). It walks about its root and its lamp goes from side to side ({@link #SWING}). It has no eyes but that:
 * whoever keeps out of the light can go right by it, or come up behind it. Whoever's in the light with nothing in between is seen, the lamp
 * goes red, and every soldier in earshot comes. Out of the light and out of sight long enough, it goes back to its rounds.
 */
public class LampSoldier extends Monster {
	// ---- tuning ----
	/** How far the light reaches (blocks) and how wide it is, half (degrees). The client draws it so. */
	public static final double REACH = 15.0, HALF_WIDTH = 17.0;
	/** How far to each side the lamp goes (degrees), and how fast (radians a tick). */
	private static final float SWING = 52.0F, SWING_SPEED = 0.045F;
	/** How often it looks (ticks), how far a call carries (blocks), and how long it's after somebody it can't see (ticks). */
	private static final int LOOKS = 4, KEEPS = 160;
	private static final double CALL = 38.0;

	private static final EntityDataAccessor<Boolean> DATA_CALLED = SynchedEntityData.defineId(LampSoldier.class, EntityDataSerializers.BOOLEAN);

	private int unseen;

	public LampSoldier(EntityType<? extends LampSoldier> type, Level level) {
		super(type, level);
		this.xpReward = 6;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes()
			.add(Attributes.MAX_HEALTH, 34.0)
			.add(Attributes.ATTACK_DAMAGE, 6.0)
			.add(Attributes.MOVEMENT_SPEED, 0.27)
			.add(Attributes.FOLLOW_RANGE, 40.0)
			.add(Attributes.ARMOR, 6.0)
			.add(Attributes.STEP_HEIGHT, 1.1);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_CALLED, false);
	}

	/** Whether it's after somebody, its lamp red. */
	public boolean called() {
		return this.entityData.get(DATA_CALLED);
	}

	@Override
	protected void registerGoals() {
		// (it takes nobody on but whom its lamp finds: no targets of its own)
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.15, true));
		this.goalSelector.addGoal(5, new MoveTowardsRestrictionGoal(this, 0.8));
		this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.6));
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.tickCount % 60 == 0 && Roots.stray(this, level)) {
			drop(level);
			return;
		}
		LivingEntity foe = this.getTarget();
		if (foe != null) {
			this.unseen = this.tickCount % 10 != 0 ? this.unseen : this.getSensing().hasLineOfSight(foe) ? 0 : this.unseen + 10;
			if (!foe.isAlive() || foe instanceof Player p && (p.isCreative() || p.isSpectator()) || this.unseen > KEEPS) {
				this.setTarget(null);
				this.unseen = 0;
			}
			this.entityData.set(DATA_CALLED, this.getTarget() != null);
			return;
		}
		this.entityData.set(DATA_CALLED, false);
		// the lamp, from side to side
		double yaw = Math.toRadians(this.yBodyRot + SWING * Mth.sin((this.tickCount + this.getId() * 37) * SWING_SPEED));
		this.getLookControl().setLookAt(this.getX() - Math.sin(yaw) * 8.0, this.getEyeY() - 1.2, this.getZ() + Math.cos(yaw) * 8.0, 12.0F, 40.0F);
		if ((this.tickCount + this.getId()) % LOOKS == 0) {
			for (Player player : level.players()) {
				if (!player.isCreative() && !player.isSpectator() && player.isAlive() && lights(player)) {
					call(level, player);
					return;
				}
			}
		}
	}

	/** Whether {@code who} is in the light of its lamp, with nothing in between. */
	public boolean lights(LivingEntity who) {
		return within(this.getEyePosition(), this.yHeadRot, who.getBoundingBox().getCenter()) && this.hasLineOfSight(who);
	}

	/** Whether {@code at} is in the light of a lamp at {@code from} turned {@code yaw} (degrees). */
	static boolean within(Vec3 from, float yaw, Vec3 at) {
		Vec3 to = at.subtract(from);
		double flat = Math.sqrt(to.x * to.x + to.z * to.z);
		if (flat > REACH || Math.abs(to.y) > 1.5 + flat * 0.4) {
			return false;
		}
		// (up against it, a shoulder in the light is enough)
		double off = Math.abs(Mth.wrapDegrees(Math.toDegrees(Math.atan2(-to.x, to.z)) - yaw));
		return flat < 0.8 ? off < 60.0 : off < HALF_WIDTH + Math.toDegrees(Math.atan(0.3 / flat));
	}

	/** It has found {@code who}: the rest in earshot come. */
	void call(ServerLevel level, LivingEntity who) {
		level.playSound(null, this.getX(), this.getEyeY(), this.getZ(), SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 2.5F, 0.6F);
		for (LampSoldier other : level.getEntitiesOfClass(LampSoldier.class, this.getBoundingBox().inflate(CALL), e -> e.isAlive() && e.getTarget() == null)) {
			other.setTarget(who);
			other.unseen = 0;
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && this.isAlive() && this.getTarget() == null && source.getEntity() instanceof LivingEntity by && !(by instanceof LampSoldier)) {
			call(level, by);
		}
		return hurt;
	}

	/** It drops where it stands: whatever ran it has stopped. */
	void drop(ServerLevel level) {
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, this.getX(), this.getY() + 1.2, this.getZ(), 8, 0.3, 0.5, 0.3, 0.1);
		this.kill(level);
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return SoundEvents.COPPER_BULB_TURN_ON;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.IRON_GOLEM_DAMAGE;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.IRON_GOLEM_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return 1.4F;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		this.playSound(SoundEvents.IRON_GOLEM_STEP, 0.5F, 1.5F);
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return distance > 128.0 * 128.0;
	}
}
