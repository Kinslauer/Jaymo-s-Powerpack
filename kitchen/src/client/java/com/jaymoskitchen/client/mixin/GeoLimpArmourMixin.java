package com.jaymoskitchen.client.mixin;

import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.constant.DataTickets;
import com.geckolib.renderer.GeoArmorRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskitchen.client.ragdoll.LimpArmour;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.EnumMap;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** GeckoLib's armour lies limp, staggers and gets up with the body in it ({@link LimpArmour}): after every other pose it is given. */
@Mixin(value = GeoArmorRenderer.class, remap = false, priority = 1500)
abstract class GeoLimpArmourMixin {
	/** Who wears it: each piece has a state of its own. */
	@Unique
	private static final RenderStateDataKey<HumanoidRenderState> jaymoskitchen$LIMP_WEARER = RenderStateDataKey.create(() -> "jaymoskitchen:limp_armour_wearer");
	@Unique
	private static boolean jaymoskitchen$limp;
	@Unique
	private static final Consumer<BoneSnapshot> jaymoskitchen$SHIN = bone -> {
		Vector3f turned = LimpArmour.turned(), moved = LimpArmour.moved();
		bone.setRotation(-turned.x, -turned.y, turned.z)
			.setTranslation(bone.getTranslateX() + moved.x, bone.getTranslateY() - moved.y, bone.getTranslateZ() + moved.z);
	};

	@Inject(method = "tryRenderGeoArmorPiece", at = @At("HEAD"), require = 0)
	private static void jaymoskitchen$limpWearer(CallbackInfoReturnable<Boolean> cir, @Local(argsOnly = true) EquipmentSlot slot, @Local(argsOnly = true) HumanoidRenderState wearer) {
		EnumMap<EquipmentSlot, ? extends HumanoidRenderState> pieces = wearer.getGeckolibData(DataTickets.PER_SLOT_RENDER_DATA);
		HumanoidRenderState own = pieces == null ? null : pieces.get(slot);
		if (own != null && own != wearer) {
			own.setData(jaymoskitchen$LIMP_WEARER, wearer);
		}
	}

	@Unique
	private static HumanoidRenderState jaymoskitchen$limpBody(HumanoidRenderState piece) {
		HumanoidRenderState wearer = piece.getData(jaymoskitchen$LIMP_WEARER);
		return wearer == null ? piece : wearer;
	}

	@Inject(method = "adjustModelBonesForRender(Lcom/geckolib/renderer/base/RenderPassInfo;Lcom/geckolib/renderer/base/BoneSnapshots;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/HumanoidModel;setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V",
			shift = At.Shift.AFTER), require = 0)
	private void jaymoskitchen$limpPose(RenderPassInfo<?> pass, BoneSnapshots bones, CallbackInfo ci) {
		jaymoskitchen$limp = false;
		if ((Object) pass.renderState() instanceof HumanoidRenderState state) {
			HumanoidModel<?> model = state.getGeckolibData(GeoArmorRenderer.BASE_MODEL);
			jaymoskitchen$limp = model != null && LimpArmour.pose(model, jaymoskitchen$limpBody(state), state.getGeckolibData(GeoArmorRenderer.CURRENT_SLOT));
		}
	}

	@Inject(method = "adjustModelBonesForRender(Lcom/geckolib/renderer/base/RenderPassInfo;Lcom/geckolib/renderer/base/BoneSnapshots;)V", at = @At("TAIL"), require = 0)
	private void jaymoskitchen$limpBoots(RenderPassInfo<?> pass, BoneSnapshots bones, CallbackInfo ci) {
		if (!jaymoskitchen$limp) {
			return;
		}
		jaymoskitchen$limp = false;
		if (!((Object) pass.renderState() instanceof HumanoidRenderState state) || state.getGeckolibData(GeoArmorRenderer.CURRENT_SLOT) != EquipmentSlot.FEET) {
			return;
		}
		HumanoidModel<?> model = state.getGeckolibData(GeoArmorRenderer.BASE_MODEL);
		if (LimpArmour.boot(model, jaymoskitchen$limpBody(state), true)) {
			bones.ifPresent("armorRightBoot", jaymoskitchen$SHIN);
		}
		if (LimpArmour.boot(model, jaymoskitchen$limpBody(state), false)) {
			bones.ifPresent("armorLeftBoot", jaymoskitchen$SHIN);
		}
	}
}
