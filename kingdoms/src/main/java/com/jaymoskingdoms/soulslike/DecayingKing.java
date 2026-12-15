package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * The Decaying King, lord of the Decaying Kingdom in the Nether: Soulslike Weaponry's {@code AccursedLordBoss}, rewritten.
 * He sits his throne asleep until a foe comes near or strikes him, then rises in fire (his blast as he stands throws back
 * and burns all round him). His moves ({@link DecayingKingGoal}): a sword slam where his foe stood, a spin, a heat wave,
 * a pull, sprays of fireballs or shadow orbs, and a hand slam that rings the floor with lava for a moment. Each of his
 * blows heals him a little. Fire can't touch him; healing harms him and harm heals.
 */
public class DecayingKing extends SoulsBoss implements GeoEntity {
	static final double HEALTH = 600.0, ARMOR = 10.0, DAMAGE = 20.0, SPEED = 0.15, FOLLOW = 60.0;
	static final int XP = 500;
	/** How long his death takes (ticks), and how near a foe wakes him (blocks). */
	static final int DEATH_TICKS = 150;
	static final double WAKE_RANGE = 12.0;
	/** His rising: how long it lasts, the tick of its blast, how far that reaches and what it does. */
	static final int RISE_TICKS = 125, RISE_BLAST = 111, RISE_CRACKS = 70;
	static final double RISE_REACH = 5.0, RISE_THROW = 2.0;
	static final float RISE_DAMAGE = 50.0F;

	private static final EntityDataAccessor<Integer> MOVE = SynchedEntityData.defineId(DecayingKing.class, EntityDataSerializers.INT);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	/** The lava his hand slam has laid, taken up again after. */
	final List<BlockPos> lava = new ArrayList<>();
	private boolean awake;
	private int riseTicks;

	public DecayingKing(EntityType<? extends DecayingKing> type, Level level) {
		super(type, level, BossEvent.BossBarColor.RED);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.ARMOR, ARMOR)
			.add(Attributes.ATTACK_KNOCKBACK, 2.0).add(Attributes.STEP_HEIGHT, 1.5);
	}

	/** His moves, each one animation. */
	public enum Move {
		SWORD_SLAM("swordSlam"), FIREBALLS("shootFireMouth"), PULL("pull"), HEATWAVE("explosion"), SPIN("spin"),
		SHADOW_ORBS("shootFireMouth"), HAND_SLAM("groundSlamHand"), RISE("spawn"), DEATH("death"), IDLE("idle");

		final RawAnimation anim;

		Move(String name) {
			String full = "animation.model." + name;
			this.anim = "idle".equals(name) ? RawAnimation.begin().thenLoop(full)
				: "death".equals(name) ? RawAnimation.begin().thenPlayAndHold(full) : RawAnimation.begin().thenPlay(full);
		}
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(1, new DecayingKingGoal(this));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, WitherSkeleton.class, true));
		this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, WitherBoss.class, true));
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

	/** Whether he has woken and fights (and isn't still rising). */
	boolean fighting() {
		return this.awake && this.move() != Move.RISE && this.move() != Move.DEATH;
	}

	@Override
	protected boolean barShown() {
		return this.awake;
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
		if (!this.awake) {
			this.getNavigation().stop();
			LivingEntity target = this.getTarget();
			if (target != null && this.distanceTo(target) < WAKE_RANGE) {
				this.wake();
			}
			return;
		}
		if (this.move() == Move.RISE) {
			this.getNavigation().stop();
			this.rise(level);
		}
	}

	private void wake() {
		this.awake = true;
		this.riseTicks = 0;
		this.setMove(Move.RISE);
	}

	/** His rising from the throne: cracking stone, then a blast of fire that throws back all round him. */
	private void rise(ServerLevel level) {
		this.riseTicks++;
		level.sendParticles(ParticleTypes.FLAME, this.getX(), this.getY(), this.getZ(), 20, 0.4, 0.2, 0.4, 0.05);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY(), this.getZ(), 10, 0.4, 0.2, 0.4, 0.03);
		if (this.riseTicks % 10 == 0 && this.riseTicks < RISE_CRACKS) {
			level.playSound(null, this.blockPosition(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 1.0F, 1.0F);
		}
		if (this.riseTicks == RISE_BLAST) {
			level.playSound(null, this.blockPosition(), Souls.DAWNBREAKER, SoundSource.HOSTILE, 1.0F, 1.0F);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(RISE_REACH), e -> e != this && e.isAlive())) {
				Vec3 away = e.position().subtract(this.position()).multiply(1.0, 0.0, 1.0).normalize().scale(RISE_THROW);
				e.hurtServer(level, this.damageSources().mobAttack(this), RISE_DAMAGE);
				e.push(away.x, 0.5, away.z);
				e.needsSync = true;
			}
			level.sendParticles(ParticleTypes.FLAME, this.getX(), this.getY() + 1.0, this.getZ(), 400, 2.5, 1.5, 2.5, 0.15);
			level.sendParticles(ParticleTypes.LAVA, this.getX(), this.getY() + 0.1, this.getZ(), 60, 2.5, 0.2, 2.5, 0.0);
		}
		if (this.riseTicks >= RISE_TICKS) {
			this.setMove(Move.IDLE);
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && !this.awake) {
			this.wake();
		}
		return hurt;
	}

	/** Takes up the lava his hand slam laid. */
	void clearLava() {
		for (BlockPos pos : this.lava) {
			if (this.level().getBlockState(pos).is(Blocks.LAVA)) {
				this.level().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
			}
		}
		this.lava.clear();
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		this.setMove(Move.DEATH);
		this.clearLava();
	}

	@Override
	protected void died(ServerLevel level) {
		level.playSound(null, this.blockPosition(), Souls.DAWNBREAKER, SoundSource.HOSTILE, 1.0F, 1.0F);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 1.5, this.getZ(), 120, 1.5, 2.0, 1.5, 0.05);
		level.sendParticles(ParticleTypes.FLAME, this.getX(), this.getY() + 1.5, this.getZ(), 120, 1.5, 2.0, 1.5, 0.05);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("awake", this.awake);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.awake = input.getBooleanOr("awake", false);
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<DecayingKing>("move", 0, test -> test.setAndContinue(test.animatable().move().anim)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return this.awake ? Souls.KING_IDLE : null;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return Souls.KING_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return Souls.KING_DEATH;
	}
}
