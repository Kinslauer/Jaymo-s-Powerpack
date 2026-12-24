package com.jaymoskingdoms.client.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.primal.EagleBond;
import com.jaymoskingdoms.primal.EagleBreed;
import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.DyeColor;
import org.jspecify.annotations.Nullable;

/**
 * The band on a raised eagle's leg ({@link EagleBond#band}), in its dye. On our own eagles it's Primal's band, drawn over
 * their coat; on Cube Animals' and Alex's Mobs', whose models Primal's doesn't fit, a scrap of wool round the left leg.
 */
public final class EagleBandLayer<S extends LivingEntityRenderState, M extends EntityModel<S>> extends RenderLayer<S, M> {
	private static final RenderStateDataKey<DyeColor> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:eagle_band");
	private static final Identifier BAND = JaymosKingdoms.id("textures/entity/primal/eagle/band.png"),
		CHICK_BAND = JaymosKingdoms.id("textures/entity/primal/eagle/chick_band.png"),
		WOOL = Identifier.withDefaultNamespace("textures/block/white_wool.png");
	/** The scrap of wool on Cube's grown bird, on its chick, and on Alex's (pixels, from the leg's joint). */
	private static final ModelPart CUBE = band(-0.5F, 3.0F, -0.6F, 1.0F, 1.0F), CUBE_CHICK = band(-0.5F, 0.0F, -1.0F, 1.0F, 2.0F),
		ALEX = band(-0.5F, 1.4F, -0.5F, 1.0F, 1.0F);

	private final EagleBreed breed;

	private EagleBandLayer(RenderLayerParent<S, M> renderer, EagleBreed breed) {
		super(renderer);
		this.breed = breed;
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			EagleBreed breed = EagleBreed.of(type);
			if (breed != null) {
				helper.register(create(renderer, breed));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static EagleBandLayer<?, ?> create(LivingEntityRenderer<?, ?, ?> renderer, EagleBreed breed) {
		return new EagleBandLayer((RenderLayerParent) renderer, breed);
	}

	/** From the living renderer's extractRenderState: the colour of {@code entity}'s band, or nothing. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		state.setData(KEY, EagleBond.band(entity));
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, S state, float yRot, float xRot) {
		DyeColor dye = state.getData(KEY);
		if (dye == null || state.isInvisible) {
			return;
		}
		int colour = dye.getTextureDiffuseColor();
		M model = this.getParentModel();
		if (this.breed.ours()) {
			coloredCutoutModelCopyLayerRender(model, state.isBaby ? CHICK_BAND : BAND, poseStack, collector, light, state, colour, 1);
			return;
		}
		poseStack.pushPose();
		ModelPart band = this.breed == EagleBreed.GOLDEN ? cube(model.root(), poseStack) : Alex.leg(model, state.isBaby, poseStack) ? ALEX : null;
		if (band != null) {
			collector.submitModelPart(band, poseStack, RenderTypes.entityCutout(WOOL), light, OverlayTexture.NO_OVERLAY, null, colour);
		}
		poseStack.popPose();
	}

	/** To the left leg of Cube's bird. The band that fits it, or null if this isn't its shape. */
	private static @Nullable ModelPart cube(ModelPart root, PoseStack poseStack) {
		root.translateAndRotate(poseStack);
		if (root.hasChild("BabyEagle")) {
			return down(root, poseStack, "BabyEagle", "Leg1") ? CUBE_CHICK : null;
		}
		return down(root, poseStack, "Eagle", "EagleBody", "Leg1") ? CUBE : null;
	}

	private static boolean down(ModelPart part, PoseStack poseStack, String... names) {
		for (String name : names) {
			if (!part.hasChild(name)) {
				return false;
			}
			part = part.getChild(name);
			part.translateAndRotate(poseStack);
		}
		return true;
	}

	private static ModelPart band(float x, float y, float z, float high, float deep) {
		MeshDefinition mesh = new MeshDefinition();
		mesh.getRoot().addOrReplaceChild("band", CubeListBuilder.create().texOffs(0, 0).addBox(x, y, z, 1.0F, high, deep, new CubeDeformation(0.2F)), PartPose.ZERO);
		return LayerDefinition.create(mesh, 16, 16).bakeRoot();
	}

	/** Alex's model, whose parts are of a kind of his own that we have no hold of but by their names. */
	private static final class Alex {
		private static Field @Nullable [] chain;
		private static @Nullable Method turn;
		private static boolean looked;

		/** To the left leg of {@code model}. False if it isn't as we know it. */
		static boolean leg(EntityModel<?> model, boolean chick, PoseStack poseStack) {
			if (!looked) {
				looked = true;
				look(model.getClass());
			}
			if (chain == null || turn == null) {
				return false;
			}
			if (chick) {
				// (as its model draws a chick)
				poseStack.scale(0.5F, 0.5F, 0.5F);
				poseStack.translate(0.0, 1.5, 0.0);
			}
			try {
				for (Field f : chain) {
					turn.invoke(f.get(model), poseStack);
				}
				return true;
			} catch (ReflectiveOperationException | IllegalArgumentException e) {
				chain = null;
				JaymosKingdoms.LOGGER.warn("Alex's Mobs' bald eagle has another shape than we know: no leg band on it", e);
				return false;
			}
		}

		private static void look(Class<?> model) {
			try {
				Field[] found = {model.getDeclaredField("root"), model.getDeclaredField("body"), model.getDeclaredField("legL")};
				for (Field f : found) {
					f.setAccessible(true);
				}
				turn = found[0].getType().getMethod("translateAndRotate", PoseStack.class);
				chain = found;
			} catch (ReflectiveOperationException | RuntimeException e) {
				JaymosKingdoms.LOGGER.warn("Alex's Mobs' bald eagle has another shape than we know: no leg band on it", e);
			}
		}
	}
}
