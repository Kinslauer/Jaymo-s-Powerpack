package vn.taczdof.rev173.mixin;

import com.tacz.guns.api.client.animation.ObjectAnimationSoundChannel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vn.taczdof.limb.InspectGuard199;

@Mixin(targets = "com.tacz.guns.api.client.animation.ObjectAnimationRunner", remap = false, priority = 2200)
public abstract class InspectRunnerAudio199 {
   @Redirect(
      method = {"update(Z)V", "updateSoundOnly()V"},
      at = @At(
         value = "INVOKE",
         target = "Lcom/tacz/guns/api/client/animation/ObjectAnimationSoundChannel;playSound(DDLnet/minecraft/world/entity/Entity;IFF)V",
         remap = false
      ),
      remap = false,
      require = 0
   )
   private void overhaul199$audio(ObjectAnimationSoundChannel var1, double var2, double var4, Entity var6, int var7, float var8, float var9) {
      InspectGuard199.play(this, var1, var2, var4, var6, var7, var8, var9);
   }
}
