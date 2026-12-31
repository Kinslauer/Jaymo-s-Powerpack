package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.DamageKinds;
import java.util.UUID;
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
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A scout drone (Andy's pick, 2026-12-29: "A realm at war sends one after you if you cross its border"): a brass flyer from the
 * steam towns, who lend them to realms at war as they lend airships. {@link ScoutDrones} sends it and hears what it sees. It
 * hangs behind whoever crossed the border and never fires; with them in sight for {@link #SURE} ticks it knows them. Out of sight
 * for {@link #LOSE} ticks, over the border again or after {@link #LIFE} ticks it goes home. A blade breaks it into scrap. Frost
 * or lightning, a chill deep enough to frost it over, or a thunderstorm it is caught out in brings it down whole, and its core
 * ({@link ScoutDrones#CORE}) says who sent it. Never saved: a server that stops calls them all home.
 */
public final class ScoutDrone extends PathfinderMob {
	static final double HEALTH = 10.0, ARMOR = 4.0;
	/** How high over them and how far out it hangs (blocks), and its pace watching and going home (blocks a tick). */
	static final double HOVER = 6.0, OUT = 8.0, PACE = 0.42, HOME_PACE = 0.7;
	/** In sight this long it knows them; unseen this long it gives up; it never stays out longer than this (ticks). */
	static final int SURE = 60, LOSE = 20 * 20, LIFE = 20 * 60 * 4;
	/** It can make out somebody this far off (blocks). */
	static final double SIGHT = 40.0;
	/** Gone this long after turning for home, seen or not (ticks); it never falls longer than this. */
	static final int GONE = 20 * 12, FALL_MOST = 20 * 10;
	/** Caught out under a thunderstorm, one tick in this many brings it down. */
	static final int STORM_ONE_IN = 500;
	/** Its rotors are heard every this many ticks. */
	private static final int HUM_EVERY = 28;

	private static final EntityDataAccessor<Boolean> DOWN = SynchedEntityData.defineId(ScoutDrone.class, EntityDataSerializers.BOOLEAN);

	/** Whom it was sent after, and the realm that sent it (its id and its name as it was then). */
	@Nullable UUID prey;
	int realm = -1;
	String sender = "";
	private int lived, seen, unseen, homeward = -1, fallen;
	private boolean told;

	public ScoutDrone(EntityType<? extends ScoutDrone> type, Level level) {
		super(type, level);
		this.setNoGravity(true);
	}

	static AttributeSupplier.Builder createAttributes() {
		return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ARMOR, ARMOR)
			.add(Attributes.MOVEMENT_SPEED, 0.0).add(Attributes.KNOCKBACK_RESISTANCE, 0.4);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(DOWN, false);
	}

	/** Whether it has been brought down: its rotors have stopped and it is falling. */
	public boolean down() {
		return this.entityData.get(DOWN);
	}

	/** Whether it has turned for home. */
	boolean leaving() {
		return this.homeward >= 0;
	}

	/** Sends it home: it climbs away toward the seat of whoever sent it. */
	void goHome() {
		if (this.homeward < 0) {
			this.homeward = 0;
		}
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level) || !this.isAlive()) {
			return;
		}
		if (this.down()) {
			this.fall(level);
			return;
		}
		if (this.isFullyFrozen() || level.isThundering() && this.random.nextInt(STORM_ONE_IN) == 0 && level.isRainingAt(this.blockPosition())) {
			this.bringDown(level);
			return;
		}
		if (this.tickCount % HUM_EVERY == 0) {
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.BEE_LOOP, SoundSource.NEUTRAL, 0.35F, 0.6F);
		}
		if (this.homeward >= 0 || ++this.lived > LIFE) {
			this.homeward(level);
			return;
		}
		ServerPlayer who = this.prey == null ? null : level.getServer().getPlayerList().getPlayer(this.prey);
		if (who == null || who.level() != level || !who.isAlive() || who.isSpectator() || who.isCreative()) {
			this.goHome();
			return;
		}
		this.watch(level, who);
	}

	/** It hangs behind them, and minds whether it can see them. */
	private void watch(ServerLevel level, ServerPlayer who) {
		// (behind the way they look, swinging slowly from side to side)
		double turn = (who.getYRot() + 180.0F + 50.0 * Math.sin((this.tickCount + this.getId() * 31) * 0.01)) * Mth.DEG_TO_RAD;
		Vec3 post = who.position().add(-Math.sin(turn) * OUT, HOVER, Math.cos(turn) * OUT);
		this.steer(post, PACE);
		this.getLookControl().setLookAt(who, 30.0F, 60.0F);
		this.face(who.position());
		if (who.distanceTo(this) <= SIGHT && !who.isInvisible() && this.hasLineOfSight(who)) {
			this.unseen = 0;
			if (++this.seen >= SURE && !this.told) {
				this.told = true;
				ScoutDrones.saw(level, this, who);
			} else if (this.told && this.seen % ScoutDrones.WORD_EVERY == 0) {
				ScoutDrones.word(level, this, who);
			}
		} else if (++this.unseen > LOSE) {
			this.goHome();
		}
		if (this.tickCount % 20 == 0 && !ScoutDrones.over(level, this.realm, who)) {
			this.goHome();
		}
	}

	private void homeward(ServerLevel level) {
		Faction f = Factions.get(level.getServer(), this.realm);
		Vec3 to = f != null ? Vec3.atBottomCenterOf(f.seat()) : this.position().add(this.getLookAngle().scale(64.0));
		Vec3 way = new Vec3(to.x - this.getX(), 0.0, to.z - this.getZ());
		way = way.lengthSqr() < 1.0 ? new Vec3(1.0, 0.0, 0.0) : way.normalize();
		this.steer(this.position().add(way.x * 8.0, 3.0, way.z * 8.0), HOME_PACE);
		this.face(this.position().add(way));
		if (++this.homeward > GONE || this.homeward > 40 && OutOfView.unseen(level, this.position())) {
			this.discard();
		}
	}

	private void steer(Vec3 goal, double pace) {
		Vec3 d = goal.subtract(this.position());
		// (something in its way: up and over)
		if (this.horizontalCollision) {
			d = d.add(0.0, 4.0, 0.0);
		}
		Vec3 step = d.lengthSqr() > pace * pace ? d.normalize().scale(pace) : d;
		this.setDeltaMovement(this.getDeltaMovement().scale(0.7).add(step.scale(0.3)));
	}

	private void face(Vec3 at) {
		float want = (float) (Mth.atan2(at.z - this.getZ(), at.x - this.getX()) * Mth.RAD_TO_DEG) - 90.0F;
		this.setYRot(Mth.approachDegrees(this.getYRot(), want, 12.0F));
		this.yBodyRot = this.getYRot();
	}

	// ---- brought down ------------------------------------------------------------------------------------------------------

	/** Frost or a storm has it: the rotors stop and it drops out of the air whole. */
	void bringDown(ServerLevel level) {
		if (this.down()) {
			return;
		}
		this.entityData.set(DOWN, true);
		this.setNoGravity(false);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, this.getX(), this.getY(0.5), this.getZ(), 14, 0.25, 0.2, 0.25, 0.2);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.COPPER_BULB_TURN_OFF, SoundSource.NEUTRAL, 1.0F, 0.6F);
	}

	private void fall(ServerLevel level) {
		if (this.fallen % 4 == 0) {
			level.sendParticles(ParticleTypes.SMOKE, this.getX(), this.getY(0.5), this.getZ(), 1, 0.1, 0.1, 0.1, 0.01);
		}
		if (++this.fallen > 1 && (this.onGround() || this.isInWater()) || this.fallen > FALL_MOST) {
			this.spawnAtLocation(level, ScoutDrones.core(this.realm, this.sender));
			level.sendParticles(ParticleTypes.POOF, this.getX(), this.getY(0.5), this.getZ(), 6, 0.2, 0.1, 0.2, 0.02);
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.COPPER_BREAK, SoundSource.NEUTRAL, 1.0F, 0.9F);
			this.discard();
		}
	}

	@Override
	public void thunderHit(ServerLevel level, LightningBolt lightning) {
		this.bringDown(level);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (this.down()) {
			return false;
		}
		DamageKinds.Kind kind = DamageKinds.of(this, source);
		if (kind == DamageKinds.Kind.COLD || kind == DamageKinds.Kind.LIGHTNING) {
			this.bringDown(level);
			return true;
		}
		return super.hurtServer(level, source, amount);
	}

	/** Broken by a blow, there's only scrap: whatever it knew went with it. */
	@Override
	public void die(DamageSource source) {
		if (!this.dead && this.level() instanceof ServerLevel level) {
			this.spawnAtLocation(level, new ItemStack(Items.COPPER_INGOT, 1 + this.random.nextInt(2)));
			if (this.random.nextBoolean()) {
				this.spawnAtLocation(level, new ItemStack(Items.REDSTONE));
			}
		}
		super.die(source);
	}

	// ---- a machine ---------------------------------------------------------------------------------------------------------

	@Override
	public boolean causeFallDamage(double fallDistance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected boolean canRide(Entity vehicle) {
		return false;
	}

	@Override
	protected @Nullable SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.COPPER_HIT;
	}

	@Override
	protected @Nullable SoundEvent getDeathSound() {
		return SoundEvents.COPPER_BREAK;
	}
}
