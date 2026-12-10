package com.jaymospowers.client.power.nanite.voxel;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.jaymospowers.client.power.nanite.look.Glow;
import com.jaymospowers.client.power.nanite.look.MimicLook;
import com.jaymospowers.client.power.nanite.mixin.ModelPartAccessor;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

/**
 * One drawing of a body whose skin is changing (see {@link MimicLook}): the line the change has reached, and
 * which side of it this pass draws. The body is drawn twice while it runs, once in the new skin (the cubes the
 * change has passed) and once in the old one (the rest), plus a band of light along the line.
 */
public final class MimicSweep {
	/** The sweep of the body being drawn right now (set around a draw), or null. */
	static @Nullable MimicSweep active;

	/** How far either side of the line the band of light reaches (blocks). */
	private static final float BAND = 0.12F;

	/** Where the line is, as a height in the model (blocks, downward: -0.5 is the top of the head, 1.5 the feet). */
	private final float line;
	private final boolean down;
	/** True for the pass in the new skin. */
	final boolean newSide;
	private float ox;
	private float oy;
	private float oz;
	private float yx;
	private float yy;
	private float yz;
	private float inv = 1.0F;

	public MimicSweep(final MimicLook.Sweep sweep, final boolean newSide) {
		final float t = smooth(sweep.seconds() / MimicLook.SWEEP_TIME);
		this.down = sweep.down();
		this.line = this.down ? Mth.lerp(t, -0.65F, 1.65F) : Mth.lerp(t, 1.65F, -0.65F);
		this.newSide = newSide;
	}

	/** The model's own placement (camera space): heights are measured along its up-down direction from its root. */
	void place(final PoseStack.Pose root) {
		final Matrix4f m = root.pose();
		this.ox = m.m30();
		this.oy = m.m31();
		this.oz = m.m32();
		this.yx = m.m10();
		this.yy = m.m11();
		this.yz = m.m12();
		final float length = this.yx * this.yx + this.yy * this.yy + this.yz * this.yz;
		this.inv = length > 1.0E-6F ? 1.0F / length : 1.0F;
	}

	/** Height in the model (blocks, downward) of a spot in camera space. */
	private float height(final float wx, final float wy, final float wz) {
		return ((wx - this.ox) * this.yx + (wy - this.oy) * this.yy + (wz - this.oz) * this.yz) * this.inv;
	}

	/** Should this pass draw the cube at this spot (camera space)? */
	boolean shows(final float wx, final float wy, final float wz) {
		final float h = this.height(wx, wy, wz);
		final boolean changed = this.down ? h < this.line : h > this.line;
		return changed == this.newSide;
	}

	/** The band of light along the line: every cube near it glows, brightest right on it. */
	public static void renderBand(final ModelPart root, final PoseStack.Pose pose, final VertexConsumer buffer, final MimicSweep sweep,
		final VoxelLevels.Detail detail) {
		sweep.place(pose);
		final PoseStack poseStack = new PoseStack();
		poseStack.last().set(pose);
		bandPart(root, poseStack, buffer, sweep, detail);
	}

	private static void bandPart(final ModelPart part, final PoseStack poseStack, final VertexConsumer buffer, final MimicSweep sweep,
		final VoxelLevels.Detail detail) {
		if (!part.visible || VoxelStretch.stretches(part)) {
			return; // (a stretched grapple arm draws only its own cubes)
		}
		final ModelPartAccessor access = (ModelPartAccessor) (Object) part;
		poseStack.pushPose();
		part.translateAndRotate(poseStack);
		if (!part.skipDraw) {
			for (ModelPart.Cube cube : access.nanotech$getCubes()) {
				bandCube(VoxelCube.of(cube, detail.texture(), detail.level()), poseStack.last(), buffer, sweep);
			}
		}
		for (ModelPart child : access.nanotech$getChildren().values()) {
			bandPart(child, poseStack, buffer, sweep, detail);
		}
		poseStack.popPose();
	}

	private static void bandCube(final VoxelCube voxels, final PoseStack.Pose pose, final VertexConsumer buffer, final MimicSweep sweep) {
		final Matrix4f m = pose.pose();
		final float xx = m.m00() / 16.0F, xy = m.m01() / 16.0F, xz = m.m02() / 16.0F;
		final float yx = m.m10() / 16.0F, yy = m.m11() / 16.0F, yz = m.m12() / 16.0F;
		final float zx = m.m20() / 16.0F, zy = m.m21() / 16.0F, zz = m.m22() / 16.0F;
		final float tx = m.m30(), ty = m.m31(), tz = m.m32();
		final float[] axes = new float[9];
		final float[] data = voxels.data;
		for (int n = 0; n < voxels.count; n++) {
			final int o = n * VoxelCube.STRIDE;
			final float cx = data[o];
			final float cy = data[o + 1];
			final float cz = data[o + 2];
			final float wx = xx * cx + yx * cy + zx * cz + tx;
			final float wy = xy * cx + yy * cy + zy * cz + ty;
			final float wz = xz * cx + yz * cy + zz * cz + tz;
			final float d = Math.abs(sweep.height(wx, wy, wz) - sweep.line);
			if (d >= BAND) {
				continue;
			}
			final float strength = 0.9F * (1.0F - d / BAND);
			final float grow = 1.12F;
			final float hx = data[o + VoxelCube.HALF] * grow;
			final float hy = data[o + VoxelCube.HALF + 1] * grow;
			final float hz = data[o + VoxelCube.HALF + 2] * grow;
			axes[0] = xx * hx; axes[1] = xy * hx; axes[2] = xz * hx;
			axes[3] = yx * hy; axes[4] = yy * hy; axes[5] = yz * hy;
			axes[6] = zx * hz; axes[7] = zy * hz; axes[8] = zz * hz;
			Glow.box(buffer, wx, wy, wz, axes, Glow.color(strength, 0.55F * (1.0F - d / BAND)));
		}
	}

	private static float smooth(final float x) {
		if (x <= 0.0F) {
			return 0.0F;
		}
		if (x >= 1.0F) {
			return 1.0F;
		}
		return x * x * (3.0F - 2.0F * x);
	}
}
