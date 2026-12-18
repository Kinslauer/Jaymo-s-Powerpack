package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.client.armory.TaczOneHand;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A pistol in each hand is held with our one-handed hold, both arms out ({@link TaczOneHand}), whatever third-person hold
 * the main pistol's display asks for (the future's pistols ask for TaCZ's two-handed one).
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.animation.third.InnerThirdPersonManager", remap = false)
abstract class TaczTwinHoldMixin {
	@Unique
	private static @Nullable LivingEntity jaymospowers$posing;

	@Inject(method = "playVanillaAnimation", at = @At("HEAD"), require = 0, remap = false)
	private static void jaymospowers$who(LivingEntity entity, ModelPart rightArm, ModelPart leftArm, ModelPart body, ModelPart head,
		@Coerce Object operator, @Coerce Object display, CallbackInfo ci) {
		jaymospowers$posing = entity;
	}

	@ModifyArg(method = "playVanillaAnimation", require = 0, remap = false, at = @At(value = "INVOKE",
		target = "Lcom/tacz/guns/api/client/other/ThirdPersonManager;getAnimation(Ljava/lang/String;)Lcom/tacz/guns/api/client/other/IThirdPersonAnimation;"))
	private static String jaymospowers$braceHold(String name) {
		LivingEntity entity = jaymospowers$posing;
		return entity != null && TaczOneHand.brace(entity.getMainHandItem(), entity.getOffhandItem()) ? TaczOneHand.NAME : name;
	}
}
