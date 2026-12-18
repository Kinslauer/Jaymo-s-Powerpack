package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.BoltThrower;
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
 * A bolt thrower, our own model in the field cannon's timber and iron ({@code cannon.png}): a long stock on a two-wheeled
 * carriage with a trail to the ground behind, two bow arms out from its head, iron fittings, and the bowstring between
 * the arms' tips. Winched, the arms bend back and the string comes back with them; loaded, a bolt lies in the channel;
 * loosed, the arms snap forward. It goes up part by part as it's built (stakes alone at first). About 25 boxes, one draw
 * call; the string's two pieces are placed each frame.
 */
public final class BoltThrowerRenderer extends EntityRenderer<BoltThrower, BoltThrowerRenderer.State> {
	/** The arms' bend back (radians) slack and fully drawn, and how far back (pixels) the string's middle comes drawn. */
	private static final float SLACK = 0.12F, DRAWN = 0.55F, PULL = 12.0F;
	/** Where the arms meet the stock (pixels: across, down, forward), and their length. */
	private static final float PIVOT_X = 2.5F, PIVOT_Y = 10.0F, PIVOT_Z = 14.0F, ARM = 15.0F;
	private static final int[] IRON = {0, 0}, TIMBER = {0, 64}, BAND = {80, 64};
	private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/cannon.png");

	public static final class State extends EntityRenderState {
		float yaw;
		int built;
		float draw;
		boolean loaded;
	}

	private static Model model;

	public BoltThrowerRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.9F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(BoltThrower entity, float partialTicks) {
		return entity.getBoundingBox().inflate(1.0, 0.5, 1.0);
	}

