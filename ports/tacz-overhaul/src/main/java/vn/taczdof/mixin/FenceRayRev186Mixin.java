package vn.taczdof.mixin;

import java.util.function.Predicate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vn.persistentballistics.FenceDamageRev186;

@Mixin(targets = "com.tacz.guns.util.block.BlockRayTrace", remap = false)
public abstract class FenceRayRev186Mixin {
   @Redirect(
      method = "*",
      at = @At(value = "INVOKE", target = "Ljava/util/function/Predicate;test(Ljava/lang/Object;)Z", remap = false),
      remap = false,
      require = 0
   )
   private static boolean overhaul186$ignore(Predicate var0, Object var1) {
      return FenceDamageRev186.ignored(var0, var1);
   }
}
