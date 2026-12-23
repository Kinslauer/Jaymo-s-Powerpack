package com.jaymospowers.power.nanite.nest;

import com.jaymospowers.power.nanite.NanoSounds;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A Shard Arrow, made with a Shardling Crystal: whatever it hits, it bursts into five shards like a
 * Shardling's volley, 1 heart each. Off a creature they fly on past it (never back into it); off a block they spray
 * back out of it. Either way the arrow is gone: there's nothing left to pick up.
 */
public class ShardArrow extends AbstractArrow {
	public static final int SHARDS = 5;
	public static final float SHARD_DAMAGE = 2.0F;
	private boolean burst;

	public ShardArrow(final EntityType<? extends ShardArrow> type, final Level level) {
		super(type, level);
	}

	public ShardArrow(final Level level, final LivingEntity owner, final ItemStack pickup, final @Nullable ItemStack weapon) {
		super(NestMobs.SHARD_ARROW, owner, level, pickup, weapon);
	}

	public ShardArrow(final Level level, final double x, final double y, final double z, final ItemStack pickup, final @Nullable ItemStack weapon) {
		super(NestMobs.SHARD_ARROW, x, y, z, level, pickup, weapon);
	}

	@Override
	protected void onHitEntity(final EntityHitResult hit) {
		final Vec3 heading = this.getDeltaMovement();
		super.onHitEntity(hit);
		this.burst(hit.getLocation(), heading, null, hit.getEntity());
	}

	@Override
	protected void onHitBlock(final BlockHitResult hit) {
		final Vec3 heading = this.getDeltaMovement();
		super.onHitBlock(hit);
		this.burst(hit.getLocation(), heading, hit.getDirection(), null);
		this.discard();
	}

	/** Five shards from where it hit: on along its way past a creature, or back out off a block's face. */
	private void burst(final Vec3 at, final Vec3 heading, final @Nullable Direction face, final @Nullable Entity struck) {
		if (this.burst || !(this.level() instanceof ServerLevel level)) {
			return;
		}
		this.burst = true;
		Vec3 way = heading.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : heading.normalize();
		Vec3 from = at;
		if (face != null) {
			// off a block: mirror the way it came in across the face, and start just out of it
			final Vec3 normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
			way = way.subtract(normal.scale(2.0 * way.dot(normal))).normalize();
			from = at.add(normal.scale(0.25));
		}
		for (int i = 0; i < SHARDS; i++) {
			final Shard shard = new Shard(NestMobs.SHARD, level);
			shard.setOwner(this.getOwner());
			shard.burstFrom(SHARD_DAMAGE, struck);
			shard.setPos(from.x, from.y, from.z);
			shard.shoot(way.x, way.y + 0.05, way.z, 0.9F, 16.0F);
			level.addFreshEntity(shard);
		}
		this.playSound(NanoSounds.SHARDLING_VOLLEY, 0.8F, 1.3F + this.random.nextFloat() * 0.2F);
	}

	@Override
	protected ItemStack getDefaultPickupItem() {
		return new ItemStack(NestBlocks.SHARD_ARROW);
	}
}
