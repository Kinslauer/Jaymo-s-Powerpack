package com.jaymoskingdoms.mixin.cubeanimals;

import com.jaymoskingdoms.primal.EagleBody;
import com.jaymoskingdoms.primal.EagleBond;
import com.jaymoskingdoms.primal.EagleGuest;
import com.jaymoskingdoms.primal.EagleNests;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.suprk.ufauna.entity.custom.EagleEntity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cube Animals' eagle lives by the eagles' ways ({@link EagleGuest}): our flight, hunt and nest in place of its own, and it
 * can be raised and owned ({@link EagleBond}). It no longer sets a nest of its own down wherever it first stands; one it
 * already has is turned into ours ({@link EagleNests#adopt}).
 */
@Mixin(value = EagleEntity.class, remap = false)
abstract class GoldenEagleMixin extends Animal implements EagleGuest.Host, OwnableEntity {
	@Shadow
	public boolean hasNest;
	@Shadow
	public double nestX;
	@Shadow
	public double nestY;
	@Shadow
	public double nestZ;
	@Unique
	private EagleGuest jaymoskingdoms$guest;

	private GoldenEagleMixin(EntityType<? extends Animal> type, Level level) {
		super(type, level);
	}

	@Override
	public EagleGuest jaymoskingdoms$eagle() {
		if (this.jaymoskingdoms$guest == null) {
			this.jaymoskingdoms$guest = new EagleGuest(this);
		}
		return this.jaymoskingdoms$guest;
	}

	@Override
	public void jaymoskingdoms$show(EagleBody.Way way) {
		// (it shows its wings whenever it's off the ground)
	}

	@Override
	public boolean jaymoskingdoms$theirs() {
		return false;
	}

	@Override
	public void jaymoskingdoms$raised() {
	}

	@Override
	public @Nullable EntityReference<LivingEntity> getOwnerReference() {
		UUID owner = EagleBond.kept(this);
		return owner == null ? null : EntityReference.of(owner);
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		EagleGuest guest = this.jaymoskingdoms$eagle();
		if (this.hasNest && EagleNests.adopt(level, this, BlockPos.containing(this.nestX, this.nestY, this.nestZ))) {
			this.hasNest = false;
		}
		if (!this.isBaby() && !(this.moveControl instanceof EagleGuest.Wings)) {
			this.moveControl = new EagleGuest.Wings(this, guest);
		}
		if (this.onGround() && this.getMainHandItem().is(Items.SALMON)) {
			// (its own mod has it take one home to its old nest)
			this.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			EagleNests.ate(this);
		}
		guest.tick(level);
	}

	@Override
	public void travel(Vec3 input) {
		if (!this.jaymoskingdoms$eagle().travel()) {
			super.travel(input);
		}
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return this.getPassengers().isEmpty() && !this.isBaby();
	}

	@Override
	protected void positionRider(Entity passenger, Entity.MoveFunction move) {
		Vec3 at = this.jaymoskingdoms$eagle().hold(passenger);
		move.accept(passenger, at.x, at.y, at.z);
	}

	@Override
	public @Nullable LivingEntity getControllingPassenger() {
		return null;
	}

	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		return passenger.position();
	}

	@Inject(method = "hurtServer", at = @At("RETURN"))
	private void jaymoskingdoms$hurt(ServerLevel level, DamageSource source, float damage, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ()) {
			this.jaymoskingdoms$eagle().hurt();
		}
	}

	@Inject(method = "placeNest", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$noNestHere(ServerLevel level, CallbackInfoReturnable<Vec3> cir) {
		cir.setReturnValue(null);
	}

	@Inject(method = "isFood", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$chicken(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
		if (this.isBaby() && stack.is(Items.CHICKEN)) {
			cir.setReturnValue(true);
		}
	}
}
