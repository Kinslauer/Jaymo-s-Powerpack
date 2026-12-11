package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.power.nanite.mixin.ModelPartAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Packed nanite cubes (Andy 2026-12-11): the swarm's little gunmetal cubes, each a shade lighter or darker than the next, a
 * thin gap between them and the amethyst light inside showing through the gaps. Shared by the legs form's tail
 * ({@link NaniteTail}) and the six legs (RigOctoClient): any model part can be drawn as these instead of its picture.
 */
public final class NanoCubes {
	private NanoCubes() {
	}

	/** The gap between cubes (share of a cube's width). */
	public static final float GAP = 0.13F;

	/** The nanites' gunmetal, each cube a shade lighter or darker than the next (so it reads as cubes, not a block). */
	public static int shade(final int rgb, final int hash) {
		final float k = 0.86F + (hash & 31) / 31.0F * 0.24F;
		final int r = Math.min(255, Math.round(((rgb >> 16) & 0xFF) * k));
		final int g = Math.min(255, Math.round(((rgb >> 8) & 0xFF) * k));
		final int b = Math.min(255, Math.round((rgb & 0xFF) * k));
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	public static int hash(final int seed, final int x, final int y, final int z) {
		int h = seed * 73856093 ^ x * 19349663 ^ y * 83492791 ^ z * 297121507;
		h ^= h >>> 13;
		h *= 0x5bd1e995;
		h ^= h >>> 15;
		return h & 0x7FFFFFFF;
	}

	/**
	 * One solid cube round {@code (cx, cy, cz)} with half-axes {@code a} (nine numbers: x, y, z of each), already in the
	 * space {@code m} takes to the screen; faces lit by {@code light}.
	 */
	public static void box(final VertexConsumer buffer, final PoseStack.Pose pose, final float cx, final float cy, final float cz, final float[] a,
		final int color, final int light) {
		final Matrix4f m = pose.pose();
		final float[] c = new float[24];
		int n = 0;
		for (int sx = -1; sx <= 1; sx += 2) {
			for (int sy = -1; sy <= 1; sy += 2) {
				for (int sz = -1; sz <= 1; sz += 2) {
					c[n++] = cx + sx * a[0] + sy * a[3] + sz * a[6];
					c[n++] = cy + sx * a[1] + sy * a[4] + sz * a[7];
					c[n++] = cz + sx * a[2] + sy * a[5] + sz * a[8];
				}
			}
		}
		// corner index = (sx+1)/2*4 + (sy+1)/2*2 + (sz+1)/2
		face(buffer, pose, m, c, color, light, -a[0], -a[1], -a[2], 0, 1, 3, 2);
		face(buffer, pose, m, c, color, light, a[0], a[1], a[2], 4, 6, 7, 5);
		face(buffer, pose, m, c, color, light, -a[3], -a[4], -a[5], 0, 4, 5, 1);
		face(buffer, pose, m, c, color, light, a[3], a[4], a[5], 2, 3, 7, 6);
		face(buffer, pose, m, c, color, light, -a[6], -a[7], -a[8], 0, 2, 6, 4);
		face(buffer, pose, m, c, color, light, a[6], a[7], a[8], 1, 5, 7, 3);
	}

	private static void face(final VertexConsumer buffer, final PoseStack.Pose pose, final Matrix4f m, final float[] c, final int color, final int light,
		final float nx, final float ny, final float nz, final int i0, final int i1, final int i2, final int i3) {
		final float len = Mth.sqrt(nx * nx + ny * ny + nz * nz);
		final float ux = len > 1.0E-6F ? nx / len : 0.0F, uy = len > 1.0E-6F ? ny / len : 1.0F, uz = len > 1.0E-6F ? nz / len : 0.0F;
		vertex(buffer, pose, m, c, i0, color, 0.0F, 0.0F, light, ux, uy, uz);
		vertex(buffer, pose, m, c, i1, color, 1.0F, 0.0F, light, ux, uy, uz);
		vertex(buffer, pose, m, c, i2, color, 1.0F, 1.0F, light, ux, uy, uz);
		vertex(buffer, pose, m, c, i3, color, 0.0F, 1.0F, light, ux, uy, uz);
	}

	private static void vertex(final VertexConsumer buffer, final PoseStack.Pose pose, final Matrix4f m, final float[] c, final int i, final int color,
		final float u, final float v, final int light, final float nx, final float ny, final float nz) {
		buffer.addVertex(m, c[i * 3], c[i * 3 + 1], c[i * 3 + 2]).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
			.setNormal(pose, nx, ny, nz);
	}

	// ---- a model part as packed cubes ------------------------------------------------------------------------------------

	/** One box of a part as it stands this frame: its pose (screen-ward) and its corner and size (pixels). */
	private record Piece(PoseStack.Pose pose, float x, float y, float z, float w, float h, float d, int seed) {
	}

	/**
	 * Draws {@code part} (and every visible part under it) as packed nanite cubes in {@code plates}, a cube for each pixel of
	 * every box's outside, lit inside in amethyst at {@code energy} (0 to 1, dimmer as it runs low; 0 for no light). The poses
	 * are taken now, so the part may be moved again for someone else before the frame is drawn.
	 */
	public static void submitPart(final ModelPart part, final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final int plates,
		final float energy, final float seconds, final int seed) {
		final List<Piece> pieces = new ArrayList<>();
		collect(part, poseStack, pieces, seed);
		if (pieces.isEmpty()) {
			return;
		}
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(com.jaymospowers.client.power.nanite.cloud.CloudDraw.WHITE), (unused, buffer) -> {
			final float[] a = new float[9];
			for (Piece piece : pieces) {
				solid(buffer, piece, plates, light, seconds, a);
			}
		});
		if (energy > 0.01F && com.jaymospowers.client.power.nanite.NanoSettings.glow) {
			collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (unused, buffer) -> {
				final float pulse = 0.8F + 0.2F * Mth.sin(seconds * 2.4F + seed);
				final int color = Glow.color(0.6F * energy * pulse, 0.25F);
				final Vector3f c = new Vector3f(), ax = new Vector3f(), ay = new Vector3f(), az = new Vector3f();
				for (Piece piece : pieces) {
					final Matrix4f m = piece.pose().pose();
					m.transformPosition((piece.x() + piece.w() * 0.5F) / 16.0F, (piece.y() + piece.h() * 0.5F) / 16.0F, (piece.z() + piece.d() * 0.5F) / 16.0F, c);
					m.transformDirection(piece.w() * 0.34F / 16.0F, 0.0F, 0.0F, ax);
					m.transformDirection(0.0F, piece.h() * 0.34F / 16.0F, 0.0F, ay);
					m.transformDirection(0.0F, 0.0F, piece.d() * 0.34F / 16.0F, az);
					Glow.box(buffer, c.x, c.y, c.z, new float[] {ax.x, ax.y, ax.z, ay.x, ay.y, ay.z, az.x, az.y, az.z}, color);
				}
			});
		}
	}

	private static void collect(final ModelPart part, final PoseStack poseStack, final List<Piece> out, final int seed) {
		if (!part.visible) {
			return;
		}
		poseStack.pushPose();
		part.translateAndRotate(poseStack);
		final ModelPartAccessor access = (ModelPartAccessor) (Object) part;
		if (!part.skipDraw) {
			int k = 0;
			for (ModelPart.Cube cube : access.nanotech$getCubes()) {
				out.add(new Piece(poseStack.last().copy(), cube.minX, cube.minY, cube.minZ, cube.maxX - cube.minX, cube.maxY - cube.minY,
					cube.maxZ - cube.minZ, seed * 31 + out.size() * 7 + k++));
			}
		}
		for (ModelPart child : access.nanotech$getChildren().values()) {
			collect(child, poseStack, out, seed);
		}
		poseStack.popPose();
	}

	/** A box's outside as cubes: as many along each side as it has pixels (at least one), each a pixel-ish cube with a gap. */
	private static void solid(final VertexConsumer buffer, final Piece piece, final int plates, final int light, final float seconds, final float[] a) {
		final int nx = Math.max(1, Math.round(piece.w())), ny = Math.max(1, Math.round(piece.h())), nz = Math.max(1, Math.round(piece.d()));
		final float sx = piece.w() / nx, sy = piece.h() / ny, sz = piece.d() / nz;
		final PoseStack.Pose pose = piece.pose();
		final float hx = sx * (1.0F - GAP) * 0.5F / 16.0F, hy = sy * (1.0F - GAP) * 0.5F / 16.0F, hz = sz * (1.0F - GAP) * 0.5F / 16.0F;
		a[0] = hx;
		a[1] = 0.0F;
		a[2] = 0.0F;
		a[3] = 0.0F;
		a[4] = hy;
		a[5] = 0.0F;
		a[6] = 0.0F;
		a[7] = 0.0F;
		a[8] = hz;
		for (int x = 0; x < nx; x++) {
			for (int y = 0; y < ny; y++) {
				for (int z = 0; z < nz; z++) {
					if (x != 0 && x != nx - 1 && y != 0 && y != ny - 1 && z != 0 && z != nz - 1) {
						continue; // (only the outside shows)
					}
					final int hash = hash(piece.seed(), x, y, z);
					// each cube breathes a hair in and out on its own clock, so the leg never looks cast in one piece
					final float breathe = 1.0F + 0.06F * Mth.sin(seconds * 3.1F + (hash & 1023) * 0.0061F);
					box(buffer, pose, (piece.x() + (x + 0.5F) * sx) / 16.0F, (piece.y() + (y + 0.5F) * sy) / 16.0F, (piece.z() + (z + 0.5F) * sz) / 16.0F,
						breathe == 1.0F ? a : scaled(a, breathe), shade(plates, hash), light);
				}
			}
		}
	}

	private static float[] scaled(final float[] a, final float k) {
		final float[] out = new float[9];
		for (int i = 0; i < 9; i++) {
			out[i] = a[i] * k;
		}
		return out;
	}

	/**
	 * A splash of cubes where a leg's tip meets something (Andy's pick: "its tip spreads into a small splash of cubes that
	 * grips"): a ring of flattened cubes round the tip, across the leg, in the pose {@code poseStack} stands in (the tip at its
	 * origin, the leg along +z).
	 */
	public static void submitSplash(final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final int plates, final float energy,
		final float seconds, final int seed) {
		final PoseStack.Pose pose = poseStack.last().copy();
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(com.jaymospowers.client.power.nanite.cloud.CloudDraw.WHITE), (unused, buffer) -> {
			final int n = 8;
			for (int k = 0; k < n; k++) {
				final int hash = hash(seed, k, 5, 11);
				final float angle = (k + (hash & 15) / 32.0F) / n * Mth.TWO_PI;
				final float out = 1.6F + ((hash >> 4) & 15) / 15.0F * 0.9F + 0.15F * Mth.sin(seconds * 4.0F + k);
				final float size = 0.42F + ((hash >> 8) & 15) / 15.0F * 0.18F;
				final float cx = Mth.cos(angle) * out / 16.0F, cy = Mth.sin(angle) * out / 16.0F;
				box(buffer, pose, cx, cy, 0.1F / 16.0F, new float[] {size / 16.0F, 0, 0, 0, size / 16.0F, 0, 0, 0, size * 0.45F / 16.0F},
					shade(plates, hash), light);
			}
			// the tip's own cube, spread flat against what it holds
			box(buffer, pose, 0.0F, 0.0F, 0.0F, new float[] {0.9F / 16.0F, 0, 0, 0, 0.9F / 16.0F, 0, 0, 0, 0.35F / 16.0F}, shade(plates, seed), light);
		});
		if (energy > 0.01F && com.jaymospowers.client.power.nanite.NanoSettings.glow) {
			collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (unused, buffer) -> {
				final Matrix4f m = pose.pose();
				final Vector3f c = new Vector3f(), ax = new Vector3f(), ay = new Vector3f(), az = new Vector3f();
				m.transformPosition(0.0F, 0.0F, 0.0F, c);
				m.transformDirection(1.8F / 16.0F, 0.0F, 0.0F, ax);
				m.transformDirection(0.0F, 1.8F / 16.0F, 0.0F, ay);
				m.transformDirection(0.0F, 0.0F, 0.2F / 16.0F, az);
				Glow.box(buffer, c.x, c.y, c.z, new float[] {ax.x, ax.y, ax.z, ay.x, ay.y, ay.z, az.x, az.y, az.z}, Glow.color(0.45F * energy, 0.3F));
			});
		}
	}
}
