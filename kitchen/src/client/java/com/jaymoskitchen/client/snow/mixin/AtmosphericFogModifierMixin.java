package com.jaymoskitchen.client.snow.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.jaymoskitchen.client.snow.StormClient;

@Mixin(value={AtmosphericFogEnvironment.class})
public class AtmosphericFogModifierMixin {
    private static final float STORM_FOG_END = 24.0f;

    @Inject(method={"setupFog"}, at={@At(value="TAIL")})
    private void snow$stormFog(FogData data, Camera camera, ClientLevel world, float viewDistance, DeltaTracker tick, CallbackInfo ci) {
        float storm = StormClient.fog();
        if (storm <= 0.0f) {
            return;
        }
        data.environmentalStart = Mth.lerp((float)storm, (float)data.environmentalStart, (float)Math.min(data.environmentalStart, 0.0f));
        data.environmentalEnd = Mth.lerp((float)storm, (float)data.environmentalEnd, (float)Math.min(data.environmentalEnd, 24.0f));
        data.skyEnd = Mth.lerp((float)storm, (float)data.skyEnd, (float)Math.min(data.skyEnd, 24.0f));
        data.cloudEnd = Mth.lerp((float)storm, (float)data.cloudEnd, (float)Math.min(data.cloudEnd, 24.0f));
    }
}

