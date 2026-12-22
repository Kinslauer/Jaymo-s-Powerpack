package com.jaymospowers.power.nanite.unbound;

import com.jaymospowers.power.nanite.NanoDamage;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * One of the two others when The Unbound splits in three (Andy's nanite mob pick u5): it circles whoever its player is
 * fighting and darts in to bite, or keeps beside them. It has no health of its own: a hit on it wears down their core.
 */
public class UnboundPiece extends Mob {
	/** Its bite, and how often; how far out it circles; how often it darts in (ticks), and for how long. */
	static final float BITE = 6.0F;
	static final int BITE_EVERY = 15, DART_EVERY = 50, DART = 16;
	static final double OUT = 4.0;

	private @Nullable UUID player;
	private int which;
	private int biteIn;

	public UnboundPiece(final EntityType<? extends UnboundPiece> type, final Level level) {
		super(type, level);
		this.setNoGravity(true);
	}

	void of(final ServerPlayer player, final int which) {
		this.player = player.getUUID();
		this.which = which;
	}

	private @Nullable ServerPlayer owner() {
		return this.player != null && this.level() instanceof ServerLevel level && level.getPlayerByUUID(this.player) instanceof ServerPlayer owner
			&& Unbound.on(owner) ? owner : null;
	}

	@Override
	protected void customServerAiStep(final ServerLevel level) {
		super.customServerAiStep(level);
		final ServerPlayer owner = this.owner();
		if (owner == null) {
			this.discard();
			return;
		}
		// (caught in a block, it finds its way out through it)
		this.noPhysics = !level.noCollision(this, this.getBoundingBox().deflate(0.15));
		if (this.tickCount % 10 == 0 || this.getTarget() != null && !Unbound.fights(owner, this.getTarget())) {
			this.setTarget(Unbound.foe(level, owner));
		}
		if (this.tickCount < 12) {
			return; // (just split off: it flies apart a moment first)
		}
		final LivingEntity target = this.getTarget();
		final double around = this.which * Math.PI + this.tickCount * 0.045;
		if (target == null) {
			this.steer(owner.getBoundingBox().getCenter().add(Math.cos(around) * OUT * 0.7, 0.6, Math.sin(around) * OUT * 0.7), 0.7);
			return;
		}
		final Vec3 at = target.getBoundingBox().getCenter();
		if ((this.tickCount + this.which * DART_EVERY / 2) % DART_EVERY < DART) {
			this.steer(at, 0.75);
		} else {
			this.steer(at.add(Math.cos(around) * OUT, 1.2, Math.sin(around) * OUT), 0.5);
		}
		if (--this.biteIn <= 0 && this.getBoundingBox().inflate(0.4).intersects(target.getBoundingBox())) {
			this.biteIn = BITE_EVERY;
			target.hurtServer(level, NanoDamage.of(level, NanoDamage.NANITE_SWARM, this, owner), BITE);
		}
	}

	/** Eases toward a spot, slowing as it gets there. */
	private void steer(final Vec3 to, final double speed) {
		final Vec3 way = to.subtract(this.getBoundingBox().getCenter());
		final double far = way.length();
		final Vec3 want = far < 1.0E-4 ? Vec3.ZERO : way.scale(Math.min(speed, far * 0.25) / far);
		this.setDeltaMovement(this.getDeltaMovement().add(want.subtract(this.getDeltaMovement()).scale(0.2)));
	}

	@Override
	public void travel(final Vec3 input) {
		this.move(MoverType.SELF, this.getDeltaMovement());
		this.setDeltaMovement(this.getDeltaMovement().scale(0.95));
	}

	@Override
	public boolean hurtServer(final ServerLevel level, final DamageSource source, final float amount) {
		final ServerPlayer owner = this.owner();
		if (owner != null && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			Unbound.hurt(owner, source, amount);
			return false;
		}
		return super.hurtServer(level, source, amount);
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean canBeCollidedWith(final @Nullable Entity entity) {
		return false;
	}

	@Override
	public boolean causeFallDamage(final double fallDistance, final float multiplier, final DamageSource source) {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(final double distance) {
		return false;
	}

	@Override
	public boolean canUsePortal(final boolean allowPassengers) {
		return false;
	}
}
