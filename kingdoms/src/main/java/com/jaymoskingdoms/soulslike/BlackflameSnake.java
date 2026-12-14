package com.jaymoskingdoms.soulslike;

import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A blackflame snake (Soulslike Weaponry's {@code BlackflameSnakeEntity}): a writhing run of dark fire that hunts one foe through
 * everything, bursting under all it passes every few ticks and throwing them up, until it catches a player or burns out, and
 * then blows up.
 */
public class BlackflameSnake extends Drifter {
	static final int LIFE = 100, HIT_EVERY = 4;
	static final double SPEED = 0.3, LIFT = 1.5;
	static final float BLAST = 2.0F;

	private @Nullable UUID target;
	private boolean caught;

	public BlackflameSnake(EntityType<? extends BlackflameSnake> type, Level level) {
		super(type, level);
	}

	BlackflameSnake hunt(Entity target) {
		this.target = target.getUUID();
		return this;
	}

	@Override
	protected int life() {
		return LIFE;
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		Entity prey = this.target == null ? null : level.getEntity(this.target);
		if (prey != null && prey.isAlive()) {
			Vec3 to = new Vec3(prey.getX() - this.getX(), (prey.getY(0.5) - this.getY(0.5)) / 4.0, prey.getZ() - this.getZ());
			if (to.lengthSqr() > 1.0E-6) {
				this.setDeltaMovement(to.normalize().scale(SPEED));
			}
		}
		if (this.tickCount % HIT_EVERY == 0) {
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY(0.5), this.getZ(), 40, 0.6, 0.6, 0.6, 0.1);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY(0.5), this.getZ(), 30, 0.6, 0.6, 0.6, 0.05);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox(), LivingEntity::isAlive)) {
				if (this.spares(e) || e instanceof NightProwler) {
					continue;
				}
				if (e.hurtServer(level, this.source(), this.damage())) {
					e.push(0.0, LIFT, 0.0);
					e.needsSync = true;
					if (e instanceof Player) {
						this.caught = true;
					}
				}
			}
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.0F, 1.0F);
		}
		if (this.caught) {
			this.expire(level);
			this.discard();
		}
	}

	@Override
	protected void expire(ServerLevel level) {
		level.explode(this, this.getX(), this.getY(), this.getZ(), BLAST, true, Level.ExplosionInteraction.MOB);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.caught = input.getBooleanOr("caught", false);
		String id = input.getStringOr("target", "");
		try {
			this.target = id.isEmpty() ? null : UUID.fromString(id);
		} catch (IllegalArgumentException e) {
			this.target = null;
		}
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("caught", this.caught);
		if (this.target != null) {
			output.putString("target", this.target.toString());
		}
	}
}
