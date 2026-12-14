package com.jaymoskingdoms.bomd;

import com.jaymoskingdoms.Fx;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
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
 * The Night Lich's frost missile (Bosses of Mass Destruction's {@code MagicMissileProjectile}, its "blue fireball";
 * LGPL-3.0, miyo6032): a mote of blue cold that hurts as hard as the lich hits and slows. It passes its phantoms by.
 */
public final class LichMissile extends ThrowableItemProjectile {
	static final int TRAIL = 0x7FB8FF;

	private int slowTicks = NightLich.SLOW_TICKS, slowLevel = NightLich.SLOW_LEVEL;

	public LichMissile(EntityType<? extends LichMissile> type, Level level) {
		super(type, level);
	}

	public LichMissile(ServerLevel level, LivingEntity owner, int slowTicks, int slowLevel) {
		super(Lich.MISSILE, owner, level, new ItemStack(Items.SNOWBALL));
		this.slowTicks = slowTicks;
		this.slowLevel = slowLevel;
	}

	@Override
	protected Item getDefaultItem() {
		return Items.SNOWBALL;
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level() instanceof ServerLevel level && !this.isRemoved()) {
			level.sendParticles(Fx.mote(TRAIL, 0.9F), this.getX(), this.getY(), this.getZ(), 1, 0.02, 0.02, 0.02, 0.0);
		}
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return entity.getType() != EntityTypes.PHANTOM && super.canHitEntity(entity);
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		if (this.level() instanceof ServerLevel level && this.getOwner() instanceof LivingEntity owner) {
			Entity e = hit.getEntity();
			e.hurtServer(level, this.damageSources().thrown(this, owner), (float) owner.getAttributeValue(Attributes.ATTACK_DAMAGE));
			if (e instanceof LivingEntity living) {
				living.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, this.slowTicks, this.slowLevel), owner);
			}
		}
		this.discard();
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		super.onHitBlock(hit);
		this.playSound(BomdSounds.BLUE_FIREBALL_LAND, 1.0F, 1.0F);
		if (this.level() instanceof ServerLevel level) {
			level.sendParticles(Fx.mote(TRAIL, 1.0F), this.getX(), this.getY(), this.getZ(), 6, 0.15, 0.15, 0.15, 0.02);
		}
		this.discard();
	}
}
