package vn.taczdof.mixin;

import com.tacz.guns.resource.modifier.AttachmentCacheProperty;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vn.taczdof.AbsoluteSpeedRev12;

@Mixin(targets = "com.tacz.guns.resource.modifier.custom.AmmoSpeedModifier", remap = false)
public abstract class AbsoluteSpeedStatRev12Mixin {
   @Redirect(
      method = "getPropertyDiagramsData(Lnet/minecraft/world/item/ItemStack;Lcom/tacz/guns/resource/pojo/data/gun/GunData;Lcom/tacz/guns/resource/modifier/AttachmentCacheProperty;)Ljava/util/List;",
      at = @At(value = "INVOKE", target = "Ljava/lang/Double;floatValue()F", remap = false),
      require = 1,
      remap = false
   )
   private float overhaul12$statFactor(Double var1, ItemStack var2, GunData var3, AttachmentCacheProperty var4) {
      return AbsoluteSpeedRev12.factorF(var1, var3.getBulletData());
   }
}
