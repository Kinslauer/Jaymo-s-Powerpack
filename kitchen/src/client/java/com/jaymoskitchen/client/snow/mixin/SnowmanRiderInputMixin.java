package com.jaymoskitchen.client.snow.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.jaymoskitchen.snow.entity.SnowmanEntity;

@Mixin(value={Minecraft.class})
public class SnowmanRiderInputMixin {
    @Shadow
    @Nullable
    public LocalPlayer player;

    @Inject(method={"startUseItem"}, at={@At(value="HEAD")}, cancellable=true)
    private void snow$noUseOnSnowman(CallbackInfo ci) {
        if (this.player != null && this.player.getVehicle() instanceof SnowmanEntity) {
            ci.cancel();
        }
    }

    @Inject(method={"continueAttack"}, at={@At(value="HEAD")}, cancellable=true)
    private void snow$noMiningOnSnowman(boolean breaking, CallbackInfo ci) {
        if (this.player != null && this.player.getVehicle() instanceof SnowmanEntity) {
            ci.cancel();
        }
    }
}

