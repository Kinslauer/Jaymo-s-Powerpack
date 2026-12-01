package com.jaymoskingdoms.client.mixin;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Andy (2026-12-01): "they dont even hold their umbrellas up in the rain". A villager's open umbrella is held up over them:
 * the hand out in front, so the shaft, which a hand at the side points forward, stands upright.
 */
@Mixin(HumanoidModel.class)
abstract class UmbrellaArmMixin {
	@Unique
	private static final TagKey<Item> jaymoskingdoms$UMBRELLAS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("jaymospowers", "umbrellas"));
	/** The arm's raise and how far in it's brought (radians). */
	@Unique
	private static final float jaymoskingdoms$RAISE = -1.5F, jaymoskingdoms$IN = 0.3F;

	@Shadow
	@Final
	public ModelPart rightArm;
	@Shadow
	@Final
	public ModelPart leftArm;

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
	private void jaymoskingdoms$umbrella(HumanoidRenderState state, CallbackInfo ci) {
		if (state instanceof AvatarRenderState) {
			return;
		}
		if (jaymoskingdoms$open(state.rightHandItemStack)) {
			this.rightArm.xRot = jaymoskingdoms$RAISE;
			this.rightArm.yRot = -jaymoskingdoms$IN;
			this.rightArm.zRot = 0.0F;
		}
		if (jaymoskingdoms$open(state.leftHandItemStack)) {
			this.leftArm.xRot = jaymoskingdoms$RAISE;
			this.leftArm.yRot = jaymoskingdoms$IN;
			this.leftArm.zRot = 0.0F;
		}
	}

	@Unique
	private static boolean jaymoskingdoms$open(ItemStack stack) {
		CustomModelData data = stack == null || stack.isEmpty() || !stack.is(jaymoskingdoms$UMBRELLAS) ? null : stack.get(DataComponents.CUSTOM_MODEL_DATA);
		return data != null && Boolean.TRUE.equals(data.getBoolean(0));
	}
}
