package com.jaymoskingdoms.bomd;

import com.jaymoskingdoms.Fx;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A soul star thrown to find the Night Lich's tower, as an eye of ender finds a stronghold (Bosses of Mass Destruction's
 * {@code SoulStarEntity}, after the game's own eye; LGPL-3.0, miyo6032): it flies twelve blocks toward the nearest tower
 * and drops back as a soul star, never shattering.
 */
public final class SoulStarEye extends Projectile implements ItemSupplier {
	private double tx, ty, tz;

	public SoulStarEye(EntityType<? extends SoulStarEye> type, Level level) {
		super(type, level);
	}

	public SoulStarEye(Level level, double x, double y, double z) {
		this(Lich.SOUL_STAR_EYE, level);
		this.setPos(x, y, z);
	}

	/** Sets it off toward {@code pos} (it goes twelve blocks that way and eight up). */
	public void signalTo(BlockPos pos) {
		double dx = pos.getX() - this.getX(), dz = pos.getZ() - this.getZ();
		double h = Math.sqrt(dx * dx + dz * dz);
		if (h < 1.0E-6) {
			h = 1.0;
		}
		this.tx = this.getX() + dx / h * 12.0;
		this.tz = this.getZ() + dz / h * 12.0;
		this.ty = this.getY() + 8.0;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
	}

	@Override
	public ItemStack getItem() {
		return new ItemStack(Lich.SOUL_STAR);
	}

	@Override
	public void tick() {
		super.tick();
		Vec3 v = this.getDeltaMovement();
		double x = this.getX() + v.x, y = this.getY() + v.y, z = this.getZ() + v.z;
		double h = v.horizontalDistance();
		this.setXRot(turn(this.xRotO, (float) Math.toDegrees(Mth.atan2(v.y, h))));
		this.setYRot(turn(this.yRotO, (float) Math.toDegrees(Mth.atan2(v.x, v.z))));
		if (this.level() instanceof ServerLevel level) {
			double dx = this.tx - x, dz = this.tz - z;
			double dist = Math.sqrt(dx * dx + dz * dz);
			double k = Mth.atan2(dz, dx);
			double l = Mth.lerp(0.0025, h, dist);
			double m = v.y;
			if (dist < 1.0) {
				this.playSound(BomdSounds.SOUL_STAR, 1.0F, 1.0F);
				this.discard();
				level.addFreshEntity(new ItemEntity(level, this.getX(), this.getY(), this.getZ(), this.getItem()));
				return;
			}
			int n = this.getY() < this.ty ? 1 : -1;
			this.setDeltaMovement(new Vec3(Math.cos(k) * l, m + (n - m) * 0.015, Math.sin(k) * l));
			level.sendParticles(Fx.mote(NightLich.BLUE, 0.8F), this.getX(), this.getY(), this.getZ(), 1, 0.1, 0.1, 0.1, 0.0);
		}
		this.setPos(x, y, z);
	}

	private static float turn(float from, float to) {
		while (to - from < -180.0F) {
			from -= 360.0F;
		}
		while (to - from >= 180.0F) {
			from += 360.0F;
		}
		return Mth.lerp(0.2F, from, to);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean isAttackable() {
		return false;
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}
}
