package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Day Stalker, the sun's half of a pair of burning knights: Soulslike Weaponry's {@code DayStalker}, rewritten. By day
 * he's empowered (quicker, tougher, his blows and blades set foes alight). He fights with fire ({@link DayStalkerGoal}):
 * sunlight blades, flame pillars, a flamethrower, fireballs, rings of flame, a pull, a slam, and while his twin walks he
 * flies over his foe. When his twin falls (or he has none) he rises again whole in his second phase, wearing chains, with
 * new moves: Radiance, Warmth ({@link Warmth}), Overheat, Inferno and Sky High. Shots harm him less while he's empowered on
 * the ground, and below half his health a shot sets the air round whoever loosed it alight.
 */
public class DayStalker extends SoulsBoss implements Twin, Twin.Flier, GeoEntity {
	static final double HEALTH = 600.0, ARMOR = 15.0, DAMAGE = 20.0, SPEED = 0.3, FOLLOW = 120.0, KNOCKBACK = 10.0, FLYING_SPEED = 0.8;
	static final int XP = 500;
	/** His death in each phase, his spawning, and his rise into his second phase (ticks). */
	static final int DEATH_TICKS = 80, DEATH_TICKS_TWO = 140, SPAWN_TICKS = 50, TRANSITION_TICKS = 120;
	/** When in his rise he sounds his Radiance, and when it bursts (ticks). */
	static final int TRANSITION_SOUND = 76, TRANSITION_BURST = 81;
	/** What the empowered take off a shot's harm on the ground, in each phase. */
	static final float SHOT_CUT_ONE = 0.8F, SHOT_CUT_TWO = 0.6F, OVERHEAT_CUT = 0.6F;
	/** What his answer to a shot below half health does: damage, radius in each phase, and warmup. */
	static final float ANSWER_DAMAGE = 35.0F, ANSWER_RADIUS = 3.0F, ANSWER_RADIUS_TWO = 5.0F;
	static final int ANSWER_WARMUP = 12;

