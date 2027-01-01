package com.jaymospowers.client.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.power.web.model.SymbioteSuitRenderer;
import com.jaymospowers.power.web.WebSymbiote;
import com.jaymospowers.power.web.WebSymbioteState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/**
 * The suit in first person: the hand you see is sleeved in it too (swollen with Living Armor), the same models as
 * {@link WebSymbioteLayer}, drawn over the arm the game just drew.
 */
public final class WebSymbioteHand {
	private static final Identifier TEXTURE = JaymosPowers.id("textures/entity/web_symbiote_suit.png");
	private static PlayerModel suitWide, suitSlim, bulkWide, bulkSlim;

	private WebSymbioteHand() {
	}

	private static PlayerModel model(float inflate, boolean slim) {
		return new PlayerModel(LayerDefinition.create(PlayerModel.createMesh(new CubeDeformation(inflate), slim), 64, 64).bakeRoot(), slim);
	}

	/** After the first-person arm: if you wear the suit, its sleeve over it. */
	public static void render(PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart arm, PlayerModel source) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		boolean armor = WebSymbiote.bulked(player);
		if (!armor && !WebSymbiote.suitShown(player)) {
			return;
		}
		if (!armor && com.jaymospowers.costume.Costume.symbioteShape(player)) {
			// the suit is the costume's shape: its sleeve is drawn instead (CostumeClient.renderHand)
			return;
		}
		if (suitWide == null) {
			suitWide = model(0.12F, false);
			suitSlim = model(0.12F, true);
			// thinner than the third-person bulk, or it fills the screen
			bulkWide = model(0.35F, false);
			bulkSlim = model(0.35F, true);
		}
		boolean rightArm = arm == source.rightArm;
		// (your arm as it's drawn: MCA's villager arm, when it draws your hand, is wide whatever your skin)
		boolean slim = com.jaymospowers.client.BodyFit.slimHand(player, arm, rightArm);
		boolean intermediary = WebSymbiote.armored(player) && !armor;
		com.jaymospowers.power.web.WebSymbioteStrain strain = com.jaymospowers.power.web.WebSymbioteStrains.of(player);
		float age = player.tickCount + Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		// (drawn in the arm's own space, so it has to be taken to the arm first: the vanilla sleeve below carries its own pose)
		poseStack.pushPose();
		arm.translateAndRotate(poseStack);
		boolean drewPorted = SymbioteSuitRenderer.submitFirstPersonArm(poseStack, collector, light, strain,
			com.jaymospowers.power.web.AllBlack.worn(player), intermediary, armor, rightArm, age);
		poseStack.popPose();
		if (drewPorted) {
			return;
		}
		PlayerModel suit = armor ? slim ? bulkSlim : bulkWide : slim ? suitSlim : suitWide;
		ModelPart sleeve = rightArm ? suit.rightArm : suit.leftArm;
		sleeve.loadPose(arm.storePose());
		sleeve.visible = true;
		// (in its strain's colours: WebStrainLook)
		collector.submitModelPart(sleeve, poseStack, RenderTypes.entityCutout(WebStrainLook.texture(TEXTURE, strain)),
			light, OverlayTexture.NO_OVERLAY, null);
	}
}
