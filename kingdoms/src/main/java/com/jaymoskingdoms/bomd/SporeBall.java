package com.jaymoskingdoms.bomd;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.Fx;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The Void Blossom's spore (Bosses of Mass Destruction's {@code SporeBallProjectile}; LGPL-3.0, miyo6032): a ball of
 * poison spat at its foe. Whoever it strikes is hurt; where it lands it sticks, bubbling, and marks a ring of rifts seven
 * blocks round, which burst up in poison a moment and a half later (through a raised shield). It passes the Void Blossom
 * by.
 */
public final class SporeBall extends ThrowableItemProjectile implements GeoEntity {
	static final RawAnimation SPIN = RawAnimation.begin().thenLoop("spin");
	static final int POISON_TICKS = 140;

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	/** Ticks since it landed, or -1 while it flies. */
	private int landed = -1;

	public SporeBall(EntityType<? extends SporeBall> type, Level level) {
		super(type, level);
	}

	public SporeBall(ServerLevel level, LivingEntity owner) {
		super(VoidCavern.SPORE_BALL, owner, level, new ItemStack(Items.SLIME_BALL));
	}

	@Override
	protected Item getDefaultItem() {
		return Items.SLIME_BALL;
	}

	@Override
	public void tick() {
		if (this.landed >= 0) {
			// stuck where it landed, swelling, till its rifts burst
			this.setDeltaMovement(Vec3.ZERO);
			if (this.level() instanceof ServerLevel level) {
				this.landed++;
				level.sendParticles(Fx.miasma(VoidBlossom.GREEN, 0.5F + this.landed * 0.03F), this.getX(), this.getY(), this.getZ(), 1, 0.2, 0.2, 0.2, 0.01);
				if (this.landed >= VoidBlossom.SPORE_LAG) {
					level.playSound(null, this.getX(), this.getY(), this.getZ(), BomdSounds.SPORE_IMPACT, SoundSource.HOSTILE, 1.5F, BomdMath.pitch(this.random));
					this.discard();
				}
			}
			return;
		}
		super.tick();
		if (this.level() instanceof ServerLevel level && !this.isRemoved()) {
			Vec3 at = this.position().add(BomdMath.randVec(this.random).scale(0.25));
			level.sendParticles(Fx.spark(VoidBlossom.GREEN, 0.5F), at.x, at.y, at.z, 0, 0.0, 0.1, 0.0, 1.0);
		}
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return entity.getType() != VoidCavern.VOID_BLOSSOM && super.canHitEntity(entity);
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		if (this.landed >= 0) {
			return;
		}
		if (this.level() instanceof ServerLevel level && this.getOwner() instanceof LivingEntity owner && hit.getEntity() != owner) {
			hit.getEntity().hurtServer(level, this.damageSources().thrown(this, owner), (float) owner.getAttributeValue(Attributes.ATTACK_DAMAGE));
		}
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		super.onHitBlock(hit);
		if (this.landed >= 0 || !(this.level() instanceof ServerLevel level)) {
			return;
		}
		this.landed = 0;
		this.setDeltaMovement(Vec3.ZERO);
		this.needsSync = true;
		if (!(this.getOwner() instanceof LivingEntity owner)) {
			this.discard();
			return;
		}
		level.playSound(null, this.getX(), this.getY(), this.getZ(), BomdSounds.SPORE_BALL_LAND, SoundSource.HOSTILE, 1.0F, BomdMath.pitch(this.random) - 0.2F);
		BomdMath.circle(0.8, 16, BomdMath.Y, p -> {
			Vec3 at = this.position().add(p);
			level.sendParticles(Fx.mote(VoidBlossom.GREEN, 0.4F), at.x, at.y, at.z, 0, p.x * 0.1, p.y * 0.1, p.z * 0.1, 1.0);
		});
		Vec3 centre = Vec3.atCenterOf(this.blockPosition());
		for (Vec3 p : VoidBlossom.SPORE_RING) {
			BlockPos at = this.riftAt(level, centre.add(p));
			if (at != null) {
				rift(level, owner, at);
			}
		}
	}

	/** Where a rift opens near {@code at}: a block over the ground under two blocks over it, if that's not far down and is open. */
	private BlockPos riftAt(ServerLevel level, Vec3 at) {
		BlockPos above = BlockPos.containing(at.add(0.0, 2.0, 0.0));
		for (int y = 0; y <= 9; y++) {
			BlockPos ground = above.below(y);
			if (ground.getY() <= level.getMinY()) {
				return null;
			}
			if (level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP)) {
				BlockPos up = ground.above();
				return up.getY() + 8 >= above.getY() && VoidBlossom.open(level, up) ? up : null;
			}
		}
		return null;
	}

	/** A rift marked at {@code pos} that bursts up in poison {@code SPORE_LAG} ticks later (the old mod's RiftBurst). */
	private static void rift(ServerLevel level, LivingEntity owner, BlockPos pos) {
		level.sendParticles(Fx.rune(VoidBlossom.GREEN, 0.6F), pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, 1, 0.0, 0.0, 0.0, 0.0);
		Events events = Events.of(level);
		events.add(VoidBlossom.SPORE_LAG, () -> {
			int[] up = {0};
			double rise = (level.getRandom().nextDouble() + 1.0) * 0.25;
			events.add(0, 7, () -> {
				BlockPos p = pos.above(up[0]);
				Vec3 c = Vec3.atCenterOf(p).add(BomdMath.randVec(level.getRandom()).scale(0.25));
				level.sendParticles(Fx.miasma(VoidBlossom.GREEN, 0.9F), c.x, c.y, c.z, 0, 0.0, rise, 0.0, 1.0);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(p), e -> e != owner && e.isAlive())) {
					e.hurtServer(level, Bomd.piercing(level, owner), (float) owner.getAttributeValue(Attributes.ATTACK_DAMAGE));
					e.addEffect(new MobEffectInstance(MobEffects.POISON, POISON_TICKS), owner);
				}
				up[0] += 2;
			}, () -> false);
		}, () -> !VoidBlossom.open(level, pos) || !owner.isAlive());
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<SporeBall>("spin", 0, test -> test.setAndContinue(SPIN)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
