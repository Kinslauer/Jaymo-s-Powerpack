package com.jaymospowers.client.baubles;

import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.WornSpyglass;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A spyglass worn as a bauble, as everyone sees it ({@link WornSpyglass}). Raised (its wearer zooming through it), it is
 * held up to the eye in the off hand, drawn the game's own way for a spyglass in use: the arm's spyglass pose and the
 * spyglass at the eye. Whatever the off hand holds is out of sight meanwhile. Lowered, it hangs slantwise on the chest,
 * from the amulet or the charm slot alike, out over a chestplate.
 */
public final class WornSpyglassClient {
	// ===== the knobs ================================================================================================
	/** Where it hangs on the chest, in model pixels from the neck: across (to the body's right), down, and out in front. */
	static final float CHEST_X = -1.0F, CHEST_Y = 6.0F, CHEST_Z = 2.3F;
	/** How much further out it sits over a chestplate (pixels), and how big it is drawn (blocks across). */
	static final float OVER_ARMOUR = 1.0F, SIZE = 0.4F;
	/** The scale the fixed display transform applies already. */
	static final float FIXED_SCALE = 0.5F;
	// ================================================================================================================

	/** The spyglass hanging on the chest this frame (null: none to draw). */
	static final RenderStateDataKey<ItemStackRenderState> KEY = RenderStateDataKey.create(() -> "jaymospowers:worn_spyglass");
	private static final Identifier SPYGLASS = BuiltInRegistries.ITEM.getKey(Items.SPYGLASS);

	private WornSpyglassClient() {
	}

	public static void init() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new Layer(avatar));
			}
		});
	}

	/** From the avatar renderer's extractRenderState, after the game's own: the spyglass raised, or on the chest. */
	public static void extract(Avatar entity, AvatarRenderState state) {
		state.setData(KEY, null);
		if (!(entity instanceof Player player)) {
			return;
		}
		ItemModelResolver resolver = Minecraft.getInstance().getItemModelResolver();
		// made each frame, never kept: a stack held in a static outlives the registries it was made with
		ItemStack glass = new ItemStack(Items.SPYGLASS);
		if (WornSpyglass.raised(player)) {
			HumanoidArm arm = state.mainArm.getOpposite();
			if (arm == HumanoidArm.LEFT) {
				state.leftArmPose = HumanoidModel.ArmPose.SPYGLASS;
				state.leftHandItemStack = glass;
				resolver.updateForLiving(state.leftHandItemState, glass, ItemDisplayContext.THIRD_PERSON_LEFT_HAND, player);
			} else {
				state.rightArmPose = HumanoidModel.ArmPose.SPYGLASS;
				state.rightHandItemStack = glass;
				resolver.updateForLiving(state.rightHandItemState, glass, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, player);
			}
			// the item-in-hand layer draws a spyglass in use at the eye, from heldOnHead
			state.isUsingItem = true;
			state.useItemHand = InteractionHand.OFF_HAND;
			resolver.updateForLiving(state.heldOnHead, glass, ItemDisplayContext.HEAD, player);
			return;
		}
		List<Identifier> looks = player.getAttached(Baubles.LOOKS);
		if (looks == null || !looks.contains(SPYGLASS)) {
			return;
		}
		ItemStackRenderState hung = new ItemStackRenderState();
		resolver.updateForLiving(hung, glass, ItemDisplayContext.FIXED, player);
		if (!hung.isEmpty()) {
			state.setData(KEY, hung);
		}
	}

	/** Draws the lowered spyglass on the chest, following the body's pose. */
	static final class Layer extends RenderLayer<AvatarRenderState, PlayerModel> {
		Layer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
			ItemStackRenderState hung = state.getData(KEY);
			if (hung == null || state.isInvisible) {
				return;
			}
			PlayerModel body = this.getParentModel();
			poseStack.pushPose();
			body.root().translateAndRotate(poseStack);
			body.body.translateAndRotate(poseStack);
			float out = CHEST_Z + (state.chestEquipment.isEmpty() ? 0.0F : OVER_ARMOUR);
			// the model's front is its -z
			poseStack.translate(CHEST_X / 16.0F, CHEST_Y / 16.0F, -out / 16.0F);
			// the layer's space is the model's (y down, x flipped): flipped upright, then turned to face out in front
			float scale = SIZE / FIXED_SCALE;
			poseStack.scale(-scale, -scale, scale);
			poseStack.rotateDegrees(Axis.YP, 180.0F);
			hung.submit(poseStack, collector, lightCoords, OverlayTexture.NO_OVERLAY, 0);
			poseStack.popPose();
		}
	}
}
