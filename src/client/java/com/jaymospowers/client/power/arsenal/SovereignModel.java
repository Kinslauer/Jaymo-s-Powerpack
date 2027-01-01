package com.jaymospowers.client.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.arsenal.ArsenalCannons;
import com.jaymospowers.power.arsenal.Riftstrider;
import com.jaymospowers.power.arsenal.SovereignVolley;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/** Infernal and Void carry one jointed pair of portal wings. Convergence unfolds three layered pairs. */
public final class SovereignModel {
	private static final RenderStateDataKey<Integer> FORM = RenderStateDataKey.create(() -> "jaymospowers:sovereign");
	private static final RenderStateDataKey<Float> CAST = RenderStateDataKey.create(() -> "jaymospowers:sovereign_cast");
	private static final PlayerSkin[] SKINS = {skin("void"), skin("infernal"), skin("convergence")};
	private static final Identifier[][] FRAMES = {frames("void"), frames("infernal"), frames("convergence")};

	private static final ModelPart JAW = bake(CubeListBuilder.create().texOffs(0, 52).addBox(-3.5F, -1, -4.5F, 7, 1, 6)
		.texOffs(32, 52).addBox(-3, -2, -4.3F, 1, 1, 1)
		.texOffs(32, 52).addBox(2, -2, -4.3F, 1, 1, 1));
	private static final ModelPart OBSIDIAN = armor(false);
	private static final ModelPart FURNACE = armor(true);

	// The four double-sided flame sheets share an animated strip above the circlet.
	private static final ModelPart CROWN = bake(CubeListBuilder.create()
		.texOffs(0, 38).addBox(-4.5F, -8, -4.5F, 9, 2, 9)
		.texOffs(40, 54).addBox(-5, -14, -5, 10, 8, 0)
		.texOffs(40, 54).addBox(-5, -14, 5, 10, 8, 0)
		.texOffs(40, 44).addBox(-5, -14, -5, 0, 8, 10)
		.texOffs(40, 44).addBox(5, -14, -5, 0, 8, 10));
	private static final ModelPart CHESTPLATE = bake(CubeListBuilder.create()
		.texOffs(62, 0).addBox(-4.5F, 0, -3.5F, 9, 8, 7)
		.texOffs(64, 16).addBox(-5, 0.5F, -4, 10, 3, 8)
		.texOffs(64, 28).addBox(-4, 7.5F, -3, 8, 3, 6)
		.texOffs(64, 38).addBox(-3.5F, 10, -2.5F, 7, 2, 5)
		.texOffs(64, 46).addBox(-2.5F, 0.25F, 3, 5, 5, 3));
	private static final ModelPart PAULDRON = bake(CubeListBuilder.create()
		.texOffs(94, 0).addBox(-3.5F, -3, -4, 9, 4, 8)
		.texOffs(100, 13).addBox(-2.5F, 0.75F, -3.5F, 7, 3, 7)
		.texOffs(100, 24).addBox(-2, 4, -3, 5, 5, 6)
		.texOffs(100, 36).addBox(-2.5F, -4, -3, 7, 1, 6));
	private static final ModelPart LEGGING = bake(CubeListBuilder.create()
		.texOffs(64, 46).addBox(-2.5F, 0, -2.5F, 5, 5, 5)
		.texOffs(84, 46).addBox(-2.5F, 5, -3.5F, 5, 2, 6)
		.texOffs(106, 46).addBox(-2.5F, 7, -3, 5, 3, 6)
		.texOffs(64, 16).addBox(-2.5F, 10, -4, 5, 2, 7));

	private SovereignModel() {}

	private static PlayerSkin skin(String name) {
		Identifier path = JaymosPowers.id("textures/entity/sovereign_" + name + ".png");
		return PlayerSkin.insecure(new ClientAsset.ResourceTexture(path, path), null, null, PlayerModelType.WIDE);
	}

	private static Identifier[] frames(String name) {
		Identifier[] ids = new Identifier[4];
		for (int i = 0; i < ids.length; i++) {
			ids[i] = JaymosPowers.id("textures/entity/sovereign_" + name + "_" + i + ".png");
		}
		return ids;
	}

	private static ModelPart bake(CubeListBuilder cubes) {
		MeshDefinition mesh = new MeshDefinition();
		mesh.getRoot().addOrReplaceChild("gate", cubes, PartPose.ZERO);
		return LayerDefinition.create(mesh, 128, 64).bakeRoot().getChild("gate");
	}

