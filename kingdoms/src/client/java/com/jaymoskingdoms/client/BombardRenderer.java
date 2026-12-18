package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Bombard;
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
 * A bombard, our own model in the field cannon's timber and iron ({@code cannon.png}): a short, fat, eight-sided iron
 * barrel bound in hoops, its mouth flared, on trunnions in a heavy timber bed with two wheels and a trail to the ground.
 * The barrel lies at the bombard's lay and jumps back a little when it fires; loaded, a ball shows in its mouth. It goes
 * up part by part as it's built (stakes alone at first). About 50 boxes, one draw call.
 */
public final class BombardRenderer extends EntityRenderer<Bombard, BombardRenderer.State> {
	/** The trunnions' height (pixels down from the top, the ground at 24), the wheels' radius, the kick back on firing. */
	private static final float PIVOT_Y = 24.0F - (float) (Bombard.TRUNNION * 16.0), WHEEL = 6.0F, KICK = 2.5F, KICK_TICKS = 6.0F;
	private static final int[] IRON = {0, 0}, TIMBER = {0, 64}, BAND = {80, 64};
	private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/cannon.png");

	public static final class State extends EntityRenderState {
		float yaw;
		float lay;
		int built;
		boolean loaded;
		float kick;
	}

	private static Model model;

	public BombardRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 1.0F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(Bombard entity, float partialTicks) {
		return entity.getBoundingBox().inflate(1.0, 0.5, 1.0);
	}

