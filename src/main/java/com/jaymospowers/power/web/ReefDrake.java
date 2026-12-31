package com.jaymospowers.power.web;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import com.jaymospowers.core.fx.MagicFx;
import java.util.HashSet;
import java.util.Set;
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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A drake of the Black Reef (Black Panther port, row B7; its model, animations and skin are the Black Panther Mod's symbiote
 * dragon, CC0 1.0, drawn by GeckoLib; its flight and fight are ours). It circles high over its patch of the Reef, and every move
 * it makes at a foe is told first:
 * <ol>
 * <li><b>circle</b> ({@link #CIRCLE}): wheeling {@link #FLY_HIGH} over the ground round its foe (or where it came in), until its
 * {@link #REST_TICKS} are up;</li>
 * <li><b>mark</b> ({@link #MARK}): it stops and hangs in the air with a screech for {@link #MARK_TICKS}; {@link #LOCK_TICKS}
 * before it dives it fixes where its foe stood, ringed in white on the ground;</li>
 * <li><b>dive</b> ({@link #DIVE}): straight at that spot at {@link #DIVE_SPEED}, striking whatever it passes through
 * ({@link #DIVE_DAMAGE}); a foe who moved after the lock is missed;</li>
 * <li>a dive that strikes nobody ends in a <b>crash</b> ({@link #CRASH}): it ploughs into the ground and lies stunned for
 * {@link #CRASH_TICKS}, taking {@link #CRASH_TAKEN} as much; one that strikes <b>rises</b> ({@link #RISE}) away again.</li>
 * </ol>
 * It goes for players only, and only ones it can see within {@link #SIGHT} (what symbiote they wear matters: {@link ReefHosts}). It dies (it is a beast, not a body); its scales are
 * its loot (loot_table/entities/reef_drake.json).
 */
public class ReefDrake extends Monster implements GeoEntity {
	// ---- tuning ----
	static final double HEALTH = 90.0, ARMOR = 4.0;
	/** It sees a foe this far (blocks), wheels this high over the ground this far out, and flies this fast (blocks a tick). */
	static final double SIGHT = 40.0, FLY_HIGH = 14.0, ORBIT = 12.0, FLY_SPEED = 0.45;
	/** The mark (ticks): how long it hangs, and when it fixes the spot before diving. */
	static final int MARK_TICKS = 30, LOCK_TICKS = 10;
	/** The dive: speed, its blow, how long it may last (ticks). */
	static final double DIVE_SPEED = 1.3;
	static final float DIVE_DAMAGE = 9.0F;
	static final int DIVE_MAX = 40;
	/** The crash: how long it lies stunned, and how much more it takes then. */
	static final int CRASH_TICKS = 50;
	static final float CRASH_TAKEN = 1.5F;
	/** The rise after a dive (ticks), and the rest before the next mark. */
	static final int RISE_TICKS = 30, REST_TICKS = 100;
	/** Its marks in white on the black ground. */
	static final int WHITE = ReefKing.BONE_WHITE, BLACK = 0x101014;

	/** A raider going home is gone this long after it turns for the sky (ticks). */
	private static final int LEAVES = 120;

	public static final int CIRCLE = 0, MARK = 1, DIVE = 2, CRASH = 3, RISE = 4, REINED = 5;

	/** This many shocks of lightning, each within this long of the last (ticks), bring it down where it is. */
	static final int SHOCKS = 4;
	private static final int SHOCK_GAP = 60;

	/** One that has come with somebody ({@link ReefCrown#WITH}) goes only for whoever they've struck in this long (ticks). */
	private static final int REMEMBERS = 200;

	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(ReefDrake.class, EntityDataSerializers.INT);

	static final RawAnimation FLY = RawAnimation.begin().thenLoop("animation.grendel_dragon.fly");
	static final RawAnimation GLIDE = RawAnimation.begin().thenLoop("animation.grendel_dragon.glide");
	static final RawAnimation HOVER = RawAnimation.begin().thenLoop("animation.grendel_dragon.hover");
	static final RawAnimation DIVING = RawAnimation.begin().thenLoop("animation.grendel_dragon.dive");
	static final RawAnimation CRASHED = RawAnimation.begin().thenPlay("animation.grendel_dragon.crash").thenLoop("animation.grendel_dragon.landed");
	static final RawAnimation DEATH = RawAnimation.begin().thenPlayAndHold("animation.grendel_dragon.death");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private int stateTicks, rest = REST_TICKS / 2, lies = CRASH_TICKS, shocks, shockedAt, free;
	private @Nullable Vec3 home, locked;
	private final Set<Integer> struck = new HashSet<>();

	public ReefDrake(EntityType<? extends ReefDrake> type, Level level) {
		super(type, level);
		this.setNoGravity(true);
		this.xpReward = 20;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes()
			.add(Attributes.MAX_HEALTH, HEALTH)
			.add(Attributes.ARMOR, ARMOR)
			.add(Attributes.FOLLOW_RANGE, SIGHT)
			.add(Attributes.KNOCKBACK_RESISTANCE, 0.6)
			.add(Attributes.MOVEMENT_SPEED, 0.0);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, CIRCLE);
	}

	public int state() {
		return this.entityData.get(STATE);
	}

	private void state(int state) {
		this.entityData.set(STATE, state);
		this.stateTicks = 0;
		this.setNoGravity(state != CRASH);
	}

	@Override
	protected void registerGoals() {
		// it flies and fights by its own tick (aiStep), not by goals
	}

	@Override
	public boolean causeFallDamage(double fallDistance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return distance > 128.0 * 128.0;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hurt = super.hurtServer(level, source, this.state() == CRASH ? amount * CRASH_TAKEN : amount);
		if (source.is(net.minecraft.tags.DamageTypeTags.IS_LIGHTNING) && this.isAlive() && this.state() != CRASH) {
			this.shocks = this.tickCount - this.shockedAt <= SHOCK_GAP ? this.shocks + 1 : 1;
			this.shockedAt = this.tickCount;
			if (this.shocks >= SHOCKS) {
				// (its wings lock)
				this.shocks = 0;
				this.falls(level, CRASH_TICKS);
			}
		}
		return hurt;
	}

	/** Down it goes, and lies stunned for {@code ticks} of it. */
	private void falls(ServerLevel level, int ticks) {
		this.ejectPassengers();
		this.locked = null;
		this.lies = ticks;
		this.state(CRASH);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.PHANTOM_HURT, SoundSource.HOSTILE, 2.0F, 0.5F);
	}

	/** Somebody has its jaws webbed and is steering ({@link DrakeReins}). */
	private void reined(ServerLevel level) {
		if (!(this.getFirstPassenger() instanceof ServerPlayer rider) || this.stateTicks >= DrakeReins.HOLDS) {
			// (off, or shaken off)
			this.ejectPassengers();
			this.free = this.tickCount + 100;
			this.state(RISE);
			return;
		}
		double was = this.getDeltaMovement().length();
		if (this.stateTicks > 4 && (this.horizontalCollision || this.verticalCollision)) {
			float blow = DrakeReins.hits(level, this, rider, Math.max(was, this.reinedAt));
			this.falls(level, DrakeReins.STUNNED);
			this.hurtServer(level, level.damageSources().playerAttack(rider), blow);
			return;
		}
		this.reinedAt = was;
		this.setDeltaMovement(DrakeReins.steered(this, rider));
		if (this.stateTicks % 3 == 0) {
			DrakeReins.lines(level, this, rider);
		}
	}

	private double reinedAt;

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level) || !this.isAlive()) {
			return;
		}
		if (this.home == null) {
			this.home = this.position();
		}
		Long goes = this.getAttached(ShellNights.GOES);
		if (this.state() != REINED && this.tickCount >= this.free && DrakeReins.lands(level, this) instanceof ServerPlayer rider && DrakeReins.takes(level, this, rider)) {
			this.reinedAt = 0.0;
			this.state(REINED);
		}
		if (goes != null && level.getGameTime() >= goes && this.state() != CRASH && this.state() != REINED) {
			// (its night's over: up through the black and gone)
			this.steer(this.position().add(0.0, 30.0, 0.0), FLY_SPEED * 1.6);
			if (level.getGameTime() >= goes + LEAVES) {
				this.discard();
			}
			return;
		}
		LivingEntity foe = this.foe(level);
		this.stateTicks++;
		switch (this.state()) {
			case MARK -> this.mark(level, foe);
			case DIVE -> this.dive(level);
			case REINED -> this.reined(level);
			case CRASH -> {
				this.setDeltaMovement(this.getDeltaMovement().multiply(0.6, 1.0, 0.6));
				if (this.stateTicks % 6 == 0) {
					level.sendParticles(MagicFx.wisp(0xFFE070, 0.8F), this.getX(), this.getY() + 1.2, this.getZ(), 2, 0.6, 0.2, 0.6, 0.02);
				}
				if (this.stateTicks >= this.lies) {
					this.lies = CRASH_TICKS;
					this.state(RISE);
				}
			}
			case RISE -> {
				this.steer(this.position().add(0.0, FLY_HIGH, 0.0), FLY_SPEED);
				if (this.stateTicks >= RISE_TICKS) {
					this.rest = REST_TICKS;
					this.state(CIRCLE);
				}
			}
			default -> this.circle(level, foe);
		}
		Vec3 v = this.getDeltaMovement();
		if (v.horizontalDistanceSqr() > 1.0E-3) {
			float yaw = (float)(Mth.atan2(v.z, v.x) * Mth.RAD_TO_DEG) - 90.0F;
			this.setYRot(yaw);
			this.yBodyRot = yaw;
			this.yHeadRot = yaw;
		}
	}

	/** It has come down on our own world, for whatever's at {@code at} ({@link ShellNights}). */
	void raid(Vec3 at) {
		this.home = at;
		this.rest = this.random.nextInt(REST_TICKS);
	}

	/** Something brighter has drawn it off to {@code at}. */
	void drawn(Vec3 at) {
		this.home = at;
	}

	/** How much of the distance it sees {@code p} from: what they wear matters ({@link ReefHosts}), and under the shell whether they keep in the dark ({@link ShellLight}). */
	private double sees(ServerLevel level, Player p) {
		double sees = ReefHosts.sight(p);
		return this.hasAttached(ShellNights.GOES) && level.dimension() == Level.OVERWORLD && p != this.getLastHurtByMob() ? sees * ShellLight.seen(level, p) : sees;
	}

	/** The nearest player it can see, and out in our own world anybody else in the open. */
	private @Nullable LivingEntity foe(ServerLevel level) {
		java.util.UUID with = this.getAttached(ReefCrown.WITH);
		if (with != null) {
			Player lead = level.getPlayerByUUID(with);
			if (lead == null || !ReefCrown.has(lead)) {
				this.setAttached(ShellNights.GOES, level.getGameTime());
				return null;
			}
			this.home = lead.position();
			LivingEntity struck = lead.getLastHurtMob();
			LivingEntity foe = struck != null && struck != lead && struck.isAlive() && struck.level() == level && lead.tickCount - lead.getLastHurtMobTimestamp() < REMEMBERS && !ReefWorld.lives(struck) ? struck : null;
			this.setTarget(foe);
			return foe;
		}
		LivingEntity target = this.getTarget();
		if (target instanceof Mob prey && ShellNights.takeable(prey) && this.distanceTo(prey) <= SIGHT && this.stateTicks % 40 != 0) {
			return prey;
		}
		if (target instanceof Player p && fair(p) && this.distanceTo(p) <= SIGHT * this.sees(level, p) && (!ReefHosts.shuns(p) || p == this.getLastHurtByMob())) {
			return target;
		}
		Player best = null;
		double bestD = SIGHT * SIGHT;
		for (Player p : level.players()) {
			double sees = this.sees(level, p), d = p.distanceToSqr(this) / (sees * sees);
			if (fair(p) && !ReefHosts.shuns(p) && d < bestD && this.hasLineOfSight(p)) {
				best = p;
				bestD = d;
			}
		}
		if (best == null && this.tickCount % 10 == 0 && this.hasAttached(ShellNights.GOES)) {
			Mob prey = ShellNights.prey(level, this, SIGHT);
			this.setTarget(prey);
			return prey;
		}
		this.setTarget(best);
		return best;
	}

	private static boolean fair(Player p) {
		return !(p.level() instanceof ServerLevel level && ShellHoles.over(level, p.position())) && p.isAlive() && !p.isCreative() && !p.isSpectator() && !ReefHosts.spares(p);
	}

	/** Its height to wheel at over the ground at {@code at}. */
	private double high(ServerLevel level, Vec3 at) {
		int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(at.x), Mth.floor(at.z));
		return Math.max(ground, at.y) + FLY_HIGH;
	}

	private void circle(ServerLevel level, @Nullable LivingEntity foe) {
		Player red = foe == null ? ReefHosts.shy(level, this) : null;
		if (red != null) {
			// (it wants nothing to do with the red one: off, and up)
			Vec3 off = this.position().subtract(red.position()).multiply(1.0, 0.0, 1.0);
			off = off.lengthSqr() < 1.0E-3 ? new Vec3(1.0, 0.0, 0.0) : off.normalize();
			this.home = this.position().add(off.scale(24.0));
			this.steer(this.home.add(0.0, 4.0, 0.0), FLY_SPEED * 1.4);
			return;
		}
		Vec3 middle = foe != null ? foe.position() : this.home;
		double angle = (this.tickCount + this.getId() * 53) * 0.025;
		Vec3 goal = new Vec3(middle.x + Math.cos(angle) * ORBIT, 0.0, middle.z + Math.sin(angle) * ORBIT);
		goal = new Vec3(goal.x, this.high(level, middle), goal.z);
		if (foe == null) {
			// (never into daylight)
			goal = ShellHoles.round(level, goal);
		}
		this.steer(goal, FLY_SPEED);
		if (this.rest > 0) {
			this.rest--;
		} else if (foe != null && this.hasLineOfSight(foe)) {
			this.state(MARK);
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 2.0F, 1.5F);
		}
	}

	/** Hanging in the air, screeching; the spot fixed before the dive. */
	private void mark(ServerLevel level, @Nullable LivingEntity foe) {
		this.setDeltaMovement(this.getDeltaMovement().scale(0.6));
		if (foe != null) {
			this.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		}
		if (this.stateTicks == MARK_TICKS - LOCK_TICKS) {
			if (foe == null) {
				this.rest = REST_TICKS / 2;
				this.state(CIRCLE);
				return;
			}
			this.locked = foe.position();
			MagicFx.sigil(level, this.locked.add(0.0, 0.05, 0.0), 2.5F, WHITE, LOCK_TICKS + DIVE_MAX / 2);
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.PHANTOM_SWOOP, SoundSource.HOSTILE, 2.0F, 0.7F);
		}
		if (this.locked != null && this.stateTicks % 3 == 0) {
			MagicFx.beam(level, this.position(), this.locked, 0.03F, WHITE, 3);
		}
		if (this.stateTicks >= MARK_TICKS && this.locked != null) {
			this.struck.clear();
			this.state(DIVE);
		}
	}

	/** Straight at the fixed spot; whatever it passes through is struck. */
	private void dive(ServerLevel level) {
		Vec3 to = this.locked == null ? this.position().add(0.0, -1.0, 0.0) : this.locked;
		Vec3 d = to.subtract(this.position());
		this.setDeltaMovement(d.lengthSqr() < 1.0E-4 ? Vec3.ZERO : d.normalize().scale(DIVE_SPEED));
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(0.6),
			e -> e != this && e.isAlive() && !ReefWorld.lives(e) && !this.struck.contains(e.getId()))) {
			if (e instanceof Player p && !fair(p) || this.hasAttached(ReefCrown.WITH) && e != this.getTarget()) {
				continue;
			}
			this.struck.add(e.getId());
			e.hurtServer(level, level.damageSources().mobAttack(this), DIVE_DAMAGE);
			if (this.hasAttached(ShellNights.GOES) && !this.hasAttached(ReefCrown.WITH)) {
				ShellNights.struck(level, e);
			}
			Vec3 push = this.getDeltaMovement().multiply(0.6, 0.0, 0.6);
			e.push(push.x, 0.4, push.z);
			e.needsSync = true;
		}
		if (this.stateTicks % 2 == 0) {
			level.sendParticles(MagicFx.wisp(BLACK, 1.2F), this.getX(), this.getY() + 1.0, this.getZ(), 2, 0.5, 0.3, 0.5, 0.0);
		}
		boolean there = d.lengthSqr() < 2.25 || this.verticalCollision || this.horizontalCollision || this.stateTicks >= DIVE_MAX;
		if (!there) {
			return;
		}
		this.locked = null;
		if (!this.struck.isEmpty()) {
			this.state(RISE);
			return;
		}
		// it ploughed into the ground: stunned and open
		this.state(CRASH);
		MagicFx.blast(level, this.position().add(0.0, 0.5, 0.0), 2.5F, BLACK);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.2F, 0.7F);
		com.jaymospowers.core.Shakes.around(level, this.position(), 16.0, 0.6F);
	}

	/** Eases its flight towards {@code goal}. */
	private void steer(Vec3 goal, double speed) {
		Vec3 d = goal.subtract(this.position());
		Vec3 step = d.lengthSqr() > speed * speed ? d.normalize().scale(speed) : d;
		this.setDeltaMovement(this.getDeltaMovement().scale(0.8).add(step.scale(0.2)));
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected boolean canRide(Entity vehicle) {
		return false;
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return SoundEvents.PHANTOM_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.PHANTOM_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.PHANTOM_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return 0.6F;
	}

	// ---- GeckoLib ----------------------------------------------------------------------------------------------------

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<ReefDrake>("move", 5, test -> {
			ReefDrake drake = test.animatable();
			if (drake.isDeadOrDying()) {
				return test.setAndContinue(DEATH);
			}
			return test.setAndContinue(switch (drake.state()) {
				case MARK -> HOVER;
				case DIVE, REINED -> DIVING;
				case CRASH -> CRASHED;
				case RISE -> FLY;
				default -> drake.getDeltaMovement().y < -0.05 ? GLIDE : FLY;
			});
		}));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
