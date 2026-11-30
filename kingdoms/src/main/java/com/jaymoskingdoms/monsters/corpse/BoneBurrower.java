package com.jaymoskingdoms.monsters.corpse;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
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
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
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

/**
 * A bone-burrower (Hunter's Road 3, row B7), and with its own type the heavy one: a low, plated corpse-eater of the caves. A
 * way off from its prey, on diggable ground (stone, deepslate, dirt, gravel), it dives into the floor, goes under, and comes
 * up beside them in a burst of grit; close in it leaps (vanilla's leap, told gold and unblockable by Powers). Struck hard it
 * curls into a ball of bone a moment and takes little harm. The heavy one's bite gives grave rot
 * ({@link CorpseEaters#GRAVE_ROT}). Kitchen leads it to the dead too (Kitchen's scavengers tag). Nothing of the Digger or the
 * Nightfall plague: it is a beast of the floor, not a little folk, and its rot doesn't pass on.
 */
public class BoneBurrower extends Monster implements GeoEntity {
	// ---- tuning ----
	static final double HEALTH = 16.0, SPEED = 0.28, DAMAGE = 3.0, ARMOR = 6.0, FOLLOW = 28.0;
	static final double HEAVY_HEALTH = 28.0, HEAVY_DAMAGE = 5.0, HEAVY_ARMOR = 8.0;
	static final float LEAP_RISE = 0.45F;
	/** The dive: from this far (blocks), the dive and the time under (ticks), how near its prey it comes up, and how soon again. */
	static final double DIVE_FROM = 6.0, DIVE_TO = 16.0;
	static final int DIVE_TICKS = 16, UNDER_TICKS = 40, EMERGE_TICKS = 14, DIVE_COOLDOWN = 200;
	static final int SURFACE_NEAR = 2, SURFACE_FAR = 3;
	/** A blow this hard (half hearts) or more curls it up, for this long (ticks), taking only this share of harm the while. */
	static final float CURL_AT = 6.0F, CURLED_TAKES = 0.3F;
	static final int CURL_TICKS = 40;
	/** The heavy one's bite: grave rot this long (ticks). */
	static final int ROT_TICKS = 20 * 45;

	static final EntityDataAccessor<Integer> STAGE = SynchedEntityData.defineId(BoneBurrower.class, EntityDataSerializers.INT);
	static final EntityDataAccessor<Boolean> FEEDING = SynchedEntityData.defineId(BoneBurrower.class, EntityDataSerializers.BOOLEAN);
	/** Its stage: about, diving, under the floor, coming up, curled. */
	static final int ABOUT = 0, DIVING = 1, UNDER = 2, EMERGING = 3, CURLED = 4;

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final RawAnimation idle, walk, run, attack, leap, curl, burrow, emerge;
	private long diveReady;
	private int curlTicks;

	public BoneBurrower(EntityType<? extends BoneBurrower> type, Level level) {
		super(type, level);
		this.xpReward = this.heavy() ? 10 : 6;
		String a = "animation." + (this.heavy() ? "bone_burrower_heavy" : "bone_burrower") + ".";
		this.idle = RawAnimation.begin().thenLoop(a + "idle");
		this.walk = RawAnimation.begin().thenLoop(a + "walk");
		this.run = RawAnimation.begin().thenLoop(a + "run");
		this.attack = RawAnimation.begin().thenPlay(a + "attack");
		this.leap = RawAnimation.begin().thenPlay(a + "leap");
		this.curl = RawAnimation.begin().thenPlayAndHold(a + "curl");
		this.burrow = RawAnimation.begin().thenPlayAndHold(a + "burrow");
		this.emerge = RawAnimation.begin().thenPlay(a + "emerge");
	}

