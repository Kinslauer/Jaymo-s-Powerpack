package com.jaymospowers.client.power.zfighter.pod;

import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodModules;
import com.jaymospowers.power.zfighter.pod.PodPart;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.AABB;

/**
 * (0.18.49, Andy) Draws a {@link PodEntity} from {@link PodModel}: only the pieces whose slots are filled, turned to its
 * heading, tilted and leaning as it flies ({@link PodLean}). A damaged fin is drawn bent out {@link #BEND} degrees about its foot, a damaged canopy as its lower step only,
 * a damaged plate with its dark gash. (0.18.51) A finished pod's beacon lamp is drawn full bright, and each mend grade adds a
 * brass band to the keel's corner posts. (Parts are drawn by pose, not by moving the shared model parts, since the draw is
 * queued and made later.)
 */
public class PodRenderer extends EntityRenderer<PodEntity, PodRenderer.State> {
	/** How far a damaged fin is bent (degrees): an engine pod droops on its strut, the tail fin leans over. */
	static final float BEND = 35.0F;
	/** How far the canopy tilts open (degrees) as someone gets in or out ({@code PodEntity.canopyOpen}). */
	static final float OPEN = 50.0F;
	/** The canopy's hinge at its back edge, behind the pilot's head (pixels, model space: up, z). */
	static final float HINGE_UP = 24.0F, HINGE_Z = -2.0F;
	/** Where each fin bends from (pixels, model space: x, up, z): the engine pods' inner lower edges, the tail fin's foot. */
	private static final float[][] FIN_ROOTS = {{-12.0F, 6.0F, 0.0F}, {12.0F, 6.0F, 0.0F}, {0.0F, 19.0F, -16.0F}};
	/** The mouth of the engine's bell (pixels: up, z), where its fire comes out. */
	private static final float BELL_UP = 11.0F, BELL_Z = -24.0F;
	private static final String[] FINS = {"fin_l", "fin_r", "fin_b"};
	private static final String[] PLATES = {"plate_f", "plate_r", "plate_b", "plate_l"};
	/** Where a module sits (pixels, model space: x, up, z), by socket: on top of the engine pods, then either side of the tail fin. */
	private static final float[][] SOCKETS = {{15, 13, -7}, {-15, 13, -7}, {-5, 18, -9}, {15, 13, 7}, {-15, 13, 7}, {-5, 18, -15}};
	private static final String[] GASHES = {"gash_f", "gash_r", "gash_b", "gash_l"};

	public static class State extends EntityRenderState {
		float yaw;
		/** Its nose down, and its left side down (degrees). */
		float pitch, bank;
		/** How hard its fire burns (0 to 2), and the time, for its shaking. */
		float fire, time;
		int filled;
		int damaged;
		boolean finished;
		int grade;
		/** How far the canopy is tilted open (degrees). */
		float open;
		/** By socket: the module's part name, or null (the landing legs are the fins, so they are not drawn here). */
		String[] modules = new String[0];
	}

	public PodRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 1.1F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(PodEntity entity, float partialTicks) {
		// the engine pods, nose and thruster reach past its box
		return entity.getBoundingBox().inflate(1.2, 1.2, 1.2);
	}

