package com.jaymoskingdoms.monsters.corpse;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.PowersCompat;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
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
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The grave-brute (Hunter's Road 3, row B6): a deep-cave miniboss, a great bone-plated corpse grown huge on the dead thrown
 * into the caves, walking with a band of the bloated dead ({@link BloatedDead}, set down with it). It hammers with its fists,
 * and a few blocks off it lowers its horned brow and paws the ground (a red glint and the incoming-blow cue: block it or get
 * out of its line), then charges in a straight line, breaking through softer stone in its way (as long as mob griefing is
 * on), and smashes what it meets. A charge into a wall it can't break stuns it a moment. It has a boss bar shown to those who
 * fight it ({@link com.jaymoskingdoms.bosses.BossBars}), and so counts as a great foe for the world tiers; it is never one of the
 * knowledge ladder's bosses.
 */
public class GraveBrute extends Monster implements GeoEntity {
	// ---- tuning ----
	static final double HEALTH = 160.0, SPEED = 0.22, DAMAGE = 12.0, ARMOR = 10.0, TOUGHNESS = 4.0, FOLLOW = 32.0;
	/** The charge: from this far (blocks), with this wind-up, running at most this long at this speed (blocks a tick). */
	static final double CHARGE_FROM = 5.0, CHARGE_TO = 18.0, CHARGE_SPEED = 0.55;
	static final int WINDUP_TICKS = 30, CHARGE_MOST = 40, CHARGE_COOLDOWN = 160, STUN_TICKS = 50;
	/** What the charge does to what it meets: harm, how hard it throws them, and the hardest block it goes through. */
	static final float CHARGE_DAMAGE = 18.0F;
	static final double CHARGE_THROW = 1.6, CHARGE_LIFT = 0.5;
	static final float HARDEST = 3.0F;
	/** Its band of bloated dead (at least and at most), set down round it when it spawns. */
	static final int BAND_MIN = 2, BAND_MAX = 4;

	static final EntityDataAccessor<Integer> STAGE = SynchedEntityData.defineId(GraveBrute.class, EntityDataSerializers.INT);
	/** Its stage: walking about, winding up, charging, stunned. */
	static final int ABOUT = 0, WINDUP = 1, CHARGE = 2, STUNNED = 3;

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.grave_brute.idle");
	static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.grave_brute.walk");
	static final RawAnimation RUN = RawAnimation.begin().thenLoop("animation.grave_brute.run");
	static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("animation.grave_brute.attack");
	static final RawAnimation SLAM = RawAnimation.begin().thenPlay("animation.grave_brute.slam");
	static final RawAnimation ROAR = RawAnimation.begin().thenPlay("animation.grave_brute.roar");
	static final RawAnimation WINDUP_ANIM = RawAnimation.begin().thenPlayAndHold("animation.grave_brute.charge_windup");
	static final RawAnimation CHARGE_ANIM = RawAnimation.begin().thenLoop("animation.grave_brute.charge");
	static final RawAnimation SMASH = RawAnimation.begin().thenPlay("animation.grave_brute.charge_smash");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private @Nullable ServerBossEvent bar;
	private long chargeReady;
	private boolean roared;

	public GraveBrute(EntityType<? extends GraveBrute> type, Level level) {
		super(type, level);
		this.xpReward = 60;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.ARMOR, ARMOR).add(Attributes.ARMOR_TOUGHNESS, TOUGHNESS)
			.add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.STEP_HEIGHT, 1.0);
	}

	/** Deep under the hills, in the dark, and only one in a wide stretch of them. */
	public static boolean checkSpawn(EntityType<GraveBrute> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (EntitySpawnReason.isSpawner(reason)) {
			return true;
		}
		return pos.getY() < CorpseEaters.DEEP_TOP && !level.canSeeSky(pos) && Monster.checkMonsterSpawnRules(type, level, reason, pos, random)
			&& level.getEntitiesOfClass(GraveBrute.class, new net.minecraft.world.phys.AABB(pos).inflate(96.0), Entity::isAlive).isEmpty();
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STAGE, ABOUT);
	}

	public int stage() {
		return this.entityData.get(STAGE);
	}

	private void stage(int stage) {
		this.entityData.set(STAGE, stage);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new Charge());
		this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, true));
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.6));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, AbstractVillager.class, true));
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
		@Nullable SpawnGroupData data) {
		SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, data);
		if (reason != EntitySpawnReason.SPAWN_ITEM_USE && reason != EntitySpawnReason.COMMAND) {
			int band = BAND_MIN + this.random.nextInt(BAND_MAX - BAND_MIN + 1);
			for (int i = 0; i < band; i++) {
				BlockPos at = CorpseEaters.groundNear(level.getLevel(), this.blockPosition().offset(this.random.nextInt(7) - 3, 0, this.random.nextInt(7) - 3));
				if (at != null) {
					CorpseEaters.spawn(level.getLevel(), this.random.nextInt(3) == 0 ? CorpseEaters.BLOATED_DEAD_SPINED : CorpseEaters.BLOATED_DEAD, at, this.random);
				}
			}
		}
		return result;
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		LivingEntity target = this.getTarget();
		if (target != null && !this.roared) {
			this.roared = true;
			this.triggerAnim("action", "roar");
			this.playSound(SoundEvents.RAVAGER_ROAR, 2.0F, 0.6F);
		} else if (target == null) {
			this.roared = false;
		}
		if (this.tickCount % 10 == 0) {
			if (this.bar == null) {
				this.bar = new ServerBossEvent(this.getUUID(), this.getDisplayName(), BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.NOTCHED_10);
			}
			this.bar.setProgress(this.getHealth() / this.getMaxHealth());
			com.jaymoskingdoms.bosses.BossBars.show(level, this, this.bar);
		}
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		boolean hit = super.doHurtTarget(level, target);
		if (hit) {
			this.triggerAnim("action", this.random.nextInt(3) == 0 ? "slam" : "attack");
		}
		return hit;
	}

	@Override
	public boolean isImmobile() {
		return super.isImmobile() || this.stage() == STUNNED || this.stage() == WINDUP;
	}

	@Override
	public void remove(RemovalReason reason) {
		if (this.bar != null) {
			this.bar.removeAllPlayers();
			this.bar = null;
		}
		super.remove(reason);
	}

	@Override
	public void die(DamageSource source) {
		if (this.bar != null) {
			this.bar.removeAllPlayers();
			this.bar = null;
		}
		super.die(source);
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<GraveBrute>("move", 4, test -> {
			GraveBrute b = test.animatable();
			return switch (b.stage()) {
				case WINDUP -> test.setAndContinue(WINDUP_ANIM);
				case CHARGE -> test.setAndContinue(CHARGE_ANIM);
				case STUNNED -> test.setAndContinue(IDLE);
				default -> test.setAndContinue(!test.isMoving() ? IDLE : b.isAggressive() ? RUN : WALK);
			};
		}));
		controllers.add(new AnimationController<GraveBrute>("action", test -> PlayState.STOP).triggerableAnim("attack", ATTACK)
			.triggerableAnim("slam", SLAM).triggerableAnim("roar", ROAR).triggerableAnim("smash", SMASH));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.RAVAGER_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.RAVAGER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.RAVAGER_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return super.getVoicePitch() * 0.7F;
	}

	/** The charge: wind-up with a red glint, then a straight run through what it can break, and a smash at the end. */
	class Charge extends Goal {
		private int ticks;
		private Vec3 line = Vec3.ZERO;
		private final Set<Integer> struck = new HashSet<>();

		Charge() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			LivingEntity foe = GraveBrute.this.getTarget();
			if (foe == null || !foe.isAlive() || GraveBrute.this.level().getGameTime() < GraveBrute.this.chargeReady || !GraveBrute.this.onGround()) {
				return false;
			}
			double d = GraveBrute.this.distanceToSqr(foe);
			return d >= CHARGE_FROM * CHARGE_FROM && d <= CHARGE_TO * CHARGE_TO && GraveBrute.this.hasLineOfSight(foe)
				&& Math.abs(foe.getY() - GraveBrute.this.getY()) < 3.0;
		}

		@Override
		public boolean canContinueToUse() {
			return GraveBrute.this.stage() != ABOUT;
		}

		@Override
		public void start() {
			this.ticks = 0;
			this.struck.clear();
			GraveBrute.this.getNavigation().stop();
			GraveBrute.this.stage(WINDUP);
			GraveBrute.this.playSound(SoundEvents.RAVAGER_STEP, 1.5F, 0.5F);
			if (GraveBrute.this.level() instanceof ServerLevel level) {
				PowersCompat.tellGlint(level, GraveBrute.this.getEyePosition(), true, WINDUP_TICKS, GraveBrute.this);
				if (GraveBrute.this.getTarget() != null) {
					PowersCompat.tellIncoming(GraveBrute.this, GraveBrute.this.getTarget(), WINDUP_TICKS, true);
				}
			}
		}

		@Override
		public void stop() {
			GraveBrute.this.stage(ABOUT);
			GraveBrute.this.chargeReady = GraveBrute.this.level().getGameTime() + CHARGE_COOLDOWN;
			GraveBrute.this.setDeltaMovement(Vec3.ZERO);
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			if (!(GraveBrute.this.level() instanceof ServerLevel level)) {
				return;
			}
			this.ticks++;
			switch (GraveBrute.this.stage()) {
				case WINDUP -> this.windUp(level);
				case CHARGE -> this.run(level);
				case STUNNED -> {
					if (this.ticks >= STUN_TICKS) {
						GraveBrute.this.stage(ABOUT);
					}
				}
				default -> {
				}
			}
		}

		private void windUp(ServerLevel level) {
			LivingEntity foe = GraveBrute.this.getTarget();
			if (foe != null) {
				GraveBrute.this.getLookControl().setLookAt(foe, 30.0F, 30.0F);
				Vec3 to = foe.position().subtract(GraveBrute.this.position());
				this.line = new Vec3(to.x, 0.0, to.z).normalize();
				GraveBrute.this.setYRot((float) (Mth.atan2(this.line.z, this.line.x) * Mth.RAD_TO_DEG) - 90.0F);
				GraveBrute.this.yBodyRot = GraveBrute.this.getYRot();
			}
			if (this.ticks % 8 == 0) {
				BlockState under = level.getBlockState(GraveBrute.this.blockPosition().below());
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), GraveBrute.this.getX(), GraveBrute.this.getY() + 0.1,
					GraveBrute.this.getZ(), 10, 0.6, 0.05, 0.6, 0.1);
				GraveBrute.this.playSound(SoundEvents.RAVAGER_STEP, 1.2F, 0.6F);
			}
			if (this.ticks >= WINDUP_TICKS) {
				this.ticks = 0;
				GraveBrute.this.stage(CHARGE);
				GraveBrute.this.playSound(SoundEvents.RAVAGER_ROAR, 2.0F, 0.8F);
			}
		}

		private void run(ServerLevel level) {
			if (this.line.lengthSqr() < 1.0e-4) {
				GraveBrute.this.stage(ABOUT);
				return;
			}
			GraveBrute.this.setDeltaMovement(this.line.x * CHARGE_SPEED, GraveBrute.this.getDeltaMovement().y, this.line.z * CHARGE_SPEED);
			GraveBrute.this.yBodyRot = GraveBrute.this.getYRot();
			// what it meets is struck once and thrown
			GraveBrute.this.addTag(MobCombat.UNPARRYABLE_TAG);
			try {
				for (LivingEntity hit : level.getEntitiesOfClass(LivingEntity.class, GraveBrute.this.getBoundingBox().inflate(0.6),
					e -> e != GraveBrute.this && e.isAlive() && !(e instanceof BloatedDead) && CorpseEaters.prey(e))) {
					if (this.struck.add(hit.getId()) && hit.hurtServer(level, GraveBrute.this.damageSources().mobAttack(GraveBrute.this), CHARGE_DAMAGE)) {
						hit.setDeltaMovement(hit.getDeltaMovement().add(this.line.x * CHARGE_THROW, CHARGE_LIFT, this.line.z * CHARGE_THROW));
						hit.syncVelocity = true;
						GraveBrute.this.triggerAnim("action", "smash");
						level.playSound(null, hit.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.0F, 0.5F);
					}
				}
			} finally {
				GraveBrute.this.removeTag(MobCombat.UNPARRYABLE_TAG);
			}
			boolean ranOut = this.ticks >= CHARGE_MOST;
			if (!this.breakThrough(level) || ranOut) {
				// a run that ends against a wall it can't break leaves it stunned; one that just runs out, not
				this.ticks = 0;
				GraveBrute.this.stage(ranOut ? ABOUT : STUNNED);
				GraveBrute.this.triggerAnim("action", "smash");
				level.playSound(null, GraveBrute.this.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 0.8F, 0.6F);
			}
		}

		/** The blocks in front of it at its height go if they're soft enough; false if it has run into something that stops it. */
		private boolean breakThrough(ServerLevel level) {
			Vec3 front = GraveBrute.this.position().add(this.line.scale(GraveBrute.this.getBbWidth() * 0.5 + 0.6));
			boolean griefing = level.getGameRules().get(GameRules.MOB_GRIEFING);
			boolean blocked = false;
			for (int dy = 0; dy < Math.ceil(GraveBrute.this.getBbHeight()); dy++) {
				for (int side = -1; side <= 1; side++) {
					BlockPos at = BlockPos.containing(front.x + this.line.z * side * 0.7, GraveBrute.this.getY() + dy + 0.1, front.z - this.line.x * side * 0.7);
					BlockState state = level.getBlockState(at);
					if (state.isAir() || state.getCollisionShape(level, at).isEmpty()) {
						continue;
					}
					float hardness = state.getDestroySpeed(level, at);
					if (griefing && dy > 0 && hardness >= 0.0F && hardness <= HARDEST && !state.hasBlockEntity()) {
						level.destroyBlock(at, true, GraveBrute.this);
					} else if (dy > 0) {
						blocked = true;
					}
				}
			}
			return !blocked;
		}
	}
}
