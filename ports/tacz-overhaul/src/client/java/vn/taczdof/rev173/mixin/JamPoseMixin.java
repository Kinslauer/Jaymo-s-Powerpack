package vn.taczdof.rev173.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.model.BedrockGunModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.limb.JamsClient;

/**
 * The jam clear on the first-person gun ({@link vn.taczdof.limb.JamPose}): added once TaCZ has posed the model for this frame
 * (its animation, sway and positioning), before it's drawn; TaCZ clears the parts' added turns and offsets after the draw.
 */
@Mixin(targets = "com.tacz.guns.client.event.FirstPersonRenderGunEvent", remap = false)
public abstract class JamPoseMixin {
   @Inject(method = "applyFirstPersonGunTransform", at = @At("TAIL"), remap = false, require = 0)
   private static void overhaul173$jamClear(LocalPlayer player, ItemStack gun, PoseStack pose, BedrockGunModel model, float partial,
      CallbackInfo ci) {
      JamsClient.firstPerson(player, gun, model, partial);
   }
}
