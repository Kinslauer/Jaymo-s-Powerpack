package com.jaymoskingdoms.starlight.boss;

import com.jaymoskingdoms.Fx;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * One of the six bolts of the Gatekeeper's Mystic Volley: it goes out wide, then closes on the spot where his foe was as it was loosed, and flies
 * straight on from there. It never follows anybody, so keep moving. It breaks nothing.
 */
public final class MysticBolt extends ThrowableItemProjectile {
	static final float HURTS = 5.0F;
	static final int COLOR = 0x9C6BFF;
	private static final double SPEED = 0.85;
	/** How far off its line it's loosed (degrees, the outermost), how fast it comes back to it each tick, and how long it flies. */
	private static final float WIDE = 38.0F;
	private static final double CLOSES = 0.34;
	private static final int FLIES = 50;

	private Vec3 at = Vec3.ZERO;
	private boolean closed = true;

	public MysticBolt(EntityType<? extends MysticBolt> type, Level level) {
		super(type, level);
	}

	MysticBolt(ServerLevel level, LivingEntity owner, Vec3 at, int which) {
		super(StarlightBosses.MYSTIC_BOLT, owner, level, new ItemStack(Items.AMETHYST_SHARD));
		this.at = at;
		this.closed = false;
		this.setPos(owner.position().add(0.0, 1.45, 0.0));
		// (one to each side in turn, the outermost first)
		float turn = (which % 2 == 0 ? 1.0F : -1.0F) * WIDE * (1.0F - which / 2 * 0.3F);
		Vec3 to = at.subtract(this.position()).normalize();
		this.setDeltaMovement(to.yRot(turn * Mth.DEG_TO_RAD).add(0.0, 0.12, 0.0).normalize().scale(SPEED));
	}

	@Override
	protected Item getDefaultItem() {
		return Items.AMETHYST_SHARD;
	}

	@Override
	protected double getDefaultGravity() {
		return 0.0;
	}

	@Override
	public void tick() {
		if (this.level() instanceof ServerLevel level) {
			if (this.tickCount > FLIES) {
				this.bursts(level);
				return;
			}
			if (!this.closed) {
				Vec3 to = this.at.subtract(this.position());
				if (to.length() <= SPEED * 1.5) {
					this.closed = true;
				} else {
					this.setDeltaMovement(this.getDeltaMovement().normalize().lerp(to.normalize(), CLOSES).normalize().scale(SPEED));
					this.needsSync = true;
				}
			}
			level.sendParticles(Fx.mote(COLOR, 0.9F), this.getX(), this.getY(), this.getZ(), 2, 0.03, 0.03, 0.03, 0.0);
		}
		super.tick();
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return !(entity instanceof TheGatekeeper) && !(entity instanceof MysticBolt) && super.canHitEntity(entity);
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		if (this.level() instanceof ServerLevel level) {
			hit.getEntity().hurtServer(level, this.damageSources().thrown(this, this.getOwner()), HURTS);
			this.bursts(level);
		}
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		super.onHitBlock(hit);
		if (this.level() instanceof ServerLevel level) {
			this.bursts(level);
		}
	}

	private void bursts(ServerLevel level) {
		Fx.blast(level, this.position(), 0.7F, COLOR);
		this.discard();
	}
}
