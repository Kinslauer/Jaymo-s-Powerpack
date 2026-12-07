package vn.taczdof.extras.mixin;

import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import com.tacz.guns.sound.SoundManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vn.taczdof.extras.ExtraOptions;

@Mixin(targets = "com.tacz.guns.entity.shooter.LivingEntityReload", remap = false)
public abstract class ExtraBroadcastReloadMixin {
   @Redirect(
      method = "lambda$reload$0",
      at = @At(
         value = "INVOKE",
         target = "Lcom/tacz/guns/api/item/gun/AbstractGunItem;startReload(Lcom/tacz/guns/entity/shooter/ShooterDataHolder;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;)Z"
      ),
      require = 0
   )
   private boolean overhaul$broadcast(AbstractGunItem var1, ShooterDataHolder var2, ItemStack var3, LivingEntity var4) {
      boolean var5 = var1.getCurrentAmmoCount(var3) <= 0 && !var1.hasBulletInBarrel(var3);
      boolean var6 = var1.startReload(var2, var3, var4);
      if (var6 && ExtraOptions.enabled("broadcastFirstPersonGunSounds")) {
         try {
            SoundManager.sendSoundToNearby(var4, 24, var1.getGunId(var3), var1.getGunDisplayId(var3), var5 ? "reload_empty" : "reload_tactical", 1.0F, 1.0F);
         } catch (RuntimeException var8) {
            System.err.println("[TaCZ Overhaul] broadcast failed: " + var8);
         }
      }

      return var6;
   }
}
