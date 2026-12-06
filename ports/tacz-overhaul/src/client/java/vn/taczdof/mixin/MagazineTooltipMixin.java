package vn.taczdof.mixin;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.util.AttachmentDataUtils;
import net.minecraft.client.gui.Font;
import com.tacz.guns.client.compat.GuiGraphics;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.ExtrasRev104;
import vn.taczdof.mag.FeedProfiles;
import vn.taczdof.mag.MagData;

@Mixin(targets = "com.tacz.guns.client.tooltip.ClientGunTooltip", remap = false)
/** A gun's tooltip takes turns showing its ammo and the magazine it takes (name and icon). */
public class MagazineTooltipMixin {
   @Shadow
   @Final
   private ItemStack gun;
   @Shadow
   @Final
   private ItemStack ammo;
   @Shadow
   private Component ammoName;

   private MagData overhaul$magInfo() {
      if (!ExtrasRev104.magazine()) {
         return null;
      }

      try {
         IGun var1 = IGun.getIGunOrNull(this.gun);
         if (var1 != null && !var1.useInventoryAmmo(this.gun)) {
            Identifier var2 = var1.getGunId(this.gun);
            CommonGunIndex var3 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var2).orElse(null);
            MagData var4 = FeedProfiles.clipInfo(this.gun, var1, var3);
            if (var4 != null) {
               return var4;
            }

            if (!MagData.supported(var2, var3)) {
               return null;
            }

            GunData var5 = var3.getGunData();
            int var6 = AttachmentDataUtils.getMagExtendLevel(this.gun, var5);
            int var7 = AttachmentDataUtils.getAmmoCountWithAttachment(this.gun, var5);
            return var7 >= 1 && var7 <= 4096 && var6 >= 0 && var6 <= 32 && var7 == MagData.cap(var5, var6)
               ? new MagData(
                  var2, var5.getAmmoId(), var1.getGunDisplayId(this.gun), var7, var6, Math.max(0, Math.min(var7, var1.getCurrentAmmoCount(this.gun)))
               )
               : null;
         } else {
            return null;
         }
      } catch (RuntimeException | LinkageError var8) {
         return null;
      }
   }

   private boolean overhaul$magPhase() {
      return (System.currentTimeMillis() / 1500L & 1L) != 0L;
   }

   @Inject(method = "extractText", at = @At("HEAD"), require = 1, remap = false)
   private void overhaul$cycleName(GuiGraphicsExtractor var5, Font var1, int var2, int var3, CallbackInfo var6) {
      MagData var7 = this.overhaul$magInfo();
      this.ammoName = (Component)(var7 != null && this.overhaul$magPhase() ? Component.literal(var7.name()) : this.ammo.getHoverName());
   }

   @Inject(method = "getWidth(Lnet/minecraft/client/gui/Font;)I", at = @At("RETURN"), cancellable = true, require = 1, remap = false)
   private void overhaul$width(Font var1, CallbackInfoReturnable<Integer> var2) {
      MagData var3 = this.overhaul$magInfo();
      if (var3 != null) {
         var2.setReturnValue(Math.max((Integer)var2.getReturnValue(), var1.width(var3.name()) + 22));
      }
   }

   @Redirect(
      method = "extractImage",
      at = @At(value = "INVOKE", target = "Lcom/tacz/guns/client/compat/GuiGraphics;renderItem(Lnet/minecraft/world/item/ItemStack;II)V"),
      remap = false,
      require = 1
   )
   private void overhaul$cycleIcon(GuiGraphics var1, ItemStack var2, int var3, int var4) {
      MagData var5 = this.overhaul$magInfo();
      ItemStack var6 = var2;
      if (var5 != null && this.overhaul$magPhase()) {
         try {
            var6 = var5.stack();
         } catch (RuntimeException | LinkageError var8) {
         }
      }

      var1.renderItem(var6, var3, var4);
   }
}