	@Override
	public void extractRenderState(Bombard entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.yaw = entity.getYRot(partialTicks);
		state.lay = entity.lay();
		state.built = entity.built();
		state.loaded = entity.ready();
		float t = entity.sinceLoosed + partialTicks;
		state.kick = t < KICK_TICKS ? 1.0F - t / KICK_TICKS : 0.0F;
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

	/** A regular octagon of apothem {@code p} along z from {@code z0} for {@code len}, about the barrel's line. */
	private static void octagon(PartDefinition parent, String name, int[] sheet, float p, float z0, float len) {
		float q = p * 0.41421356F;
		parent.addOrReplaceChild(name + "_h", cube(sheet, -p, -q, z0, p * 2.0F, q * 2.0F, len), PartPose.ZERO);
		parent.addOrReplaceChild(name + "_v", cube(sheet, -q, -p, z0, q * 2.0F, p * 2.0F, len), PartPose.ZERO);
		parent.addOrReplaceChild(name + "_a", cube(sheet, -q, -p, z0, q * 2.0F, p * 2.0F, len), PartPose.rotation(0.0F, 0.0F, Mth.PI / 4.0F));
		parent.addOrReplaceChild(name + "_b", cube(sheet, -q, -p, z0, q * 2.0F, p * 2.0F, len), PartPose.rotation(0.0F, 0.0F, -Mth.PI / 4.0F));
	}

	/** Each stage of building is its own group; z forward, y down, the ground at y 24, the trunnions at {@link #PIVOT_Y}. */
	static LayerDefinition build() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition stakes = root.addOrReplaceChild("stakes", CubeListBuilder.create(), PartPose.ZERO);
		for (int sx = -1; sx <= 1; sx += 2) {
			for (int sz = -1; sz <= 1; sz += 2) {
				stakes.addOrReplaceChild("stake_" + (sx + 1) + (sz + 1), cube(BAND, sx * 11.0F - 1.0F, 16.0F, sz * 16.0F - 1.0F, 2.0F, 8.0F, 2.0F), PartPose.ZERO);
			}
		}
		PartDefinition[] stage = new PartDefinition[Bombard.PARTS_DRAWN];
		for (int i = 0; i < stage.length; i++) {
			stage[i] = root.addOrReplaceChild("stage_" + i, CubeListBuilder.create(), PartPose.ZERO);
		}
		// 0: the bed, two heavy cheeks the barrel's trunnions rest in, transoms between them, and the trail to the ground
		for (int side = -1; side <= 1; side += 2) {
			String s = side < 0 ? "l" : "r";
			float x = side < 0 ? -8.5F : 5.0F;
			stage[0].addOrReplaceChild("cheek_" + s, cube(TIMBER, x, PIVOT_Y + 1.0F, -8.0F, 3.5F, 9.0F, 16.0F), PartPose.ZERO);
			stage[0].addOrReplaceChild("trail_" + s, cube(TIMBER, x + 0.5F, 19.0F, -22.0F, 2.5F, 4.0F, 14.0F), PartPose.ZERO);
		}
		stage[0].addOrReplaceChild("transom", cube(TIMBER, -5.0F, 17.0F, -10.0F, 10.0F, 3.0F, 3.0F), PartPose.ZERO);
		stage[0].addOrReplaceChild("transom_front", cube(TIMBER, -5.0F, 17.0F, 5.0F, 10.0F, 3.0F, 3.0F), PartPose.ZERO);
		stage[0].addOrReplaceChild("trail_end", cube(TIMBER, -5.5F, 21.0F, -23.0F, 11.0F, 3.0F, 3.0F), PartPose.ZERO);
		// 1: the axle and two spoked wheels
		stage[1].addOrReplaceChild("axle", cube(BAND, -12.0F, 24.0F - WHEEL - 1.0F, -1.0F, 24.0F, 2.0F, 2.0F), PartPose.ZERO);
		for (int side = -1; side <= 1; side += 2) {
			PartDefinition wheel = stage[1].addOrReplaceChild("wheel_" + (side < 0 ? "l" : "r"), CubeListBuilder.create(),
				PartPose.offset(side * 11.0F, 24.0F - WHEEL, 0.0F));
			for (int i = 0; i < 4; i++) {
				wheel.addOrReplaceChild("slab_" + i, cube(TIMBER, -1.0F, -WHEEL, -2.4F, 2.0F, WHEEL * 2.0F, 4.8F), PartPose.rotation(i * Mth.PI / 4.0F, 0.0F, 0.0F));
			}
			wheel.addOrReplaceChild("hub", cube(IRON, -1.6F, -1.8F, -1.8F, 3.2F, 3.6F, 3.6F), PartPose.ZERO);
		}
		// 2: the breech, with its trunnions and the knob behind
		PartDefinition breech = stage[2].addOrReplaceChild("barrel", CubeListBuilder.create(), PartPose.offset(0.0F, PIVOT_Y, 0.0F));
		octagon(breech, "breech", IRON, 4.6F, -9.0F, 11.0F);
		breech.addOrReplaceChild("trunnion", cube(IRON, -8.0F, -1.5F, -1.5F, 16.0F, 3.0F, 3.0F), PartPose.ZERO);
		breech.addOrReplaceChild("knob", cube(IRON, -1.5F, -1.5F, -11.0F, 3.0F, 3.0F, 2.0F), PartPose.ZERO);
		// 3: the chase and the flared mouth
		PartDefinition chase = stage[3].addOrReplaceChild("barrel", CubeListBuilder.create(), PartPose.offset(0.0F, PIVOT_Y, 0.0F));
		octagon(chase, "chase", IRON, 4.0F, 2.0F, 15.0F);
		octagon(chase, "mouth", IRON, 4.8F, 17.0F, 3.8F);
		// 4: the hoops that bind it, and the touch hole's pan
		PartDefinition hoops = stage[4].addOrReplaceChild("barrel", CubeListBuilder.create(), PartPose.offset(0.0F, PIVOT_Y, 0.0F));
		float[] ring = {-7.5F, -3.0F, 1.5F, 6.0F, 10.5F, 15.0F};
		float[] size = {5.0F, 5.0F, 5.0F, 4.4F, 4.4F, 4.4F};
		for (int i = 0; i < ring.length; i++) {
			octagon(hoops, "hoop_" + i, BAND, size[i], ring[i], 1.4F);
		}
		hoops.addOrReplaceChild("pan", cube(BAND, -1.0F, -5.6F, -6.0F, 2.0F, 1.0F, 2.5F), PartPose.ZERO);
		// the ball in its mouth, loaded
		PartDefinition ball = root.addOrReplaceChild("ball", CubeListBuilder.create(), PartPose.offset(0.0F, PIVOT_Y, 0.0F));
		ball.addOrReplaceChild("shot", cube(IRON, -2.5F, -2.5F, 17.0F, 5.0F, 5.0F, 3.5F), PartPose.ZERO);
		return LayerDefinition.create(mesh, 128, 128);
	}

	static final class Model extends EntityModel<State> {
		private final ModelPart stakes, ball;
		private final ModelPart[] stages, barrel;

		Model(ModelPart root) {
			super(root);
			this.stakes = root.getChild("stakes");
			this.stages = new ModelPart[Bombard.PARTS_DRAWN];
			for (int i = 0; i < this.stages.length; i++) {
				this.stages[i] = root.getChild("stage_" + i);
			}
			this.barrel = new ModelPart[] {this.stages[2].getChild("barrel"), this.stages[3].getChild("barrel"), this.stages[4].getChild("barrel")};
			this.ball = root.getChild("ball");
		}

		@Override
		public void setupAnim(State state) {
			super.setupAnim(state);
			this.stakes.visible = state.built == 0;
			for (int i = 0; i < this.stages.length; i++) {
				this.stages[i].visible = state.built > i;
			}
			// the barrel laid to its mark (up is positive), and jumping back along its own line as it fires
			float raise = state.lay * Mth.DEG_TO_RAD;
			float back = state.kick * KICK;
			for (ModelPart part : this.barrel) {
				part.xRot = raise;
				part.z = -back * Mth.cos(raise);
				part.y = PIVOT_Y + back * Mth.sin(raise);
			}
			this.ball.visible = state.loaded && state.built >= Bombard.PARTS_DRAWN;
			this.ball.xRot = raise;
		}
	}
}
