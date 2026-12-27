package com.jaymospowers.client.power.zfighter.pod;

import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodLook;
import com.jaymospowers.power.zfighter.pod.PodModules;
import com.jaymospowers.power.zfighter.pod.PodPart;
import com.jaymospowers.power.zfighter.pod.ShipHull;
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
import org.jspecify.annotations.Nullable;

/**
 * (0.18.49, Andy) Draws a {@link PodEntity} from {@link PodModel} (or as a Dart or a Mule, {@link ShipModels}): only the pieces whose slots are filled, turned to its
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
	/**
	 * Where things are on one ship (pixels, model space: x, up, z): where each fin bends from (the engine pods' or wings' inner
	 * lower edges, the tail fin's foot), the mouths of its engine's bells, where a module sits by socket, and the canopy's hinge
	 * at its back edge (up, z).
	 */
	private record Layout(float[][] fins, float[][] bells, float[][] sockets, float hingeUp, float hingeZ) {
	}

	private static final Layout POD = new Layout(new float[][] {{-12.0F, 6.0F, 0.0F}, {12.0F, 6.0F, 0.0F}, {0.0F, 19.0F, -16.0F}}, new float[][] {{0.0F, 11.0F, -24.0F}},
		new float[][] {{15, 13, -7}, {-15, 13, -7}, {-5, 18, -9}, {15, 13, 7}, {-15, 13, 7}, {-5, 18, -15}}, 24.0F, -2.0F);
	private static final Layout DART = new Layout(new float[][] {{-9.0F, 11.0F, -11.0F}, {9.0F, 11.0F, -11.0F}, {0.0F, 21.0F, -20.0F}}, new float[][] {{0.0F, 13.0F, -32.0F}},
		new float[][] {{7.5F, 16, -4}, {-7.5F, 16, -4}, {7.5F, 16, 7}, {-7.5F, 16, 7}, {7.5F, 16, 18}, {-7.5F, 16, 18}}, 21.0F, -5.0F);
	private static final Layout MULE = new Layout(new float[][] {{-7.0F, 9.0F, -30.0F}, {7.0F, 9.0F, -30.0F}, {0.0F, 17.0F, -19.0F}},
		new float[][] {{15.0F, 14.5F, -55.0F}, {-15.0F, 14.5F, -55.0F}},
		new float[][] {{15, 23, -44}, {-15, 23, -44}, {15, 23, -30}, {-15, 23, -30}, {0, 17, -36}, {0, 17, -28}}, 23.0F, 30.0F);
	/** Where a Mule's load rides on its back: over the crates, or on the bare deck, and how far back (pixels: up, z). */
	private static final float LOAD_CRATES = 28.0F, LOAD_DECK = 17.0F, LOAD_Z = -2.0F;
	private static final String[] FINS = {"fin_l", "fin_r", "fin_b"};
	private static final String[] PLATES = {"plate_f", "plate_r", "plate_b", "plate_l"};
	private static final String[] GASHES = {"gash_f", "gash_r", "gash_b", "gash_l"};
	private static final String[] CRATES = {"crate_0", "crate_1", "crate_2", "crate_3"};
	/** The pieces of a whole ship, the glass last. */
	private static final String[] WHOLE = {"keel", "fin_l", "fin_r", "fin_b", "bell", "tank", "plate_f", "plate_r", "plate_b", "plate_l", "mast", "canopy"};

	/** The sides of a drop pod, and which way each falls open: about x ({@code true}) or z, and its sign (y is down in model space). */
	private static final String[] SIDES = {"door_f", "door_b", "door_r", "door_l"};
	private static final float[][] FALLS = {{-1.0F, 0.0F}, {1.0F, 0.0F}, {0.0F, 1.0F}, {0.0F, -1.0F}};

	public static class State extends EntityRenderState {
		/** Whose craft it is, when it isn't a player's; and how far a drop pod's sides are down. */
		PodLook look = PodLook.OWN;
		float sides;
		ShipHull hull = ShipHull.POD;
		/** A Mule's: which crates are aboard (a bit for each), and what rides on its back (or null). */
		int crates;
		@Nullable ShipHull load;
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
		if (entity.look() != PodLook.OWN) {
			// (wings, tusks, sides lying open and the fire under it)
			return entity.getBoundingBox().inflate(3.0);
		}
		// the engine pods, wings, nose and thruster reach past its box
		return entity.hull() == ShipHull.POD ? entity.getBoundingBox().inflate(1.2) : entity.getBoundingBox().inflate(2.6);
	}

	@Override
	public void extractRenderState(PodEntity entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.look = entity.look();
		state.sides = entity.sides(partialTicks);
		state.hull = entity.hull();
		state.crates = 0;
		state.load = state.hull.hauls ? entity.onBack() : null;
		for (int row = 0; state.hull.hauls && row < CRATES.length; row++) {
			state.crates |= entity.crate(row) ? 1 << row : 0;
		}
		state.yaw = entity.getYRot(partialTicks);
		state.pitch = entity.getXRot(partialTicks);
		state.bank = entity.bank(partialTicks);
		state.fire = entity.fire(partialTicks);
		state.time = entity.tickCount + partialTicks;
		state.filled = entity.filled();
		state.damaged = entity.damagedMask();
		state.finished = entity.finished();
		state.grade = entity.grade();
		state.modules = new String[Math.min(entity.sockets(), POD.sockets().length)];
		for (int socket = 0; socket < state.modules.length; socket++) {
			PodModules.Kind kind = entity.moduleAt(socket);
			state.modules[socket] = kind == null || kind == PodModules.Kind.LEGS ? null : "mod_" + kind.key;
		}
		state.open = entity.canopyOpen(partialTicks) * OPEN;
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		if (state.look != PodLook.OWN) {
			craft(state, poseStack, collector);
			super.submit(state, poseStack, collector, camera);
			return;
		}
		poseStack.pushPose();
		Layout at = layout(state.hull);
		ShipModels.Ship ship = model(state.hull);
		float size = state.hull.drawn;
		PodLean.pod(poseStack, state.hull, state.yaw, state.pitch, state.bank);
		if (state.fire > 0.0F && (state.filled & PodPart.BELL.bit(0)) != 0) {
			for (float[] bell : at.bells()) {
				poseStack.pushPose();
				poseStack.translate(bell[0] * size / 16.0F, bell[1] * size / 16.0F, bell[2] * size / 16.0F);
				ShipEngine.flame(collector, poseStack, state.fire, state.time);
				poseStack.popPose();
			}
		}
		poseStack.scale(-size, -size, size);
		RenderType solid = RenderTypes.entityCutout(ship.texture());
		RenderType glass = RenderTypes.entityTranslucent(ship.texture());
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
				float[] root = at.fins()[i];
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
				poseStack.translate(0.0F, -at.hingeUp() / 16.0F, at.hingeZ() / 16.0F);
				poseStack.rotateDegrees(Axis.XP, state.open);
				poseStack.translate(0.0F, at.hingeUp() / 16.0F, -at.hingeZ() / 16.0F);
			}
			draw(collector, poseStack, state, (state.damaged & PodPart.CANOPY.bit(0)) != 0 ? "canopy_low" : "canopy", glass);
			poseStack.popPose();
		}
		if ((state.filled & PodPart.KEEL.bit(0)) != 0) {
			for (int socket = 0; socket < state.modules.length; socket++) {
				if (state.modules[socket] != null) {
					float[] foot = at.sockets()[socket];
					poseStack.pushPose();
					poseStack.translate(foot[0] / 16.0F, -foot[1] / 16.0F, foot[2] / 16.0F);
					poseStack.scale(1.0F / size, 1.0F / size, 1.0F / size);
					piece(collector, poseStack, PodModel.part(state.modules[socket]), RenderTypes.entityCutout(PodModel.TEXTURE), state.lightCoords);
					poseStack.popPose();
				}
			}
		}
		if ((state.filled & PodPart.MAST.bit(0)) != 0) {
			draw(collector, poseStack, state, "mast", solid);
			if (state.finished) {
				// (0.18.51) the beacon lamp lights once a hammer has finished the pod
				piece(collector, poseStack, ship.part("mast_lit"), solid, LightCoordsUtil.FULL_BRIGHT);
			}
		}
		for (int row = 0; row < CRATES.length; row++) {
			if ((state.crates & 1 << row) != 0) {
				draw(collector, poseStack, state, CRATES[row], solid);
			}
		}
		if (state.load != null) {
			poseStack.pushPose();
			poseStack.translate(0.0F, -(state.crates != 0 ? LOAD_CRATES : LOAD_DECK) / 16.0F, LOAD_Z / 16.0F);
			whole(collector, poseStack, state.load, state.lightCoords);
			poseStack.popPose();
		}
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}

	/** Somebody else's craft ({@link PodLook}): nose, lean and fire as it flies, or a drop pod on its thrusters with its sides up or down. */
	private static void craft(State state, PoseStack poseStack, SubmitNodeCollector collector) {
		PodLook look = state.look;
		ShipModels.Ship ship = ShipModels.of(look.model);
		float size = look.drawn, middle = look.height * 0.45F;
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.YP, -state.yaw);
		poseStack.translate(0.0F, middle, 0.0F);
		poseStack.rotateDegrees(Axis.XP, state.pitch);
		poseStack.rotateDegrees(Axis.ZP, -state.bank);
		poseStack.translate(0.0F, -middle, 0.0F);
		if (state.fire > 0.0F) {
			for (int i = 0; i < (look.drops() ? 4 : 1); i++) {
				poseStack.pushPose();
				if (look.drops()) {
					// straight down out of each of the four
					float out = look.fireUp * size / 16.0F;
					poseStack.translate(i % 2 == 0 ? out : -out, 0.1F, i < 2 ? out : -out);
					poseStack.rotateDegrees(Axis.XP, -90.0F);
				} else {
					poseStack.translate(0.0F, look.fireUp * size / 16.0F, look.fireBack * size / 16.0F);
				}
				ShipEngine.flame(collector, poseStack, state.fire, state.time + i * 5.0F);
				poseStack.popPose();
			}
		}
		poseStack.scale(-size, -size, size);
		RenderType solid = RenderTypes.entityCutout(ship.texture()), glass = RenderTypes.entityTranslucent(ship.texture());
		if (look == PodLook.OUTRIDER) {
			for (String name : WHOLE) {
				tinted(collector, poseStack, ship.part(name), name.equals("canopy") ? glass : solid, state.lightCoords, look.tint);
			}
		} else {
			tinted(collector, poseStack, ship.part("hull"), solid, state.lightCoords, look.tint);
			tinted(collector, poseStack, ship.part("glow"), solid, LightCoordsUtil.FULL_BRIGHT, look.tint);
			if (look == PodLook.CUTTER) {
				// its lamps turn about, red and blue
				boolean red = (int) (state.time / 5.0F) % 2 == 0;
				tinted(collector, poseStack, ship.part("siren_l"), solid, red ? LightCoordsUtil.FULL_BRIGHT : state.lightCoords, look.tint);
				tinted(collector, poseStack, ship.part("siren_r"), solid, red ? state.lightCoords : LightCoordsUtil.FULL_BRIGHT, look.tint);
			}
			for (int i = 0; look.drops() && i < SIDES.length; i++) {
				// each about its foot, out and down onto the ground
				float up = -PodLook.HINGE_UP / 16.0F, out = look.fireBack / 16.0F, x = FALLS[i][1] * out, z = -FALLS[i][0] * out, fall = PodLook.FALLS * state.sides;
				poseStack.pushPose();
				poseStack.translate(x, up, z);
				poseStack.rotateDegrees(Axis.XP, FALLS[i][0] * fall);
				poseStack.rotateDegrees(Axis.ZP, FALLS[i][1] * fall);
				poseStack.translate(-x, -up, -z);
				tinted(collector, poseStack, ship.part(SIDES[i]), solid, state.lightCoords, look.tint);
				poseStack.popPose();
			}
		}
		poseStack.popPose();
	}

	private static void tinted(SubmitNodeCollector collector, PoseStack poseStack, @Nullable ModelPart part, RenderType type, int light, int tint) {
		if (part != null) {
			collector.submitModelPart(part, poseStack, type, light, OverlayTexture.NO_OVERLAY, null, tint);
		}
	}

	/** A whole ship as cargo: every piece of it, none of them moving. */
	private static void whole(SubmitNodeCollector collector, PoseStack poseStack, ShipHull hull, int light) {
		ShipModels.Ship ship = model(hull);
		poseStack.scale(hull.drawn, hull.drawn, hull.drawn);
		RenderType solid = RenderTypes.entityCutout(ship.texture());
		for (String name : WHOLE) {
			piece(collector, poseStack, ship.part(name), name.equals("canopy") ? RenderTypes.entityTranslucent(ship.texture()) : solid, light);
		}
	}

	static ShipModels.Ship model(ShipHull hull) {
		return hull == ShipHull.POD ? PodModel.whole() : ShipModels.of(hull.key);
	}

	private static Layout layout(ShipHull hull) {
		return switch (hull) {
			// (a ship of blocks is never drawn as one of these)
			case POD, WAYFARER -> POD;
			case DART -> DART;
			case MULE -> MULE;
		};
	}

	private static void draw(SubmitNodeCollector collector, PoseStack poseStack, State state, String name, RenderType type) {
		piece(collector, poseStack, model(state.hull).part(name), type, state.lightCoords);
	}

	private static void piece(SubmitNodeCollector collector, PoseStack poseStack, @Nullable ModelPart part, RenderType type, int light) {
		if (part != null) {
			collector.submitModelPart(part, poseStack, type, light, OverlayTexture.NO_OVERLAY, null);
		}
	}
}
