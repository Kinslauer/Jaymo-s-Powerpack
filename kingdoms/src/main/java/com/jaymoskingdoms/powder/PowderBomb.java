package com.jaymoskingdoms.powder;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

/**
 * Mercenaries &amp; Artificers' 'Snowball' bomb (its sprite, CC0) as a powder bomb ({@link Explosives}): thrown, it bursts on
 * the first block or body it hits, hurting everyone near and cratering the ground a little.
 */
public class PowderBomb extends ThrowableItemProjectile {
	static final double GRAVITY = 0.05;
	static final int LIFETIME = 200;

	public PowderBomb(EntityType<? extends PowderBomb> type, Level level) {
		super(type, level);
	}

	PowderBomb(net.minecraft.world.entity.LivingEntity owner, Level level, net.minecraft.world.item.ItemStack stack) {
		super(Explosives.BOMB_TYPE, owner, level, stack);
	}

	@Override
	protected Item getDefaultItem() {
		return Explosives.BOMB;
	}

	@Override
	protected double getDefaultGravity() {
		return GRAVITY;
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			this.level().addParticle(ParticleTypes.SMOKE, this.getX(), this.getY() + 0.15, this.getZ(), 0.0, 0.02, 0.0);
		} else if (this.tickCount > LIFETIME) {
			this.discard();
		}
	}

	@Override
	protected void onHit(HitResult hit) {
		super.onHit(hit);
		if (this.level() instanceof ServerLevel level && !this.isRemoved()) {
			this.discard();
			Explosives.blast(level, this.position(), this, this.getOwner(), Explosives.BOMB_DAMAGE, Explosives.BOMB_RADIUS, Explosives.SMALL_CRATER,
				Explosives.spellOf(this.getItem()));
		}
	}
}
