package com.jaymoskingdoms.monsters.frost;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.bosses.BossBars;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.PowersCompat;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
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
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The frost giant (Hunter's Road 5, row C4): the lord of an ice cave high in the mountains over a frozen pass
 * ({@link com.jaymoskingdoms.monsters.FrostArenas}), a stooped hulk in a white pelt with antlers of ice and an anchor on a chain. It is
 * not the Arctic Giant of the Aether's remnants (no aura, no stomping stride, no breath): it fights with the anchor and its
 * legs.
 * <ul>
 * <li><b>Swing</b>: the anchor round in a wide arc at its reach, a yellow glint first (blockable).</li>
 * <li><b>Slam</b>: the anchor over its head into the ground, a red glint first: unblockable, and a ring of shock out from
 * it that throws and slows.</li>
 * <li><b>Hook</b>: the anchor cast out along its look and hauled back with whoever it caught on the chain, dragged to its feet.</li>
 * <li><b>Charge</b>: a red glint, then a straight run through soft snow and ice (as long as mob griefing is on), throwing
 * what it meets.</li>
 * <li><b>Leap</b>: it crouches, then jumps at its foe from afar and lands with a shock ring.</li>
 * <li><b>Snow rage</b>: while it snows over it, it roars once and goes faster, hits harder and starts its moves sooner,
 * until the snow stops.</li>
 * </ul>
 * It has a boss bar shown to those who fight it ({@link BossBars}) and so counts as a great foe for the world tiers; it is
 * never one of the knowledge ladder's bosses. It drops the frost anchor now and then ({@link FrostAnchorItem}).
 */
public class FrostGiant extends Monster implements GeoEntity {
	// ---- tuning ----
	static final double HEALTH = 420.0, SPEED = 0.23, DAMAGE = 16.0, ARMOR = 10.0, TOUGHNESS = 4.0, FOLLOW = 40.0;
	/** The swing: its reach (blocks), the arc it covers (degrees either side of its facing), and the harm. */
	static final double SWING_REACH = 6.5, SWING_ARC = 70.0;
	static final float SWING_DAMAGE = 20.0F;
	/** The slam: the ring's radius (blocks), the harm, how high it throws, and how long it slows (ticks). */
	static final double SLAM_RADIUS = 5.5, SLAM_LIFT = 0.7;
	static final float SLAM_DAMAGE = 24.0F;
	static final int SLAM_SLOW_TICKS = 100;
	/** The hook: how far it reaches (blocks), how wide the chain is, what it does, and how hard it drags. */
	static final double HOOK_RANGE = 20.0, HOOK_WIDTH = 1.4, HOOK_PULL = 1.7, HOOK_LIFT = 0.45;
	static final float HOOK_DAMAGE = 14.0F;
	/** The charge: from this far (blocks), the wind-up and the run (ticks), its speed (blocks a tick), harm and throw. */
	static final double CHARGE_FROM = 6.0, CHARGE_TO = 18.0, CHARGE_SPEED = 0.6, CHARGE_THROW = 1.7, CHARGE_LIFT = 0.5;
	static final int CHARGE_WIND = 26, CHARGE_MOST = 36;
	static final float CHARGE_DAMAGE = 22.0F, HARDEST = 2.0F;
	/** The leap: from this far (blocks), the crouch (ticks), the most it stays up, how far it flies (blocks a tick), the shock on landing. */
	static final double LEAP_FROM = 7.0, LEAP_TO = 16.0, LEAP_RISE = 0.9, LEAP_REACH_PER_BLOCK = 0.075, LEAP_SPEED_MOST = 1.3, LAND_RADIUS = 5.0;
	static final int LEAP_WIND = 14, LEAP_MOST = 50, LEAP_UP_AT_LEAST = 6;
	static final float LAND_DAMAGE = 20.0F;
	/** Between moves (ticks): after a melee one, and after a long one; the share of that in snow rage. */
	static final int MELEE_GAP = 25, LONG_GAP = 90;
	static final float RAGE_GAP = 0.6F;
	/** Moves' lengths (ticks) and the tick of each blow in them (the model's keyframes). */
	static final int SWING_TICKS = 48, SWING_HIT = 22, SLAM_TICKS = 52, SLAM_HIT = 24, THROW_TICKS = 30, THROW_LET_GO = 21, HAUL_TICKS = 32, HAUL_PULL = 20;
	static final int LAND_TICKS = 24, ROAR_TICKS = 56;
	/** In snow rage: its speed and blows are this much more. */
	static final double RAGE_SPEED = 0.25, RAGE_DAMAGE = 0.4;

	static final EntityDataAccessor<Integer> STAGE = SynchedEntityData.defineId(FrostGiant.class, EntityDataSerializers.INT);
	static final EntityDataAccessor<Boolean> RAGING = SynchedEntityData.defineId(FrostGiant.class, EntityDataSerializers.BOOLEAN);
	/** Its stage: about, each move, landing and the roar. */
	static final int ABOUT = 0, SWING = 1, SLAM = 2, THROW = 3, HAUL = 4, CHARGE_UP = 5, CHARGING = 6, LEAP_UP = 7, LEAPING = 8, LANDING = 9, ROAR = 10;

	private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.frost_giant.idle"),
		WALK = RawAnimation.begin().thenLoop("animation.frost_giant.walk"), RUN = RawAnimation.begin().thenLoop("animation.frost_giant.run"),
		RAGE_IDLE = RawAnimation.begin().thenLoop("animation.frost_giant.rage_idle"),
		SWING_ANIM = RawAnimation.begin().thenPlay("animation.frost_giant.anchor_swing"),
		SLAM_ANIM = RawAnimation.begin().thenPlay("animation.frost_giant.anchor_slam"),
		THROW_ANIM = RawAnimation.begin().thenPlayAndHold("animation.frost_giant.anchor_throw"),
		HAUL_ANIM = RawAnimation.begin().thenPlay("animation.frost_giant.anchor_haul"),
		CHARGE_ANIM = RawAnimation.begin().thenLoop("animation.frost_giant.charge"),
		LEAP_ANIM = RawAnimation.begin().thenPlayAndHold("animation.frost_giant.leap"),
		LAND_ANIM = RawAnimation.begin().thenPlay("animation.frost_giant.land"),
		ROAR_ANIM = RawAnimation.begin().thenPlay("animation.frost_giant.snow_rage");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private @Nullable ServerBossEvent bar;
	private long nextMove;

	public FrostGiant(EntityType<? extends FrostGiant> type, Level level) {
		super(type, level);
		this.xpReward = 150;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.ARMOR, ARMOR).add(Attributes.ARMOR_TOUGHNESS, TOUGHNESS)
			.add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.STEP_HEIGHT, 1.5);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STAGE, ABOUT);
		builder.define(RAGING, false);
	}

	public int stage() {
		return this.entityData.get(STAGE);
	}

	private void stage(int stage) {
		this.entityData.set(STAGE, stage);
	}

	public boolean raging() {
		return this.entityData.get(RAGING);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new Moves());
		this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, true));
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.6));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, AbstractVillager.class, true));
	}

	/** Snowing over it: weather, in a biome cold enough for snow (it is a storm over the mountain, in its cave or out of it). */
	boolean snowing(ServerLevel level) {
		BlockPos at = this.blockPosition();
		return level.isRaining() && level.getBiome(at).value().coldEnoughToSnow(at, level.getSeaLevel());
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.tickCount % 20 == 0) {
			boolean snow = this.snowing(level);
			if (snow != this.raging()) {
				this.rage(snow);
			}
		}
		if (this.tickCount % 10 == 0) {
			if (this.bar == null) {
				this.bar = new ServerBossEvent(this.getUUID(), this.getDisplayName(), BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.NOTCHED_12);
			}
			this.bar.setProgress(this.getHealth() / this.getMaxHealth());
			BossBars.show(level, this, this.bar);
		}
	}

	/** Snow rage begins (it roars first) or ends. */
	private void rage(boolean on) {
		this.entityData.set(RAGING, on);
		this.rageModifier(Attributes.MOVEMENT_SPEED, "snow_rage_speed", RAGE_SPEED, on);
		this.rageModifier(Attributes.ATTACK_DAMAGE, "snow_rage_damage", RAGE_DAMAGE, on);
		if (on && this.stage() == ABOUT) {
			this.stage(ROAR);
			this.getNavigation().stop();
			this.playSound(SoundEvents.RAVAGER_ROAR, 3.0F, 0.5F);
		}
	}

	private void rageModifier(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, String id, double amount, boolean on) {
		AttributeInstance instance = this.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		if (on) {
			instance.addOrReplacePermanentModifier(new AttributeModifier(JaymosKingdoms.id(id), amount, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		} else {
			instance.removeModifier(JaymosKingdoms.id(id));
		}
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public boolean isImmobile() {
		int s = this.stage();
		return super.isImmobile() || s == SWING || s == SLAM || s == THROW || s == HAUL || s == CHARGE_UP || s == LEAP_UP || s == LANDING || s == ROAR;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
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
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<FrostGiant>("move", 4, test -> {
			FrostGiant g = test.animatable();
			return switch (g.stage()) {
				case SWING -> test.setAndContinue(SWING_ANIM);
				case SLAM -> test.setAndContinue(SLAM_ANIM);
				case THROW -> test.setAndContinue(THROW_ANIM);
				case HAUL -> test.setAndContinue(HAUL_ANIM);
				case CHARGE_UP, LEAP_UP, LEAPING -> test.setAndContinue(LEAP_ANIM);
				case CHARGING -> test.setAndContinue(CHARGE_ANIM);
				case LANDING -> test.setAndContinue(LAND_ANIM);
				case ROAR -> test.setAndContinue(ROAR_ANIM);
				default -> test.setAndContinue(!test.isMoving() ? (g.raging() ? RAGE_IDLE : IDLE) : g.isAggressive() ? RUN : WALK);
			};
		}));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.POLAR_BEAR_AMBIENT;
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
		return super.getVoicePitch() * 0.5F;
	}

	/** Whether the giant's moves fall on {@code e}: anyone alive who is not its own kind and not a player who cannot be hurt. */
	boolean prey(LivingEntity e) {
		return e != this && e.isAlive() && !(e instanceof FrostGiant) && !(e instanceof Player p && (p.isSpectator() || p.isCreative()));
	}

	/** Everyone in {@code radius} of the giant within {@code arc} degrees of its facing (360 for all round), hurt and thrown. */
	private void sweep(ServerLevel level, double radius, double arc, float damage, double throwBy, double lift, boolean heavy, int slowTicks) {
		Vec3 facing = Vec3.directionFromRotation(0.0F, this.yBodyRot);
		if (heavy) {
			this.addTag(MobCombat.UNPARRYABLE_TAG);
		}
		try {
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(radius, 2.0, radius), this::prey)) {
				Vec3 to = e.position().subtract(this.position());
				double flat = Math.sqrt(to.x * to.x + to.z * to.z);
				if (flat > radius + e.getBbWidth() * 0.5 || arc < 360.0 && flat > 1.0E-3 && Math.toDegrees(Math.acos(Mth.clamp((to.x * facing.x + to.z * facing.z) / flat, -1.0, 1.0))) > arc) {
					continue;
				}
				if (e.hurtServer(level, this.damageSources().mobAttack(this), damage)) {
					Vec3 away = flat > 1.0E-3 ? new Vec3(to.x / flat, 0.0, to.z / flat) : facing;
					e.setDeltaMovement(e.getDeltaMovement().add(away.x * throwBy, lift, away.z * throwBy));
					e.syncVelocity = true;
					if (slowTicks > 0) {
						e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, slowTicks, 1), this);
					}
				}
			}
		} finally {
			if (heavy) {
				this.removeTag(MobCombat.UNPARRYABLE_TAG);
			}
		}
	}

	/** Snow and ground thrown up in a ring of {@code radius} round the giant's feet. */
	private void shock(ServerLevel level, double radius) {
		BlockState under = level.getBlockState(this.blockPosition().below());
		for (int i = 0; i < 24; i++) {
			double angle = i * Math.PI * 2.0 / 24;
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), this.getX() + Math.cos(angle) * radius * 0.8, this.getY() + 0.1,
				this.getZ() + Math.sin(angle) * radius * 0.8, 3, 0.2, 0.1, 0.2, 0.2);
		}
		level.sendParticles(ParticleTypes.SNOWFLAKE, this.getX(), this.getY() + 0.5, this.getZ(), 40, radius * 0.5, 0.3, radius * 0.5, 0.15);
		level.playSound(null, this.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.0F, 0.6F);
	}

	/** The moves, one at a time: it picks by how far its foe is, and each plays out as its model does. */
	class Moves extends Goal {
		private int ticks, move;
		private Vec3 line = Vec3.ZERO;
		private final Set<Integer> struck = new HashSet<>();
		private @Nullable LivingEntity hooked;

		Moves() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			LivingEntity foe = FrostGiant.this.getTarget();
			if (foe == null || !foe.isAlive() || FrostGiant.this.stage() != ABOUT || !FrostGiant.this.onGround()
				|| FrostGiant.this.level().getGameTime() < FrostGiant.this.nextMove) {
				return false;
			}
			this.move = this.pick(foe);
			return this.move != 0;
		}

		/** One of the moves that suits how far {@code foe} is (weighted), or 0 for none. */
		private int pick(LivingEntity foe) {
			double d = FrostGiant.this.distanceTo(foe), dy = Math.abs(foe.getY() - FrostGiant.this.getY());
			boolean sight = FrostGiant.this.hasLineOfSight(foe);
			List<Integer> options = new ArrayList<>();
			if (d <= SWING_REACH) {
				options.add(SWING);
				options.add(SWING);
				options.add(SWING);
				options.add(SLAM);
				options.add(SLAM);
			}
			if (sight && d >= 8.0 && d <= HOOK_RANGE) {
				options.add(THROW);
				options.add(THROW);
			}
			if (sight && d >= CHARGE_FROM && d <= CHARGE_TO && dy < 3.0) {
				options.add(CHARGE_UP);
				options.add(CHARGE_UP);
				options.add(CHARGE_UP);
			}
			if (d >= LEAP_FROM && d <= LEAP_TO) {
				options.add(LEAP_UP);
				options.add(LEAP_UP);
			}
			return options.isEmpty() ? 0 : options.get(FrostGiant.this.random.nextInt(options.size()));
		}

		@Override
		public boolean canContinueToUse() {
			return FrostGiant.this.stage() != ABOUT;
		}

		@Override
		public void start() {
			this.ticks = 0;
			this.struck.clear();
			this.hooked = null;
			FrostGiant.this.getNavigation().stop();
			FrostGiant.this.stage(this.move);
			if (FrostGiant.this.level() instanceof ServerLevel level) {
				LivingEntity foe = FrostGiant.this.getTarget();
				// yellow for what can be blocked, red for what cannot
				boolean heavy = this.move == SLAM || this.move == CHARGE_UP || this.move == LEAP_UP;
				int tell = switch (this.move) {
					case SWING -> SWING_HIT;
					case SLAM -> SLAM_HIT;
					case THROW -> THROW_LET_GO;
					case CHARGE_UP -> CHARGE_WIND;
					default -> LEAP_WIND;
				};
				PowersCompat.tellGlint(level, FrostGiant.this.getEyePosition(), heavy, tell, FrostGiant.this);
				if (foe != null) {
					PowersCompat.tellIncoming(FrostGiant.this, foe, tell, heavy);
				}
				FrostGiant.this.playSound(SoundEvents.CHAIN_PLACE, 2.0F, 0.5F);
			}
		}

		@Override
		public void stop() {
			FrostGiant.this.stage(ABOUT);
			boolean longMove = this.move == THROW || this.move == CHARGE_UP || this.move == LEAP_UP;
			int gap = longMove ? LONG_GAP : MELEE_GAP;
			FrostGiant.this.nextMove = FrostGiant.this.level().getGameTime() + (int) (gap * (FrostGiant.this.raging() ? RAGE_GAP : 1.0F));
			FrostGiant.this.setDeltaMovement(FrostGiant.this.getDeltaMovement().multiply(0.0, 1.0, 0.0));
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			if (!(FrostGiant.this.level() instanceof ServerLevel level)) {
				return;
			}
			this.ticks++;
			LivingEntity foe = FrostGiant.this.getTarget();
			int stage = FrostGiant.this.stage();
			if (foe != null && (stage == SWING || stage == SLAM || stage == THROW || stage == CHARGE_UP || stage == LEAP_UP) && this.ticks < 20) {
				FrostGiant.this.getLookControl().setLookAt(foe, 40.0F, 40.0F);
			}
			switch (stage) {
				case SWING -> {
					if (this.ticks == SWING_HIT) {
						FrostGiant.this.sweep(level, SWING_REACH, SWING_ARC, SWING_DAMAGE, 1.2, 0.35, false, 0);
						level.sendParticles(ParticleTypes.SWEEP_ATTACK, FrostGiant.this.getX(), FrostGiant.this.getY(0.4), FrostGiant.this.getZ(), 4, 2.0, 0.3, 2.0, 0.0);
						FrostGiant.this.playSound(SoundEvents.CHAIN_HIT, 2.0F, 0.6F);
					}
					if (this.ticks >= SWING_TICKS) {
						FrostGiant.this.stage(ABOUT);
					}
				}
				case SLAM -> {
					if (this.ticks == SLAM_HIT) {
						FrostGiant.this.sweep(level, SLAM_RADIUS, 360.0, SLAM_DAMAGE, 1.3, SLAM_LIFT, true, SLAM_SLOW_TICKS);
						FrostGiant.this.shock(level, SLAM_RADIUS);
					}
					if (this.ticks >= SLAM_TICKS) {
						FrostGiant.this.stage(ABOUT);
					}
				}
				case THROW -> {
					if (this.ticks == THROW_LET_GO) {
						this.hooked = this.cast(level);
					}
					if (this.ticks >= THROW_TICKS) {
						this.ticks = 0;
						FrostGiant.this.stage(HAUL);
					}
				}
				case HAUL -> {
					if (this.ticks == HAUL_PULL && this.hooked != null && this.hooked.isAlive()) {
						Vec3 in = FrostGiant.this.position().subtract(this.hooked.position());
						Vec3 flat = new Vec3(in.x, 0.0, in.z);
						Vec3 pull = flat.lengthSqr() > 1.0E-4 ? flat.normalize().scale(HOOK_PULL) : Vec3.ZERO;
						this.hooked.setDeltaMovement(pull.x, HOOK_LIFT, pull.z);
						this.hooked.syncVelocity = true;
						FrostGiant.this.playSound(SoundEvents.CHAIN_BREAK, 2.0F, 0.6F);
					}
					if (this.ticks >= HAUL_TICKS) {
						FrostGiant.this.stage(ABOUT);
					}
				}
				case CHARGE_UP -> this.chargeWindUp(foe);
				case CHARGING -> this.charge(level);
				case LEAP_UP -> {
					if (foe != null) {
						FrostGiant.this.getLookControl().setLookAt(foe, 40.0F, 40.0F);
					}
					if (this.ticks >= LEAP_WIND) {
						this.launch(foe);
					}
				}
				case LEAPING -> {
					if (this.ticks >= LEAP_UP_AT_LEAST && FrostGiant.this.onGround() || this.ticks >= LEAP_MOST) {
						FrostGiant.this.sweep(level, LAND_RADIUS, 360.0, LAND_DAMAGE, 1.2, 0.55, true, 40);
						FrostGiant.this.shock(level, LAND_RADIUS);
						this.land();
					}
				}
				case LANDING -> {
					if (this.ticks >= LAND_TICKS) {
						FrostGiant.this.stage(ABOUT);
					}
				}
				default -> {
				}
			}
		}

		private void land() {
			this.ticks = 0;
			FrostGiant.this.stage(LANDING);
		}

		/** The anchor cast along its look: the first of the prey on the line is hooked and hurt. */
		private @Nullable LivingEntity cast(ServerLevel level) {
			Vec3 from = FrostGiant.this.getEyePosition().add(0.0, -0.8, 0.0), look = FrostGiant.this.getLookAngle();
			LivingEntity foe = FrostGiant.this.getTarget();
			if (foe != null) {
				look = foe.getBoundingBox().getCenter().subtract(from).normalize();
			}
			LivingEntity caught = null;
			for (double along = 1.0; along <= HOOK_RANGE && caught == null; along += 0.5) {
				Vec3 p = from.add(look.scale(along));
				if (!level.getBlockState(BlockPos.containing(p)).getCollisionShape(level, BlockPos.containing(p)).isEmpty()) {
					break;
				}
				level.sendParticles(ParticleTypes.SNOWFLAKE, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(p, p).inflate(HOOK_WIDTH * 0.5), FrostGiant.this::prey)) {
					caught = e;
					break;
				}
			}
			if (caught != null && caught.hurtServer(level, FrostGiant.this.damageSources().mobAttack(FrostGiant.this), HOOK_DAMAGE)) {
				level.playSound(null, caught.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.0F, 0.7F);
			}
			return caught;
		}

		private void chargeWindUp(@Nullable LivingEntity foe) {
			if (foe != null) {
				FrostGiant.this.getLookControl().setLookAt(foe, 30.0F, 30.0F);
				Vec3 to = foe.position().subtract(FrostGiant.this.position());
				this.line = new Vec3(to.x, 0.0, to.z).normalize();
				FrostGiant.this.setYRot((float) (Mth.atan2(this.line.z, this.line.x) * Mth.RAD_TO_DEG) - 90.0F);
				FrostGiant.this.yBodyRot = FrostGiant.this.getYRot();
			}
			if (this.ticks % 8 == 0 && FrostGiant.this.level() instanceof ServerLevel level) {
				BlockState under = level.getBlockState(FrostGiant.this.blockPosition().below());
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), FrostGiant.this.getX(), FrostGiant.this.getY() + 0.1,
					FrostGiant.this.getZ(), 10, 0.8, 0.05, 0.8, 0.1);
				FrostGiant.this.playSound(SoundEvents.RAVAGER_STEP, 1.5F, 0.5F);
			}
			if (this.ticks >= CHARGE_WIND) {
				this.ticks = 0;
				FrostGiant.this.stage(CHARGING);
				FrostGiant.this.playSound(SoundEvents.RAVAGER_ROAR, 2.5F, 0.6F);
			}
		}

		private void charge(ServerLevel level) {
			if (this.line.lengthSqr() < 1.0E-4) {
				FrostGiant.this.stage(ABOUT);
				return;
			}
			FrostGiant.this.setDeltaMovement(this.line.x * CHARGE_SPEED, FrostGiant.this.getDeltaMovement().y, this.line.z * CHARGE_SPEED);
			FrostGiant.this.yBodyRot = FrostGiant.this.getYRot();
			FrostGiant.this.addTag(MobCombat.UNPARRYABLE_TAG);
			try {
				for (LivingEntity hit : level.getEntitiesOfClass(LivingEntity.class, FrostGiant.this.getBoundingBox().inflate(0.7), FrostGiant.this::prey)) {
					if (this.struck.add(hit.getId()) && hit.hurtServer(level, FrostGiant.this.damageSources().mobAttack(FrostGiant.this), CHARGE_DAMAGE)) {
						hit.setDeltaMovement(hit.getDeltaMovement().add(this.line.x * CHARGE_THROW, CHARGE_LIFT, this.line.z * CHARGE_THROW));
						hit.syncVelocity = true;
						level.playSound(null, hit.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.0F, 0.5F);
					}
				}
			} finally {
				FrostGiant.this.removeTag(MobCombat.UNPARRYABLE_TAG);
			}
			boolean ranOut = this.ticks >= CHARGE_MOST;
			if (!this.breakThrough(level) || ranOut) {
				FrostGiant.this.setDeltaMovement(Vec3.ZERO);
				this.land();
				level.playSound(null, FrostGiant.this.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 0.8F, 0.7F);
			}
		}

		/** The soft blocks in front of it at its height go; false if it has run into something that stops it. */
		private boolean breakThrough(ServerLevel level) {
			Vec3 front = FrostGiant.this.position().add(this.line.scale(FrostGiant.this.getBbWidth() * 0.5 + 0.6));
			boolean griefing = level.getGameRules().get(GameRules.MOB_GRIEFING);
			boolean blocked = false;
			for (int dy = 0; dy < Math.ceil(FrostGiant.this.getBbHeight()); dy++) {
				for (int side = -1; side <= 1; side++) {
					BlockPos at = BlockPos.containing(front.x + this.line.z * side * 0.9, FrostGiant.this.getY() + dy + 0.1, front.z - this.line.x * side * 0.9);
					BlockState state = level.getBlockState(at);
					if (state.isAir() || state.getCollisionShape(level, at).isEmpty()) {
						continue;
					}
					float hardness = state.getDestroySpeed(level, at);
					if (griefing && dy > 0 && hardness >= 0.0F && hardness <= HARDEST && !state.hasBlockEntity()) {
						level.destroyBlock(at, false, FrostGiant.this);
					} else if (dy > 0) {
						blocked = true;
					}
				}
			}
			return !blocked;
		}

		/** Up and at its foe: a leap whose reach grows with the distance. */
		private void launch(@Nullable LivingEntity foe) {
			this.ticks = 0;
			FrostGiant.this.stage(LEAPING);
			Vec3 to = foe != null ? foe.position().subtract(FrostGiant.this.position()) : FrostGiant.this.getLookAngle();
			Vec3 flat = new Vec3(to.x, 0.0, to.z);
			double speed = Math.min(LEAP_SPEED_MOST, flat.length() * LEAP_REACH_PER_BLOCK * 3.0);
			Vec3 go = flat.lengthSqr() > 1.0E-4 ? flat.normalize().scale(speed) : Vec3.ZERO;
			FrostGiant.this.setDeltaMovement(go.x, LEAP_RISE, go.z);
			FrostGiant.this.syncVelocity = true;
			FrostGiant.this.playSound(SoundEvents.RAVAGER_ROAR, 2.0F, 0.7F);
		}
	}
}
