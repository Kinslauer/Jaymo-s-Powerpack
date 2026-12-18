package com.jaymoskingdoms.client;

import com.jaymoskingdoms.ArrowCart;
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
 * An arrow cart, our own model in the field cannon's timber and iron ({@code cannon.png}): a low cart on two wheels
 * with shafts to the ground behind, and at its front a rack of twelve tubes in three rows that tilts to the cart's lay.
 * The arrows in the rack show their heads at the tubes' mouths, as many as are in it; cranked, the spring bar behind the
 * rack is drawn back. It goes up part by part as it's built (stakes alone at first). About 40 boxes, one draw call.
 */
public final class ArrowCartRenderer extends EntityRenderer<ArrowCart, ArrowCartRenderer.State> {
	/** The rack's pivot (pixels down from the top, the ground at 24), the wheels' radius, the bar's draw (pixels). */
	private static final float PIVOT_Y = 24.0F - (float) (ArrowCart.RACK_UP * 16.0), PIVOT_Z = 6.0F, WHEEL = 5.5F, DRAW = 3.0F;
	private static final int[] IRON = {0, 0}, TIMBER = {0, 64}, BAND = {80, 64};
	private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/cannon.png");

	public static final class State extends EntityRenderState {
		float yaw;
		float lay;
		int built;
		int arrows;
		boolean cranked;
	}

	private static Model model;

	public ArrowCartRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.9F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(ArrowCart entity, float partialTicks) {
		return entity.getBoundingBox().inflate(1.0, 0.5, 1.0);
	}

