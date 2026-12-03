package com.jaymospowers.aether.halcyon;

import com.jaymospowers.core.fx.MagicFx;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Evenfall patch 4) Halcyon, the oldest whale (Lore.md "The oldest whale"), from Duskreach's sky whale (visbuilds,
 * credited in {@code docs/licenses/Duskreach.md}, used under Andy's ruling of 2026-11-30). Fifty blocks nose to tail
 * ({@link HalcyonBody}), she swims slow circles in the Aether's open sky over her home ({@link #home}), and her back is
 * a deck you walk on and are carried by ({@link HalcyonDeck}).
 * <ul>
 * <li><b>Wander</b>: circling her home, well above the lowland islands.</li>
 * <li><b>Called</b>: a sky town's bell rung by someone carrying gravitite ({@link HalcyonDirector#onBellRung}) brings
 * her to lie broadside beside the town's island ({@link #dock}).</li>
 * <li><b>Docked</b>: holding there for two minutes. Whoever steps onto her back wakes what is rooted in it: Malgrin
 * ({@link Malgrin}), and the fight begins.</li>
 * <li><b>Fight</b>: she circles the town with the fight on her back. Malgrin can make her roll or dive
 * ({@link #startManeuver}); crouch to keep your grip. Fall off, and she goes back to the bell.</li>
 * <li><b>Freed</b>: the rot lifts from her hide over a few seconds. She can be ridden by everyone who fought for her
 * ({@link HalcyonDirector#TOOK_PART}): use her, or blow the whalesong horn ({@code WhalesongHornItem}). Look to steer,
 * forward to swim, Jump to climb, sprint to soar.</li>
 * </ul>
 * She can't be hurt (only creative players and {@code /kill} touch her), never despawns and never takes fall damage.
 */
public class Halcyon extends Mob {
	public static final int WANDER = 0, CALLED = 1, DOCKED = 2, BOSS = 3, FREED = 4;
	public static final int MOVE_NONE = 0, MOVE_ROLL = 1, MOVE_DIVE = 2;

	// ---- tuning ----
	/** Circling her home: radius (blocks), speed (blocks a tick) and how fast she goes round (radians a tick). */
	static final double WANDER_RADIUS = 150.0, WANDER_SPEED = 0.32, WANDER_TURN = 0.0021;
	/** Circling the town while the fight is on (tighter, so a fall lands near the town). */
	static final double FIGHT_RADIUS = 90.0, FIGHT_SPEED = 0.3, FIGHT_TURN = 0.0027;
	/** Freed and riderless: a slow loop about the town she was freed at. */
	static final double FREE_RADIUS = 110.0, FREE_SPEED = 0.22, FREE_TURN = 0.0018;
	/** How high over the town's plaza her middle flies in the fight and once freed, and how far ahead and below a rider's
	 * flight looks for ground (blocks; they grow with her). */
	static final double FIGHT_ABOVE = 8.0 + 6.0 * HalcyonBody.SCALE, FREE_ABOVE = 18.0 + 6.0 * HalcyonBody.SCALE;
	static final double LOOK_AHEAD = 20.0 * HalcyonBody.SCALE, LOOK_BELOW = 8.0 * HalcyonBody.SCALE;
	/** Docked this long (ticks) with nobody aboard, she goes back to wandering. */
	static final int DOCK_TICKS = 2400;
	/** Ridden: the lowest and highest she'll go (blocks over and under the town's plaza). */
	static final int RIDE_FLOOR = 40, RIDE_CEILING = 160;

	private static final EntityDataAccessor<Integer> MODE = SynchedEntityData.defineId(Halcyon.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Float> CORRUPTION = SynchedEntityData.defineId(Halcyon.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> ROLL = SynchedEntityData.defineId(Halcyon.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Integer> MANEUVER = SynchedEntityData.defineId(Halcyon.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> MANEUVER_TICKS = SynchedEntityData.defineId(Halcyon.class, EntityDataSerializers.INT);

	/** Particles: the rot coming off her while it holds, the warm motes once it's gone. */
	static final MagicFx.Wisp ROT = new MagicFx.Wisp(0x3A2048, 1.2F, MagicFx.KIND_MIASMA), SUN_MOTE = new MagicFx.Wisp(0xFFD890, 0.8F, MagicFx.KIND_MOTE),
		WIND = new MagicFx.Wisp(0xE8F4FF, 0.6F, MagicFx.KIND_MOTE);

	private double loopAngle;
	private int modeTicks;
	private float maneuverBaseY;
	public float clientRoll, clientRollO;
	private int songCooldown = 200;
	/** Where she circles (x, z) and at what height; set by the director. */
	private double homeX, homeZ, cruiseY = Double.NaN;
	/** The town she's bound to now: its bell, where she lies beside it and facing which way, and the plaza's height. */
	private @Nullable BlockPos bell;
	private Vec3 dock = Vec3.ZERO;
	private float dockYaw;

	public Halcyon(EntityType<? extends Halcyon> type, Level level) {
		super(type, level);
		this.noPhysics = true;
		this.setNoGravity(true);
		this.setPersistenceRequired();
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 1000.0).add(Attributes.MOVEMENT_SPEED, 0.4).add(Attributes.FLYING_SPEED, 0.4);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(MODE, WANDER);
		builder.define(CORRUPTION, 1.0F);
		builder.define(ROLL, 0.0F);
		builder.define(MANEUVER, MOVE_NONE);
		builder.define(MANEUVER_TICKS, 0);
	}

	public int mode() {
		return this.entityData.get(MODE);
	}

	public void setMode(int mode) {
		this.entityData.set(MODE, mode);
		this.modeTicks = 0;
		if (mode != BOSS) {
			this.entityData.set(MANEUVER, MOVE_NONE);
			this.entityData.set(MANEUVER_TICKS, 0);
		}
	}

	public float corruption() {
		return this.entityData.get(CORRUPTION);
	}

	public void setCorruption(float c) {
		this.entityData.set(CORRUPTION, Mth.clamp(c, 0.0F, 1.0F));
	}

	public float roll() {
		return this.entityData.get(ROLL);
	}

	public int maneuver() {
		return this.entityData.get(MANEUVER);
	}

	public int maneuverTicks() {
		return this.entityData.get(MANEUVER_TICKS);
	}

	public boolean maneuvering() {
		return this.maneuver() != MOVE_NONE;
	}

	/** Where she circles, and how high. */
	public void setHome(double x, double z, double y) {
		this.homeX = x;
		this.homeZ = z;
		this.cruiseY = y;
	}

	/** Bind her to a town: its bell, where she lies beside it, and her heading there. */
	public void bindTown(BlockPos bell, Vec3 dock, float dockYaw) {
		this.bell = bell.immutable();
		this.dock = dock;
		this.dockYaw = dockYaw;
	}

	public @Nullable BlockPos bell() {
		return this.bell;
	}

	public void startManeuver(int kind) {
		if (this.maneuver() == MOVE_NONE) {
			this.entityData.set(MANEUVER, kind);
			this.entityData.set(MANEUVER_TICKS, 0);
			this.maneuverBaseY = (float)this.getY();
			this.level().playSound(null, this.blockPosition(), HalcyonSounds.WHALE_GROAN, SoundSource.HOSTILE, 6.0F, 0.8F);
		}
	}

	@Override
	public void tick() {
		super.tick();
		HalcyonDeck.seen(this.level().isClientSide());
		this.clientRollO = this.clientRoll;
		this.clientRoll += (this.roll() - this.clientRoll) * 0.35F;
		if (this.level() instanceof ServerLevel server) {
			this.serverTick(server);
		} else if (this.random.nextInt(this.corruption() > 0.5F ? 2 : 6) == 0) {
			Vec3 at = HalcyonBody.toWorld(this.position(), this.getYRot(), (-22.0 + this.random.nextDouble() * 34.0) * HalcyonBody.SCALE,
				(2.0 + this.random.nextDouble() * 4.0) * HalcyonBody.SCALE, (this.random.nextDouble() - 0.5) * 10.0 * HalcyonBody.SCALE);
			this.level().addParticle(this.corruption() > 0.5F ? ROT : SUN_MOTE, at.x, at.y, at.z, 0.0, -0.02, 0.0);
		}
	}

	private void serverTick(ServerLevel level) {
		this.modeTicks++;
		if (Double.isNaN(this.cruiseY)) {
			this.setHome(this.getX(), this.getZ(), this.getY());
		}
		if (this.maneuver() == MOVE_NONE && this.roll() != 0.0F) {
			this.entityData.set(ROLL, Mth.approach(this.roll(), 0.0F, 2.5F));
		}
		if (--this.songCooldown <= 0) {
			this.songCooldown = 500 + this.random.nextInt(600);
			level.playSound(null, this.blockPosition(), this.corruption() > 0.5F ? HalcyonSounds.WHALE_GROAN : HalcyonSounds.WHALE_SONG, SoundSource.NEUTRAL,
				12.0F, 0.85F + this.random.nextFloat() * 0.2F);
		}
		double plaza = this.bell == null ? this.cruiseY : this.bell.getY();
		switch (this.mode()) {
			case WANDER -> this.flyLoop(this.homeX, this.homeZ, WANDER_RADIUS, this.cruiseY, WANDER_SPEED, WANDER_TURN);
			case CALLED -> this.flyToDock();
			case DOCKED -> this.holdDock();
			case BOSS -> {
				this.flyLoop(this.centreX(), this.centreZ(), FIGHT_RADIUS, plaza + FIGHT_ABOVE, FIGHT_SPEED, FIGHT_TURN);
				this.tickManeuver();
			}
			case FREED -> {
				if (this.getControllingPassenger() == null) {
					this.flyLoop(this.centreX(), this.centreZ(), FREE_RADIUS, plaza + FREE_ABOVE, FREE_SPEED, FREE_TURN);
				}
			}
			default -> {
			}
		}
		if (this.mode() == FREED && this.corruption() > 0.0F && this.corruption() < 1.0F) {
			this.setCorruption(this.corruption() - 0.0125F);
		}
	}

	private double centreX() {
		return this.bell == null ? this.homeX : this.bell.getX() + 0.5;
	}

	private double centreZ() {
		return this.bell == null ? this.homeZ : this.bell.getZ() + 0.5;
	}

	private void flyLoop(double cx, double cz, double radius, double altitude, double speed, double angularSpeed) {
		this.loopAngle += angularSpeed;
		double a = this.loopAngle;
		Vec3 target = new Vec3(cx + Math.cos(a) * radius, altitude + Math.sin(a * 2.3) * 6.0, cz + Math.sin(a) * radius);
		this.steerToward(target, speed, 1.2F);
	}

	private void steerToward(Vec3 target, double speed, float maxTurn) {
		Vec3 to = target.subtract(this.position());
		double flat = Math.sqrt(to.x * to.x + to.z * to.z);
		float wantYaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		float yaw = Mth.approachDegrees(this.getYRot(), wantYaw, maxTurn);
		this.setYRot(yaw);
		this.yBodyRot = yaw;
		this.yHeadRot = yaw;
		double rad = Math.toRadians(yaw);
		double vy = Mth.clamp(to.y * 0.02, -0.25, 0.25);
		float pitch = (float)Mth.clamp(-Math.toDegrees(Math.atan2(vy, speed)), -20.0, 20.0);
		if (this.maneuver() == MOVE_NONE) {
			this.setXRot(Mth.approach(this.getXRot(), pitch, 1.0F));
		}
		Vec3 vel = new Vec3(-Math.sin(rad) * speed, vy, Math.cos(rad) * speed);
		if (flat < 1.0 && Math.abs(to.y) < 1.0) {
			vel = to.scale(0.2);
		}
		this.setDeltaMovement(vel);
		this.move(MoverType.SELF, vel);
	}

	private void flyToDock() {
		double d = this.position().distanceTo(this.dock);
		double speed = Mth.clamp(d * 0.02, 0.12, 0.55);
		this.steerToward(this.dock, speed, 2.0F);
		if (d < 2.5) {
			this.setMode(DOCKED);
			this.level().playSound(null, this.blockPosition(), HalcyonSounds.WHALE_GROAN, SoundSource.HOSTILE, 10.0F, 0.7F);
		}
	}

	private void holdDock() {
		Vec3 at = this.dock.add(0.0, Math.sin(this.modeTicks * 0.04) * 0.3, 0.0);
		this.setDeltaMovement(at.subtract(this.position()).scale(0.1));
		this.move(MoverType.SELF, this.getDeltaMovement());
		this.setYRot(Mth.approachDegrees(this.getYRot(), this.dockYaw, 1.5F));
		this.yBodyRot = this.getYRot();
		this.setXRot(Mth.approach(this.getXRot(), 0.0F, 1.0F));
		if (this.modeTicks > DOCK_TICKS) {
			this.setMode(WANDER);
		}
	}

	private void tickManeuver() {
		int kind = this.maneuver();
		if (kind == MOVE_NONE) {
			this.entityData.set(ROLL, Mth.approach(this.roll(), 0.0F, 2.5F));
			return;
		}
		int t = this.maneuverTicks() + 1;
		this.entityData.set(MANEUVER_TICKS, t);
		if (kind == MOVE_ROLL) {
			float target;
			if (t < 30) {
				target = (float)Math.sin(t * 1.3) * 4.0F;
			} else if (t < 70) {
				target = Mth.lerp((t - 30) / 40.0F, 0.0F, 36.0F);
			} else if (t < 120) {
				target = 36.0F + (float)Math.sin(t * 0.3) * 3.0F;
			} else if (t < 160) {
				target = Mth.lerp((t - 120) / 40.0F, 36.0F, 0.0F);
			} else {
				this.entityData.set(MANEUVER, MOVE_NONE);
				target = 0.0F;
			}
			this.entityData.set(ROLL, target);
		} else if (kind == MOVE_DIVE) {
			float pitch;
			if (t < 30) {
				pitch = (float)Math.sin(t * 1.1) * 2.0F;
			} else if (t < 80) {
				pitch = Mth.lerp((t - 30) / 50.0F, 0.0F, 28.0F);
			} else if (t < 120) {
				pitch = 28.0F;
			} else if (t < 180) {
				pitch = Mth.lerp((t - 120) / 60.0F, 28.0F, -18.0F);
			} else if (t < 220) {
				pitch = Mth.lerp((t - 180) / 40.0F, -18.0F, 0.0F);
			} else {
				this.entityData.set(MANEUVER, MOVE_NONE);
				pitch = 0.0F;
			}
			this.setXRot(pitch);
			double dy = t >= 30 && t < 120 ? -0.55 : t >= 120 && t < 220 ? 0.48 : 0.0;
			this.move(MoverType.SELF, new Vec3(0.0, dy, 0.0));
		}
	}

	/** A roll or a steep dive slides whoever stands on her back off it, unless they crouch to keep their grip. */
	public void applyDeckForces(Entity e, Vec3 local) {
		float roll = this.roll();
		float pitch = this.getXRot();
		boolean holding = e.isShiftKeyDown();
		Vec3 push = Vec3.ZERO;
		if (Math.abs(roll) > 12.0F) {
			double s = Math.sin(Math.toRadians(roll)) * (holding ? 0.004 : 0.11);
			push = push.add(HalcyonBody.toWorld(Vec3.ZERO, this.getYRot(), 0.0, 0.0, s));
		}
		if (pitch > 10.0F) {
			double s = Math.sin(Math.toRadians(pitch)) * (holding ? 0.003 : 0.09);
			push = push.add(HalcyonBody.toWorld(Vec3.ZERO, this.getYRot(), -s, 0.0, 0.0));
		}
		if (push.lengthSqr() > 0.0) {
			e.setDeltaMovement(e.getDeltaMovement().add(push));
			e.needsSync = true;
		}
	}

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (this.mode() == FREED && !this.isVehicle()) {
			if (this.level() instanceof ServerLevel && !HalcyonDirector.mayRide(player)) {
				return InteractionResult.PASS;
			}
			if (!this.level().isClientSide()) {
				player.startRiding(this);
			}
			return InteractionResult.SUCCESS;
		}
		return super.mobInteract(player, hand);
	}

	@Override
	public @Nullable LivingEntity getControllingPassenger() {
		return this.mode() == FREED && this.getFirstPassenger() instanceof Player p ? p : null;
	}

	@Override
	protected Vec3 getRiddenInput(Player controller, Vec3 selfInput) {
		return new Vec3(controller.xxa, controller.isJumping() ? 1.0F : 0.0F, controller.zza);
	}

	@Override
	protected void tickRidden(Player controller, Vec3 riddenInput) {
		super.tickRidden(controller, riddenInput);
		float yaw = Mth.approachDegrees(this.getYRot(), controller.getYRot(), 2.4F);
		float pitch = Mth.clamp(controller.getXRot() * 0.6F, -30.0F, 30.0F);
		this.setRot(yaw, Mth.approach(this.getXRot(), pitch, 1.5F));
		this.yRotO = this.yBodyRot = this.yHeadRot = yaw;
		float bank = Mth.clamp(Mth.wrapDegrees(controller.getYRot() - yaw) * 0.6F, -30.0F, 30.0F);
		this.entityData.set(ROLL, Mth.approach(this.roll(), -bank, 1.2F));
	}

	@Override
	public void travel(Vec3 input) {
		if (!(this.getControllingPassenger() instanceof Player p)) {
			super.travel(input);
			return;
		}
		double rad = Math.toRadians(this.getYRot());
		double pr = Math.toRadians(this.getXRot());
		boolean boost = p.isSprinting();
		double target = input.z > 0.0 ? boost ? 1.25 : 0.75 : input.z < 0.0 ? 0.08 : 0.35;
		double speed = Mth.lerp(0.05, this.getDeltaMovement().horizontalDistance(), target);
		double vy = -Math.sin(pr) * speed + input.y * 0.3;
		// keep clear of the ground ahead, and within the sky's band
		BlockPos ahead = BlockPos.containing(this.getX() - Math.sin(rad) * LOOK_AHEAD, this.getY() - LOOK_BELOW, this.getZ() + Math.cos(rad) * LOOK_AHEAD);
		if (!this.level().getBlockState(ahead).isAir() || !this.level().getBlockState(this.blockPosition().below((int)LOOK_BELOW)).isAir()) {
			vy = Math.max(vy, 0.35);
		}
		double plaza = this.bell == null ? this.cruiseY : this.bell.getY();
		if (!Double.isNaN(plaza)) {
			if (this.getY() < plaza - RIDE_FLOOR) {
				vy = Math.max(vy, 0.3);
			}
			if (this.getY() > plaza + RIDE_CEILING) {
				vy = Math.min(vy, 0.0);
			}
		}
		Vec3 vel = new Vec3(-Math.sin(rad) * Math.cos(pr) * speed, vy, Math.cos(rad) * Math.cos(pr) * speed);
		this.setDeltaMovement(vel);
		this.move(MoverType.SELF, vel);
		if (this.level().isClientSide() && boost && this.random.nextInt(2) == 0) {
			Vec3 w = this.position().add(this.random.nextGaussian() * 6.0, 4.0 + this.random.nextGaussian() * 2.0, this.random.nextGaussian() * 6.0);
			this.level().addParticle(WIND, w.x, w.y, w.z, -vel.x * 2.0, -vel.y * 2.0, -vel.z * 2.0);
		}
	}

	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
		float top = HalcyonBody.deckHeight((float)HalcyonBody.SADDLE.x, 0.0F);
		return HalcyonBody.toWorld(Vec3.ZERO, this.getYRot(), HalcyonBody.SADDLE.x, top, 0.0);
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return this.getPassengers().isEmpty() && this.mode() == FREED;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		return (source.isCreativePlayer() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) && super.hurtServer(level, source, damage);
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean isPickable() {
		return this.mode() == FREED;
	}

	@Override
	public boolean removeWhenFarAway(double distSqr) {
		return false;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 409600.0;
	}

	@Override
	protected void doPush(Entity entity) {
	}

	@Override
	public boolean causeFallDamage(double fallDistance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("Mode", this.mode());
		output.putFloat("Corruption", this.corruption());
		output.putFloat("LoopAngle", (float)this.loopAngle);
		output.putDouble("HomeX", this.homeX);
		output.putDouble("HomeZ", this.homeZ);
		if (!Double.isNaN(this.cruiseY)) {
			output.putDouble("CruiseY", this.cruiseY);
		}
		if (this.bell != null) {
			output.putLong("Bell", this.bell.asLong());
			output.putDouble("DockX", this.dock.x);
			output.putDouble("DockY", this.dock.y);
			output.putDouble("DockZ", this.dock.z);
			output.putFloat("DockYaw", this.dockYaw);
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		int m = input.getIntOr("Mode", WANDER);
		// a save mid-call or mid-fight starts her wandering again
		this.setMode(m == CALLED || m == DOCKED || m == BOSS ? WANDER : m);
		this.setCorruption(input.getFloatOr("Corruption", 1.0F));
		this.loopAngle = input.getFloatOr("LoopAngle", 0.0F);
		this.homeX = input.getDoubleOr("HomeX", this.getX());
		this.homeZ = input.getDoubleOr("HomeZ", this.getZ());
		this.cruiseY = input.getDoubleOr("CruiseY", Double.NaN);
		long bell = input.getLongOr("Bell", Long.MIN_VALUE);
		if (bell != Long.MIN_VALUE) {
			this.bell = BlockPos.of(bell);
			this.dock = new Vec3(input.getDoubleOr("DockX", 0.0), input.getDoubleOr("DockY", 0.0), input.getDoubleOr("DockZ", 0.0));
			this.dockYaw = input.getFloatOr("DockYaw", 0.0F);
		}
	}
}
