package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * The Monarch of Chaos: Soulslike Weaponry's {@code ChaosMonarch}, rewritten. A robed sorcerer with a staff, called up at a
 * Blackstone Pedestal ({@link BlackstonePedestalBlock}) with the Shard of Uncertainty that the Wither drops. He rises in a
 * swirl of portal light; his moves ({@link ChaosMonarchGoal}) are a blink away (or, with nowhere to land, a blast that throws
 * back all round him), a four-blow staff chain, three rings of lightning, a stream of chaos skulls ({@link ChaosSkull}) and a
 * barrage of every kind of shot. The weaker he gets the quicker he moves. He hates the Decaying King on sight. Fire, lightning
 * and wither can't touch him; healing harms him and harm heals. The grass and dirt round him wither ({@link Withering}).
 */
public class ChaosMonarch extends SoulsBoss implements GeoEntity {
	static final double HEALTH = 450.0, ARMOR = 4.0, DAMAGE = 20.0, SPEED = 0.15, FOLLOW = 60.0;
	static final int XP = 500, DEATH_TICKS = 80;
	/** His rising: how long it lasts, while what tick its portal light swirls, and the tick of its burst. */
	static final int RISE_TICKS = 60, RISE_SWIRL = 20, RISE_BURST = 40;

	private static final EntityDataAccessor<Integer> MOVE = SynchedEntityData.defineId(ChaosMonarch.class, EntityDataSerializers.INT);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private int riseTicks;

	public ChaosMonarch(EntityType<? extends ChaosMonarch> type, Level level) {
		super(type, level, BossEvent.BossBarColor.PURPLE);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.ARMOR, ARMOR)
			.add(Attributes.ATTACK_KNOCKBACK, 2.0);
	}

	/** His moves, each one animation. */
	public enum Move {
		IDLE("idle"), RISE("spawn"), TELEPORT("teleport"), MELEE("swing_staff"), LIGHTNING("lightning_call"), SHOOT("shoot"),
		BARRAGE("barrage"), DEATH("death");

		final RawAnimation anim;

		Move(String name) {
			this.anim = "idle".equals(name) ? RawAnimation.begin().thenLoop(name)
				: "death".equals(name) ? RawAnimation.begin().thenPlayAndHold(name) : RawAnimation.begin().thenPlay(name);
		}
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(1, new ChaosMonarchGoal(this));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, DecayingKing.class, true));
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(5, new HurtByTargetGoal(this).setAlertOthers());
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(MOVE, Move.IDLE.ordinal());
	}

	public Move move() {
		int i = this.entityData.get(MOVE);
		return i >= 0 && i < Move.values().length ? Move.values()[i] : Move.IDLE;
	}

	void setMove(Move move) {
		this.entityData.set(MOVE, move.ordinal());
	}

	/** Starts his rising, as the pedestal calls him. */
	public void rise() {
		this.riseTicks = 0;
		this.setMove(Move.RISE);
	}

	boolean rising() {
		return this.move() == Move.RISE;
	}

	@Override
	protected int xp() {
		return XP;
	}

	@Override
	protected int deathTicks() {
		return DEATH_TICKS;
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.rising()) {
			this.getNavigation().stop();
			this.riseTicks++;
			if (this.riseTicks % 2 == 0 && this.riseTicks < RISE_SWIRL) {
				level.sendParticles(ParticleTypes.PORTAL, this.getX(), this.getY() + 3.0, this.getZ(), 120, 0.2, 0.2, 0.2, 4.0);
			}
			if (this.riseTicks == RISE_BURST) {
				level.sendParticles(ParticleTypes.REVERSE_PORTAL, this.getX(), this.getY() + 3.0, this.getZ(), 300, 0.2, 0.2, 0.2, 0.5);
				level.playSound(null, this.blockPosition(), SoundEvents.WITHER_DEATH, SoundSource.HOSTILE, 1.0F, 1.0F);
			}
			if (this.riseTicks >= RISE_TICKS) {
				this.setMove(Move.IDLE);
			}
		}
		// the ground withers round him (mob griefing on)
		if (this.isAlive() && this.tickCount % Withering.EVERY == 0 && level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			Withering.spread(this, level, Withering.RANGE);
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.is(DamageTypeTags.IS_LIGHTNING) || source.is(DamageTypes.WITHER)) {
			return false;
		}
		return super.hurtServer(level, source, amount);
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		this.setMove(Move.DEATH);
	}

	@Override
	protected void died(ServerLevel level) {
		level.playSound(null, this.blockPosition(), Souls.DAWNBREAKER, SoundSource.HOSTILE, 1.0F, 1.0F);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 2.0, this.getZ(), 120, 1.0, 2.0, 1.0, 0.05);
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, this.getX(), this.getY() + 2.0, this.getZ(), 200, 1.0, 2.0, 1.0, 0.2);
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY() + 2.0, this.getZ(), 120, 1.0, 2.0, 1.0, 0.05);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("rise", this.rising() ? this.riseTicks : -1);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		int rise = input.getIntOr("rise", -1);
		if (rise >= 0) {
			this.riseTicks = rise;
			this.setMove(Move.RISE);
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<ChaosMonarch>("move", 0, test -> test.setAndContinue(test.animatable().move().anim)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.WITHER_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.WITHER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.WITHER_DEATH;
	}
}
