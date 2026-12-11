package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.ViewToggles;
import com.jaymoskitchen.pw.freerun.FastRun;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Super sprint's speed left out of the view's widening unless the wheel's Sprint Widening is on ({@link ViewToggles#runFov}):
 * vanilla widens the view with the movement speed it reads here, so super sprint's own modifier ({@link FastRun#SPEED_ID},
 * multiplying the total) is divided back out of it. Sprinting, Speed potions and the game's FOV Effects slider work as
 * ever. Off with Powers installed (the freerun mixin plugin), which has its own super sprint.
 */
@Mixin(AbstractClientPlayer.class)
abstract class FastRunFovMixin {
	@ModifyExpressionValue(method = "getFieldOfViewModifier", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/player/AbstractClientPlayer;getAttributeValue(Lnet/minecraft/core/Holder;)D"))
	private double jaymoskitchen$noRunWidening(double speed) {
		if (ViewToggles.runFov()) {
			return speed;
		}
		AttributeInstance attribute = ((AbstractClientPlayer) (Object) this).getAttribute(Attributes.MOVEMENT_SPEED);
		AttributeModifier run = attribute == null ? null : attribute.getModifier(FastRun.SPEED_ID);
		return run == null || run.amount() <= -1.0 ? speed : speed / (1.0 + run.amount());
	}
}
