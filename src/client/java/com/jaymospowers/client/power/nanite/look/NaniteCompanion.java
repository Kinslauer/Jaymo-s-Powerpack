package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.jaymospowers.client.power.nanite.NanoLook;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.seed.CubeBatch;
import com.jaymospowers.power.nanite.form.Looks;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.SuitColors;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The nanite companion, picked for the suit's look (Andy's nanite pick l1): a little cluster of the suit's own cubes floating
 * by your right shoulder, bobbing as it hovers and turning to look where you look, its middle a light in the suit's light
 * color. An orb (a round cluster, slowly turning), a ring (cubes circling a light), or a cube (spinning on its corner). It
 * comes out with the suit and goes back with it. Only a look: it does nothing. Everyone sees it.
 */
public final class NaniteCompanion extends RenderLayer<AvatarRenderState, PlayerModel> {
	public NaniteCompanion(final RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
		super(parent);
	}

	/** What to draw for one player: which companion, its colors (RGB), and how far it has come out (0 to 1). */
	public record Drawn(int kind, int plate, int light, float shown) {
	}

	private static final int FULL_BRIGHT = 15728880;
	/** Where it hovers from the body's middle at the neck (pixels: its right, up, a little behind). */
	private static final float AT_X = -10.0F;
	private static final float AT_Y = -5.0F;
	private static final float AT_Z = 1.5F;
	/** How big it is (its cubes are the suit's, a pixel each, before this). */
	private static final float SIZE = 1.2F;

	/** Worked out as the game gets this player ready to draw: null for none. */
	public static @Nullable Drawn of(final Player player) {
		final int looks = Looks.of(player);
		final int kind = Looks.Part.COMPANION.in(looks);
		if (kind == Looks.COMPANION_NONE || player.isSpectator()) {
			return null;
		}
		final NanoState nano = NanoAttachments.get(player);
		if (!nano.absorbed() || !nano.form().bodyShaped() || !NanoLook.drawsCubes(player)) {
			return null;
		}
		final SuitLook.Pose pose = SuitLook.update(player);
		if (!pose.any()) {
			return null;
		}
		// it comes out of the shoulder once the suit has formed, and goes back in first
		final float shown = pose.on() ? smooth((pose.seconds() - SuitLook.CHANGE_TIME) / 0.7F) : 1.0F - smooth(pose.seconds() / 0.4F);
		if (shown <= 0.0F) {
			return null;
		}
		final int colors = SuitColors.of(player);
		final int style = Looks.style(looks);
		return new Drawn(kind, com.jaymospowers.client.power.nanite.voxel.SuitRenderer.capeColor(colors, style), SuitColors.lightPaint(colors, style), shown);
	}

