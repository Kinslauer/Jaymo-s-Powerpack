package vn.taczdof.mixin;

import com.tacz.guns.api.client.animation.statemachine.LuaAnimationStateMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vn.taczdof.SprintVisual;

@Mixin(targets = "com.tacz.guns.client.event.TickAnimationEvent", remap = false)
public abstract class SprintVisualMixin {
   @Redirect(
      method = "lambda$tickAnimation$0",
      at = @At(value = "INVOKE", target = "Lcom/tacz/guns/api/client/animation/statemachine/LuaAnimationStateMachine;trigger(Ljava/lang/String;)V"),
      require = 0,
      remap = false
   )
   private static void overhaul$movement(LuaAnimationStateMachine<?> var0, String var1) {
      var0.trigger(SprintVisual.input(var1));
   }
}
