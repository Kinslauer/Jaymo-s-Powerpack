package vn.taczdof.rev174.mixin;

import com.tacz.guns.api.modifier.IAttachmentModifier.DiagramsData;
import com.tacz.guns.resource.modifier.AttachmentCacheProperty;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.limb.RefitWearRev177;

@Mixin(
   targets = {
         "com.tacz.guns.resource.modifier.custom.RpmModifier",
         "com.tacz.guns.resource.modifier.custom.DamageModifier",
         "com.tacz.guns.resource.modifier.custom.AmmoSpeedModifier",
         "com.tacz.guns.resource.modifier.custom.ArmorIgnoreModifier",
         "com.tacz.guns.resource.modifier.custom.InaccuracyModifier"
   },
   remap = false
)
public abstract class RefitWearMixin {
   @Inject(
      method = "getPropertyDiagramsData(Lnet/minecraft/world/item/ItemStack;Lcom/tacz/guns/resource/pojo/data/gun/GunData;Lcom/tacz/guns/resource/modifier/AttachmentCacheProperty;)Ljava/util/List;",
      at = @At("RETURN"),
      cancellable = true,
      remap = false,
      require = 0
   )
   private void overhaul177$rows(ItemStack var1, GunData var2, AttachmentCacheProperty var3, CallbackInfoReturnable<List<DiagramsData>> var4) {
      var4.setReturnValue(RefitWearRev177.rows(var1, var3, (List<DiagramsData>)var4.getReturnValue()));
   }
}
