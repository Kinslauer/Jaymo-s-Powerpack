package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Trebuchet;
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
 * A trebuchet, our own model in the field cannon's timber and iron ({@code cannon.png}, as the mangonel is drawn): a
 * broad base of rails and cross beams, two tall uprights braced fore and aft with the iron axle across their tops, the
 * long throwing arm with its counterweight box of stones on the short end and the sling on the long, and the winch at
 * the back. It goes up part by part as it's built (stakes alone at first, {@link Trebuchet#PARTS}). Winched, the arm comes
 * down over the back with the weight raised; loosed, the weight drops, the arm whips over the top and swings to rest.
 * Drawn in pixels of 1/16 block, the ground at 24. About 60 boxes, one draw call.
 */
public final class TrebuchetRenderer extends EntityRenderer<Trebuchet, TrebuchetRenderer.State> {
	/** The arm's angle back from upright (radians): at rest, winched right down, and at the top of its throw. */
	private static final float REST = 0.05F, COCKED = 2.3F, PEAK = -0.95F;
	/** The cannon sheet's three materials: cast iron above; timber at the lower left; the bands at the lower right. */
	private static final int[] IRON = {0, 0}, TIMBER = {0, 64}, BAND = {80, 64};
	private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/cannon.png");

	public static final class State extends EntityRenderState {
		float yaw;
		int built;
		float arm;
		int load;
	}

	private static Model model;

	public TrebuchetRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 1.8F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(Trebuchet entity, float partialTicks) {
		return entity.getBoundingBox().inflate(3.0, 3.0, 3.0);
	}

