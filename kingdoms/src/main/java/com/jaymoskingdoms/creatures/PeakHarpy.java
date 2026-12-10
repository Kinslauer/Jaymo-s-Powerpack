package com.jaymoskingdoms.creatures;

import com.jaymoskingdoms.Armory;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.JaymosKingdoms;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The peak harpy (Mythos track k3; Mythos &amp; Mortals' harpy, MIT, its model, skins, animations and sounds, our own
 * code): a second kind of harpy, met on the jagged and stony peaks and the windswept hills. It does not sing like the
 * sea cliffs' {@link Harpy}; it stoops. Each one keeps to the air a while ({@link FlightGoal}), wheeling over the
 * slopes, then comes down to rest on the rock and goes up again.
 * <p>
 * Its hunt ({@link DiveGoal}) is Mythos' dive: it climbs to {@link #ATTACK_ALTITUDE} over its quarry, comes round until
 * it faces it, folds and drops, strikes, and pulls up again for the next pass. A strike that lands may become a snatch
 * ({@link #SNATCH_CHANCE}, more for the armoured): it takes its quarry in its talons and climbs with it
 * {@link #CARRY_HEIGHT} blocks, then lets go, and the fall is what hurts. It takes livestock and villagers, and players
 * (Andy, 2026-12-09), anything in {@link #PREY} no wider than {@link #PREY_WIDTH} and no taller than
 * {@link #PREY_HEIGHT}, standing under open sky; but never one in a chest piece too heavy to lift
 * ({@link Armory#tooHeavyToLift}: heavy bronze, plate), nor anyone downed, asleep, riding or in creative. A carried
 * player who hurts it enough ({@link #LET_GO_SHARE} of its health) makes it let go early, and sneaking wriggles free
 * (as the phantoms' carry, {@code PhantomCarry}).
 * <p>
 * The armoured ones guard the nests ({@code peak_harpy_nest}): they get {@link #GUARD_HEALTH}, {@link #GUARD_ARMOR}
 * and {@link #GUARD_DAMAGE} on top. A nest's harpies rest on it and wake when a player comes within
 * {@link #NEST_WAKE}. All numbers are Mythos' own defaults (Andy, 2026-12-09) except the flight rhythm (how long it
 * flies and rests, how high it wheels), which is ours.
 */
public class PeakHarpy extends Monster {
	static final double HEALTH = 20.0, DAMAGE = 4.0, ARMOR = 0.0, SPEED = 0.25, FOLLOW = 32.0;
	/** The armoured nest guard's extras over the above. */
	static final double GUARD_HEALTH = 8.0, GUARD_ARMOR = 3.0, GUARD_DAMAGE = 2.0;
	/** The share of landed dives that become a snatch; the armoured's share is this times {@link #GUARD_SNATCH}. */
	static final float SNATCH_CHANCE = 0.25F, GUARD_SNATCH = 1.5F;
	/** Ticks between snatches (10 seconds). */
	static final int SNATCH_COOLDOWN = 200;
	/** Blocks it climbs with its catch before it lets go. */
	static final double CARRY_HEIGHT = 15.0;
	/** Clear air above the quarry's head it needs to lift it (blocks). */
	static final int GRAB_CLEARANCE = 4;
	/** Where its catch hangs: this far under its feet, this far behind its middle, gripped this deep. */
	static final double TALON_DROP = 0.635, TALON_BACK = 0.874, GRIP_DEPTH = 0.3;
	/** The biggest quarry it can lift (blocks). */
	static final float PREY_WIDTH = 1.0F, PREY_HEIGHT = 2.0F;
	/** A nest's harpies wake when a player comes this near (blocks). */
	static final double NEST_WAKE = 24.0;
	/** A carried player who takes this share of its health off it makes it let go. */
	static final float LET_GO_SHARE = 1.0F / 3.0F;
	/** The dive (Mythos' numbers): height over the quarry it climbs to, how far off it circles, its speeds (blocks a tick), how
	 * square it must face before it drops (degrees), how near a strike lands, the clearance it pulls up to, the longest drop. */
	static final double ATTACK_ALTITUDE = 8.0, REPOS_RADIUS = 9.0, CRUISE_SPEED = 0.4, ALIGN_SPEED = 0.18, ALIGN_YAW = 22.0,
		DIVE_SPEED = 0.64, CLIMB_SPEED = 0.42, STRIKE_RANGE = 2.3, PULLUP_CLEARANCE = 1.6;
	static final int MAX_DIVE_TICKS = 45;
	/** The climb with a catch, and its drift along its heading (blocks a tick). */
	static final double CARRY_CLIMB = 0.12, CARRY_DRIFT = 0.06;
	/** (Ours) Its flight rhythm: how long it stays up and rests (ticks), how high over the ground it wheels, how fast. */
	static final int FLY_MIN = 600, FLY_MORE = 600, REST_MIN = 300, REST_MORE = 500;
	static final double WHEEL_LOW = 6.0, WHEEL_HIGH = 14.0, WHEEL_SPEED = 0.25, WHEEL_REACH = 16.0;

	/** What it may hunt and carry: livestock, villagers (vanilla's and MCA's) and players. */
	public static final TagKey<EntityType<?>> PREY = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("peak_harpy_prey"));

	private static final Identifier GUARD_HEALTH_ID = JaymosKingdoms.id("peak_harpy_guard_health"),
		GUARD_ARMOR_ID = JaymosKingdoms.id("peak_harpy_guard_armor"), GUARD_DAMAGE_ID = JaymosKingdoms.id("peak_harpy_guard_damage");
	private static final EntityDataAccessor<Byte> FLAGS = SynchedEntityData.defineId(PeakHarpy.class, EntityDataSerializers.BYTE);
	private static final int FLYING = 1, DIVING = 2, ARMOURED = 4, CARRYING = 8;

	/** (Client) one-off moves, started when its flags change. */
	public final AnimationState takeOff = new AnimationState(), landing = new AnimationState(), diveReturn = new AnimationState(),
		hit = new AnimationState();
	private byte lastFlags;

	/** The nest it keeps, if it was placed on one. */
	@Nullable BlockPos nest;
	private boolean nestPending;
	/** Ticks until it may snatch again; ticks left of its flight or rest. */
	int snatchWait, phaseTicks;
	/** The health below which it lets go of what it carries. */
	float letGoAt;

	public PeakHarpy(EntityType<? extends PeakHarpy> type, Level level) {
		super(type, level);
		this.xpReward = 10;
		this.phaseTicks = FLY_MIN;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.ARMOR, ARMOR)
			.add(Attributes.MOVEMENT_SPEED, SPEED).add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.SAFE_FALL_DISTANCE, 64.0);
	}

	/** Natural spawns: day or night, on any peak it is let into (the biome spawns in {@link PeakHarpies}). */
	public static boolean canSpawn(EntityType<PeakHarpy> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos,
		net.minecraft.util.RandomSource random) {
		return level.getDifficulty() != Difficulty.PEACEFUL && checkMobSpawnRules(type, level, reason, pos, random);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(2, new DiveGoal());
		this.goalSelector.addGoal(4, new FlightGoal());
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 16.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
			(target, level) -> level.getDifficulty() != Difficulty.PEACEFUL && this.mayHunt(target)));
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false,
			(target, level) -> !(target instanceof Player) && !(target instanceof PeakHarpy) && target.getType().builtInRegistryHolder().is(PREY) && this.mayHunt(target)));
	}

	/** Out hunting, it takes what it sees; a nest's harpy resting on its nest wakes only for what comes near. */
	private boolean mayHunt(LivingEntity target) {
		return this.flying() || this.nest == null || target.distanceToSqr(Vec3.atCenterOf(this.nest)) < NEST_WAKE * NEST_WAKE;
	}

	// ---- flags -------------------------------------------------------------------------------------------------------

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(FLAGS, (byte)0);
	}

	private boolean flag(int bit) {
		return (this.entityData.get(FLAGS) & bit) != 0;
	}

	private void setFlag(int bit, boolean on) {
		byte now = this.entityData.get(FLAGS);
		byte next = (byte)(on ? now | bit : now & ~bit);
		if (next != now) {
			this.entityData.set(FLAGS, next);
		}
	}

	/** It is up in the air (not resting on the ground). */
	public boolean flying() {
		return this.flag(FLYING);
	}

	/** It is folded in a dive. */
	public boolean diving() {
		return this.flag(DIVING);
	}

	/** It is a nest guard, in its bronze. */
	public boolean armoured() {
		return this.flag(ARMOURED);
	}

	/** It has something in its talons. */
	public boolean carrying() {
		return this.flag(CARRYING);
	}

	/** Makes it a nest guard (or not), with the guard's extra health, armour and strike. */
	public void setArmoured(boolean armoured) {
		this.setFlag(ARMOURED, armoured);
		modifier(this.getAttribute(Attributes.MAX_HEALTH), GUARD_HEALTH_ID, armoured ? GUARD_HEALTH : 0.0);
		modifier(this.getAttribute(Attributes.ARMOR), GUARD_ARMOR_ID, armoured ? GUARD_ARMOR : 0.0);
		modifier(this.getAttribute(Attributes.ATTACK_DAMAGE), GUARD_DAMAGE_ID, armoured ? GUARD_DAMAGE : 0.0);
	}

	private static void modifier(@Nullable AttributeInstance instance, Identifier id, double amount) {
		if (instance == null) {
			return;
		}
		instance.removeModifier(id);
		if (amount != 0.0) {
			instance.addPermanentModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_VALUE));
		}
	}

	private void setFlying(boolean flying) {
		this.setFlag(FLYING, flying);
		this.setNoGravity(flying);
	}

	// ---- life --------------------------------------------------------------------------------------------------------

	@Override
	public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData data) {
		SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, data);
		if (this.armoured()) {
			this.setHealth(this.getMaxHealth());
		}
		return result;
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			byte flags = this.entityData.get(FLAGS);
			if ((flags & FLYING) != 0 && (this.lastFlags & FLYING) == 0 && this.tickCount > 1) {
				this.takeOff.start(this.tickCount);
				this.landing.stop();
			} else if ((flags & FLYING) == 0 && (this.lastFlags & FLYING) != 0) {
				this.landing.start(this.tickCount);
				this.takeOff.stop();
			}
			if ((flags & DIVING) == 0 && (this.lastFlags & DIVING) != 0) {
				this.diveReturn.start(this.tickCount);
			}
			this.lastFlags = flags;
		}
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.level().isClientSide()) {
			return;
		}
		if (this.snatchWait > 0) {
			this.snatchWait--;
		}
		// a harpy placed by the nest takes it for its home the first time it ticks there
		if (this.nestPending) {
			this.nestPending = false;
			this.nest = this.blockPosition();
		}
		if (this.flying() && !this.isNoGravity()) {
			this.setNoGravity(true);
		}
		this.setFlag(CARRYING, this.isVehicle());
		// its catch's fall is counted only from where it lets go
		for (Entity passenger : this.getPassengers()) {
			passenger.resetFallDistance();
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		boolean hurt = super.hurtServer(level, source, damage);
		if (hurt && this.isVehicle() && this.getHealth() <= this.letGoAt) {
			this.letGo();
		}
		if (hurt && !this.flying()) {
			level.broadcastEntityEvent(this, HIT_EVENT);
		}
		return hurt;
	}

	private static final byte HIT_EVENT = 72;

	@Override
	public void handleEntityEvent(byte id) {
		if (id == HIT_EVENT) {
			this.hit.start(this.tickCount);
		} else {
			super.handleEntityEvent(id);
		}
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	protected void checkFallDamage(double y, boolean onGround, net.minecraft.world.level.block.state.BlockState state, BlockPos pos) {
	}

	// ---- the catch ---------------------------------------------------------------------------------------------------

	/** Whether it may take hold of {@code prey} now. */
	boolean canSnatch(LivingEntity prey) {
		if (this.snatchWait > 0 || this.isVehicle() || this.isPassenger() || !prey.isAlive() || prey.isPassenger() || prey.isVehicle()
			|| !prey.getType().builtInRegistryHolder().is(PREY) || prey.getBbWidth() > PREY_WIDTH || prey.getBbHeight() > PREY_HEIGHT || prey.isSleeping()
			|| prey.entityTags().contains(Downed.DOWNED_TAG) || Armory.tooHeavyToLift(prey)) {
			return false;
		}
		if (prey instanceof Player player && (player.isCreative() || player.isSpectator())) {
			return false;
		}
		// open air over its head to climb through
		BlockPos head = BlockPos.containing(prey.getX(), prey.getY() + prey.getBbHeight(), prey.getZ());
		for (int i = 0; i < GRAB_CLEARANCE; i++) {
			BlockPos at = head.above(i);
			if (!this.level().getBlockState(at).getCollisionShape(this.level(), at).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	/** Takes {@code prey} in its talons. */
	boolean snatch(ServerLevel level, LivingEntity prey) {
		if (!prey.startRiding(this, true, true)) {
			return false;
		}
		this.letGoAt = this.getHealth() - this.getMaxHealth() * LET_GO_SHARE;
		this.setFlag(CARRYING, true);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), PeakHarpies.GRAB, SoundSource.HOSTILE, 1.2F, 1.0F);
		return true;
	}

	/** Lets go of what it carries: it falls from here. */
	void letGo() {
		for (Entity passenger : this.getPassengers()) {
			passenger.stopRiding();
			passenger.resetFallDistance();
		}
		this.snatchWait = SNATCH_COOLDOWN;
		this.setFlag(CARRYING, false);
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return this.getPassengers().isEmpty();
	}

	@Override
	protected void positionRider(Entity passenger, Entity.MoveFunction move) {
		Vec3 back = Vec3.directionFromRotation(0.0F, this.yBodyRot).scale(-TALON_BACK);
		move.accept(passenger, this.getX() + back.x, this.getY() - TALON_DROP - passenger.getBbHeight() + GRIP_DEPTH, this.getZ() + back.z);
	}

	@Override
	public @Nullable LivingEntity getControllingPassenger() {
		// its catch never steers it
		return null;
	}

	// ---- flight --------------------------------------------------------------------------------------------------------

	/** How far it is over the ground beneath it (blocks). */
	double heightOverGround() {
		int ground = this.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, this.getBlockX(), this.getBlockZ());
		return this.getY() - ground;
	}

	/** Steers toward a point at up to {@code speed}, easing its motion round, and turns to its heading. */
	void steer(double x, double y, double z, double speed, double ease) {
		Vec3 to = new Vec3(x - this.getX(), y - this.getY(), z - this.getZ());
		double length = to.length();
		Vec3 want = length < 1.0E-3 ? Vec3.ZERO : to.scale(Math.min(speed, length) / length);
		Vec3 now = this.getDeltaMovement();
		Vec3 next = now.add(want.subtract(now).scale(ease));
		// it never flies into a hillside: going into something, it rises
		if (this.horizontalCollision) {
			next = new Vec3(next.x, Math.max(next.y, 0.3), next.z);
		}
		this.setDeltaMovement(next);
		this.face(next.x, next.z);
	}

	void face(double dx, double dz) {
		if (dx * dx + dz * dz > 1.0E-4) {
			float yaw = (float)(Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
			this.setYRot(Mth.approachDegrees(this.getYRot(), yaw, 12.0F));
			this.yBodyRot = this.getYRot();
			this.yHeadRot = this.getYRot();
		}
	}

	/** Goes up off the ground. */
	void takeOff() {
		if (!this.flying()) {
			this.setFlying(true);
			this.setDeltaMovement(this.getDeltaMovement().add(0.0, 0.45, 0.0));
			this.playSound(PeakHarpies.FLY, 1.0F, 1.0F);
		}
	}

	/** Has come down to the ground. */
	void land() {
		if (this.flying()) {
			this.setFlying(false);
			this.playSound(PeakHarpies.LANDING, 1.0F, 1.0F);
		}
	}

	/** No target: it wheels over the slopes a while, then comes down to rest (a nest's harpy on its nest), and goes up again. */
	final class FlightGoal extends Goal {
		private Vec3 aim;

		FlightGoal() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			return PeakHarpy.this.getTarget() == null && !PeakHarpy.this.isVehicle();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			PeakHarpy h = PeakHarpy.this;
			if (--h.phaseTicks <= 0) {
				if (h.flying()) {
					// time to come down (it lands in the tick below)
					h.phaseTicks = -1;
				} else if (h.nest == null) {
					h.takeOff();
					h.phaseTicks = FLY_MIN + h.random.nextInt(FLY_MORE);
					this.aim = null;
				} else {
					// a nest's harpy keeps to its nest until something comes near
					h.phaseTicks = REST_MIN;
				}
			}
			if (!h.flying()) {
				return;
			}
			if (h.phaseTicks < 0) {
				// coming down: to its nest if it has one, else straight down onto the rock
				Vec3 down = h.nest != null ? Vec3.atBottomCenterOf(h.nest) : new Vec3(h.getX(), h.getY() - 4.0, h.getZ());
				h.steer(down.x, down.y, down.z, WHEEL_SPEED, 0.15);
				if (h.onGround() || h.verticalCollisionBelow) {
					h.land();
					h.phaseTicks = REST_MIN + h.random.nextInt(REST_MORE);
				}
				return;
			}
			if (this.aim == null || h.position().distanceToSqr(this.aim) < 4.0) {
				this.aim = this.pick();
			}
			h.steer(this.aim.x, this.aim.y, this.aim.z, WHEEL_SPEED, 0.08);
		}

		/** A new point to wheel to, at a height over the ground; a nest's harpy stays near its nest. */
		private Vec3 pick() {
			PeakHarpy h = PeakHarpy.this;
			Vec3 centre = h.nest != null ? Vec3.atCenterOf(h.nest) : h.position();
			double angle = h.random.nextDouble() * Math.PI * 2.0;
			double reach = WHEEL_REACH * (0.4 + 0.6 * h.random.nextDouble());
			int x = Mth.floor(centre.x + Math.cos(angle) * reach), z = Mth.floor(centre.z + Math.sin(angle) * reach);
			int ground = h.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			return new Vec3(x + 0.5, ground + WHEEL_LOW + h.random.nextDouble() * (WHEEL_HIGH - WHEEL_LOW), z + 0.5);
		}
	}

	/** Mythos' dive: climb over the quarry, come round to face it, drop, strike, pull up; and now and then, carry it off. */
	final class DiveGoal extends Goal {
		private static final int REPOSITION = 0, ALIGN = 1, DIVE = 2, PULL_UP = 3, CARRY = 4;
		private int phase;
		private Vec3 spot = Vec3.ZERO;
		private int diveTicks, carryTicks;
		private double carryStartY;
		private boolean struck;

		DiveGoal() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = PeakHarpy.this.getTarget();
			return target != null && target.isAlive() && !PeakHarpy.this.isVehicle();
		}

		@Override
		public boolean canContinueToUse() {
			if (this.phase == CARRY) {
				return PeakHarpy.this.isVehicle();
			}
			return this.canUse();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			PeakHarpy.this.takeOff();
			PeakHarpy.this.setAggressive(true);
			this.phase = REPOSITION;
			this.pick();
		}

		@Override
		public void stop() {
			PeakHarpy h = PeakHarpy.this;
			h.setFlag(DIVING, false);
			h.setAggressive(false);
			if (h.isVehicle()) {
				h.letGo();
			}
			// back on its wings: a while longer up before it thinks of resting
			h.phaseTicks = Math.max(h.phaseTicks, FLY_MIN / 2);
		}

		private void pick() {
			LivingEntity target = PeakHarpy.this.getTarget();
			if (target == null) {
				return;
			}
			double angle = PeakHarpy.this.random.nextDouble() * Math.PI * 2.0;
			this.spot = new Vec3(target.getX() + Math.cos(angle) * REPOS_RADIUS, target.getY() + ATTACK_ALTITUDE, target.getZ() + Math.sin(angle) * REPOS_RADIUS);
		}

		@Override
		public void tick() {
			PeakHarpy h = PeakHarpy.this;
			if (!h.flying()) {
				h.takeOff();
			}
			if (this.phase == CARRY) {
				this.carry();
				return;
			}
			LivingEntity target = h.getTarget();
			if (target == null) {
				return;
			}
			switch (this.phase) {
				case REPOSITION -> {
					h.steer(this.spot.x, this.spot.y, this.spot.z, CRUISE_SPEED, 0.12);
					if (h.position().distanceToSqr(this.spot) < 4.0) {
						this.phase = ALIGN;
					}
				}
				case ALIGN -> {
					h.steer(this.spot.x, this.spot.y, this.spot.z, ALIGN_SPEED, 0.2);
					h.face(target.getX() - h.getX(), target.getZ() - h.getZ());
					float yaw = (float)(Mth.atan2(target.getZ() - h.getZ(), target.getX() - h.getX()) * Mth.RAD_TO_DEG) - 90.0F;
					if (Math.abs(Mth.degreesDifference(h.getYRot(), yaw)) < ALIGN_YAW) {
						this.phase = DIVE;
						this.diveTicks = 0;
						this.struck = false;
						h.setFlag(DIVING, true);
						h.playSound(PeakHarpies.ATTACK, 1.2F, 1.0F);
					}
				}
				case DIVE -> {
					this.diveTicks++;
					h.steer(target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), DIVE_SPEED, 0.35);
					if (!this.struck && h.distanceTo(target) < STRIKE_RANGE && h.level() instanceof ServerLevel level) {
						this.struck = true;
						boolean landed = h.doHurtTarget(level, target);
						float chance = SNATCH_CHANCE * (h.armoured() ? GUARD_SNATCH : 1.0F);
						if (landed && h.canSnatch(target) && h.random.nextFloat() < chance && h.snatch(level, target)) {
							this.phase = CARRY;
							this.carryTicks = 0;
							this.carryStartY = h.getY();
							h.setFlag(DIVING, false);
							return;
						}
						this.pullUp();
					} else if (this.diveTicks > MAX_DIVE_TICKS || h.getY() < target.getY() + PULLUP_CLEARANCE && h.distanceTo(target) > STRIKE_RANGE * 2.0) {
						this.pullUp();
					}
				}
				case PULL_UP -> {
					h.steer(h.getX() + h.getDeltaMovement().x * 4.0, target.getY() + ATTACK_ALTITUDE, h.getZ() + h.getDeltaMovement().z * 4.0, CLIMB_SPEED, 0.2);
					if (h.getY() >= target.getY() + ATTACK_ALTITUDE - 1.0) {
						this.phase = REPOSITION;
						this.pick();
					}
				}
				default -> {
				}
			}
		}

		private void pullUp() {
			PeakHarpy.this.setFlag(DIVING, false);
			PeakHarpy.this.playSound(PeakHarpies.DIVE_RETURN, 1.0F, 1.0F);
			this.phase = PULL_UP;
		}

		/** Climbing with its catch, drifting on along its heading, until it is high enough to let go. */
		private void carry() {
			PeakHarpy h = PeakHarpy.this;
			this.carryTicks++;
			Vec3 ahead = Vec3.directionFromRotation(0.0F, h.getYRot()).scale(CARRY_DRIFT);
			h.setDeltaMovement(ahead.x, CARRY_CLIMB, ahead.z);
			BlockPos above = BlockPos.containing(h.getX(), h.getY() + h.getBbHeight() + 1.0, h.getZ());
			boolean blocked = !h.level().getBlockState(above).getCollisionShape(h.level(), above).isEmpty();
			if (h.getY() - this.carryStartY >= CARRY_HEIGHT || blocked || this.carryTicks > (int)(CARRY_HEIGHT / CARRY_CLIMB) + 40) {
				h.letGo();
				this.phase = PULL_UP;
			}
		}
	}

	// ---- saving and sounds -----------------------------------------------------------------------------------------

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("Armoured", this.armoured());
		output.putBoolean("Flying", this.flying());
		if (this.nest != null) {
			output.putLong("Nest", this.nest.asLong());
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.setArmoured(input.getBooleanOr("Armoured", false));
		this.setFlying(input.getBooleanOr("Flying", false));
		this.nest = input.getLong("Nest").map(BlockPos::of).orElse(null);
		// placed by the nest template ("NestGuard"): its home is where it is set down, taken on its next tick (aiStep)
		this.nestPending = this.nest == null && input.getBooleanOr("NestGuard", false);
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return PeakHarpies.AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return PeakHarpies.HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return PeakHarpies.DEATH;
	}

	@Override
	protected void playStepSound(BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
		this.playSound(PeakHarpies.STEP, 0.4F, 1.0F);
	}
}
