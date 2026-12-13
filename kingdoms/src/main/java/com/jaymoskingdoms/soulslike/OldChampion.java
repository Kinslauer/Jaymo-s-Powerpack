package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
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
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * Old Champion's Remains, who keeps the Champion's Graves in the taiga: Soulslike Weaponry's {@code DraugrBoss},
 * rewritten. He fights in two stances ({@link OldChampionGoal}): behind his shield (counter, shield bash, shield vault,
 * ground slam, parry, leap) and with his sword alone (swipes, backstep, heavy blow, battle cry, running thrust). Struck
 * again and again with one weapon he grows hardened to it, so a fighter must change weapons; after three shots with no
 * blow between he turns arrows back. Under the open sky he's slowed and weakened; below half his health his posture
 * breaks once, and then he's quick and strong. When he falls, the Frenzied Shade ({@link FrenziedShade}) rises from him.
 */
public class OldChampion extends SoulsBoss implements GeoEntity {
	static final double HEALTH = 300.0, ARMOR = 10.0, DAMAGE = 10.0, SPEED = 0.23, FOLLOW = 60.0;
	static final int XP = 200;
	/** How long his death takes (ticks). */
	static final int DEATH_TICKS = 20;
	/** His rising (ticks): its length, the clangs that slow and weaken all near him, and how near (blocks). */
	static final int RISE_TICKS = 70, RISE_CRACKS = 40, CLANG_ONE = 48, CLANG_TWO = 55, CLANG_TICKS = 200;
	static final double CLANG_REACH = 10.0;
	/** Hits with one weapon before he hardens to it, and how much each hit after takes off (a seventh less each). */
	static final int HITS_BEFORE_HARDENED = 3;
	static final double HARDENING = 1.0 / 1.07;
	/** Shots he takes with no blow between before he turns them back. */
	static final int SHOTS_BEFORE_TURNING = 3;

	private static final EntityDataAccessor<Integer> MOVE = SynchedEntityData.defineId(OldChampion.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> SHIELDING = SynchedEntityData.defineId(OldChampion.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> POSTURE_BROKEN = SynchedEntityData.defineId(OldChampion.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Integer> SAME_WEAPON = SynchedEntityData.defineId(OldChampion.class, EntityDataSerializers.INT);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private String lastWeapon = "none";
	private int shotsLeft = SHOTS_BEFORE_TURNING, riseTicks;
	/** Whether his blow now breaks a shield. */
	boolean breaksShields;

	public OldChampion(EntityType<? extends OldChampion> type, Level level) {
		super(type, level, BossEvent.BossBarColor.WHITE);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.ARMOR, ARMOR);
	}

	/** His moves, each one animation (the original's states, in its order). */
	public enum Move {
		IDLE("idle"), RISE("spawn"), DEATH("death"), COUNTER("counter"), SHIELD_BASH("shield_bash"), SHIELD_VAULT("shield_vault"),
		SWIPES("swipes"), BACKSTEP("backstep_block"), HEAVY("charged_attack"), GROUND_SLAM("ground_slam"), PARRY("parry"),
		BATTLE_CRY("battle_cry"), LEAP("sword_leap"), RUN_THRUST("thrust_run");

		final RawAnimation anim;

		Move(String name) {
			this.anim = RawAnimation.begin().thenPlayAndHold(name);
		}
	}

	static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk"), STAND = RawAnimation.begin().thenLoop("idle"),
		GUARD_WALK = RawAnimation.begin().thenLoop("block_stance"), GUARD = RawAnimation.begin().thenLoop("idle_block"),
		POSTURE_BREAK = RawAnimation.begin().thenPlayAndHold("posture_break");

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new OldChampionGoal(this));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(5, new HurtByTargetGoal(this).setAlertOthers());
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(MOVE, Move.IDLE.ordinal());
		builder.define(SHIELDING, false);
		builder.define(POSTURE_BROKEN, false);
		builder.define(SAME_WEAPON, 0);
	}

	public Move move() {
		int i = this.entityData.get(MOVE);
		return i >= 0 && i < Move.values().length ? Move.values()[i] : Move.IDLE;
	}

	void setMove(Move move) {
		this.entityData.set(MOVE, move.ordinal());
	}

	public boolean shielding() {
		return this.entityData.get(SHIELDING);
	}

	void setShielding(boolean shielding) {
		this.entityData.set(SHIELDING, shielding);
	}

	public boolean postureBroken() {
		return this.entityData.get(POSTURE_BROKEN);
	}

	void setPostureBroken(boolean broken) {
		this.entityData.set(POSTURE_BROKEN, broken);
	}

