package com.jaymoskingdoms.bomd;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.Fx;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

/**
 * The Night Lich's comet (Bosses of Mass Destruction's {@code CometProjectile}; LGPL-3.0, miyo6032): a spinning ball of
 * blue fire that bursts where it strikes, or where it's struck. The burst breaks blocks only with mob griefing on.
 */
public final class Comet extends ThrowableItemProjectile implements GeoEntity {
	static final RawAnimation SPIN = RawAnimation.begin().thenLoop("spin");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private float blast = NightLich.COMET_BLAST;
	private boolean burst;

	public Comet(EntityType<? extends Comet> type, Level level) {
		super(type, level);
	}

	public Comet(ServerLevel level, LivingEntity owner, float blast) {
		super(Lich.COMET, owner, level, new ItemStack(Items.FIRE_CHARGE));
		this.blast = blast;
	}

	@Override
	protected Item getDefaultItem() {
		return Items.FIRE_CHARGE;
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level() instanceof ServerLevel level && !this.isRemoved()) {
			level.sendParticles(Fx.mote(NightLich.BLUE, 1.2F), this.getX(), this.getY(), this.getZ(), 2, 0.1, 0.1, 0.1, 0.0);
		}
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return entity.getType() != EntityTypes.PHANTOM && super.canHitEntity(entity);
	}

	@Override
	protected void onHit(HitResult hit) {
		super.onHit(hit);
		this.burst();
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		this.burst();
		return true;
	}

	@Override
	public boolean isPickable() {
		return true;
	}

	private void burst() {
		if (this.burst || !(this.level() instanceof ServerLevel level)) {
			return;
		}
		this.burst = true;
		if (this.getOwner() instanceof LivingEntity owner) {
			level.explode(owner, this.getX(), this.getY(), this.getZ(), this.blast, Level.ExplosionInteraction.MOB);
			Fx.blast(level, this.position(), this.blast, NightLich.BLUE);
		}
		this.discard();
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<Comet>("spin", 0, test -> test.setAndContinue(SPIN)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