	@Override
	public void extractRenderState(Trebuchet entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.yaw = entity.getYRot(partialTicks);
		state.built = entity.built();
		state.load = entity.load();
		float t = entity.sinceLoosed + partialTicks;
		if (t < Trebuchet.THROW_TICKS) {
			float s = t / Trebuchet.THROW_TICKS;
			state.arm = Mth.lerp(s * s, COCKED, PEAK);
		} else if (t < Trebuchet.THROW_TICKS + Trebuchet.SETTLE_TICKS) {
			// it swings back and forth over the top, less each time, and comes to rest
			float s = (t - Trebuchet.THROW_TICKS) / Trebuchet.SETTLE_TICKS;
			state.arm = REST + (PEAK - REST) * (1.0F - s) * Mth.cos(s * Mth.PI * 3.0F);
		} else {
			state.arm = Mth.lerp(Math.min(1.0F, (float) entity.step() / Trebuchet.WINCHES), REST, COCKED);
		}
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		if (model == null) {
			model = new Model(build().bakeRoot());
		}
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.YP, -state.yaw);
		// the model is drawn the vanilla way up: y down, its ground at 24 pixels
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		poseStack.translate(0.0F, -1.5F, 0.0F);
		collector.submitModel(model, state, poseStack, RenderTypes.entityCutout(TEXTURE), state.lightCoords, OverlayTexture.NO_OVERLAY, -1, null,
			state.outlineColor);
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}

	// ---- the model ----------------------------------------------------------------------------------------------------

	private static CubeListBuilder cube(int[] sheet, float x, float y, float z, float w, float h, float d) {
		return CubeListBuilder.create().texOffs(sheet[0], sheet[1]).addBox(x, y, z, w, h, d);
	}

	/** A long timber in pieces short enough for the sheet: {@code n} pieces along y (if {@code alongY}) or z. */
	private static CubeListBuilder pieces(int[] sheet, float x, float y, float z, float w, float h, float d, int n, boolean alongY) {
		CubeListBuilder cubes = CubeListBuilder.create().texOffs(sheet[0], sheet[1]);
		for (int i = 0; i < n; i++) {
			if (alongY) {
				cubes.addBox(x, y + h * i / n, z, w, h / n, d);
			} else {
				cubes.addBox(x, y, z + d * i / n, w, h, d / n);
			}
		}
		return cubes;
	}

	/** Each stage of building is its own group, shown once that part is up; z forward, y down, the ground at y 24. */
	static LayerDefinition build() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition stakes = root.addOrReplaceChild("stakes", CubeListBuilder.create(), PartPose.ZERO);
		for (int sx = -1; sx <= 1; sx += 2) {
			for (int sz = -1; sz <= 1; sz += 2) {
				stakes.addOrReplaceChild("stake_" + (sx + 1) + (sz + 1), cube(BAND, sx * 20.0F - 1.0F, 14.0F, sz * 38.0F - 1.0F, 2.0F, 10.0F, 2.0F), PartPose.ZERO);
			}
		}
		PartDefinition[] stage = new PartDefinition[Trebuchet.PARTS_DRAWN];
		for (int i = 0; i < stage.length; i++) {
			stage[i] = root.addOrReplaceChild("stage_" + i, CubeListBuilder.create(), PartPose.ZERO);
		}
		// 0: the base rails; 1: the cross beams
		stage[0].addOrReplaceChild("rail_l", pieces(TIMBER, -22.0F, 19.0F, -40.0F, 4.0F, 5.0F, 80.0F, 4, false), PartPose.ZERO);
		stage[0].addOrReplaceChild("rail_r", pieces(TIMBER, 18.0F, 19.0F, -40.0F, 4.0F, 5.0F, 80.0F, 4, false), PartPose.ZERO);
		stage[1].addOrReplaceChild("beam_front", cube(TIMBER, -18.0F, 19.5F, 30.0F, 36.0F, 4.0F, 4.0F), PartPose.ZERO);
		stage[1].addOrReplaceChild("beam_mid", cube(TIMBER, -18.0F, 19.5F, -2.0F, 36.0F, 4.0F, 4.0F), PartPose.ZERO);
		stage[1].addOrReplaceChild("beam_back", cube(TIMBER, -18.0F, 19.5F, -34.0F, 36.0F, 4.0F, 4.0F), PartPose.ZERO);
		for (int side = -1; side <= 1; side += 2) {
			String s = side < 0 ? "l" : "r";
			float x = side * 12.5F;
			// 2: the uprights; 3: their braces, fore and aft, from the rails up to near their tops
			stage[2].addOrReplaceChild("upright_" + s, pieces(TIMBER, x - 2.5F, -42.0F, -2.5F, 5.0F, 62.0F, 5.0F, 2, true), PartPose.ZERO);
			stage[3].addOrReplaceChild("brace_front_" + s, pieces(TIMBER, -1.5F, -62.0F, -1.5F, 3.0F, 62.0F, 3.0F, 2, true),
				PartPose.offsetAndRotation(x, 20.0F, 26.0F, 0.45F, 0.0F, 0.0F));
			stage[3].addOrReplaceChild("brace_back_" + s, pieces(TIMBER, -1.5F, -62.0F, -1.5F, 3.0F, 62.0F, 3.0F, 2, true),
				PartPose.offsetAndRotation(x, 20.0F, -26.0F, -0.45F, 0.0F, 0.0F));
			// 4: the iron caps the axle turns in
			stage[4].addOrReplaceChild("cap_" + s, cube(BAND, x - 3.0F, -44.0F, -3.5F, 6.0F, 3.0F, 7.0F), PartPose.ZERO);
			// 9: the winch's handles
			stage[9].addOrReplaceChild("handle_" + s, cube(IRON, side * 18.5F - 1.5F, 10.0F, -37.0F, 3.0F, 8.0F, 2.0F), PartPose.ZERO);
		}
		stage[4].addOrReplaceChild("axle", cube(IRON, -17.0F, -42.0F, -2.0F, 34.0F, 4.0F, 4.0F), PartPose.ZERO);
		stage[9].addOrReplaceChild("winch", cube(TIMBER, -17.0F, 13.0F, -38.0F, 34.0F, 4.0F, 4.0F), PartPose.ZERO);

		// 5: the arm, drawn upright from the axle: 70 pixels of long arm up, 14 of short arm down
		PartDefinition arm = stage[5].addOrReplaceChild("arm", pieces(TIMBER, -2.0F, -70.0F, -2.0F, 4.0F, 84.0F, 4.0F, 3, true), PartPose.offset(0.0F, -40.0F, 0.0F));
		arm.addOrReplaceChild("arm_band", cube(BAND, -2.4F, -4.0F, -2.4F, 4.8F, 8.0F, 4.8F), PartPose.ZERO);
		// 6: the counterweight box, hung from the short end so it stays upright; 7: the stones heaped in it
		PartDefinition weight = arm.addOrReplaceChild("weight", CubeListBuilder.create(), PartPose.offset(0.0F, 14.0F, 0.0F));
		weight.addOrReplaceChild("hanger", cube(IRON, -1.0F, 0.0F, -1.0F, 2.0F, 6.0F, 2.0F), PartPose.ZERO);
		weight.addOrReplaceChild("box", cube(TIMBER, -9.0F, 6.0F, -8.0F, 18.0F, 16.0F, 16.0F), PartPose.ZERO);
		weight.addOrReplaceChild("stones", cube(IRON, -8.0F, 4.5F, -7.0F, 16.0F, 2.0F, 14.0F), PartPose.ZERO);
		// 8: the sling from the long end, its pouch, and what's in it
		PartDefinition sling = arm.addOrReplaceChild("sling", cube(BAND, -0.5F, 0.0F, -0.5F, 1.0F, 16.0F, 1.0F), PartPose.offset(0.0F, -70.0F, 0.0F));
		sling.addOrReplaceChild("pouch", cube(TIMBER, -3.0F, 16.0F, -3.0F, 6.0F, 3.0F, 6.0F), PartPose.ZERO);
		sling.addOrReplaceChild("stone", cube(IRON, -2.5F, 13.0F, -2.5F, 5.0F, 5.0F, 5.0F), PartPose.ZERO);
		sling.addOrReplaceChild("pot", cube(BAND, -2.5F, 12.5F, -2.5F, 5.0F, 5.5F, 5.0F), PartPose.ZERO);
		return LayerDefinition.create(mesh, 128, 128);
	}

	/** The trebuchet as far as it's built, its arm winched or thrown, the sling loaded or not, by the state. */
	static final class Model extends EntityModel<State> {
		private final ModelPart stakes, arm, weight, box, stones, sling, stone, pot;
		private final ModelPart[] stages;

		Model(ModelPart root) {
			super(root);
			this.stakes = root.getChild("stakes");
			this.stages = new ModelPart[Trebuchet.PARTS_DRAWN];
			for (int i = 0; i < this.stages.length; i++) {
				this.stages[i] = root.getChild("stage_" + i);
			}
			this.arm = this.stages[5].getChild("arm");
			this.weight = this.arm.getChild("weight");
			this.box = this.weight.getChild("box");
			this.stones = this.weight.getChild("stones");
			this.sling = this.arm.getChild("sling");
			this.stone = this.sling.getChild("stone");
			this.pot = this.sling.getChild("pot");
		}

		@Override
		public void setupAnim(State state) {
			super.setupAnim(state);
			this.stakes.visible = state.built == 0;
			for (int i = 0; i < this.stages.length; i++) {
				this.stages[i].visible = state.built > i;
			}
			// the arm's later parts go up with it: the box at 6, its stones at 7, the sling at 8
			this.weight.visible = state.built > 6;
			this.box.visible = state.built > 6;
			this.stones.visible = state.built > 7;
			this.sling.visible = state.built > 8;
			this.arm.xRot = state.arm;
			// the weight and the sling hang straight down whatever the arm does
			this.weight.xRot = -state.arm;
			this.sling.xRot = -state.arm;
			this.stone.visible = state.load == Trebuchet.STONE;
			this.pot.visible = state.load == Trebuchet.FIRE;
		}
	}
}
