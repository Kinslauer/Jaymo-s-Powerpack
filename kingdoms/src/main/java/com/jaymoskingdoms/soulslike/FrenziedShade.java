package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import java.util.EnumSet;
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
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * The Frenzied Shade, who rises from Old Champion's Remains when he falls: Soulslike Weaponry's {@code NightShade},
 * rewritten. A floating shadow that passes through walls, it sweeps at its foe ({@link FrenziedShadeGoal}): great swipes,
 * a charge, a plunge from above, a thrown blade of moonlight, and a spray of shadow orbs with a great moonlight wave
 * after. At half its health it splits off four weaker copies of itself, which die with it.
 */
public class FrenziedShade extends SoulsBoss implements GeoEntity {
	static final double HEALTH = 150.0, ARMOR = 2.0, DAMAGE = 10.0, SPEED = 0.3, FOLLOW = 65.0;
	static final int XP = 400, COPY_XP = 20;
	/** How long its death takes (ticks), and its rising. */
	static final int DEATH_TICKS = 60, RISE_TICKS = 40;
	/** Its split: the tick it splits on, when it's over, and how much of its health a copy has. */
	static final int SPLIT_AT = 20, SPLIT_END = 60;
	static final float COPY_SHARE = 0.25F;

	private static final EntityDataAccessor<Integer> MOVE = SynchedEntityData.defineId(FrenziedShade.class, EntityDataSerializers.INT);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private boolean copy, split, healthSet;
	private int riseTicks, splitTicks;
	private UUID original;
	/** Whether it's in the middle of a move (its goal runs on while it is). */
	boolean charging;
	/** Where its foe stood when a move began. */
	BlockPos aimAt = BlockPos.ZERO;

