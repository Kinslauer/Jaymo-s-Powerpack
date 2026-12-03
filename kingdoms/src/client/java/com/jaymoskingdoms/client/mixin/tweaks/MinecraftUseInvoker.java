package com.jaymoskingdoms.client.mixin.tweaks;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Vanilla's right click, for the hail wheel's plain right click spoke picked by left click ({@code HailsClient#pick}). */
@Mixin(Minecraft.class)
public interface MinecraftUseInvoker {
	@Invoker("startUseItem")
	void jaymoskingdoms$startUseItem();
}
