package com.jaymoskingdoms.monsters.corpse;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.PowersCompat;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnGroupData;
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
import org.jspecify.annotations.Nullable;

/**
 * A grave-gnawer (Hunter's Road 3, row B1), and with its own type the spined pack leader: a hunched, long-armed corpse-eater
 * that runs in packs after dark. Kitchen leads it to the dead (it is in Kitchen's scavengers tag) and it tears into a body a
 * limb at a time; a pack comes in from the dark where bodies have lain a while ({@link CorpseEaters}). It leaps at its prey
 * from a few blocks off (vanilla's leap, which Powers tells with a gold glint and makes unblockable); one hurt calls the rest
 * of its pack onto whoever did it, and the pack keeps close to its leader.
 *
 * <p><b>Knitting back.</b> Brought low ({@link #KNIT_AT} of its health) but not killed, it drops where it stands and wrenches
 * its bones back into place over {@link #KNIT_TICKS}, then gets up mended ({@link #KNIT_TO}). It won't if it is burning or
 * dusted with the hunters' stopper ({@link PowersCompat#unhealed}), fire or the dust during it stops it, and a blow while it
 * lies there can finish it. At most {@link #KNITS_MOST} times in its life.
 */
public class GraveGnawer extends Monster implements GeoEntity {
	// ---- tuning ----
	static final double HEALTH = 12.0, SPEED = 0.3, DAMAGE = 3.0, ARMOR = 0.0, FOLLOW = 32.0;
	static final double LEADER_HEALTH = 24.0, LEADER_DAMAGE = 4.0, LEADER_ARMOR = 3.0, LEADER_KNOCKBACK_RESIST = 0.2;
	/** Its leap: how high it throws itself (vanilla's leap, from up to its reach). */
	static final float LEAP_RISE = 0.4F;
	/** Hurt, it calls the pack within this far onto whoever hurt it; without a fight, it keeps within this far of its leader. */
	static final double CALL_REACH = 20.0, PACK_KEEP = 10.0, LEADER_SEEK = 32.0;
	/** Knitting back: below this share of its health, for this long (ticks), mended to this share, at most this often. */
	static final float KNIT_AT = 0.3F, KNIT_TO = 0.6F;
	static final int KNIT_TICKS = 70, KNITS_MOST = 2;

	static final EntityDataAccessor<Boolean> FEEDING = SynchedEntityData.defineId(GraveGnawer.class, EntityDataSerializers.BOOLEAN);
	static final EntityDataAccessor<Boolean> KNITTING = SynchedEntityData.defineId(GraveGnawer.class, EntityDataSerializers.BOOLEAN);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final RawAnimation idle, walk, run, feed, knit, attack, lunge, roar;
	private int knitTicks, knits;

	public GraveGnawer(EntityType<? extends GraveGnawer> type, Level level) {
		super(type, level);
		this.xpReward = this.leader() ? 14 : 6;
		String a = "animation." + (this.leader() ? "grave_gnawer_leader" : "grave_gnawer") + ".";
		this.idle = RawAnimation.begin().thenLoop(a + "idle");
		this.walk = RawAnimation.begin().thenLoop(a + "walk");
		this.run = RawAnimation.begin().thenLoop(a + "run");
		this.feed = RawAnimation.begin().thenLoop(a + "feed");
		this.knit = RawAnimation.begin().thenPlayAndHold(a + "knit_back");
		this.attack = RawAnimation.begin().thenPlay(a + "attack");
		this.lunge = RawAnimation.begin().thenPlay(a + "lunge");
		this.roar = RawAnimation.begin().thenPlay(a + (this.leader() ? "roar" : "attack"));
	}

