package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.mixin.ModelPartAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;

/**
 * The legs form's look (Andy 2026-12-10, legs pick l2): your two legs become packed nanite cubes, the same shape as your
 * legs, in the nanites' gunmetal, lit amethyst through the gaps between them, a few cubes drifting off them and back. The
 * rest of you stays as you look. The game's own legs (and any leggings and boots, pick l3) aren't drawn meanwhile: the
 * legs are hidden on every model posed for you (your skin, clothes, MCA's look), see {@link #hideLegs}. Up on the six legs
 * ({@code RigOctoClient}) the two pour up into them and are gone.
 */
public final class NaniteLegs extends RenderLayer<AvatarRenderState, PlayerModel> {
	public NaniteLegs(final RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
		super(parent);
	}

	/** On the render state: 0 your own legs, {@link #LEGS} the legs form, {@link #RISEN} up on the six legs. */
	public static final int LEGS = 1, RISEN = 2;
	/** How long the legs take to pour into cubes (from the hips down) and up into the six legs (seconds). */
	private static final float POUR = 0.4F;
	/** The gap between cubes (share of a pixel), and how far in from the outside the light inside sits (pixels). */
	private static final float GAP = 0.13F, LIGHT_IN = 0.35F;
	/** How many cubes drift off each leg at a time, how far (pixels) and how long one drift takes (seconds). */
	private static final int DRIFTERS = 5;
	private static final float DRIFT_FAR = 2.2F, DRIFT_TIME = 1.6F;

	/** Per player: what their legs were last frame (0, LEGS, RISEN) and when that last changed (seconds). */
	private static final Map<Integer, float[]> CHANGE = new HashMap<>();
	/** Leg parts hidden for a player in the legs form, to show again on the next model posed for someone else. */
	private static final Set<ModelPart> HIDDEN = Collections.newSetFromMap(new WeakHashMap<>());

	/** What this player's legs are right now, for the render state (0 when their own). */
	public static int of(final net.minecraft.world.entity.player.Player player) {
		final com.jaymospowers.power.nanite.form.NanoState nano = com.jaymospowers.power.nanite.form.NanoAttachments.get(player);
		if (!com.jaymospowers.client.power.nanite.NanoSettings.enabled || !com.jaymospowers.power.nanite.form.NanoArms.legs(player)) {
			return 0;
		}
		return nano.form() == com.jaymospowers.power.nanite.form.NanoForm.RISEN ? RISEN : LEGS;
	}

	/**
	 * After any humanoid model is posed: for a player in the legs form, its two legs aren't drawn (this layer draws theirs);
	 * for anyone else, legs this hid before are shown again.
	 */
	public static void hideLegs(final HumanoidModel<?> model, final HumanoidRenderState state) {
		final Integer legs = state instanceof FabricRenderState data ? data.getData(CloudRegistry.LEGS) : null;
		if (legs != null && legs != 0) {
			model.leftLeg.visible = false;
			model.rightLeg.visible = false;
			HIDDEN.add(model.leftLeg);
			HIDDEN.add(model.rightLeg);
		} else {
			if (HIDDEN.remove(model.leftLeg)) {
				model.leftLeg.visible = true;
			}
			if (HIDDEN.remove(model.rightLeg)) {
				model.rightLeg.visible = true;
			}
		}
	}

