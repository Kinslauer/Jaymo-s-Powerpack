package com.jaymospowers.mixin.tacz;

import com.jaymospowers.armory.TaczFlintlocks;
import com.jaymospowers.armory.TaczRepeaters;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * TaCZ's gun scripts ask whether there's ammo to use the same way: a WeaponMod bullet counts there too, and any nugget or
 * musket round for our handgonne and arquebus, and a nugget for the blunderbuss ({@link TaczBulletAmmoMixin}). A reload's
 * rounds are taken out through the script too ({@code consumeAmmoFromPlayer}): when one goes into an early gun, or a
 * nugget into a blunderbuss, so does a pinch of the shooter's gunpowder; when a
 * fire cannon's goes in, which it was (a blaze rod or blaze powder) is marked on the gun.
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.item.ModernKineticGunScriptAPI", remap = false)
abstract class TaczScriptBulletAmmoMixin {
	@Shadow(remap = false)
	private LivingEntity shooter;
	@Shadow(remap = false)
	private ItemStack itemStack;

	@ModifyExpressionValue(method = "lambda$hasAmmoToConsume$0", require = 0,
		at = @At(value = "INVOKE", target = "Lcn/sh1rocu/tacz/util/itemhandler/IItemHandler;getStackInSlot(I)Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack jaymospowers$bulletAsBall(ItemStack slot) {
		return TaczFlintlocks.asTaczAmmo(slot, this.itemStack, this.shooter);
	}

	/** How many nuggets the shooter carried as a blunderbuss's reload began to take its round (one taken: powder too). */
	@org.spongepowered.asm.mixin.Unique
	private int jaymospowers$nuggetsBefore = -1;

	/** What blaze the shooter carried as a fire cannon's reload began to take its round ({@link TaczFlintlocks#blaze}). */
	@org.spongepowered.asm.mixin.Unique
	private int[] jaymospowers$blazeBefore;

	/** What bolts the shooter carried as a repeater's reload began to take its rounds ({@link TaczRepeaters#before}). */
	@org.spongepowered.asm.mixin.Unique
	private java.util.@org.jspecify.annotations.Nullable List<ItemStack> jaymospowers$boltsBefore;

	@Inject(method = "consumeAmmoFromPlayer", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymospowers$blazeBefore(int needed, CallbackInfoReturnable<Integer> cir) {
		this.jaymospowers$blazeBefore = TaczFlintlocks.fireCannon(this.itemStack) ? TaczFlintlocks.blaze(this.shooter) : null;
		// an empty cyclebow takes a full cartridge's three at once, in its order
		int fromCartridge = TaczRepeaters.fromCartridge(this.itemStack, this.shooter, needed);
		if (fromCartridge > 0) {
			this.jaymospowers$blazeBefore = null;
			cir.setReturnValue(fromCartridge);
			return;
		}
		this.jaymospowers$boltsBefore = TaczRepeaters.before(this.itemStack, this.shooter);
		// (the look through the shooter's slots for the round: TaczBulletAmmoMixin, a blunderbuss's nugget wanting powder)
		this.jaymospowers$nuggetsBefore = TaczFlintlocks.blunderbuss(this.itemStack) ? TaczFlintlocks.nuggets(this.shooter) : -1;
		TaczFlintlocks.loading(this.itemStack, this.shooter);
	}

	@Inject(method = "consumeAmmoFromPlayer", at = @At("RETURN"), require = 0)
	private void jaymospowers$powderToo(int needed, CallbackInfoReturnable<Integer> cir) {
		Integer taken = cir.getReturnValue();
		TaczFlintlocks.loading(null, null);
		if (taken != null && taken > 0 && TaczFlintlocks.early(this.itemStack)) {
			TaczFlintlocks.takePowder(this.shooter);
		}
		// a blunderbuss loaded from a nugget, not its shot: the pinch of powder behind it
		if (taken != null && taken > 0 && this.jaymospowers$nuggetsBefore >= 0
			&& TaczFlintlocks.nuggets(this.shooter) < this.jaymospowers$nuggetsBefore) {
			TaczFlintlocks.takePowder(this.shooter);
		}
		this.jaymospowers$nuggetsBefore = -1;
		// a fire cannon's round: the rod or the powder, marked on the gun for Kingdoms to fire
		if (taken != null && taken > 0 && this.jaymospowers$blazeBefore != null) {
			TaczFlintlocks.noteCharge(this.itemStack, this.shooter, this.jaymospowers$blazeBefore);
		}
		this.jaymospowers$blazeBefore = null;
		// a repeater's: which bolts went in, in order, noted on the gun
		if (taken != null && taken > 0 && this.jaymospowers$boltsBefore != null) {
			TaczRepeaters.after(this.itemStack, this.shooter, this.jaymospowers$boltsBefore);
		}
		this.jaymospowers$boltsBefore = null;
	}
}
