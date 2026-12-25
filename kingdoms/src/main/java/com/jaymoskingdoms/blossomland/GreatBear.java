package com.jaymoskingdoms.blossomland;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * The great bear of Mohknee's high fir and rimeleaf woods (ck-4; model and animations from theblackchimera's
 * Chimera's Knights, made to the Blossom animal rules):
 * <ul>
 * <li><b>Sympathy:</b> mothers travel with one or two cubs, warn intruders with a roar, and defend their cubs if
 * crowded; they forage sweet berries and fish along streams, and curl up to sleep in winter or at night once fed.</li>
 * <li><b>Feedback loops:</b> eating berries, salmon or honeycomb fills the bear; a fed bear stops foraging and rests,
 * while a hungry bear ranges wider toward streams and berry patches.</li>
 * <li><b>Stewardship:</b> offering raw salmon or honeycomb calms and heals the bear (even softening a protective
 * mother while she is fed), and a grateful bear may turn up a honeycomb or salmon at its paws. Leaving it alone
 * punishes nobody.</li>
 * </ul>
 */
public final class GreatBear extends BlossomAnimal implements GeoEntity {
	static final double HEALTH = 48.0, SPEED = 0.27, DAMAGE = 8.0, KNOCKBACK = 0.7;
	static final long FED_TICKS = 2400L;
	static final double CUB_GUARD_RANGE = 7.0, CUB_FOLLOW_RANGE = 12.0;

	private static final EntityDataAccessor<Boolean> SLEEPING = SynchedEntityData.defineId(GreatBear.class, EntityDataSerializers.BOOLEAN);
	private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
	private static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
	private static final RawAnimation SLEEP = RawAnimation.begin().thenLoop("sleep");
	private static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("attack");
	private static final RawAnimation ROAR = RawAnimation.begin().thenPlay("roar");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private int warnCooldown;