	@Override
	public void extractRenderState(PodEntity entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.yaw = entity.getYRot(partialTicks);
		state.pitch = entity.getXRot(partialTicks);
		state.bank = entity.bank(partialTicks);
		state.fire = entity.fire(partialTicks);
		state.time = entity.tickCount + partialTicks;
		state.filled = entity.filled();
		state.damaged = entity.damagedMask();
		state.finished = entity.finished();
		state.grade = entity.grade();
		state.modules = new String[Math.min(entity.sockets(), SOCKETS.length)];
		for (int socket = 0; socket < state.modules.length; socket++) {
			PodModules.Kind kind = entity.moduleAt(socket);
			state.modules[socket] = kind == null || kind == PodModules.Kind.LEGS ? null : "mod_" + kind.key;
		}
		state.open = entity.canopyOpen(partialTicks) * OPEN;
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		poseStack.pushPose();
		PodLean.pod(poseStack, state.yaw, state.pitch, state.bank);
		if (state.fire > 0.0F && (state.filled & PodPart.BELL.bit(0)) != 0) {
			poseStack.pushPose();
			poseStack.translate(0.0F, BELL_UP / 16.0F, BELL_Z / 16.0F);
			ShipEngine.flame(collector, poseStack, state.fire, state.time);
			poseStack.popPose();
		}
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		RenderType solid = RenderTypes.entityCutout(PodModel.TEXTURE);
		RenderType glass = RenderTypes.entityTranslucent(PodModel.TEXTURE);
		if ((state.filled & PodPart.KEEL.bit(0)) != 0) {
			draw(collector, poseStack, state, "keel", solid);
			// (0.18.51) a band of brass on the corner posts for each grade it was mended
			for (int grade = 1; grade <= state.grade; grade++) {
				draw(collector, poseStack, state, "grade_" + grade, solid);
			}
		}
		for (int i = 0; i < FINS.length; i++) {
			int bit = PodPart.FIN.bit(i);
			if ((state.filled & bit) == 0) {
				continue;
			}
			poseStack.pushPose();
			if ((state.damaged & bit) != 0) {
				// an engine pod droops outward on its strut, the tail fin leans over on its foot (y is down in model space)
				float[] root = FIN_ROOTS[i];
				float side = i == 0 ? -1.0F : 1.0F;
				poseStack.translate(root[0] / 16.0F, -root[1] / 16.0F, root[2] / 16.0F);
				poseStack.rotateDegrees(Axis.ZP, side * BEND);
				poseStack.translate(-root[0] / 16.0F, root[1] / 16.0F, -root[2] / 16.0F);
			}
			draw(collector, poseStack, state, FINS[i], solid);
			poseStack.popPose();
		}
		if ((state.filled & PodPart.BELL.bit(0)) != 0) {
			draw(collector, poseStack, state, "bell", solid);
		}
		if ((state.filled & PodPart.TANK.bit(0)) != 0) {
			draw(collector, poseStack, state, "tank", solid);
		}
		for (int i = 0; i < PLATES.length; i++) {
			int bit = PodPart.PLATE.bit(i);
			if ((state.filled & bit) != 0) {
				draw(collector, poseStack, state, PLATES[i], solid);
				if ((state.damaged & bit) != 0) {
					draw(collector, poseStack, state, GASHES[i], solid);
				}
			}
		}
		if ((state.filled & PodPart.CANOPY.bit(0)) != 0) {
			// tilted up about its back edge while someone climbs in or out
			poseStack.pushPose();
			if (state.open > 0.0F) {
				poseStack.translate(0.0F, -HINGE_UP / 16.0F, HINGE_Z / 16.0F);
				poseStack.rotateDegrees(Axis.XP, state.open);
				poseStack.translate(0.0F, HINGE_UP / 16.0F, -HINGE_Z / 16.0F);
			}
			draw(collector, poseStack, state, (state.damaged & PodPart.CANOPY.bit(0)) != 0 ? "canopy_low" : "canopy", glass);
			poseStack.popPose();
		}
		if ((state.filled & PodPart.KEEL.bit(0)) != 0) {
			for (int socket = 0; socket < state.modules.length; socket++) {
				if (state.modules[socket] != null) {
					float[] at = SOCKETS[socket];
					poseStack.pushPose();
					poseStack.translate(at[0] / 16.0F, -at[1] / 16.0F, at[2] / 16.0F);
					draw(collector, poseStack, state, state.modules[socket], solid);
					poseStack.popPose();
				}
			}
		}
		if ((state.filled & PodPart.MAST.bit(0)) != 0) {
			draw(collector, poseStack, state, "mast", solid);
			if (state.finished) {
				// (0.18.51) the beacon lamp lights once a hammer has finished the pod
				ModelPart lamp = PodModel.part("mast_lit");
				collector.submitModelPart(lamp, poseStack, solid, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, null);
			}
		}
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}

	private static void draw(SubmitNodeCollector collector, PoseStack poseStack, State state, String name, RenderType type) {
		ModelPart part = PodModel.part(name);
		collector.submitModelPart(part, poseStack, type, state.lightCoords, OverlayTexture.NO_OVERLAY, null);
	}
}
