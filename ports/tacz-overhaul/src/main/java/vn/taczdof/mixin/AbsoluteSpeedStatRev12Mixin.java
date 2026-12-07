package vn.taczdof.mixin;

import com.tacz.guns.resource.modifier.AttachmentCacheProperty;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vn.taczdof.AbsoluteSpeedRev12;

// TaCZ: Refabricated keeps this stat cache as a Float (the Forge original had a Double).
@Mixin(targets = "com.tacz.guns.resource.modifier.custom.AmmoSpeedModifier", remap = false)
public abstract class AbsoluteSpeedStatRev12Mixin {
   @Redirect(
      method = "getPropertyDiagramsData(Lnet/minecraft/world/item/ItemStack;Lcom/tacz/guns/resource/pojo/data/gun/GunData;Lcom/tacz/guns/resource/modifier/AttachmentCacheProperty;)Ljava/util/List;",
      at = @At(value = "INVOKE", target = "Ljava/lang/Float;floatValue()F", remap = false),
      require = 1,
      remap = false
   )
   private float overhaul12$statFactor(Float var1, ItemStack var2, GunData var3, AttachmentCacheProperty var4) {
      return AbsoluteSpeedRev12.factorF(var1.doubleValue(), var3.getBulletData());
   }
}
