package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.client.armory.TaczOneHand;
import com.jaymospowers.client.power.web.FirstPersonCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A brace of pistols seen from outside, each in its own hand ({@link TaczOneHand#brace}). With a gun in the main hand
 * TaCZ skips drawing whatever the left arm holds (it shows an off-hand gun stowed on the body instead, which
 * {@link TaczOffhandPistolMixin} stops for a brace), so the left hand's pistol is drawn here, as the layer would have
 * drawn it: at the hand, turned the same way, without the use and swing moves (a pistol has none).
 * <p>
 * At the left arm's own turn, ahead of TaCZ's skip (the low priority): MCA draws the arms itself and ends the layer early
 * for anyone with its looks, players too, so nothing at the layer's end is reached.
 */
@Mixin(value = ItemInHandLayer.class, priority = 500)
abstract class TaczTwinPistolHandMixin {
	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymospowers$bracePistol(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm, PoseStack pose,
		SubmitNodeCollector collector, int light, CallbackInfo ci) {
		if (item.isEmpty() || !TaczOneHand.brace(state.rightHandItemStack, state.leftHandItemStack)
			|| FirstPersonCompat.isCameraBody(state) && !com.jaymospowers.client.armory.GunOnBack.shown()) {
			return;
		}
		boolean traded = false;
		if (state instanceof net.minecraft.client.renderer.entity.state.AvatarRenderState avatar && net.minecraft.client.Minecraft.getInstance().level != null
			&& net.minecraft.client.Minecraft.getInstance().level.getEntity(avatar.id) instanceof net.minecraft.world.entity.LivingEntity who) {
			// (traded to be loaded, each is still seen in its own hand)
			traded = com.jaymospowers.armory.TwinGuns.traded(who);
			if ((arm == state.mainArm) == traded && TaczOneHand.reloading(who)) {
				// in the belt (TaCZ draws it there, TaczOffhandPistolMixin): this hand works the other's ramrod
				ci.cancel();
				return;
			}
		}
		if (!traded && arm != HumanoidArm.LEFT) {
			return;
		}
		if (traded) {
			item = arm == HumanoidArm.LEFT ? state.rightHandItemState : state.leftHandItemState;
		}
		if (!(((RenderLayer<?, ?>)(Object)this).getParentModel() instanceof ArmedModel armed)) {
			return;
		}
		jaymospowers$draw(armed, state, item, arm, pose, collector, light);
		ci.cancel();
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	@org.spongepowered.asm.mixin.Unique
	private static void jaymospowers$draw(ArmedModel armed, ArmedEntityRenderState state, ItemStackRenderState item, HumanoidArm arm, PoseStack pose, SubmitNodeCollector collector, int light) {
		pose.pushPose();
		armed.translateToHand(state, arm, pose);
		pose.rotateDegrees(Axis.XP, -90.0F);
		pose.rotateDegrees(Axis.YP, 180.0F);
		pose.translate((arm == HumanoidArm.LEFT ? -1.0F : 1.0F) / 16.0F, 2.0F / 16.0F, -10.0F / 16.0F);
		TaczOneHand.drawingLeft = true;
		try {
			item.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
		} finally {
			TaczOneHand.drawingLeft = false;
		}
		pose.popPose();
	}
}
