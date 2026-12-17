package com.jaymoskingdoms.gritshell;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.syncher.SynchedEntityData;

/**
 * A gob of mud the gritshell spits or throws up digging and spinning (the mod's Mud): {@link #DAMAGE} where it lands,
 * and on a player it mucks up three of their slots, smears their sight and muddies their hearts ({@link Mudding}).
 */
public class MudBall extends ThrowableProjectile {
	static final float DAMAGE = 3.0F;
	/** Its fall and drag per tick (the throwable's own). */
	static final double GRAVITY = 0.03, DRAG = 0.99;

	public MudBall(EntityType<? extends MudBall> type, Level level) {
		super(type, level);
	}

	public MudBall(Level level, LivingEntity owner) {
		super(Gritshells.MUD_BALL, owner.getX(), owner.getEyeY() - 0.1, owner.getZ(), level);
		this.setOwner(owner);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
	}

	@Override
	protected double getDefaultGravity() {
		return GRAVITY;
	}

	/** The throw from {@code from} that lands on {@code to} after {@code ticks} ticks of its flight. */
	static Vec3 aim(Vec3 from, Vec3 to, int ticks) {
		// each tick: falls, slows, moves; where it ends is the throw times the sum of the slowing, plus the fall
		double carry = 0.0, fall = 0.0, v = 0.0, k = 1.0;
		for (int i = 0; i < ticks; i++) {
			k *= DRAG;
			carry += k;
			v = (v - GRAVITY) * DRAG;
			fall += v;
		}
		Vec3 gap = to.subtract(from).subtract(0.0, fall, 0.0);
		return gap.scale(1.0 / carry);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide() && this.tickCount % 2 == 0) {
			Vec3 d = this.getDeltaMovement();
			for (int i = 0; i < 2; i++) {
				this.level().addParticle(Gritshells.MUD, this.getX() + d.x * i / 4.0, this.getY() + d.y * i / 4.0, this.getZ() + d.z * i / 4.0,
					-d.x, -d.y + 0.2, -d.z);
			}
		}
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		Entity entity = hit.getEntity();
		Entity owner = this.getOwner();
		if (!(this.level() instanceof ServerLevel level) || owner != null && (entity == owner || entity.isAlliedTo(owner) || owner.isAlliedTo(entity))) {
			return;
		}
		DamageSource source = new DamageSource(level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
			.getOrThrow(Gritshells.MUD_DAMAGE), this, owner);
		if (entity.hurtServer(level, source, DAMAGE) && entity instanceof ServerPlayer player) {
			Mudding.mudded(player);
		}
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		super.onHitBlock(hit);
		if (this.level() instanceof ServerLevel level) {
			Direction face = hit.getDirection();
			Vec3 at = Vec3.atCenterOf(hit.getBlockPos()).add(face.getStepX() * 0.51, face.getStepY() * 0.51, face.getStepZ() * 0.51);
			level.sendParticles(Gritshells.MUD_SPLASH, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
	}

	@Override
	protected void onHit(HitResult hit) {
		super.onHit(hit);
		if (this.level() instanceof ServerLevel level) {
			level.playSound(null, this.getX(), this.getY(), this.getZ(), Gritshells.MUD_SPLAT, SoundSource.HOSTILE, 1.0F,
				0.9F + this.random.nextFloat() * 0.2F);
			level.sendParticles(Gritshells.MUD, this.getX(), this.getY(), this.getZ(), 8, 0.15, 0.15, 0.15, 0.3);
			this.discard();
		}
	}
}
