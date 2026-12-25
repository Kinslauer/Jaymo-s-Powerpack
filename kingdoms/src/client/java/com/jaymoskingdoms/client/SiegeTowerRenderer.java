package com.jaymoskingdoms.client;

import com.jaymoskingdoms.SiegeTower;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/**
 * A siege tower, our own model in the field cannon's timber and iron ({@code cannon.png}): four corner posts six blocks
 * high on sills with four wheels, floors and cross braces, plank skins on its front and sides (its back open, with a
 * rope ladder up the inside), and a platform on top with a low rail on three sides. It goes up part by part as it's
 * built (stakes alone at first).
 */
public final class SiegeTowerRenderer extends EntityRenderer<SiegeTower, SiegeTowerRenderer.State> {
	/** Half its width and its height (pixels), the wheels' radius. */
	private static final float HALF = SiegeTower.WIDTH * 8.0F, WHEEL = 4.0F;
	private static final int[] IRON = {0, 0}, TIMBER = {0, 64}, BAND = {80, 64};
	private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/cannon.png");

	public static final class State extends EntityRenderState {
		float yaw;
		int built;
	}

	/** The tower's model and the great tower's, each built once. */
	private static Model model, greatModel;

	/** Its height (blocks). */
	private final float height;

	public SiegeTowerRenderer(EntityRendererProvider.Context context) {
		this(context, SiegeTower.HEIGHT);
	}

	private SiegeTowerRenderer(EntityRendererProvider.Context context, float height) {
		super(context);
		this.height = height;
		this.shadowRadius = 1.6F;
	}

	/** (walled-city pick s1) The great tower: the same, taller. */
	public static SiegeTowerRenderer great(EntityRendererProvider.Context context) {
		return new SiegeTowerRenderer(context, SiegeTower.GREAT_HEIGHT);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(SiegeTower entity, float partialTicks) {
		return entity.getBoundingBox().inflate(0.5, 0.5, 0.5);
	}

	@Override
	public void extractRenderState(SiegeTower entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.yaw = entity.getYRot(partialTicks);
		state.built = entity.built();
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		boolean great = this.height > SiegeTower.HEIGHT;
		if (great ? greatModel == null : model == null) {
			Model built = new Model(build(this.height).bakeRoot());
			if (great) {
				greatModel = built;
			} else {
				model = built;
			}
		}
		Model drawn = great ? greatModel : model;
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.YP, -state.yaw);
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		poseStack.translate(0.0F, -1.5F, 0.0F);
		collector.submitModel(drawn, state, poseStack, RenderTypes.entityCutout(TEXTURE), state.lightCoords, OverlayTexture.NO_OVERLAY, -1, null,
			state.outlineColor);
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}

	private static CubeListBuilder cube(int[] sheet, float x, float y, float z, float w, float h, float d) {
		return CubeListBuilder.create().texOffs(sheet[0], sheet[1]).addBox(x, y, z, w, h, d);
	}

