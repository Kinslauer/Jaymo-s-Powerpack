package com.jaymoskitchen.client.snow.mixin;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.jaymoskitchen.client.snow.frost.FrostClient;

@Mixin(value={LocalPlayer.class})
public class ClientPlayerEntityMixin {
    @Inject(method={"moveTowardsClosestSpace"}, at={@At(value="HEAD")}, cancellable=true)
    private void snow$stayFrozen(double x, double z, CallbackInfo ci) {
        if (FrostClient.get(((LocalPlayer)(Object)this).getId()).trapped()) {
            ci.cancel();
        }
    }
}