	public FrenziedShade(EntityType<? extends FrenziedShade> type, Level level) {
		super(type, level, BossEvent.BossBarColor.BLUE);
		this.moveControl = new ShadeMoveControl(this);
		this.setNoGravity(true);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ARMOR, ARMOR)
			.add(Attributes.MOVEMENT_SPEED, SPEED).add(Attributes.ATTACK_DAMAGE, DAMAGE);
	}

	/** Its moves, each one animation (the original's states, in its order). */
	public enum Move {
		IDLE("idle"), RISE("spawn"), DEATH("death"), BIG_SWIPES("big_swipes"), CHARGE("charge"), PLUNGE("aoe"), SPLIT("duplicate"),
		THROW_MOONLIGHT("throw_moonlight"), SHADOW_ORBS("shadow_orbs");

		final RawAnimation anim;

		Move(String name) {
			this.anim = "idle".equals(name) ? RawAnimation.begin().thenLoop(name) : RawAnimation.begin().thenPlayAndHold(name);
		}
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(4, new FrenziedShadeGoal(this));
		this.goalSelector.addGoal(7, new Emerge());
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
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

	/** Has it rise, as it does from the fallen champion. */
	public void rise() {
		this.riseTicks = 0;
		this.setMove(Move.RISE);
	}

	boolean rising() {
		return this.move() == Move.RISE;
	}

	public boolean isCopy() {
		return this.copy;
	}

	@Override
	protected boolean barShown() {
		return !this.copy;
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
	public void tick() {
		this.noPhysics = true;
		super.tick();
		this.noPhysics = false;
		this.setNoGravity(true);
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.level().isClientSide()) {
			for (int i = 0; i < 3; i++) {
				this.level().addParticle(ParticleTypes.LARGE_SMOKE, this.getRandomX(0.5), this.getRandomY(), this.getRandomZ(0.5), 0.0, 0.0, 0.0);
			}
		}
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.copy) {
			if (!this.healthSet) {
				this.setHealth((float) (HEALTH * COPY_SHARE));
				this.healthSet = true;
			}
			this.xpReward = COPY_XP;
			Entity owner = this.original == null ? null : level.getEntity(this.original);
			if (owner == null || !owner.isAlive()) {
				this.setHealth(0.0F);
				this.die(this.damageSources().magic());
			}
			return;
		}
		if (this.rising() && ++this.riseTicks >= RISE_TICKS) {
			this.setMove(Move.IDLE);
		}
		if (!this.split && this.getHealth() <= this.getMaxHealth() / 2.0F) {
			this.setMove(Move.SPLIT);
			if (++this.splitTicks == SPLIT_AT) {
				this.splitOff(level);
			}
			if (this.splitTicks >= SPLIT_END) {
				this.split = true;
				this.setMove(Move.IDLE);
			}
		}
	}

	/** Splits off four weaker copies of itself, flung out to the four corners. */
	private void splitOff(ServerLevel level) {
		level.playSound(null, this.blockPosition(), Souls.NIGHTFALL_SPAWN, SoundSource.HOSTILE, 1.0F, 1.0F);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 1.0, this.getZ(), 120, 1.0, 1.0, 1.0, 0.05);
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY() + 1.0, this.getZ(), 120, 1.0, 1.0, 1.0, 0.05);
		this.getNavigation().stop();
		for (int i = -1; i <= 1; i += 2) {
			this.copyOut(level, i / 10.0, i / 10.0, -i / 10.0);
			this.copyOut(level, -i / 10.0, i / 10.0, i / 10.0);
		}
	}

	private void copyOut(ServerLevel level, double dx, double dy, double dz) {
		FrenziedShade shade = Souls.FRENZIED_SHADE.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (shade == null) {
			return;
		}
		shade.original = this.getUUID();
		shade.copy = true;
		shade.setPos(this.getX(), this.getY(), this.getZ());
		shade.setDeltaMovement(dx, dy, dz);
		shade.rise();
		shade.setTarget(this.getTarget());
		level.addFreshEntity(shade);
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		this.setMove(Move.DEATH);
	}

	@Override
	protected void tickDeath() {
		if (this.deathTime % 30 == 0 && this.level() instanceof ServerLevel level) {
			level.playSound(null, this.blockPosition(), SoundEvents.WITHER_AMBIENT, SoundSource.HOSTILE, 1.0F, 1.0F);
		}
		super.tickDeath();
	}

	@Override
	protected void died(ServerLevel level) {
		if (!this.copy) {
			level.playSound(null, this.blockPosition(), Souls.DAWNBREAKER, SoundSource.HOSTILE, 1.0F, 1.0F);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 1.0, this.getZ(), 150, 1.0, 1.0, 1.0, 0.05);
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY() + 1.0, this.getZ(), 150, 1.0, 1.0, 1.0, 0.05);
		}
	}

	/** Its copies drop none of its spoils (its Sovereign Soul and Essence of Eventide, #jaymoskingdoms:boss_drops/frenzied_shade). */
	@Override
	protected boolean shouldDropLoot(ServerLevel level) {
		return !this.copy && super.shouldDropLoot(level);
	}

	/** Whether its head is inside a solid block. */
	boolean inWall() {
		return this.isInWall();
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("is_copy", this.copy);
		output.putBoolean("has_split", this.split);
		output.putBoolean("health_set", this.healthSet);
		if (this.original != null) {
			output.putString("original_shade", this.original.toString());
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.copy = input.getBooleanOr("is_copy", false);
		this.split = input.getBooleanOr("has_split", false);
		this.healthSet = input.getBooleanOr("health_set", false);
		String owner = input.getStringOr("original_shade", "");
		try {
			this.original = owner.isEmpty() ? null : UUID.fromString(owner);
		} catch (IllegalArgumentException e) {
			this.original = null;
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<FrenziedShade>("move", 0, test -> test.setAndContinue(test.animatable().move().anim)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return Souls.SHADE_IDLE;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return Souls.SHADE_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return Souls.SHADE_DEATH;
	}

	/** Flies straight at where it's sent, through walls, facing its foe. */
	static final class ShadeMoveControl extends MoveControl {
		private final FrenziedShade shade;

		ShadeMoveControl(FrenziedShade shade) {
			super(shade);
			this.shade = shade;
		}

		@Override
		public void tick() {
			if (this.operation != MoveControl.Operation.MOVE_TO) {
				return;
			}
			Vec3 to = new Vec3(this.wantedX - this.shade.getX(), this.wantedY - this.shade.getY(), this.wantedZ - this.shade.getZ());
			double d = to.length();
			if (d < this.shade.getBoundingBox().getSize()) {
				this.operation = MoveControl.Operation.WAIT;
				this.shade.setDeltaMovement(this.shade.getDeltaMovement().scale(0.5));
				return;
			}
			this.shade.setDeltaMovement(this.shade.getDeltaMovement().add(to.scale(this.speedModifier * 0.05 / d)));
			if (this.shade.getTarget() == null) {
				Vec3 v = this.shade.getDeltaMovement();
				this.shade.setYRot(-((float) Mth.atan2(v.x, v.z)) * Mth.RAD_TO_DEG);
			} else {
				double x = this.shade.getTarget().getX() - this.shade.getX(), z = this.shade.getTarget().getZ() - this.shade.getZ();
				this.shade.setYRot(-((float) Mth.atan2(x, z)) * Mth.RAD_TO_DEG);
			}
			this.shade.yBodyRot = this.shade.getYRot();
		}
	}

	/** With no foe, it floats up out of whatever wall it's in. */
	final class Emerge extends Goal {
		Emerge() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			return FrenziedShade.this.getTarget() == null;
		}

		@Override
		public void tick() {
			if (FrenziedShade.this.getTarget() == null && FrenziedShade.this.inWall()) {
				FrenziedShade.this.setDeltaMovement(0.0, 0.1, 0.0);
			}
		}
	}
}
