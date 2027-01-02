package com.jaymospowers.rig;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import com.jaymospowers.power.chrono.future.MechLook;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Rig's heavy frame: one of the Frostborn's spare frames, called down from the cold by a frame beacon ({@link RigHeavy}).
 * It walks on the android mech's model (drawn {@code FutureMechRenderer#FRAME_SCALE} times its size, in the Frostborn rig's
 * white plate), only its owner can climb in, and it goes where its pilot steers and faces where they look. Blows meant for
 * its pilot land on it instead ({@link RigHeavy}); its guns are {@link RigArmory}'s. Broken, it throws its pilot clear and
 * goes up in smoke, leaving scrap. It never wanders and never despawns, and it isn't a monster: nothing hunts it for itself.
 */
public class RigHeavyFrame extends PathfinderMob implements GeoEntity, MechLook {
	/** What it is made of. */
	static final double HEALTH = 320.0, ARMOR = 20.0, TOUGHNESS = 8.0, SPEED = 0.24, DAMAGE = 14.0, STEP = 1.5;
	/** The skin it wears (the android mech's builds: 4 is the Frostborn rig's white plate). */
	static final int BUILD = 4;
	/** Where the pilot sits (a share of its height), and how long its arm cannons stay up after a shot (ticks). */
	static final double SEAT = 0.55;
	static final int AIM_TICKS = 30;
	/** The fall from the cold: its speed down (blocks a tick), and its landing's reach, hurt and shove (its owner spared). */
	static final double FALL_SPEED = 2.2, LAND_RADIUS = 6.0, LAND_SHOVE = 1.2;
	static final float LAND_DAMAGE = 8.0F;
	/** What it leaves when broken (iron ingots, a range), and how hard its pilot is thrown clear. */
	static final int SCRAP_MIN = 6, SCRAP_MAX = 12;
	static final double EJECT_UP = 1.3;
	static final int EJECT_FLOAT = 80;

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
	static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
	static final RawAnimation SMASH = RawAnimation.begin().thenPlay("smash");
	static final RawAnimation CANNON = RawAnimation.begin().thenPlay("cannon");
	static final RawAnimation SHELL = RawAnimation.begin().thenPlay("shell");
	static final RawAnimation HURT = RawAnimation.begin().thenPlay("hurt");

	private static final EntityDataAccessor<Boolean> DATA_AIMING = SynchedEntityData.defineId(RigHeavyFrame.class, EntityDataSerializers.BOOLEAN);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private @Nullable UUID owner;
	/** Still coming down from the cold. */
	private boolean falling;
	private int aimFor, attackAnimationTick;

	public RigHeavyFrame(EntityType<? extends RigHeavyFrame> type, Level level) {
		super(type, level);
		this.setPersistenceRequired();
	}

