package com.jaymoskingdoms.client.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.CreatureRenderer;
import com.jaymoskingdoms.primal.LogSnake;
import com.jaymoskingdoms.primal.SnakeColour;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;

/** The log snake in its eleven colours, with the marks its owner gave it and the old skin that's coming off. */
final class LogSnakeRenderer extends CreatureRenderer<LogSnake, LogSnakeModel> {
	static final ModelLayerLocation GROWN = new ModelLayerLocation(JaymosKingdoms.id("log_snake"), "main"),
		YOUNG = new ModelLayerLocation(JaymosKingdoms.id("log_snake_young"), "main");
	private static final Map<SnakeColour, Identifier> COATS = new EnumMap<>(SnakeColour.class), YOUNG_COATS = new EnumMap<>(SnakeColour.class);
	private static final Identifier MARKS = sheet("marks"), YOUNG_MARKS = sheet("marks_young"), SHED = sheet("shed"), YOUNG_SHED = sheet("shed_young");
	static final int NO_TINT = -1;

	static {
		for (SnakeColour colour : SnakeColour.values()) {
			COATS.put(colour, sheet(colour.id));
			YOUNG_COATS.put(colour, sheet(colour.id + "_young"));
		}
	}

	private final LogSnakeModel grown, young;

	LogSnakeRenderer(EntityRendererProvider.Context context) {
		super(context, new LogSnakeModel(context.bakeLayer(GROWN), false), 0.0F);
		this.grown = this.model;
		this.young = new LogSnakeModel(context.bakeLayer(YOUNG), true);
		this.addLayer(new Over(this));
	}

	private static Identifier sheet(String name) {
		return JaymosKingdoms.id("textures/entity/primal/snake/" + name + ".png");
	}

	static Identifier coat(SnakeColour colour, boolean young) {
		return (young ? YOUNG_COATS : COATS).get(colour);
	}

	static Identifier marks(boolean young) {
		return young ? YOUNG_MARKS : MARKS;
	}

	static Identifier shed(boolean young) {
		return young ? YOUNG_SHED : SHED;
	}

	static int tint(int dye) {
		return DyeColor.byId(dye).getTextureDiffuseColor();
	}

	@Override
	public void submit(CreatureRenderState<LogSnake> state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		this.model = state.isBaby ? this.young : this.grown;
		super.submit(state, poseStack, collector, camera);
	}

	@Override
	protected Identifier texture(LogSnake snake) {
		return coat(snake.colour(), snake.isBaby());
	}

	/** Its marks, and its old skin. */
	private static final class Over extends RenderLayer<CreatureRenderState<LogSnake>, LogSnakeModel> {
		Over(RenderLayerParent<CreatureRenderState<LogSnake>, LogSnakeModel> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, CreatureRenderState<LogSnake> state, float yRot, float xRot) {
			LogSnake snake = state.entity;
			if (snake == null || state.isInvisible) {
				return;
			}
			if (snake.marks() >= 0) {
				coloredCutoutModelCopyLayerRender(this.getParentModel(), marks(state.isBaby), poseStack, collector, light, state, tint(snake.marks()), 1);
			}
			if (snake.shedding()) {
				coloredCutoutModelCopyLayerRender(this.getParentModel(), shed(state.isBaby), poseStack, collector, light, state, NO_TINT, 2);
			}
		}
	}
}
