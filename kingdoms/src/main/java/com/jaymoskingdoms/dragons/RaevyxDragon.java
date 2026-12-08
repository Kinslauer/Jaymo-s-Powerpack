package com.jaymoskingdoms.dragons;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Heritage;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.saveddata.WeatherData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Raevyx, the storm flyer of the high meadows ({@code docs/SaintsDragons-Plan.md}): its moves and numbers after Saint's
 * Dragons' Raevyx by Leon Saint (MIT code), drawn with Saint's own model, animations, textures and sounds, used with his
 * permission ({@link SaintsArt}, {@link RaevyxAnimations}), at Saint's own size.
 * <p>
 * It comes flying over its hills in a thunderstorm ({@link Dragons}, tag {@code has_raevyx_dragon}) and leaves players be
 * until one hurts it. Then, besides the swoop, the hover and the bite every dragon has:
 * <ul>
 * <li><b>Lightning beam</b> (its breath): a straight bolt from its jaws that burns through everything on the line. It
 * runs on its own charge, which the beam drains in a few seconds and which slowly comes back.</li>
 * <li><b>Chain lightning:</b> its bite leaps on from whoever it bit to those near them.</li>
 * <li><b>Dive impact:</b> a swoop that strikes hits like a thunderclap round it, harder the faster it came.</li>
 * <li><b>Horn gore</b> close by, and a <b>ground rend</b> a little further: a crackling rift torn along the ground toward
 * its foe.</li>
 * <li><b>Roar:</b> lightning on its foe from afar, leaving them slowed, weakened and dazzled.</li>
 * <li><b>Calling the storm:</b> once a fight, when it's hurt, it calls a thunderstorm and is supercharged for a minute,
 * its lightning twice as strong.</li>
 * </ul>
 * Mutton is its favourite; Stormborn win it over twice as fast; ridden, R is its beam and G its chain-lightning bite.
 */
public class RaevyxDragon extends WindDragon implements GeoEntity {
	// ---- body (Saint's: 180 health, 8 armour, bite 15, ground speed 0.3) ----
	static final double HEALTH = 180.0, ARMOR = 8.0, TOUGHNESS = 3.0, SPEED = 0.3, BITE = 15.0;
	/** Wild: a quick flier and a hard diver. */
	static final double CRUISE = 0.65, SWOOP = 1.6;
	/** Its riders' seats, where Saint's model carries its rider (at the root of its neck), and behind; its mouth. */
	static final double SEAT_HEIGHT = 2.6, SEAT_FRONT = 3.1, SEAT_BACK = 2.1;
	static final double MOUTH_AHEAD_GROUND = 5.5, MOUTH_UP_GROUND = 3.6, MOUTH_AHEAD_AIR = 5.5, MOUTH_UP_AIR = 2.0;
	/** Ridden: stamina a second flapping and gliding (a light flier). */
	static final float FLAP_DRAIN = 1.4F, GLIDE_DRAIN = 0.2F;

	// ---- the lightning beam ----
	/** How far it reaches (blocks), how wide it burns, its damage and how often it strikes (ticks). */
	static final double BEAM_RANGE = 40.0, BEAM_WIDTH = 1.0;
	static final float BEAM_DAMAGE = 8.0F;
	static final int BEAM_EVERY = 8;
	/** Its charge (0 to 1): drained each tick of beam, regrown each tick without (Saint's: about 3.5 s of beam, 20 s back). */
	static final float CHARGE_DRAIN = 0.014F, CHARGE_REGROW = 0.0025F;
	static final int BEAM_COLOUR = 0xB8D8FF;

	// ---- chain lightning (on its bite) ----
	static final float CHAIN_DAMAGE = 10.0F, CHAIN_FALLOFF = 0.75F;
	static final int CHAIN_JUMPS = 5;
	static final double CHAIN_RANGE = 8.0;

