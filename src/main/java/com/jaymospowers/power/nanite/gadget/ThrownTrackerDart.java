package com.jaymospowers.power.nanite.gadget;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;

/** A thrown Tracker Dart: whatever it hits, its thrower sees through walls for a few minutes (see Trackers). */
public class ThrownTrackerDart extends ThrowableItemProjectile {
	public ThrownTrackerDart(final EntityType<? extends ThrownTrackerDart> type, final Level level) {
		super(type, level);
	}

	public ThrownTrackerDart(final Level level, final LivingEntity owner, final ItemStack stack) {
		super(Gadgets.TRACKER_DART_ENTITY, owner, level, stack);
	}

	public ThrownTrackerDart(final Level level, final double x, final double y, final double z, final ItemStack stack) {
		super(Gadgets.TRACKER_DART_ENTITY, x, y, z, level, stack);
	}

	@Override
	protected Item getDefaultItem() {
		return Gadgets.TRACKER_DART;
	}

	/** (A dart barely drops: it flies nearly straight.) */
	@Override
	protected double getDefaultGravity() {
		return 0.012;
	}

	@Override
	public void tick() {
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
	}

	@Override
	protected void onHitEntity(final EntityHitResult hit) {
		super.onHitEntity(hit);
		if (this.level() instanceof ServerLevel level && hit.getEntity() instanceof LivingEntity target && this.getOwner() instanceof Player owner) {
			if (this.getItem().is(net.minecraft.world.item.Items.AMETHYST_SHARD)) {
				if (target.hurtServer(level, damageSources().thrown(this, owner), 2)) {
					target.setAttached(com.jaymospowers.power.nanite.form.NanoAttachments.DART_MARK, level.getGameTime() + 1200L);
					// (pick c3) the dart's nanites pair a Rig or Octo arms, or shut a golem down
					if (owner instanceof net.minecraft.server.level.ServerPlayer host) {
						com.jaymospowers.power.nanite.server.NanitePairing.touched(host, target);
					}
				}
			} else {
				Trackers.tag(level, target, owner, Trackers.TIMED);
			}
		}
		this.discard();
	}

	@Override
	protected void onHitBlock(final BlockHitResult hit) {
		super.onHitBlock(hit);
		this.discard();
	}
}
