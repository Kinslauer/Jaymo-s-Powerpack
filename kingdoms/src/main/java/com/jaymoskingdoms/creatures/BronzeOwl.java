package com.jaymoskingdoms.creatures;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The bronze owl (Mythos track k6; Mythos &amp; Mortals' owl, MIT): one of the bronze watchers the labyrinth-builders set on
 * their marble temples (Lore: "The bronze owls"). It sleeps where it was set ({@link #dormant}), a statue that nothing hurts,
 * until someone holds a bronze core ({@link BronzeOwls#CORE}) to it: then it wakes, slowly, and serves whoever woke it.
 * <p>
 * Awake it never lands: it keeps at its owner's shoulder, or (empty hand on it) keeps a spot and drives off what comes within
 * {@link #GUARD_RANGE} of it. It dives at whatever hurts its owner or their foes, and at what comes for its owner. A bronze
 * ingot heals it {@link #BRONZE_HEAL}; it mends itself slowly besides. Fire does not touch it. Sneak with an empty hand on it
 * to fold it into an item ({@link BronzeOwls#FOLDED}), and set it down again where you like.
 * <p>
 * Two fittings ({@link BronzeOwls}: a Tinkerer studies a woken owl and fits them at a bench, anyone else pays the Mad
 * Tinkerer): the <b>owl's eye</b> lets its owner see through it and fly it ({@link #possess}, sneak and use a spyglass), and
 * the <b>bronze horn</b> lets it screech ({@link #screech}), a blast along its gaze that hurts and staggers. Mythos' own
 * numbers throughout (its {@code OwlSettings} defaults).
 */
public class BronzeOwl extends PathfinderMob {
	// ---- Mythos' numbers (OwlSettings defaults) ----
	static final double HEALTH = 40.0, DAMAGE = 4.0, FOLLOW = 32.0;
	/** A bronze ingot heals this much. */
	static final float BRONZE_HEAL = 10.0F;
	/** Half a heart every 45 seconds, on average. */
	static final int REGEN_ONE_IN = 20 * 45;
	/** How far round the spot it keeps it drives foes off (blocks). */
	static final double GUARD_RANGE = 12.0;
	/** The screech: its damage, reach (blocks), and the pause after one (ticks). */
	static final float SCREECH_DAMAGE = 7.0F;
	static final double SCREECH_RANGE = 18.0;
	static final int SCREECH_COOLDOWN = 4 * 20;
	/** Seeing through it: how long (ticks), the pause after (ticks), and how far from your body it may fly (blocks). */
	static final int SIGHT_TICKS = 30 * 20, SIGHT_COOLDOWN = 10 * 20;
	static final double SIGHT_LEASH = 56.0;

	// ---- our own (Mythos' flight came from its library; these are Claude's) ----
	/** The wake (ticks): Mythos' "awake" animation is 2.8 s long. */
	static final int WAKE_TICKS = 56;
	/** How a screech gathers before it goes (ticks), how wide it reaches round its line (blocks), and how long it staggers (ticks). */
	static final int SCREECH_CHARGE = 12, STAGGER_TICKS = 30;
	static final double SCREECH_WIDTH = 1.6;
	/** Flight: cruising, diving and hovering speeds (blocks/tick). */
	static final double CRUISE = 0.45, DIVE_SPEED = 0.75, HOVER = 0.25;
	/** How far from its owner it may fight (blocks), and how far it falls behind before it comes straight back. */
	static final double LEASH = 24.0, CATCH_UP = 28.0;
	/** Shut in, or behind a wall: no nearer its owner (blocks) for this long (ticks) and out of their sight, it catches up the same way. */
	static final double HEADWAY = 1.0;
	static final int STUCK_TICKS = 40;
	/** Flown by its owner: top speed, and climb and sink speed (blocks/tick); how far a strike reaches for its foe (blocks). */
	static final double PILOT_SPEED = 0.6, PILOT_CLIMB = 0.35, STRIKE_REACH = 24.0;
	static final int STRIKE_TICKS = 40, ATTACK_COOLDOWN = 20;

	private static final EntityDataAccessor<Byte> FLAGS = SynchedEntityData.defineId(BronzeOwl.class, EntityDataSerializers.BYTE);
	static final int DORMANT = 1, WAKING = 2, DIVING = 4, SCREECHING = 8, GUARDING = 16, EYE = 32, HORN = 64, SEEN_THROUGH = 128;
	private static final byte HIT_EVENT = 73;

	/** (Client) one-off moves. */
	public final AnimationState wake = new AnimationState(), recover = new AnimationState(), hit = new AnimationState();
	private int lastFlags;

	@Nullable UUID owner;
	@Nullable Vec3 guardSpot;
	int wakeTicks, screechCooldown, screechCharge, attackCooldown, sightCooldown;
	/** Who looks through it now, how long is left, and what they are pressing ({@link BronzeOwls.Pilot}). */
	@Nullable ServerPlayer pilot;
	int sightLeft;
	float pilotYaw, pilotPitch;
	int pilotKeys;
	/** What it was sent at while flown, and for how much longer. */
	@Nullable LivingEntity strikeAt;
	int strikeTicks;

	public BronzeOwl(EntityType<? extends BronzeOwl> type, Level level) {
		super(type, level);
		this.xpReward = 0;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMobAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ATTACK_DAMAGE, DAMAGE)
			.add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.FLYING_SPEED, 0.6).add(Attributes.FOLLOW_RANGE, FOLLOW);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(1, new FightGoal());
		this.goalSelector.addGoal(2, new KeepGoal());
	}

	// ---- flags -------------------------------------------------------------------------------------------------------

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(FLAGS, (byte)0);
	}

	boolean flag(int bit) {
		return (this.entityData.get(FLAGS) & bit) != 0;
	}

	void setFlag(int bit, boolean on) {
		int now = this.entityData.get(FLAGS) & 0xFF;
		int next = on ? now | bit : now & ~bit;
		if (next != now) {
			this.entityData.set(FLAGS, (byte)next);
		}
	}

	/** Asleep on its plinth: a statue until a core wakes it. */
	public boolean dormant() {
		return this.flag(DORMANT);
	}

	/** Waking from its sleep (the first seconds after the core). */
	public boolean waking() {
		return this.flag(WAKING);
	}

	public boolean diving() {
		return this.flag(DIVING);
	}

	public boolean screeching() {
		return this.flag(SCREECHING);
	}

	public boolean guarding() {
		return this.flag(GUARDING);
	}

	/** It has the owl's eye fitted: its owner can see through it and fly it. */
	public boolean hasEye() {
		return this.flag(EYE);
	}

	/** It has the bronze horn fitted: it can screech. */
	public boolean hasHorn() {
		return this.flag(HORN);
	}

	/** Its owner is looking through it now. */
	public boolean seenThrough() {
		return this.flag(SEEN_THROUGH);
	}

	public void setDormant(boolean dormant) {
		this.setFlag(DORMANT, dormant);
		this.setNoGravity(!dormant);
	}

	/** Whether {@code player} woke it (it serves them). */
	public boolean ownedBy(Player player) {
		return this.owner != null && this.owner.equals(player.getUUID());
	}

	public @Nullable UUID owner() {
		return this.owner;
	}

	public @Nullable Player ownerPlayer() {
		return this.owner == null ? null : this.level().getPlayerByUUID(this.owner);
	}

	// ---- life --------------------------------------------------------------------------------------------------------

	@Override
	public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData data) {
		SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, data);
		// an egg sets down a sleeping owl, as the temples have them (a core wakes it)
		if (reason == EntitySpawnReason.SPAWN_ITEM_USE || reason == EntitySpawnReason.SPAWNER) {
			this.setDormant(true);
			this.setPersistenceRequired();
		}
		return result;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public boolean isPushable() {
		return !this.dormant() && super.isPushable();
	}

	@Override
	protected void doPush(Entity entity) {
		if (!this.dormant()) {
			super.doPush(entity);
		}
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	protected void checkFallDamage(double y, boolean onGround, net.minecraft.world.level.block.state.BlockState state, BlockPos pos) {
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		// a sleeping owl is a statue: only what breaks anything (and a creative hand) moves it
		if ((this.dormant() || this.waking()) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
			&& !(source.getEntity() instanceof Player p && p.isCreative())) {
			return false;
		}
		// its owner's stray blows glance off
		if (source.getEntity() instanceof Player p && this.ownedBy(p) && !p.isCreative()) {
			return false;
		}
		boolean hurt = super.hurtServer(level, source, damage);
		if (hurt) {
			level.broadcastEntityEvent(this, HIT_EVENT);
		}
		return hurt;
	}

	@Override
	public void handleEntityEvent(byte id) {
		if (id == HIT_EVENT) {
			this.hit.start(this.tickCount);
		} else {
			super.handleEntityEvent(id);
		}
	}

	@Override
	public void die(DamageSource source) {
		BronzeOwls.endSight(this);
		super.die(source);
	}

	@Override
	public void remove(Entity.RemovalReason reason) {
		if (!this.level().isClientSide()) {
			BronzeOwls.endSight(this);
		}
		super.remove(reason);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			int flags = this.entityData.get(FLAGS) & 0xFF;
			if ((flags & WAKING) != 0 && (this.lastFlags & WAKING) == 0) {
				this.wake.start(this.tickCount);
			}
			if ((flags & DIVING) == 0 && (this.lastFlags & DIVING) != 0) {
				this.recover.start(this.tickCount);
			}
			this.lastFlags = flags;
		}
		if (this.dormant() || this.waking()) {
			// a statue faces where it was set
			this.yBodyRot = this.getYRot();
			this.yHeadRot = this.getYRot();
			this.setDeltaMovement(this.getDeltaMovement().multiply(0.0, 1.0, 0.0));
		}
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.dormant()) {
			this.setNoGravity(false);
			return;
		}
		if (this.waking()) {
			if (this.tickCount % 4 == 0) {
				level.sendParticles(ParticleTypes.WAX_OFF, this.getX(), this.getY(0.6), this.getZ(), 3, 0.25, 0.3, 0.25, 0.02);
			}
			if (--this.wakeTicks <= 0) {
				this.setFlag(WAKING, false);
				this.setNoGravity(true);
				this.setDeltaMovement(0.0, 0.35, 0.0);
				this.playSound(BronzeOwls.RELEASE, 1.0F, 1.0F);
			}
			return;
		}
		this.setNoGravity(true);
		if (this.screechCooldown > 0) {
			this.screechCooldown--;
		}
		if (this.attackCooldown > 0) {
			this.attackCooldown--;
		}
		if (this.sightCooldown > 0) {
			this.sightCooldown--;
		}
		if (this.getHealth() < this.getMaxHealth() && this.random.nextInt(REGEN_ONE_IN) == 0) {
			this.heal(1.0F);
		}
		if (this.pilot != null) {
			this.flown(level);
			return;
		}
		if (this.tickCount % 10 == 0) {
			this.pickFoe();
		}
		if (this.tickCount % 18 == 0 && this.getDeltaMovement().lengthSqr() > 0.04) {
			this.playSound(BronzeOwls.FLAP, 0.4F, 0.9F + this.random.nextFloat() * 0.2F);
		}
	}

	// ---- waking ------------------------------------------------------------------------------------------------------

	/** {@code player} holds a core to it: it wakes, and serves them. */
	void wakeFor(ServerPlayer player) {
		this.setFlag(DORMANT, false);
		this.setFlag(WAKING, true);
		this.wakeTicks = WAKE_TICKS;
		this.owner = player.getUUID();
		this.setPersistenceRequired();
		this.playSound(BronzeOwls.AWAKE, 1.2F, 1.0F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.bronze_owl.woken"));
	}

	// ---- what a player does to it -----------------------------------------------------------------------------------

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		if (!(player instanceof ServerPlayer sp) || !(this.level() instanceof ServerLevel level)) {
			return InteractionResult.SUCCESS;
		}
		ItemStack held = player.getItemInHand(hand);
		if (this.dormant()) {
			if (held.is(BronzeOwls.CORE)) {
				held.consume(1, player);
				this.wakeFor(sp);
				return InteractionResult.SUCCESS_SERVER;
			}
			sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.bronze_owl.sleeps"));
			return InteractionResult.SUCCESS_SERVER;
		}
		if (this.waking()) {
			return InteractionResult.PASS;
		}
		if (!this.ownedBy(player)) {
			sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.bronze_owl.not_yours"));
			return InteractionResult.SUCCESS_SERVER;
		}
		if (BronzeOwls.bronze(held)) {
			if (this.getHealth() >= this.getMaxHealth()) {
				return InteractionResult.PASS;
			}
			this.heal(BRONZE_HEAL);
			held.consume(1, player);
			level.sendParticles(ParticleTypes.WAX_ON, this.getX(), this.getY(0.5), this.getZ(), 10, 0.3, 0.3, 0.3, 0.08);
			this.playSound(BronzeOwls.PERCH, 1.0F, 1.2F);
			return InteractionResult.SUCCESS_SERVER;
		}
		BronzeOwls.Fitting fitting = BronzeOwls.Fitting.of(held);
		if (fitting != null) {
			BronzeOwls.benchFit(sp, this, fitting);
			return InteractionResult.SUCCESS_SERVER;
		}
		if (held.isEmpty()) {
			if (player.isShiftKeyDown()) {
				BronzeOwls.fold(sp, this);
			} else {
				this.toggleGuard(sp);
			}
			return InteractionResult.SUCCESS_SERVER;
		}
		return InteractionResult.PASS;
	}

	void toggleGuard(ServerPlayer player) {
		boolean guard = !this.guarding();
		this.setFlag(GUARDING, guard);
		this.guardSpot = guard ? this.position() : null;
		this.setTarget(null);
		player.sendOverlayMessage(Component.translatable(guard ? "message.jaymoskingdoms.bronze_owl.guarding" : "message.jaymoskingdoms.bronze_owl.following"));
	}

	/** Fits {@code fitting}; false if it has it already. */
	boolean fit(BronzeOwls.Fitting fitting) {
		int bit = fitting == BronzeOwls.Fitting.EYE ? EYE : HORN;
		if (this.flag(bit)) {
			return false;
		}
		this.setFlag(bit, true);
		if (this.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.WAX_ON, this.getX(), this.getY(0.6), this.getZ(), 16, 0.3, 0.3, 0.3, 0.1);
			this.playSound(net.minecraft.sounds.SoundEvents.SMITHING_TABLE_USE, 1.0F, 1.2F);
		}
		return true;
	}

	// ---- foes --------------------------------------------------------------------------------------------------------

	/** Whom it would fight for its owner: not its owner, not a player (a guard dog's quarrel is the owner's to start), no other owl. */
	boolean mayFight(LivingEntity foe) {
		return foe != this && foe.isAlive() && !(foe instanceof BronzeOwl) && !(foe instanceof Player p && (this.ownedBy(p) || p.isCreative() || p.isSpectator()))
			&& !(this.owner != null && foe instanceof net.minecraft.world.entity.OwnableEntity o && this.owner.equals(o.getOwnerReference() == null ? null : o.getOwnerReference().getUUID()));
	}

	private void pickFoe() {
		LivingEntity target = this.getTarget();
		Player owner = this.ownerPlayer();
		Vec3 home = this.guarding() && this.guardSpot != null ? this.guardSpot : owner != null ? owner.position() : this.position();
		double reach = this.guarding() ? GUARD_RANGE : LEASH;
		if (target != null && (!target.isAlive() || target.position().distanceTo(home) > reach + 8.0)) {
			this.setTarget(null);
			target = null;
		}
		if (target != null) {
			return;
		}
		if (owner != null && !this.guarding()) {
			// who hurt its owner, or whom its owner went for, lately
			LivingEntity by = owner.getLastHurtByMob();
			if (by != null && owner.tickCount - owner.getLastHurtByMobTimestamp() < 100 && this.mayFight(by) && by.distanceTo(owner) < LEASH) {
				this.setTarget(by);
				return;
			}
			LivingEntity hit = owner.getLastHurtMob();
			if (hit != null && owner.tickCount - owner.getLastHurtMobTimestamp() < 100 && this.mayFight(hit) && hit.distanceTo(owner) < LEASH
				&& !(hit instanceof Player)) {
				this.setTarget(hit);
				return;
			}
		}
		// what comes for its owner, or into the spot it keeps
		AABB box = new AABB(home, home).inflate(this.guarding() ? GUARD_RANGE : 12.0);
		LivingEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (Mob mob : this.level().getEntitiesOfClass(Mob.class, box, m -> m instanceof Enemy && this.mayFight(m))) {
			boolean threat = this.guarding() || owner != null && mob.getTarget() == owner;
			double d = mob.distanceToSqr(home);
			if (threat && d < bestDist && this.hasLineOfSight(mob)) {
				best = mob;
				bestDist = d;
			}
		}
		if (best != null) {
			this.setTarget(best);
		}
	}

	// ---- flight ------------------------------------------------------------------------------------------------------

	/** Steers toward a point at up to {@code speed}, easing its motion round, and turns to its heading. */
	void steer(Vec3 to, double speed, double ease) {
		Vec3 d = to.subtract(this.position());
		double length = d.length();
		Vec3 want = length < 1.0E-3 ? Vec3.ZERO : d.scale(Math.min(speed, length) / length);
		Vec3 now = this.getDeltaMovement();
		Vec3 next = now.add(want.subtract(now).scale(ease));
		if (this.horizontalCollision) {
			next = new Vec3(next.x, Math.max(next.y, 0.25), next.z);
		}
		this.setDeltaMovement(next);
		if (next.horizontalDistanceSqr() > 1.0E-3) {
			this.face(next.x, next.z);
		}
	}

	void face(double dx, double dz) {
		float yaw = (float)(Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		this.setYRot(Mth.approachDegrees(this.getYRot(), yaw, 14.0F));
		this.yBodyRot = this.getYRot();
		this.yHeadRot = this.getYRot();
	}

	/** It keeps by its owner's shoulder, or over the spot it guards. */
	final class KeepGoal extends Goal {
		private int wander, stuck;
		private double nearest = Double.MAX_VALUE;
		private Vec3 offset = Vec3.ZERO;

		KeepGoal() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			BronzeOwl o = BronzeOwl.this;
			return !o.dormant() && !o.waking() && o.pilot == null && o.getTarget() == null;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			BronzeOwl o = BronzeOwl.this;
			if (--this.wander <= 0) {
				this.wander = 60 + o.random.nextInt(80);
				double a = o.random.nextDouble() * Math.PI * 2.0;
				this.offset = new Vec3(Math.cos(a) * 1.6, 0.0, Math.sin(a) * 1.6);
			}
			Vec3 spot;
			if (o.guarding() && o.guardSpot != null) {
				spot = o.guardSpot.add(this.offset.scale(1.5)).add(0.0, 1.5, 0.0);
			} else {
				Player owner = o.ownerPlayer();
				if (owner == null) {
					// its owner is away: it hovers where it is
					o.steer(o.position(), HOVER, 0.2);
					return;
				}
				if (owner.onGround() && (owner.distanceTo(o) > CATCH_UP || this.stuck(o, owner))) {
					Vec3 at = this.room(o, owner);
					if (at != null) {
						o.teleportTo(at.x, at.y, at.z);
						o.setDeltaMovement(Vec3.ZERO);
						return;
					}
				}
				spot = owner.position().add(this.offset).add(0.0, owner.getBbHeight() + 0.6, 0.0);
			}
			double far = o.position().distanceTo(spot);
			o.steer(spot, far > 6.0 ? CRUISE : HOVER, 0.15);
			Player owner = o.ownerPlayer();
			if (far < 2.0 && owner != null) {
				o.getLookControl().setLookAt(owner, 30.0F, 30.0F);
			}
		}

		/** Where it fits beside its owner: over the shoulder, or lower and closer in under a low roof or by a wall (null: nowhere). */
		private @Nullable Vec3 room(BronzeOwl o, Player owner) {
			for (double in = 1.0; in >= 0.0; in -= 0.5) {
				for (double up : new double[] {2.0, 1.2, 0.6, 0.1}) {
					Vec3 at = owner.position().add(this.offset.scale(in)).add(0.0, up, 0.0);
					if (o.level().noCollision(o, o.getDimensions(o.getPose()).makeBoundingBox(at))
						&& o.level().clip(new net.minecraft.world.level.ClipContext(owner.getEyePosition(), at.add(0.0, 0.4, 0.0),
							net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, owner)).getType()
							== net.minecraft.world.phys.HitResult.Type.MISS) {
						return at;
					}
				}
			}
			return null;
		}

		/** It flies straight at its owner, so a wall or a roof between them (its own temple's) holds it: no nearer for a while, and not in sight. */
		private boolean stuck(BronzeOwl o, Player owner) {
			double far = o.distanceTo(owner);
			if (far < 6.0 || far < this.nearest - HEADWAY) {
				this.nearest = far < 6.0 ? Double.MAX_VALUE : far;
				this.stuck = 0;
				return false;
			}
			if (++this.stuck < STUCK_TICKS) {
				return false;
			}
			this.stuck = 0;
			this.nearest = far;
			return !o.hasLineOfSight(owner);
		}
	}

	/** Its fight: up over the foe, a dive, a strike, back up; and, with the horn, a screech now and then. */
	final class FightGoal extends Goal {
		private static final int RISE = 0, DIVE = 1, CLIMB = 2;
		private int phase, phaseTicks;

		FightGoal() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			BronzeOwl o = BronzeOwl.this;
			LivingEntity t = o.getTarget();
			return !o.dormant() && !o.waking() && o.pilot == null && t != null && t.isAlive();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			this.phase = RISE;
			this.phaseTicks = 0;
		}

		@Override
		public void stop() {
			BronzeOwl.this.setFlag(DIVING, false);
			BronzeOwl.this.setFlag(SCREECHING, false);
			BronzeOwl.this.screechCharge = 0;
		}

		@Override
		public void tick() {
			BronzeOwl o = BronzeOwl.this;
			LivingEntity t = o.getTarget();
			if (t == null) {
				return;
			}
			o.getLookControl().setLookAt(t, 40.0F, 40.0F);
			// the screech, gathered on the wing, then let go down its gaze
			if (o.screechCharge > 0) {
				o.steer(o.position(), 0.0, 0.3);
				o.face(t.getX() - o.getX(), t.getZ() - o.getZ());
				if (--o.screechCharge == 0) {
					o.setFlag(SCREECHING, false);
					o.screech(t.getEyePosition().subtract(o.getEyePosition()).normalize());
				}
				return;
			}
			if (o.hasHorn() && o.screechCooldown == 0 && this.phase != DIVE && o.distanceTo(t) <= SCREECH_RANGE && o.hasLineOfSight(t)) {
				o.screechCharge = SCREECH_CHARGE;
				o.setFlag(SCREECHING, true);
				o.playSound(BronzeOwls.SCREECH_CHARGE, 1.0F, 1.0F);
				return;
			}
			this.phaseTicks++;
			switch (this.phase) {
				case RISE -> {
					Vec3 over = t.position().add(0.0, t.getBbHeight() + 4.0, 0.0);
					o.steer(over, CRUISE, 0.15);
					if (o.attackCooldown == 0 && (o.position().distanceTo(over) < 3.0 || this.phaseTicks > 60)) {
						this.phase = DIVE;
						this.phaseTicks = 0;
						o.setFlag(DIVING, true);
						o.playSound(BronzeOwls.DIVE, 1.0F, 1.0F);
					}
				}
				case DIVE -> {
					o.steer(t.getBoundingBox().getCenter(), DIVE_SPEED, 0.5);
					if (o.getBoundingBox().inflate(0.4).intersects(t.getBoundingBox()) && o.level() instanceof ServerLevel level) {
						o.doHurtTarget(level, t);
						o.attackCooldown = ATTACK_COOLDOWN;
						this.climb();
					} else if (this.phaseTicks > 30) {
						this.climb();
					}
				}
				default -> {
					o.steer(o.position().add(0.0, 1.0, 0.0), CRUISE, 0.2);
					if (this.phaseTicks > 12) {
						this.phase = RISE;
						this.phaseTicks = 0;
					}
				}
			}
		}

		private void climb() {
			this.phase = CLIMB;
			this.phaseTicks = 0;
			BronzeOwl.this.setFlag(DIVING, false);
		}
	}

	// ---- the screech ---------------------------------------------------------------------------------------------------

	/** Its screech down {@code dir}: what stands near that line, out to {@link #SCREECH_RANGE}, is hurt, thrown back and staggered. */
	void screech(Vec3 dir) {
		if (!(this.level() instanceof ServerLevel level) || !this.hasHorn()) {
			return;
		}
		this.screechCooldown = SCREECH_COOLDOWN;
		Vec3 from = this.getEyePosition();
		Vec3 to = from.add(dir.scale(SCREECH_RANGE));
		this.playSound(BronzeOwls.SCREECH_RELEASE, 1.6F, 1.0F);
		for (double s = 1.0; s <= SCREECH_RANGE; s += 1.5) {
			Vec3 p = from.add(dir.scale(s));
			level.sendParticles(ParticleTypes.SONIC_BOOM, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		AABB box = new AABB(from, to).inflate(SCREECH_WIDTH);
		List<LivingEntity> struck = level.getEntitiesOfClass(LivingEntity.class, box, e -> this.mayFight(e) && !(e instanceof Player p && !this.isFoeOfOwner(p)));
		for (LivingEntity e : struck) {
			Vec3 c = e.getBoundingBox().getCenter();
			double along = c.subtract(from).dot(dir);
			if (along < 0.0 || along > SCREECH_RANGE || c.distanceTo(from.add(dir.scale(along))) > SCREECH_WIDTH + e.getBbWidth() * 0.5) {
				continue;
			}
			if (e.hurtServer(level, this.damageSources().mobAttack(this), SCREECH_DAMAGE)) {
				e.push(dir.x * 0.6, 0.2, dir.z * 0.6);
				e.needsSync = true;
				if (!com.jaymoskingdoms.PowersCompat.stun(e, STAGGER_TICKS) && e instanceof Mob mob) {
					mob.setTarget(null);
					mob.getNavigation().stop();
				}
			}
		}
	}

	/** A player is fair game for its screech only when they are its owner's foe of the moment. */
	private boolean isFoeOfOwner(Player p) {
		return this.getTarget() == p;
	}

	// ---- flown by its owner ------------------------------------------------------------------------------------------

	/** {@code player} looks out through it for {@link #SIGHT_TICKS}. */
	void possess(ServerPlayer player) {
		this.pilot = player;
		this.sightLeft = SIGHT_TICKS;
		this.pilotYaw = player.getYRot();
		this.pilotPitch = player.getXRot();
		this.pilotKeys = 0;
		this.setTarget(null);
		this.setFlag(SEEN_THROUGH, true);
		this.playSound(BronzeOwls.FLAP, 1.0F, 1.0F);
	}

	/** Its owner lets go of it. */
	void release() {
		this.pilot = null;
		this.strikeAt = null;
		this.strikeTicks = 0;
		this.sightCooldown = SIGHT_COOLDOWN;
		this.setFlag(SEEN_THROUGH, false);
		this.setFlag(DIVING, false);
	}

	/** Its owner sent: where they look, the keys they hold, and a strike or a screech. */
	void pilotInput(float yaw, float pitch, int keys, int act) {
		this.pilotYaw = yaw;
		this.pilotPitch = Mth.clamp(pitch, -90.0F, 90.0F);
		this.pilotKeys = keys;
		if ((act & BronzeOwls.Pilot.SCREECH) != 0 && this.hasHorn() && this.screechCooldown == 0 && this.screechCharge == 0) {
			this.screechCharge = SCREECH_CHARGE;
			this.setFlag(SCREECHING, true);
			this.playSound(BronzeOwls.SCREECH_CHARGE, 1.0F, 1.0F);
		}
		if ((act & BronzeOwls.Pilot.STRIKE) != 0 && this.strikeAt == null && this.attackCooldown == 0) {
			Vec3 from = this.getEyePosition();
			Vec3 look = Vec3.directionFromRotation(this.pilotPitch, this.pilotYaw);
			Vec3 to = from.add(look.scale(STRIKE_REACH));
			EntityHitResult hit = ProjectileUtil.getEntityHitResult(this, from, to, this.getBoundingBox().expandTowards(look.scale(STRIKE_REACH)).inflate(1.0),
				e -> e instanceof LivingEntity l && l.isAlive() && e != this.pilot && !(e instanceof BronzeOwl), STRIKE_REACH * STRIKE_REACH);
			if (hit != null && hit.getEntity() instanceof LivingEntity foe) {
				this.strikeAt = foe;
				this.strikeTicks = STRIKE_TICKS;
				this.setFlag(DIVING, true);
				this.playSound(BronzeOwls.DIVE, 1.0F, 1.0F);
			}
		}
	}

	private void flown(ServerLevel level) {
		ServerPlayer p = this.pilot;
		if (p == null || p.isRemoved() || !p.isAlive() || p.level() != level || --this.sightLeft <= 0) {
			BronzeOwls.endSight(this);
			return;
		}
		this.setYRot(this.pilotYaw);
		this.yBodyRot = this.pilotYaw;
		this.yHeadRot = this.pilotYaw;
		this.setXRot(this.pilotPitch);
		if (this.screechCharge > 0) {
			this.setDeltaMovement(this.getDeltaMovement().scale(0.6));
			if (--this.screechCharge == 0) {
				this.setFlag(SCREECHING, false);
				this.screech(Vec3.directionFromRotation(this.pilotPitch, this.pilotYaw));
			}
			return;
		}
		if (this.strikeAt != null) {
			LivingEntity foe = this.strikeAt;
			if (!foe.isAlive() || --this.strikeTicks <= 0) {
				this.strikeAt = null;
				this.setFlag(DIVING, false);
			} else {
				Vec3 at = foe.getBoundingBox().getCenter();
				Vec3 d = at.subtract(this.position()).normalize().scale(DIVE_SPEED);
				this.setDeltaMovement(d);
				if (this.getBoundingBox().inflate(0.4).intersects(foe.getBoundingBox())) {
					this.doHurtTarget(level, foe);
					this.attackCooldown = ATTACK_COOLDOWN;
					this.strikeAt = null;
					this.setFlag(DIVING, false);
					this.setDeltaMovement(this.getDeltaMovement().scale(-0.4).add(0.0, 0.3, 0.0));
				}
				return;
			}
		}
		Vec3 look = Vec3.directionFromRotation(0.0F, this.pilotYaw);
		Vec3 side = new Vec3(-look.z, 0.0, look.x);
		Vec3 want = Vec3.ZERO;
		int k = this.pilotKeys;
		if ((k & BronzeOwls.Pilot.FORWARD) != 0) {
			// forward goes where its owner looks, up or down too
			want = want.add(Vec3.directionFromRotation(this.pilotPitch, this.pilotYaw));
		}
		if ((k & BronzeOwls.Pilot.BACK) != 0) {
			want = want.subtract(look.scale(0.6));
		}
		if ((k & BronzeOwls.Pilot.LEFT) != 0) {
			want = want.subtract(side.scale(0.7));
		}
		if ((k & BronzeOwls.Pilot.RIGHT) != 0) {
			want = want.add(side.scale(0.7));
		}
		double len = want.length();
		want = len < 1.0E-3 ? Vec3.ZERO : want.scale(PILOT_SPEED / Math.max(1.0, len));
		double up = ((k & BronzeOwls.Pilot.UP) != 0 ? PILOT_CLIMB : 0.0) - ((k & BronzeOwls.Pilot.DOWN) != 0 ? PILOT_CLIMB : 0.0);
		want = want.add(0.0, up, 0.0);
		// never farther from the body than it may go: past it, it is pulled back
		Vec3 body = p.position();
		Vec3 off = this.position().subtract(body);
		if (off.length() > SIGHT_LEASH) {
			want = want.add(off.normalize().scale(-PILOT_SPEED));
		}
		Vec3 now = this.getDeltaMovement();
		this.setDeltaMovement(now.add(want.subtract(now).scale(0.25)));
	}

	// ---- saving ------------------------------------------------------------------------------------------------------

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("Dormant", this.dormant());
		output.putBoolean("Waking", this.waking());
		output.putInt("WakeTicks", this.wakeTicks);
		output.putBoolean("Guarding", this.guarding());
		output.putBoolean("Eye", this.hasEye());
		output.putBoolean("Horn", this.hasHorn());
		if (this.owner != null) {
			output.putString("OwlOwner", this.owner.toString());
		}
		if (this.guardSpot != null) {
			output.putBoolean("HasGuard", true);
			output.putDouble("GuardX", this.guardSpot.x);
			output.putDouble("GuardY", this.guardSpot.y);
			output.putDouble("GuardZ", this.guardSpot.z);
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.setDormant(input.getBooleanOr("Dormant", false));
		this.setFlag(WAKING, input.getBooleanOr("Waking", false));
		this.wakeTicks = input.getIntOr("WakeTicks", 0);
		this.setFlag(GUARDING, input.getBooleanOr("Guarding", false));
		this.setFlag(EYE, input.getBooleanOr("Eye", false));
		this.setFlag(HORN, input.getBooleanOr("Horn", false));
		this.owner = input.getString("OwlOwner").map(s -> {
			try {
				return UUID.fromString(s);
			} catch (IllegalArgumentException e) {
				return null;
			}
		}).orElse(null);
		if (input.getBooleanOr("HasGuard", false)) {
			this.guardSpot = new Vec3(input.getDoubleOr("GuardX", 0.0), input.getDoubleOr("GuardY", 0.0), input.getDoubleOr("GuardZ", 0.0));
		} else {
			this.guardSpot = null;
		}
		if (this.guarding() && this.guardSpot == null) {
			this.setFlag(GUARDING, false);
		}
	}

	// ---- sounds ------------------------------------------------------------------------------------------------------

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return this.dormant() || this.waking() ? null : BronzeOwls.AMBIENT;
	}

	@Override
	public int getAmbientSoundInterval() {
		return 400;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return BronzeOwls.HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return BronzeOwls.DEATH;
	}

	@Override
	public SoundSource getSoundSource() {
		return SoundSource.NEUTRAL;
	}
}