	private static ModelPart armor(boolean hot) {
		var boxes = CubeListBuilder.create().texOffs(0, 38).addBox(1, 0, 1.5F, 2, 5, 3)
			.texOffs(22, 38).addBox(2.5F, 1, -3.6F, 2, 7, 2)
			.texOffs(32, 39).addBox(0, 1, -3.2F, 3, 1, 2)
			.texOffs(32, 39).addBox(0, 7, -3.2F, 3, 1, 2);
		if (hot) {
			boxes.texOffs(0, 42).addBox(3, -2, -3, 6, 4, 6)
				.texOffs(26, 41).addBox(4, 1, -2.5F, 4, 3, 5);
		} else {
			boxes.texOffs(0, 43).addBox(3.5F, -1.6F, -2.5F, 4, 1, 5)
				.texOffs(24, 40).addBox(7, -0.8F, -2, 1, 4, 4);
		}
		return bake(boxes);
	}

	public static Identifier hand(Player player, Identifier base) {
		int form = Riftstrider.sovereign(player);
		return form == Riftstrider.NONE ? base : SKINS[form - 1].body().texturePath();
	}

	static PlayerSkin extract(Player player, AvatarRenderState state, PlayerSkin base) {
		int form = Riftstrider.sovereign(player);
		state.setData(FORM, form);
		if (form == Riftstrider.NONE) return base;
		long elapsed = player.level().getGameTime() + SovereignVolley.RECOVERY - player.getAttachedOrElse(ArsenalCannons.WING_READY, 0L);
		float cast = elapsed >= 0 && elapsed < 14 ? Mth.sin(elapsed * Mth.PI / 14) : 0;
		state.setData(CAST, Math.max(cast, Mth.sin(state.swingAnimation * Mth.PI)));
		return SKINS[form - 1];
	}

	static boolean submit(PlayerModel parent, PoseStack pose, SubmitNodeCollector collector, AvatarRenderState state, float open) {
		Integer form = state.getData(FORM);
		if (form == null || form == Riftstrider.NONE) return false;
		float cast = state.getData(CAST);
		boolean low = LowEndMode.on();
		boolean joined = form == Riftstrider.CONVERGENCE;
		boolean endSky = !low && form != Riftstrider.INFERNAL;
		int frame = low ? 0 : ((int) (state.ageInTicks / 3) & 3);
		pose.pushPose();
		parent.root().translateAndRotate(pose);
		Identifier texture = FRAMES[form - 1][frame];
		if (joined) SovereignWindows.limbs(parent, pose, collector, texture, endSky);
		pose.pushPose();
		parent.head.translateAndRotate(pose);
		if (joined && parent.head.visible && !parent.head.skipDraw) draw(CROWN, pose, collector, texture);
		pose.translate(0, cast * 1.8F / 16, 0);
		pose.rotateDegrees(Axis.XP, cast * 17);
		draw(JAW, pose, collector, texture);
		pose.popPose();
		parent.body.translateAndRotate(pose);
		if (joined) draw(CHESTPLATE, pose, collector, texture);
		if (endSky) SovereignWindows.chest(pose, collector, joined);
		if (!joined) {
			boolean hot = form == Riftstrider.INFERNAL;
			for (int side = -1; side <= 1; side += 2) {
				pose.pushPose();
				if (side < 0) pose.scale(-1, 1, 1);
				if (!hot) pose.translate(0, Mth.sin(state.ageInTicks * 0.1F) * 0.014F, 0);
				draw(hot ? FURNACE : OBSIDIAN, pose, collector, texture);
				pose.popPose();
			}
			ArsenalWings.submitPair(pose, collector, texture, ArsenalWings.SOVEREIGN_ATLAS,
				ArsenalWings.SOVEREIGN_SINGLE, open, state.ageInTicks, cast, endSky, low, RiftPortals.FULL_BRIGHT);
		} else {
			for (int i = 0; i < ArsenalWings.CONVERGENCE.length; i++) {
				float pairOpen = Mth.clamp(open * 1.2F - i * 0.1F, 0.0F, 1.0F);
				ArsenalWings.submitPair(pose, collector, texture, ArsenalWings.SOVEREIGN_ATLAS,
					ArsenalWings.CONVERGENCE[i], pairOpen, state.ageInTicks, cast, endSky, low, RiftPortals.FULL_BRIGHT);
			}
		}
		ArsenalWings.submitGate(pose, collector, texture, ArsenalWings.SOVEREIGN_ATLAS, ArsenalWings.GATE_RADIUS,
			joined ? ArsenalWings.HIGH_GATE : ArsenalWings.GATE, open, state.ageInTicks, endSky, low, RiftPortals.FULL_BRIGHT);
		pose.popPose();
		return true;
	}

	static void plate(boolean arm, PoseStack pose, SubmitNodeCollector collector, Identifier texture) {
		draw(arm ? PAULDRON : LEGGING, pose, collector, texture);
	}

	private static void draw(ModelPart part, PoseStack pose, SubmitNodeCollector collector, Identifier texture) {
		collector.submitModelPart(part, pose, RenderTypes.entityCutout(texture), RiftPortals.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, null);
	}
}
