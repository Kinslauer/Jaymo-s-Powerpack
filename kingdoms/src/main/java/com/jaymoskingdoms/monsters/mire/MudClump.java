package com.jaymoskingdoms.monsters.mire;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * A clump of swamp mud a mire hag ({@link MireHag}) gouged out of the bank and threw. It is the mud itself (drawn as a lump of
 * mud), not anything she carried, so it splatters where it lands and leaves nothing. Whoever it hits is hurt a little,
 * slowed, and has mud in the eyes for a moment.
 */
public class MudClump extends ThrowableItemProjectile {
	// ---- tuning ----
	/** Its harm (half hearts), and how long it slows and blinds (ticks). */
	static final float DAMAGE = 3.0F;
	static final int SLOW_TICKS = 60, SLOW_LEVEL = 1, BLIND_TICKS = 25;

	public MudClump(EntityType<? extends MudClump> type, Level level) {
		super(type, level);
	}

	MudClump(Level level, LivingEntity thrower) {
		super(MireMonsters.MUD_CLUMP, thrower, level, new ItemStack(Items.MUD));
	}

	@Override
	protected Item getDefaultItem() {
		return Items.MUD;
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		super.onHitEntity(hit);
		Entity target = hit.getEntity();
		if (this.level() instanceof ServerLevel level && !(target instanceof MireHag)) {
			Entity owner = this.getOwner();
			boolean hurt = target.hurtServer(level, owner instanceof LivingEntity living ? this.damageSources().mobProjectile(this, living)
				: this.damageSources().thrown(this, owner), DAMAGE);
			if (hurt && target instanceof LivingEntity struck) {
				struck.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SLOW_TICKS, SLOW_LEVEL), owner);
				struck.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, BLIND_TICKS, 0), owner);
			}
		}
	}

	@Override
	protected void onHit(HitResult hit) {
		super.onHit(hit);
		if (this.level() instanceof ServerLevel level) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MUD.defaultBlockState()), this.getX(), this.getY(), this.getZ(),
				14, 0.15, 0.15, 0.15, 0.08);
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.MUD_BREAK, SoundSource.HOSTILE, 1.0F, 0.8F);
			this.discard();
		}
	}
}
