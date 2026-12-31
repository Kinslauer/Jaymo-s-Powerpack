package com.jaymospowers.client.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.arsenal.Riftstrider;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/** Four staggered tears in space on each shoulder, hinged to the torso through flight and landing. */
public final class RiftstriderLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	static final float WIDTH = 0.72F, DEPTH = 0.78F, ARM_LENGTH = 1.12F, ARM_INSET = 0.4F;
	public static final Identifier SKIN = JaymosPowers.id("textures/entity/riftstrider.png");
	private static final Identifier WINGS = JaymosPowers.id("textures/entity/riftstrider_wings.png");
	private static final PlayerSkin BODY = PlayerSkin.insecure(new ClientAsset.ResourceTexture(SKIN, SKIN), null, null, PlayerModelType.WIDE);
	private static final RenderStateDataKey<Float> OPEN = RenderStateDataKey.create(() -> "jaymospowers:riftstrider");
	private static final WeakHashMap<Player, Motion> MOTION = new WeakHashMap<>();
	private final ModelPart[] vanes = {vane(0, 21, 7), vane(1, 19, 7), vane(2, 16, 6), vane(3, 12, 5)};
	private final ModelPart joint = bake(CubeListBuilder.create().texOffs(0, 32).addBox(-1, -1, -1.5F, 2, 4, 6));

	private static final class Motion {
		float last;
		float open;
	}

	private RiftstriderLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
		super(parent);
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new RiftstriderLayer(avatar));
			}
		});
	}

	private static ModelPart bake(CubeListBuilder cubes) {
		MeshDefinition mesh = new MeshDefinition();
		mesh.getRoot().addOrReplaceChild("rift", cubes, PartPose.ZERO);
		return LayerDefinition.create(mesh, 64, 48).bakeRoot().getChild("rift");
	}

	private static ModelPart vane(int i, int length, int height) {
		return bake(CubeListBuilder.create().texOffs(0, i * 8).addBox(0, -height * 0.5F, -0.5F, length, height, 1));
	}

	public static void extract(Avatar entity, AvatarRenderState state) {
		state.setData(OPEN, null);
		if (!(entity instanceof Player player) || !Riftstrider.active(player) || state.isSpectator) {
			return;
		}
		state.skin = SovereignModel.extract(player, state, BODY);
		state.showCape = false;
		Motion motion = MOTION.computeIfAbsent(player, ignored -> new Motion());
		float dt = Mth.clamp(state.ageInTicks - motion.last, 0, 10);
		motion.last = state.ageInTicks;
		motion.open = Mth.clamp(motion.open + (state.isFallFlying ? dt / 7 : -dt / 10), 0, 1);
		state.setData(OPEN, motion.open);
	}

	public static void shape(Object model, Object state) {
		if (model instanceof PlayerModel body && state instanceof AvatarRenderState avatar && avatar.getData(OPEN) != null) {
			body.leftArm.xScale = body.rightArm.xScale = body.leftLeg.xScale = body.rightLeg.xScale = WIDTH;
			body.leftArm.zScale = body.rightArm.zScale = body.leftLeg.zScale = body.rightLeg.zScale = DEPTH;
			body.leftArm.yScale = body.rightArm.yScale = ARM_LENGTH;
			body.leftArm.x -= ARM_INSET;
			body.rightArm.x += ARM_INSET;
		}
	}

	@Override
	public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yaw, float pitch) {
		Float open = state.getData(OPEN);
		if (open == null || state.isInvisible) {
			return;
		}
		PlayerModel parent = getParentModel();
		if (SovereignModel.submit(parent, pose, collector, state, open)) return;
		pose.pushPose();
		parent.root().translateAndRotate(pose);
		parent.body.translateAndRotate(pose);
		var cutout = RenderTypes.entityCutout(WINGS);
		for (int side = -1; side <= 1; side += 2) {
			pose.pushPose();
			pose.translate(side * 2 / 16.0F, 1 / 16.0F, 3 / 16.0F);
			collector.submitModelPart(joint, pose, cutout, light, OverlayTexture.NO_OVERLAY, null);
			for (int i = 0; i < vanes.length; i++) {
				float t = Mth.clamp(open * 1.18F - i * 0.06F, 0, 1);
				t = t * t * (3 - 2 * t);
				float angle = Mth.lerp(t, 65 + i * 10, -42 + i * 25);
				pose.pushPose();
				pose.translate(0, 0, i * 1.1F / 16);
				pose.rotateDegrees(Axis.ZP, side * angle);
				pose.rotateDegrees(Axis.YP, side > 0 ? -10.313F : -169.687F);
				collector.submitModelPart(vanes[i], pose, cutout, light, OverlayTexture.NO_OVERLAY, null);
				pose.popPose();
			}
			pose.popPose();
		}
		pose.popPose();
	}
}
