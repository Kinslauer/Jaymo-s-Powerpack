package com.jaymospowers.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Andy (2026-11-30): "the POV increase on speed buffs need to be halved across the board. for example using overclock becomes
 * unusable because of the camera". What anything fast (Overclock, Velocity, Speed, Wind's and the Rig's flight...) widens the
 * view by, past what plain walking, sprinting or creative flight would, is halved, and so is the most it can reach: vanilla
 * stops at half as wide again, which big speeds go far past, so halving the widening alone would leave them at the stop.
 * Plain sprinting and anything that narrows the view are left as they are. Works on the target the camera eases to, after
 * every change to {@code getFieldOfViewModifier}.
 */
@Mixin(Camera.class)
abstract class SpeedFovMixin {
	/** How much of a speed's widening is kept, and the widest it may make the view (vanilla's stop is 1.5). */
	private static final float KEPT = 0.5F, WIDEST = 1.25F;
	/** Vanilla's widening: creative flight's, and a plain sprint's (half of its 30% speed). */
	private static final float FLYING = 1.1F, SPRINTING = 1.15F;

	@Shadow
	@Final
	private Minecraft minecraft;

	@ModifyExpressionValue(method = "tickFov", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/player/AbstractClientPlayer;getFieldOfViewModifier(ZF)F"))
	private float jaymospowers$halveSpeedFov(float modifier) {
		if (!(this.minecraft.getCameraEntity() instanceof AbstractClientPlayer player)) {
			return modifier;
		}
		float plain = (player.getAbilities().flying ? FLYING : 1.0F) * (player.isSprinting() ? SPRINTING : 1.0F);
		if (player.isUsingItem() && player.getUseItem().is(Items.BOW)) {
			// (vanilla's own squeeze as a bow is drawn)
			plain *= 1.0F - Mth.square(Math.min(player.getTicksUsingItem() / 20.0F, 1.0F)) * 0.15F;
		}
		plain = Mth.lerp(this.minecraft.options.fovEffectScale().get().floatValue(), 1.0F, plain);
		if (modifier <= plain) {
			return modifier;
		}
		return Math.min(plain + (modifier - plain) * KEPT, Math.max(WIDEST, plain));
	}
}