	/** Has him rise as the old mod's altar has him: a slow climb from the grave, two clangs that weaken all round. */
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
	public void aiStep() {
		super.aiStep();
		if (this.level().isClientSide()) {
			if (this.rising()) {
				for (int i = 0; i < 30; i++) {
					double x = this.random.nextDouble() - 0.5 + this.random.nextGaussian() * 0.15, z = this.random.nextDouble() - 0.5
						+ this.random.nextGaussian() * 0.15, y = this.random.nextDouble() - 0.5 + this.random.nextDouble() * 0.5;
					this.level().addParticle(ParticleTypes.SOUL, this.getX(), this.getY(), this.getZ(), x / 2, y / 8, z / 2);
					this.level().addParticle(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY(), this.getZ(), x / 2, y / 8, z / 2);
				}
			} else if (this.getHealth() <= this.getMaxHealth() / 2.0F) {
				for (int i = 0; i < 2; i++) {
					this.level().addParticle(ParticleTypes.LARGE_SMOKE, this.getRandomX(0.5), this.getRandomY(), this.getRandomZ(0.5), 0.0, 0.0, 0.0);
				}
			} else if (this.level().canSeeSky(this.blockPosition())) {
				for (int i = 0; i < 2; i++) {
					this.level().addParticle(ParticleTypes.SNOWFLAKE, this.getRandomX(0.5), this.getRandomY(), this.getRandomZ(0.5), 0.0, 0.0, 0.0);
				}
			}
		}
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.rising()) {
			this.getNavigation().stop();
			this.riseTick(level);
		}
		if (this.getHealth() <= this.getMaxHealth() / 2.0F) {
			this.addEffect(new MobEffectInstance(MobEffects.SPEED, 10, 0));
			this.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 10, 1));
		} else if (level.canSeeSky(this.blockPosition())) {
			this.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 10, 1));
			this.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 10, 1));
		}
		if (this.shielding()) {
			this.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 20, 1));
		}
	}

	private void riseTick(ServerLevel level) {
		this.riseTicks++;
		this.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 10, 50));
		if (this.riseTicks % 10 == 0 && this.riseTicks < RISE_CRACKS) {
			level.playSound(null, this.blockPosition(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 1.0F, 1.0F);
		}
		if (this.riseTicks == CLANG_ONE || this.riseTicks == CLANG_TWO) {
			level.playSound(null, this.blockPosition(), Souls.SWORD_HIT_SHIELD, SoundSource.HOSTILE, 1.0F, 1.0F);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(CLANG_REACH), e -> e != this)) {
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, CLANG_TICKS, 0), this);
				e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, CLANG_TICKS, 0), this);
			}
		}
		if (this.riseTicks >= RISE_TICKS) {
			this.setMove(Move.IDLE);
		}
	}

	/**
	 * Hardens him to a weapon used on him again and again (a seventh less for each hit past the third), and after three
	 * shots with no blow between turns the next back at its shooter.
	 */
	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.getEntity() instanceof LivingEntity attacker && !(source.getDirectEntity() instanceof Projectile)) {
			String weapon = BuiltInRegistries.ITEM.getKey(attacker.getMainHandItem().getItem()).toString();
			int same = Objects.equals(this.lastWeapon, weapon) ? this.entityData.get(SAME_WEAPON) + 1 : 0;
			this.entityData.set(SAME_WEAPON, same);
			if (same >= HITS_BEFORE_HARDENED) {
				amount = (float) (amount * Math.pow(HARDENING, same - (HITS_BEFORE_HARDENED - same > 0 ? 1 : 0)));
			}
			this.lastWeapon = weapon;
		}
		if (source.getDirectEntity() instanceof Projectile shot) {
			if (this.shotsLeft <= 0) {
				level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY(0.5), this.getZ(), 30, 0.6, 0.8, 0.6, 0.05);
				level.playSound(null, this.blockPosition(), SoundEvents.PHANTOM_AMBIENT, SoundSource.HOSTILE, 1.0F, 1.0F);
				if (source.getEntity() instanceof LivingEntity shooter) {
					double speed = shot.getDeltaMovement().length();
					Vec3 back = shooter.getEyePosition().subtract(shot.position()).normalize().scale(speed);
					shot.setDeltaMovement(back);
					shot.setOwner(this);
					shot.needsSync = true;
				}
				return false;
			}
			this.shotsLeft--;
		} else {
			this.shotsLeft = SHOTS_BEFORE_TURNING;
		}
		return super.hurtServer(level, source, amount);
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		this.setMove(Move.DEATH);
		if (this.level() instanceof ServerLevel level) {
			level.playSound(null, this.blockPosition(), Souls.NIGHTFALL_SPAWN, SoundSource.HOSTILE, 1.0F, 1.0F);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 1.0, this.getZ(), 120, 1.0, 1.5, 1.0, 0.05);
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY() + 1.0, this.getZ(), 120, 1.0, 1.5, 1.0, 0.05);
			FrenziedShade shade = Souls.FRENZIED_SHADE.create(level, net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
			if (shade != null) {
				shade.setPos(this.getX(), this.getY() + 0.1, this.getZ());
				shade.setDeltaMovement(0.0, 0.1, 0.0);
				shade.rise();
				level.addFreshEntity(shade);
			}
		}
	}

	@Override
	public float getSecondsToDisableBlocking() {
		return this.breaksShields ? super.getSecondsToDisableBlocking() : 0.0F;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putString("last_weapon", this.lastWeapon);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.lastWeapon = input.getStringOr("last_weapon", "none");
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<OldChampion>("move", 0, test -> {
			OldChampion me = test.animatable();
			if (me.postureBroken()) {
				return test.setAndContinue(POSTURE_BREAK);
			}
			if (me.move() == Move.IDLE) {
				return test.setAndContinue(me.shielding() ? test.isMoving() ? GUARD_WALK : GUARD : test.isMoving() ? WALK : STAND);
			}
			return test.setAndContinue(me.move().anim);
		}));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.WITHER_SKELETON_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return this.entityData.get(SAME_WEAPON) >= HITS_BEFORE_HARDENED ? SoundEvents.ZOMBIE_ATTACK_IRON_DOOR : SoundEvents.WITHER_SKELETON_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.WITHER_SKELETON_DEATH;
	}

	/** Whether {@code pos} was ever set (the old mod's test for its saved spot). */
	static boolean set(BlockPos pos) {
		return pos != null && (pos.getX() != 0 || pos.getY() != 0 || pos.getZ() != 0);
	}
}