	private static final EntityDataAccessor<Integer> MOVE = SynchedEntityData.defineId(DayStalker.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> PHASE_TWO = SynchedEntityData.defineId(DayStalker.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> RISING = SynchedEntityData.defineId(DayStalker.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> FLYING = SynchedEntityData.defineId(DayStalker.class, EntityDataSerializers.BOOLEAN);
	/** What fire he shows round him: 0 none, 1 his flamethrower's stream, 2 his ring of flame gathering, 3 its burst. */
	private static final EntityDataAccessor<Integer> FLAMES = SynchedEntityData.defineId(DayStalker.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<BlockPos> FLAME_TARGET = SynchedEntityData.defineId(DayStalker.class, EntityDataSerializers.BLOCK_POS);
	private static final EntityDataAccessor<Float> EDGE_RADIUS = SynchedEntityData.defineId(DayStalker.class, EntityDataSerializers.FLOAT);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private @Nullable UUID partner;
	private int transitionTicks, spawnTicks;
	/** Ticks till he and his twin swap who flies. */
	int flightTimer;

	public DayStalker(EntityType<? extends DayStalker> type, Level level) {
		super(type, level, BossEvent.BossBarColor.YELLOW);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK).add(Attributes.ARMOR, ARMOR)
			.add(Attributes.FLYING_SPEED, FLYING_SPEED);
	}

	/** His moves, each one animation in each phase (none for his barrage of fireballs). */
	public enum Move {
		IDLE, DEATH, SPAWN, AIR_COMBUSTION, DECIMATE, DAWNBREAKER, CHAOS_STORM, FLAMETHROWER, SUNFIRE_RUSH, CONFLAGRATION, FLAMES_EDGE,
		RADIANCE, WARMTH, OVERHEAT, INFERNO, FLAMES_REACH, BLAZE_BARRAGE, SKY_HIGH;

		/** The moves only his second phase has. */
		boolean secondOnly() {
			return this == RADIANCE || this == WARMTH || this == OVERHEAT || this == INFERNO || this == SKY_HIGH;
		}

		final RawAnimation one = RawAnimation.begin().thenLoop(this.name().toLowerCase(java.util.Locale.ROOT) + "_1");
		final RawAnimation two = RawAnimation.begin().thenLoop(this.name().toLowerCase(java.util.Locale.ROOT) + "_2");
	}

	static final RawAnimation DEATH_ONE = RawAnimation.begin().thenLoop("death_1"), DEATH_TWO = RawAnimation.begin().thenLoop("death_2");
	static final RawAnimation IDLE_ONE = RawAnimation.begin().thenLoop("idle_1"), IDLE_TWO = RawAnimation.begin().thenLoop("idle_2"),
		IDLE_FLYING = RawAnimation.begin().thenLoop("idle_flying_1"), REACH_ONE = RawAnimation.begin().thenLoop("idle_flames_reach_1"),
		REACH_TWO = RawAnimation.begin().thenLoop("idle_flames_reach_2"), CHAINS = RawAnimation.begin().thenLoop("idle_chains_2"),
		EMPTY_ONE = RawAnimation.begin().thenLoop("empty_1"), EMPTY_TWO = RawAnimation.begin().thenLoop("empty_2");
	static final RawAnimation RISE = RawAnimation.begin().thenPlay("start_phase_2"), SPAWN = RawAnimation.begin().thenPlay("spawn_1");

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new DayStalkerGoal(this));
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(5, new HurtByTargetGoal(this, DayStalker.class, Warmth.class));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(MOVE, Move.IDLE.ordinal());
		builder.define(PHASE_TWO, false);
		builder.define(RISING, false);
		builder.define(FLYING, false);
		builder.define(FLAMES, 0);
		builder.define(FLAME_TARGET, BlockPos.ZERO);
		builder.define(EDGE_RADIUS, 2.0F);
	}

	public Move move() {
		int i = this.entityData.get(MOVE);
		return i >= 0 && i < Move.values().length ? Move.values()[i] : Move.IDLE;
	}

	void setMove(Move move) {
		this.entityData.set(MOVE, move.ordinal());
	}

	public boolean phaseTwo() {
		return this.entityData.get(PHASE_TWO);
	}

	/** Whether he's rising into his second phase (he can't be harmed, and stands healing). */
	public boolean rising() {
		return this.entityData.get(RISING);
	}

	@Override
	public boolean flying() {
		return this.entityData.get(FLYING);
	}

	@Override
	public void setFlying(boolean flying) {
		this.entityData.set(FLYING, flying);
		this.setNoGravity(flying);
	}

	int flames() {
		return this.entityData.get(FLAMES);
	}

	void setFlames(int state) {
		this.entityData.set(FLAMES, state);
	}

	void setFlameTarget(BlockPos pos) {
		this.entityData.set(FLAME_TARGET, pos);
	}

	void setEdgeRadius(float radius) {
		this.entityData.set(EDGE_RADIUS, radius);
	}

	boolean spawning() {
		return this.move() == Move.SPAWN;
	}

	/** By day, or in his second phase, he's quicker and tougher, and his blows and blades burn. */
	public boolean empowered() {
		return this.phaseTwo() || this.level().isBrightOutside();
	}

	/** Binds him to his twin (the Night Prowler, who comes with him from his summons). */
	public void pair(Entity twin) {
		this.partner = twin.getUUID();
	}

	@Override
	public boolean isPartner(Entity other) {
		return this.partner != null && this.partner.equals(other.getUUID());
	}

	/** His twin, while it lives where he is. */
	@Nullable LivingEntity partner(ServerLevel level) {
		return this.partner != null && level.getEntity(this.partner) instanceof LivingEntity twin && twin.isAlive() ? twin : null;
	}

	/** Has him come in as the old mod's summons does: a moment standing in a burst of flame. */
	public void arrive() {
		this.spawnTicks = 0;
		this.setMove(Move.SPAWN);
	}

	@Override
	public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData data) {
		SpawnGroupData out = super.finalizeSpawn(level, difficulty, reason, data);
		if (reason == EntitySpawnReason.SPAWN_ITEM_USE || reason == EntitySpawnReason.MOB_SUMMONED) {
			this.arrive();
		}
		return out;
	}

	@Override
	protected int xp() {
		return XP;
	}

	@Override
	protected int deathTicks() {
		return this.phaseTwo() ? DEATH_TICKS_TWO : DEATH_TICKS;
	}

