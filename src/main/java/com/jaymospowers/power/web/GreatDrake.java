package com.jaymospowers.power.web;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.util.GeckoLibUtil;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.web.reef.ReefHunger;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The great drake (Andy's pick, 2026-12-29): one of the Reef's drakes grown to forty-five blocks
 * from wing to wing ({@link DrakeBody}), and there's only ever one. It goes
 * round far off and high up, and leaves you be, until you put out too much light: enough lamps laid on the ground near you
 * ({@code ReefHunger#glare}), for long enough, and it comes. It roars, turns, and sweeps down over you, breaking every lamp it passes
 * ({@link #COME}), and goes back out when it's dark again. It comes for whoever hurts it too. The King rides it in his fight.
 */
public class GreatDrake extends Monster implements GeoEntity {
	// ---- tuning ----
	private static final double HEALTH = 700.0, ARMOR = 8.0;
	/** Going round: how far off, how high over the ground, how fast (blocks a tick). */
	private static final double ORBIT = 96.0, HIGH = 58.0, SPEED = 0.95;
	/** Coming: how fast, how far past you it goes, how near its middle strikes, and the blow. */
	private static final double SWEEP = 1.7, PAST = 46.0, REACH = 7.5;
	private static final float BLOW = 16.0F;
	/** How long it roars before it comes, how long it climbs after, and how long it stays angry with whoever hurt it (ticks). */
	private static final int ROARS = 50, CLIMBS = 90, ANGRY = 500;
	/** This much light laid near somebody for this long (seconds) brings it. */
	private static final int GLARE = 40, STANDS = 10;
	/** Lamps this bright and up are put out as it goes over, this near it (blocks). */
	private static final int LAMP = 8;
	private static final int LAMPS_NEAR = 8;
	/** Answering somebody: how fast it comes, how near it takes them up, how fast it flies them and with sprint held, how high it keeps off the ground. */
	private static final double COMES_AT = 1.5, TAKES_UP = 9.0, FLIES = 1.1, FLIES_FAST = 1.9, CLEARS = 3.0 + DrakeBody.GREAT_HANGS;
	/** Going, it's gone in this long; with nobody on it anywhere but the Reef, it hangs about this long (ticks). */
	private static final int LEAVES = 110, LINGERS = 2400;

	/** Going down faster than this it draws its wings back; slower along than this, it keeps them beating (blocks a tick). */
	private static final double SINKS = -0.3, HANGS = 0.3;

	public static final int FAR = 0, ROAR = 1, COME = 2, CLIMB = 3, RIDDEN = 4;

	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(GreatDrake.class, EntityDataSerializers.INT);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final Set<Integer> struck = new HashSet<>();
	private int stateTicks, bright, angry;
	private @Nullable Vec3 to, bidden;
	private double biddenSpeed;
	/** Who it answers to, whether it has still to take them up, and how long till it's gone, once it's going. */
	private @Nullable UUID lead;
	private boolean takesUp;
	private int leaves;

	public GreatDrake(EntityType<? extends GreatDrake> type, Level level) {
		super(type, level);
		this.setNoGravity(true);
		this.noPhysics = true;
		this.xpReward = 250;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes()
			.add(Attributes.MAX_HEALTH, HEALTH)
			.add(Attributes.ARMOR, ARMOR)
			.add(Attributes.FOLLOW_RANGE, 128.0)
			.add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
			.add(Attributes.MOVEMENT_SPEED, 0.0);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, FAR);
	}

	public int state() {
		return this.entityData.get(STATE);
	}

	private void state(int state) {
		this.entityData.set(STATE, state);
		this.stateTicks = 0;
	}

	@Override
	protected void registerGoals() {
		// it flies by its own tick (aiStep), not by goals
	}

	@Override
	public boolean causeFallDamage(double fallDistance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return distance > 260.0 * 260.0;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)) {
			return false;
		}
		if (source.getEntity() instanceof Player) {
			this.angry = ANGRY;
		}
		float had = this.getHealth();
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && this.state() == RIDDEN) {
			ReefKing.mountHurt(this, Math.max(0.0F, had - this.getHealth()));
		}
		return hurt;
	}

	/** Killed in the air, it drops. */
	@Override
	public void die(DamageSource source) {
		super.die(source);
		this.setNoGravity(false);
	}

	/** (The King, on its back.) Where to fly, and how fast; it does nothing by itself while it's told. */
	public void bid(@Nullable Vec3 goal, double speed) {
		this.bidden = goal;
		this.biddenSpeed = speed;
		if (goal != null && this.state() != RIDDEN) {
			this.state(RIDDEN);
		} else if (goal == null && this.state() == RIDDEN) {
			this.state(CLIMB);
		}
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level) || !this.isAlive()) {
			return;
		}
		this.stateTicks++;
		if (this.angry > 0) {
			this.angry--;
		}
		if (this.leaves > 0) {
			this.steer(this.position().add(this.getLookAngle().multiply(20.0, 0.0, 20.0)).add(0.0, 26.0, 0.0), SWEEP);
			if (--this.leaves == 0) {
				this.discard();
			}
			this.turn();
			return;
		}
		if (this.lead == null && this.leaves == 0 && this.getFirstPassenger() instanceof Player on && ReefCrown.has(on)) {
			// (they were on its back when the world was last left)
			this.answers(on.getUUID());
			this.takesUp = false;
		}
		if (this.lead != null) {
			this.serve(level, this.lead);
			this.turn();
			return;
		}
		if (this.state() == FAR && this.stateTicks > LINGERS && !ReefWorld.is(level)) {
			// (there's nothing for it out here with nobody on its back)
			this.leaves = LEAVES;
		}
		ServerPlayer near = this.near(level);
		switch (this.state()) {
			case ROAR -> this.roar(level, near);
			case COME -> this.come(level);
			case CLIMB -> {
				this.steer(this.position().add(this.getLookAngle().multiply(20.0, 0.0, 20.0)).add(0.0, 26.0, 0.0), SPEED);
				if (this.stateTicks >= CLIMBS) {
					this.state(FAR);
				}
			}
			case RIDDEN -> {
				if (this.bidden == null || this.getPassengers().isEmpty()) {
					this.bid(null, 0.0);
				} else {
					this.steer(this.bidden, this.biddenSpeed);
				}
			}
			default -> this.far(level, near);
		}
		this.turn();
	}

	/** It faces the way it goes. */
	private void turn() {
		Vec3 v = this.getDeltaMovement();
		if (v.horizontalDistanceSqr() > 1.0E-3) {
			float yaw = (float) (Mth.atan2(v.z, v.x) * Mth.RAD_TO_DEG) - 90.0F;
			this.setYRot(Mth.approachDegrees(this.getYRot(), yaw, 5.0F));
			this.yBodyRot = this.getYRot();
			this.yHeadRot = this.getYRot();
		}
	}

	// ---- whom it answers to ------------------------------------------------------------------------------------------

	/** It answers to {@code who} ({@link ReefCrown}): it comes for them, takes them up, and goes where they look. Null: it goes. */
	void answers(@Nullable UUID who) {
		this.lead = who;
		this.takesUp = who != null;
		this.stateTicks = 0;
		if (who != null) {
			this.entityData.set(STATE, RIDDEN);
		}
	}

	private void serve(ServerLevel level, UUID who) {
		Player lead = level.getPlayerByUUID(who);
		if (lead == null || !lead.isAlive() || !ReefCrown.has(lead)) {
			this.lead = null;
			this.leaves = LEAVES;
			return;
		}
		if (lead.getVehicle() != this) {
			if (!this.takesUp || this.stateTicks > 400 || lead.isPassenger()) {
				// (they've got down: its work's done)
				this.lead = null;
				this.leaves = LEAVES;
				return;
			}
			this.steer(lead.position().add(0.0, 2.0, 0.0), COMES_AT);
			if (this.position().distanceTo(lead.position()) < TAKES_UP && lead.startRiding(this, true, true)) {
				this.takesUp = false;
				level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 3.0F, 0.6F);
			}
			return;
		}
		net.minecraft.world.entity.player.Input keys = lead instanceof ServerPlayer player ? player.getLastClientInput() : net.minecraft.world.entity.player.Input.EMPTY;
		Vec3 look = lead.getLookAngle();
		Vec3 goal = this.position().add(look.scale(keys.forward() ? 24.0 : 3.0)).add(0.0, keys.jump() ? 12.0 : 0.0, 0.0);
		// (it keeps off the ground, so nobody is carried through it)
		int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(this.getX() + look.x * 6.0), Mth.floor(this.getZ() + look.z * 6.0));
		double least = Math.max(ground, level.getMinY()) + CLEARS;
		if (this.getY() >= ground - 24.0) {
			goal = new Vec3(goal.x, Math.max(goal.y, least), goal.z);
			if (this.getY() < least) {
				this.setDeltaMovement(this.getDeltaMovement().add(0.0, 0.12, 0.0));
			}
		}
		this.steer(goal, keys.forward() ? keys.sprint() ? FLIES_FAST : FLIES : 0.1);
		lead.resetFallDistance();
		if (this.tickCount % DrakeBody.GREAT_BEAT == 0) {
			this.struck.clear();
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 2.0F, 0.6F);
		}
		if (keys.sprint()) {
			// (ridden hard, it goes through whatever monster's in its way)
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.0),
				e -> e instanceof net.minecraft.world.entity.monster.Enemy && e != this && e.isAlive() && !ReefWorld.lives(e) && !this.struck.contains(e.getId()))) {
				this.struck.add(e.getId());
				e.hurtServer(level, level.damageSources().mobAttack(this), BLOW);
				e.push(this.getDeltaMovement().x, 0.7, this.getDeltaMovement().z);
				e.needsSync = true;
			}
		}
	}

	private @Nullable ServerPlayer near(ServerLevel level) {
		ServerPlayer best = null;
		double bestD = Double.MAX_VALUE;
		for (ServerPlayer player : level.players()) {
			double d = player.distanceToSqr(this);
			if (d < bestD && player.isAlive() && !player.isSpectator()) {
				best = player;
				bestD = d;
			}
		}
		return best;
	}

	private void far(ServerLevel level, @Nullable ServerPlayer player) {
		Vec3 middle = player == null ? this.position() : player.position();
		double turn = this.tickCount * SPEED / ORBIT;
		double x = middle.x + Math.cos(turn) * ORBIT, z = middle.z + Math.sin(turn) * ORBIT;
		int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
		this.steer(new Vec3(x, Math.max(ground, Math.max(middle.y, 40.0)) + HIGH, z), SPEED);
		if (player == null || player.isCreative() || this.stateTicks < 100 || this.tickCount % 20 != 0) {
			return;
		}
		if (com.jaymospowers.power.web.reef.ReefLand.inside(level, player.position())) {
			this.bright = 0;
			return;
		}
		boolean glare = ReefHunger.glare(level, player.blockPosition()) >= GLARE;
		this.bright = glare ? this.bright + 1 : Math.max(0, this.bright - 1);
		if (this.bright >= STANDS || this.angry > 0) {
			this.state(ROAR);
		} else if (this.random.nextInt(24) == 0) {
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ENDER_DRAGON_AMBIENT, SoundSource.HOSTILE, 6.0F, 0.4F);
		}
	}

	/** It turns to you and roars; where it'll come through is marked on the ground. */
	private void roar(ServerLevel level, @Nullable ServerPlayer player) {
		if (player == null) {
			this.state(FAR);
			return;
		}
		this.setDeltaMovement(this.getDeltaMovement().scale(0.92));
		if (this.stateTicks == 1) {
			level.playSound(null, player.getX(), player.getY() + 20.0, player.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 5.0F, 0.45F);
			com.jaymospowers.core.Shakes.around(level, player.position(), 60.0, 0.8F);
		}
		if (this.stateTicks == ROARS - 22) {
			this.to = player.position();
			MagicFx.sigil(level, this.to.add(0.0, 0.1, 0.0), (float) REACH, ReefDrake.WHITE, 60);
		}
		if (this.stateTicks >= ROARS && this.to != null) {
			this.struck.clear();
			this.state(COME);
		}
	}

	/** Down over the marked place and out past it. */
	private void come(ServerLevel level) {
		if (this.to == null) {
			this.state(CLIMB);
			return;
		}
		Vec3 way = this.to.add(0.0, 3.0, 0.0).subtract(this.position());
		double left = way.length();
		if (this.stateTicks == 1 || left > 14.0) {
			this.setDeltaMovement(way.normalize().scale(SWEEP));
		} else {
			// through it, and out the other side rising
			Vec3 v = this.getDeltaMovement();
			Vec3 flat = v.multiply(1.0, 0.0, 1.0).normalize().scale(SWEEP);
			this.to = this.position().add(flat.scale(PAST / SWEEP)).add(0.0, 24.0, 0.0);
			this.bidden = this.to;
			this.setDeltaMovement(flat.add(0.0, Math.max(0.0, v.y * 0.2), 0.0));
		}
		this.strike(level, REACH, BLOW);
		this.lamps(level);
		if (this.bidden != null && this.position().distanceToSqr(this.bidden) < 36.0 || this.stateTicks > 200) {
			this.to = null;
			this.bidden = null;
			this.bright = Math.max(0, this.bright - STANDS / 2);
			this.state(CLIMB);
		}
	}

	/** Everybody under it takes the blow, once a pass; whether anybody did. */
	boolean strike(ServerLevel level, double reach, float blow) {
		boolean any = false;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(2.0), e -> e != this && e.isAlive() && !ReefWorld.lives(e) && !this.struck.contains(e.getId()))) {
			if (e instanceof Player p && (p.isCreative() || p.isSpectator()) || e.isPassengerOfSameVehicle(this)) {
				continue;
			}
			if (e.position().distanceToSqr(this.position()) > (reach + 4.0) * (reach + 4.0)) {
				continue;
			}
			this.struck.add(e.getId());
			e.hurtServer(level, level.damageSources().mobAttack(this), blow);
			Vec3 push = this.getDeltaMovement().multiply(0.9, 0.0, 0.9);
			e.push(push.x, 0.7, push.z);
			e.needsSync = true;
			any = true;
		}
		return any;
	}

	/** It may strike everybody again: another pass. */
	void again() {
		this.struck.clear();
	}

	/** Every lamp near it goes out. */
	private void lamps(ServerLevel level) {
		if (this.stateTicks % 3 != 0) {
			return;
		}
		int put = 0;
		for (BlockPos pos : BlockPos.betweenClosed(this.blockPosition().offset(-LAMPS_NEAR, -8, -LAMPS_NEAR), this.blockPosition().offset(LAMPS_NEAR, 2, LAMPS_NEAR))) {
			BlockState state = level.getBlockState(pos);
			if (state.getLightEmission() >= LAMP && state.getDestroySpeed(level, pos) >= 0.0F && ReefHunger.laidAt(level, pos)) {
				level.destroyBlock(pos.immutable(), true, this);
				if (++put >= 6) {
					return;
				}
			}
		}
	}

	private void steer(Vec3 goal, double speed) {
		Vec3 d = goal.subtract(this.position());
		Vec3 step = d.lengthSqr() > speed * speed ? d.normalize().scale(speed) : d;
		this.setDeltaMovement(this.getDeltaMovement().scale(0.9).add(step.scale(0.1)));
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(Entity entity) {
	}

	@Override
	protected boolean canRide(Entity vehicle) {
		return false;
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return null;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.ENDER_DRAGON_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.ENDER_DRAGON_DEATH;
	}

	@Override
	protected float getSoundVolume() {
		return 4.0F;
	}

	@Override
	public float getVoicePitch() {
		return 0.5F;
	}

	// ---- GeckoLib ----------------------------------------------------------------------------------------------------

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		DrakeBody.<GreatDrake>register(controllers, 10, DrakeBody.GREAT_BEAT, drake -> {
			if (drake.isDeadOrDying()) {
				return DrakeBody.DEATH;
			}
			Vec3 v = drake.getDeltaMovement();
			return switch (drake.state()) {
				case ROAR -> DrakeBody.HOVER;
				// (down onto them with its wings drawn back, then out flat over them)
				case COME -> v.y < SINKS ? DrakeBody.SINKS : DrakeBody.GLIDE;
				case CLIMB -> DrakeBody.FLY;
				// (it can't hang on still wings)
				default -> v.y >= 0.03 || v.horizontalDistance() < HANGS ? DrakeBody.FLY : v.y < SINKS ? DrakeBody.SINKS : DrakeBody.GLIDE;
			};
		}, drake -> drake.state() == ROAR ? ROARS : 0);
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
