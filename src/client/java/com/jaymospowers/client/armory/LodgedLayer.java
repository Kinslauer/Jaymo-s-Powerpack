package com.jaymospowers.client.armory;

import com.jaymospowers.armory.Lodged;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * Weapons stuck in a body (Lodged), blade buried: up to three. On a humanoid each sits where it struck ({@link Lodged#SPOTS}):
 * the back and sides (in their own spots and leans, as stuck weapons always have), the chest, the face or the back of the
 * head. On any other body they stand out of the top of its back, one behind another.
 */
public final class LodgedLayer {
	static final RenderStateDataKey<List<Stuck>> KEY = RenderStateDataKey.create(() -> "jaymospowers:lodged");
	/**
	 * The back spots, by place in line (model pixels: x across, y down from the neck, z out the back; how it leans: yaw,
	 * pitch, degrees).
	 */
	static final float[][] BACK_SPOTS = {{-1.5F, 5.0F, 2.0F, 20.0F, -15.0F}, {2.5F, 8.0F, 2.0F, -25.0F, 10.0F}, {-4.0F, 3.0F, -1.0F, 35.0F, 30.0F}};
	/** The chest (on the body), the face and the back of the head (on the head: y down from the neck, so up is negative). */
	static final float[] CHEST = {1.0F, 4.5F, -2.0F, -15.0F, 10.0F}, FACE = {0.5F, -4.5F, -4.0F, 10.0F, -10.0F}, NAPE = {-0.5F, -5.0F, 4.0F, -15.0F, 10.0F};
	/**
	 * The limbs (on the arm or the leg: x across, y down from the shoulder or the hip; then the turn that points the blade
	 * in from the outside of the limb, and how it leans). The right limbs' outsides face -x, the left ones' +x.
	 */
	static final float[] ARM_R = {-3.0F, 5.5F, 0.0F, 180.0F, -20.0F}, ARM_L = {3.0F, 5.5F, 0.0F, 0.0F, 20.0F},
		LEG_R = {-2.0F, 4.5F, 0.0F, 180.0F, 15.0F}, LEG_L = {2.0F, 4.5F, 0.0F, 0.0F, -15.0F};
	/** A limb's blade is smaller again. */
	static final float LIMB_SIZE = 0.5F;
	/** Their size (a head's smaller), and how far the middle stands out of the skin (blocks, along the blade). */
	static final float SIZE = 0.7F, HEAD_SIZE = 0.55F, OUT = 0.12F;
	/** On a body that isn't a humanoid's: how far apart they stand along the back (shares of its width), and how they lean. */
	static final float[] ALONG = {0.0F, -0.25F, 0.25F}, ACROSS = {0.08F, -0.12F, 0.15F}, LEAN = {12.0F, -18.0F, 24.0F};

	/** One stuck weapon to draw, and where ({@link Lodged#SPOTS}) and its place in line. */
	record Stuck(ItemStackRenderState item, int spot, int index) {
	}

	private LodgedLayer() {
	}

	public static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(layer(renderer));
			} else {
				registerBox(helper, renderer);
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Layer<?> layer(LivingEntityRenderer<?, ?, ?> renderer) {
		return new Layer((RenderLayerParent)renderer);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void registerBox(LivingEntityRenderLayerRegistrationCallback.RegistrationHelper helper, LivingEntityRenderer<?, ?, ?> renderer) {
		helper.register((RenderLayer)new BoxLayer((RenderLayerParent)renderer));
	}

	/** From every living renderer's extractRenderState. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		List<ItemStack> all = Lodged.stuck(entity);
		if (all.isEmpty()) {
			state.setData(KEY, null);
			return;
		}
		List<Integer> spots = Lodged.spots(entity, all.size());
		List<Stuck> items = new ArrayList<>(all.size());
		for (int i = 0; i < all.size(); i++) {
			ItemStack stack = all.get(i);
			// (arrows are the game's own stuck arrows, never drawn here like a stuck blade)
			if (stack.is(ItemTags.ARROWS)) {
				continue;
			}
			ItemStackRenderState item = new ItemStackRenderState();
			Minecraft.getInstance().getItemModelResolver().updateForLiving(item, stack, ItemDisplayContext.FIXED, entity);
			items.add(new Stuck(item, spots.get(i), i));
		}
		state.setData(KEY, items.isEmpty() ? null : items);
	}

	static final class Layer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
		Layer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			if (state.getData(com.jaymospowers.client.Dismembered.ONLY) != null) {
				return;
			}
			List<Stuck> items = state.getData(KEY);
			if (items == null || state.isInvisible) {
				return;
			}
			HumanoidModel<S> model = this.getParentModel();
			for (Stuck stuck : items) {
				if (Lodged.region(stuck.spot()) == Lodged.ARM || Lodged.region(stuck.spot()) == Lodged.LEG) {
					limb(poseStack, collector, lightCoords, model, stuck);
					continue;
				}
				boolean head = stuck.spot() == Lodged.FACE || stuck.spot() == Lodged.NAPE;
				// from in front, the blade points the other way: into the chest or the face
				boolean front = stuck.spot() == Lodged.FACE || stuck.spot() == Lodged.CHEST;
				float[] spot = switch (stuck.spot()) {
					case Lodged.CHEST -> CHEST;
					case Lodged.FACE -> FACE;
					case Lodged.NAPE -> NAPE;
					default -> BACK_SPOTS[Math.min(stuck.index(), BACK_SPOTS.length - 1)];
				};
				float size = head ? HEAD_SIZE : SIZE;
				poseStack.pushPose();
				model.root().translateAndRotate(poseStack);
				(head ? model.head : model.body).translateAndRotate(poseStack);
				poseStack.translate(spot[0] / 16.0F, spot[1] / 16.0F, spot[2] / 16.0F);
				// upright item space; the sprite's tip (up and right) turned to point into the body (-z from behind, +z from
				// in front), then leant
				poseStack.scale(-size, -size, size);
				poseStack.rotateDegrees(Axis.YP, (front ? 270.0F : 90.0F) + spot[3]);
				poseStack.rotateDegrees(Axis.XP, spot[4]);
				poseStack.rotateDegrees(Axis.ZP, -45.0F);
				poseStack.translate(-OUT / size, 0.0F, 0.0F);
				stuck.item().submit(poseStack, collector, lightCoords, OverlayTexture.NO_OVERLAY, 0);
				poseStack.popPose();
			}
		}
	}

	/** One stuck in an arm or a leg: in from the outside of the limb, moving with it. */
	static <S extends HumanoidRenderState> void limb(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, HumanoidModel<S> model,
		Stuck stuck) {
		float[] spot = switch (stuck.spot()) {
			case Lodged.ARM_R -> ARM_R;
			case Lodged.ARM_L -> ARM_L;
			case Lodged.LEG_R -> LEG_R;
			default -> LEG_L;
		};
		var part = switch (stuck.spot()) {
			case Lodged.ARM_R -> model.rightArm;
			case Lodged.ARM_L -> model.leftArm;
			case Lodged.LEG_R -> model.rightLeg;
			default -> model.leftLeg;
		};
		poseStack.pushPose();
		model.root().translateAndRotate(poseStack);
		part.translateAndRotate(poseStack);
		poseStack.translate(spot[0] / 16.0F, spot[1] / 16.0F, spot[2] / 16.0F);
		// as the trunk's: upright item space, the sprite's tip turned in (here across, into the limb's outside), then leant
		poseStack.scale(-LIMB_SIZE, -LIMB_SIZE, LIMB_SIZE);
		poseStack.rotateDegrees(Axis.YP, spot[3]);
		poseStack.rotateDegrees(Axis.XP, spot[4]);
		poseStack.rotateDegrees(Axis.ZP, -45.0F);
		poseStack.translate(-OUT / LIMB_SIZE, 0.0F, 0.0F);
		stuck.item().submit(poseStack, collector, lightCoords, OverlayTexture.NO_OVERLAY, 0);
		poseStack.popPose();
	}

	/** Any other body: standing out of the top of its back, tip down in it. */
	static final class BoxLayer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
		BoxLayer(RenderLayerParent<S, M> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			if (state.getData(com.jaymospowers.client.Dismembered.ONLY) != null) {
				return;
			}
			List<Stuck> items = state.getData(KEY);
			if (items == null || state.isInvisible) {
				return;
			}
			// model space: y down from 1.501 blocks above the feet, in the body's own scale
			float scale = Math.max(state.scale, 0.01F);
			float height = state.boundingBoxHeight / scale, width = state.boundingBoxWidth / scale;
			for (Stuck stuck : items) {
				int i = Math.min(stuck.index(), ALONG.length - 1);
				poseStack.pushPose();
				poseStack.translate(ACROSS[i] * width, 1.501F - height, ALONG[i] * width);
				poseStack.scale(-SIZE, -SIZE, SIZE);
				poseStack.rotateDegrees(Axis.YP, LEAN[i] * 3.0F);
				poseStack.rotateDegrees(Axis.XP, LEAN[i]);
				// the sprite's tip (up and right) turned straight down, into the back
				poseStack.rotateDegrees(Axis.ZP, -135.0F);
				stuck.item().submit(poseStack, collector, lightCoords, OverlayTexture.NO_OVERLAY, 0);
				poseStack.popPose();
			}
		}
	}
}
