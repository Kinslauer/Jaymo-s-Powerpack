package com.jaymospowers.power.nanite.nest;

import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.form.ChameleonRules;
import com.jaymospowers.power.nanite.form.FormRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.wild.NaniteCold;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomFlyingGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A Sentry (Nanotech Body's): a floating lantern of dark plates with one lens, keeping watch over a nanite nest at night
 * (see NaniteNest). It sweeps a searchlight to and fro; catch you in it and the light goes red, a siren sounds, you glow for
 * ten seconds, and every Shardling within 32 blocks comes for you. It never fights: it backs away if you come close. Its
 * light doesn't see you disguised as a block, blended in (the chameleon), as a swarm or a mob, or invisible; a decoy in its
 * light draws the alarm off you. Drops Glow Nanites.
 *
 * A Storm Sentry: one that lightning has struck (or, now and then, one that came up while it thundered) drinks the bolt
 * instead of burning, and crackles with it. When it catches you, a small bolt of its own comes down where you stood a
 * second before (2 hearts and fire, if you're still there): a crackle and sparks on the ground warn you. It always drops
 * Glow Nanites.
 */
public class Sentry extends Monster {
	/** Its light: how far it reaches, how wide (half the cone, degrees), how far down it looks, and how far it sweeps. */
	public static final double REACH = 16.0;
	public static final float WIDE = 17.0F;
	public static final float DOWN = 32.0F;
	public static final float SWEEP = 55.0F;
	/** How long an alarm lasts, how long its catch glows, how far it calls Shardlings, and the time between alarms. */
	public static final int ALARM = 60;
	public static final int GLOW = 200;
	public static final double CALLS = 32.0;
	private static final int BETWEEN = 140;
	private static final EntityDataAccessor<Integer> ALARMED = SynchedEntityData.defineId(Sentry.class, EntityDataSerializers.INT);
	/** A Storm Sentry. */
	private static final EntityDataAccessor<Boolean> STORM = SynchedEntityData.defineId(Sentry.class, EntityDataSerializers.BOOLEAN);
	/** A Storm Sentry's bolt: how long after the warning it comes (ticks), how far from its spot it reaches, and what it does. */
	public static final int BOLT_WARNING = 20;
	public static final double BOLT_REACH = 1.6;
	public static final float BOLT = 4.0F;
	private @Nullable Vec3 boltAt;
	private int boltIn;

	private int quiet;
	private @Nullable BlockPos home;

	public Sentry(final EntityType<? extends Sentry> type, final Level level) {
		super(type, level);
		this.moveControl = new FlyingMoveControl(this, 10, true);
		this.setNoGravity(true);
		this.xpReward = 5;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 20.0).add(Attributes.ARMOR, 6.0).add(Attributes.FLYING_SPEED, 0.22)
			.add(Attributes.MOVEMENT_SPEED, 0.2).add(Attributes.FOLLOW_RANGE, 16.0);
	}

	/** Where one may be put (by a spawner, say): in the dark, as any monster. Never on its own: they come up out of a nest. */
	public static boolean canSpawn(final EntityType<Sentry> type, final ServerLevelAccessor level, final EntitySpawnReason reason, final BlockPos pos,
		final RandomSource random) {
		return reason != EntitySpawnReason.NATURAL && Monster.checkMonsterSpawnRules(type, level, reason, pos, random);
	}

	@Override
	protected PathNavigation createNavigation(final Level level) {
		final FlyingPathNavigation navigation = new FlyingPathNavigation(this, level);
		navigation.setCanOpenDoors(false);
		navigation.setCanFloat(true);
		return navigation;
	}

	@Override
	protected void defineSynchedData(final SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(ALARMED, 0);
		builder.define(STORM, false);
	}

	/** A Storm Sentry? */
	public boolean storm() {
		return this.entityData.get(STORM);
	}

	public void setStorm(final boolean storm) {
		this.entityData.set(STORM, storm);
	}

	/** Lightning: a Storm Sentry now (it drinks the bolt: no harm, and it's whole again). */
	@Override
	public void thunderHit(final ServerLevel level, final net.minecraft.world.entity.LightningBolt bolt) {
		if (!this.storm()) {
			this.setStorm(true);
			this.playSound(NanoSounds.LATTICE_CHARGE, 1.5F, 1.4F);
		}
		this.setHealth(this.getMaxHealth());
		this.clearFire();
	}

	@Override
	public net.minecraft.world.entity.SpawnGroupData finalizeSpawn(final ServerLevelAccessor level, final net.minecraft.world.DifficultyInstance difficulty,
		final EntitySpawnReason reason, final net.minecraft.world.entity.@Nullable SpawnGroupData data) {
		// (one in three that come while it thunders is a Storm Sentry already)
		if (reason != EntitySpawnReason.SPAWN_ITEM_USE && level.getLevel().isThundering() && this.random.nextInt(3) == 0) {
			this.setStorm(true);
		}
		return super.finalizeSpawn(level, difficulty, reason, data);
	}

	@Override
	protected void dropCustomDeathLoot(final ServerLevel level, final DamageSource source, final boolean recentlyHit) {
		super.dropCustomDeathLoot(level, source, recentlyHit);
		if (this.storm()) {
			this.spawnAtLocation(level, new net.minecraft.world.item.ItemStack(com.jaymospowers.power.nanite.gadget.Gadgets.GLOW_NANITES, 1 + this.random.nextInt(3)));
		}
	}

	@Override
	protected void addAdditionalSaveData(final net.minecraft.world.level.storage.ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("Storm", this.storm());
	}

	@Override
	protected void readAdditionalSaveData(final net.minecraft.world.level.storage.ValueInput input) {
		super.readAdditionalSaveData(input);
		this.setStorm(input.getBooleanOr("Storm", false));
	}

	/** Ticks of alarm left (0: calm). */
	public int alarmed() {
		return this.entityData.get(ALARMED);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(6, new WaterAvoidingRandomFlyingGoal(this, 0.5));
	}

	/** Where its lens points now: its own way, swept to and fro (the same on the world and on each game). */
	public static Vec3 lens(final float yaw, final long gameTime, final int id, final float partial) {
		final double t = (gameTime + id * 37L + partial) * (Math.PI * 2.0 / 160.0);
		final float sweep = (float) Math.sin(t) * SWEEP;
		return Vec3.directionFromRotation(DOWN, yaw + sweep);
	}

	/** Where its lens is (in front of its middle). */
	public Vec3 lensAt(final float partial) {
		return this.getPosition(partial).add(0.0, this.getBbHeight() * 0.5, 0.0);
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.home == null) {
			this.home = this.blockPosition();
		}
		final int alarm = this.alarmed();
		if (alarm > 0) {
			this.entityData.set(ALARMED, alarm - 1);
		}
		if (this.quiet > 0) {
			this.quiet--;
		}
		if (NaniteCold.frozen(this)) {
			return; // (stunned: its light's still, it sees no one, and it sinks: see NaniteCold)
		}
		// hover 3 to 6 blocks over the ground
		final int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, this.getBlockX(), this.getBlockZ());
		final double over = this.getY() - ground;
		if (over < 3.0) {
			this.setDeltaMovement(this.getDeltaMovement().add(0.0, 0.03, 0.0));
		} else if (over > 6.0) {
			this.setDeltaMovement(this.getDeltaMovement().add(0.0, -0.02, 0.0));
		}
		// back away from anyone close
		final Player near = level.getNearestPlayer(this, 4.5);
		if (near != null && !near.isSpectator() && !near.isCreative()) {
			final Vec3 away = this.position().subtract(near.position()).multiply(1.0, 0.0, 1.0);
			if (away.lengthSqr() > 1.0E-4) {
				this.setDeltaMovement(this.getDeltaMovement().add(away.normalize().scale(0.04)));
			}
		}
		if (this.tickCount % 4 == 0 && this.quiet == 0) {
			this.watch(level);
		}
		// a Storm Sentry's bolt on its way: sparks where it will come down, then the bolt
		if (this.boltAt != null) {
			if (this.boltIn % 3 == 0) {
				level.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, this.boltAt.x, this.boltAt.y + 0.1, this.boltAt.z, 6, 0.6, 0.05, 0.6, 0.05);
			}
			if (--this.boltIn <= 0) {
				this.bolt(level, this.boltAt);
				this.boltAt = null;
			}
		} else if (this.storm() && this.tickCount % 10 == 0) {
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, this.getX(), this.getY() + this.getBbHeight() * 0.5, this.getZ(),
				2, 0.3, 0.4, 0.3, 0.02);
		}
	}

	/** A Storm Sentry's small bolt: a jagged line of sparks out of the sky onto that spot, a flash, and harm to whoever's on it. */
	private void bolt(final ServerLevel level, final Vec3 at) {
		Vec3 from = at.add(0.0, 7.0, 0.0);
		for (int i = 1; i <= 10; i++) {
			final double share = i / 10.0;
			final Vec3 to = i == 10 ? at : at.add((this.random.nextDouble() - 0.5) * 1.2 * (1.0 - share), 7.0 * (1.0 - share), (this.random.nextDouble() - 0.5) * 1.2 * (1.0 - share));
			for (int k = 0; k < 4; k++) {
				final Vec3 p = from.lerp(to, k / 4.0);
				level.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
				level.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0.02);
			}
			from = to;
		}
		level.sendParticles(net.minecraft.core.particles.ColorParticleOption.create(net.minecraft.core.particles.ParticleTypes.FLASH, 0xFFDDF4FF),
			at.x, at.y + 0.5, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.LIGHTNING_BOLT_IMPACT, net.minecraft.sounds.SoundSource.HOSTILE, 1.5F,
			1.3F + this.random.nextFloat() * 0.2F);
		for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(BOLT_REACH, 2.0, BOLT_REACH),
			e -> e.isAlive() && !(e instanceof Sentry) && !(e instanceof Shardling) && e.position().distanceToSqr(at.x, e.getY(), at.z) <= BOLT_REACH * BOLT_REACH)) {
			if (one instanceof Player player && (player.isCreative() || player.isSpectator())) {
				continue;
			}
			if (one.hurtServer(level, level.damageSources().lightningBolt(), BOLT)) {
				one.igniteForSeconds(3.0F);
			}
		}
	}

	/** Looks along its light for anyone (or a decoy) in it. */
	private void watch(final ServerLevel level) {
		final Vec3 from = this.lensAt(1.0F);
		final Vec3 dir = lens(this.getYRot(), level.getGameTime(), this.getId(), 0.0F);
		final List<LivingEntity> seen = new ArrayList<>();
		for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(REACH),
			e -> e != this && e.isAlive() && (e instanceof Player || com.jaymospowers.power.nanite.server.DecoyPower.isDecoy(e)))) {
			if (one instanceof Player player && (player.isSpectator() || player.isCreative() || hidden(player))) {
				continue;
			}
			final Vec3 to = one.getBoundingBox().getCenter().subtract(from);
			final double distance = to.length();
			if (distance > REACH || distance < 0.5) {
				continue;
			}
			final double cos = to.scale(1.0 / distance).dot(dir);
			if (cos < Math.cos(Math.toRadians(WIDE))) {
				continue;
			}
			if (level.clip(new ClipContext(from, one.getEyePosition(), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS) {
				continue;
			}
			seen.add(one);
		}
		if (!seen.isEmpty()) {
			this.alarm(level, seen.getFirst());
		}
	}

	/** Can its light not make this player out (disguised, blended in, a swarm or a mob, invisible)? */
	public static boolean hidden(final Player player) {
		final NanoForm form = NanoAttachments.get(player).form();
		return player.isInvisible() || FormRules.hiddenFromMobs(player) || ChameleonRules.blending(player) || form == NanoForm.MOB;
	}

	/** Caught: the alarm, the glow, and every Shardling near comes. */
	private void alarm(final ServerLevel level, final LivingEntity caught) {
		this.entityData.set(ALARMED, ALARM);
		this.quiet = BETWEEN;
		this.playSound(NanoSounds.SENTRY_ALARM, 2.5F, 1.0F);
		if (this.storm() && this.boltAt == null && !(caught instanceof Sentry)) {
			// its bolt: where they stand now, a second from now
			this.boltAt = new Vec3(caught.getX(), caught.getY(), caught.getZ());
			this.boltIn = BOLT_WARNING;
			level.playSound(null, caught.getX(), caught.getY(), caught.getZ(), NanoSounds.STORM_SENTRY_CHARGE, net.minecraft.sounds.SoundSource.HOSTILE, 1.2F, 1.0F);
		}
		if (caught instanceof Player) {
			caught.addEffect(new MobEffectInstance(MobEffects.GLOWING, GLOW, 0, false, false, true), this);
		}
		for (Shardling shardling : level.getEntitiesOfClass(Shardling.class, this.getBoundingBox().inflate(CALLS), Shardling::isAlive)) {
			shardling.setTarget(caught);
		}
	}

	@Override
	public void setTarget(final @Nullable LivingEntity target) {
		// (it never goes after anyone itself)
	}

	@Override
	public boolean hurtServer(final ServerLevel level, final DamageSource source, final float damage) {
		final boolean hurt = super.hurtServer(level, source, damage);
		if (hurt && source.getEntity() instanceof LivingEntity attacker && this.quiet == 0) {
			this.alarm(level, attacker);
		}
		return hurt;
	}

	@Override
	protected void checkFallDamage(final double y, final boolean onGround, final BlockState onState, final BlockPos pos) {
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return NanoSounds.SENTRY_HUM;
	}

	@Override
	protected SoundEvent getHurtSound(final DamageSource source) {
		return NanoSounds.SENTRY_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return NanoSounds.SENTRY_DEATH;
	}

	@Override
	public int getAmbientSoundInterval() {
		return 120;
	}

	/** (How bright its light is, for drawing: steadier while calm.) */
	public static float flicker(final long gameTime, final int id) {
		return 0.9F + 0.1F * Mth.sin((gameTime + id) * 0.7F);
	}
}