	@Override
	public void extractRenderState(ArrowCart entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.yaw = entity.getYRot(partialTicks);
		state.lay = entity.lay();
		state.built = entity.built();
		state.arrows = entity.arrows();
		state.cranked = entity.ready();
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		if (model == null) {
			model = new Model(build().bakeRoot());
		}
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.YP, -state.yaw);
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		poseStack.translate(0.0F, -1.5F, 0.0F);
		collector.submitModel(model, state, poseStack, RenderTypes.entityCutout(TEXTURE), state.lightCoords, OverlayTexture.NO_OVERLAY, -1, null,
			state.outlineColor);
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}

	private static CubeListBuilder cube(int[] sheet, float x, float y, float z, float w, float h, float d) {
		return CubeListBuilder.create().texOffs(sheet[0], sheet[1]).addBox(x, y, z, w, h, d);
	}

	/** Each stage of building is its own group; z forward, y down, the ground at y 24. */
	static LayerDefinition build() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition stakes = root.addOrReplaceChild("stakes", CubeListBuilder.create(), PartPose.ZERO);
		for (int sx = -1; sx <= 1; sx += 2) {
			for (int sz = -1; sz <= 1; sz += 2) {
				stakes.addOrReplaceChild("stake_" + (sx + 1) + (sz + 1), cube(BAND, sx * 10.0F - 1.0F, 16.0F, sz * 14.0F - 1.0F, 2.0F, 8.0F, 2.0F), PartPose.ZERO);
			}
		}
		PartDefinition[] stage = new PartDefinition[ArrowCart.PARTS_DRAWN];
		for (int i = 0; i < stage.length; i++) {
			stage[i] = root.addOrReplaceChild("stage_" + i, CubeListBuilder.create(), PartPose.ZERO);
		}
		// 0: the cart bed, two shafts back to the ground, and the uprights the rack swings between
		stage[0].addOrReplaceChild("bed", cube(TIMBER, -7.0F, 15.0F, -8.0F, 14.0F, 2.0F, 16.0F), PartPose.ZERO);
		for (int side = -1; side <= 1; side += 2) {
			String s = side < 0 ? "l" : "r";
			stage[0].addOrReplaceChild("shaft_" + s, cube(TIMBER, side * 4.0F - 1.0F, 17.0F, -22.0F, 2.0F, 2.0F, 14.0F), PartPose.ZERO);
			stage[0].addOrReplaceChild("upright_" + s, cube(TIMBER, side < 0 ? -8.5F : 6.5F, PIVOT_Y - 1.0F, PIVOT_Z - 1.5F, 2.0F, 15.0F - PIVOT_Y + 1.0F, 3.0F),
				PartPose.ZERO);
		}
		stage[0].addOrReplaceChild("foot", cube(TIMBER, -4.5F, 21.5F, -23.0F, 9.0F, 2.5F, 2.5F), PartPose.ZERO);
		// 1: the axle and two spoked wheels
		stage[1].addOrReplaceChild("axle", cube(BAND, -11.0F, 24.0F - WHEEL - 1.0F, -1.0F, 22.0F, 2.0F, 2.0F), PartPose.ZERO);
		for (int side = -1; side <= 1; side += 2) {
			PartDefinition wheel = stage[1].addOrReplaceChild("wheel_" + (side < 0 ? "l" : "r"), CubeListBuilder.create(),
				PartPose.offset(side * 10.0F, 24.0F - WHEEL, 0.0F));
			for (int i = 0; i < 4; i++) {
				wheel.addOrReplaceChild("slab_" + i, cube(TIMBER, -1.0F, -WHEEL, -2.2F, 2.0F, WHEEL * 2.0F, 4.4F), PartPose.rotation(i * Mth.PI / 4.0F, 0.0F, 0.0F));
			}
			wheel.addOrReplaceChild("hub", cube(IRON, -1.5F, -1.6F, -1.6F, 3.0F, 3.2F, 3.2F), PartPose.ZERO);
		}
		// 2: the rack, a block of tubes in three rows, swinging about its pivot between the uprights
		PartDefinition rack = stage[2].addOrReplaceChild("rack", CubeListBuilder.create(), PartPose.offset(0.0F, PIVOT_Y, PIVOT_Z));
		rack.addOrReplaceChild("box", cube(TIMBER, -6.5F, -4.5F, -6.0F, 13.0F, 9.0F, 12.0F), PartPose.ZERO);
		rack.addOrReplaceChild("pins", cube(IRON, -7.5F, -1.0F, -1.0F, 15.0F, 2.0F, 2.0F), PartPose.ZERO);
		// 3: the springs, a cord from each corner of the rack's back to the bar
		PartDefinition springs = stage[3].addOrReplaceChild("springs", CubeListBuilder.create(), PartPose.offset(0.0F, PIVOT_Y, PIVOT_Z));
		for (int side = -1; side <= 1; side += 2) {
			springs.addOrReplaceChild("cord_" + (side < 0 ? "l" : "r"), cube(BAND, side * 5.0F - 0.5F, -0.5F, -9.0F, 1.0F, 1.0F, 3.0F), PartPose.ZERO);
		}
		// 4: the iron bar the springs draw back, and the trigger
		PartDefinition bar = stage[4].addOrReplaceChild("bar", CubeListBuilder.create(), PartPose.offset(0.0F, PIVOT_Y, PIVOT_Z));
		bar.addOrReplaceChild("rod", cube(IRON, -6.5F, -1.0F, -9.0F, 13.0F, 2.0F, 2.0F), PartPose.ZERO);
		bar.addOrReplaceChild("trigger", cube(IRON, -1.0F, 1.0F, -9.0F, 2.0F, 3.0F, 1.5F), PartPose.ZERO);
		// the arrows' heads at the tubes' mouths, one for each arrow in the rack
		PartDefinition heads = root.addOrReplaceChild("heads", CubeListBuilder.create(), PartPose.offset(0.0F, PIVOT_Y, PIVOT_Z));
		for (int i = 0; i < ArrowCart.RACK; i++) {
			int row = i / ArrowCart.COLUMNS, col = i % ArrowCart.COLUMNS;
			heads.addOrReplaceChild("head_" + i, cube(BAND, -4.5F + col * 3.0F - 0.75F, -3.0F + row * 3.0F - 0.75F, 6.0F, 1.5F, 1.5F, 2.0F), PartPose.ZERO);
		}
		return LayerDefinition.create(mesh, 128, 128);
	}

	static final class Model extends EntityModel<State> {
		private final ModelPart stakes, rack, springs, bar, heads;
		private final ModelPart[] stages, head;

		Model(ModelPart root) {
			super(root);
			this.stakes = root.getChild("stakes");
			this.stages = new ModelPart[ArrowCart.PARTS_DRAWN];
			for (int i = 0; i < this.stages.length; i++) {
				this.stages[i] = root.getChild("stage_" + i);
			}
			this.rack = this.stages[2].getChild("rack");
			this.springs = this.stages[3].getChild("springs");
			this.bar = this.stages[4].getChild("bar");
			this.heads = root.getChild("heads");
			this.head = new ModelPart[ArrowCart.RACK];
			for (int i = 0; i < this.head.length; i++) {
				this.head[i] = this.heads.getChild("head_" + i);
			}
		}

		@Override
		public void setupAnim(State state) {
			super.setupAnim(state);
			this.stakes.visible = state.built == 0;
			for (int i = 0; i < this.stages.length; i++) {
				this.stages[i].visible = state.built > i;
			}
			// the rack and all on it tilt to the lay (up is positive)
			float raise = state.lay * Mth.DEG_TO_RAD;
			this.rack.xRot = raise;
			this.springs.xRot = raise;
			this.bar.xRot = raise;
			this.heads.xRot = raise;
			this.bar.z = PIVOT_Z - (state.cranked ? DRAW * Mth.cos(raise) : 0.0F);
			this.bar.y = PIVOT_Y + (state.cranked ? DRAW * Mth.sin(raise) : 0.0F);
			this.springs.zScale = state.cranked ? 1.0F + DRAW / 3.0F : 1.0F;
			this.heads.visible = state.built > 2;
			for (int i = 0; i < this.head.length; i++) {
				this.head[i].visible = i < state.arrows;
			}
		}
	}
}