	public static AttributeSupplier.Builder createAttributes() {
		return PathfinderMob.createMobAttributes()
			.add(Attributes.MAX_HEALTH, HEALTH)
			.add(Attributes.ARMOR, ARMOR)
			.add(Attributes.ARMOR_TOUGHNESS, TOUGHNESS)
			.add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE)
			.add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
			.add(Attributes.STEP_HEIGHT, STEP)
			.add(Attributes.SAFE_FALL_DISTANCE, 1024.0);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_AIMING, false);
	}

	@Override
	protected void registerGoals() {
		// (it does nothing of its own: it stands where it was left)
		this.goalSelector.addGoal(0, new FloatGoal(this));
	}

	// ---- who it belongs to -------------------------------------------------------------------------------------------

	public @Nullable UUID owner() {
		return this.owner;
	}

	void own(Player player) {
		this.owner = player.getUUID();
	}

	public boolean ownedBy(Player player) {
		return player.getUUID().equals(this.owner);
	}

	/** Its pilot, if its owner is aboard. */
	public @Nullable ServerPlayer pilot() {
		return this.getFirstPassenger() instanceof ServerPlayer player && this.ownedBy(player) ? player : null;
	}

	void drop() {
		this.falling = true;
	}

	public boolean falling() {
		return this.falling;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.storeNullable("frame_owner", UUIDUtil.CODEC, this.owner);
		output.putBoolean("frame_falling", this.falling);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.owner = input.read("frame_owner", UUIDUtil.CODEC).orElse(null);
		this.falling = input.getBooleanOr("frame_falling", false);
	}

	// ---- climbing in and steering ------------------------------------------------------------------------------------

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (!this.ownedBy(player) || this.isVehicle() || this.falling || player.isSecondaryUseActive()) {
			return InteractionResult.PASS;
		}
		if (!this.level().isClientSide()) {
			player.startRiding(this);
			this.playSound(SoundEvents.IRON_DOOR_CLOSE, 1.0F, 0.6F);
		}
		return InteractionResult.SUCCESS;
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
		Vec3 side = Vec3.directionFromRotation(0.0F, this.getYRot() + 90.0F).scale(this.getBbWidth() * 0.5 + 0.8);
		return this.position().add(side);
	}

	@Override
	public void travel(Vec3 input) {
		if (this.getControllingPassenger() instanceof Player pilot && this.isAlive() && !this.falling) {
			// it faces where its pilot looks
			this.setYRot(pilot.getYRot());
			this.yRotO = this.getYRot();
			this.setXRot(pilot.getXRot() * 0.5F);
			this.yBodyRot = this.getYRot();
			this.yHeadRot = this.getYRot();
			this.setSpeed((float) this.getAttributeValue(Attributes.MOVEMENT_SPEED));
			float forward = pilot.zza < 0.0F ? pilot.zza * 0.5F : pilot.zza;
			super.travel(new Vec3(pilot.xxa * 0.5F, input.y, forward));
		} else {
			super.travel(this.falling ? input : Vec3.ZERO);
		}
	}

	// ---- the look ----------------------------------------------------------------------------------------------------

	@Override
	public int build() {
		return BUILD;
	}

	@Override
	public boolean aiming() {
		return this.entityData.get(DATA_AIMING);
	}

	@Override
	public int getAttackAnimationTick() {
		return this.attackAnimationTick;
	}

	/** Its arm cannons come up and it plays its gun's kick: {@code kind} is "cannon" or "shell". */
	void fired(String kind) {
		this.entityData.set(DATA_AIMING, true);
		this.aimFor = AIM_TICKS;
		this.triggerAnim("action", kind);
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<RigHeavyFrame>("move", 4, test -> {
			boolean moving = test.isMoving();
			RigHeavyFrame frame = test.animatable();
			test.setControllerSpeed(Mth.clamp(moving ? Math.max(0.5F, frame.walkAnimation.speed() / 0.6F) : 1.0F, 0.25F, 2.0F));
			return test.setAndContinue(moving ? WALK : IDLE);
		}));
		controllers.add(new AnimationController<RigHeavyFrame>("action", 2, test -> PlayState.STOP)
			.triggerableAnim("smash", SMASH).triggerableAnim("cannon", CANNON).triggerableAnim("shell", SHELL).triggerableAnim("hurt", HURT));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	// ---- its life ----------------------------------------------------------------------------------------------------

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.attackAnimationTick > 0) {
			this.attackAnimationTick--;
		}
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.aimFor > 0 && --this.aimFor == 0) {
			this.entityData.set(DATA_AIMING, false);
		}
		if (this.falling) {
			fall(level);
		}
		if (this.getHealth() < this.getMaxHealth() * 0.3F && this.tickCount % 6 == 0) {
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + this.getBbHeight() * 0.8, this.getZ(), 2, 0.4, 0.3, 0.4, 0.01);
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, this.getX(), this.getY() + this.getBbHeight() * 0.6, this.getZ(), 3, 0.6, 0.6, 0.6, 0.1);
		}
		// a frame whose owner has called another goes back up
		if (this.tickCount % 40 == 0 && this.owner != null) {
			ServerPlayer owner = level.getServer().getPlayerList().getPlayer(this.owner);
			UUID theirs = owner == null ? null : owner.getAttached(RigHeavy.FRAME);
			if (owner != null && theirs != null && !theirs.equals(this.getUUID())) {
				level.sendParticles(ParticleTypes.CLOUD, this.getX(), this.getY() + 1.0, this.getZ(), 30, 1.0, 1.5, 1.0, 0.1);
				this.ejectPassengers();
				this.discard();
			}
		}
	}

	/** Coming down: a burning streak, then the landing. */
	private void fall(ServerLevel level) {
		this.resetFallDistance();
		if (!this.onGround() && !this.isInWater()) {
			this.setDeltaMovement(0.0, -FALL_SPEED, 0.0);
			level.sendParticles(ParticleTypes.FLAME, this.getX(), this.getY() + this.getBbHeight(), this.getZ(), 6, 0.6, 1.0, 0.6, 0.02);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + this.getBbHeight() + 1.0, this.getZ(), 4, 0.6, 1.5, 0.6, 0.02);
			return;
		}
		this.falling = false;
		this.setDeltaMovement(Vec3.ZERO);
		Vec3 at = this.position();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(LAND_RADIUS, 2.0, LAND_RADIUS),
			e -> e != this && e.isAlive() && !(e instanceof Player p && (this.ownedBy(p) || p.isCreative() || p.isSpectator())))) {
			e.hurtServer(level, level.damageSources().fallingBlock(this), LAND_DAMAGE);
			Vec3 away = e.position().subtract(at).multiply(1.0, 0.0, 1.0);
			Vec3 push = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize().scale(LAND_SHOVE);
			e.setDeltaMovement(push.x, 0.5, push.z);
			e.needsSync = true;
		}
		BlockState ground = level.getBlockState(this.blockPosition().below());
		level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y + 0.1, at.z, 80, 2.0, 0.2, 2.0, 0.2);
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y + 0.5, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.5, at.z, 40, 2.5, 0.3, 2.5, 0.15);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 2.0F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.IRON_DOOR_OPEN, SoundSource.NEUTRAL, 1.5F, 0.5F);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		// nothing its own pilot does hurts it (their mortar, their cannon's blast)
		if (source.getEntity() instanceof Player player && this.ownedBy(player) || this.falling) {
			return false;
		}
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && this.isAlive()) {
			this.triggerAnim("action", "hurt");
		}
		return hurt;
	}

	@Override
	public void die(DamageSource source) {
		if (this.level() instanceof ServerLevel level) {
			// broken past patching: its pilot is thrown clear
			ServerPlayer pilot = this.pilot();
			if (pilot != null) {
				eject(pilot);
			}
			if (this.owner != null) {
				ServerPlayer owner = level.getServer().getPlayerList().getPlayer(this.owner);
				if (owner != null && this.getUUID().equals(owner.getAttached(RigHeavy.FRAME))) {
					owner.removeAttached(RigHeavy.FRAME);
				}
			}
			this.spawnAtLocation(level, new ItemStack(Items.IRON_INGOT, SCRAP_MIN + this.random.nextInt(SCRAP_MAX - SCRAP_MIN + 1)));
			level.explode(this, this.getX(), this.getY() + 1.5, this.getZ(), 1.5F, Level.ExplosionInteraction.NONE);
		}
		super.die(source);
	}

	/** {@code pilot} out of the frame, thrown up and clear, falling slowly. */
	static void eject(ServerPlayer pilot) {
		pilot.stopRiding();
		pilot.setDeltaMovement(pilot.getDeltaMovement().x, EJECT_UP, pilot.getDeltaMovement().z);
		pilot.needsSync = true;
		pilot.syncVelocity = true;
		pilot.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, EJECT_FLOAT, 0, false, false, true));
		pilot.level().playSound(null, pilot.getX(), pilot.getY(), pilot.getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 1.0F, 0.7F);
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
	protected void playStepSound(BlockPos pos, BlockState state) {
		this.playSound(SoundEvents.IRON_GOLEM_STEP, 2.0F, 0.5F);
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
		return 0.5F;
	}
}