	@Override
	public void submit(
		final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final AvatarRenderState state, final float yRot, final float xRot
	) {
		final Integer legs = ((FabricRenderState) state).getData(CloudRegistry.LEGS);
		final int now = legs == null ? 0 : legs;
		final float seconds = state.ageInTicks / 20.0F;
		final float[] change = CHANGE.computeIfAbsent(state.id, id -> new float[] {now, -100.0F});
		if (change[0] != now) {
			change[0] = now;
			change[1] = seconds;
		}
		if (CHANGE.size() > 128) {
			CHANGE.clear();
		}
		if (now == 0 || state.isInvisible || state.isSpectator) {
			return;
		}
		final float since = seconds - change[1];
		// the legs form: they pour into cubes from the hips down; risen, they pour up into the six legs and are gone
		final float shown = now == LEGS ? Mth.clamp(since / POUR, 0.0F, 1.0F) : 1.0F - Mth.clamp(since / POUR, 0.0F, 1.0F);
		if (shown <= 0.0F) {
			return;
		}
		final PlayerModel model = this.getParentModel();
		final ModelPart[] limbs = {model.rightLeg, model.leftLeg};
		final int plates = com.jaymospowers.power.nanite.form.SuitColors.OWN_PLATES;
		final boolean glow = com.jaymospowers.client.power.nanite.NanoSettings.glow;
		final Float energyNow = ((FabricRenderState) state).getData(CloudRegistry.ENERGY);
		final float energy = Math.max(0.35F, energyNow == null ? 1.0F : energyNow);
		for (int leg = 0; leg < limbs.length; leg++) {
			final List<ModelPart.Cube> cubes = ((ModelPartAccessor) (Object) limbs[leg]).nanotech$getCubes();
			if (cubes.isEmpty()) {
				continue;
			}
			final ModelPart.Cube box = cubes.get(0);
			final int seed = state.id * 31 + leg * 7;
			poseStack.pushPose();
			model.root().translateAndRotate(poseStack);
			limbs[leg].translateAndRotate(poseStack);
			collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(com.jaymospowers.client.power.nanite.cloud.CloudDraw.WHITE),
				(pose, buffer) -> cubes(buffer, pose, box, shown, plates, light, seconds, seed));
			if (glow) {
				collector.submitCustomGeometry(poseStack, RenderTypes.lightning(),
					(pose, buffer) -> light(buffer, pose, box, shown, energy, seconds, seed));
			}
			poseStack.popPose();
		}
	}

	/** The leg's cubes: one for each pixel of its outside, down to {@code shown} of its length, and a few drifting off. */
	private static void cubes(final VertexConsumer buffer, final PoseStack.Pose pose, final ModelPart.Cube box, final float shown, final int plates,
		final int light, final float seconds, final int seed) {
		final int w = Math.round(box.maxX - box.minX), h = Math.round(box.maxY - box.minY), d = Math.round(box.maxZ - box.minZ);
		final int rows = Math.round(h * shown);
		for (int y = 0; y < rows; y++) {
			for (int x = 0; x < w; x++) {
				for (int z = 0; z < d; z++) {
					if (x != 0 && x != w - 1 && z != 0 && z != d - 1) {
						continue; // (only the outside shows)
					}
					final int hash = hash(seed, x, y, z);
					cube(buffer, pose, box.minX + x, box.minY + y, box.minZ + z, 1.0F, shade(plates, hash), light);
				}
			}
		}
		// a few cubes drifting off the leg and back, each on its own clock
		for (int k = 0; k < DRIFTERS; k++) {
			final int hash = hash(seed, k, 91, 17);
			final float t = ((seconds + (hash & 255) / 255.0F * DRIFT_TIME) % DRIFT_TIME) / DRIFT_TIME;
			final float out = Mth.sin(t * Mth.PI) * DRIFT_FAR;
			final float y = box.minY + ((hash >> 8) & 255) / 255.0F * (box.maxY - box.minY) * shown;
			final float angle = ((hash >> 16) & 255) / 255.0F * Mth.TWO_PI;
			final float cx = (box.minX + box.maxX) * 0.5F, cz = (box.minZ + box.maxZ) * 0.5F;
			final float rx = (box.maxX - box.minX) * 0.5F, rz = (box.maxZ - box.minZ) * 0.5F;
			final float size = 0.45F + ((hash >> 24) & 127) / 127.0F * 0.3F;
			cube(buffer, pose, cx + Mth.cos(angle) * (rx + out) - size * 0.5F, y + t * 1.5F, cz + Mth.sin(angle) * (rz + out) - size * 0.5F, size,
				shade(plates, hash), light);
		}
	}

	/** The amethyst light inside the leg, showing through the gaps between its cubes (dimmer as energy runs low). */
	private static void light(final VertexConsumer buffer, final PoseStack.Pose pose, final ModelPart.Cube box, final float shown, final float energy,
		final float seconds, final int seed) {
		final float pulse = 0.8F + 0.2F * Mth.sin(seconds * 2.4F + seed);
		final int color = Glow.color(0.6F * energy * pulse, 0.25F);
		final float x0 = box.minX + LIGHT_IN, x1 = box.maxX - LIGHT_IN;
		final float z0 = box.minZ + LIGHT_IN, z1 = box.maxZ - LIGHT_IN;
		final float y0 = box.minY, y1 = box.minY + (box.maxY - box.minY) * shown - LIGHT_IN;
		if (y1 <= y0) {
			return;
		}
		final org.joml.Vector3f c = pose.pose().transformPosition((x0 + x1) * 0.5F / 16.0F, (y0 + y1) * 0.5F / 16.0F, (z0 + z1) * 0.5F / 16.0F,
			new org.joml.Vector3f());
		final org.joml.Vector3f ax = pose.pose().transformDirection((x1 - x0) * 0.5F / 16.0F, 0.0F, 0.0F, new org.joml.Vector3f());
		final org.joml.Vector3f ay = pose.pose().transformDirection(0.0F, (y1 - y0) * 0.5F / 16.0F, 0.0F, new org.joml.Vector3f());
		final org.joml.Vector3f az = pose.pose().transformDirection(0.0F, 0.0F, (z1 - z0) * 0.5F / 16.0F, new org.joml.Vector3f());
		Glow.box(buffer, c.x, c.y, c.z, new float[] {ax.x, ax.y, ax.z, ay.x, ay.y, ay.z, az.x, az.y, az.z}, color);
	}

	/** One cube, {@code size} pixels across from its corner ({@code x, y, z}, pixels), less the gap. */
	private static void cube(final VertexConsumer buffer, final PoseStack.Pose pose, final float x, final float y, final float z, final float size,
		final int color, final int light) {
		final float g = GAP * 0.5F * size;
		final float x0 = (x + g) / 16.0F, x1 = (x + size - g) / 16.0F;
		final float y0 = (y + g) / 16.0F, y1 = (y + size - g) / 16.0F;
		final float z0 = (z + g) / 16.0F, z1 = (z + size - g) / 16.0F;
		face(buffer, pose, color, light, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
		face(buffer, pose, color, light, 0, 1, 0, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
		face(buffer, pose, color, light, 0, 0, -1, x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0);
		face(buffer, pose, color, light, 0, 0, 1, x1, y1, z1, x0, y1, z1, x0, y0, z1, x1, y0, z1);
		face(buffer, pose, color, light, -1, 0, 0, x0, y1, z1, x0, y1, z0, x0, y0, z0, x0, y0, z1);
		face(buffer, pose, color, light, 1, 0, 0, x1, y1, z0, x1, y1, z1, x1, y0, z1, x1, y0, z0);
	}

	private static void face(final VertexConsumer buffer, final PoseStack.Pose pose, final int color, final int light, final float nx, final float ny,
		final float nz, final float ax, final float ay, final float az, final float bx, final float by, final float bz, final float cx, final float cy,
		final float cz, final float dx, final float dy, final float dz) {
		vertex(buffer, pose, ax, ay, az, color, 0.0F, 0.0F, light, nx, ny, nz);
		vertex(buffer, pose, bx, by, bz, color, 1.0F, 0.0F, light, nx, ny, nz);
		vertex(buffer, pose, cx, cy, cz, color, 1.0F, 1.0F, light, nx, ny, nz);
		vertex(buffer, pose, dx, dy, dz, color, 0.0F, 1.0F, light, nx, ny, nz);
	}

	private static void vertex(final VertexConsumer buffer, final PoseStack.Pose pose, final float x, final float y, final float z, final int color,
		final float u, final float v, final int light, final float nx, final float ny, final float nz) {
		buffer.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
	}

	/** The nanites' gunmetal, each cube a shade lighter or darker than the next (so it reads as cubes, not a block). */
	private static int shade(final int rgb, final int hash) {
		final float k = 0.86F + (hash & 31) / 31.0F * 0.24F;
		final int r = Math.min(255, Math.round(((rgb >> 16) & 0xFF) * k));
		final int g = Math.min(255, Math.round(((rgb >> 8) & 0xFF) * k));
		final int b = Math.min(255, Math.round((rgb & 0xFF) * k));
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	private static int hash(final int seed, final int x, final int y, final int z) {
		int h = seed * 73856093 ^ x * 19349663 ^ y * 83492791 ^ z * 297121507;
		h ^= h >>> 13;
		h *= 0x5bd1e995;
		h ^= h >>> 15;
		return h & 0x7FFFFFFF;
	}
}
