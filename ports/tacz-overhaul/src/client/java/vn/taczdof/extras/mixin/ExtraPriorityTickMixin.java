package vn.taczdof.extras.mixin;

import com.tacz.guns.client.gameplay.LocalPlayerDataHolder;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.extras.ActionQueue;

@Mixin(targets = "com.tacz.guns.client.gameplay.LocalPlayerDataHolder", remap = false)
public abstract class ExtraPriorityTickMixin {
   @Shadow
   @Final
   private LocalPlayer player;

   @Inject(method = "tickStateLock", at = @At("RETURN"), require = 0)
   private void overhaul$tick(CallbackInfo var1) {
      ActionQueue.tick(this.player, (LocalPlayerDataHolder)(Object)this);
   }

   @Inject(method = "reset", at = @At("HEAD"), require = 0)
   private void overhaul$clear(CallbackInfo var1) {
      ActionQueue.clear((LocalPlayerDataHolder)(Object)this);
   }
}
