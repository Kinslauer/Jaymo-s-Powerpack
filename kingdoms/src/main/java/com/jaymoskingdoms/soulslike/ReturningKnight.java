package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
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
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Returning Knight, eight blocks of armour round a great mace: Soulslike Weaponry's {@code ReturningKnight},
 * rewritten. He fights with his mace ({@link ReturningKnightGoal}): two sweeps and a crushing blow (Mace of Spades), a blow
 * that obliterates whoever stands under it and raises a {@link Remnant} where they fall, a blinding flash, a rupture of the
 * ground round him, and a summons of Remnants and {@link DarkSorcerer}s who beam their life into him. Shots can't harm him,
 * and arrows that come near him turn back. Below half his health he stands unbreakable once, then moves quicker and takes
 * less from every blow.
 */
public class ReturningKnight extends SoulsBoss implements GeoEntity {
	static final double HEALTH = 500.0, ARMOR = 15.0, DAMAGE = 15.0, SPEED = 0.15, FOLLOW = 50.0;
	static final int XP = 500;
	/** How long his death takes, and his rising (ticks). */
	static final int DEATH_TICKS = 70, RISE_TICKS = 80;
	/** How near an arrow comes before he turns it back (blocks round his body). */
	static final double TURN_REACH = 3.0;
	/** Foes on him at which his resistance below half health goes up a level. */
	static final int CROWD = 3;

	private static final EntityDataAccessor<Integer> MOVE = SynchedEntityData.defineId(ReturningKnight.class, EntityDataSerializers.INT);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	/** The Dark Sorcerers he summoned, while they live. */
	private final List<UUID> healers = new ArrayList<>();
	private int riseTicks;

	public ReturningKnight(EntityType<? extends ReturningKnight> type, Level level) {
		super(type, level, BossEvent.BossBarColor.BLUE);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.ARMOR, ARMOR);
	}

	/** His moves, each one animation. */
	public enum Move {
		IDLE("idle"), RISE("spawn"), DEATH("death"), UNBREAKABLE("unbreakable"), SUMMON("summon_warriors"), OBLITERATE("obliterate"),
		BLINDING("blinding_reflection"), RUPTURE("rupture"), MACE("mace_of_spades");

		final RawAnimation anim;

		Move(String name) {
			this.anim = RawAnimation.begin().thenPlayAndHold(name);
		}
	}

	static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk"), STAND = RawAnimation.begin().thenLoop("idle");

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new ReturningKnightGoal(this));
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(5, new HurtByTargetGoal(this, Remnant.class, DarkSorcerer.class).setAlertOthers());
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

	/** Has him rise as the old mod's altar has him: a long climb from the ground in soul smoke. */
	public void rise() {
		this.riseTicks = 0;
		this.setMove(Move.RISE);
	}

	boolean rising() {
		return this.move() == Move.RISE;
	}

	boolean weakened() {
		return this.getHealth() <= this.getMaxHealth() / 2.0F;
	}

	@Override
	public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData data) {
		SpawnGroupData out = super.finalizeSpawn(level, difficulty, reason, data);
		// an egg brings him up out of the ground, as the altar did
		if (reason == EntitySpawnReason.SPAWN_ITEM_USE) {
			this.rise();
		}
		return out;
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
		if (!this.level().isClientSide() || this.isDeadOrDying()) {
			return;
		}
		if (this.rising()) {
			for (int i = 0; i < 50; i++) {
				double x = this.random.nextDouble() - 0.5 + this.random.nextGaussian() * 0.15, z = this.random.nextDouble() - 0.5
					+ this.random.nextGaussian() * 0.15, y = this.random.nextDouble() - 0.5 + this.random.nextDouble() * 0.5;
				this.level().addParticle(ParticleTypes.SOUL, this.getX(), this.getY(), this.getZ(), x / 2, y / 2, z / 2);
				this.level().addParticle(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY(), this.getZ(), x / 2, y / 2, z / 2);
			}
		} else if (this.weakened()) {
			// the glint over him while he stands unbreakable
			for (int i = 0; i < 2; i++) {
				double x = this.random.nextDouble() - 0.5 + this.random.nextGaussian() * 0.15, z = this.random.nextDouble() - 0.5
					+ this.random.nextGaussian() * 0.15, y = this.random.nextDouble() - 0.5 + this.random.nextDouble() * 0.5;
				this.level().addParticle(ParticleTypes.WAX_OFF, this.getX(), this.getY() + 5.5, this.getZ(), x * 25, y * 18, z * 25);
			}
		}
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.rising()) {
			this.getNavigation().stop();
			this.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 10, 50));
			if (++this.riseTicks % 10 == 0) {
				level.playSound(null, this.blockPosition(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 1.0F, 1.0F);
			}
			if (this.riseTicks >= RISE_TICKS) {
				this.setMove(Move.IDLE);
			}
		}
		if (this.weakened()) {
			this.addEffect(new MobEffectInstance(MobEffects.SPEED, 10, 0));
			this.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 10, this.attackers().size() >= CROWD ? 3 : 2));
		}
		this.turnArrows(level);
	}

	/** Turns back every arrow flying at him that comes near. */
	private void turnArrows(ServerLevel level) {
		for (AbstractArrow arrow : level.getEntitiesOfClass(AbstractArrow.class, this.getBoundingBox().inflate(TURN_REACH), Entity::isAlive)) {
			Vec3 v = arrow.getDeltaMovement();
			if (v.dot(this.position().subtract(arrow.position())) > 0.0) {
				arrow.setDeltaMovement(v.reverse());
				arrow.needsSync = true;
			}
		}
	}

	/** Shots never harm him. */
	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.getDirectEntity() instanceof Projectile) {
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
		level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 2.0, this.getZ(), 150, 1.5, 3.0, 1.5, 0.05);
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY() + 2.0, this.getZ(), 100, 1.5, 3.0, 1.5, 0.05);
	}

	/** Whether any Dark Sorcerer he summoned still lives (forgetting the dead). */
	boolean healersAlive() {
		if (!(this.level() instanceof ServerLevel level)) {
			return false;
		}
		for (Iterator<UUID> it = this.healers.iterator(); it.hasNext();) {
			Entity e = level.getEntity(it.next());
			if (e == null || !e.isAlive()) {
				it.remove();
			}
		}
		return !this.healers.isEmpty();
	}

	void addHealer(UUID id) {
		this.healers.add(id);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putString("healers", String.join(",", this.healers.stream().map(UUID::toString).toList()));
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.healers.clear();
		for (String id : input.getStringOr("healers", "").split(",")) {
			try {
				if (!id.isEmpty()) {
					this.healers.add(UUID.fromString(id));
				}
			} catch (IllegalArgumentException ignored) {
				// a broken id: forget it
			}
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<ReturningKnight>("move", 0, test -> {
			ReturningKnight me = test.animatable();
			if (me.move() == Move.IDLE) {
				return test.setAndContinue(test.isMoving() ? WALK : STAND);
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
		return Souls.DEATH_SCREAMS;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return Souls.KNIGHT_HIT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return Souls.KNIGHT_DEATH;
	}
}
