package com.jaymoskingdoms.monsters.corpse;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.Loaded;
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
import net.minecraft.world.entity.Entity;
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
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * A grave-gnawer (Hunter's Road 3, row B1), and with its own type the spined pack leader: a hunched, long-armed corpse-eater
 * that runs in packs after dark. Kitchen leads it to the dead (it is in Kitchen's scavengers tag) and it tears into a body a
 * limb at a time; a pack comes in from the dark where bodies have lain a while ({@link CorpseEaters}). It leaps at its prey
 * from a few blocks off (vanilla's leap, which Powers tells with a gold glint and makes unblockable); one hurt calls the rest
 * of its pack onto whoever did it, and the pack keeps close to its leader.
 *
 * <p><b>Knitting back.</b> Brought low ({@link #KNIT_AT} of its health) but not killed, it is knocked down and wrenches its
 * bones back into place while it lies, then gets up mended ({@link #KNIT_TO}). With Jaymo's Kitchen it goes down as a ragdoll,
 * thrown away from the blow with its limbs flailing, and mends once it has got up ({@link GnawerRagdoll}); without, it drops
 * where it stands for {@link #KNIT_TICKS}. It won't if it is burning or
 * dusted with the hunters' stopper ({@link PowersCompat#unhealed}), fire or the dust during it stops it, and a blow while it
 * lies there can finish it. At most {@link #KNITS_MOST} times in its life.
 */
public class GraveGnawer extends Monster implements GeoEntity {
	// ---- tuning ----
	static final double HEALTH = 10.0, SPEED = 0.3, DAMAGE = 2.5, ARMOR = 0.0, FOLLOW = 32.0;
	static final double LEADER_HEALTH = 20.0, LEADER_DAMAGE = 4.0, LEADER_ARMOR = 2.0;
	/** Its leap: how high it throws itself (vanilla's leap, from up to its reach). */
	static final float LEAP_RISE = 0.4F;
	/** Hurt, it calls the pack within this far onto whoever hurt it; without a fight, it keeps within this far of its leader. */
	static final double CALL_REACH = 20.0, PACK_KEEP = 10.0, LEADER_SEEK = 32.0;
	/** Guarding corpses: corpses within attraction range draw it to attack any living thing within guard range of them. */
	static final double CORPSE_ATTRACTION_RANGE = 32.0, CORPSE_GUARD_RANGE = 16.0, CORPSE_SMELL_RANGE = 40.0;
	/** Patrol legs around its nest (blocks), and how far past {@link CorpseEaters#PATROL_RADIUS} it breaks off to return. */
	static final int PATROL_STEP_MIN = 20, PATROL_STEP_MAX = 36, PATROL_LEASH = CorpseEaters.PATROL_RADIUS + 24;
	/** Knitting back: below this share of its health, for this long (ticks), mended to this share, at most this often. */
	static final float KNIT_AT = 0.3F, KNIT_TO = 0.6F;
	static final int KNIT_TICKS = 70, KNITS_MOST = 2;
	/**
	 * Knocked down as a ragdoll: thrown this fast away from the blow and up (blocks a tick); its limbs flung about this
	 * hard every other tick for the first {@link #FLAIL_TICKS}, weakening, then twitching till {@link #TWITCH_TICKS}; up and
	 * mended by {@link #DOWN_MOST} whatever.
	 */
	static final double KNOCK_FLAT = 0.45, KNOCK_LIFT = 0.35, FLAIL = 0.28, TWITCH = 0.09;
	static final int FLAIL_TICKS = 18, TWITCH_TICKS = 50, DOWN_MOST = 240;

	static final EntityDataAccessor<Boolean> FEEDING = SynchedEntityData.defineId(GraveGnawer.class, EntityDataSerializers.BOOLEAN);
	static final EntityDataAccessor<Boolean> KNITTING = SynchedEntityData.defineId(GraveGnawer.class, EntityDataSerializers.BOOLEAN);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final RawAnimation idle, walk, run, feed, knit, attack, lunge, roar;
	private int knitTicks, knits;
	/** Knocked down as Kitchen's ragdoll (not its own lying-down), and how long since. */
	private boolean ragdolled;
	private int downTicks;
	private @Nullable BlockPos nestPos;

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
			.add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.KNOCKBACK_RESISTANCE, leader ? 0.4 : 0.0);
	}

	/** Out at night on open ground within {@link CorpseEaters#PATROL_RADIUS} of a surface corpse nest. */
	public static boolean checkSpawn(EntityType<GraveGnawer> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (EntitySpawnReason.isSpawner(reason)) {
			return true;
		}
		return Monster.checkMonsterSpawnRules(type, level, reason, pos, random) && level.getLevel().isDarkOutside() && level.canSeeSky(pos)
			&& CorpseEaters.surfaceNestNear(level.getLevel(), pos, CorpseEaters.PATROL_RADIUS) != null;
	}

	/** The spined pack leader (its own type). */
	public boolean leader() {
		return this.getType() == CorpseEaters.GRAVE_GNAWER_LEADER;
	}

	/** The surface corpse nest this gnawer patrols around, or null if displaced/homeless. */
	public @Nullable BlockPos nest() {
		return this.nestPos;
	}

	/** Anchors this gnawer to patrol within {@link CorpseEaters#PATROL_RADIUS} of {@code pos}. */
	public void setNest(@Nullable BlockPos pos) {
		this.nestPos = pos == null ? null : pos.immutable();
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
		this.goalSelector.addGoal(6, new PatrolNestGoal());
		this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8) {
			@Override
			public boolean canUse() {
				return GraveGnawer.this.nestPos == null && super.canUse();
			}
		});
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this, GraveGnawer.class).setAlertOthers());
		this.targetSelector.addGoal(2, new CorpseGuardTargetGoal());
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, AbstractVillager.class, true));
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
		@Nullable SpawnGroupData data) {
		SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, data);
		if (this.nestPos == null) {
			this.setNest(CorpseEaters.surfaceNestNear(level.getLevel(), this.blockPosition(), CorpseEaters.PATROL_RADIUS));
		}
		return result;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		if (this.nestPos != null) {
			output.putLong("NestPos", this.nestPos.asLong());
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.nestPos = input.getLong("NestPos").map(BlockPos::of).orElse(null);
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
		if (this.tickCount % 100 == 0) {
			if (this.nestPos == null) {
				this.setNest(CorpseEaters.surfaceNestNear(level, this.blockPosition(), CorpseEaters.PATROL_RADIUS));
			} else if (Loaded.made(level, this.nestPos) && !level.getBlockState(this.nestPos).is(CorpseEaters.CORPSE_NEST)) {
				CorpseEaters.forgetNest(level, this.nestPos);
				this.nestPos = null;
			} else if (CorpseEaters.horizontalSqr(this.blockPosition(), this.nestPos) > (long) PATROL_LEASH * PATROL_LEASH) {
				// Strayed past its nest's 200-block territory: break off and return to patrol
				this.setTarget(null);
			}
		}
		if (this.knitTicks > 0) {
			// fire or the stopper's dust and the bones won't take
			if (this.isOnFire() || PowersCompat.unhealed(this)) {
				this.knitTicks = 0;
				this.ragdolled = false;
				this.entityData.set(KNITTING, false);
				return;
			}
			if (this.tickCount % 8 == 0) {
				level.playSound(null, this.blockPosition(), SoundEvents.SKELETON_STEP, this.getSoundSource(), 0.8F, 0.5F + this.random.nextFloat() * 0.3F);
				level.sendParticles(PowersCompat.blood(0x4A1A12, 1.0F), this.getX(), this.getY() + 0.4, this.getZ(), 3, 0.3, 0.2, 0.3, 0.0);
			}
			if (this.ragdolled) {
				// thrown down limp: it flails as it goes, twitches as the bones take, and mends once it has got up
				this.downTicks++;
				if (this.downTicks <= FLAIL_TICKS && this.downTicks % 2 == 0) {
					GnawerRagdoll.thrash(this, FLAIL * (1.0 - 0.6 * this.downTicks / FLAIL_TICKS));
				} else if (this.downTicks <= TWITCH_TICKS && this.downTicks % 8 == 4) {
					GnawerRagdoll.thrash(this, TWITCH);
				}
				if ((this.downTicks > 2 && !GnawerRagdoll.down(this)) || this.downTicks >= DOWN_MOST) {
					this.mend();
				}
			} else if (--this.knitTicks == 0) {
				this.mend();
			}
		}
	}

	/** Its bones knit: up, and back to {@link #KNIT_TO} of its health. */
	private void mend() {
		this.knitTicks = 0;
		this.ragdolled = false;
		this.entityData.set(KNITTING, false);
		this.setHealth(Math.max(this.getHealth(), this.getMaxHealth() * KNIT_TO));
		this.playSound(SoundEvents.ZOMBIE_INFECT, 1.0F, 0.6F);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && this.isAlive() && this.knitTicks == 0 && this.knits < KNITS_MOST && this.getHealth() <= this.getMaxHealth() * KNIT_AT
			&& !this.isOnFire() && !PowersCompat.unhealed(this) && !source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)) {
			this.knits++;
			this.knitTicks = KNIT_TICKS;
			this.getNavigation().stop();
			this.downTicks = 0;
			this.ragdolled = GnawerRagdoll.throwDown(this, source.getSourcePosition(), KNOCK_FLAT, KNOCK_LIFT);
			if (!this.ragdolled) {
				this.entityData.set(KNITTING, true);
			}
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

	/**
	 * Attacks any living creature (illagers, folk, monsters, beasts, players alike — never fellow gnawers) loitering around
	 * the corpses this gnawer is attracted to.
	 */
	class CorpseGuardTargetGoal extends NearestAttackableTargetGoal<LivingEntity> {
		private List<Entity> attractedCorpses = List.of();

		CorpseGuardTargetGoal() {
			super(GraveGnawer.this, LivingEntity.class, 5, true, false, null);
			this.targetConditions.selector((target, level) -> this.validAroundCorpse(target));
		}

		@Override
		protected void findTarget() {
			if (!KitchenCompat.corpsesExist() || !(GraveGnawer.this.level() instanceof ServerLevel level)) {
				this.target = null;
				return;
			}
			this.attractedCorpses = level.getEntities((Entity) null, GraveGnawer.this.getBoundingBox().inflate(CORPSE_ATTRACTION_RANGE),
				KitchenCompat::isFreeCorpse);
			if (this.attractedCorpses.isEmpty()) {
				this.target = null;
				return;
			}
			super.findTarget();
			this.attractedCorpses = List.of();
		}

		private boolean validAroundCorpse(LivingEntity candidate) {
			if (candidate instanceof GraveGnawer || candidate instanceof ArmorStand || candidate.isInvulnerable()) {
				return false;
			}
			if (candidate instanceof Player p && (p.isCreative() || p.isSpectator())) {
				return false;
			}
			double guardSqr = CORPSE_GUARD_RANGE * CORPSE_GUARD_RANGE;
			for (Entity corpse : this.attractedCorpses) {
				if (candidate.distanceToSqr(corpse) <= guardSqr) {
					return true;
				}
			}
			return false;
		}
	}

	/**
	 * Patrols the 200-block territory around its surface corpse nest: sweeps in steady legs inside {@link CorpseEaters#PATROL_RADIUS},
	 * pulls back in if it nears or crosses the border, and turns toward unburied corpses within smell range inside its territory.
	 */
	class PatrolNestGoal extends Goal {
		private @Nullable BlockPos waypoint;
		private double heading = Double.NaN;
		private int pauseTicks;

		PatrolNestGoal() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			if (GraveGnawer.this.nestPos == null || GraveGnawer.this.getTarget() != null || GraveGnawer.this.feeding() || GraveGnawer.this.knitting()) {
				return false;
			}
			if (this.pauseTicks > 0) {
				this.pauseTicks--;
				return false;
			}
			if (!(GraveGnawer.this.level() instanceof ServerLevel level)) {
				return false;
			}
			this.waypoint = pickWaypoint(level, GraveGnawer.this.nestPos);
			return this.waypoint != null;
		}

		@Override
		public boolean canContinueToUse() {
			return this.waypoint != null && GraveGnawer.this.nestPos != null && GraveGnawer.this.getTarget() == null
				&& !GraveGnawer.this.feeding() && !GraveGnawer.this.knitting() && !GraveGnawer.this.getNavigation().isDone();
		}

		@Override
		public void start() {
			if (this.waypoint != null) {
				GraveGnawer.this.getNavigation().moveTo(this.waypoint.getX() + 0.5, this.waypoint.getY(), this.waypoint.getZ() + 0.5, 0.9);
			}
		}

		@Override
		public void stop() {
			this.waypoint = null;
			this.pauseTicks = 20 + GraveGnawer.this.random.nextInt(40);
		}

		private @Nullable BlockPos pickWaypoint(ServerLevel level, BlockPos nest) {
			long radiusSqr = (long) CorpseEaters.PATROL_RADIUS * CorpseEaters.PATROL_RADIUS;
			BlockPos here = GraveGnawer.this.blockPosition();
			// Past the 200-block patrol edge: step straight back inside
			if (CorpseEaters.horizontalSqr(here, nest) > radiusSqr) {
				double back = Math.atan2(nest.getZ() - here.getZ(), nest.getX() - here.getX());
				this.heading = back;
				return stepAlong(level, here, back, PATROL_STEP_MAX);
			}
			// Drift toward an unburied corpse within smell range inside its territory
			if (KitchenCompat.corpsesExist()) {
				Entity nearest = null;
				double bestD = CORPSE_SMELL_RANGE * CORPSE_SMELL_RANGE;
				for (Entity corpse : level.getEntities((Entity) null, GraveGnawer.this.getBoundingBox().inflate(CORPSE_SMELL_RANGE),
					KitchenCompat::isFreeCorpse)) {
					if (CorpseEaters.horizontalSqr(corpse.blockPosition(), nest) > radiusSqr) {
						continue;
					}
					double d = corpse.distanceToSqr(GraveGnawer.this);
					if (d > 100.0 && d < bestD) {
						bestD = d;
						nearest = corpse;
					}
				}
				if (nearest != null) {
					double toward = Math.atan2(nearest.getZ() - here.getZ(), nearest.getX() - here.getX());
					this.heading = toward;
					BlockPos step = stepAlong(level, here, toward, Math.min(PATROL_STEP_MAX, (int) Math.sqrt(bestD)));
					if (step != null) {
						return step;
					}
				}
			}
			// Sweep steadily across the 200-block area around the nest
			if (Double.isNaN(this.heading)) {
				this.heading = GraveGnawer.this.random.nextDouble() * Math.PI * 2.0;
			}
			for (int tries = 0; tries < 6; tries++) {
				double candidateAngle = this.heading + (GraveGnawer.this.random.nextDouble() - 0.5) * 1.1;
				int dist = PATROL_STEP_MIN + GraveGnawer.this.random.nextInt(PATROL_STEP_MAX - PATROL_STEP_MIN + 1);
				int x = here.getX() + (int) Math.round(Math.cos(candidateAngle) * dist);
				int z = here.getZ() + (int) Math.round(Math.sin(candidateAngle) * dist);
				BlockPos target = new BlockPos(x, here.getY(), z);
				if (CorpseEaters.horizontalSqr(target, nest) > radiusSqr) {
					// Nearing the 200-block edge: steer back into the patrol zone
					this.heading = Math.atan2(nest.getZ() - here.getZ(), nest.getX() - here.getX())
						+ (GraveGnawer.this.random.nextDouble() - 0.5) * 1.2;
					continue;
				}
				BlockPos ground = CorpseEaters.groundNear(level, target);
				if (ground != null) {
					this.heading = candidateAngle;
					return ground;
				}
			}
			return null;
		}

		private @Nullable BlockPos stepAlong(ServerLevel level, BlockPos from, double angle, int dist) {
			int x = from.getX() + (int) Math.round(Math.cos(angle) * dist);
			int z = from.getZ() + (int) Math.round(Math.sin(angle) * dist);
			return CorpseEaters.groundNear(level, new BlockPos(x, from.getY(), z));
		}
	}
}
