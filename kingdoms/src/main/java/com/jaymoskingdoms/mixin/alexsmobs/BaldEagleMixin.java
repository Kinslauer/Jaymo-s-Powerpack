package com.jaymoskingdoms.mixin.alexsmobs;

import com.jaymoskingdoms.primal.EagleBody;
import com.jaymoskingdoms.primal.EagleGuest;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Alex's Mobs' bald eagle, while it's wild, lives by the eagles' ways ({@link EagleGuest}). One that's been raised keeps to
 * Alex's: his falconry, his orders. Skipped without Alex's Mobs.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityBaldEagle", remap = false)
abstract class BaldEagleMixin extends TamableAnimal implements EagleGuest.Host {
	/** Alex's order to follow. */
	@Unique
	private static final int FOLLOW = 1;
	@Unique
	private EagleGuest jaymoskingdoms$guest;

	private BaldEagleMixin(EntityType<? extends TamableAnimal> type, Level level) {
		super(type, level);
	}

	@Shadow
	public abstract void setFlying(boolean flying);

	@Shadow
	public abstract boolean isFlying();

	/** Gives it Alex's paths and moves for the ground or the air. */
	@Shadow
	private void switchNavigator(boolean onLand) {
	}

	@Shadow
	public abstract void setTackling(boolean tackling);

	@Shadow
	public abstract void setCommand(int command);

	@Override
	public EagleGuest jaymoskingdoms$eagle() {
		if (this.jaymoskingdoms$guest == null) {
			this.jaymoskingdoms$guest = new EagleGuest(this);
		}
		return this.jaymoskingdoms$guest;
	}

	@Override
	public void jaymoskingdoms$show(EagleBody.Way way) {
		this.setFlying(way.aloft() && this.isNoGravity());
		this.setTackling(way == EagleBody.Way.STOOPING || this.isVehicle());
	}

	@Override
	public boolean jaymoskingdoms$theirs() {
		return this.isTame();
	}

	@Override
	public void jaymoskingdoms$raised() {
		this.setCommand(FOLLOW);
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.isTame()) {
			if (this.moveControl instanceof EagleGuest.Wings) {
				this.switchNavigator(!this.isFlying());
			}
		} else if (!this.isBaby()) {
			if (!(this.moveControl instanceof EagleGuest.Wings)) {
				this.moveControl = new EagleGuest.Wings(this, this.jaymoskingdoms$eagle());
			}
			if (!(this.navigation instanceof FlyingPathNavigation)) {
				this.navigation.stop();
				this.navigation = new FlyingPathNavigation(this, level);
			}
		}
		this.jaymoskingdoms$eagle().tick(level);
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return this.getPassengers().isEmpty() && !this.isBaby();
	}

	@Override
	public @Nullable LivingEntity getControllingPassenger() {
		return null;
	}

	@Inject(method = "travel", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$fly(Vec3 input, CallbackInfo ci) {
		if (this.jaymoskingdoms$eagle().travel()) {
			ci.cancel();
		}
	}

	@Inject(method = "positionRider", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$hold(Entity passenger, Entity.MoveFunction move, CallbackInfo ci) {
		if (!this.isTame()) {
			Vec3 at = this.jaymoskingdoms$eagle().hold(passenger);
			move.accept(passenger, at.x, at.y, at.z);
			ci.cancel();
		}
	}

	@Inject(method = "hurtServer", at = @At("RETURN"))
	private void jaymoskingdoms$hurt(ServerLevel level, DamageSource source, float damage, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ()) {
			this.jaymoskingdoms$eagle().hurt();
		}
	}
}
