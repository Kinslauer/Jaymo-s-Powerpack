package com.jaymospowers.client.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.Pallbearer;
import com.jaymospowers.power.web.pall.PallBody;
import com.jaymospowers.power.web.pall.PallParts;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Draws the {@link Pallbearer}: each of {@link PallBody}'s bones where that puts it, in its plates, with the red in it lit by itself. Whoever
 * is walking it looks out from its brow, so its head isn't drawn for them in first person. Sixteen parts and as many again for the glow.
 */
public final class PallbearerRenderer extends EntityRenderer<Pallbearer, PallbearerRenderer.State> {
	static final Identifier SKIN = JaymosPowers.id("textures/entity/pallbearer.png"), GLOW = JaymosPowers.id("textures/entity/pallbearer_glow.png");
	/** However dark it is, it's never darker than this: something that big has to be seen coming. */
	private static final int LEAST_LIGHT = 4;

	public static final class State extends EntityRenderState {
		final Vector3f[] at = new Vector3f[PallBody.BONES];
		final Quaternionf[] turn = new Quaternionf[PallBody.BONES];
		float yaw, cloak;
		boolean headless;

		State() {
			for (int i = 0; i < PallBody.BONES; i++) {
				this.at[i] = new Vector3f();
				this.turn[i] = new Quaternionf();
			}
		}

		/** Keeps {@code body}'s bones as they are now. */
		void keep(PallBody body) {
			for (int i = 0; i < PallBody.BONES; i++) {
				this.at[i].set(body.at[i]);
				this.turn[i].set(body.turn[i]);
			}
			this.cloak = body.cloak;
		}
	}

	private final ModelPart[] parts = parts();

	public PallbearerRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	/** One part for each bone, its boxes where {@link PallParts} has them (the game's models are upside down, and face the other way). */
	static ModelPart[] parts() {
		ModelPart[] parts = new ModelPart[PallBody.BONES];
		for (int bone = 0; bone < parts.length; bone++) {
			CubeListBuilder cubes = CubeListBuilder.create();
			for (int[] b : PallParts.BOXES) {
				if (b[0] == bone) {
					cubes.texOffs(b[7], b[8]).addBox(b[1], -b[2] - b[5], -b[3] - b[6], b[4], b[5], b[6]);
				}
			}
			MeshDefinition mesh = new MeshDefinition();
			mesh.getRoot().addOrReplaceChild("bone", cubes, PartPose.ZERO);
			parts[bone] = LayerDefinition.create(mesh, PallParts.SHEET, PallParts.SHEET).bakeRoot();
		}
		return parts;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public boolean shouldRender(Pallbearer giant, Frustum frustum, double x, double y, double z, float partial) {
		return true;
	}

	@Override
	public void extractRenderState(Pallbearer giant, State state, float partial) {
		super.extractRenderState(giant, state, partial);
		state.yaw = giant.getYRot(partial);
		state.keep(giant.bones(giant.getPosition(partial), state.yaw, partial));
		Minecraft minecraft = Minecraft.getInstance();
		state.headless = minecraft.player != null && minecraft.player.getVehicle() == giant && minecraft.options.getCameraType().isFirstPerson();
		state.lightCoords = LightCoordsUtil.pack(Math.max(LEAST_LIGHT, LightCoordsUtil.block(state.lightCoords)), LightCoordsUtil.sky(state.lightCoords));
	}

	@Override
	public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
		draw(this.parts, state, state.headless, SKIN, GLOW, poses, collector);
	}

	/** Draws {@code parts} as {@code state} has them, in {@code skin}, with {@code glow} lit over it. */
	static void draw(ModelPart[] parts, State state, boolean headless, Identifier skin, Identifier glow, PoseStack poses, SubmitNodeCollector collector) {
		poses.pushPose();
		poses.rotate(new Quaternionf().rotateY(-state.yaw * net.minecraft.util.Mth.DEG_TO_RAD));
		for (int bone = 0; bone < parts.length; bone++) {
			if (headless && bone == PallBody.HEAD) {
				continue;
			}
			poses.pushPose();
			Vector3f at = state.at[bone];
			poses.translate(at.x * PallBody.UNIT, at.y * PallBody.UNIT, at.z * PallBody.UNIT);
			poses.rotate(state.turn[bone]);
			float size = PallBody.UNIT * 16.0F;
			poses.scale(size, bone == PallBody.CLOAK ? -size * state.cloak : -size, -size);
			collector.submitModelPart(parts[bone], poses, RenderTypes.entityCutout(skin), state.lightCoords, OverlayTexture.NO_OVERLAY, null);
			collector.submitModelPart(parts[bone], poses, RenderTypes.eyes(glow), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, null);
			poses.popPose();
		}
		poses.popPose();
	}
}
