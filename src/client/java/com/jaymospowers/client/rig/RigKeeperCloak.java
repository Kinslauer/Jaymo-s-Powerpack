package com.jaymospowers.client.rig;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.WornPose;
import com.jaymospowers.client.backpack.BackpackClient;
import com.jaymospowers.client.baubles.WornLooks;
import com.jaymospowers.client.costume.ClothCape;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.rig.Rig;
import com.jaymospowers.rig.RigFinish;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The Gatekeeper's cowl and cloak, over a Rig in his finish ({@link RigFinish#GATEKEEPER}). The cloak hangs from the Core
 * and the cowl stands over the Helm, each let down once its piece is built and rolled up as it comes off. Raise the
 * faceplate, or take the Helm off, and the cowl drops back onto the shoulders. A worn backpack, or a cape of another kind, takes the cloak's place.
 * <p>The boxes' places in the texture are {@code tools/gen_rig_finishes.py}'s ({@code CLOAK_BOXES}).
 */
final class RigKeeperCloak {
	// ---- tuning ----
	/** How long the cloth takes to come down once its piece is built (ticks). */
	private static final float UNROLL = 8.0F;
	/** The cloak's lean at rest, the most a run lifts it, and what a crouch takes off it, as the body leans already (radians). */
	private static final float REST = 0.05F, FLARE = 1.2F, CROUCH = -0.15F;
	/** How far back the cowl is tipped by a raised faceplate (radians), and how far up that is when it drops (0-1). */
	private static final float COWL_TIP = 1.7F, COWL_DROPS = 0.45F;
	/** How long the cloak is, and how far behind the body it hangs: clear of the spine unit and the folded vanes (pixels). */
	private static final int LENGTH = 21;
	private static final float OUT = 4.4F;
	/** How fast the hem flutters in the world's wind (radians a tick). */
	private static final float FLUTTER = 0.45F;

	private static final Identifier TEXTURE = JaymosPowers.id("textures/entity/rig/gatekeeper_cloak.png");
	/** {how far the cloak is down, how far the cowl's cloth is out (0-1 each), 1 with the cowl up}; null for neither. */
	private static final RenderStateDataKey<float[]> CLOTH = RenderStateDataKey.create(() -> "jaymospowers:rig_keeper_cloak");
	private static final RenderStateDataKey<float[]> WIND = RenderStateDataKey.create(() -> "jaymospowers:rig_keeper_cloak_wind");

	private static @Nullable Cloth model;

	private RigKeeperCloak() {
	}

	/** (From {@link RigSuit#extract}, once the suit's own state is set) what shows of the cloth on {@code player} this frame. */
	static void extract(Player player, AvatarRenderState state) {
		state.setData(CLOTH, null);
		float[] ages = state.getData(RigSuit.AGES);
		Integer finish = state.getData(RigSuit.FINISH);
		if (ages == null || finish == null || finish != RigFinish.GATEKEEPER) {
			return;
		}
		float cloak = down(ages, Rig.Piece.CORE), helm = down(ages, Rig.Piece.HELM);
		if (cloak <= 0.0F && helm <= 0.0F) {
			return;
		}
		Float face = state.getData(RigSuit.FACE);
		boolean up = helm > 0.0F && (face == null || face < COWL_DROPS);
		state.setData(CLOTH, new float[] {cloak, up ? helm : cloak, up ? 1.0F : 0.0F});
		if (cloak > 0.0F) {
			state.setData(WIND, KingdomsCompat.capeInWind(player));
			state.showCape = false;
		}
	}

	/** How far a piece's cloth has come down (0-1): none till its last plate has locked. */
	private static float down(float[] ages, Rig.Piece piece) {
		return Mth.clamp((ages[piece.ordinal()] - RigSuitMesh.SPAN[piece.ordinal()]) / UNROLL, 0.0F, 1.0F);
	}

