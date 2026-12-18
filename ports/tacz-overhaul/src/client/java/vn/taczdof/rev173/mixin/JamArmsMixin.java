package vn.taczdof.rev173.mixin;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.limb.JamsClient;

/** The jam clear in third person: the off arm racks the gun, on top of whatever hold TaCZ (or the pack) posed. */
@Mixin(targets = "com.tacz.guns.client.animation.third.InnerThirdPersonManager", remap = false)
public abstract class JamArmsMixin {
   @Inject(method = "playVanillaAnimation", at = @At("TAIL"), remap = false, require = 0)
   private static void overhaul173$jamClear(LivingEntity entity, ModelPart rightArm, ModelPart leftArm, ModelPart body, ModelPart head,
      @Coerce Object operator, @Coerce Object display, CallbackInfo ci) {
      JamsClient.thirdPerson(entity, rightArm, leftArm);
   }
}
