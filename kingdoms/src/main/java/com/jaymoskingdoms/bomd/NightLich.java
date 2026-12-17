package com.jaymoskingdoms.bomd;

import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Loaded;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.clock.WorldClock;

/**
 * The Night Lich, who keeps the frozen towers of the cold lands: Bosses of Mass Destruction's {@code LichEntity}
 * (LGPL-3.0, miyo6032), rewritten. It flies, keeping 15 to 30 blocks from its foe, and between rests throws a comet that
 * bursts where it lands, a volley of five frost missiles that slow, a phantom called up out of a rune by its foe, or
 * teleports away when its foe is too near or it can't see them. At three quarters, half and a quarter of its health it
 * rages: six comets in a ring, four volleys in crossing lines, and nine phantoms one after another. While it lives the
 * night won't end, and its phantoms die with it.
 */
public final class NightLich extends BomdBoss {
	static final double HEALTH = 300.0, MISSILE_DAMAGE = 9.0, FLY_SPEED = 5.0, FOLLOW = 64.0;
	static final float IDLE_HEAL = 0.2F;
	static final int XP = 1500;
	/** Its health stages (shares of its whole): crossing one makes it rage. */
	static final float[] STAGES = {0.0F, 0.25F, 0.5F, 0.75F, 1.0F};
	/** How far ahead it looks for a free way, how near and far it likes to keep from its foe, how far it wanders when idle. */
	static final double REACTION = 4.0, NEAR = 15.0, FAR = 30.0, WANDER = 50.0, STEER_MASS = 120.0;
	/** Its first rest before a move. */
	static final int FIRST_REST = 80;
	static final int COMET_DELAY = 60, COMET_REST = 80, RAGE_COMETS = 6, RAGE_FIRST = 60, RAGE_EACH = 30;
	static final int VOLLEY_DELAY = 46, VOLLEY_REST = 80, SLOW_TICKS = 100, SLOW_LEVEL = 2;
	static final int MINION_DELAY = 40, RUNE_TO_MINION = 40, MINION_REST = 80, RAGE_MINIONS = 9;
	static final int TELEPORT_SOUND = 10, TELEPORT_DELAY = 40, TELEPORT_REST = 80;
	static final float COMET_BLAST = 4.0F, VOLUME = 3.0F;
	static final int PHANTOM_HEALTH = 14, PHANTOM_SIZE = 2;
	/** The lich's blue. */
	static final int BLUE = 0x5AA0FF, PALE_BLUE = 0xB8DCFF;

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
	static final RawAnimation FLOAT = RawAnimation.begin().thenLoop("float");
	static final RawAnimation SKULL = RawAnimation.begin().thenLoop("skull_float");
	static final RawAnimation BOOK = RawAnimation.begin().thenLoop("book_idle");

	enum Move {
		COMET, VOLLEY, MINION, TELEPORT, COMET_RAGE, VOLLEY_RAGE, MINION_RAGE
	}

	private final Flight flight = new Flight(this, REACTION);
	private final Deque<Move> rage = new ArrayDeque<>();
	private final Deque<Move> lastMoves = new ArrayDeque<>();
	private final Deque<Vec3> lastPlaces = new ArrayDeque<>();
	private int rest = FIRST_REST;
	private float healthBefore = -1;
	private boolean collides = true;