	@Override
	public void extractRenderState(BoltThrower entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.yaw = entity.getYRot(partialTicks);
		state.built = entity.built();
		state.loaded = entity.loaded();
		float drawn = Math.min(1.0F, (float) entity.step() / BoltThrower.WINCHES);
		float t = entity.sinceLoosed + partialTicks;
		state.draw = t < BoltThrower.SNAP_TICKS ? Math.max(drawn, 1.0F - t / BoltThrower.SNAP_TICKS) : drawn;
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
				stakes.addOrReplaceChild("stake_" + (sx + 1) + (sz + 1), cube(BAND, sx * 10.0F - 1.0F, 16.0F, sz * 16.0F - 1.0F, 2.0F, 8.0F, 2.0F), PartPose.ZERO);
			}
		}
		PartDefinition[] stage = new PartDefinition[BoltThrower.PARTS_DRAWN];
		for (int i = 0; i < stage.length; i++) {
			stage[i] = root.addOrReplaceChild("stage_" + i, CubeListBuilder.create(), PartPose.ZERO);
		}
		// 0: the stock, the cheeks it rests in, and the trail down to the ground behind
		stage[0].addOrReplaceChild("stock", CubeListBuilder.create().texOffs(TIMBER[0], TIMBER[1]).addBox(-2.5F, 10.0F, -22.0F, 5.0F, 4.0F, 19.0F)
			.addBox(-2.5F, 10.0F, -3.0F, 5.0F, 4.0F, 19.0F), PartPose.ZERO);
		stage[0].addOrReplaceChild("cheek_l", cube(TIMBER, -6.0F, 12.0F, -6.0F, 2.0F, 6.0F, 12.0F), PartPose.ZERO);
		stage[0].addOrReplaceChild("cheek_r", cube(TIMBER, 4.0F, 12.0F, -6.0F, 2.0F, 6.0F, 12.0F), PartPose.ZERO);
		stage[0].addOrReplaceChild("trail", cube(TIMBER, -1.5F, 14.0F, -22.0F, 3.0F, 10.0F, 3.0F), PartPose.ZERO);
		// 1: the axle and its two wheels
		stage[1].addOrReplaceChild("axle", cube(BAND, -10.0F, 17.0F, -1.0F, 20.0F, 2.0F, 2.0F), PartPose.ZERO);
		stage[1].addOrReplaceChild("wheel_l", cube(TIMBER, -10.0F, 12.0F, -6.0F, 2.0F, 12.0F, 12.0F), PartPose.ZERO);
		stage[1].addOrReplaceChild("wheel_r", cube(TIMBER, 8.0F, 12.0F, -6.0F, 2.0F, 12.0F, 12.0F), PartPose.ZERO);
		// 2: the bow arms, pivoting at the stock's head
		stage[2].addOrReplaceChild("arm_l", cube(TIMBER, -ARM, -1.5F, -1.0F, ARM, 3.0F, 2.0F), PartPose.offset(-PIVOT_X, PIVOT_Y, PIVOT_Z));
		stage[2].addOrReplaceChild("arm_r", cube(TIMBER, 0.0F, -1.5F, -1.0F, ARM, 3.0F, 2.0F), PartPose.offset(PIVOT_X, PIVOT_Y, PIVOT_Z));
		// 3: the iron at the arms' roots, the channel's lining, and the trigger
		stage[3].addOrReplaceChild("head_iron", cube(IRON, -4.0F, 8.0F, 12.0F, 8.0F, 5.0F, 4.0F), PartPose.ZERO);
		stage[3].addOrReplaceChild("channel", cube(BAND, -1.0F, 9.5F, -18.0F, 2.0F, 0.5F, 30.0F), PartPose.ZERO);
		stage[3].addOrReplaceChild("trigger", cube(IRON, -1.0F, 14.0F, -18.0F, 2.0F, 3.0F, 2.0F), PartPose.ZERO);
		// 4: the string, a piece from each tip to the middle, stretched each frame
		stage[4].addOrReplaceChild("string_l", cube(BAND, -0.4F, -0.4F, 0.0F, 0.8F, 0.8F, 1.0F), PartPose.ZERO);
		stage[4].addOrReplaceChild("string_r", cube(BAND, -0.4F, -0.4F, 0.0F, 0.8F, 0.8F, 1.0F), PartPose.ZERO);
		// the bolt in the channel, its head forward
		PartDefinition bolt = root.addOrReplaceChild("bolt", cube(TIMBER, -0.75F, -1.5F, 0.0F, 1.5F, 1.5F, 24.0F), PartPose.ZERO);
		bolt.addOrReplaceChild("bolt_head", cube(IRON, -1.25F, -2.0F, 24.0F, 2.5F, 2.5F, 4.0F), PartPose.ZERO);
		return LayerDefinition.create(mesh, 128, 128);
	}

	static final class Model extends EntityModel<State> {
		private final ModelPart stakes, armL, armR, stringL, stringR, bolt;
		private final ModelPart[] stages;

		Model(ModelPart root) {
			super(root);
			this.stakes = root.getChild("stakes");
			this.stages = new ModelPart[BoltThrower.PARTS_DRAWN];
			for (int i = 0; i < this.stages.length; i++) {
				this.stages[i] = root.getChild("stage_" + i);
			}
			this.armL = this.stages[2].getChild("arm_l");
			this.armR = this.stages[2].getChild("arm_r");
			this.stringL = this.stages[4].getChild("string_l");
			this.stringR = this.stages[4].getChild("string_r");
			this.bolt = root.getChild("bolt");
		}

		@Override
		public void setupAnim(State state) {
			super.setupAnim(state);
			this.stakes.visible = state.built == 0;
			for (int i = 0; i < this.stages.length; i++) {
				this.stages[i].visible = state.built > i;
			}
			float bend = Mth.lerp(state.draw, SLACK, DRAWN);
			// the left arm's tip swings back (to -z) as it turns one way, the right's the other
			this.armL.yRot = -bend;
			this.armR.yRot = bend;
			float tipX = PIVOT_X + ARM * Mth.cos(bend), tipZ = PIVOT_Z - ARM * Mth.sin(bend);
			float nockZ = tipZ - PULL * state.draw;
			this.string(this.stringL, -tipX, tipZ, nockZ);
			this.string(this.stringR, tipX, tipZ, nockZ);
			this.bolt.visible = state.loaded && state.built >= BoltThrower.PARTS_DRAWN;
			this.bolt.x = 0.0F;
			this.bolt.y = PIVOT_Y;
			this.bolt.z = nockZ;
		}

		/** A piece of string from the tip at ({@code x}, {@code z}) to the middle, drawn back to {@code nockZ}. */
		private void string(ModelPart piece, float x, float z, float nockZ) {
			float dx = -x, dz = nockZ - z;
			piece.x = x;
			piece.y = PIVOT_Y;
			piece.z = z;
			piece.yRot = (float) Mth.atan2(dx, dz);
			piece.zScale = Math.max(0.01F, Mth.sqrt(dx * dx + dz * dz));
		}
	}
}
