package com.jaymospowers.client.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.Dismembered;
import com.jaymospowers.combat.Grip;
import com.jaymospowers.combat.KatanaForms;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * (Kinslauer's pick, 2026-12-12: "a real scabbard at the hip. The blade stays hidden in it until you cut.") Whoever holds a
 * katana wears its scabbard at the hip of the other side, hung as {@link BodyWeaponsLayer} hangs a sword from the belt.
 * In the Iai stance, while the blade is home ({@code KatanaForms#SHEATHED} for a player; for an NPC, out of a fight),
 * the hand is drawn empty and the scabbard with its hilt; once it is out, the empty scabbard.
 */
public final class KatanaSheathLayer {
	// ===== the knobs ================================================================================================
	/** An NPC in Iai keeps its blade out this long after it leaves a fight (ticks). */
	static final int NPC_OUT_TICKS = 30;
	// ================================================================================================================

	private static final Identifier SHEATHED_MODEL = JaymosPowers.id("katana_saya");
	private static final Identifier EMPTY_MODEL = JaymosPowers.id("katana_saya_empty");

	/** This frame's scabbard: its model, and which hip (the left, for a right-handed body). */
	record Shown(ItemStackRenderState saya, boolean left) {
	}

	static final RenderStateDataKey<Shown> KEY = RenderStateDataKey.create(() -> "jaymospowers:katana_saya");
	/** When each NPC was last seen fighting (client game time). */
	private static final Map<LivingEntity, Long> SWUNG = new WeakHashMap<>();

	private KatanaSheathLayer() {
	}

	public static void init() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> || renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(layer(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Layer<?> layer(LivingEntityRenderer<?, ?, ?> renderer) {
		return new Layer((RenderLayerParent) renderer);
	}

	/**
	 * From the renderers' extractRenderState (a player's avatar, an NPC's humanoid body), once the hands' items are in the
	 * state: the scabbard to draw, and the hand drawn empty while the blade is home.
	 */
	public static void extract(LivingEntity entity, HumanoidRenderState state) {
		state.setData(KEY, null);
		ItemStack main = entity.getMainHandItem();
		if (!KatanaForms.isKatana(main)) {
			return;
		}
		boolean right = entity.getMainArm() == HumanoidArm.RIGHT;
		// (an NPC's holstered weapon already left its hand: NpcHolsterClient hangs it)
		if ((right ? state.rightHandItemStack : state.leftHandItemStack).isEmpty()) {
			return;
		}
		boolean home = !Grip.twoHanded(entity) && home(entity);
		ItemStack saya = new ItemStack(Items.STICK);
		saya.set(DataComponents.ITEM_MODEL, home ? SHEATHED_MODEL : EMPTY_MODEL);
		ItemStackRenderState shown = new ItemStackRenderState();
		Minecraft.getInstance().getItemModelResolver().updateForLiving(shown, saya,
			right ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, entity);
		if (!shown.isEmpty()) {
			state.setData(KEY, new Shown(shown, right));
		}
		if (home) {
			if (right) {
				state.rightHandItemState.clear();
				state.rightHandItemStack = ItemStack.EMPTY;
				state.rightArmPose = HumanoidModel.ArmPose.EMPTY;
			} else {
				state.leftHandItemState.clear();
				state.leftHandItemStack = ItemStack.EMPTY;
				state.leftArmPose = HumanoidModel.ArmPose.EMPTY;
			}
		}
	}

	/**
	 * Whether {@code entity}'s blade is in its scabbard just now (it is in the Iai stance): a player's as the server says,
	 * an NPC's once it has been out of a fight (not aggressive) for {@link #NPC_OUT_TICKS}.
	 */
	private static boolean home(LivingEntity entity) {
		if (entity.isUsingItem()) {
			return false;
		}
		if (entity instanceof Player player) {
			return KatanaForms.sheathed(player);
		}
		long now = entity.level().getGameTime();
		if (entity instanceof net.minecraft.world.entity.Mob mob && mob.isAggressive()) {
			SWUNG.put(entity, now);
			return false;
		}
		Long swung = SWUNG.get(entity);
		return swung == null || now - swung > NPC_OUT_TICKS;
	}

	static final class Layer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
		Layer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			Shown shown = state.getData(KEY);
			if (shown == null || state.isInvisible || state.getData(Dismembered.ONLY) != null) {
				return;
			}
			// the belt hip on the off hand's side (BodyWeaponsLayer's HIP_LEFT or HIP_RIGHT)
			float[] h = BodyWeaponsLayer.HOMES[shown.left() ? 0 : 1];
			float out = !state.legsEquipment.isEmpty() || !state.chestEquipment.isEmpty() ? BodyWeaponsLayer.OVER_ARMOUR : 0.0F;
			HumanoidModel<S> body = this.getParentModel();
			poseStack.pushPose();
			body.root().translateAndRotate(poseStack);
			body.body.translateAndRotate(poseStack);
			poseStack.translate((h[0] + h[7] * out) / 16.0F, h[1] / 16.0F, (h[2] + h[8] * out) / 16.0F);
			BodyWeaponsLayer.strongBack(state, poseStack);
			poseStack.rotateDegrees(Axis.ZP, h[5]);
			poseStack.rotateDegrees(Axis.YP, h[4]);
			poseStack.rotateDegrees(Axis.XP, h[3]);
			poseStack.rotateDegrees(Axis.XP, -90.0F);
			poseStack.rotateDegrees(Axis.YP, 180.0F);
			poseStack.translate((h[0] > 0.0F ? -1.0F : 1.0F) / 16.0F, 0.125F, 0.0F);
			poseStack.scale(h[6], h[6], h[6]);
			shown.saya().submit(poseStack, collector, lightCoords, OverlayTexture.NO_OVERLAY, 0);
			poseStack.popPose();
		}
	}
}
