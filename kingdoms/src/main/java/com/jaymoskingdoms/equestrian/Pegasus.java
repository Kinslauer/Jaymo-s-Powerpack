package com.jaymoskingdoms.equestrian;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A wild pegasus (Mythos &amp; Mortals' pegasus, MIT; Bronze and Sellswords track k4, Andy 2026-12-09), on the heights
 * ({@link Pegasi#HAUNTS}). It is a horse with wings: tamed, it takes a saddle and horse armour, and flies as a gifted winged
 * horse does ({@link WonderHorses}, half the tiring), with the Wind Surge ({@link Pegasi#surge}).
 * <p>Taming is Mythos' (its defaults): it bolts from anyone who comes within {@link #FLEE_RADIUS} upright, and from anything
 * that hurts it, and one that gets {@link #ESCAPE_DISTANCE} from every player is gone. Come crouching and feed it apples:
 * each has {@link #APPLE_CHANCE} more chance than the last to win it (a golden apple wins it at once). Then mount it: it
 * bucks up into the sky, and you have {@link #BUCK_TICKS} to fit the golden bridle (use it while riding). Fail, and it
 * throws you (falling slowly) and bolts.
 */
public class Pegasus extends Horse {
	public static final int WILD = 0, FEEDING = 1, BONDED = 2, BUCKING = 3;
	/** Mythos' defaults: an apple's share of the chance, ticks to fit the bridle, how near upright players make it bolt. */
	static final double APPLE_CHANCE = 0.15;
	static final int BUCK_TICKS = 15 * 20;
	static final double FLEE_RADIUS = 12.0, ESCAPE_DISTANCE = 96.0, ESCAPE_FORWARD_SPEED = 0.9, ESCAPE_CLIMB_SPEED = 0.3;
	static final int ESCAPE_MAX_TICKS = 400;
	/** Bucking: how high over the ground it climbs, how fast, its lurches' length (ticks) and push. */
	static final double BUCK_ALTITUDE = 14.0, BUCK_CLIMB = 0.35, BUCK_SURGE = 0.28, BUCK_MAX_SPEED = 1.4;
	static final int BUCK_STROKE_MIN = 25, BUCK_STROKE_MAX = 45;
	/** How high a bolting pegasus climbs over the ground before it only runs. */
	static final double ESCAPE_ALTITUDE = 20.0;
	public static final double MAX_HEALTH = 45.0;

	private int state = WILD, apples, buckTicks, fleeTicks, strokeTicks;
	private Vec3 fleeFrom = Vec3.ZERO, lurch = Vec3.ZERO;
	private @Nullable UUID suitor;
	private int flapTicks;
	private boolean wasOnGround = true;
	public final AnimationState takeOff = new AnimationState(), landing = new AnimationState();

	public Pegasus(EntityType<? extends Pegasus> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createBaseHorseAttributes().add(Attributes.MAX_HEALTH, MAX_HEALTH);
	}

	public static boolean canSpawn(EntityType<Pegasus> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		// Mythos' rule: high up (Y 100 and over) under open sky, on solid ground
		return reason != EntitySpawnReason.NATURAL && reason != EntitySpawnReason.CHUNK_GENERATION
			|| pos.getY() >= Pegasi.MIN_SPAWN_Y && level.canSeeSky(pos) && level.getBlockState(pos.below()).isSolid();
	}

	@Override
	protected void randomizeAttributes(RandomSource random) {
		super.randomizeAttributes(random);
		var health = getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(MAX_HEALTH);
		}
	}

	@Override
	protected void registerGoals() {
		// no running about with a rider (vanilla's breaking in): it's won with apples and the bridle
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new PanicGoal(this, 1.2));
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7));
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 6.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
	}

	/** In the air on its wings (not just falling or jumping). */
	public boolean flying() {
		return !onGround() && isNoGravity();
	}

	public int tameState() {
		return isTamed() ? -1 : state;
	}

	// ---- winning it ----

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (isTamed() || isBaby()) {
			return super.mobInteract(player, hand);
		}
		if (!(level() instanceof ServerLevel level)) {
			return InteractionResult.SUCCESS;
		}
		ItemStack held = player.getItemInHand(hand);
		if (state == BUCKING) {
			return InteractionResult.PASS;
		}
		if (state == BONDED && !player.isShiftKeyDown()) {
			if (suitor != null && !suitor.equals(player.getUUID())) {
				return InteractionResult.PASS;
			}
			// on its back: now it bucks, and the bridle has to go on
			player.startRiding(this);
			state = BUCKING;
			buckTicks = BUCK_TICKS;
			strokeTicks = 0;
			setNoGravity(true);
			playSound(Pegasi.TAKE_OFF, 1.0F, 1.0F);
			if (player instanceof ServerPlayer sp) {
				sp.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.jaymoskingdoms.pegasus.bucking"));
			}
			return InteractionResult.SUCCESS;
		}
		if (!player.isShiftKeyDown()) {
			bolt(player.position());
			return InteractionResult.SUCCESS;
		}
		boolean golden = held.is(Items.GOLDEN_APPLE) || held.is(Items.ENCHANTED_GOLDEN_APPLE);
		if (golden || held.is(Items.APPLE)) {
			held.consume(1, player);
			playSound(SoundEvents.HORSE_EAT, 1.0F, 1.0F);
			apples++;
			state = FEEDING;
			// each apple adds its share of the chance; a golden one wins it at once
			boolean won = golden || getRandom().nextDouble() < Math.min(1.0, APPLE_CHANCE * apples);
			if (won) {
				state = BONDED;
				suitor = player.getUUID();
				level.sendParticles(ParticleTypes.HEART, getX(), getY(0.8), getZ(), 7, 0.5, 0.4, 0.5, 0.0);
			} else {
				level.sendParticles(ParticleTypes.SMOKE, getX(), getY(0.8), getZ(), 5, 0.4, 0.3, 0.4, 0.02);
			}
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}

	/** {@code rider} fits the golden bridle while it bucks: it's theirs. */
	boolean bridle(ServerPlayer rider) {
		if (isTamed() || state != BUCKING || getFirstPassenger() != rider) {
			return false;
		}
		tameWithName(rider);
		state = WILD;
		apples = 0;
		fleeTicks = 0;
		// it comes down with them on its back (no saddle, nothing to steer it by yet)
		setNoGravity(false);
		addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, false, false));
		rider.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, false, false));
		if (level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.HEART, getX(), getY(0.8), getZ(), 10, 0.6, 0.5, 0.6, 0.0);
		}
		playSound(SoundEvents.HORSE_ARMOR.value(), 1.0F, 1.2F);
		return true;
	}

	private void throwOff() {
		if (getFirstPassenger() instanceof net.minecraft.world.entity.LivingEntity rider) {
			rider.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, false, false));
			if (rider instanceof ServerPlayer sp) {
				sp.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.jaymoskingdoms.pegasus.thrown"));
			}
		}
		ejectPassengers();
		state = WILD;
		apples = 0;
		suitor = null;
		playSound(SoundEvents.HORSE_ANGRY, 1.0F, 1.0F);
		bolt(position());
	}

	/** It runs from {@code from}: into the air and away. */
	private void bolt(Vec3 from) {
		if (isTamed() || state == BUCKING) {
			return;
		}
		if (fleeTicks <= 0) {
			playSound(Pegasi.TAKE_OFF, 1.0F, 1.0F);
		}
		fleeFrom = from;
		fleeTicks = ESCAPE_MAX_TICKS;
		state = WILD;
		apples = 0;
		suitor = null;
		setNoGravity(true);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && !isTamed() && isAlive()) {
			if (state == BUCKING) {
				throwOff();
			} else {
				bolt(source.getEntity() != null ? source.getEntity().position() : position());
			}
		}
		return hurt;
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return false;
	}

	// ---- every tick ----

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide()) {
			boolean ground = onGround();
			if (ground != wasOnGround) {
				(ground ? landing : takeOff).start(tickCount);
				(ground ? takeOff : landing).stop();
				wasOnGround = ground;
			}
			return;
		}
		ServerLevel level = (ServerLevel) level();
		if (!onGround() && isNoGravity() && ++flapTicks % 16 == 0) {
			playSound(Pegasi.WING_FLAP, 0.6F, 0.9F + getRandom().nextFloat() * 0.2F);
		}
		if (onGround() && !wasOnGround) {
			playSound(Pegasi.LANDING, 0.8F, 1.0F);
		}
		wasOnGround = onGround();
		if (isTamed()) {
			// unridden, or ridden without a saddle to steer by: it comes down to the ground
			if (isNoGravity() && (getControllingPassenger() == null || !isSaddled())) {
				setNoGravity(false);
				if (!onGround()) {
					addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, false, false));
				}
			}
			return;
		}
		if (state == BUCKING) {
			buck(level);
			return;
		}
		if (fleeTicks > 0) {
			flee(level);
			return;
		}
		if (state != BONDED && tickCount % 5 == 0) {
			Player near = level.getNearestPlayer(this, FLEE_RADIUS);
			if (near != null && !near.isShiftKeyDown() && !near.isSpectator() && !near.isCreative()) {
				bolt(near.position());
			}
		}
	}

	private double groundY() {
		return level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(getX()), Mth.floor(getZ()));
	}

	private void flee(ServerLevel level) {
		fleeTicks--;
		Vec3 away = position().subtract(fleeFrom).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, getYRot()) : away.normalize();
		double climb = getY() < groundY() + ESCAPE_ALTITUDE ? ESCAPE_CLIMB_SPEED : 0.0;
		setDeltaMovement(away.x * ESCAPE_FORWARD_SPEED, climb, away.z * ESCAPE_FORWARD_SPEED);
		setYRot((float) (Mth.atan2(away.z, away.x) * Mth.RAD_TO_DEG) - 90.0F);
		this.yBodyRot = getYRot();
		// far from everyone: gone (Mythos' default), unless someone has named it or it must stay
		if (!requiresCustomPersistence() && !isPersistenceRequired() && level.getNearestPlayer(this, ESCAPE_DISTANCE) == null) {
			discard();
			return;
		}
		if (fleeTicks <= 0) {
			setNoGravity(false);
			addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, false, false));
		}
	}

	private void buck(ServerLevel level) {
		if (!(getFirstPassenger() instanceof ServerPlayer rider)) {
			state = WILD;
			setNoGravity(false);
			addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, false, false));
			return;
		}
		rider.resetFallDistance();
		if (--buckTicks <= 0) {
			throwOff();
			return;
		}
		if (buckTicks % 20 == 0) {
			rider.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.jaymoskingdoms.pegasus.bucking_time", buckTicks / 20));
		}
		double over = getY() - groundY();
		double y = over < BUCK_ALTITUDE ? BUCK_CLIMB : Math.sin(tickCount * 0.35) * 0.25;
		if (--strokeTicks <= 0) {
			strokeTicks = BUCK_STROKE_MIN + getRandom().nextInt(BUCK_STROKE_MAX - BUCK_STROKE_MIN + 1);
			float yaw = getRandom().nextFloat() * 360.0F;
			lurch = Vec3.directionFromRotation(0.0F, yaw);
			setYRot(yaw);
			this.yBodyRot = yaw;
			playSound(SoundEvents.HORSE_ANGRY, 1.0F, 1.0F);
		}
		Vec3 v = getDeltaMovement().add(lurch.scale(BUCK_SURGE));
		double speed = v.horizontalDistance();
		if (speed > BUCK_MAX_SPEED * 0.5) {
			v = new Vec3(v.x * BUCK_MAX_SPEED * 0.5 / speed, 0.0, v.z * BUCK_MAX_SPEED * 0.5 / speed);
		}
		setDeltaMovement(v.x * 0.8, y, v.z * 0.8);
	}

	@Override
	public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
		return partner instanceof Pegasus ? Pegasi.PEGASUS.create(level, EntitySpawnReason.BREEDING) : super.getBreedOffspring(level, partner);
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return isTamed() || getRandom().nextBoolean() ? Pegasi.AMBIENT : super.getAmbientSound();
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		out.putInt("PegasusState", state == BUCKING ? WILD : state);
		out.putInt("Apples", apples);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		state = in.getIntOr("PegasusState", WILD);
		apples = in.getIntOr("Apples", 0);
	}
}
