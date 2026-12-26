package com.jaymospowers.power.zfighter.incursion;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A bomb out of a {@link RaidBomber}: it falls and goes off where it lands. Ported from Incursions: Colliding Worlds 1.6.2
 * ({@code AirBomb}, davit), with their leave ({@code licenses/incursions/PERMISSION.md}).
 */
public class RaidBomb extends Entity {
	// ---- tuning ----
	/** Its blast (TNT is 4). */
	private static final float POWER = 2.6F;
	/** How fast it gathers speed, how fast it may fall, and how long it lasts (ticks). */
	private static final double GRAVITY = 0.06, FASTEST = 2.4, DRAG = 0.99;
	private static final int LASTS = 300;

	public RaidBomb(EntityType<? extends RaidBomb> type, Level level) {
		super(type, level);
	}

	static void drop(ServerLevel level, Vec3 from, Vec3 motion) {
		RaidBomb bomb = new RaidBomb(Raids.BOMB, level);
		bomb.setPos(from);
		bomb.setDeltaMovement(motion);
		level.addFreshEntity(bomb);
		level.playSound(null, from.x, from.y - 12.0, from.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.HOSTILE, 3.0F, 0.5F);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
	}

	@Override
	public void tick() {
		super.tick();
		Vec3 motion = this.getDeltaMovement(), from = this.position(), to = from.add(motion);
		this.setDeltaMovement(motion.x * DRAG, Math.max(-FASTEST, motion.y - GRAVITY), motion.z * DRAG);
		if (!(this.level() instanceof ServerLevel level)) {
			this.setPos(to);
			this.level().addParticle(ParticleTypes.SMOKE, from.x, from.y + 0.5, from.z, 0.0, 0.02, 0.0);
			return;
		}
		if (this.tickCount > LASTS || to.y <= level.getMinY()) {
			this.discard();
			return;
		}
		HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this));
		if (hit.getType() == HitResult.Type.MISS) {
			this.setPos(to);
			return;
		}
		Vec3 at = hit.getLocation();
		level.explode(this, at.x, at.y, at.z, POWER, Level.ExplosionInteraction.MOB);
		StarGun.shaken(level, at);
		this.discard();
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 200.0 * 200.0;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
	}
}