	// ---- dive impact ----
	/** The least speed (blocks a tick) a swoop must hit at, and at which it's at full power; its damage and reach between. */
	static final double DIVE_MIN_SPEED = 0.9, DIVE_FULL_SPEED = 1.8, DIVE_MIN_RADIUS = 5.0, DIVE_MAX_RADIUS = 9.0;
	static final double DIVE_MIN_THROW = 0.8, DIVE_MAX_THROW = 1.6;
	static final float DIVE_MIN_DAMAGE = 8.0F, DIVE_MAX_DAMAGE = 24.0F;

	// ---- horn gore ----
	static final double GORE_REACH = 4.5, GORE_THROW = 1.2, GORE_UP = 0.5;
	static final float GORE_DAMAGE = 15.0F;
	static final int GORE_EVERY = 60;

	// ---- ground rend ----
	/** How near (from, to) its foe must be; how often; when the rift starts tearing, how far it runs, how fast. */
	static final double REND_MIN = 3.4, REND_MAX = 14.0, REND_LENGTH = 14.0, REND_STEP = 1.0, REND_RADIUS = 1.6, REND_THROW = 0.55;
	static final int REND_EVERY = 400, REND_START = 20, REND_TICKS = 30;
	static final float REND_DAMAGE = 5.0F;

	// ---- roar ----
	static final double ROAR_MIN = 6.0, ROAR_MAX = 40.0;
	static final int ROAR_EVERY = 300, ROAR_STRIKE = 20, ROAR_DAZE = 30;
	static final float ROAR_DAMAGE = 5.0F;

	// ---- calling the storm ----
	/** Hurt below this share of its health it calls the storm, once a fight (and not again for this long); when in the call
	 * the sky breaks, how long the storm and the supercharge last (ticks). */
	static final float STORM_WHEN = 0.6F;
	static final int STORM_EVERY = 4800, STORM_CALL = 50, STORM_TICKS = 1200, SUPERCHARGE_TICKS = 1200;

	// ---- its moves, for the model ----
	public static final int NONE = 0, GORE_MOVE = 1, REND_MOVE = 2, ROAR_MOVE = 3, STORM_MOVE = 4, STORM_AIR_MOVE = 5, BITE_MOVE = 6;
	/** How long each is shown (ticks): Saint's animation lengths. */
	static final int[] ACTION_TICKS = {0, 13, 77, 40, 125, 108, 14};
	private static final EntityDataAccessor<Integer> DATA_ACTION = SynchedEntityData.defineId(RaevyxDragon.class, EntityDataSerializers.INT);
	private int actionLeft;
	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

	private float charge = 1.0F;
	private boolean beamed;
	private int goreIn = GORE_EVERY, rendIn = REND_EVERY / 4, roarIn = ROAR_EVERY / 2, stormIn, supercharged;
	/** The rift being torn: where from, which way, ticks into it (-1: none). */
	private Vec3 rendFrom = Vec3.ZERO, rendWay = Vec3.ZERO;
	private int rendAge = -1;
	/** The roar's bolt: on whom, ticks till it falls (0: none). */
	private LivingEntity roarAt;
	private int roarStrike;
	/** Ticks into a storm call (0: none). */
	private int stormAge;

