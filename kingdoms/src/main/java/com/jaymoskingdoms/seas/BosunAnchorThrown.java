package com.jaymoskingdoms.seas;

import java.util.UUID;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The bosun's anchor out on its chain ({@link BosunAnchor}): it flies out to {@link #RANGE}, bites the first body it meets and
 * drags it back to its thrower's feet, where it's laid out; or strikes the ground or a wall, or nothing, and is hauled in. A
 * raised shield turns it. What's too big or too well rooted to be dragged only takes the hurt. Never saved.
 */
public final class BosunAnchorThrown extends Projectile {
	static final float HURT = 9.0F, CAST_SPEED = 1.5F;
	/** How far it goes (blocks) before the chain's out, and how fast it falls, comes home, and drags someone (blocks a tick). */
	static final double RANGE = 13.0, GRAVITY = 0.03, HOME_SPEED = 1.15, DRAG_SPEED = 0.62;
	/** A body wider than this isn't dragged. How near its thrower one is let go of, and the anchor is in hand (blocks). */
	static final double WIDEST = 1.7, LET_GO = 2.4, IN_HAND = 1.3;
	/** How long it lies where it struck, and the longest it drags (ticks). */
	static final int LIE = 5, DRAG_MOST = 50;

	private @Nullable LivingEntity caught;
	private boolean homeward;
	private int wait, dragged;
	private @Nullable UUID holder;

	public BosunAnchorThrown(EntityType<? extends BosunAnchorThrown> type, Level level) {
		super(type, level);
	}

	BosunAnchorThrown(Level level, LivingEntity thrower) {
		this(BosunAnchor.THROWN, level);
		this.setOwner(thrower);
		this.holder = thrower.getUUID();
		this.setPos(thrower.getX(), thrower.getEyeY() - 0.25, thrower.getZ());
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return super.canHitEntity(entity) && entity instanceof LivingEntity && entity != this.getOwner();
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (!(this.getOwner() instanceof LivingEntity owner) || !owner.isAlive() || owner.level() != level || !BosunAnchor.carries(owner)
			|| this.distanceToSqr(owner) > RANGE * RANGE * 4.0) {
			this.discard();
			return;
		}
		if (this.wait > 0) {
			this.wait--;
		} else if (this.homeward) {
			this.home(level, owner);
		} else {
			this.fly(level, owner);
		}
	}

	private void fly(ServerLevel level, LivingEntity owner) {
		this.setDeltaMovement(this.getDeltaMovement().add(0.0, -GRAVITY, 0.0));
		HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
		if (hit instanceof EntityHitResult body && body.getEntity() instanceof LivingEntity target) {
			this.setPos(target.getX(), target.getY(0.5), target.getZ());
			this.bite(level, owner, target);
			return;
		}
		if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
			this.setPos(hit.getLocation());
			BlockState struck = level.getBlockState(block.getBlockPos());
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, struck), this.getX(), this.getY(), this.getZ(), 14, 0.2, 0.1, 0.2, 0.08);
			level.playSound(null, this.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.6F, 0.7F);
			this.turn(LIE);
			return;
		}
		this.setPos(this.position().add(this.getDeltaMovement()));
		if (this.distanceToSqr(owner) > RANGE * RANGE) {
			level.playSound(null, this.blockPosition(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 1.0F, 0.6F);
			this.turn(0);
		}
	}

	private void bite(ServerLevel level, LivingEntity owner, LivingEntity target) {
		boolean hurt = target.hurtServer(level, this.damageSources().mobProjectile(this, owner), HURT);
		level.playSound(null, target.blockPosition(), hurt ? SoundEvents.TRIDENT_HIT : SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 1.1F, 0.6F);
		if (hurt && target.isAlive() && target.getBbWidth() <= WIDEST && target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) < 0.95) {
			this.caught = target;
		}
		this.turn(3);
	}

	private void turn(int wait) {
		this.homeward = true;
		this.wait = wait;
		this.setDeltaMovement(Vec3.ZERO);
	}

	private void home(ServerLevel level, LivingEntity owner) {
		Vec3 to = owner.getBoundingBox().getCenter().subtract(this.position());
		LivingEntity body = this.caught;
		if (body == null) {
			if (to.length() < IN_HAND + HOME_SPEED) {
				this.discard();
				return;
			}
			this.setPos(this.position().add(to.normalize().scale(HOME_SPEED)));
			return;
		}
		if (!body.isAlive() || body.level() != level || ++this.dragged > DRAG_MOST) {
			this.caught = null;
			return;
		}
		Vec3 pull = owner.position().subtract(body.position());
		if (pull.horizontalDistance() < LET_GO) {
			this.caught = null;
			body.setDeltaMovement(Vec3.ZERO);
			body.syncVelocity = true;
			BosunAnchor.fell(body, level.getGameTime());
			return;
		}
		double pace = DRAG_SPEED * (1.0 - Mth.clamp(body.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.0, 0.8));
		Vec3 along = new Vec3(pull.x, 0.0, pull.z).normalize().scale(pace);
		// (over a step or up out of the water, and not held aloft)
		double up = body.horizontalCollision || pull.y > 1.0 ? 0.32 : Math.min(body.getDeltaMovement().y, 0.08);
		body.setDeltaMovement(along.x, up, along.z);
		body.syncVelocity = true;
		body.fallDistance = 0.0;
		this.setPos(body.getX(), body.getY(0.5), body.getZ());
		if (this.dragged % 5 == 1) {
			level.playSound(null, body.blockPosition(), SoundEvents.CHAIN_STEP, SoundSource.PLAYERS, 1.2F, 0.6F);
			BlockState ground = body.getBlockStateOn();
			if (!ground.isAir()) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), body.getX(), body.getY() + 0.1, body.getZ(), 8, 0.3, 0.05, 0.3, 0.05);
			}
		}
	}

	@Override
	public void onRemoval(RemovalReason reason) {
		super.onRemoval(reason);
		if (!this.level().isClientSide() && this.holder != null) {
			BosunAnchor.back(this.holder, this.getOwner() instanceof LivingEntity who ? who : null);
		}
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 96.0 * 96.0;
	}
}
