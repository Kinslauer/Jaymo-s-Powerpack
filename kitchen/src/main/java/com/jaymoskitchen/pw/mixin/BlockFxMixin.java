package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.combat.ClashFx;
import com.jaymoskitchen.pw.combat.ShieldShatter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * What a blow on a raised guard throws off ({@link ClashFx#blocked}: sparks off steel, chips off a wooden shield), for
 * anyone who blocks, and the burst of a wooden shield that breaks ({@link ShieldShatter#broke}). The guard is noted
 * before vanilla wears it, since a shield on its last point is gone by the time the block is done.
 */
@Mixin(LivingEntity.class)
abstract class BlockFxMixin {
	@Unique
	private ItemStack jaymoskitchen$guardHeld = ItemStack.EMPTY;

	@Inject(method = "applyItemBlocking", at = @At("HEAD"))
	private void jaymoskitchen$noteGuard(ServerLevel level, DamageSource source, float damage, CallbackInfoReturnable<java.util.Optional<Float>> cir) {
		ItemStack guard = ((LivingEntity) (Object) this).getItemBlockingWith();
		this.jaymoskitchen$guardHeld = guard == null || guard.isEmpty() ? ItemStack.EMPTY : guard.copy();
	}

	@Inject(method = "applyItemBlocking", at = @At("RETURN"))
	private void jaymoskitchen$blockFx(ServerLevel level, DamageSource source, float damage, CallbackInfoReturnable<java.util.Optional<Float>> cir) {
		ItemStack guard = this.jaymoskitchen$guardHeld;
		this.jaymoskitchen$guardHeld = ItemStack.EMPTY;
		float stopped = cir.getReturnValue().orElse(0.0F);
		if (!guard.isEmpty() && stopped > 0.0F) {
			ClashFx.blocked((LivingEntity) (Object) this, level, source, guard, stopped);
		}
	}

	@Inject(method = "onEquippedItemBroken", at = @At("HEAD"))
	private void jaymoskitchen$shieldBroke(ItemStack broken, EquipmentSlot slot, CallbackInfo ci) {
		ShieldShatter.broke((LivingEntity) (Object) this, broken, slot);
	}
}