	public GreatBear(EntityType<? extends GreatBear> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes()
			.add(Attributes.MAX_HEALTH, HEALTH)
			.add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE)
			.add(Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK)
			.add(Attributes.FOLLOW_RANGE, 24.0);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(SLEEPING, false);
	}

	public boolean sleeping() {
		return this.entityData.get(SLEEPING);
	}

	private void setSleeping(boolean sleeping) {
		if (this.sleeping() != sleeping) {
			this.entityData.set(SLEEPING, sleeping);
		}
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new BearAttackGoal());
		this.goalSelector.addGoal(2, new PanicGoal(this, 1.4) {
			@Override
			public boolean canUse() {
				return GreatBear.this.isBaby() && super.canUse();
			}
		});
		this.goalSelector.addGoal(3, new KeepTogether(CUB_FOLLOW_RANGE, 1.15));
		this.goalSelector.addGoal(4, new ForageBerriesGoal());
		this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.9) {
			@Override
			public boolean canUse() {
				return !GreatBear.this.sleeping() && super.canUse();
			}
		});
		this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));

		this.targetSelector.addGoal(1, new HurtByTargetGoal(this) {
			@Override
			public boolean canUse() {
				return !GreatBear.this.isBaby() && super.canUse();
			}
		});
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 20, true, false,
			(target, level) -> this.shouldGuardCubs(target)));
	}

	private boolean shouldGuardCubs(LivingEntity target) {
		if (this.isBaby() || this.fed() || !(target instanceof Player player) || player.isCreative() || player.isSpectator()) {
			return false;
		}
		if (this.distanceToSqr(player) > CUB_GUARD_RANGE * CUB_GUARD_RANGE) {
			return false;
		}
		List<GreatBear> cubs = this.level().getEntitiesOfClass(GreatBear.class, this.getBoundingBox().inflate(10.0),
			b -> b != this && b.isBaby() && b.isAlive());
		if (cubs.isEmpty()) {
			return false;
		}
		if (this.warnCooldown <= 0) {
			this.warnCooldown = 120;
			this.triggerAnim("action", "roar");
			this.playSound(SoundEvents.POLAR_BEAR_WARNING, 1.0F, 0.8F);
		}
		return true;
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
			@Nullable SpawnGroupData groupData) {
		SpawnGroupData data = super.finalizeSpawn(level, difficulty, reason, groupData);
		if (!this.isBaby() && reason == EntitySpawnReason.NATURAL && level.getRandom().nextFloat() < 0.45F) {
			int cubs = 1 + level.getRandom().nextInt(2);
			for (int i = 0; i < cubs; i++) {
				GreatBear cub = BlossomAnimals.GREAT_BEAR.create(level.getLevel(), EntitySpawnReason.NATURAL);
				if (cub != null) {
					cub.setBaby(true);
					cub.snapTo(this.getX() + (level.getRandom().nextDouble() - 0.5) * 2.0, this.getY(),
						this.getZ() + (level.getRandom().nextDouble() - 0.5) * 2.0, this.getYRot(), 0.0F);
					level.addFreshEntity(cub);
				}
			}
		}
		return data;
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.warnCooldown > 0) {
			this.warnCooldown--;
		}
		boolean wantSleep = this.getTarget() == null && !this.isInWater() && (this.fed() && !level.isBrightOutside() || winter(level) && this.fed());
		this.setSleeping(wantSleep);
		if (wantSleep) {
			this.getNavigation().stop();
		}
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		this.triggerAnim("action", "attack");
		return super.doHurtTarget(level, target);
	}

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		boolean treat = stack.is(Items.SALMON) || stack.is(Items.HONEYCOMB) || stack.is(Items.SWEET_BERRIES);
		if (!treat) {
			return super.mobInteract(player, hand);
		}
		InteractionResult res = this.handFeed(player, hand, s -> s.is(Items.SALMON) || s.is(Items.HONEYCOMB) || s.is(Items.SWEET_BERRIES), FED_TICKS);
		if (this.level() instanceof ServerLevel level) {
			this.setTarget(null);
			this.heal(6.0F);
			if (this.random.nextFloat() < 0.25F) {
				this.spawnAtLocation(level, new ItemStack(this.random.nextBoolean() ? Items.HONEYCOMB : Items.SALMON));
			}
		}
		return res;
	}

	@Override
	public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
		return BlossomAnimals.GREAT_BEAR.create(level, EntitySpawnReason.BREEDING);
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<GreatBear>("move", 4, test -> {
			if (test.animatable().sleeping()) {
				return test.setAndContinue(SLEEP);
			}
			return test.setAndContinue(test.isMoving() ? WALK : IDLE);
		}));
		controllers.add(new AnimationController<GreatBear>("action", test -> PlayState.STOP)
			.triggerableAnim("attack", ATTACK)
			.triggerableAnim("roar", ROAR));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return this.isBaby() ? SoundEvents.POLAR_BEAR_AMBIENT_BABY : SoundEvents.POLAR_BEAR_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.POLAR_BEAR_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.POLAR_BEAR_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return this.isBaby() ? 1.15F : 0.8F;
	}

	private final class BearAttackGoal extends MeleeAttackGoal {
		BearAttackGoal() {
			super(GreatBear.this, 1.25, true);
		}

		@Override
		public boolean canUse() {
			return !GreatBear.this.isBaby() && super.canUse();
		}
	}

	private final class ForageBerriesGoal extends SeekBlock {
		ForageBerriesGoal() {
			super(10, 3, 60, 1.0, 2.2);
		}

		@Override
		protected boolean wants() {
			return !GreatBear.this.fed() && GreatBear.this.getTarget() == null && !GreatBear.this.sleeping();
		}

		@Override
		protected boolean matches(ServerLevel level, BlockPos pos, BlockState state) {
			return state.is(Blocks.SWEET_BERRY_BUSH) && state.getValue(SweetBerryBushBlock.AGE) >= 2;
		}

		@Override
		protected void arrive(ServerLevel level, BlockPos pos) {
			BlockState state = level.getBlockState(pos);
			if (state.is(Blocks.SWEET_BERRY_BUSH) && state.getValue(SweetBerryBushBlock.AGE) >= 2) {
				level.setBlock(pos, state.setValue(SweetBerryBushBlock.AGE, 1), 2);
				GreatBear.this.feed(level, FED_TICKS);
				GreatBear.this.heal(4.0F);
			}
		}
	}
}
