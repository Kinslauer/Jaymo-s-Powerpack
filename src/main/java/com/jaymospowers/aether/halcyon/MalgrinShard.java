package com.jaymospowers.aether.halcyon;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.jaymospowers.core.fx.MagicFx;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** (Evenfall patch 4) A shard of crystal Malgrin spits from its great eye (Duskreach's crystal shard), drawn as an amethyst shard. */
public class MalgrinShard extends ThrowableItemProjectile {
	static final MagicFx.Wisp GLITTER = new MagicFx.Wisp(0xC8F0FF, 0.5F, MagicFx.KIND_MOTE), SPARK = new MagicFx.Wisp(0xFFE0F0, 0.6F, MagicFx.KIND_SPARK);

	public MalgrinShard(EntityType<? extends MalgrinShard> type, Level level) {
		super(type, level);
	}

	public MalgrinShard(Level level, LivingEntity owner, Vec3 from) {
		super(HalcyonRegistry.SHARD, owner, level, new ItemStack(Items.AMETHYST_SHARD));
		this.setPos(from.x, from.y, from.z);
	}

	protected Item getDefaultItem() {
		return Items.AMETHYST_SHARD;
	}

	protected double getDefaultGravity() {
		return 0.01;
	}

	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			this.level().addParticle(GLITTER, this.getX(), this.getY(), this.getZ(), 0.0, 0.0, 0.0);
		} else if (this.tickCount > 100) {
			this.discard();
		}
	}

	protected void onHitEntity(EntityHitResult hit) {
		super.onHitEntity(hit);
		if (!(hit.getEntity() instanceof Malgrin) && !(hit.getEntity() instanceof Gloamling) && !(hit.getEntity() instanceof Halcyon)) {
			if (this.level() instanceof ServerLevel server) {
				hit.getEntity().hurtServer(server, this.damageSources().thrown(this, this.getOwner()), 4.0F);
			}
		}
	}

	protected void onHit(HitResult hit) {
		if (!(hit instanceof EntityHitResult ehr && (ehr.getEntity() instanceof Malgrin || ehr.getEntity() instanceof Halcyon))) {
			super.onHit(hit);
			if (this.level() instanceof ServerLevel server) {
				server.sendParticles(SPARK, this.getX(), this.getY(), this.getZ(), 6, 0.1, 0.1, 0.1, 0.1);
				this.discard();
			}
		}
	}
}
