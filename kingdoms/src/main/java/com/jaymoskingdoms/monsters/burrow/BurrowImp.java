package com.jaymoskingdoms.monsters.burrow;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.LeaderRule;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A burrow-imp (Hunter's Road 5, row C3), and with its own type the imp warrior: small, quick, bat-eared diggers that live in
 * warrens in the ground and come up out of it in packs. A way off from its prey, on diggable ground, an imp goes down into the
 * floor and comes up beside them in a burst of earth (burrow, emerge). The warrior is the big one of a pack: it has a cleaver
 * and a shield, comes up out of its warren, and shouts the pack on ({@code rally}); the pack fights with its leader near by
 * {@link LeaderRule}'s rule, and when the warrior falls the imps about it run ({@code flee}). A pack met in the wild is a few
 * imps and now and then a warrior with them.
 */
public class BurrowImp extends Monster implements GeoEntity {
	// ---- tuning ----
	static final double HEALTH = 12.0, SPEED = 0.3, DAMAGE = 3.0, ARMOR = 1.0, FOLLOW = 26.0;
	static final double WARRIOR_HEALTH = 44.0, WARRIOR_SPEED = 0.26, WARRIOR_DAMAGE = 6.0, WARRIOR_ARMOR = 5.0, WARRIOR_KNOCKBACK_RESIST = 0.4;
	/** The dive: from this far (blocks), the dive and the time under (ticks), how near its prey it comes up, and how soon again. */
	static final double DIVE_FROM = 5.0, DIVE_TO = 14.0;
	static final int DIVE_TICKS = 12, UNDER_TICKS = 30, EMERGE_TICKS = 12, DIVE_COOLDOWN = 160;
	static final int SURFACE_NEAR = 1, SURFACE_FAR = 3;
	/** A wild imp met by itself has a warrior with it this often; a warrior's rally is looked for this often (ticks). */
	static final float WARRIOR_WITH = 0.35F;
	static final int RALLY_LOOK = 20;
	/** How far (blocks) a warrior comes up from where an imp is met. */
	static final int WARRIOR_BESIDE = 2;

	static final EntityDataAccessor<Integer> STAGE = SynchedEntityData.defineId(BurrowImp.class, EntityDataSerializers.INT);
	static final EntityDataAccessor<Boolean> FLEEING = SynchedEntityData.defineId(BurrowImp.class, EntityDataSerializers.BOOLEAN);
	/** Its stage: about, going down, under the floor, coming up. */
	static final int ABOUT = 0, DIVING = 1, UNDER = 2, EMERGING = 3;

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final RawAnimation idle, walk, run, attack, rally, burrow, emerge, flee;
	private long diveReady;
	private int emergeTicks;

	public BurrowImp(EntityType<? extends BurrowImp> type, Level level) {
		super(type, level);
		this.xpReward = type == BurrowImps.BURROW_IMP_WARRIOR ? 12 : 4;
		String a = "animation." + (type == BurrowImps.BURROW_IMP_WARRIOR ? "burrow_imp_warrior" : "burrow_imp") + ".";
		this.idle = RawAnimation.begin().thenLoop(a + "idle");
		this.walk = RawAnimation.begin().thenLoop(a + "walk");
		this.run = RawAnimation.begin().thenLoop(a + "run");
		this.attack = RawAnimation.begin().thenPlay(a + "attack");
		this.rally = RawAnimation.begin().thenPlay(a + "rally");
		this.burrow = RawAnimation.begin().thenPlayAndHold(a + "burrow");
		this.emerge = RawAnimation.begin().thenPlay(a + "emerge");
		this.flee = RawAnimation.begin().thenLoop(a + "flee");
	}

	public static AttributeSupplier.Builder createAttributes(boolean warrior) {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, warrior ? WARRIOR_HEALTH : HEALTH)
			.add(Attributes.MOVEMENT_SPEED, warrior ? WARRIOR_SPEED : SPEED).add(Attributes.ATTACK_DAMAGE, warrior ? WARRIOR_DAMAGE : DAMAGE)
			.add(Attributes.ARMOR, warrior ? WARRIOR_ARMOR : ARMOR).add(Attributes.FOLLOW_RANGE, FOLLOW)
			.add(Attributes.KNOCKBACK_RESISTANCE, warrior ? WARRIOR_KNOCKBACK_RESIST : 0.0);
	}

	/** On the ground, as a monster is, where the dark or a warren allows. */
	public static boolean checkSpawn(EntityType<BurrowImp> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (EntitySpawnReason.isSpawner(reason)) {
			return true;
		}
		return BurrowImp.diggable(level.getBlockState(pos.below())) && Monster.checkMonsterSpawnRules(type, level, reason, pos, random);
	}

	/** The big one of a pack. */
	public boolean warrior() {
		return this.getType() == BurrowImps.BURROW_IMP_WARRIOR;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STAGE, ABOUT);
		builder.define(FLEEING, false);
	}

	public int stage() {
		return this.entityData.get(STAGE);
	}

	void stage(int stage) {
		this.entityData.set(STAGE, stage);
		this.setInvisible(stage == UNDER);
		if (stage == EMERGING) {
			this.emergeTicks = 0;
		}
	}

	/** Under the floor: nothing sees or strikes it there. */
	public boolean under() {
		return this.stage() == UNDER;
	}

	public boolean fleeing() {
		return this.entityData.get(FLEEING);
	}

	/** {@link LeaderRule} has the pack run (or stop running). */
	public void routed(boolean on) {
		this.entityData.set(FLEEING, on);
		if (on) {
			this.setTarget(null);
			this.setAggressive(false);
		}
	}

	/** The warrior shouts the pack on. */
	public void rallying() {
		if (this.warrior()) {
			this.triggerAnim("action", "rally");
		}
	}

	/** Comes up out of the ground where it stands (a warren's, or a pack met). */
	public void emerging() {
		this.stage(EMERGING);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new Dive());
		this.goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.2, true) {
			@Override
			public boolean canUse() {
				return !BurrowImp.this.fleeing() && super.canUse();
			}
		});
		this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8) {
			@Override
			public boolean canUse() {
				return !BurrowImp.this.fleeing() && super.canUse();
			}
		});
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this, BurrowImp.class));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true) {
			@Override
			public boolean canUse() {
				return !BurrowImp.this.fleeing() && super.canUse();
			}
		});
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, AbstractVillager.class, true) {
			@Override
			public boolean canUse() {
				return !BurrowImp.this.fleeing() && super.canUse();
			}
		});
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData data) {
		SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, data);
		if (level instanceof ServerLevel server && reason == EntitySpawnReason.NATURAL && !this.warrior() && this.random.nextFloat() < WARRIOR_WITH
			&& server.getEntitiesOfClass(BurrowImp.class, this.getBoundingBox().inflate(LeaderRule.BAND), i -> i.warrior()).isEmpty()) {
			BurrowImps.spawn(server, BurrowImps.BURROW_IMP_WARRIOR, this.blockPosition().offset(WARRIOR_BESIDE, 0, 0), this.random, true);
		}
		return result;
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.stage() == EMERGING && this.emergeTicks++ >= EMERGE_TICKS) {
			this.stage(ABOUT);
		}
		// (its stage isn't saved: one unloaded while under the floor comes back above it, and seen)
		if (this.stage() != UNDER && this.isInvisible() && !this.hasEffect(MobEffects.INVISIBILITY)) {
			this.setInvisible(false);
		}
		if (this.warrior() && this.tickCount % RALLY_LOOK == 0 && this.getTarget() != null && this.stage() == ABOUT) {
			LeaderRule.fighting(level, this);
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (this.under()) {
			return false;
		}
		return super.hurtServer(level, source, amount);
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		boolean hit = super.doHurtTarget(level, target);
		if (hit) {
			this.triggerAnim("action", "attack");
		}
		return hit;
	}

	@Override
	public boolean isImmobile() {
		return super.isImmobile() || this.stage() == DIVING || this.stage() == EMERGING;
	}

	@Override
	public boolean isPickable() {
		return !this.under() && super.isPickable();
	}

	@Override
	public boolean isPushable() {
		return !this.under() && super.isPushable();
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<BurrowImp>("move", 4, test -> {
			BurrowImp b = test.animatable();
			return switch (b.stage()) {
				case DIVING, UNDER -> test.setAndContinue(b.warrior() ? b.idle : b.burrow);
				case EMERGING -> test.setAndContinue(b.emerge);
				default -> test.setAndContinue(!test.isMoving() ? b.idle : b.fleeing() && !b.warrior() ? b.flee : b.isAggressive() ? b.run : b.walk);
			};
		}));
		controllers.add(new AnimationController<BurrowImp>("action", test -> PlayState.STOP).triggerableAnim("attack", this.attack)
			.triggerableAnim("rally", this.rally));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return this.under() ? null : this.warrior() ? SoundEvents.PIGLIN_BRUTE_AMBIENT : SoundEvents.SILVERFISH_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return this.warrior() ? SoundEvents.PIGLIN_BRUTE_HURT : SoundEvents.VEX_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return this.warrior() ? SoundEvents.PIGLIN_BRUTE_DEATH : SoundEvents.VEX_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return super.getVoicePitch() * (this.warrior() ? 0.8F : 1.4F);
	}

	/** Whether it can dig into {@code state}: earth, sand, gravel, soft stone, not ore, wood or anything made. */
	static boolean diggable(BlockState state) {
		return state.is(net.minecraft.tags.BlockTags.DIRT) || state.is(net.minecraft.tags.BlockTags.SAND) || state.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)
			|| state.is(net.minecraft.world.level.block.Blocks.GRAVEL) || state.is(net.minecraft.world.level.block.Blocks.TERRACOTTA);
	}

	void grit(ServerLevel level, BlockPos at, int count) {
		BlockState floor = level.getBlockState(at.below());
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, floor), this.getX(), this.getY() + 0.1, this.getZ(), count, 0.3, 0.1, 0.3, 0.15);
		level.playSound(null, at, SoundEvents.GRAVEL_BREAK, SoundSource.HOSTILE, 0.8F, 1.1F);
	}

	/** Into the floor a way off from its prey, under, and up beside them (an imp; the warrior stays above ground and fights). */
	class Dive extends Goal {
		private int ticks;

		Dive() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			LivingEntity foe = BurrowImp.this.getTarget();
			if (BurrowImp.this.warrior() || BurrowImp.this.fleeing() || foe == null || !foe.isAlive() || BurrowImp.this.stage() != ABOUT || !BurrowImp.this.onGround()
				|| BurrowImp.this.level().getGameTime() < BurrowImp.this.diveReady) {
				return false;
			}
			double d = BurrowImp.this.distanceToSqr(foe);
			return d >= DIVE_FROM * DIVE_FROM && d <= DIVE_TO * DIVE_TO && diggable(BurrowImp.this.level().getBlockState(BurrowImp.this.blockPosition().below()));
		}

		@Override
		public boolean canContinueToUse() {
			return BurrowImp.this.stage() != ABOUT;
		}

		@Override
		public void start() {
			this.ticks = 0;
			BurrowImp.this.getNavigation().stop();
			BurrowImp.this.stage(DIVING);
		}

		@Override
		public void stop() {
			BurrowImp.this.stage(ABOUT);
			BurrowImp.this.diveReady = BurrowImp.this.level().getGameTime() + DIVE_COOLDOWN;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			if (!(BurrowImp.this.level() instanceof ServerLevel level)) {
				return;
			}
			this.ticks++;
			switch (BurrowImp.this.stage()) {
				case DIVING -> {
					if (this.ticks % 4 == 0) {
						BurrowImp.this.grit(level, BurrowImp.this.blockPosition(), 6);
					}
					if (this.ticks >= DIVE_TICKS) {
						this.ticks = 0;
						BurrowImp.this.stage(UNDER);
					}
				}
				case UNDER -> {
					if (this.ticks % 10 == 0) {
						level.playSound(null, BurrowImp.this.blockPosition(), SoundEvents.GRAVEL_STEP, SoundSource.HOSTILE, 0.5F, 0.8F);
					}
					if (this.ticks >= UNDER_TICKS) {
						this.surface(level);
					}
				}
				case EMERGING -> {
					if (this.ticks >= EMERGE_TICKS) {
						BurrowImp.this.stage(ABOUT);
					}
				}
				default -> {
				}
			}
		}

		/** Up beside its prey (or where it went down, with nowhere fit near them). */
		private void surface(ServerLevel level) {
			LivingEntity foe = BurrowImp.this.getTarget();
			BlockPos up = null;
			if (foe != null && foe.isAlive()) {
				RandomSource random = BurrowImp.this.random;
				for (int i = 0; i < 10 && up == null; i++) {
					double angle = random.nextDouble() * Math.PI * 2.0;
					int r = SURFACE_NEAR + random.nextInt(SURFACE_FAR - SURFACE_NEAR + 1);
					BlockPos at = BurrowImps.groundNear(level, foe.blockPosition().offset((int) Math.round(Math.cos(angle) * r), 0, (int) Math.round(Math.sin(angle) * r)));
					if (at != null && diggable(level.getBlockState(at.below()))) {
						up = at;
					}
				}
			}
			if (up != null) {
				BurrowImp.this.teleportTo(up.getX() + 0.5, up.getY(), up.getZ() + 0.5);
				if (foe != null) {
					BurrowImp.this.getLookControl().setLookAt(foe, 180.0F, 30.0F);
				}
			}
			this.ticks = 0;
			BurrowImp.this.stage(EMERGING);
			BurrowImp.this.grit(level, BurrowImp.this.blockPosition(), 18);
			level.playSound(null, BurrowImp.this.blockPosition(), SoundEvents.ROOTED_DIRT_BREAK, SoundSource.HOSTILE, 1.0F, 1.0F);
		}
	}
}
