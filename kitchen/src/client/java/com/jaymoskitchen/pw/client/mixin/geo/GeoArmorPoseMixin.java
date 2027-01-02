package com.jaymoskitchen.pw.client.mixin.geo;

import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.constant.DataTickets;
import com.geckolib.renderer.GeoArmorRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskitchen.pw.client.DrawnPoses;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.EnumMap;
import java.util.function.Consumer;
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
	private static final RenderStateDataKey<HumanoidRenderState> jaymoskitchen$WEARER = RenderStateDataKey.create(() -> "jaymoskitchen:geo_armour_wearer");

	// (the render thread's own, used over and over)
	@Unique
	private static final float[] jaymoskitchen$KNEES = new float[6];
	@Unique
	private static final Quaternionf jaymoskitchen$FOLD = new Quaternionf(), jaymoskitchen$TURN = new Quaternionf();
	@Unique
	private static final Vector3f jaymoskitchen$MOVED = new Vector3f(), jaymoskitchen$ANGLES = new Vector3f();
	@Unique
	private static final Consumer<BoneSnapshot> jaymoskitchen$BOOT = bone -> bone.setRotation(-jaymoskitchen$ANGLES.x, -jaymoskitchen$ANGLES.y, jaymoskitchen$ANGLES.z)
		.setTranslation(bone.getTranslateX() + jaymoskitchen$MOVED.x, bone.getTranslateY() - jaymoskitchen$MOVED.y, bone.getTranslateZ() + jaymoskitchen$MOVED.z);

	@Inject(method = "tryRenderGeoArmorPiece", at = @At("HEAD"), require = 0)
	private static void jaymoskitchen$whose(CallbackInfoReturnable<Boolean> cir, @Local(argsOnly = true) EquipmentSlot slot, @Local(argsOnly = true) HumanoidRenderState wearer) {
		EnumMap<EquipmentSlot, ? extends HumanoidRenderState> pieces = wearer.getGeckolibData(DataTickets.PER_SLOT_RENDER_DATA);
		HumanoidRenderState own = pieces == null ? null : pieces.get(slot);
		if (own != null && own != wearer) {
			own.setData(jaymoskitchen$WEARER, wearer);
		}
	}

	@Unique
	private static HumanoidRenderState jaymoskitchen$body(HumanoidRenderState piece) {
		HumanoidRenderState wearer = piece.getData(jaymoskitchen$WEARER);
		return wearer == null ? piece : wearer;
	}

	@WrapOperation(method = "adjustModelBonesForRender(Lcom/geckolib/renderer/base/RenderPassInfo;Lcom/geckolib/renderer/base/BoneSnapshots;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/HumanoidModel;setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V"),
		require = 0)
	private void jaymoskitchen$bodyPose(HumanoidModel<?> model, HumanoidRenderState state, Operation<Void> original) {
		original.call(model, state);
		DrawnPoses.apply(model, jaymoskitchen$body(state));
	}

	@Inject(method = "adjustModelBonesForRender(Lcom/geckolib/renderer/base/RenderPassInfo;Lcom/geckolib/renderer/base/BoneSnapshots;)V", at = @At("TAIL"), require = 0)
	private void jaymoskitchen$bootsOnShins(RenderPassInfo<?> pass, BoneSnapshots bones, CallbackInfo ci) {
		if (!(pass.renderState() instanceof HumanoidRenderState state) || state.getGeckolibData(GeoArmorRenderer.CURRENT_SLOT) != EquipmentSlot.FEET) {
			return;
		}
		HumanoidModel<?> model = state.getGeckolibData(GeoArmorRenderer.BASE_MODEL);
		if (model == null) {
			return;
		}
		float[] knees = DrawnPoses.legs(model, jaymoskitchen$body(state), jaymoskitchen$KNEES);
		for (int i = 0; i < 2; i++) {
			if (knees[i * 3] == 0.0F) {
				continue;
			}
			ModelPart leg = i == 0 ? model.rightLeg : model.leftLeg;
			Quaternionf fold = knees[i * 3 + 2] != 0.0F ? jaymoskitchen$FOLD.rotationZ(knees[i * 3]) : jaymoskitchen$FOLD.rotationX(knees[i * 3]);
			Quaternionf turn = jaymoskitchen$TURN.rotationZYX(leg.zRot, leg.yRot, leg.xRot);
			// (the knee stays where the thigh has it)
			float joint = knees[i * 3 + 1];
			Vector3f moved = fold.transform(jaymoskitchen$MOVED.set(0.0F, joint, 0.0F));
			turn.transform(moved.set(-moved.x, joint - moved.y, -moved.z));
			turn.mul(fold).getEulerAnglesZYX(jaymoskitchen$ANGLES);
			bones.ifPresent(i == 0 ? "armorRightBoot" : "armorLeftBoot", jaymoskitchen$BOOT);
		}
	}
}