	public NightLich(EntityType<? extends NightLich> type, Level level) {
		super(type, level, BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.PROGRESS);
		this.setNoGravity(true);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.FLYING_SPEED, FLY_SPEED).add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.FOLLOW_RANGE, FOLLOW)
			.add(Attributes.ATTACK_DAMAGE, MISSILE_DAMAGE);
	}

	@Override
	protected void registerGoals() {
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, false));
	}

	@Override
	protected int deathTicks() {
		return 20;
	}

	@Override
	public boolean isNoGravity() {
		return true;
	}

	// ---- its tick ---------------------------------------------------------------------------------------------------

	@Override
	protected void serverTick(ServerLevel level) {
		this.eternalNight(level);
		this.lastPlaces.addLast(this.position());
		while (this.lastPlaces.size() > 10) {
			this.lastPlaces.removeFirst();
		}
		LivingEntity target = this.getTarget();
		if (target != null && target.isAlive()) {
			this.fly(target);
			if (--this.rest <= 0) {
				this.rest = this.move(level);
			}
		} else {
			if (this.rest < FIRST_REST) {
				this.rest = FIRST_REST;
				this.stopTriggeredAnim("action", null);
			}
			BomdMath.cappedHeal(this, STAGES, IDLE_HEAL);
			this.wander();
		}
	}

	/** The night lasts while it lives (the old mod's eternal night): in the Overworld, day turns back to midnight. */
	private void eternalNight(ServerLevel level) {
		if (level.dimension() != Level.OVERWORLD || this.tickCount % 20 != 0 || !level.isBrightOutside()) {
			return;
		}
		Optional<Holder<WorldClock>> clock = level.dimensionType().defaultClock();
		if (clock.isEmpty() || !level.getGameRules().get(GameRules.ADVANCE_TIME)) {
			return;
		}
		long now = level.getOverworldClockTime();
		level.getServer().clockManager().setTotalTicks(clock.get(), now - Math.floorMod(now, 24000L) + 16000L);
	}

	private void fly(LivingEntity target) {
		Vec3 foe = target.position();
		Vec3 aim = this.flight.pick(way -> this.flight.clear(way) && this.flight.inRange(way, foe, NEAR, FAR));
		this.setDeltaMovement(this.getDeltaMovement().add(this.flight.steer(aim, this.getAttributeValue(Attributes.FLYING_SPEED), STEER_MASS)));
		Flight.face(this, target.getEyePosition());
	}

	private void wander() {
		Vec3 home = this.idle();
		Vec3 aim = this.flight.pick(way -> this.flight.clear(way) && this.flight.inRange(way, home, -1.0, WANDER));
		Vec3 push = this.flight.steer(aim, this.getAttributeValue(Attributes.FLYING_SPEED), STEER_MASS);
		this.setDeltaMovement(this.getDeltaMovement().add(push));
		Flight.face(this, this.getEyePosition().add(push.scale(20.0)));
	}

	@Override
	public void travel(Vec3 input) {
		Flight.travel(this, input, 0.91F);
	}

	@Override
	public boolean canBeCollidedWith(net.minecraft.world.entity.@org.jspecify.annotations.Nullable Entity other) {
		return this.collides && super.canBeCollidedWith(other);
	}

	// ---- its moves --------------------------------------------------------------------------------------------------

	/** Plays its next move, and gives the rest after it (ticks). */
	private int move(ServerLevel level) {
		if (!(this.getTarget() instanceof ServerPlayer target)) {
			return FIRST_REST;
		}
		Move move = this.rage.isEmpty() ? this.pick(target) : this.rage.removeFirst();
		return switch (move) {
			case COMET -> this.comet(level, target);
			case VOLLEY -> this.volley(level, target);
			case MINION -> this.minion(level, target);
			case TELEPORT -> this.teleport(level, target);
			case COMET_RAGE -> this.cometRage(level, target);
			case VOLLEY_RAGE -> this.volleyRage(level, target);
			case MINION_RAGE -> this.minionRage(level, target);
		};
	}

	private Move pick(ServerPlayer target) {
		this.switchTarget();
		double travelled = 0;
		Vec3 prev = null;
		for (Vec3 p : this.lastPlaces) {
			if (prev != null) {
				travelled += prev.distanceTo(p);
			}
			prev = p;
		}
		double teleport = (this.inSight(target) ? 0.0 : 4.0) + (travelled > 0.25 ? 0.0 : 8.0) + (this.distanceTo(target) < 6.0 ? 8.0 : 0.0);
		double minion = this.lastMoves.contains(Move.MINION) ? 0.0 : 2.0;
		double total = 1.0 + 1.0 + minion + teleport;
		double roll = this.random.nextDouble() * total;
		Move move = (roll -= 1.0) < 0 ? Move.COMET : (roll -= 1.0) < 0 ? Move.VOLLEY : (roll -= minion) < 0 ? Move.MINION : Move.TELEPORT;
		this.lastMoves.addLast(move);
		while (this.lastMoves.size() > 4) {
			this.lastMoves.removeFirst();
		}
		return move;
	}

	/** Whether {@code target} can see it and faces it. */
	boolean inSight(LivingEntity target) {
		Vec3 eye = this.getEyePosition(), theirs = target.getEyePosition();
		boolean clear = this.level().clip(new ClipContext(eye, theirs, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
		return clear && target.getLookAngle().dot(eye.subtract(theirs)) > 0;
	}

	private boolean cancelled() {
		return this.isDeadOrDying() || this.getTarget() == null;
	}

	private void sound(ServerLevel level, SoundEvent sound, float volume) {
		level.playSound(null, this.getX(), this.getY(), this.getZ(), sound, SoundSource.HOSTILE, volume, 1.0F);
	}

	private Vec3 look() {
		Vec3 look = this.getLookAngle();
		return look.lengthSqr() < 1.0E-6 ? BomdMath.Z : look;
	}

	/** {@code offset} (x forward, y up, z to the side) turned to where it faces. */
	private Vec3 local(Vec3 offset) {
		Vec3 forward = this.look().normalize();
		Vec3 side = forward.cross(BomdMath.Y);
		side = side.lengthSqr() < 1.0E-6 ? BomdMath.X : side.normalize();
		Vec3 up = side.cross(forward).normalize();
		return forward.scale(offset.x).add(side.scale(offset.z)).add(up.scale(offset.y));
	}

	private int comet(ServerLevel level, ServerPlayer target) {
		this.play("summon_fireball");
		Vec3 offset = BomdMath.Y.scale(2.0);
		this.events.add(10, () -> this.sound(level, BomdSounds.COMET_PREPARE, VOLUME), this::cancelled);
		this.events.add(15, () -> Fx.orb(level, this.getEyePosition().add(offset), 0.6F, BLUE, COMET_DELAY - 15), this::cancelled);
		this.events.add(COMET_DELAY, () -> {
			this.throwComet(level, offset, target.getBoundingBox().getCenter());
			this.sound(level, BomdSounds.COMET_SHOOT, VOLUME);
		}, this::cancelled);
		return COMET_REST;
	}

	private void throwComet(ServerLevel level, Vec3 offset, Vec3 at) {
		Comet comet = new Comet(level, this, COMET_BLAST);
		comet.setPos(this.getEyePosition().add(offset));
		BomdMath.shoot(comet, at, 1.6F, 0.0F, 0.2);
	}

	private int cometRage(ServerLevel level, ServerPlayer target) {
		this.play("rage_mode");
		this.sound(level, BomdSounds.RAGE_PREPARE, 1.0F);
		Fx.ring(level, this.position().add(0, 1.5, 0), 4.0F, BLUE);
		List<Vec3> offsets = BomdMath.circle(3.0, RAGE_COMETS, this.look());
		for (int i = 0; i < offsets.size(); i++) {
			Vec3 offset = offsets.get(i);
			int at = RAGE_FIRST + i * RAGE_EACH;
			this.events.add(at - 30, () -> Fx.orb(level, this.getEyePosition().add(offset), 0.5F, BLUE, 30), this::cancelled);
			this.events.add(at, () -> {
				this.throwComet(level, offset, target.getBoundingBox().getCenter());
				this.sound(level, BomdSounds.COMET_SHOOT, VOLUME);
			}, this::cancelled);
		}
		return RAGE_FIRST + RAGE_COMETS * RAGE_EACH;
	}

	private List<Vec3> volleyOffsets() {
		return List.of(this.local(new Vec3(0, 1, 2)), this.local(new Vec3(0, 1.5, 1)), this.local(new Vec3(0, 2, 0)), this.local(new Vec3(0, 1.5, -1)),
			this.local(new Vec3(0, 1, -2)));
	}

	private void throwMissile(ServerLevel level, Vec3 offset, Vec3 at) {
		LichMissile missile = new LichMissile(level, this, SLOW_TICKS, SLOW_LEVEL);
		missile.setPos(this.getEyePosition().add(offset));
		BomdMath.shoot(missile, at, 1.6F, 0.0F, 0.2);
	}

	private int volley(ServerLevel level, ServerPlayer target) {
		this.play("summon_missiles");
		this.events.add(10, () -> this.sound(level, BomdSounds.MISSILE_PREPARE, 4.0F), this::cancelled);
		this.events.add(16, () -> {
			for (Vec3 o : this.volleyOffsets()) {
				Fx.orb(level, this.getEyePosition().add(o), 0.25F, BLUE, VOLLEY_DELAY - 16);
			}
		}, this::cancelled);
		this.events.add(VOLLEY_DELAY, () -> {
			Vec3 at = target.getBoundingBox().getCenter();
			for (Vec3 o : this.volleyOffsets()) {
				this.throwMissile(level, o, at.add(BomdMath.flat(o, BomdMath.Y)));
			}
			this.sound(level, BomdSounds.MISSILE_SHOOT, VOLUME);
		}, this::cancelled);
		return VOLLEY_REST;
	}

	private List<List<Vec3>> rageVolleys() {
		Vec3 start = this.local(new Vec3(3, 0, 4)), end = this.local(new Vec3(3, 0, -4));
		List<Vec3> across = new ArrayList<>();
		BomdMath.line(start, end, 9, (v, i) -> across.add(v));
		Vec3 axis = this.look();
		List<Vec3> upDown = across.stream().map(v -> BomdMath.rotate(v, axis, 90.0)).toList();
		List<Vec3> cross = new ArrayList<>(across);
		cross.addAll(upDown);
		List<Vec3> x = cross.stream().map(v -> BomdMath.rotate(v, axis, 45.0)).toList();
		return List.of(across, upDown, cross, x);
	}

	private int volleyRage(ServerLevel level, ServerPlayer target) {
		this.play("rage_mode");
		this.sound(level, BomdSounds.MISSILE_PREPARE, 4.0F);
		Fx.ring(level, this.position().add(0, 1.5, 0), 4.0F, BLUE);
		int volleys = 4;
		for (int i = 0; i < volleys; i++) {
			int n = i;
			this.events.add(RAGE_FIRST + n * RAGE_EACH - 30, () -> {
				for (Vec3 o : this.rageVolleys().get(n)) {
					level.sendParticles(Fx.mote(BLUE, 1.0F), this.getEyePosition().x + o.x, this.getEyePosition().y + o.y, this.getEyePosition().z + o.z, 3,
						0.1, 0.1, 0.1, 0.0);
				}
			}, this::cancelled);
			this.events.add(RAGE_FIRST + n * RAGE_EACH, () -> {
				Vec3 at = target.getBoundingBox().getCenter();
				for (Vec3 o : this.rageVolleys().get(n)) {
					this.throwMissile(level, o, at.add(o));
				}
				this.sound(level, BomdSounds.MISSILE_SHOOT, VOLUME);
			}, this::cancelled);
		}
		return RAGE_FIRST + volleys * RAGE_EACH;
	}

	private int minion(ServerLevel level, ServerPlayer target) {
		this.play("summon_minions");
		this.events.add(10, () -> Fx.sigil(level, this.position().add(0, 2.5, 0), 1.5F, BLUE, 30), this::cancelled);
		this.events.add(MINION_DELAY, () -> this.summonOne(level, target), this::cancelled);
		return MINION_REST;
	}

	private int minionRage(ServerLevel level, ServerPlayer target) {
		this.play("rage_mode");
		this.sound(level, BomdSounds.RAGE_PREPARE, 1.0F);
		int last = 0;
		for (int i = 0; i < RAGE_MINIONS; i++) {
			int sum = i * (i + 1) / 2;
			int at = 40 + i * 40 - sum * 3;
			last = at;
			this.events.add(at, () -> this.summonOne(level, target), this::cancelled);
		}
		return last + RUNE_TO_MINION;
	}

	/** Draws a rune 4 to 8 blocks from {@code target}, and a phantom rises from it a moment later. */
	private void summonOne(ServerLevel level, ServerPlayer target) {
		for (int i = 0; i < 30; i++) {
			Vec3 at = ranged(target.position(), 4.0, 8.0);
			AABB box = EntityTypes.PHANTOM.getDimensions().makeBoundingBox(at);
			if (fits(level, at, box)) {
				Fx.sigil(level, at, 1.5F, BLUE, RUNE_TO_MINION);
				level.playSound(null, at.x, at.y, at.z, BomdSounds.MINION_RUNE, SoundSource.HOSTILE, 1.0F, 1.0F);
				this.events.add(RUNE_TO_MINION, () -> {
					Phantom phantom = EntityTypes.PHANTOM.create(level, EntitySpawnReason.MOB_SUMMONED);
					if (phantom == null) {
						return;
					}
					phantom.setPhantomSize(PHANTOM_SIZE);
					phantom.getAttribute(Attributes.MAX_HEALTH).setBaseValue(PHANTOM_HEALTH);
					phantom.setHealth(PHANTOM_HEALTH);
					phantom.snapTo(at.x, at.y, at.z, this.random.nextFloat() * 360.0F, 0.0F);
					level.addFreshEntity(phantom);
					this.playSound(BomdSounds.MINION_SUMMON, 0.7F, 1.0F);
				}, this::cancelled);
				return;
			}
		}
	}

	private Vec3 ranged(Vec3 center, double min, double max) {
		Vec3 r = BomdMath.randVec(this.random).scale(max);
		double len = r.length();
		if (len < 1.0E-6) {
			return center.add(min, 0, 0);
		}
		return center.add(r.normalize().scale(Math.max(min, Math.min(max, len))));
	}

	private static boolean fits(ServerLevel level, Vec3 at, AABB box) {
		BlockPos pos = BlockPos.containing(at);
		return Loaded.made(level, pos) && !level.containsAnyLiquid(box) && level.noCollision(box) && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}

	private int teleport(ServerLevel level, ServerPlayer target) {
		this.teleportNear(level, target);
		return TELEPORT_REST;
	}

	/** Moves 20 to 35 blocks from {@code target}, where it can be seen if it can, after a moment's warning. */
	void teleportNear(ServerLevel level, ServerPlayer target) {
		AABB here = this.getBoundingBox();
		Vec3 found = null;
		for (int i = 0; i < 100 && found == null; i++) {
			Vec3 at = ranged(target.position(), 20.0, 35.0);
			if (fits(level, at, here.move(at.subtract(this.position()))) && this.inSight(target)) {
				found = at;
			}
		}
		if (found == null) {
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, target.blockPosition());
			Vec3 safe = Vec3.atBottomCenterOf(top);
			for (int i = 0; i < 100 && found == null; i++) {
				Vec3 at = ranged(safe, 20.0, 35.0);
				if (fits(level, at, here.move(at.subtract(this.position())))) {
					found = at;
				}
			}
		}
		if (found == null) {
			return;
		}
		Vec3 to = found;
		this.play("teleport");
		this.events.add(TELEPORT_SOUND, () -> {
			this.sound(level, BomdSounds.TELEPORT_PREPARE, VOLUME);
			this.collides = false;
			Fx.ring(level, this.position().add(0, 1.5, 0), 2.0F, BLUE);
			this.events.add(TELEPORT_DELAY - TELEPORT_SOUND, () -> {
				level.sendParticles(Fx.mote(BLUE, 1.2F), this.getX(), this.getY() + 1.5, this.getZ(), 30, 0.6, 1.0, 0.6, 0.02);
				this.teleportTo(to.x, to.y, to.z);
				this.play("unteleport");
				level.sendParticles(Fx.mote(BLUE, 1.2F), to.x, to.y + 1.5, to.z, 30, 0.6, 1.0, 0.6, 0.02);
				this.sound(level, BomdSounds.LICH_TELEPORT, 2.0F);
				this.collides = true;
			});
		}, this::cancelled);
	}

	// ---- its hurts and death ----------------------------------------------------------------------------------------

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		float before = this.getHealth() / this.getMaxHealth();
		boolean hurt = super.hurtServer(level, source, amount);
		float after = this.getHealth() / this.getMaxHealth();
		if (hurt) {
			for (float stage : STAGES) {
				if (before > stage && after <= stage && stage > 0.0F && stage < 1.0F) {
					this.rage.add(Move.COMET_RAGE);
					this.rage.add(Move.VOLLEY_RAGE);
					this.rage.add(Move.MINION_RAGE);
					break;
				}
			}
			if (this.getTarget() == null && source.getEntity() instanceof ServerPlayer by && this.isAlive()) {
				this.teleportNear(level, by);
			}
		}
		return hurt;
	}

	@Override
	public void die(DamageSource source) {
		if (this.level() instanceof ServerLevel level) {
			BomdMath.dripXp(level, this.events, XP, 0, 18, this::getEyePosition);
			for (Phantom phantom : level.getEntitiesOfClass(Phantom.class, this.getBoundingBox().inflate(100.0))) {
				phantom.kill(level);
			}
		}
		super.die(source);
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return BomdSounds.LICH_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return BomdSounds.LICH_DEATH;
	}

	@Override
	protected float getSoundVolume() {
		return 5.0F;
	}

	@Override
	public boolean onClimbable() {
		return false;
	}

	// ---- its looks --------------------------------------------------------------------------------------------------

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<NightLich>("action", 0, test -> test.setAndContinue(IDLE))
			.triggerableAnim("summon_fireball", RawAnimation.begin().thenPlay("summon_fireball"))
			.triggerableAnim("summon_missiles", RawAnimation.begin().thenPlay("summon_missiles"))
			.triggerableAnim("summon_minions", RawAnimation.begin().thenPlay("summon_minions"))
			.triggerableAnim("rage_mode", RawAnimation.begin().thenPlay("rage_mode"))
			.triggerableAnim("teleport", RawAnimation.begin().thenPlay("teleport").thenLoop("teleporting"))
			.triggerableAnim("unteleport", RawAnimation.begin().thenPlay("unteleport")));
		controllers.add(new AnimationController<NightLich>("skull_float", 0, test -> test.setAndContinue(SKULL)));
		controllers.add(new AnimationController<NightLich>("float", 0, test -> test.setAndContinue(FLOAT)));
		controllers.add(new AnimationController<NightLich>("book_idle", 0, test -> test.setAndContinue(BOOK)));
	}
}
