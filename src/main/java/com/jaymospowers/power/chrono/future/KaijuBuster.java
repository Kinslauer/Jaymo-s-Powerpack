package com.jaymospowers.power.chrono.future;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.PlayerRideableJumping;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A Kaiju Buster (Andy, 2026-12-05): a giant rig of the future, about {@link KaijuBusters#HEIGHT} blocks tall, called down
 * from orbit against a kaiju ({@link KaijuBusters}). It comes down like a meteor ({@link #FALLING}: a burning streak seen from
 * far off, every player near gets the film's black bars), lands with a shockwave, stands a moment as a blue hologram that
 * fills in ({@link #FORMING}), and then fights ({@link #READY}): kaiju first, then the dead and the monstrous
 * ({@link FutureRig#hordeOrMutant}). Each form has one signature move ({@link #signature}): the Tempest's Thundercloud, the
 * Stinger's Sting Blades, the Drill's Drill Fists. The one who called it may climb in and pilot it (jump for its move). With no
 * kaiju near for {@link #LINGER} ticks and nobody aboard, it goes back up the way it came ({@link #LEAVING}).
 */
public class KaijuBuster extends PathfinderMob implements PlayerRideableJumping {
	/** Its life: coming down, filling in as a hologram, fighting, going back up. */
	public static final int FALLING = 0, FORMING = 1, READY = 2, LEAVING = 3;
	/** How fast it comes down and goes back up (blocks a tick); how long it stands as a hologram (ticks). */
	static final double FALL_SPEED = 3.0, RISE_SPEED = 2.5;
	public static final int FORM_TICKS = 50;
	/** The landing: how far it reaches, how hard it hurts the foes in reach, how hard it shoves everyone. */
	static final double LAND_RADIUS = 12.0, LAND_SHOVE = 1.6;
	static final float LAND_DAMAGE = 24.0F;
	/** With no kaiju within {@link #KAIJU_NEAR} for this long (ticks) and nobody aboard, it leaves; it leaves after this long anyway. */
	static final int LINGER = 20 * 30, LONGEST = 20 * 60 * 10;
	static final double KAIJU_NEAR = 128.0;
	/** Where its pilot sits (a share of its height), and how far its pilot's move reaches for a foe (blocks). */
	static final double SEAT = 0.82, PILOT_REACH = 40.0;
	/**
	 * Its path search: the footprint each step of a path is tested with (blocks across, blocks up), and the most steps one
	 * search may try. A whole-body test is 8 x 25 x 8 blocks a step, up to 1536 steps a search ({@link Attributes#FOLLOW_RANGE}
	 * x 16), several times a second while it chases: the Deck's profile of 2026-12-11 had two of them taking up to 17 s of
	 * every minute's server time. Its stride steps over what a narrower test misses ({@link Attributes#STEP_HEIGHT} 4), and a
	 * search that runs out of steps still walks it the best part of the way.
	 */
	static final int PATH_WIDTH = 3, PATH_HEIGHT = 6, PATH_STEPS = 384;
	/** How long each move's motion runs (ticks). */
	public static final int MOVE_TICKS = 30;
	/** Thundercloud: bolts a wave, waves, how far round the foe, how far a bolt hurts, and its share of the damage. */
	static final int BOLTS = 5, WAVES = 3;
	static final double BOLT_RING = 5.0, BOLT_REACH = 6.0;
	static final float BOLT_SHARE = 0.6F;
	/** Sting Blades: how hard the lunge carries it, the two blows' ticks into the move, their share of the damage, their reach past its own. */
	static final double LUNGE = 2.4, STING_REACH = 6.0;
	static final int STING_ONE = 8, STING_TWO = 14;
	static final float STING_SHARE = 1.4F;
	/** Drill Fists: the harpoon's pull, how often the drills bite (ticks), their share, how near the foe must be. */
	static final double REEL = 1.8, DRILL_REACH = 14.0;
	static final int DRILL_EVERY = 4;
	static final float DRILL_SHARE = 0.45F;

	private static final EntityDataAccessor<Integer> DATA_PHASE = SynchedEntityData.defineId(KaijuBuster.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> DATA_FORM = SynchedEntityData.defineId(KaijuBuster.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> DATA_MOVE = SynchedEntityData.defineId(KaijuBuster.class, EntityDataSerializers.INT);

	private @Nullable UUID owner;
	private int sinceKaiju, cooldown, moveTicks;
	private @Nullable LivingEntity moveTarget;

	public KaijuBuster(EntityType<? extends KaijuBuster> type, Level level) {
		super(type, level);
		this.setPersistenceRequired();
		this.xpReward = 0;
	}

	public static AttributeSupplier.Builder createAttributes(BusterKind kind) {
		return PathfinderMob.createMobAttributes()
			.add(Attributes.MAX_HEALTH, kind.health)
			.add(Attributes.ATTACK_DAMAGE, kind.damage)
			.add(Attributes.MOVEMENT_SPEED, kind.speed)
			.add(Attributes.ARMOR, 30.0)
			.add(Attributes.ARMOR_TOUGHNESS, 14.0)
			.add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
			.add(Attributes.FOLLOW_RANGE, 96.0)
			.add(Attributes.STEP_HEIGHT, 4.0)
			.add(Attributes.ENTITY_INTERACTION_RANGE, 10.0)
			.add(Attributes.SAFE_FALL_DISTANCE, 4096.0);
	}

	public BusterKind kind() {
		return KaijuBusters.kindOf(this.getType());
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_PHASE, READY);
		builder.define(DATA_FORM, 0);
		builder.define(DATA_MOVE, 0);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, true) {
			@Override
			public boolean canUse() {
				return ready() && !isVehicle() && super.canUse();
			}

			@Override
			public boolean canContinueToUse() {
				return ready() && !isVehicle() && super.canContinueToUse();
			}
		});
		this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.5) {
			@Override
			public boolean canUse() {
				return ready() && !isVehicle() && super.canUse();
			}
		});
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 32.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this, KaijuBuster.class, FutureRig.class) {
			@Override
			public boolean canUse() {
				return !(getLastHurtByMob() instanceof Player p && ownedBy(p)) && super.canUse();
			}
		});
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<LivingEntity>(this, LivingEntity.class, 10, false, false,
			(e, level) -> KaijuBusters.isKaiju(e)));
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<Mob>(this, Mob.class, 10, true, false,
			(e, level) -> FutureRig.hordeOrMutant(e)));
	}

	// ---- its life ---------------------------------------------------------------------------------------------------

	public int phase() {
		return this.entityData.get(DATA_PHASE);
	}

	public boolean ready() {
		return phase() == READY;
	}

	/** How far its hologram has filled in, 0 (just landed) to 1 (solid). */
	public float formed(float partialTicks) {
		return switch (phase()) {
			case FALLING -> 0.0F;
			case FORMING -> Mth.clamp(1.0F - (this.entityData.get(DATA_FORM) - partialTicks) / FORM_TICKS, 0.0F, 1.0F);
			default -> 1.0F;
		};
	}

	/** How far into its signature move it is, 0 (none) to 1 (done). */
	public float moving(float partialTicks) {
		int left = this.entityData.get(DATA_MOVE);
		return left <= 0 ? 0.0F : Mth.clamp(1.0F - (left - partialTicks) / MOVE_TICKS, 0.0F, 1.0F);
	}

	/** Sent down from orbit: it falls from where it was put. */
	void drop() {
		this.entityData.set(DATA_PHASE, FALLING);
		this.setNoGravity(true);
	}

	/** Back up the way it came: its pilot thrown clear first. */
	void leave() {
		if (phase() == LEAVING) {
			return;
		}
		if (this.getFirstPassenger() instanceof ServerPlayer pilot) {
			eject(pilot);
		}
		this.ejectPassengers();
		this.entityData.set(DATA_PHASE, LEAVING);
		this.setNoGravity(true);
		this.noPhysics = true;
		this.setTarget(null);
		this.playSound(SoundEvents.FIREWORK_ROCKET_LAUNCH, 6.0F, 0.4F);
	}

	/** Walks like any big mob, but its path search tests a narrow, low footprint and gives up sooner (see {@link #PATH_WIDTH}). */
	@Override
	protected PathNavigation createNavigation(Level level) {
		return new GroundPathNavigation(this, level) {
			@Override
			protected PathFinder createPathFinder(int steps) {
				this.nodeEvaluator = new WalkNodeEvaluator() {
					@Override
					public void prepare(PathNavigationRegion region, Mob mob) {
						super.prepare(region, mob);
						this.entityWidth = Math.min(this.entityWidth, PATH_WIDTH);
						this.entityDepth = Math.min(this.entityDepth, PATH_WIDTH);
						this.entityHeight = Math.min(this.entityHeight, PATH_HEIGHT);
					}
				};
				return new PathFinder(this.nodeEvaluator, Math.min(steps, PATH_STEPS));
			}
		};
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		switch (phase()) {
			case FALLING -> fall(level);
			case FORMING -> {
				int left = this.entityData.get(DATA_FORM) - 1;
				this.entityData.set(DATA_FORM, left);
				// the hologram's scan: a ring of light climbing it as it fills in, and sparks off it
				double y = this.getY() + this.getBbHeight() * (1.0 - (double) left / FORM_TICKS);
				for (int i = 0; i < 12; i++) {
					double angle = Math.PI * 2.0 * i / 12.0 + this.tickCount * 0.2;
					level.sendParticles(ParticleTypes.END_ROD, this.getX() + Math.cos(angle) * this.getBbWidth() * 0.6, y,
						this.getZ() + Math.sin(angle) * this.getBbWidth() * 0.6, 1, 0.0, 0.0, 0.0, 0.0);
				}
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, this.getX(), this.getY() + this.getBbHeight() * this.random.nextDouble(), this.getZ(),
					4, this.getBbWidth() * 0.4, 1.0, this.getBbWidth() * 0.4, 0.1);
				if (left <= 0) {
					this.entityData.set(DATA_PHASE, READY);
					this.playSound(SoundEvents.BEACON_ACTIVATE, 6.0F, 0.5F);
				}
			}
			case LEAVING -> rise(level);
			default -> fight(level);
		}
	}

	/** Coming down: a burning streak everyone round can see, then the landing. */
	private void fall(ServerLevel level) {
		this.resetFallDistance();
		if (!this.onGround() && !this.isInWater() && this.getY() > level.getMinY()) {
			this.setDeltaMovement(0.0, -FALL_SPEED, 0.0);
			double top = this.getY() + this.getBbHeight() * 0.5;
			streak(level, ParticleTypes.FLAME, top, 18, 2.5);
			streak(level, ParticleTypes.LARGE_SMOKE, top + 6.0, 10, 3.0);
			streak(level, ParticleTypes.LAVA, top, 4, 2.0);
			if (this.tickCount % 10 == 0) {
				this.playSound(SoundEvents.FIREWORK_ROCKET_BLAST_FAR, 8.0F, 0.4F);
			}
			return;
		}
		this.setNoGravity(false);
		this.setDeltaMovement(Vec3.ZERO);
		Vec3 at = this.position();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(LAND_RADIUS, 3.0, LAND_RADIUS),
			e -> e != this && e.isAlive() && !(e instanceof Player p && (p.isCreative() || p.isSpectator())))) {
			if (foe(e)) {
				e.hurtServer(level, level.damageSources().fallingBlock(this), LAND_DAMAGE);
			}
			Vec3 away = e.position().subtract(at).multiply(1.0, 0.0, 1.0);
			Vec3 push = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize().scale(LAND_SHOVE);
			e.setDeltaMovement(push.x, 0.7, push.z);
			e.needsSync = true;
		}
		BlockState ground = level.getBlockState(this.blockPosition().below());
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y + 0.2, at.z, 300, 6.0, 0.4, 6.0, 0.4);
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y + 1.0, at.z, 3, 3.0, 0.5, 3.0, 0.0);
		level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.5, at.z, 120, 7.0, 0.5, 7.0, 0.25);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 8.0F, 0.4F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL, 6.0F, 0.3F);
		this.entityData.set(DATA_PHASE, FORMING);
		this.entityData.set(DATA_FORM, FORM_TICKS);
		this.playSound(SoundEvents.BEACON_POWER_SELECT, 6.0F, 0.6F);
	}

	/** Particles in a column round it, sent to every player who can see it from far off. */
	private void streak(ServerLevel level, ParticleOptions particle, double y, int count, double spread) {
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(this) < KaijuBusters.SEEN * KaijuBusters.SEEN) {
				level.sendParticles(player, particle, true, true, this.getX(), y, this.getZ(), count, spread, 4.0, spread, 0.05);
			}
		}
	}

	/** Going back up: the streak again, upward, till it is out of sight. */
	private void rise(ServerLevel level) {
		this.setDeltaMovement(0.0, RISE_SPEED, 0.0);
		this.setPos(this.getX(), this.getY() + RISE_SPEED, this.getZ());
		streak(level, ParticleTypes.FLAME, this.getY() - 1.0, 14, 2.0);
		streak(level, ParticleTypes.LARGE_SMOKE, this.getY() - 4.0, 8, 2.5);
		if (this.getY() > level.getMaxY() + 64 || this.tickCount > LONGEST + 400) {
			this.discard();
		}
	}

	/** Fighting: its move when it is ready and a foe is in reach, and leaving once there is nothing left for it here. */
	private void fight(ServerLevel level) {
		if (this.cooldown > 0) {
			this.cooldown--;
		}
		if (this.moveTicks > 0) {
			move(level);
		}
		Player pilot = this.getControllingPassenger() instanceof Player p ? p : null;
		if (pilot != null) {
			this.setTarget(null);
		} else if (this.cooldown == 0 && this.moveTicks == 0 && this.getTarget() != null && this.getTarget().isAlive()
			&& this.distanceTo(this.getTarget()) < reach(this.getTarget())) {
			signature(level, this.getTarget());
		}
		if (this.tickCount % 20 == 0) {
			boolean kaiju = !level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(KAIJU_NEAR), e -> e.isAlive() && KaijuBusters.isKaiju(e)).isEmpty();
			this.sinceKaiju = kaiju ? 0 : this.sinceKaiju + 20;
			if (pilot == null && (this.sinceKaiju >= LINGER || this.tickCount >= LONGEST)) {
				leave();
			}
		}
		if (this.getHealth() < this.getMaxHealth() * 0.3F && this.tickCount % 5 == 0) {
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + this.getBbHeight() * 0.8, this.getZ(), 3, 1.5, 1.0, 1.5, 0.02);
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, this.getX(), this.getY() + this.getBbHeight() * 0.6, this.getZ(), 5, 2.0, 2.0, 2.0, 0.1);
		}
	}

	/** How near a foe must be for its move (blocks, from its middle). */
	private double reach(LivingEntity target) {
		double own = this.getBbWidth() * 0.5 + target.getBbWidth() * 0.5;
		return switch (kind()) {
			case TEMPEST -> own + 24.0;
			case STINGER -> own + 12.0;
			case DRILL -> own + DRILL_REACH + 10.0;
		};
	}

	/** Its signature move on {@code target}: the Tempest's Thundercloud, the Stinger's Sting Blades, the Drill's Drill Fists. */
	void signature(ServerLevel level, LivingEntity target) {
		this.moveTarget = target;
		this.moveTicks = MOVE_TICKS;
		this.cooldown = kind().cooldown;
		this.entityData.set(DATA_MOVE, MOVE_TICKS);
		this.getLookControl().setLookAt(target, 90.0F, 90.0F);
		switch (kind()) {
			case TEMPEST -> level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.TRIDENT_THUNDER.value(), SoundSource.NEUTRAL, 6.0F, 0.6F);
			case STINGER -> level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.NEUTRAL, 6.0F, 0.5F);
			case DRILL -> {
				// the harpoon: it drags its foe in
				Vec3 in = this.position().subtract(target.position()).multiply(1.0, 0.0, 1.0);
				if (in.lengthSqr() > 1.0E-4) {
					Vec3 pull = in.normalize().scale(REEL);
					target.setDeltaMovement(pull.x, 0.4, pull.z);
					target.needsSync = true;
				}
				level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.CROSSBOW_SHOOT, SoundSource.NEUTRAL, 6.0F, 0.4F);
				level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.NEUTRAL, 6.0F, 0.5F);
			}
		}
	}

	/** A tick of the move under way. */
	private void move(ServerLevel level) {
		int at = MOVE_TICKS - this.moveTicks;
		this.moveTicks--;
		this.entityData.set(DATA_MOVE, this.moveTicks);
		LivingEntity target = this.moveTarget;
		if (target == null || !target.isAlive()) {
			return;
		}
		float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
		switch (kind()) {
			case TEMPEST -> {
				// three waves of bolts all round the foe
				if (at % (MOVE_TICKS / WAVES) == 0) {
					for (int i = 0; i < BOLTS; i++) {
						double angle = (Math.PI * 2.0 * i) / BOLTS + this.random.nextDouble() * 0.6;
						Vec3 spot = target.position().add(Math.cos(angle) * BOLT_RING * this.random.nextDouble(), 0.0, Math.sin(angle) * BOLT_RING * this.random.nextDouble());
						LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
						if (bolt != null) {
							bolt.snapTo(spot.x, target.getY(), spot.z);
							bolt.setVisualOnly(true);
							level.addFreshEntity(bolt);
						}
					}
					for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(BOLT_REACH), this::foeOrTarget)) {
						// its own bolts: the struck know who called them down, so a kaiju turns on it (Andy, 2026-12-11)
						e.hurtServer(level, this.damageSources().source(DamageTypes.LIGHTNING_BOLT, this), damage * BOLT_SHARE);
					}
				}
			}
			case STINGER -> {
				if (at == 0) {
					Vec3 to = target.position().subtract(this.position()).multiply(1.0, 0.0, 1.0);
					if (to.lengthSqr() > 1.0E-4) {
						Vec3 lunge = to.normalize().scale(LUNGE);
						this.setDeltaMovement(lunge.x, 0.3, lunge.z);
						this.needsSync = true;
					}
				}
				if ((at == STING_ONE || at == STING_TWO) && this.distanceTo(target) < this.getBbWidth() * 0.5 + target.getBbWidth() * 0.5 + STING_REACH) {
					target.hurtServer(level, this.damageSources().mobAttack(this), damage * STING_SHARE);
					level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), 3, 1.0, 1.0, 1.0, 0.0);
					level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL, 6.0F, 0.5F);
				}
			}
			case DRILL -> {
				if (at > 6 && at % DRILL_EVERY == 0 && this.distanceTo(target) < this.getBbWidth() * 0.5 + target.getBbWidth() * 0.5 + DRILL_REACH) {
					target.hurtServer(level, this.damageSources().mobAttack(this), damage * DRILL_SHARE);
					target.setDeltaMovement(Vec3.ZERO);
					target.needsSync = true;
					level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), 20, 1.0, 1.0, 1.0, 0.4);
					level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.GRINDSTONE_USE, SoundSource.NEUTRAL, 6.0F, 0.5F);
				}
			}
		}
	}

	private boolean foeOrTarget(LivingEntity e) {
		return e == this.moveTarget || foe(e);
	}

	/** What it fights: kaiju, the dead and the monstrous; never a player, its own kind or the future's rigs. */
	static boolean foe(LivingEntity e) {
		return !(e instanceof Player) && !(e instanceof KaijuBuster) && (KaijuBusters.isKaiju(e) || FutureRig.hordeOrMutant(e));
	}

	// ---- its pilot ----------------------------------------------------------------------------------------------------

	public @Nullable UUID owner() {
		return this.owner;
	}

	void own(Player player) {
		this.owner = player.getUUID();
	}

	public boolean ownedBy(Player player) {
		return player.getUUID().equals(this.owner);
	}

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (!this.ownedBy(player) || this.isVehicle() || !ready() || player.isSecondaryUseActive()) {
			return InteractionResult.PASS;
		}
		if (!this.level().isClientSide()) {
			board(player);
		}
		return InteractionResult.SUCCESS;
	}

	/** {@code player} climbs aboard (out of whatever they were riding). */
	void board(Player player) {
		player.stopRiding();
		player.startRiding(this);
		this.playSound(SoundEvents.IRON_DOOR_CLOSE, 3.0F, 0.4F);
	}

	@Override
	public @Nullable LivingEntity getControllingPassenger() {
		return this.getFirstPassenger() instanceof Player player && this.ownedBy(player) ? player : null;
	}

	@Override
	protected void positionRider(Entity passenger, Entity.MoveFunction moveFunction) {
		moveFunction.accept(passenger, this.getX(), this.getY() + this.getBbHeight() * SEAT, this.getZ());
	}

	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		Vec3 side = Vec3.directionFromRotation(0.0F, this.getYRot() + 90.0F).scale(this.getBbWidth() * 0.5 + 1.5);
		return this.position().add(side);
	}

	@Override
	public void travel(Vec3 input) {
		if (this.getControllingPassenger() instanceof Player pilot && this.isAlive() && ready()) {
			this.setYRot(pilot.getYRot());
			this.yRotO = this.getYRot();
			this.setXRot(pilot.getXRot() * 0.5F);
			this.yBodyRot = this.getYRot();
			this.yHeadRot = this.getYRot();
			this.setSpeed((float) this.getAttributeValue(Attributes.MOVEMENT_SPEED));
			float forward = pilot.zza < 0.0F ? pilot.zza * 0.5F : pilot.zza;
			super.travel(new Vec3(pilot.xxa * 0.5F, input.y, forward));
		} else if (phase() == FALLING || phase() == LEAVING) {
			super.travel(input);
		} else {
			super.travel(ready() ? input : Vec3.ZERO);
		}
	}

	/** Its pilot's jump: its signature move on the foe they look at (or the nearest ahead). */
	@Override
	public void onPlayerJump(int jumpAmount) {
		if (!(this.level() instanceof ServerLevel level) || !ready() || this.cooldown > 0 || this.moveTicks > 0
			|| !(this.getControllingPassenger() instanceof Player pilot)) {
			return;
		}
		Vec3 eye = pilot.getEyePosition(), look = pilot.getLookAngle();
		LivingEntity best = null;
		double bestScore = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(PILOT_REACH), e -> e.isAlive() && foe(e))) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double along = to.dot(look);
			if (along <= 0.0) {
				continue;
			}
			double off = to.subtract(look.scale(along)).length();
			double score = off * 3.0 + along * 0.2;
			if (score < bestScore) {
				bestScore = score;
				best = e;
			}
		}
		if (best != null) {
			signature(level, best);
		}
	}

	@Override
	public boolean canJump() {
		return ready() && this.cooldown == 0;
	}

	@Override
	public void handleStartJump(int jumpScale) {
	}

	@Override
	public void handleStopJump() {
	}

	/** {@code pilot} out of it, thrown up and clear, falling slowly. */
	static void eject(ServerPlayer pilot) {
		pilot.stopRiding();
		pilot.setDeltaMovement(pilot.getDeltaMovement().x, 1.2, pilot.getDeltaMovement().z);
		pilot.needsSync = true;
		pilot.syncVelocity = true;
		pilot.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 12, 0, false, false, true));
	}

	// ---- the rest ----------------------------------------------------------------------------------------------------

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.storeNullable("buster_owner", UUIDUtil.CODEC, this.owner);
		output.putInt("buster_phase", phase());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.owner = input.read("buster_owner", UUIDUtil.CODEC).orElse(null);
		int phase = input.getIntOr("buster_phase", READY);
		// (one saved coming down or filling in is put down ready; one saved going up is gone)
		if (phase == LEAVING) {
			this.discard();
		}
		this.entityData.set(DATA_PHASE, READY);
		this.setNoGravity(false);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (!ready() || source.getEntity() instanceof Player player && this.ownedBy(player) || source.getEntity() instanceof KaijuBuster) {
			return false;
		}
		return super.hurtServer(level, source, amount);
	}

	@Override
	public void die(DamageSource source) {
		if (this.level() instanceof ServerLevel level) {
			if (this.getFirstPassenger() instanceof ServerPlayer pilot) {
				eject(pilot);
			}
			level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, this.getX(), this.getY() + this.getBbHeight() * 0.5, this.getZ(), 4, 3.0, 6.0, 3.0, 0.0);
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 8.0F, 0.5F);
		}
		super.die(source);
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		this.playSound(SoundEvents.IRON_GOLEM_STEP, 4.0F, 0.3F);
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.IRON_GOLEM_DAMAGE;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.IRON_GOLEM_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return 0.3F;
	}

}