	/** Each stage of building is its own group; z forward, y down, the ground at y 24. */
	static LayerDefinition build(float height) {
		float top = 24.0F - height * 16.0F;
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		float h = HALF - 1.5F, tall = 24.0F - top;
		PartDefinition stakes = root.addOrReplaceChild("stakes", CubeListBuilder.create(), PartPose.ZERO);
		for (int sx = -1; sx <= 1; sx += 2) {
			for (int sz = -1; sz <= 1; sz += 2) {
				stakes.addOrReplaceChild("stake_" + (sx + 1) + (sz + 1), cube(BAND, sx * h - 1.0F, 16.0F, sz * h - 1.0F, 2.0F, 8.0F, 2.0F), PartPose.ZERO);
			}
		}
		PartDefinition[] stage = new PartDefinition[SiegeTower.PARTS_DRAWN];
		for (int i = 0; i < stage.length; i++) {
			stage[i] = root.addOrReplaceChild("stage_" + i, CubeListBuilder.create(), PartPose.ZERO);
		}
		// 0: four corner posts on two sills
		for (int sx = -1; sx <= 1; sx += 2) {
			String s = sx < 0 ? "l" : "r";
			for (int sz = -1; sz <= 1; sz += 2) {
				stage[0].addOrReplaceChild("post_" + s + (sz < 0 ? "b" : "f"), cube(TIMBER, sx * h - 1.5F, top, sz * h - 1.5F, 3.0F, tall - 3.0F, 3.0F), PartPose.ZERO);
			}
			stage[0].addOrReplaceChild("sill_" + s, cube(TIMBER, sx * h - 2.0F, 18.0F, -HALF, 4.0F, 3.0F, HALF * 2.0F), PartPose.ZERO);
		}
		// 1: two floors between, and a cross brace on each side
		for (int f = 1; f <= 2; f++) {
			float y = 24.0F - tall * f / 3.0F;
			for (int sz = -1; sz <= 1; sz += 2) {
				stage[1].addOrReplaceChild("floor_" + f + (sz < 0 ? "b" : "f"), cube(TIMBER, -h, y, sz * h - 1.0F, h * 2.0F, 2.0F, 2.0F), PartPose.ZERO);
			}
			for (int sx = -1; sx <= 1; sx += 2) {
				stage[1].addOrReplaceChild("joist_" + f + (sx < 0 ? "l" : "r"), cube(TIMBER, sx * h - 1.0F, y, -h, 2.0F, 2.0F, h * 2.0F), PartPose.ZERO);
			}
		}
		float brace = (float) Math.sqrt(h * h * 4.0F + tall * tall / 9.0F);
		float lean = (float) Math.atan2(h * 2.0F, tall / 3.0F);
		for (int sx = -1; sx <= 1; sx += 2) {
			for (int f = 0; f < 3; f++) {
				float y = 24.0F - tall * f / 3.0F;
				stage[1].addOrReplaceChild("brace_" + f + (sx < 0 ? "l" : "r"), cube(TIMBER, -1.0F, -brace, -1.0F, 2.0F, brace, 2.0F),
					PartPose.offsetAndRotation(sx * (h + 1.6F), y, (f % 2 == 0 ? -h : h), (f % 2 == 0 ? lean : -lean), 0.0F, 0.0F));
			}
		}
		// 2: the lower skin, planks on the front and both sides up to the second floor
		float midY = 24.0F - tall * 2.0F / 3.0F;
		stage[2].addOrReplaceChild("front_low", cube(TIMBER, -h, midY, h + 1.0F, h * 2.0F, 24.0F - midY - 3.0F, 1.5F), PartPose.ZERO);
		for (int sx = -1; sx <= 1; sx += 2) {
			stage[2].addOrReplaceChild("side_low_" + (sx < 0 ? "l" : "r"), cube(TIMBER, sx < 0 ? -h - 2.5F : h + 1.0F, midY, -h, 1.5F, 24.0F - midY - 3.0F, h * 2.0F),
				PartPose.ZERO);
		}
		// 3: the upper skin, to the platform, with a gap at the front's top to step out through
		stage[3].addOrReplaceChild("front_high", cube(TIMBER, -h, top + 14.0F, h + 1.0F, h * 2.0F, midY - top - 14.0F, 1.5F), PartPose.ZERO);
		for (int sx = -1; sx <= 1; sx += 2) {
			stage[3].addOrReplaceChild("side_high_" + (sx < 0 ? "l" : "r"), cube(TIMBER, sx < 0 ? -h - 2.5F : h + 1.0F, top, -h, 1.5F, midY - top, h * 2.0F),
				PartPose.ZERO);
		}
		// 4: the platform on top, and a low rail on its back and sides
		stage[4].addOrReplaceChild("platform", cube(TIMBER, -HALF, top, -HALF, HALF * 2.0F, 2.0F, HALF * 2.0F), PartPose.ZERO);
		stage[4].addOrReplaceChild("rail_b", cube(TIMBER, -HALF, top - 8.0F, -HALF, HALF * 2.0F, 2.0F, 2.0F), PartPose.ZERO);
		for (int sx = -1; sx <= 1; sx += 2) {
			String s = sx < 0 ? "l" : "r";
			stage[4].addOrReplaceChild("rail_" + s, cube(TIMBER, sx < 0 ? -HALF : HALF - 2.0F, top - 8.0F, -HALF, 2.0F, 2.0F, HALF * 2.0F), PartPose.ZERO);
			for (int sz = -1; sz <= 1; sz += 2) {
				stage[4].addOrReplaceChild("upright_" + s + (sz < 0 ? "b" : "f"), cube(TIMBER, sx < 0 ? -HALF : HALF - 2.0F, top - 8.0F,
					sz < 0 ? -HALF : HALF - 2.0F, 2.0F, 8.0F, 2.0F), PartPose.ZERO);
			}
		}
		// 5: the rope ladder up the open back, from the ground to the platform
		for (int sx = -1; sx <= 1; sx += 2) {
			stage[5].addOrReplaceChild("rope_" + (sx < 0 ? "l" : "r"), cube(BAND, sx * 5.0F - 0.5F, top + 2.0F, -h + 2.0F, 1.0F, tall - 2.0F, 1.0F), PartPose.ZERO);
		}
		for (int r = 0; r < (int) (tall / 6.0F); r++) {
			stage[5].addOrReplaceChild("step_" + r, cube(TIMBER, -5.5F, 24.0F - 4.0F - r * 6.0F, -h + 1.5F, 11.0F, 1.0F, 2.0F), PartPose.ZERO);
		}
		// 6: four wheels on iron hubs, and iron plates on the front's foot
		for (int sx = -1; sx <= 1; sx += 2) {
			for (int sz = -1; sz <= 1; sz += 2) {
				PartDefinition wheel = stage[6].addOrReplaceChild("wheel_" + (sx < 0 ? "l" : "r") + (sz < 0 ? "b" : "f"), CubeListBuilder.create(),
					PartPose.offset(sx * (HALF + 1.5F), 24.0F - WHEEL, sz * (h - 6.0F)));
				for (int i = 0; i < 3; i++) {
					wheel.addOrReplaceChild("slab_" + i, cube(TIMBER, -1.0F, -WHEEL, -1.7F, 2.0F, WHEEL * 2.0F, 3.4F), PartPose.rotation(i * Mth.PI / 3.0F, 0.0F, 0.0F));
				}
				wheel.addOrReplaceChild("hub", cube(IRON, -1.5F, -1.2F, -1.2F, 3.0F, 2.4F, 2.4F), PartPose.ZERO);
			}
		}
		stage[6].addOrReplaceChild("plate", cube(IRON, -h, 12.0F, h + 2.5F, h * 2.0F, 8.0F, 0.5F), PartPose.ZERO);
		return LayerDefinition.create(mesh, 128, 128);
	}

	static final class Model extends EntityModel<State> {
		private final ModelPart stakes;
		private final ModelPart[] stages;

		Model(ModelPart root) {
			super(root);
			this.stakes = root.getChild("stakes");
			this.stages = new ModelPart[SiegeTower.PARTS_DRAWN];
			for (int i = 0; i < this.stages.length; i++) {
				this.stages[i] = root.getChild("stage_" + i);
			}
		}

		@Override
		public void setupAnim(State state) {
			super.setupAnim(state);
			this.stakes.visible = state.built == 0;
			for (int i = 0; i < this.stages.length; i++) {
				this.stages[i].visible = state.built > i;
			}
		}
	}
}