	@Override
	public boolean fireImmune() {
		return true;
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.spawning()) {
			this.getNavigation().stop();
			if (this.spawnTicks++ == 0) {
				level.playSound(null, this.blockPosition(), Souls.HARD_BOSS_SPAWN, SoundSource.HOSTILE, 1.0F, 1.0F);
			}
			if (this.spawnTicks >= SPAWN_TICKS) {
				this.setMove(Move.IDLE);
				// with his twin by him, one of them takes to the air (his fight's partner switch keeps them apart after)
				this.setFlying(this.partner(level) != null && this.random.nextBoolean());
			}
			return;
		}
		if (!this.phaseTwo() && !this.rising() && this.partner(level) == null) {
			this.removeAllEffects();
			this.entityData.set(RISING, true);
			this.transitionTicks = 0;
			this.setFlying(false);
			this.setMove(Move.IDLE);
		}
		if (this.empowered()) {
			this.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 40, 1, false, false));
			this.addEffect(new MobEffectInstance(MobEffects.SPEED, 40, 1, false, false));
		}
		if (this.rising()) {
			this.rise(level);
		}
	}

	/** His rise into his second phase: standing, healing to full, then a burst of Radiance. */
	private void rise(ServerLevel level) {
		this.transitionTicks++;
		this.getNavigation().stop();
		this.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 255, false, false));
		this.setFlying(false);
		this.heal(this.getMaxHealth() / (TRANSITION_TICKS - 40));
		if (this.transitionTicks == TRANSITION_SOUND) {
			level.playSound(null, this.blockPosition(), Souls.DAY_STALKER_RADIANCE, SoundSource.HOSTILE, 1.0F, 1.0F);
		}
		if (this.transitionTicks == TRANSITION_BURST) {
			level.sendParticles(ParticleTypes.FLAME, this.getX(), this.getY() + 2.0, this.getZ(), 600, 2.0, 2.0, 2.0, 0.4);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 2.0, this.getZ(), 400, 2.0, 2.0, 2.0, 0.3);
			level.playSound(null, this.blockPosition(), Souls.DAWNBREAKER, SoundSource.HOSTILE, 1.0F, 1.0F);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(4.0), e -> e != this && e.isAlive()
				&& !Twin.spared(this, e))) {
				if (e.hurtServer(level, this.damageSources().mobAttack(this), 50.0F)) {
					e.knockback(4.0, this.getX() - e.getX(), this.getZ() - e.getZ(), this.damageSources().mobAttack(this), 0.0F);
				}
			}
		}
		if (this.transitionTicks >= TRANSITION_TICKS) {
			this.entityData.set(RISING, false);
			this.entityData.set(PHASE_TWO, true);
		}
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!this.level().isClientSide() || this.isDeadOrDying()) {
			return;
		}
		if (this.flames() == 1) {
			BlockPos to = this.entityData.get(FLAME_TARGET);
			Vec3 from = new Vec3(this.getX(), this.getY(0.6), this.getZ());
			Vec3 way = Vec3.atCenterOf(to).subtract(from).scale(0.1);
			for (int i = 0; i < 50; i++) {
				double s = this.random.nextDouble();
				this.level().addParticle(ParticleTypes.FLAME, from.x, from.y, from.z, way.x * (0.6 + s * 0.6) + this.random.nextGaussian() * 0.05,
					way.y * (0.6 + s * 0.6) + this.random.nextGaussian() * 0.05, way.z * (0.6 + s * 0.6) + this.random.nextGaussian() * 0.05);
			}
		} else if (this.flames() >= 2) {
			float radius = this.entityData.get(EDGE_RADIUS);
			int step = this.phaseTwo() ? 4 : 8;
			boolean burst = this.flames() == 3;
			if (burst || this.tickCount % 8 == 0) {
				for (int deg = 0; deg < 360; deg += step) {
					double a = deg * Mth.DEG_TO_RAD;
					double x = this.getX() + Math.cos(a) * radius, z = this.getZ() + Math.sin(a) * radius;
					if (burst) {
						this.level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, x, this.getY() + 0.2, z, 0.0, 0.15, 0.0);
						this.level().addParticle(ParticleTypes.LARGE_SMOKE, x, this.getY() + 0.2, z, 0.0, 0.1, 0.0);
					} else {
						this.level().addParticle(ParticleTypes.FLAME, x, this.getY() + 0.2, z, 0.0, 0.05, 0.0);
					}
				}
			}
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (this.rising() || this.spawning() || source.is(DamageTypeTags.IS_FALL)) {
			return false;
		}
		if (this.move() == Move.OVERHEAT) {
			amount *= OVERHEAT_CUT;
		}
		if (this.empowered() && !this.flying() && source.getDirectEntity() instanceof Projectile) {
			amount *= this.phaseTwo() ? SHOT_CUT_TWO : SHOT_CUT_ONE;
			if (this.getHealth() < this.getMaxHealth() / 2.0F && source.getEntity() != null) {
				Entity shooter = source.getEntity();
				AirCombustion blast = AirCombustion.of(level, this, ANSWER_DAMAGE, this.phaseTwo() ? ANSWER_RADIUS_TWO : ANSWER_RADIUS, ANSWER_WARMUP,
					this.empowered());
				blast.snapTo(shooter.getX(), shooter.getY(), shooter.getZ(), 0.0F, 0.0F);
				level.addFreshEntity(blast);
			}
		}
		return super.hurtServer(level, source, amount);
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		this.setMove(Move.DEATH);
		this.setFlying(false);
	}

	@Override
	protected void died(ServerLevel level) {
		level.playSound(null, this.blockPosition(), Souls.DAWNBREAKER, SoundSource.HOSTILE, 1.0F, 1.0F);
		level.sendParticles(ParticleTypes.FLAME, this.getX(), this.getY() + 2.0, this.getZ(), 150, 1.5, 3.0, 1.5, 0.05);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 2.0, this.getZ(), 100, 1.5, 3.0, 1.5, 0.05);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("phase_two", this.phaseTwo());
		output.putBoolean("rising", this.rising());
		output.putBoolean("flying", this.flying());
		output.putInt("transition", this.transitionTicks);
		output.putInt("flight_timer", this.flightTimer);
		output.putString("partner", this.partner == null ? "" : this.partner.toString());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(PHASE_TWO, input.getBooleanOr("phase_two", false));
		this.entityData.set(RISING, input.getBooleanOr("rising", false));
		this.setFlying(input.getBooleanOr("flying", false));
		this.transitionTicks = input.getIntOr("transition", 0);
		this.flightTimer = input.getIntOr("flight_timer", 0);
		String id = input.getStringOr("partner", "");
		try {
			this.partner = id.isEmpty() ? null : UUID.fromString(id);
		} catch (IllegalArgumentException ignored) {
			this.partner = null;
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<DayStalker>("idles", 0, test -> {
			DayStalker me = test.animatable();
			if (me.move() == Move.DEATH || me.isDeadOrDying()) {
				return test.setAndContinue(me.phaseTwo() ? DEATH_TWO : DEATH_ONE);
			}
			if (me.rising()) {
				return PlayState.STOP;
			}
			boolean reach = me.move() == Move.FLAMES_REACH;
			if (me.phaseTwo()) {
				return test.setAndContinue(reach ? REACH_TWO : IDLE_TWO);
			}
			return test.setAndContinue(reach ? REACH_ONE : me.flying() ? IDLE_FLYING : IDLE_ONE);
		}));
		controllers.add(new AnimationController<DayStalker>("attacks", 0, test -> {
			DayStalker me = test.animatable();
			if (me.isDeadOrDying()) {
				return PlayState.STOP;
			}
			if (me.rising()) {
				return test.setAndContinue(RISE);
			}
			Move move = me.move();
			if (move == Move.SPAWN) {
				return test.setAndContinue(SPAWN);
			}
			if (move == Move.IDLE || move == Move.DEATH || move == Move.BLAZE_BARRAGE) {
				return test.setAndContinue(me.phaseTwo() ? EMPTY_TWO : EMPTY_ONE);
			}
			if (me.phaseTwo()) {
				return test.setAndContinue(move.two);
			}
			return test.setAndContinue(move.secondOnly() ? EMPTY_ONE : move.one);
		}));
		controllers.add(new AnimationController<DayStalker>("chains", 0, test -> {
			DayStalker me = test.animatable();
			if (me.rising() || !me.phaseTwo() || me.move() == Move.FLAMES_REACH) {
				return PlayState.STOP;
			}
			return test.setAndContinue(CHAINS);
		}));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.PHANTOM_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return this.phaseTwo() ? Souls.HARD_BOSS_DEATH_LONG : Souls.HARD_BOSS_DEATH_SHORT;
	}
}
