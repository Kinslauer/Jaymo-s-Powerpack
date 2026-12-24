package com.jaymoskitchen.client.snow.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.jaymoskitchen.client.snow.SnowAngelClient;

@Mixin(value={LevelExtractor.class})
public abstract class WorldRendererMixin {
    @ModifyExpressionValue(method={"extractVisibleEntities", "extractPlayerState"}, at={@At(value="INVOKE", target="Lnet/minecraft/world/entity/LivingEntity;isSleeping()Z")})
    private boolean snow$showBodyInSnow(boolean sleeping) {
        return sleeping || SnowAngelClient.selfBusy();
    }
}

