package com.jaymoskingdoms.bomd;

import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.jaymoskingdoms.Fx;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Nether Gauntlet, the great iron hand under the Nether's blackstone: Bosses of Mass Destruction's {@code GauntletEntity}
 * (LGPL-3.0, miyo6032), rewritten. It hangs still in its sealed shrine until something strikes it, then flies at its foe
 * and, between rests, punches (a fist flung at its foe that bursts on whatever it slams into), burns a laser out of the
 * eye in its palm, swirls into an energized punch that blasts and sets fires, or casts a darkness that blinds every player
 * near. The rest of its iron turns blows aside: only the eye in its palm takes harm (or a blast in front of it). Dying, it
 * bursts, leaving veins of netherrack ending in ancient debris and a chest with a Blazing Eye.
 *
 * <p>The demon master's boss rush (and anything else) calls it up with {@link #rise}.
 */
public final class NetherGauntlet extends BomdBoss {
	static final double HEALTH = 250.0, ARMOR = 8.0, ATTACK = 16.0, FOLLOW = 48.0, KNOCKBACK = 10.0, FLY_SPEED = 4.0;
	/** Its armour while it has no foe. */
	static final int IDLE_ARMOR = 24;
	static final float IDLE_HEAL = 0.5F, ENERGIZED_BLAST = 4.5F, PUNCH_BLAST = 1.5F, DEATH_BLAST = 4.0F, LASER_SHARE = 0.75F;
	static final int XP = 1000, XP_TICKS = 20, DEATH_TICKS = 50;
	static final float[] STAGES = {0.0F, 0.25F, 0.5F, 0.75F, 1.0F};
	/** How it steers: how far ahead it looks, how near and far it keeps from its foe, how heavy it is to turn. */
	static final double REACTION = 4.0, NEAR = 5.0, FAR = 25.0, STEER_MASS = 120.0;
	static final int FIRST_REST = 80;
	/** At what share of its health each move opens up. */
	static final float LASER_AT = 0.85F, SWIRL_AT = 0.7F, BLIND_AT = 0.5F;
	static final int LASER_LAG = 8, LASER_REACH = 30;
	/** How fast it must be going for a slam to burst. */
	static final double SLAM_SPEED = 0.55;
	/** Its red, the laser's. */
	static final int RED = 0xFF2A1A, DARK_RED = 0x8A0A0A;

	enum Move {
		PUNCH, LASER, SWIRL, BLIND
	}

	private final Flight flight = new Flight(this, REACTION);
	private final Deque<Move> lastMoves = new ArrayDeque<>();
	private int rest = FIRST_REST;
	/** Whether something has struck it yet: till then it hangs still and shows no bar. */
	private boolean awake;
	/** Whether its hand is a fist (its eye shut away). */
	private boolean fist;
	/** Whether its swirling punch is charged to blast. */
	private boolean energized;
	private double lastSpeed;

