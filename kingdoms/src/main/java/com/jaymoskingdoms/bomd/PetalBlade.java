package com.jaymoskingdoms.bomd;

import com.jaymoskingdoms.Fx;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;

/**
 * The Void Blossom's petal blade (Bosses of Mass Destruction's {@code PetalBladeProjectile}; LGPL-3.0, miyo6032): a petal
 * flung straight, untouched by its fall, that cuts as hard as the blossom strikes and is gone on whatever it meets. It
 * passes the Void Blossom by.
 */
public final class PetalBlade extends ThrowableItemProjectile {
	/** How long one flies before it's gone (ticks). */
	static final int LIFE = 100;

	public PetalBlade(EntityType<? extends PetalBlade> type, Level level) {
		super(type, level);
	}

	public PetalBlade(ServerLevel level, LivingEntity owner) {
		super(VoidCavern.PETAL_BLADE, owner, level, new ItemStack(Items.PINK_PETALS));
	}

	@Override
	protected Item getDefaultItem() {
		return Items.PINK_PETALS;
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level() instanceof ServerLevel level && !this.isRemoved()) {
			if (this.tickCount > LIFE) {
				this.discard();
			} else if (this.tickCount % 2 == 0) {
				level.sendParticles(Fx.mote(VoidBlossom.PINK, 0.5F), this.getX(), this.getY(), this.getZ(), 1, 0.05, 0.05, 0.05, 0.0);
			}
		}
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return entity.getType() != VoidCavern.VOID_BLOSSOM && super.canHitEntity(entity);
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		if (this.level() instanceof ServerLevel level && this.getOwner() instanceof LivingEntity owner) {
			hit.getEntity().hurtServer(level, this.damageSources().thrown(this, owner), (float) owner.getAttributeValue(Attributes.ATTACK_DAMAGE));
		}
		this.discard();
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		super.onHitBlock(hit);
		this.discard();
	}
}