	@Override
	public void submit(final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final AvatarRenderState state, final float yRot,
		final float xRot) {
		final Drawn drawn = ((FabricRenderState) state).getData(CloudRegistry.COMPANION);
		if (drawn == null || state.isInvisible || state.isSpectator) {
			return;
		}
		final float seconds = state.ageInTicks / 20.0F;
		final float shown = drawn.shown();
		final float[] cubes = shape(drawn.kind(), seconds);
		final int count = cubes.length / 4;
		final int plate = 0xFF000000 | drawn.plate();
		final int lightRgb = drawn.light();
		final int lit = 0xFF000000 | lightRgb;

		poseStack.pushPose();
		this.getParentModel().root().translateAndRotate(poseStack);
		// out from the shoulder as it comes out, bobbing as it hovers, turned the way you look
		final float bob = Mth.sin(seconds * 2.1F) * 0.8F;
		poseStack.translate(AT_X * shown / 16.0F, (AT_Y * shown + bob) / 16.0F, AT_Z / 16.0F);
		poseStack.rotate(Axis.YP.rotationDegrees(yRot));
		poseStack.rotate(Axis.XP.rotationDegrees(xRot * 0.5F));
		poseStack.scale(shown * SIZE, shown * SIZE, shown * SIZE);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(com.jaymospowers.client.power.nanite.cloud.CloudDraw.WHITE), (pose, buffer) -> {
			final CubeBatch batch = CubeBatch.of(pose);
			for (int k = 0; k < count; k++) {
				final boolean glowing = cubes[k * 4 + 3] > 0.5F;
				batch.cube(buffer, cubes[k * 4] / 16.0F, cubes[k * 4 + 1] / 16.0F, cubes[k * 4 + 2] / 16.0F, 0.47F / 16.0F,
					glowing ? lit : shade(plate, k * 0x9E3779B9), glowing ? FULL_BRIGHT : light, OverlayTexture.NO_OVERLAY, false);
			}
		});
		if (com.jaymospowers.client.LowEndMode.on() || !com.jaymospowers.client.power.nanite.NanoSettings.glow) {
			poseStack.popPose();
			return;
		}
		collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			final float[] axes = new float[9];
			final org.joml.Vector3f center = new org.joml.Vector3f();
			final org.joml.Vector3f v = new org.joml.Vector3f();
			final int color = Glow.color(0.42F + 0.1F * Mth.sin(seconds * 3.0F), 0.45F, 0.0F, lightRgb);
			for (int k = 0; k < count; k++) {
				if (cubes[k * 4 + 3] <= 0.5F) {
					continue;
				}
				pose.pose().transformPosition(cubes[k * 4] / 16.0F, cubes[k * 4 + 1] / 16.0F, cubes[k * 4 + 2] / 16.0F, center);
				for (int a = 0; a < 3; a++) {
					pose.pose().transformDirection(a == 0 ? 0.8F / 16.0F : 0.0F, a == 1 ? 0.8F / 16.0F : 0.0F, a == 2 ? 0.8F / 16.0F : 0.0F, v);
					axes[a * 3] = v.x;
					axes[a * 3 + 1] = v.y;
					axes[a * 3 + 2] = v.z;
				}
				Glow.box(buffer, center.x, center.y, center.z, axes, color);
			}
		});
		poseStack.popPose();
	}

	/** The companion's cubes right now: x, y, z (pixels, from its middle) and 1 for a light, 0 for a plate, four numbers each. */
	static float[] shape(final int kind, final float seconds) {
		final java.util.List<float[]> out = new java.util.ArrayList<>();
		switch (kind) {
			case Looks.COMPANION_RING -> {
				// eight cubes circling a light, tilted toward you, going round
				out.add(new float[] {0.0F, 0.0F, 0.0F, 1.0F});
				for (int k = 0; k < 8; k++) {
					final float a = seconds * 1.8F + k * Mth.TWO_PI / 8.0F;
					final float x = Mth.cos(a) * 2.6F;
					final float z = Mth.sin(a) * 2.6F;
					out.add(new float[] {x, z * 0.62F, z * 0.78F, k % 4 == 0 ? 1.0F : 0.0F});
				}
			}
			case Looks.COMPANION_CUBE -> {
				// two by two by two, a little apart, spinning on its corner, its corners lighting up in turn
				final float a = seconds * 1.4F;
				final float c = Mth.cos(a);
				final float s = Mth.sin(a);
				int k = 0;
				for (int x = 0; x < 2; x++) {
					for (int y = 0; y < 2; y++) {
						for (int z = 0; z < 2; z++) {
							final float px = (x - 0.5F) * 1.35F;
							final float py = (y - 0.5F) * 1.35F;
							final float pz = (z - 0.5F) * 1.35F;
							// turned about the up axis, then tipped onto a corner
							final float rx = px * c - pz * s;
							final float rz = px * s + pz * c;
							final float ty = py * 0.82F - rz * 0.57F;
							final float tz = py * 0.57F + rz * 0.82F;
							final boolean on = (int) Math.floor(seconds * 2.0F) % 8 == k;
							out.add(new float[] {rx, ty, tz, on || k == 7 ? 1.0F : 0.0F});
							k++;
						}
					}
				}
			}
			default -> {
				// a round shell (three across, its corners and middle left out), slowly turning, a light in the middle of each side
				final float a = seconds * 0.9F;
				final float c = Mth.cos(a);
				final float s = Mth.sin(a);
				for (int x = -1; x <= 1; x++) {
					for (int y = -1; y <= 1; y++) {
						for (int z = -1; z <= 1; z++) {
							final int away = Math.abs(x) + Math.abs(y) + Math.abs(z);
							if (away == 3 || away == 0) {
								continue;
							}
							final float rx = x * c - z * s;
							final float rz = x * s + z * c;
							out.add(new float[] {rx, y, rz, away == 1 ? 1.0F : 0.0F});
						}
					}
				}
			}
		}
		final float[] flat = new float[out.size() * 4];
		for (int k = 0; k < out.size(); k++) {
			System.arraycopy(out.get(k), 0, flat, k * 4, 4);
		}
		return flat;
	}

	private static int shade(final int argb, final int hash) {
		final float by = 0.88F + 0.2F * ((hash >>> 24) / 255.0F);
		final int r = Math.min(255, Math.round(((argb >> 16) & 0xFF) * by));
		final int g = Math.min(255, Math.round(((argb >> 8) & 0xFF) * by));
		final int b = Math.min(255, Math.round((argb & 0xFF) * by));
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	private static float smooth(final float x) {
		final float t = Math.clamp(x, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}
}