	/** (From {@link RigSuit}'s layer) draws the cloth. */
	static void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state) {
		if (state.getData(CLOTH) == null) {
			return;
		}
		if (model == null) {
			model = new Cloth(mesh().bakeRoot());
		}
		collector.submitModel(model, state, poseStack, RenderTypes.entityCutout(TEXTURE), light, OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
	}

	private static LayerDefinition mesh() {
		MeshDefinition mesh = PlayerModel.createMesh(CubeDeformation.NONE, false);
		PartDefinition root = mesh.getRoot().clearRecursively();
		PartDefinition body = root.getChild("body");
		ClothCape.chain(body, "cloak", PartPose.offset(0.0F, 0.2F, OUT), -6.0F, 12.0F, LENGTH, 0.0F, 1.0F, 0, 0);
		// what it hangs from, across the shoulders
		body.addOrReplaceChild("yoke", CubeListBuilder.create().texOffs(28, 0).addBox(-6.0F, -1.0F, 2.6F, 12, 2, 3), PartPose.ZERO);
		body.addOrReplaceChild("down", CubeListBuilder.create().texOffs(28, 6).addBox(-5.0F, -2.0F, 3.4F, 10, 4, 4), PartPose.ZERO);
		// the cowl, open at the front and below, clear of the helm's crest and ears; it tips back from the nape
		root.getChild("head").addOrReplaceChild("cowl", CubeListBuilder.create()
			.texOffs(0, 24).addBox(-6.0F, -9.8F, -10.9F, 12, 1, 11)
			.texOffs(26, 14).addBox(-4.0F, -10.7F, -10.4F, 8, 1, 9)
			.texOffs(0, 38).addBox(-6.0F, -8.8F, -10.9F, 1, 9, 11)
			.texOffs(0, 38).mirror().addBox(5.0F, -8.8F, -10.9F, 1, 9, 11).mirror(false)
			.texOffs(26, 38).addBox(-5.0F, -8.8F, -0.9F, 10, 9, 1), PartPose.offset(0.0F, 0.0F, 5.6F));
		return LayerDefinition.create(mesh, 64, 64);
	}

	/** The cloth on the wearer's own bones. It's shared by everyone in the finish, so it's posed as it's drawn. */
	private static final class Cloth extends PlayerModel {
		private final ModelPart cloak, yoke, down, cowl;

		Cloth(ModelPart root) {
			super(root, false);
			this.cloak = this.body.getChild("cloak");
			this.yoke = this.body.getChild("yoke");
			this.down = this.body.getChild("down");
			this.cowl = this.head.getChild("cowl");
		}

		@Override
		public void setupAnim(AvatarRenderState state) {
			super.setupAnim(state);
			WornPose.fit(this, state);
			float[] cloth = state.getData(CLOTH);
			boolean pack = BackpackClient.worn(state) || WornLooks.capes(state) || state.getData(CloudRegistry.CAPE) != null;
			boolean cloaked = cloth != null && cloth[0] > 0.02F && !pack, up = cloth != null && cloth[2] > 0.5F;
			this.cloak.visible = this.yoke.visible = cloaked;
			this.down.visible = cloaked && !up;
			this.cowl.visible = up && cloth[1] > 0.02F;
			if (this.cowl.visible) {
				Float face = state.getData(RigSuit.FACE);
				this.cowl.xRot = -COWL_TIP * (face == null ? 0.0F : face) - (1.0F - cloth[1]) * 0.6F;
				this.cowl.yScale = cloth[1];
			}
			if (!cloaked) {
				return;
			}
			this.cloak.xRot = REST + Mth.clamp((state.capeLean / 2.0F + state.capeFlap) * Mth.DEG_TO_RAD, 0.0F, FLARE) + (state.isCrouching ? CROUCH : 0.0F);
			this.cloak.zRot = state.capeLean2 / 2.0F * Mth.DEG_TO_RAD * 0.5F;
			this.cloak.yScale = cloth[0];
			ClothCape.pose(this.cloak, state, 1);
			float[] wind = state.getData(WIND);
			if (wind != null) {
				this.cloak.xRot += wind[0];
				this.cloak.zRot += wind[1];
				ModelPart hem = this.cloak;
				while (hem.hasChild("next")) {
					hem = hem.getChild("next");
				}
				hem.xRot += wind[2] * Mth.sin(state.ageInTicks * FLUTTER);
			}
		}
	}
}
