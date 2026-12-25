package com.jaymoskitchen.client.snow.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value={GameRenderer.class})
public abstract class GameRendererMixin {
}