	public NetherGauntlet(EntityType<? extends NetherGauntlet> type, Level level) {
		super(type, level, BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_6);
		this.setNoGravity(true);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.FLYING_SPEED, FLY_SPEED).add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.MAX_HEALTH, HEALTH)
			.add(Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK).add(Attributes.ATTACK_DAMAGE, ATTACK).add(Attributes.ARMOR, ARMOR);
	}

	/**
	 * Calls up a Nether Gauntlet at {@code at}, awake, and turned on {@code foe} if one is given: for the boss rush, or any
	 * other thing that wants one. Returns it, or null if it couldn't be made.
	 */
	public static @Nullable NetherGauntlet rise(ServerLevel level, Vec3 at, @Nullable LivingEntity foe) {
		NetherGauntlet gauntlet = NetherArena.NETHER_GAUNTLET.create(level, EntitySpawnReason.EVENT);
		if (gauntlet == null) {
			return null;
		}
		gauntlet.snapTo(at.x, at.y, at.z, foe != null ? BomdMath.yaw(foe.position().subtract(at)) : 0.0F, 0.0F);
		gauntlet.wake();
		if (foe != null) {
			gauntlet.setTarget(foe);
		}
		level.addFreshEntity(gauntlet);
		level.sendParticles(Fx.spark(RED, 1.0F), at.x, at.y + 2.0, at.z, 40, 1.0, 1.5, 1.0, 0.05);
		level.playSound(null, at.x, at.y, at.z, BomdSounds.GAUNTLET_IDLE, SoundSource.HOSTILE, 2.0F, 1.0F);
		return gauntlet;
	}

	/** Wakes it, as a blow would. */
	public void wake() {
		this.awake = true;
	}

	public boolean awake() {
		return this.awake;
	}

	@Override
	protected void registerGoals() {
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, false));
	}

	@Override
	protected int deathTicks() {
		return DEATH_TICKS;
	}

	@Override
	protected boolean barShown() {
		return this.awake;
	}

	@Override
	public boolean isNoGravity() {
		return true;
	}

	// ---- its tick ---------------------------------------------------------------------------------------------------

	@Override
	protected void serverTick(ServerLevel level) {
		if (!this.awake) {
			this.setTarget(null);
			this.setDeltaMovement(Vec3.ZERO);
			return;
		}
		if (this.energized) {
			Vec3 look = this.getLookAngle();
			Vec3 side = look.cross(BomdMath.Y);
			side = side.lengthSqr() < 1.0E-6 ? BomdMath.X : side.normalize();
			Vec3 off = BomdMath.rotate(side, look, this.random.nextInt(360));
			Vec3 at = this.getEyePosition().add(off);
			Vec3 spin = BomdMath.rotate(off, look, 90.0).scale(0.1);
			level.sendParticles(Fx.spark(RED, 0.5F), at.x, at.y, at.z, 0, spin.x, spin.y, spin.z, 1.0);
		}
		LivingEntity target = this.getTarget();
		if (target != null && target.isAlive()) {
			this.fly(target);
			if (--this.rest <= 0) {
				this.rest = this.move(level, target);
			}
		} else {
			if (this.rest < FIRST_REST) {
				this.rest = FIRST_REST;
				this.events.clear();
				this.fist = false;
				this.energized = false;
				this.play("idle");
			}
			BomdMath.cappedHeal(this, STAGES, IDLE_HEAL);
		}
	}

	private void fly(LivingEntity target) {
		Vec3 foe = target.position();
		Vec3 aim = this.flight.pick(way -> this.flight.clear(way) && this.flight.inRange(way, foe, NEAR, FAR));
		this.setDeltaMovement(this.getDeltaMovement().add(this.flight.steer(aim, this.getAttributeValue(Attributes.FLYING_SPEED), STEER_MASS)));
		Flight.face(this, target.getEyePosition());
	}

	@Override
	public void travel(Vec3 input) {
		Flight.travel(this, input, 0.85F);
	}

	@Override
	public void move(MoverType type, Vec3 movement) {
		// asleep, it hangs where it is
		super.move(type, this.awake ? movement : Vec3.ZERO);
	}

	@Override
	public int getArmorValue() {
		return this.getTarget() != null ? super.getArmorValue() : IDLE_ARMOR;
	}

	@Override
	public boolean canBeAffected(MobEffectInstance effect) {
		return !effect.getEffect().is(MobEffects.WITHER) && !effect.getEffect().is(MobEffects.POISON) && super.canBeAffected(effect);
	}

	@Override
	public boolean onClimbable() {
		return false;
	}

	// ---- its moves --------------------------------------------------------------------------------------------------

	private int move(ServerLevel level, LivingEntity target) {
		this.switchTarget();
		LivingEntity foe = this.getTarget() != null ? this.getTarget() : target;
		return switch (this.pick()) {
			case PUNCH -> this.punch(level, foe);
			case LASER -> this.laser(level, foe);
			case SWIRL -> this.swirl(level, foe);
			case BLIND -> this.blind(level);
		};
	}

	private Move pick() {
		float health = this.getHealth() / this.getMaxHealth();
		Move last = this.lastMoves.peekLast();
		double punch = 1.0;
		double laser = last == Move.LASER || health >= LASER_AT ? 0.0 : 0.7;
		double swirl = last == Move.SWIRL || health >= SWIRL_AT ? 0.0 : 0.7;
		double blind = this.lastMoves.contains(Move.BLIND) || health >= BLIND_AT ? 0.0 : 1.0;
		double roll = this.random.nextDouble() * (punch + laser + swirl + blind);
		Move move = (roll -= punch) < 0 ? Move.PUNCH : (roll -= laser) < 0 ? Move.LASER : (roll -= swirl) < 0 ? Move.SWIRL : Move.BLIND;
		this.lastMoves.addLast(move);
		while (this.lastMoves.size() > 4) {
			this.lastMoves.removeFirst();
		}
		return move;
	}

	private boolean gone() {
		return !this.isAlive() || this.getTarget() == null;
	}

	private void sound(ServerLevel level, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, this.getX(), this.getY(), this.getZ(), sound, SoundSource.HOSTILE, volume, pitch);
	}

	private float attack() {
		return (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
	}

	/** Breaks what stands in a box (mob griefing allowing) without drops, as the hand tears through. */
	private void tear(ServerLevel level, AABB box) {
		if (!level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			return;
		}
		for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
			var state = level.getBlockState(p);
			if (!state.isAir() && state.getDestroySpeed(level, p) >= 0.0F && state.getDestroySpeed(level, p) < 50.0F) {
				level.destroyBlock(p, false, this);
			}
		}
	}

	/** Speeds it toward {@code at}, cancelling whatever drift it had across that way (the old mod's accelerateTowardsTarget). */
	private void lunge(Vec3 at, double speed) {
		Vec3 dir = at.subtract(this.getEyePosition());
		if (dir.lengthSqr() < 1.0E-6) {
			return;
		}
		dir = dir.normalize();
		Vec3 v = this.getDeltaMovement();
		Vec3 across = v.subtract(dir.scale(v.dot(dir)));
		this.setDeltaMovement(v.add(dir.subtract(across).scale(speed)));
	}

	/** Each tick of a punch in flight: whatever it slams into bursts, and whoever it meets is struck and flung. */
	private void punching(ServerLevel level, boolean blast) {
		if ((this.horizontalCollision || this.verticalCollision) && this.lastSpeed > SLAM_SPEED) {
			if (blast && this.energized) {
				level.explode(this, this.getX(), this.getY(), this.getZ(), ENERGIZED_BLAST, true, Level.ExplosionInteraction.MOB);
				this.energized = false;
			} else {
				level.explode(this, this.getX(), this.getY(), this.getZ(), (float) (this.lastSpeed * PUNCH_BLAST), Level.ExplosionInteraction.MOB);
			}
		}
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox(), e -> e != this && e.isAlive())) {
			this.doHurtTarget(level, e);
			e.setDeltaMovement(e.getDeltaMovement().add(this.getDeltaMovement().scale(0.5)));
			e.needsSync = true;
		}
		this.lastSpeed = this.getDeltaMovement().length();
	}

	/** A fist flung at its foe. */
	private int punch(ServerLevel level, LivingEntity target) {
		this.play("punch");
		Vec3 at = this.getEyePosition().add(target.position().subtract(this.getEyePosition()).scale(1.2));
		BlockPos ahead = BlockPos.containing(this.position().add(this.getLookAngle()));
		this.tear(level, new AABB(Vec3.atCenterOf(ahead.offset(-1, -1, -1)), Vec3.atCenterOf(ahead.offset(1, 2, 1))).inflate(0.5));
		this.setDeltaMovement(this.getDeltaMovement().add(0.0, 0.7, 0.0));
		this.events.add(12, () -> this.sound(level, BomdSounds.GAUNTLET_CLINK, 2.0F, BomdMath.pitch(this.random) * 0.8F), this::gone);
		double[] push = {0.6};
		this.events.add(16, 15, () -> {
			this.lunge(at, push[0]);
			push[0] = 0.32;
		}, () -> this.position().distanceToSqr(at) < 9.0 || this.gone());
		this.events.add(16, 40, () -> this.punching(level, false), this::gone);
		this.events.add(7, () -> this.fist = true, this::gone);
		this.events.add(56, () -> this.play("punch_stop"), this::gone);
		this.events.add(64, () -> this.fist = false);
		return 80;
	}

	/** A swirl into a charged punch that blasts and burns where it lands. */
	private int swirl(ServerLevel level, LivingEntity target) {
		this.play("swirl_punch");
		Vec3 at = this.getEyePosition().add(target.getBoundingBox().getCenter().subtract(this.getEyePosition()).scale(1.2));
		this.setDeltaMovement(this.getDeltaMovement().add(0.0, 0.7, 0.0));
		this.sound(level, BomdSounds.GAUNTLET_SPIN_PUNCH, 2.0F, 1.0F);
		this.energized = true;
		this.events.add(7, () -> this.fist = true, this::gone);
		double[] push = {0.6};
		this.events.add(30, 15, () -> {
			this.lunge(at, push[0]);
			push[0] = 0.4;
		}, () -> this.position().distanceToSqr(at) < 9.0 || this.gone());
		this.events.add(30, 30, () -> this.punching(level, true), this::gone);
		this.events.add(60, () -> {
			this.fist = false;
			this.energized = false;
		});
		return 80;
	}

	/** A laser out of the eye in its palm, a little behind its foe, that burns through what's between. */
	private int laser(ServerLevel level, LivingEntity target) {
		this.play("laser");
		this.sound(level, BomdSounds.GAUNTLET_LASER_CHARGE, 3.0F, 1.0F);
		this.events.add(0, 85, () -> {
			Vec3 look = this.getLookAngle();
			Vec3 side = look.cross(BomdMath.Y);
			side = side.lengthSqr() < 1.0E-6 ? BomdMath.X : side.normalize();
			for (int i = 0; i < 2; i++) {
				Vec3 off = BomdMath.rotate(side, look, this.random.nextInt(360));
				Vec3 at = this.getEyePosition().add(off).add(look.scale(0.5));
				Vec3 v = off.scale(-0.07).add(this.getDeltaMovement().scale(1.2));
				level.sendParticles(Fx.spark(RED, 0.6F), at.x, at.y, at.z, 0, v.x, v.y, v.z, 1.0);
			}
		}, this::gone);
		List<Vec3> trail = new ArrayList<>();
		this.events.add(25, 60, () -> {
			trail.add(target.getBoundingBox().getCenter());
			if (trail.size() > LASER_LAG) {
				this.burn(level, trail.remove(0));
			}
		}, this::gone);
		this.events.add(85, () -> {
			trail.clear();
			this.play("laser_stop");
		}, () -> !this.isAlive());
		return 120;
	}

	private void burn(ServerLevel level, Vec3 toward) {
		Vec3 eye = this.getEyePosition();
		Vec3 dir = toward.subtract(eye);
		if (dir.lengthSqr() < 1.0E-6) {
			return;
		}
		Vec3 far = eye.add(dir.normalize().scale(LASER_REACH));
		BlockHitResult hit = level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		Vec3 end = far;
		if (hit.getType() == HitResult.Type.BLOCK) {
			end = hit.getLocation();
			if (this.tickCount % 2 == 0) {
				this.tear(level, new AABB(end, end).inflate(0.1));
			}
		}
		Fx.beam(level, eye, end, 0.25F, RED, 2);
		Vec3 stop = end;
		AABB along = new AABB(eye, stop).inflate(1.0);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, along, e -> e != this && e.isAlive())) {
			if (e.getBoundingBox().inflate(0.3).clip(eye, stop).isPresent()) {
				e.hurtServer(level, level.damageSources().mobAttack(this), this.attack() * LASER_SHARE);
			}
		}
	}

	/** A darkness cast on every player near: an eye turns round each of them, and soon after they're blind. */
	private int blind(ServerLevel level) {
		this.play("cast");
		this.sound(level, BomdSounds.GAUNTLET_CAST, 3.0F, 1.0F);
		this.events.add(10, () -> this.fist = true, this::gone);
		this.events.add(43, () -> this.fist = false);
		this.events.add(0, 10, () -> {
			for (int i = 0; i < 4; i++) {
				Vec3 at = this.getEyePosition().add(BomdMath.randVec(this.random).normalize().scale(2.0));
				Vec3 v = BomdMath.randVec(this.random).scale(0.05).add(0.0, 0.05, 0.0);
				level.sendParticles(Fx.mote(DARK_RED, 0.5F), at.x, at.y, at.z, 0, v.x, v.y, v.z, 1.0);
			}
		}, this::gone);
		this.events.add(30, () -> {
			AABB near = new AABB(this.position(), this.position()).inflate(64.0, 32.0, 64.0);
			List<ServerPlayer> players = new ArrayList<>();
			for (ServerPlayer p : level.players()) {
				if (near.contains(p.position()) && !p.isSpectator() && !p.isCreative()) {
					players.add(p);
				}
			}
			for (ServerPlayer p : players) {
				this.events.add(0, 50, () -> {
					double a = Math.toRadians(p.tickCount * 8 % 360);
					for (int i = 0; i < 20; i += 4) {
						Vec3 at = p.position().add(Math.cos(a + i) * 1.0, i * 0.1, Math.sin(a + i) * 1.0);
						level.sendParticles(Fx.rune(RED, 0.5F), at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
					}
				}, () -> !p.isAlive() || this.gone());
			}
			this.events.add(50, () -> {
				for (ServerPlayer p : players) {
					p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 140), this);
				}
			}, this::gone);
		}, this::gone);
		return 80;
	}

	// ---- its hurts and death ----------------------------------------------------------------------------------------

	/** The eye in its palm: a little in front of where it looks from. */
	Vec3 eye() {
		return this.getEyePosition().add(this.getLookAngle().scale(0.5));
	}

	/**
	 * Whether a blow lands on the eye in its palm (the old mod's multipart hitboxes: only the eye takes harm). A melee blow
	 * lands if the striker is in front of it and aims near the eye; a shot, if it strikes near the eye; a blast, if it went
	 * off in front of it. With its fist closed, the eye is shut away.
	 */
	private boolean onEye(DamageSource source) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return true;
		}
		Vec3 look = this.getLookAngle();
		Vec3 eye = this.eye();
		if (source.is(DamageTypeTags.IS_EXPLOSION)) {
			Vec3 at = source.getSourcePosition();
			return at != null && at.subtract(eye).dot(look) > 0.0;
		}
		if (this.fist) {
			return false;
		}
		Entity direct = source.getDirectEntity();
		if (direct == null) {
			return true;
		}
		if (source.is(DamageTypeTags.IS_PROJECTILE)) {
			return direct.position().distanceTo(eye) < 1.6 || direct.getBoundingBox().getCenter().distanceTo(eye) < 1.6;
		}
		Vec3 from = direct.getEyePosition();
		if (from.subtract(eye).dot(look) <= 0.0) {
			return false;
		}
		Vec3 view = direct.getLookAngle();
		Vec3 to = eye.subtract(from);
		double along = to.dot(view);
		return along > 0.0 && to.subtract(view.scale(along)).length() < 1.0;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.is(DamageTypeTags.IS_FALL)) {
			return false;
		}
		if (!this.onEye(source)) {
			if (!source.is(DamageTypeTags.IS_PROJECTILE) && source.getDirectEntity() instanceof LivingEntity by) {
				by.knockback(0.5, this.getX() - by.getX(), this.getZ() - by.getZ(), source, 0.0F);
			}
			if (!source.is(DamageTypeTags.IS_FIRE)) {
				this.playSound(BomdSounds.GAUNTLET_CLINK, 1.0F, BomdMath.pitch(this.random));
			}
			this.wakeBy(source);
			return false;
		}
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt) {
			this.wakeBy(source);
		}
		return hurt;
	}

	private void wakeBy(DamageSource source) {
		if (!this.awake && source.getEntity() instanceof LivingEntity by && !(by instanceof Player p && (p.isCreative() || p.isSpectator()))) {
			this.awake = true;
			this.setTarget(by);
		}
	}

	@Override
	public void die(DamageSource source) {
		this.events.clear();
		this.fist = false;
		this.energized = false;
		this.play("death");
		super.die(source);
	}

	@Override
	protected void died(ServerLevel level) {
		Vec3 at = this.position();
		level.explode(null, at.x, at.y, at.z, DEATH_BLAST, Level.ExplosionInteraction.MOB);
		boolean griefing = level.getGameRules().get(GameRules.MOB_GRIEFING);
		for (int i = 0; i <= 4; i++) {
			Vec3 way = BomdMath.randVec(this.random);
			way = way.lengthSqr() < 1.0E-6 ? BomdMath.X : way.normalize();
			int length = 8 - i;
			int points = length * 2;
			BomdMath.line(at, at.add(way.scale(length)), points, (p, n) -> {
				BlockPos pos = BlockPos.containing(p);
				if (griefing || level.getBlockState(pos).canBeReplaced()) {
					level.setBlockAndUpdate(pos, n == points - 1 ? Blocks.ANCIENT_DEBRIS.defaultBlockState() : Blocks.NETHERRACK.defaultBlockState());
				}
			});
		}
		BlockPos chest = this.blockPosition().above();
		level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 2);
		if (level.getBlockEntity(chest) instanceof RandomizableContainerBlockEntity box) {
			box.setLootTable(NetherArena.LOOT, level.getRandom().nextLong());
		}
		BomdMath.dripXp(level, Events.of(level), XP, 0, XP_TICKS,
			() -> at.add(BomdMath.flat(BomdMath.randVec(level.getRandom()), BomdMath.Y).scale(2.0)));
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return BomdSounds.GAUNTLET_IDLE;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return BomdSounds.GAUNTLET_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return BomdSounds.GAUNTLET_DEATH;
	}

	@Override
	protected float getSoundVolume() {
		return 2.0F;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("BomdAwake", this.awake);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.awake = input.getBooleanOr("BomdAwake", false);
	}

	// ---- its looks --------------------------------------------------------------------------------------------------

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<NetherGauntlet>("action", 5, test -> test.setAndContinue(IDLE))
			.triggerableAnim("idle", IDLE)
			.triggerableAnim("punch", RawAnimation.begin().thenPlay("punch_start").thenLoop("punch_loop"))
			.triggerableAnim("punch_stop", RawAnimation.begin().thenPlay("punch_stop").thenLoop("idle"))
			.triggerableAnim("laser", RawAnimation.begin().thenPlay("laser_eye_start").thenLoop("laser_eye_loop"))
			.triggerableAnim("laser_stop", RawAnimation.begin().thenPlay("laser_eye_stop").thenLoop("idle"))
			.triggerableAnim("swirl_punch", RawAnimation.begin().thenPlay("swirl_punch").thenLoop("idle"))
			.triggerableAnim("cast", RawAnimation.begin().thenPlay("cast").thenLoop("idle"))
			.triggerableAnim("death", RawAnimation.begin().thenPlay("death")));
	}
}
