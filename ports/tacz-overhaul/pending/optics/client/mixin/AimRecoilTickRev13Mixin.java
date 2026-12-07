package vn.taczdof.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.AimRecoilRev13;
import vn.taczdof.ScopeBreathRev38;

@Mixin(targets = "net.minecraft.client.player.LocalPlayer", remap = false)
public abstract class AimRecoilTickRev13Mixin {
   @Inject(method = "tick()V", at = @At(value = "HEAD", remap = false), cancellable = false, require = 0, remap = false)
   private void overhaul13$beforeTick(CallbackInfo var1) {
      ScopeBreathRev38.tick(this);
      AimRecoilRev13.step();
   }
}
