package com.jaymospowers.mixin;

import com.jaymospowers.fight.Guard;
import com.jaymospowers.fight.Shields;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A shield held up by the guard key ({@link Guard}) isn't an item in use, but everything that asks the game whether someone
 * blocks, with what, in which hand and since when (perks, bosses, shield breakers) is told of it all the same, and beating it
 * down lowers it. A player's right click never puts a block up ({@link Shields#keyOnly}).
 */
@Mixin(LivingEntity.class)
abstract class ShieldRaisedMixin {
	@Shadow
	public abstract boolean isUsingItem();

	@Shadow
	public abstract ItemStack getItemInHand(InteractionHand hand);

	private @Nullable InteractionHand jaymospowers$shieldUp() {
		return this.isUsingItem() ? null : Guard.shieldUp((LivingEntity) (Object) this);
	}

	@ModifyReturnValue(method = "getItemBlockingWith", at = @At("RETURN"))
	private @Nullable ItemStack jaymospowers$blocksWithShield(@Nullable ItemStack original) {
		InteractionHand hand = original == null ? this.jaymospowers$shieldUp() : null;
		return hand == null ? original : this.getItemInHand(hand);
	}

	@ModifyReturnValue(method = "getUseItem", at = @At("RETURN"))
	private ItemStack jaymospowers$usesShield(ItemStack original) {
		InteractionHand hand = original.isEmpty() ? this.jaymospowers$shieldUp() : null;
		return hand == null ? original : this.getItemInHand(hand);
	}

	@ModifyReturnValue(method = "getUsedItemHand", at = @At("RETURN"))
	private InteractionHand jaymospowers$shieldHand(InteractionHand original) {
		InteractionHand hand = this.jaymospowers$shieldUp();
		return hand == null ? original : hand;
	}

	@ModifyReturnValue(method = "getTicksUsingItem()I", at = @At("RETURN"))
	private int jaymospowers$shieldTicks(int original) {
		return this.jaymospowers$shieldUp() == null ? original : Guard.upFor((LivingEntity) (Object) this);
	}

	@Inject(method = "stopUsingItem", at = @At("HEAD"))
	private void jaymospowers$beatenDown(CallbackInfo ci) {
		if (!this.isUsingItem()) {
			Guard.beatenDown((LivingEntity) (Object) this);
		}
	}

	@Inject(method = "startUsingItem", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$blockIsTheGuardKeys(InteractionHand hand, CallbackInfo ci) {
		if (Shields.keyOnly((LivingEntity) (Object) this, hand)) {
			ci.cancel();
		}
	}
}
