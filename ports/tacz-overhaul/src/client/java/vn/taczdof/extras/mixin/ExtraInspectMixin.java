package vn.taczdof.extras.mixin;

import com.tacz.guns.api.client.animation.statemachine.LuaAnimationStateMachine;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.resource.GunDisplayInstance;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.extras.ExtraOptions;
import vn.taczdof.limb.InspectGuard199;

@Mixin(targets = "com.tacz.guns.client.gameplay.LocalPlayerInspect", remap = false)
public abstract class ExtraInspectMixin {
   @Shadow
   @Final
   private LocalPlayer player;
   @Unique
   private long overhaul$lastInspect;
   @Unique
   private ItemStack overhaul$lastStack;
   @Unique
   private LuaAnimationStateMachine overhaul$lastMachine;

   @Inject(method = "inspect", at = @At("HEAD"), cancellable = true, require = 0)
   private void overhaul$cancel(CallbackInfo var1) {
      if (ExtraOptions.enabled("cancelInspection") && InspectGuard199.cancelByInspect()) {
         var1.cancel();
      }
   }

   @Inject(method = "lambda$inspect$0", at = @At("RETURN"), require = 0)
   private void overhaul$record(GunData var1, IGun var2, ItemStack var3, GunDisplayInstance var4, CallbackInfo var5) {
      if (ExtraOptions.enabled("cancelInspection")) {
         this.overhaul$lastStack = var3;
         this.overhaul$lastMachine = var4.getAnimationStateMachine();
         this.overhaul$lastInspect = System.nanoTime();
      }
   }
}