	public static AttributeSupplier.Builder createAttributes(boolean heavy) {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, heavy ? HEAVY_HEALTH : HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, heavy ? HEAVY_DAMAGE : DAMAGE).add(Attributes.ARMOR, heavy ? HEAVY_ARMOR : ARMOR).add(Attributes.FOLLOW_RANGE, FOLLOW);
	}

	/** Only down in the caves, out of the sky. */
	public static boolean checkSpawn(EntityType<BoneBurrower> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (EntitySpawnReason.isSpawner(reason)) {
			return true;
		}
		return pos.getY() < CorpseEaters.CAVE_TOP && !level.canSeeSky(pos) && Monster.checkMonsterSpawnRules(type, level, reason, pos, random);
	}

	public boolean heavy() {
		return this.getType() == CorpseEaters.BONE_BURROWER_HEAVY;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STAGE, ABOUT);
		builder.define(FEEDING, false);
	}

	public int stage() {
		return this.entityData.get(STAGE);
	}

	void stage(int stage) {
		this.entityData.set(STAGE, stage);
		this.setInvisible(stage == UNDER);
	}

	public boolean feeding() {
		return this.entityData.get(FEEDING);
	}

	/** Under the floor: nothing sees or strikes it there. */
	public boolean under() {
		return this.stage() == UNDER;
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new Dive());
		this.goalSelector.addGoal(2, new Leap());
		this.goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.2, true));
		this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, AbstractVillager.class, true));
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel)) {
			return;
		}
		if (this.tickCount % 10 == 0) {
			this.entityData.set(FEEDING, CorpseEaters.feeding(this));
		}
		if (this.curlTicks > 0 && --this.curlTicks == 0 && this.stage() == CURLED) {
			this.stage(ABOUT);
		}
		// (its stage isn't saved: one unloaded while under the floor comes back above it, and seen)
		if (this.stage() != UNDER && this.isInvisible() && !this.hasEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY)) {
			this.setInvisible(false);
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (this.under()) {
			return false;
		}
		if (this.stage() == CURLED) {
			amount *= CURLED_TAKES;
		}
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && this.isAlive() && amount >= CURL_AT && this.stage() == ABOUT) {
			this.stage(CURLED);
			this.curlTicks = CURL_TICKS;
			this.getNavigation().stop();
			this.playSound(SoundEvents.ARMADILLO_ROLL, 1.0F, 0.7F);
		}
		return hurt;
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		boolean hit = super.doHurtTarget(level, target);
		if (hit) {
			this.triggerAnim("action", "attack");
			if (this.heavy() && target instanceof LivingEntity bitten && CorpseEaters.GRAVE_ROT != null) {
				bitten.addEffect(new MobEffectInstance(CorpseEaters.GRAVE_ROT, ROT_TICKS, 0), this);
			}
		}
		return hit;
	}

	@Override
	public boolean isImmobile() {
		return super.isImmobile() || this.stage() == CURLED || this.stage() == DIVING || this.stage() == EMERGING;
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
		controllers.add(new AnimationController<BoneBurrower>("move", 4, test -> {
			BoneBurrower b = test.animatable();
			return switch (b.stage()) {
				case DIVING, UNDER -> test.setAndContinue(b.burrow);
				case EMERGING -> test.setAndContinue(b.emerge);
				case CURLED -> test.setAndContinue(b.curl);
				default -> test.setAndContinue(!test.isMoving() ? b.idle : b.isAggressive() ? b.run : b.walk);
			};
		}));
		controllers.add(new AnimationController<BoneBurrower>("action", test -> PlayState.STOP).triggerableAnim("attack", this.attack)
			.triggerableAnim("leap", this.leap));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return this.under() ? null : SoundEvents.SILVERFISH_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.SKELETON_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.SKELETON_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return super.getVoicePitch() * (this.heavy() ? 0.5F : 0.7F);
	}

	/** Whether it can dig into {@code state}: the cave floor's rock and earth, not ore, wood or anything made. */
	static boolean diggable(BlockState state) {
		return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(net.minecraft.world.level.block.Blocks.GRAVEL)
			|| state.is(net.minecraft.world.level.block.Blocks.TUFF);
	}

	private void grit(ServerLevel level, BlockPos at, int count) {
		BlockState floor = level.getBlockState(at.below());
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, floor), this.getX(), this.getY() + 0.1, this.getZ(), count, 0.4, 0.1, 0.4, 0.15);
		level.playSound(null, at, SoundEvents.GRAVEL_BREAK, SoundSource.HOSTILE, 1.0F, 0.7F);
	}

	/** Vanilla's leap with the model's own. */
	class Leap extends LeapAtTargetGoal {
		Leap() {
			super(BoneBurrower.this, LEAP_RISE);
		}

		@Override
		public boolean canUse() {
			return BoneBurrower.this.stage() == ABOUT && super.canUse();
		}

		@Override
		public void start() {
			super.start();
			BoneBurrower.this.triggerAnim("action", "leap");
		}
	}

	/** Into the floor a way off from its prey, under, and up beside them. */
	class Dive extends Goal {
		private int ticks;

		Dive() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			LivingEntity foe = BoneBurrower.this.getTarget();
			if (foe == null || !foe.isAlive() || BoneBurrower.this.stage() != ABOUT || !BoneBurrower.this.onGround()
				|| BoneBurrower.this.level().getGameTime() < BoneBurrower.this.diveReady) {
				return false;
			}
			double d = BoneBurrower.this.distanceToSqr(foe);
			return d >= DIVE_FROM * DIVE_FROM && d <= DIVE_TO * DIVE_TO && diggable(BoneBurrower.this.level().getBlockState(BoneBurrower.this.blockPosition().below()));
		}

		@Override
		public boolean canContinueToUse() {
			return BoneBurrower.this.stage() == DIVING || BoneBurrower.this.stage() == UNDER || BoneBurrower.this.stage() == EMERGING;
		}

		@Override
		public void start() {
			this.ticks = 0;
			BoneBurrower.this.getNavigation().stop();
			BoneBurrower.this.stage(DIVING);
		}

		@Override
		public void stop() {
			if (BoneBurrower.this.stage() != CURLED) {
				BoneBurrower.this.stage(ABOUT);
			}
			BoneBurrower.this.diveReady = BoneBurrower.this.level().getGameTime() + DIVE_COOLDOWN;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			if (!(BoneBurrower.this.level() instanceof ServerLevel level)) {
				return;
			}
			this.ticks++;
			switch (BoneBurrower.this.stage()) {
				case DIVING -> {
					if (this.ticks % 4 == 0) {
						BoneBurrower.this.grit(level, BoneBurrower.this.blockPosition(), 8);
					}
					if (this.ticks >= DIVE_TICKS) {
						this.ticks = 0;
						BoneBurrower.this.stage(UNDER);
					}
				}
				case UNDER -> {
					if (this.ticks % 10 == 0) {
						// the floor shifts where it goes
						level.playSound(null, BoneBurrower.this.blockPosition(), SoundEvents.GRAVEL_STEP, SoundSource.HOSTILE, 0.6F, 0.5F);
					}
					if (this.ticks >= UNDER_TICKS) {
						this.surface(level);
					}
				}
				case EMERGING -> {
					if (this.ticks >= EMERGE_TICKS) {
						BoneBurrower.this.stage(ABOUT);
					}
				}
				default -> {
				}
			}
		}

		/** Up beside its prey (or where it went down, with nowhere fit near them). */
		private void surface(ServerLevel level) {
			LivingEntity foe = BoneBurrower.this.getTarget();
			BlockPos up = null;
			if (foe != null && foe.isAlive()) {
				RandomSource random = BoneBurrower.this.random;
				for (int i = 0; i < 10 && up == null; i++) {
					double angle = random.nextDouble() * Math.PI * 2.0;
					int r = SURFACE_NEAR + random.nextInt(SURFACE_FAR - SURFACE_NEAR + 1);
					BlockPos at = CorpseEaters.groundNear(level, foe.blockPosition().offset((int) Math.round(Math.cos(angle) * r), 0, (int) Math.round(Math.sin(angle) * r)));
					if (at != null && diggable(level.getBlockState(at.below()))) {
						up = at;
					}
				}
			}
			if (up != null) {
				BoneBurrower.this.teleportTo(up.getX() + 0.5, up.getY(), up.getZ() + 0.5);
				if (foe != null) {
					BoneBurrower.this.getLookControl().setLookAt(foe, 180.0F, 30.0F);
				}
			}
			this.ticks = 0;
			BoneBurrower.this.stage(EMERGING);
			BoneBurrower.this.grit(level, BoneBurrower.this.blockPosition(), 24);
			level.playSound(null, BoneBurrower.this.blockPosition(), SoundEvents.ROOTED_DIRT_BREAK, SoundSource.HOSTILE, 1.2F, 0.6F);
		}
	}
}
