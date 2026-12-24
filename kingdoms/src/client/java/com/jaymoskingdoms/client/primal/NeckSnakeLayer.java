package com.jaymoskingdoms.client.primal;

import com.jaymoskingdoms.primal.NeckSnake;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** A tame log snake round its owner's neck ({@link NeckSnake}). */
public final class NeckSnakeLayer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
	private static final RenderStateDataKey<NeckSnake.Look> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:neck_snake");
	/** The model stands on the ground at 24 pixels down (and a hair): its foot goes to the neck. */
	private static final float TO_NECK = -1.501F;

	private final LogSnakeModel grown, young;

	private NeckSnakeLayer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
		super(renderer);
		this.grown = new LogSnakeModel(SnakeGeometry.grown().bakeRoot(), false);
		this.young = new LogSnakeModel(SnakeGeometry.young().bakeRoot(), true);
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (type.getBaseClass().isAssignableFrom(Player.class) && renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(create(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static NeckSnakeLayer<?> create(LivingEntityRenderer<?, ?, ?> renderer) {
		return new NeckSnakeLayer((RenderLayerParent) renderer);
	}

	/** From the living renderer's extractRenderState: the snake round {@code entity}'s neck, or nothing. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		state.setData(KEY, entity instanceof Player player ? NeckSnake.on(player) : null);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, S state, float yRot, float xRot) {
		NeckSnake.Look look = state.getData(KEY);
		HumanoidModel<S> model = this.getParentModel();
		if (look == null || state.isInvisible || !model.body.visible) {
			return;
		}
		// (drawn later in the frame: each wearer's needs a state of its own)
		LogSnakeModel.OnNeck snake = new LogSnakeModel.OnNeck();
		snake.ageInTicks = state.ageInTicks;
		snake.swing = state.swingAnimation;
		snake.isBaby = look.young();
		snake.lightCoords = light;
		LogSnakeModel shape = look.young() ? this.young : this.grown;
		poseStack.pushPose();
		model.root().translateAndRotate(poseStack);
		model.body.translateAndRotate(poseStack);
		poseStack.translate(0.0F, TO_NECK, 0.0F);
		this.skin(shape, LogSnakeRenderer.coat(look.colour(), look.young()), poseStack, collector, light, snake, LogSnakeRenderer.NO_TINT, 0);
		if (look.dye() >= 0) {
			this.skin(shape, LogSnakeRenderer.marks(look.young()), poseStack, collector, light, snake, LogSnakeRenderer.tint(look.dye()), 1);
		}
		if (look.shedding()) {
			this.skin(shape, LogSnakeRenderer.shed(look.young()), poseStack, collector, light, snake, LogSnakeRenderer.NO_TINT, 2);
		}
		poseStack.popPose();
	}

	private void skin(LogSnakeModel shape, Identifier sheet, PoseStack poseStack, SubmitNodeCollector collector, int light, LogSnakeModel.OnNeck snake, int tint, int order) {
		coloredCutoutModelCopyLayerRender(shape, sheet, poseStack, collector, light, snake, tint, order);
	}
}
