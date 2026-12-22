package com.jaymospowers.power.nanite.gadget;

import com.jaymospowers.power.nanite.NanoSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A thrown Naniteball (see NaniteballRules): the nanites eat at what it hits. It flies through water as if the water
 * weren't there (the game slows thrown things in water and lets currents carry them; not this), and lava burns it up.
 */
public class Naniteball extends ThrowableItemProjectile {
	/** How much of its speed a thrown thing keeps each tick in the air, and in water (the game's own numbers). */
	private static final double AIR_DRAG = 0.99;
	private static final double WATER_DRAG = 0.8;

	public Naniteball(final EntityType<? extends Naniteball> type, final Level level) {
		super(type, level);
	}

	public Naniteball(final Level level, final LivingEntity owner, final ItemStack stack) {
		super(Gadgets.NANITEBALL_ENTITY, owner, level, stack);
	}

	public Naniteball(final Level level, final double x, final double y, final double z, final ItemStack stack) {
		super(Gadgets.NANITEBALL_ENTITY, x, y, z, level, stack);
	}

	protected Naniteball(final EntityType<? extends Naniteball> type, final Level level, final double x, final double y, final double z, final ItemStack stack) {
		super(type, x, y, z, level, stack);
	}

	/** Does it eat the block it lands on? (A Naniteball always; a creeper's goo only if mobs may break things here.) */
	protected boolean eatsBlocks(final ServerLevel level) {
		return true;
	}

	@Override
	protected Item getDefaultItem() {
		return Gadgets.NANITEBALL;
	}

	@Override
	public void tick() {
		// in water, the game is about to take a fifth of its speed and only part of its fall: set it up so that what's
		// left is just what the air would have left (so it keeps flying, and falls, exactly as it would in the air)
		if (this.isInWater()) {
			final double gravity = this.getGravity();
			this.setDeltaMovement(this.getDeltaMovement().scale(AIR_DRAG).subtract(0.0, (AIR_DRAG - WATER_DRAG) * gravity, 0.0).scale(1.0 / WATER_DRAG));
		}
		// (already inside a creature as the tick starts: that's a hit, or it would fly straight through: see ThrownHits)
		if (this.level() instanceof ServerLevel && this.isAlive()) {
			final Entity inside = ThrownHits.inside(this, this::canHitEntity);
			if (inside != null) {
				this.hitTargetOrDeflectSelf(new EntityHitResult(inside, this.position()));
				if (this.isRemoved()) {
					return;
				}
			}
		}
		super.tick();
		// lava burns the nanites up
		if (!this.isRemoved() && this.level() instanceof ServerLevel level && this.isInLava()) {
			NaniteEating.fizz(level, this.position(), null);
			this.discard();
		}
	}

	/** Currents don't carry it either. */
	@Override
	public boolean isPushedByFluid() {
		return false;
	}

	@Override
	protected void onHitEntity(final EntityHitResult hit) {
		super.onHitEntity(hit);
		if (this.level() instanceof ServerLevel level) {
			NaniteEating.hitCreature(level, hit.getEntity(), this.getOwner(), hit.getLocation(), this.isInWater() || hit.getEntity().isInWater());
		}
	}

	@Override
	protected void onHitBlock(final BlockHitResult hit) {
		super.onHitBlock(hit);
		if (this.level() instanceof ServerLevel level) {
			if (this.eatsBlocks(level)) {
				NaniteEating.hitBlock(level, hit.getBlockPos(), this.getOwner(), hit.getLocation(), this.isInWater());
			} else {
				NaniteEating.splat(level, hit.getLocation(), this.isInWater());
			}
		}
	}

	@Override
	protected void onHit(final HitResult hit) {
		super.onHit(hit);
		if (!this.isRemoved() && this.level() instanceof ServerLevel level) {
			final Vec3 at = hit.getLocation();
			level.playSound(null, at.x, at.y, at.z, NanoSounds.SPLAT, SoundSource.NEUTRAL, 0.45F, 1.3F + level.getRandom().nextFloat() * 0.3F);
			this.discard();
		}
	}
}
