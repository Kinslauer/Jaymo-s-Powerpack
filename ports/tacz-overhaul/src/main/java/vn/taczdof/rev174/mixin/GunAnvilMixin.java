package vn.taczdof.rev174.mixin;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.limb.GunRepairRev174;

/**
 * Mending a worn gun with iron ingots at the anvil, for no experience (Forge's AnvilUpdateEvent, done here in
 * {@code createResult}): one ingot takes off a share of the wear set by the gun ({@link GunRepairRev174}).
 */
@Mixin(value = AnvilMenu.class, priority = 1150)
public abstract class GunAnvilMixin {
   @Shadow
   @Final
   private DataSlot cost;
   @Shadow
   private int repairItemCountCost;
   @Shadow
   private @Nullable String itemName;

   private ItemCombinerMenu overhaul174$menu() {
      return (ItemCombinerMenu)(Object)this;
   }

   private ItemStack overhaul174$slot(int var1) {
      return this.overhaul174$menu().getSlot(var1).getItem();
   }

   private boolean overhaul174$free(ItemStack var1) {
      return GunRepairRev174.pureResult(this.overhaul174$slot(0), this.overhaul174$slot(1), var1);
   }

   @Inject(method = "createResult", at = @At("HEAD"), cancellable = true)
   private void overhaul174$repair(CallbackInfo ci) {
      GunRepairRev174.Repair repair = GunRepairRev174.anvil(this.overhaul174$slot(0), this.overhaul174$slot(1), this.itemName);
      if (repair != null) {
         this.overhaul174$menu().getSlot(AnvilMenu.RESULT_SLOT).set(repair.output());
         this.repairItemCountCost = repair.iron();
         this.cost.set(0);
         this.overhaul174$menu().broadcastChanges();
         ci.cancel();
      }
   }

   @Inject(method = "mayPickup", at = @At("HEAD"), cancellable = true)
   private void overhaul174$allow(Player var1, boolean var2, CallbackInfoReturnable<Boolean> var3) {
      if (var2 && this.overhaul174$free(this.overhaul174$slot(2))) {
         var3.setReturnValue(true);
      }
   }

   @Inject(method = "onTake", at = @At("HEAD"))
   private void overhaul174$take(Player var1, ItemStack var2, CallbackInfo var3) {
      if (this.overhaul174$free(var2)) {
         this.cost.set(0);
      }
   }
}
