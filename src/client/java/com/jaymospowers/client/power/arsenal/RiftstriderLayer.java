package com.jaymospowers.client.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.arsenal.ArsenalCannons;
import com.jaymospowers.power.arsenal.Riftstrider;
import com.mojang.blaze3d.vertex.PoseStack;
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

/** Jointed Enderman-void wings hinged to the torso through flight and landing, handing off to Sovereign forms when awakened. */
public final class RiftstriderLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	static final float WIDTH = 0.72F, DEPTH = 0.78F, ARM_LENGTH = 1.12F, ARM_INSET = 0.4F;
	public static final Identifier SKIN = JaymosPowers.id("textures/entity/riftstrider.png");
	private static final Identifier WINGS = JaymosPowers.id("textures/entity/riftstrider_wings.png");
	private static final PlayerSkin BODY = PlayerSkin.insecure(new ClientAsset.ResourceTexture(SKIN, SKIN), null, null, PlayerModelType.WIDE);
	private static final RenderStateDataKey<Float> OPEN = RenderStateDataKey.create(() -> "jaymospowers:riftstrider");
	private static final RenderStateDataKey<Boolean> PUSH = RenderStateDataKey.create(() -> "jaymospowers:riftstrider_push");
	private static final WeakHashMap<Player, Motion> MOTION = new WeakHashMap<>();
	private final ModelPart joint = bake(CubeListBuilder.create().texOffs(0, 32).addBox(-1, -1, -1.5F, 2, 4, 3));

	private static final class Motion {
		float last;
		float open;
		/** Whether they came out through the gate, and so go back into it. Chosen as they start to open. */
		boolean push;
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
		// They swing out to glide, and come out through the gate to cast.
		boolean out = state.isFallFlying || player.level().getGameTime() < player.getAttachedOrElse(ArsenalCannons.WINGS_CAST, 0L);
		if (out && motion.open == 0) motion.push = !state.isFallFlying;
		motion.open = Mth.clamp(motion.open + (out ? dt / (motion.push ? 10 : 7) : -dt / 10), 0, 1);
		state.setData(PUSH, motion.push);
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
		boolean low = LowEndMode.on(), push = Boolean.TRUE.equals(state.getData(PUSH));
		if (SovereignModel.submit(parent, pose, collector, state, open, push, low)) return;
		pose.pushPose();
		parent.root().translateAndRotate(pose);
		parent.body.translateAndRotate(pose);
		var cutout = RenderTypes.entityCutout(WINGS);
		for (int side = -1; side <= 1; side += 2) {
			pose.pushPose();
			pose.translate(side * 2 / 16.0F, 1 / 16.0F, 3 / 16.0F);
			collector.submitModelPart(joint, pose, cutout, light, OverlayTexture.NO_OVERLAY, null);
			pose.popPose();
		}
		var now = new ArsenalWings.Moment(open, push, state.ageInTicks, 0, low);
		ArsenalWings.submitPair(pose, collector, WINGS, ArsenalWings.RIFT_ATLAS, ArsenalWings.RIFTSTRIDER, now, open < 1 ? ArsenalWings.Limbs.of(parent) : null, false, RiftPortals.FULL_BRIGHT);
		ArsenalWings.submitGate(pose, collector, WINGS, ArsenalWings.RIFT_ATLAS, now, false, RiftPortals.FULL_BRIGHT);
		pose.popPose();
	}
}