	public static AttributeSupplier.Builder createAttributes(boolean leader) {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, leader ? LEADER_HEALTH : HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, leader ? LEADER_DAMAGE : DAMAGE).add(Attributes.ARMOR, leader ? LEADER_ARMOR : ARMOR)
			.add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.KNOCKBACK_RESISTANCE, leader ? LEADER_KNOCKBACK_RESIST : 0.0);
	}

	/** Out at night on open ground (the monsters' rules, under the sky). */
	public static boolean checkSpawn(EntityType<GraveGnawer> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (EntitySpawnReason.isSpawner(reason)) {
			return true;
		}
		return Monster.checkMonsterSpawnRules(type, level, reason, pos, random) && level.getLevel().isDarkOutside() && level.canSeeSky(pos);
	}

	/** The spined pack leader (its own type). */
	public boolean leader() {
		return this.getType() == CorpseEaters.GRAVE_GNAWER_LEADER;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(FEEDING, false);
		builder.define(KNITTING, false);
	}

	public boolean feeding() {
		return this.entityData.get(FEEDING);
	}

	public boolean knitting() {
		return this.entityData.get(KNITTING);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new LieKnitting());
		this.goalSelector.addGoal(2, new Lunge());
		this.goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.2, true));
		this.goalSelector.addGoal(5, new KeepToLeader());
		this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this, GraveGnawer.class).setAlertOthers());
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, AbstractVillager.class, true));
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
		@Nullable SpawnGroupData data) {
		SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, data);
		// a natural pack now and then has its leader with it
		if (reason == EntitySpawnReason.NATURAL && !this.leader() && data == null && this.random.nextFloat() < CorpseEaters.LEADER_CHANCE * 0.5F
			&& level instanceof ServerLevelAccessor server) {
			CorpseEaters.spawn(server.getLevel(), CorpseEaters.GRAVE_GNAWER_LEADER, this.blockPosition(), this.random);
		}
		return result;
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.tickCount % 10 == 0) {
			this.entityData.set(FEEDING, CorpseEaters.feeding(this));
		}
		if (this.knitTicks > 0) {
			// fire or the stopper's dust and the bones won't take
			if (this.isOnFire() || PowersCompat.unhealed(this)) {
				this.knitTicks = 0;
				this.entityData.set(KNITTING, false);
				return;
			}
			if (this.tickCount % 8 == 0) {
				level.playSound(null, this.blockPosition(), SoundEvents.SKELETON_STEP, this.getSoundSource(), 0.8F, 0.5F + this.random.nextFloat() * 0.3F);
				level.sendParticles(PowersCompat.blood(0x4A1A12, 1.0F), this.getX(), this.getY() + 0.2, this.getZ(), 3, 0.15, 0.1, 0.15, 0.0);
			}
			if (--this.knitTicks == 0) {
				this.entityData.set(KNITTING, false);
				this.setHealth(Math.max(this.getHealth(), this.getMaxHealth() * KNIT_TO));
				this.playSound(SoundEvents.ZOMBIE_INFECT, 1.0F, 0.6F);
			}
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && this.isAlive() && this.knitTicks == 0 && this.knits < KNITS_MOST && this.getHealth() <= this.getMaxHealth() * KNIT_AT
			&& !this.isOnFire() && !PowersCompat.unhealed(this) && !source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)) {
			this.knits++;
			this.knitTicks = KNIT_TICKS;
			this.entityData.set(KNITTING, true);
			this.getNavigation().stop();
			this.playSound(SoundEvents.SKELETON_HURT, 1.0F, 0.5F);
		}
		if (hurt && this.isAlive() && source.getEntity() instanceof LivingEntity by) {
			this.callPack(level, by);
		}
		return hurt;
	}

	/** The rest of its pack round it turn on {@code foe}. */
	private void callPack(ServerLevel level, LivingEntity foe) {
		for (GraveGnawer kin : level.getEntitiesOfClass(GraveGnawer.class, this.getBoundingBox().inflate(CALL_REACH), g -> g != this && g.isAlive())) {
			if (kin.getTarget() == null && !(foe instanceof GraveGnawer)) {
				kin.setTarget(foe);
			}
		}
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, net.minecraft.world.entity.Entity target) {
		boolean hit = super.doHurtTarget(level, target);
		if (hit) {
			this.triggerAnim("action", "attack");
		}
		return hit;
	}

	@Override
	public boolean isImmobile() {
		return super.isImmobile() || this.knitting();
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<GraveGnawer>("move", 4, test -> {
			GraveGnawer g = test.animatable();
			if (g.knitting()) {
				return test.setAndContinue(g.knit);
			}
			if (g.feeding()) {
				return test.setAndContinue(g.feed);
			}
			return test.setAndContinue(!test.isMoving() ? g.idle : g.isAggressive() ? g.run : g.walk);
		}));
		controllers.add(new AnimationController<GraveGnawer>("action", test -> PlayState.STOP).triggerableAnim("attack", this.attack)
			.triggerableAnim("lunge", this.lunge).triggerableAnim("roar", this.roar));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.HUSK_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.HUSK_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.HUSK_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return super.getVoicePitch() * (this.leader() ? 0.6F : 0.85F);
	}

	/** Vanilla's leap (told gold and made unblockable by Powers), with the model's lunge. */
	class Lunge extends LeapAtTargetGoal {
		Lunge() {
			super(GraveGnawer.this, LEAP_RISE);
		}

		@Override
		public void start() {
			super.start();
			GraveGnawer.this.triggerAnim("action", "lunge");
		}
	}

	/** Lying where it fell while its bones knit: it does nothing else. */
	class LieKnitting extends Goal {
		LieKnitting() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			return GraveGnawer.this.knitTicks > 0;
		}

		@Override
		public void start() {
			GraveGnawer.this.getNavigation().stop();
		}
	}

	/** With nothing to fight or eat, a pack gnawer keeps near its leader (a leader roars when it gathers them). */
	class KeepToLeader extends Goal {
		private @Nullable GraveGnawer leader;

		KeepToLeader() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			if (GraveGnawer.this.leader() || GraveGnawer.this.getTarget() != null || GraveGnawer.this.feeding() || GraveGnawer.this.tickCount % 20 != 0) {
				return false;
			}
			List<GraveGnawer> leaders = GraveGnawer.this.level().getEntitiesOfClass(GraveGnawer.class,
				GraveGnawer.this.getBoundingBox().inflate(LEADER_SEEK), g -> g.leader() && g.isAlive());
			this.leader = leaders.isEmpty() ? null : leaders.get(0);
			return this.leader != null && GraveGnawer.this.distanceToSqr(this.leader) > PACK_KEEP * PACK_KEEP;
		}

		@Override
		public boolean canContinueToUse() {
			return this.leader != null && this.leader.isAlive() && GraveGnawer.this.getTarget() == null
				&& GraveGnawer.this.distanceToSqr(this.leader) > PACK_KEEP * PACK_KEEP * 0.4;
		}

		@Override
		public void start() {
			if (this.leader != null) {
				GraveGnawer.this.getNavigation().moveTo(this.leader, 1.0);
				if (GraveGnawer.this.random.nextInt(4) == 0 && GraveGnawer.this.level() instanceof ServerLevel level) {
					this.leader.triggerAnim("action", "roar");
					level.sendParticles(ParticleTypes.SMOKE, this.leader.getX(), this.leader.getEyeY(), this.leader.getZ(), 4, 0.2, 0.1, 0.2, 0.01);
				}
			}
		}

		@Override
		public void tick() {
			if (this.leader != null && GraveGnawer.this.getNavigation().isDone()) {
				GraveGnawer.this.getNavigation().moveTo(this.leader, 1.0);
			}
		}
	}
}
