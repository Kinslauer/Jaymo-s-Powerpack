package com.jaymoskingdoms.client.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.primal.DreamcatcherBlock;
import com.jaymoskingdoms.primal.DreamcatcherEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Primal's dreamcatcher on Primal's own model (MIT, see licenses/primal-MIT.txt), swaying faster in the wind of rain and storm. */
final class DreamcatcherRenderer implements BlockEntityRenderer<DreamcatcherEntity, DreamcatcherRenderer.State> {
	static final ModelLayerLocation LAYER = new ModelLayerLocation(JaymosKingdoms.id("dreamcatcher"), "main");
	private static final Identifier SKIN = JaymosKingdoms.id("textures/entity/primal/dreamcatcher.png");
	/** How far off the wall it hangs, and how far from there to the block's middle when it hangs from the ceiling (blocks). */
	private static final float OFF_WALL = 0.175F / 16.0F, TO_MIDDLE = 7.075F / 16.0F;

	private final Shape shape;

	DreamcatcherRenderer(BlockEntityRendererProvider.Context context) {
		this.shape = new Shape(context.bakeLayer(LAYER));
	}

	static final class State extends BlockEntityRenderState {
		@Nullable DreamcatcherEntity catcher;
		Direction facing = Direction.NORTH;
		boolean hanging;
		float age, sway;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(DreamcatcherEntity catcher, State state, float partialTicks, Vec3 camera,
		ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
		BlockEntityRenderer.super.extractRenderState(catcher, state, partialTicks, camera, breakProgress);
		BlockState block = catcher.getBlockState();
		state.catcher = catcher;
		state.facing = block.getValue(DreamcatcherBlock.FACING);
		state.hanging = block.getValue(DreamcatcherBlock.HANGING);
		state.age = catcher.age + partialTicks;
		Level level = catcher.getLevel();
		BlockPos over = catcher.getBlockPos().above();
		state.sway = level == null || !level.canSeeSky(over) ? 1.0F : level.isThundering() ? 4.0F : level.isRaining() ? 2.0F : 1.0F;
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		poseStack.pushPose();
		poseStack.translate(0.5F, 1.5F, 0.5F);
		// (the model hangs on its north side)
		poseStack.rotateDegrees(Axis.YP, 180.0F - state.facing.toYRot());
		poseStack.translate(0.0F, 0.0F, state.hanging ? TO_MIDDLE : OFF_WALL);
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		collector.submitModel(this.shape, state, poseStack, RenderTypes.entityCutout(SKIN), state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
		poseStack.popPose();
	}

	private static final class Shape extends Model<State> {
		private final ModelPart rope;
		private final KeyframeAnimation idle, shake, strike;

		Shape(ModelPart root) {
			super(root, RenderTypes::entityCutout);
			this.rope = root.getChild("catcher").getChild("antler").getChild("rope");
			this.idle = DreamcatcherAnims.IDLE.bake(root);
			this.shake = DreamcatcherAnims.SHAKE.bake(root);
			this.strike = DreamcatcherAnims.ATTACK.bake(root);
		}

		@Override
		public void setupAnim(State state) {
			super.setupAnim(state);
			this.rope.visible = state.hanging;
			if (state.catcher != null) {
				this.shake.apply(state.catcher.shake, state.age, state.catcher.shakePace);
				this.idle.apply(state.catcher.idle, state.age, state.sway);
				this.strike.apply(state.catcher.strike, state.age);
			}
		}
	}

	static LayerDefinition layer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition catcher = mesh.getRoot().addOrReplaceChild("catcher", CubeListBuilder.create(), PartPose.offset(0.0F, 20.0F, -7.075F));
		PartDefinition antler = catcher.addOrReplaceChild("antler", CubeListBuilder.create().texOffs(24, 12).addBox(0.0F, 6.0F, -1.0F, 6.0F, 5.0F, 2.0F)
			.texOffs(0, 0).addBox(-6.0F, -4.0F, -1.0F, 12.0F, 10.0F, 2.0F)
			.texOffs(0, 12).addBox(-6.0F, -6.0F, 0.0F, 12.0F, 12.0F, 0.0F), PartPose.ZERO);
		antler.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(24, 12).addBox(9.0F, -8.0F, -1.0F, 6.0F, 5.0F, 2.0F),
			PartPose.offsetAndRotation(9.0F, -14.0F, 0.0F, 0.0F, 0.0F, -3.1416F));
		antler.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(0, 0).addBox(3.0F, -12.0F, -1.0F, 12.0F, 10.0F, 2.0F),
			PartPose.offsetAndRotation(9.0F, -8.0F, 0.0F, 0.0F, 0.0F, -3.1416F));
		PartDefinition rope = antler.addOrReplaceChild("rope", CubeListBuilder.create(), PartPose.offset(0.0F, -12.0F, 0.0F));
		rope.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(31, 19).addBox(1.0F, -12.0F, 1.0F, 3.0F, 6.0F, 0.0F),
			PartPose.offsetAndRotation(2.5F, -6.0F, -1.0F, 0.0F, 0.0F, -3.1416F));
		catcher.addOrReplaceChild("string", CubeListBuilder.create().texOffs(0, 24).addBox(-4.5F, 0.0F, 0.0F, 9.0F, 16.0F, 0.0F),
			PartPose.offset(0.0F, 6.0F, 0.0F));
		return LayerDefinition.create(mesh, 64, 64);
	}
}
