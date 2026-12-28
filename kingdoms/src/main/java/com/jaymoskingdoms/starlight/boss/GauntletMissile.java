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
import org.jspecify.annotations.Nullable;

/**
 * One of a false Gatekeeper's eight missiles: it flies out to a side, then bends after whom it was loosed at, but only so sharply, so a
 * step aside at the last loses it. It breaks nothing.
 */
public final class GauntletMissile extends ThrowableItemProjectile {
	static final float HURTS = 3.0F;
	private static final double SPEED = 0.62;
	/** How far it bends each tick (of the way round to its foe), from when (ticks), and how long it flies. */
	private static final double BENDS = 0.16;
	private static final int BENDS_FROM = 4, FLIES = 70;

	private @Nullable LivingEntity after;

	public GauntletMissile(EntityType<? extends GauntletMissile> type, Level level) {
		super(type, level);
	}

	GauntletMissile(ServerLevel level, LivingEntity owner, LivingEntity after, int which) {
		super(StarlightBosses.GAUNTLET_MISSILE, owner, level, new ItemStack(Items.FIRE_CHARGE));
		this.after = after;
		float side = which % 2 == 0 ? 1.0F : -1.0F, yaw = owner.yBodyRot * Mth.DEG_TO_RAD;
		Vec3 right = new Vec3(-Mth.cos(yaw), 0.0, -Mth.sin(yaw));
		this.setPos(owner.position().add(right.scale(side * 0.5)).add(0.0, 1.35, 0.0));
		Vec3 to = after.getBoundingBox().getCenter().subtract(this.position()).normalize();
		this.setDeltaMovement(to.add(right.scale(side * (0.35 + 0.12 * (which / 2)))).add(0.0, 0.25, 0.0).normalize().scale(SPEED));
	}

	@Override
	protected Item getDefaultItem() {
		return Items.FIRE_CHARGE;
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
			if (this.tickCount >= BENDS_FROM && this.after != null && this.after.isAlive()) {
				Vec3 to = this.after.getBoundingBox().getCenter().subtract(this.position()).normalize(), now = this.getDeltaMovement().normalize();
				this.setDeltaMovement(now.lerp(to, BENDS).normalize().scale(SPEED));
				this.needsSync = true;
			}
			level.sendParticles(Fx.mote(FalseGatekeeper.LIGHT, 0.7F), this.getX(), this.getY(), this.getZ(), 1, 0.02, 0.02, 0.02, 0.0);
		}
		super.tick();
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return !(entity instanceof TheGatekeeper) && !(entity instanceof GauntletMissile) && super.canHitEntity(entity);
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
		Fx.blast(level, this.position(), 0.6F, FalseGatekeeper.LIGHT);
		this.discard();
	}
}
