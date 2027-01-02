package com.jaymospowers.client.mixin;

import com.geckolib.constant.DataTickets;
import com.geckolib.renderer.GeoArmorRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymospowers.client.LimbBends;
import com.jaymospowers.client.ModelPoses;
import com.jaymospowers.client.WornPose;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.EnumMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * GeckoLib's armour (Fantasy Armor's sets) takes its pose from a plain model it animates itself as it's drawn, so it walked on
 * while the one in it fought, crawled or flinched. That model gets every pose the body has. Its boots hang on the whole leg: on a folded
 * knee they go with the shin.
 */
@Mixin(value = GeoArmorRenderer.class, remap = false)
abstract class GeoArmorPoseMixin {
	/** Who wears it: each piece has a state of its own, made before the body is posed, so what's laid on the body's as it's drawn isn't on that. */
	@Unique
	private static final RenderStateDataKey<HumanoidRenderState> jaymospowers$WEARER = RenderStateDataKey.create(() -> "jaymospowers:geo_armour_wearer");

	@Inject(method = "tryRenderGeoArmorPiece", at = @At("HEAD"), require = 0)
	private static void jaymospowers$whose(CallbackInfoReturnable<Boolean> cir, @Local(argsOnly = true) EquipmentSlot slot, @Local(argsOnly = true) HumanoidRenderState wearer) {
		EnumMap<EquipmentSlot, ? extends HumanoidRenderState> pieces = wearer.getGeckolibData(DataTickets.PER_SLOT_RENDER_DATA);
		HumanoidRenderState own = pieces == null ? null : pieces.get(slot);
		if (own != null && own != wearer) {
			own.setData(jaymospowers$WEARER, wearer);
		}
	}

	@Unique
	private static HumanoidRenderState jaymospowers$body(HumanoidRenderState piece) {
		HumanoidRenderState wearer = piece.getData(jaymospowers$WEARER);
		return wearer == null ? piece : wearer;
	}

	@WrapOperation(method = "adjustModelBonesForRender(Lcom/geckolib/renderer/base/RenderPassInfo;Lcom/geckolib/renderer/base/BoneSnapshots;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/HumanoidModel;setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V"),
		require = 0)
	private void jaymospowers$bodyPose(HumanoidModel<?> model, HumanoidRenderState state, Operation<Void> original) {
		original.call(model, state);
		HumanoidRenderState body = jaymospowers$body(state);
		WornPose.fit(model, body);
		ModelPoses.applyDrawn(model, body);
	}

	@Inject(method = "adjustModelBonesForRender(Lcom/geckolib/renderer/base/RenderPassInfo;Lcom/geckolib/renderer/base/BoneSnapshots;)V", at = @At("TAIL"), require = 0)
	private void jaymospowers$bootsOnShins(RenderPassInfo<?> pass, BoneSnapshots bones, CallbackInfo ci) {
		if (!(pass.renderState() instanceof HumanoidRenderState state) || state.getGeckolibData(GeoArmorRenderer.CURRENT_SLOT) != EquipmentSlot.FEET) {
			return;
		}
		HumanoidModel<?> model = state.getGeckolibData(GeoArmorRenderer.BASE_MODEL);
		if (model == null) {
			return;
		}
		float[] knees = LimbBends.legs(model, jaymospowers$body(state));
		for (int i = 0; i < 2; i++) {
			if (knees[i * 3] == 0.0F) {
				continue;
			}
			ModelPart leg = i == 0 ? model.rightLeg : model.leftLeg;
			boolean sideways = knees[i * 3 + 2] != 0.0F;
			Quaternionf fold = sideways ? new Quaternionf().rotationZ(knees[i * 3]) : new Quaternionf().rotationX(knees[i * 3]);
			Quaternionf turn = new Quaternionf().rotationZYX(leg.zRot, leg.yRot, leg.xRot);
			// (the knee stays where the thigh has it)
			Vector3f knee = new Vector3f(0.0F, knees[i * 3 + 1], 0.0F), moved = turn.transform(new Vector3f(knee).sub(fold.transform(new Vector3f(knee))));
			Vector3f angles = turn.mul(fold).getEulerAnglesZYX(new Vector3f());
			bones.ifPresent(i == 0 ? "armorRightBoot" : "armorLeftBoot", bone -> bone.setRotation(-angles.x, -angles.y, angles.z)
				.setTranslation(bone.getTranslateX() + moved.x, bone.getTranslateY() - moved.y, bone.getTranslateZ() + moved.z));
		}
	}
}
