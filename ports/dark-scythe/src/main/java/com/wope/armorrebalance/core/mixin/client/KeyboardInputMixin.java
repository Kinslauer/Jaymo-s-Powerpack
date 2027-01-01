package com.wope.armorrebalance.core.mixin.client;

import com.wope.armorrebalance.core.client.Moves;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
abstract class KeyboardInputMixin extends ClientInput {
   @Inject(method = "tick", at = @At("TAIL"))
   private void darkscythe$walks(CallbackInfo ci) {
      LocalPlayer p = Minecraft.getInstance().player;
      if (p != null && p.input == (Object)this) {
         Moves.Walk w = new Moves.Walk();
         Input k = this.keyPresses;
         w.aside = this.moveVector.x;
         w.ahead = this.moveVector.y;
         w.jumps = k.jump();
         w.sneaks = k.shift();
         Moves.walk(p, w);
         if (w.aside != this.moveVector.x || w.ahead != this.moveVector.y) {
            this.moveVector = new Vec2(w.aside, w.ahead);
         }

         if (w.sneaks != k.shift()) {
            this.keyPresses = new Input(k.forward(), k.backward(), k.left(), k.right(), k.jump(), w.sneaks, k.sprint());
         }
      }
   }
}