	public RaevyxDragon(EntityType<? extends RaevyxDragon> type, Level level) {
		super(type, level);
		this.xpReward = 60;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return dragonAttributes(HEALTH, ARMOR, TOUGHNESS, SPEED, BITE);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_ACTION, NONE);
	}

	@Override
	public int action() {
		return this.entityData.get(DATA_ACTION);
	}

	private void act(int action) {
		this.entityData.set(DATA_ACTION, action);
		this.actionLeft = ACTION_TICKS[action];
	}

	/** Whether it's supercharged (it called the storm): its lightning is twice as strong. */
	public boolean supercharged() {
		return this.supercharged > 0;
	}

	private float power() {
		return supercharged() ? 2.0F : 1.0F;
	}

	@Override
	public boolean favourite(ItemStack stack) {
		return stack.is(Items.MUTTON);
	}

	@Override
	protected float bondFactor(Player player) {
		return Heritage.is(player, Heritage.Kind.STORMBORN) ? BOND_FACTOR : 1.0F;
	}

	/** It leaves players be until one hurts it. */
	@Override
	protected boolean aggressive() {
		return false;
	}

	@Override
	protected boolean bossBar() {
		return false;
	}

	/** Not one of the wind dragons: it doesn't count toward Eurus's and Aeolus's showing themselves. */
	@Override
	protected boolean windDragon() {
		return false;
	}

	@Override
	protected BossEvent.BossBarColor barColor() {
		return BossEvent.BossBarColor.BLUE;
	}

	@Override
	protected double cruiseSpeed() {
		return CRUISE;
	}

	@Override
	protected double swoopSpeed() {
		return SWOOP;
	}

	@Override
	protected float flapDrain() {
		return FLAP_DRAIN;
	}

	@Override
	protected float glideDrain() {
		return GLIDE_DRAIN;
	}

	@Override
	protected double mouthAhead(boolean flying) {
		return flying ? MOUTH_AHEAD_AIR : MOUTH_AHEAD_GROUND;
	}

	@Override
	protected double mouthUp(boolean flying) {
		return flying ? MOUTH_UP_AIR : MOUTH_UP_GROUND;
	}

	@Override
	protected Vec3 seat(int index) {
		return new Vec3(0.0, SEAT_HEIGHT, index == 0 ? SEAT_FRONT : SEAT_BACK);
	}

	@Override
	protected double breathRange() {
		return BEAM_RANGE * 0.75;
	}

	// ---- the lightning beam ----

	/** A tick of beam from {@code mouth} along {@code aim}, while its charge lasts; spent, its jaws only crackle. */
	@Override
	protected void breathe(ServerLevel level, Vec3 mouth, Vec3 aim, boolean griefing) {
		this.beamed = true;
		if (this.charge <= 0.0F) {
			if (this.tickCount % 4 == 0) {
				level.sendParticles(Fx.CRACKLE, mouth.x, mouth.y, mouth.z, 3, 0.3, 0.3, 0.3, 0.05);
			}
			return;
		}
		this.charge = Math.max(0.0F, this.charge - CHARGE_DRAIN);
		Vec3 end = mouth.add(aim.scale(BEAM_RANGE));
		BlockHitResult hit = level.clip(new ClipContext(mouth, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		if (hit.getType() == HitResult.Type.BLOCK) {
			end = hit.getLocation();
		}
		if (this.tickCount % 2 == 0) {
			Fx.beam(level, mouth, end, supercharged() ? 0.7F : 0.5F, BEAM_COLOUR, 3);
		}
		if (this.tickCount % 16 == 0) {
			level.playSound(null, BlockPos.containing(mouth), SaintsSounds.registered("raevyx_lightning_beaming"), SoundSource.HOSTILE, 2.0F, 1.0F);
		}
		if (this.tickCount % BEAM_EVERY != 0) {
			return;
		}
		Vec3 line = end.subtract(mouth);
		double length = line.length();
		Vec3 unit = length < 1.0E-4 ? aim : line.scale(1.0 / length);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(mouth, end).inflate(BEAM_WIDTH + 1.0), this::spareable)) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(mouth);
			double along = to.dot(unit);
			if (along < 0.0 || along > length || to.subtract(unit.scale(along)).length() > BEAM_WIDTH + e.getBbWidth() * 0.5) {
				continue;
			}
			DragonScales.hurt(level, e, this.damageSources().source(DamageTypes.LIGHTNING_BOLT, this), BEAM_DAMAGE * power(), DragonScales.Family.STORM);
		}
		level.playSound(null, end.x, end.y, end.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.HOSTILE, 1.0F, 1.5F);
	}

	// ---- chain lightning and the dive impact ----

	@Override
	protected void bitten(LivingEntity target) {
		if (action() == NONE) {
			act(BITE_MOVE);
		}
		if (this.level() instanceof ServerLevel level) {
			DragonStorm.chain(level, this, target, CHAIN_DAMAGE * power(), CHAIN_FALLOFF, CHAIN_JUMPS, CHAIN_RANGE);
		}
	}

	/** A swoop that strikes at speed hits like a thunderclap round it: harder and wider the faster it came. */
	@Override
	protected void swooped(ServerLevel level, LivingEntity target) {
		double speed = this.getDeltaMovement().length();
		if (speed < DIVE_MIN_SPEED) {
			return;
		}
		float share = (float)Mth.clamp((speed - DIVE_MIN_SPEED) / (DIVE_FULL_SPEED - DIVE_MIN_SPEED), 0.0, 1.0);
		double radius = Mth.lerp(share, DIVE_MIN_RADIUS, DIVE_MAX_RADIUS);
		float damage = Mth.lerp(share, DIVE_MIN_DAMAGE, DIVE_MAX_DAMAGE) * power();
		double throwing = Mth.lerp(share, DIVE_MIN_THROW, DIVE_MAX_THROW);
		Vec3 at = this.position();
		level.playSound(null, this.blockPosition(), SaintsSounds.registered("raevyx_dive_impact"), SoundSource.HOSTILE, 3.0F, 1.0F);
		level.playSound(null, this.blockPosition(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 2.0F, 1.3F);
		Fx.ring(level, at.add(0.0, 0.3, 0.0), (float)radius, BEAM_COLOUR);
		Fx.blast(level, at.add(0.0, 1.0, 0.0), (float)radius * 0.5F, BEAM_COLOUR);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(radius, Math.max(3.0, radius * 0.6), radius),
			this::spareable)) {
			Vec3 off = e.position().subtract(at).multiply(1.0, 0.0, 1.0);
			if (off.lengthSqr() > radius * radius) {
				continue;
			}
			if (e.hurtServer(level, this.damageSources().mobAttack(this), damage)) {
				Vec3 push = off.lengthSqr() < 1.0E-4 ? Vec3.ZERO : off.normalize().scale(throwing);
				e.push(push.x, 0.4, push.z);
				e.syncVelocity = true;
			}
		}
	}

	// ---- the fight ----

	@Override
	protected void fight(ServerLevel level, LivingEntity target) {
		super.fight(level, target);
		double distance = this.distanceTo(target);
		double reach = this.getBbWidth() * 0.5 + target.getBbWidth() * 0.5;
		boolean free = action() == NONE && !flag(BREATHING);
		// calling the storm, once a fight, when it's hurt
		if (free && --this.stormIn <= 0 && this.getHealth() < this.getMaxHealth() * STORM_WHEN) {
			this.stormIn = STORM_EVERY;
			this.stormAge = 1;
			act(this.onGround() ? STORM_MOVE : STORM_AIR_MOVE);
			return;
		}
		if (free && this.onGround()) {
			if (--this.goreIn <= 0 && distance < GORE_REACH + reach && inFront(target)) {
				this.goreIn = GORE_EVERY + this.random.nextInt(30);
				gore(level, target);
				return;
			}
			if (--this.rendIn <= 0 && distance > REND_MIN + reach && distance < REND_MAX + reach) {
				this.rendIn = REND_EVERY + this.random.nextInt(100);
				act(REND_MOVE);
				Vec3 way = target.position().subtract(this.position()).multiply(1.0, 0.0, 1.0);
				this.rendWay = way.lengthSqr() < 1.0E-4 ? this.getLookAngle().multiply(1.0, 0.0, 1.0).normalize() : way.normalize();
				this.rendFrom = this.position().add(this.rendWay.scale(this.getBbWidth() * 0.5 + 1.0));
				this.rendAge = 0;
				return;
			}
		}
		if (free && --this.roarIn <= 0 && distance > ROAR_MIN && distance < ROAR_MAX && this.hasLineOfSight(target)) {
			this.roarIn = ROAR_EVERY + this.random.nextInt(100);
			act(ROAR_MOVE);
			this.roarAt = target;
			this.roarStrike = ROAR_STRIKE;
		}
	}

	/** Its horns driven up into {@code target}: hurt and thrown. */
	private void gore(ServerLevel level, LivingEntity target) {
		act(GORE_MOVE);
		lookAt(target);
		if (target.hurtServer(level, this.damageSources().mobAttack(this), GORE_DAMAGE)) {
			Vec3 way = target.position().subtract(this.position()).multiply(1.0, 0.0, 1.0);
			way = way.lengthSqr() < 1.0E-4 ? this.getLookAngle() : way.normalize();
			target.push(way.x * GORE_THROW, GORE_UP, way.z * GORE_THROW);
			target.syncVelocity = true;
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.actionLeft > 0 && --this.actionLeft == 0) {
			this.entityData.set(DATA_ACTION, NONE);
		}
		if (!this.beamed) {
			this.charge = Math.min(1.0F, this.charge + CHARGE_REGROW);
		}
		this.beamed = false;
		if (this.supercharged > 0) {
			this.supercharged--;
			if (this.tickCount % 5 == 0) {
				level.sendParticles(Fx.CRACKLE, this.getX(), this.getY() + this.getBbHeight() * 0.8, this.getZ(), 2, this.getBbWidth() * 0.6, 0.6,
					this.getBbWidth() * 0.6, 0.05);
			}
		}
		rend(level);
		roarBolt(level);
		storm(level);
	}

	/** The rift, a step further each tick once it starts: sparks, cracking ground, and whoever's on it hurt and thrown. */
	private void rend(ServerLevel level) {
		if (this.rendAge < 0) {
			return;
		}
		int age = this.rendAge++;
		if (age < REND_START) {
			return;
		}
		int step = age - REND_START;
		if (step * REND_STEP > REND_LENGTH || step > REND_TICKS || this.isDeadOrDying()) {
			this.rendAge = -1;
			return;
		}
		Vec3 at = this.rendFrom.add(this.rendWay.scale(step * REND_STEP));
		double y = ground(level, at);
		Vec3 ground = new Vec3(at.x, y, at.z);
		Vec3 side = new Vec3(-this.rendWay.z, 0.0, this.rendWay.x);
		DragonStorm.sparks(level, ground.add(side.scale(-0.8)).add(0.0, 0.1, 0.0), ground.add(side.scale(0.8)).add(0.0, 0.1, 0.0));
		BlockState under = level.getBlockState(BlockPos.containing(at.x, y - 0.5, at.z));
		if (!under.isAir()) {
			level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, under), at.x, y + 0.1,
				at.z, 8, 0.5, 0.1, 0.5, 0.15);
		}
		if (step % 3 == 0) {
			level.playSound(null, BlockPos.containing(ground), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.HOSTILE, 1.2F, 1.2F);
		}
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at.x - REND_RADIUS, y - 0.5, at.z - REND_RADIUS, at.x + REND_RADIUS,
			y + 2.5, at.z + REND_RADIUS), this::spareable)) {
			if (DragonScales.hurt(level, e, this.damageSources().source(DamageTypes.LIGHTNING_BOLT, this), REND_DAMAGE * power(), DragonScales.Family.STORM)) {
				e.push(this.rendWay.x * REND_THROW, 0.25, this.rendWay.z * REND_THROW);
				e.syncVelocity = true;
			}
		}
	}

	/** The roar's bolt on its foe, as the roar peaks: hurt, slowed, weakened and dazzled. */
	private void roarBolt(ServerLevel level) {
		if (this.roarStrike <= 0 || --this.roarStrike > 0) {
			return;
		}
		LivingEntity at = this.roarAt;
		this.roarAt = null;
		if (at == null || !at.isAlive() || this.isDeadOrDying() || !spareable(at)) {
			return;
		}
		Vec3 top = at.position().add(0.0, 18.0, 0.0);
		Fx.beam(level, top, at.position(), 0.6F, BEAM_COLOUR, 6);
		DragonStorm.sparks(level, at.getBoundingBox().getCenter().add(-0.6, 0.6, 0.0), at.getBoundingBox().getCenter().add(0.6, -0.6, 0.0));
		level.playSound(null, at.blockPosition(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 2.0F, 1.2F);
		if (DragonScales.hurt(level, at, this.damageSources().source(DamageTypes.LIGHTNING_BOLT, this), ROAR_DAMAGE * power(), DragonScales.Family.STORM)) {
			at.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ROAR_DAZE, 5, false, true));
			at.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ROAR_DAZE, 0, false, true));
			at.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, Math.min(ROAR_DAZE, 20), 0, false, true));
		}
	}

	/** The storm call: as it peaks the sky breaks into a thunderstorm over the Overworld, and it's supercharged. */
	private void storm(ServerLevel level) {
		if (this.stormAge <= 0) {
			return;
		}
		if (this.stormAge++ < STORM_CALL) {
			if (this.stormAge % 4 == 0) {
				Fx.sigil(level, this.position().add(0.0, 0.05, 0.0), 6.0F, BEAM_COLOUR, 8);
			}
			return;
		}
		this.stormAge = 0;
		if (this.isDeadOrDying()) {
			return;
		}
		this.supercharged = SUPERCHARGE_TICKS;
		Fx.beam(level, this.position().add(0.0, this.getBbHeight(), 0.0), this.position().add(0.0, 30.0, 0.0), 0.8F, BEAM_COLOUR, 30);
		level.playSound(null, this.blockPosition(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 4.0F, 0.8F);
		if (level.dimension() == Level.OVERWORLD && level.getGameRules().get(GameRules.ADVANCE_WEATHER) && !level.isThundering()) {
			WeatherData w = level.getWeatherData();
			w.setClearWeatherTime(0);
			w.setRainTime(STORM_TICKS);
			w.setThunderTime(STORM_TICKS);
			w.setRaining(true);
			w.setThundering(true);
		}
	}

	/** The ground's top under {@code at} (a few blocks up or down). */
	private static double ground(ServerLevel level, Vec3 at) {
		BlockPos pos = BlockPos.containing(at.x, at.y + 3.0, at.z);
		for (int i = 0; i < 8; i++, pos = pos.below()) {
			if (!level.getBlockState(pos).isAir() && level.getBlockState(pos).isSolid()) {
				return pos.getY() + 1.0;
			}
		}
		return at.y;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return super.removeWhenFarAway(distance) && !fighting();
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putFloat("BeamCharge", this.charge);
		output.putInt("Supercharged", this.supercharged);
		output.putInt("StormIn", this.stormIn);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.charge = input.getFloatOr("BeamCharge", 1.0F);
		this.supercharged = input.getIntOr("Supercharged", 0);
		this.stormIn = input.getIntOr("StormIn", 0);
	}

	@Override
	public int actionTicks(int action) {
		return action > 0 && action < ACTION_TICKS.length ? ACTION_TICKS[action] : 0;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		RaevyxAnimations.register(controllers);
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	// Saint's Dragons' own sounds (SaintsSounds): its steps, wingbeats and grumbles are keyed in its animations

	@Override
	protected SoundEvent getAmbientSound() {
		return null;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SaintsSounds.registered("raevyx_hurt");
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SaintsSounds.registered("raevyx_die");
	}

	@Override
	public float getVoicePitch() {
		return this.isBaby() ? 1.5F : 1.0F;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
	}
}
