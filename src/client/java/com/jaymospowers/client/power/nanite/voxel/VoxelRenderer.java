package com.jaymospowers.client.power.nanite.voxel;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import java.util.Map;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.client.power.nanite.look.BodyGlow;
import com.jaymospowers.client.power.nanite.look.Glow;
import com.jaymospowers.client.power.nanite.look.ToolLook;
import com.jaymospowers.client.power.nanite.mixin.ModelPartAccessor;
import com.jaymospowers.power.nanite.form.NanoTools;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Draws posed models as nanite cubes instead of solid boxes.
 *
 * Walks the model tree exactly like ModelPart.render (same visibility rules, same
 * per-part move/rotate/scale), but each box becomes its cached shell of little cubes.
 */
public final class VoxelRenderer {
	private VoxelRenderer() {
	}

	/** Corner numbers: bit 0 = +X, bit 1 = +Y, bit 2 = +Z. Same winding vanilla uses for each face. */
	private static final int[][] FACE_CORNERS = {
		{0, 4, 6, 2}, // -X
		{5, 1, 3, 7}, // +X
		{5, 4, 0, 1}, // -Y
		{3, 2, 6, 7}, // +Y
		{1, 0, 2, 3}, // -Z
		{4, 5, 7, 6}  // +Z
	};
	private static final float[][] FACE_NORMALS = {
		{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}
	};

	/** How far (in skin pixels) cubes drift in and out while shimmering. */
	private static final float SHIMMER_DISTANCE = 0.09F;

	/**
	 * @param halfU half an original texture pixel across (texture coordinates), when the texture is a tiled
	 *              copy (see {@link com.jaymospowers.client.power.nanite.look.TileTextures}); 0 for a plain texture
	 */
	/** What the body drawing has cost so far (for the performance check in the tests): calls, cubes, nanoseconds. */
	public static long statCalls;
	public static long statCubes;
	public static long statNanos;
	/** Tests only: draw every cube of every box, like before see-through cubes were left out. */
	public static boolean everyCube;
	/**
	 * While a draw sets it: how much of a puffed-out box's grow its cubes keep (1: all, as the game shapes it; the suit's flat
	 * pieces keep less, so they lie close over you, see SuitFit.press).
	 */
	static float press = 1.0F;

	/**
	 * Thrusters: the arms and legs whose palm or sole opens up into a nozzle while this model is drawn (null: none).
	 * The middle cubes of the far end step aside, leaving a ring for the jet's light to shine out of.
	 */
	static java.util.@Nullable Set<ModelPart> nozzles;

	/**
	 * The limb thrusters (ThrustRules): while this model is drawn, how far the {@link #nozzles} limbs have come apart (0: not
	 * at all, 1: fully) and how hard they push (0 hovering, 1 cruising, 2 boosting). The hand and forearm, the foot and shin,
	 * fray into a churning stream of the limb's own cubes pouring out past its end: what pushes you along (Andy 2026-12-13,
	 * "make just their feet and arms into propulsion").
	 */
	static float loose;
	static float loosePower;
	/** Where down the limb (0 the shoulder or hip, 1 the palm or sole) its cubes start coming loose. */
	private static final float LOOSE_FROM = 0.45F;
	/** How far past the end of the limb the stream reaches (model pixels): hovering, and more for each step of power. */
	private static final float LOOSE_TRAIL = 7.0F, LOOSE_TRAIL_POWER = 5.0F;
	/** How fast a loose cube runs down the stream and round again (times a second). */
	private static final float LOOSE_FLOW = 1.6F;

	/**
	 * A loose cube of a limb thruster, moved out along its stream (into {@code out}: x, y, z in model pixels, then its size
	 * scale); false if this cube stays where it is.
	 */
	private static boolean loosen(final float[] box, final float x, final float y, final float z, final int n, final float time, final float[] out) {
		final float along = (y - (box[1] - box[4])) / Math.max(2.0F * box[4], 1.0E-3F);
		if (along <= LOOSE_FROM) {
			return false;
		}
		final float k = Mth.clamp((along - LOOSE_FROM) / (1.0F - LOOSE_FROM), 0.0F, 1.0F) * loose;
		final float r1 = splitAt(n), r2 = splitAt(n * 7 + 3), r3 = splitAt(n * 13 + 11);
		final float seconds = time / 20.0F;
		// each cube runs out down the stream on its own clock and pops back in at the limb
		final float u = (r1 + seconds * LOOSE_FLOW * (0.7F + 0.6F * r2)) % 1.0F;
		final float trail = (LOOSE_TRAIL + LOOSE_TRAIL_POWER * Mth.clamp(loosePower, 0.0F, 2.0F)) * k;
		final float spread = 1.0F + 1.6F * u * k;
		final float wobble = 0.9F * k;
		out[0] = box[0] + (x - box[0]) * spread + wobble * Mth.sin(seconds * 9.0F + r3 * 40.0F);
		out[1] = y + u * trail;
		out[2] = box[2] + (z - box[2]) * spread + wobble * Mth.cos(seconds * 8.0F + r2 * 40.0F);
		out[3] = 1.0F - 0.6F * u * k;
		return true;
	}

	/** Is this cube (model pixels) in the middle of its box's far end, where a palm or sole opens up into a nozzle? */
	private static boolean inNozzle(final float[] box, final float x, final float y, final float z) {
		return y > box[1] + box[4] - 1.0F && Math.abs(x - box[0]) < box[3] - 1.0F && Math.abs(z - box[2]) < box[5] - 1.0F;
	}

	public static void resetStats() {
		statCalls = 0;
		statCubes = 0;
		statNanos = 0;
	}

	/**
	 * @param detail the picture (see-through cubes are left out), how finely to cut the body into cubes, and how open the gaps are
	 */
	/**
	 * A nano-tool hand this frame: which arm, what shape it's in, whether this model's arm is the one that
	 * builds the tool (the skin; armor and sleeves just tuck their forearm away), and whether it's the arm
	 * you see in first person.
	 */
	public record Tool(ModelPart arm, ToolLook.Pose pose, boolean armBuilds, boolean firstPerson) {
	}

	public static void renderModel(
		final ModelPart root, final PoseStack.Pose pose, final VertexConsumer buffer,
		final int light, final int overlay, final int color, final float time, final float sizeMultiplier,
		final float halfU, final float halfV, final VoxelLevels.Detail detail
	) {
		renderModel(root, pose, buffer, light, overlay, color, time, sizeMultiplier, halfU, halfV, detail, null);
	}

	public static void renderModel(
		final ModelPart root, final PoseStack.Pose pose, final VertexConsumer buffer,
		final int light, final int overlay, final int color, final float time, final float sizeMultiplier,
		final float halfU, final float halfV, final VoxelLevels.Detail detail, final @Nullable Tool tool
	) {
		final long start = System.nanoTime();
		final PoseStack poseStack = new PoseStack();
		poseStack.last().set(pose);
		renderPart(root, poseStack, buffer, light, overlay, color, time, sizeMultiplier, halfU, halfV, detail, tool, 0);
		statCalls++;
		statNanos += System.nanoTime() - start;
	}

	public static void renderPart(
		final ModelPart part, final PoseStack poseStack, final VertexConsumer buffer,
		final int light, final int overlay, final int color, final float time, final float sizeMultiplier,
		final float halfU, final float halfV, final VoxelLevels.Detail detail
	) {
		renderPart(part, poseStack, buffer, light, overlay, color, time, sizeMultiplier, halfU, halfV, detail, null, 0);
	}

	/**
	 * @param toolRole 0 = an ordinary part, 1 = the arm whose forearm becomes the tool, 2 = a layer over that arm
	 */
	public static void renderPart(
		final ModelPart part, final PoseStack poseStack, final VertexConsumer buffer,
		final int light, final int overlay, final int color, final float time, final float sizeMultiplier,
		final float halfU, final float halfV, final VoxelLevels.Detail detail, final @Nullable Tool tool, final int toolRole
	) {
		if (!part.visible) {
			return;
		}
		int role = toolRole;
		if (tool != null && part == tool.arm()) {
			role = tool.armBuilds() ? 1 : 2;
		}
		final boolean morph = role != 0 && tool != null && tool.pose().any() && detail.level() == 0 && !everyCube;
		final ModelPartAccessor access = (ModelPartAccessor) (Object) part;
		final List<ModelPart.Cube> cubes = access.nanotech$getCubes();
		final Map<String, ModelPart> children = access.nanotech$getChildren();
		if (cubes.isEmpty() && children.isEmpty()) {
			return;
		}

		poseStack.pushPose();
		part.translateAndRotate(poseStack);
		if (!part.skipDraw) {
			// suited up: cubes that have turned into plates are drawn by the suit's own pass instead
			final SuitRenderer.Frame suit = morph ? null : SuitRenderer.active;
			final int suitRole = suit != null ? suit.role(part) : 0;
			final int arm = suit != null && suitRole == SuitRenderer.ARMOR ? suit.arm(part) : 0;
			final boolean nozzle = !morph && nozzles != null && detail.level() == 0 && nozzles.contains(part);
			// the grapple arm (or the grabbing arm): this part's cubes stretched out along the strand
			final VoxelStretch.Reach stretched = morph ? null : VoxelStretch.reachFor(part);
			for (ModelPart.Cube cube : cubes) {
				final VoxelCube voxels = everyCube ? VoxelCube.of(cube) : VoxelCube.of(cube, detail.texture(), detail.level());
				statCubes += voxels.count;
				if (morph) {
					drawToolCube(voxels, role == 1, tool, poseStack.last(), buffer, light, overlay, color, time, sizeMultiplier, halfU, halfV, detail.open());
				} else {
					drawCube(voxels, poseStack.last(), buffer, light, overlay, color, time, sizeMultiplier, halfU, halfV, detail.open(),
						stretched != null ? null : suit, suitRole, nozzle, stretched, arm);
				}
			}
		}
		for (ModelPart child : children.values()) {
			renderPart(child, poseStack, buffer, light, overlay, color, time, sizeMultiplier, halfU, halfV, detail, tool, role == 0 ? 0 : 2);
		}
		poseStack.popPose();
	}

	private static float smooth(final float t) {
		return t * t * (3.0F - 2.0F * t);
	}

	/** How far along its own change one cube is (cubes set off at slightly different moments). */
	private static float cubeT(final float t, final float delay) {
		return smooth(Mth.clamp((t - delay) / (1.0F - ToolMorph.MAX_DELAY), 0.0F, 1.0F));
	}

	/**
	 * A box whose forearm is flowing into a tool (or back, or from one tool to another): each forearm cube
	 * slides from its spot in the old shape to its spot in the new one; the rest of the box draws as normal.
	 */
	private static void drawToolCube(
		final VoxelCube voxels, final boolean builds, final Tool tool, final PoseStack.Pose pose, final VertexConsumer buffer,
		final int light, final int overlay, final int color, final float time, final float sizeMultiplier,
		final float halfU, final float halfV, final float open
	) {
		final ToolLook.Pose state = tool.pose();
		final ToolMorph from = state.from() == NanoTools.Kind.NONE ? null : ToolMorph.of(voxels, state.from(), builds, tool.firstPerson());
		final ToolMorph to = state.to() == NanoTools.Kind.NONE ? null : ToolMorph.of(voxels, state.to(), builds, tool.firstPerson());
		final float t = state.t();
		final float[] mf = from != null ? from.data : null;
		final float[] mt = to != null ? to.data : null;

		final Matrix4f m = pose.pose();
		final float xx = m.m00() / 16.0F, xy = m.m01() / 16.0F, xz = m.m02() / 16.0F;
		final float yx = m.m10() / 16.0F, yy = m.m11() / 16.0F, yz = m.m12() / 16.0F;
		final float zx = m.m20() / 16.0F, zy = m.m21() / 16.0F, zz = m.m22() / 16.0F;
		final float tx = m.m30(), ty = m.m31(), tz = m.m32();
		final boolean upsideDown = m.m11() > 0.0F;
		final float[] normals = new float[18];
		final Vector3f scratch = new Vector3f();
		for (int face = 0; face < 6; face++) {
			pose.transformNormal(FACE_NORMALS[face][0], FACE_NORMALS[face][1], FACE_NORMALS[face][2], scratch);
			normals[face * 3] = scratch.x();
			normals[face * 3 + 1] = scratch.y();
			normals[face * 3 + 2] = scratch.z();
		}
		final float fill = voxels.fill(NanoSettings.cubeFill, open) * sizeMultiplier;
		final float[] data = voxels.data;
		final float[] corners = new float[24];

		for (int n = 0; n < voxels.count; n++) {
			final int o = n * VoxelCube.STRIDE;
			if (splitOff > 0.0F && splitAt(n) < splitOff) {
				continue; // away with the decoy: see-through
			}
			final int mo = n * ToolMorph.STRIDE;
			final boolean changesFrom = mf != null && mf[mo + ToolMorph.MASK] != ToolMorph.UNCHANGED;
			final boolean changesTo = mt != null && mt[mo + ToolMorph.MASK] != ToolMorph.UNCHANGED;
			float cx;
			float cy;
			float cz;
			float hx;
			float hy;
			float hz;
			int mask;
			boolean ownTexels;
			float oneU = 0.0F;
			float oneV = 0.0F;
			if (!changesFrom && !changesTo) {
				cx = data[o];
				cy = data[o + 1];
				cz = data[o + 2];
				hx = data[o + VoxelCube.HALF];
				hy = data[o + VoxelCube.HALF + 1];
				hz = data[o + VoxelCube.HALF + 2];
				mask = (int) data[o + VoxelCube.FACES];
				ownTexels = true;
			} else {
				final float delay = changesTo ? mt[mo + ToolMorph.DELAY] : mf[mo + ToolMorph.DELAY];
				final float k = cubeT(t, delay);
				final float ax = changesFrom ? mf[mo] : data[o];
				final float ay = changesFrom ? mf[mo + 1] : data[o + 1];
				final float az = changesFrom ? mf[mo + 2] : data[o + 2];
				final float bx = changesTo ? mt[mo] : data[o];
				final float by = changesTo ? mt[mo + 1] : data[o + 1];
				final float bz = changesTo ? mt[mo + 2] : data[o + 2];
				// on the way, cubes arc out a little from the arm instead of sliding through each other
				final float lift = 4.0F * k * (1.0F - k) * 0.6F;
				cx = Mth.lerp(k, ax, bx);
				cy = Mth.lerp(k, ay, by);
				cz = Mth.lerp(k, az, bz) - lift;
				final float ahx = changesFrom ? mf[mo + ToolMorph.HALF] : data[o + VoxelCube.HALF];
				final float ahy = changesFrom ? mf[mo + ToolMorph.HALF] : data[o + VoxelCube.HALF + 1];
				final float ahz = changesFrom ? mf[mo + ToolMorph.HALF] : data[o + VoxelCube.HALF + 2];
				final float bhx = changesTo ? mt[mo + ToolMorph.HALF] : data[o + VoxelCube.HALF];
				final float bhy = changesTo ? mt[mo + ToolMorph.HALF] : data[o + VoxelCube.HALF + 1];
				final float bhz = changesTo ? mt[mo + ToolMorph.HALF] : data[o + VoxelCube.HALF + 2];
				hx = Mth.lerp(k, ahx, bhx);
				hy = Mth.lerp(k, ahy, bhy);
				hz = Mth.lerp(k, ahz, bhz);
				final boolean late = k >= 0.5F;
				final boolean toolSide = late ? changesTo : changesFrom;
				if (toolSide) {
					final float[] src = late ? mt : mf;
					// a cube between spots shows all its sides (it's out in the open)
					mask = k > 0.02F && k < 0.98F ? 63 : (int) src[mo + ToolMorph.MASK];
					if (mask == 0 && k > 0.02F && k < 0.98F && hx > 0.01F) {
						mask = 63;
					}
					ownTexels = false;
					oneU = src[mo + ToolMorph.U];
					oneV = src[mo + ToolMorph.V];
				} else {
					mask = k > 0.02F && k < 0.98F ? 63 : (int) data[o + VoxelCube.FACES];
					ownTexels = !(k > 0.02F && k < 0.98F);
					final float[] src = changesTo ? mt : mf;
					oneU = src[mo + ToolMorph.U];
					oneV = src[mo + ToolMorph.V];
				}
			}
			if (mask == 0 || hx <= 0.001F) {
				continue;
			}
			hx *= fill;
			hy *= fill;
			hz *= fill;
			final float wx = xx * cx + yx * cy + zx * cz + tx;
			final float wy = xy * cx + yy * cy + zy * cz + ty;
			final float wz = xz * cx + yz * cy + zz * cz + tz;
			final float ex = xx * hx, ey = xy * hx, ez = xz * hx;
			final float fx = yx * hy, fy = yy * hy, fz = yz * hy;
			final float gx = zx * hz, gy = zy * hz, gz = zz * hz;
			for (int corner = 0; corner < 8; corner++) {
				final float sx = (corner & 1) != 0 ? 1.0F : -1.0F;
				final float sy = (corner & 2) != 0 ? 1.0F : -1.0F;
				final float sz = (corner & 4) != 0 ? 1.0F : -1.0F;
				corners[corner * 3] = wx + sx * ex + sy * fx + sz * gx;
				corners[corner * 3 + 1] = wy + sx * ey + sy * fy + sz * gy;
				corners[corner * 3 + 2] = wz + sx * ez + sy * fz + sz * gz;
			}
			for (int face = 0; face < 6; face++) {
				if ((mask & (1 << face)) == 0) {
					continue;
				}
				final float u = ownTexels ? data[o + VoxelCube.UV + face * 2] : oneU;
				final float v = ownTexels ? data[o + VoxelCube.UV + face * 2 + 1] : oneV;
				final float nx = normals[face * 3];
				final float ny = normals[face * 3 + 1];
				final float nz = normals[face * 3 + 2];
				final int[] faceCorners = FACE_CORNERS[face];
				for (int k = 0; k < 4; k++) {
					final int corner = faceCorners[k];
					final float cu = halfU > 0.0F ? (k == 0 || k == 3 ? u - halfU : u + halfU) : u;
					final float cv = halfV > 0.0F ? ((k < 2) != upsideDown ? v - halfV : v + halfV) : v;
					buffer.addVertex(corners[corner * 3], corners[corner * 3 + 1], corners[corner * 3 + 2], color, cu, cv, overlay, light, nx, ny, nz);
				}
			}
		}

		// the dark core: the forearm's part of it goes with the forearm
		final float[] core = voxels.core;
		if (core != null && sizeMultiplier == 1.0F && splitOff <= 0.0F) {
			final ToolMorph any = to != null ? to : from;
			final float cut = from != null && to != null ? Mth.lerp(t, from.coreCutY, to.coreCutY) : any != null ? any.coreCutY : core[1] + core[4];
			final float top = core[1] - core[4];
			final float bottom = Mth.lerp(Mth.clamp(state.toolness(), 0.0F, 1.0F), core[1] + core[4], Math.max(top, cut));
			final float ccy = (top + bottom) * 0.5F;
			final float chy = (bottom - top) * 0.5F;
			if (chy > 0.01F) {
				final float ccx = core[0], ccz = core[2];
				final float chx = core[3], chz = core[5];
				final float wx = xx * ccx + yx * ccy + zx * ccz + tx;
				final float wy = xy * ccx + yy * ccy + zy * ccz + ty;
				final float wz = xz * ccx + yz * ccy + zz * ccz + tz;
				for (int corner = 0; corner < 8; corner++) {
					final float sx = (corner & 1) != 0 ? chx : -chx;
					final float sy = (corner & 2) != 0 ? chy : -chy;
					final float sz = (corner & 4) != 0 ? chz : -chz;
					corners[corner * 3] = wx + xx * sx + yx * sy + zx * sz;
					corners[corner * 3 + 1] = wy + xy * sx + yy * sy + zy * sz;
					corners[corner * 3 + 2] = wz + xz * sx + yz * sy + zz * sz;
				}
				final int alpha = color >>> 24;
				final int coreColor = (alpha << 24)
					| ((int) (((color >> 16) & 0xFF) * CORE_SHADE) << 16)
					| ((int) (((color >> 8) & 0xFF) * CORE_SHADE) << 8)
					| (int) ((color & 0xFF) * CORE_SHADE);
				for (int face = 0; face < 6; face++) {
					for (int corner : FACE_CORNERS[face]) {
						buffer.addVertex(corners[corner * 3], corners[corner * 3 + 1], corners[corner * 3 + 2], coreColor, core[6], core[7], overlay, light,
							normals[face * 3], normals[face * 3 + 1], normals[face * 3 + 2]);
					}
				}
			}
		}
	}

	/**
	 * See-through (your decoy is out): this share of the cubes (0 to 1) is left out, and the dark insides with them, so
	 * you can see through. Set around one draw (your arm in first person), never left on.
	 */
	public static float splitOff;

	/** A cube's place in the split (0 to 1, spread evenly through the box's cubes). */
	private static float splitAt(final int n) {
		return (((n * 0x9E3779B1) >>> 8) & 0xFFFF) / 65536.0F;
	}

	/** How dark the inside block is compared to the skin color it borrows. */
	private static final float CORE_SHADE = 0.2F;

	private static void drawCube(
		final VoxelCube voxels, final PoseStack.Pose pose, final VertexConsumer buffer,
		final int light, final int overlay, final int color, final float time, final float sizeMultiplier,
		final float halfU, final float halfV, final float open, final SuitRenderer.@Nullable Frame suit, final int suitRole, final boolean nozzle,
		final VoxelStretch.@Nullable Reach stretched, final int arm
	) {
		if (voxels.count == 0 && voxels.core == null) {
			return;
		}
		final VoxelStretch.Reach reach = stretched;
		final float[] moved = reach != null ? new float[6] : null;

		// Model pixels -> camera space. Columns of the pose matrix are where each model axis points.
		final Matrix4f m = pose.pose();
		final float xx = m.m00() / 16.0F, xy = m.m01() / 16.0F, xz = m.m02() / 16.0F;
		final float yx = m.m10() / 16.0F, yy = m.m11() / 16.0F, yz = m.m12() / 16.0F;
		final float zx = m.m20() / 16.0F, zy = m.m21() / 16.0F, zz = m.m22() / 16.0F;
		final float tx = m.m30(), ty = m.m31(), tz = m.m32();
		// Model space points y down; if this box's "down" points up on screen, its tiles go the other way up.
		final boolean upsideDown = m.m11() > 0.0F;

		// The six face directions only depend on the pose, so turn them once per box.
		final float[] normals = new float[18];
		final Vector3f scratch = new Vector3f();
		for (int face = 0; face < 6; face++) {
			pose.transformNormal(FACE_NORMALS[face][0], FACE_NORMALS[face][1], FACE_NORMALS[face][2], scratch);
			normals[face * 3] = scratch.x();
			normals[face * 3 + 1] = scratch.y();
			normals[face * 3 + 2] = scratch.z();
		}

		final float usualFill = voxels.fill(NanoSettings.cubeFill, open);
		final float fill = usualFill * sizeMultiplier;
		// (a heavy suit's or a symbiote's pieces are one solid slab: their cubes hold still)
		final boolean shimmer = NanoSettings.shimmer && !(suit != null && SuitRenderer.solid(suit, suitRole));
		final float[] data = voxels.data;
		final float[] corners = new float[24];
		final float[] looseAt = new float[4];
		// a suit's flat pieces take their style's own silhouette (see SuitFit.shape)
		final float[] shaped = suit != null && suitRole == SuitRenderer.ARMOR ? new float[7] : null;
		final int style = shaped != null ? suit.style() : 0;
		final int alpha = color >>> 24;
		final int red = (color >> 16) & 0xFF;
		final int green = (color >> 8) & 0xFF;
		final int blue = color & 0xFF;

		for (int n = 0; n < voxels.count; n++) {
			final int o = n * VoxelCube.STRIDE;
			if (splitOff > 0.0F && splitAt(n) < splitOff) {
				continue; // away with the decoy: see-through
			}
			float cx = data[o];
			float cy = data[o + 1];
			float cz = data[o + 2];
			float looseScale = 1.0F;
			if (nozzle && loose > 0.0F) {
				// the limb thrusters: no nozzle, the end of the limb streams out instead
				if (loosen(voxels.box, cx, cy, cz, n, time, looseAt)) {
					cx = looseAt[0];
					cy = looseAt[1];
					cz = looseAt[2];
					looseScale = looseAt[3];
				}
			} else if (nozzle && inNozzle(voxels.box, cx, cy, cz)) {
				continue; // stepped aside: the palm or sole is a nozzle right now
			}
			float stretchX = 1.0F;
			float stretchY = 1.0F;
			float stretchZ = 1.0F;
			if (shaped != null) {
				SuitFit.shape(style, arm, voxels.box, data, o, shaped);
				cx = shaped[0];
				cy = shaped[1];
				cz = shaped[2];
				stretchX = shaped[3];
				stretchY = shaped[4];
				stretchZ = shaped[5];
			}
			if (moved != null) {
				moved[0] = cx;
				moved[1] = cy;
				moved[2] = cz;
				VoxelStretch.place(reach, voxels.box, fill, moved);
				cx = moved[0];
				cy = moved[1];
				cz = moved[2];
				stretchX = moved[3];
				stretchY = moved[4];
				stretchZ = moved[5];
			}
			int cubeColor = color;
			if (shimmer) {
				final float phase = data[o + VoxelCube.PHASE];
				final float drift = SHIMMER_DISTANCE * Mth.sin(time * 0.17F + phase);
				cx += data[o + VoxelCube.OUTWARD] * drift;
				cy += data[o + VoxelCube.OUTWARD + 1] * drift;
				cz += data[o + VoxelCube.OUTWARD + 2] * drift;
				final float bright = 0.9F + 0.1F * Mth.sin(time * 0.071F + phase * 2.3F);
				cubeColor = (alpha << 24)
					| ((int) (red * bright) << 16)
					| ((int) (green * bright) << 8)
					| (int) (blue * bright);
			}

			final float wx = xx * cx + yx * cy + zx * cz + tx;
			final float wy = xy * cx + yy * cy + zy * cz + ty;
			final float wz = xz * cx + yz * cy + zz * cz + tz;
			if (MimicSweep.active != null && !MimicSweep.active.shows(wx, wy, wz)) {
				continue; // a body changing skin: this cube is on the other pass's side of the line
			}
			float scale = fill * looseScale;
			if (SlipView.active != null) {
				scale *= SlipView.active.squeeze(wx, wy, wz); // streaming through bars: small right in them
			}
			if (suit != null) {
				scale *= SuitRenderer.skinScale(suit, suitRole, wx, wy, wz, data[o], data[o + 1], data[o + 2], voxels.box, usualFill);
				if (scale <= 0.0F) {
					continue; // a plate now (or a layer folded away)
				}
			}
			final float hx = data[o + VoxelCube.HALF] * scale * stretchX;
			final float hy = data[o + VoxelCube.HALF + 1] * scale * stretchY;
			final float hz = data[o + VoxelCube.HALF + 2] * scale * stretchZ;
			final float ex = xx * hx, ey = xy * hx, ez = xz * hx;
			final float fx = yx * hy, fy = yy * hy, fz = yz * hy;
			final float gx = zx * hz, gy = zy * hz, gz = zz * hz;

			for (int corner = 0; corner < 8; corner++) {
				final float sx = (corner & 1) != 0 ? 1.0F : -1.0F;
				final float sy = (corner & 2) != 0 ? 1.0F : -1.0F;
				final float sz = (corner & 4) != 0 ? 1.0F : -1.0F;
				corners[corner * 3] = wx + sx * ex + sy * fx + sz * gx;
				corners[corner * 3 + 1] = wy + sx * ey + sy * fy + sz * gy;
				corners[corner * 3 + 2] = wz + sx * ez + sy * fz + sz * gz;
			}

			// (and the sides a swelling face's step shows, see SuitFit.shape)
			final int mask = (int) data[o + VoxelCube.FACES] | (shaped != null ? (int) shaped[6] : 0);
			for (int face = 0; face < 6; face++) {
				if ((mask & (1 << face)) == 0) {
					continue;
				}
				final float u = data[o + VoxelCube.UV + face * 2];
				final float v = data[o + VoxelCube.UV + face * 2 + 1];
				final float nx = normals[face * 3];
				final float ny = normals[face * 3 + 1];
				final float nz = normals[face * 3 + 2];
				final int[] faceCorners = FACE_CORNERS[face];
				for (int k = 0; k < 4; k++) {
					final int corner = faceCorners[k];
					// a tiled texture: the face shows the whole tile, its bright edge at the top
					final float cu = halfU > 0.0F ? (k == 0 || k == 3 ? u - halfU : u + halfU) : u;
					final float cv = halfV > 0.0F ? ((k < 2) != upsideDown ? v - halfV : v + halfV) : v;
					buffer.addVertex(
						corners[corner * 3], corners[corner * 3 + 1], corners[corner * 3 + 2],
						cubeColor, cu, cv, overlay, light, nx, ny, nz
					);
				}
			}
		}

		final float[] core = voxels.core;
		if (core != null && sizeMultiplier == 1.0F && reach == null && splitOff <= 0.0F && SlipView.active == null) {
			float cy = core[1], hy = core[4];
			if (nozzle && loose > 0.0F) {
				// the limb thrusters: the dark inside stops where the limb comes loose
				final float top = core[1] - core[4];
				final float bottom = Mth.lerp(loose, core[1] + core[4], top + 2.0F * core[4] * LOOSE_FROM);
				cy = (top + bottom) * 0.5F;
				hy = (bottom - top) * 0.5F;
			}
			final float cx = core[0], cz = core[2];
			final float hx = core[3], hz = core[5];
			final float wx = xx * cx + yx * cy + zx * cz + tx;
			final float wy = xy * cx + yy * cy + zy * cz + ty;
			final float wz = xz * cx + yz * cy + zz * cz + tz;
			for (int corner = 0; corner < 8; corner++) {
				final float sx = (corner & 1) != 0 ? hx : -hx;
				final float sy = (corner & 2) != 0 ? hy : -hy;
				final float sz = (corner & 4) != 0 ? hz : -hz;
				corners[corner * 3] = wx + xx * sx + yx * sy + zx * sz;
				corners[corner * 3 + 1] = wy + xy * sx + yy * sy + zy * sz;
				corners[corner * 3 + 2] = wz + xz * sx + yz * sy + zz * sz;
			}
			final int coreColor = (alpha << 24)
				| ((int) (red * CORE_SHADE) << 16)
				| ((int) (green * CORE_SHADE) << 8)
				| (int) (blue * CORE_SHADE);
			for (int face = 0; face < 6; face++) {
				for (int corner : FACE_CORNERS[face]) {
					buffer.addVertex(
						corners[corner * 3], corners[corner * 3 + 1], corners[corner * 3 + 2],
						coreColor, core[6], core[7], overlay, light,
						normals[face * 3], normals[face * 3 + 1], normals[face * 3 + 2]
					);
				}
			}
		}
	}

	// ------------------------------------------------------------------ the glow

	/** How bright the core's light is next to the band's (the core shows only in the thin gaps, so it can be strong). */
	private static final float CORE_GLOW = 1.0F;
	/** Cubes in the sweeping band light up a little bigger than they are, so the light wraps them. */
	private static final float BAND_SHELL = 1.16F;
	/** How much of a body's surface is gap (light showing through) with the cubes at their normal size. */
	private static final float GAP_LIGHT = 0.29F;

	/**
	 * The light of a resting body: the glowing cores seen between the cubes, and the cubes the
	 * sweeping band is passing over. Walks the posed model exactly like {@link #renderModel}.
	 */
	public static void renderGlow(
		final ModelPart root, final PoseStack.Pose pose, final VertexConsumer buffer, final BodyGlow glow,
		final float time, final float sizeMultiplier, final boolean cores, final VoxelLevels.Detail detail
	) {
		renderGlow(root, pose, buffer, glow, time, sizeMultiplier, cores, detail, null);
	}

	public static void renderGlow(
		final ModelPart root, final PoseStack.Pose pose, final VertexConsumer buffer, final BodyGlow glow,
		final float time, final float sizeMultiplier, final boolean cores, final VoxelLevels.Detail detail, final @Nullable Tool tool
	) {
		final PoseStack poseStack = new PoseStack();
		poseStack.last().set(pose);
		glowPart(root, poseStack, buffer, glow, time, sizeMultiplier, cores, detail, tool, false);
	}

	public static void glowPart(
		final ModelPart part, final PoseStack poseStack, final VertexConsumer buffer, final BodyGlow glow,
		final float time, final float sizeMultiplier, final boolean cores, final VoxelLevels.Detail detail
	) {
		glowPart(part, poseStack, buffer, glow, time, sizeMultiplier, cores, detail, null, false);
	}

	public static void glowPart(
		final ModelPart part, final PoseStack poseStack, final VertexConsumer buffer, final BodyGlow glow,
		final float time, final float sizeMultiplier, final boolean cores, final VoxelLevels.Detail detail,
		final @Nullable Tool tool, final boolean inToolArm
	) {
		if (!part.visible || VoxelStretch.stretches(part)) {
			return; // (a stretched grapple arm has its own light, along the strand)
		}
		final boolean toolArm = inToolArm || tool != null && part == tool.arm();
		final float toolness = toolArm && tool != null && detail.level() == 0 ? Mth.clamp(tool.pose().toolness(), 0.0F, 1.0F) : 0.0F;
		final ModelPartAccessor access = (ModelPartAccessor) (Object) part;
		final List<ModelPart.Cube> cubes = access.nanotech$getCubes();
		final Map<String, ModelPart> children = access.nanotech$getChildren();
		if (cubes.isEmpty() && children.isEmpty()) {
			return;
		}
		poseStack.pushPose();
		part.translateAndRotate(poseStack);
		if (!part.skipDraw) {
			for (ModelPart.Cube cube : cubes) {
				glowCube(everyCube ? VoxelCube.of(cube) : VoxelCube.of(cube, detail.texture(), detail.level()), poseStack.last(), buffer, glow, time, sizeMultiplier, cores, detail.open(), toolness);
			}
		}
		for (ModelPart child : children.values()) {
			glowPart(child, poseStack, buffer, glow, time, sizeMultiplier, cores, detail, tool, toolArm);
		}
		poseStack.popPose();
	}

	/**
	 * @param toolness how much of this box's forearm has gone into a nano tool: that much of its core's light
	 *                 goes (the cut follows the forearm), and the forearm's cubes skip the sweeping band
	 */
	private static void glowCube(
		final VoxelCube voxels, final PoseStack.Pose pose, final VertexConsumer buffer, final BodyGlow glow,
		final float time, final float sizeMultiplier, final boolean cores, final float open, final float toolness
	) {
		final Matrix4f m = pose.pose();
		final float xx = m.m00() / 16.0F, xy = m.m01() / 16.0F, xz = m.m02() / 16.0F;
		final float yx = m.m10() / 16.0F, yy = m.m11() / 16.0F, yz = m.m12() / 16.0F;
		final float zx = m.m20() / 16.0F, zy = m.m21() / 16.0F, zz = m.m22() / 16.0F;
		final float tx = m.m30(), ty = m.m31(), tz = m.m32();
		final float[] axes = new float[9];

		final float[] core = voxels.core;
		if (cores && core != null && sizeMultiplier == 1.0F && glow.core() > 0.004F && splitOff <= 0.0F) {
			// a hair bigger than the dark core, so it is never hidden behind it, only behind the cubes
			final float grow = 1.004F;
			final float top = core[1] - core[4];
			final float bottom = Mth.lerp(toolness, core[1] + core[4], Math.max(top, voxels.box[1]));
			final float cx = core[0], cy = (top + bottom) * 0.5F, cz = core[2];
			final float hx = core[3] * grow, hy = (bottom - top) * 0.5F * grow, hz = core[5] * grow;
			axes[0] = xx * hx; axes[1] = xy * hx; axes[2] = xz * hx;
			axes[3] = yx * hy; axes[4] = yy * hy; axes[5] = yz * hy;
			axes[6] = zx * hz; axes[7] = zy * hz; axes[8] = zz * hz;
			final float wx = xx * cx + yx * cy + zx * cz + tx;
			final float wy = xy * cx + yy * cy + zy * cz + ty;
			final float wz = xz * cx + yz * cy + zz * cz + tz;
			final float lift = glow.band(wy - glow.feetY()) * 0.8F;
			if (open > 0.01F) {
				Glow.box(buffer, wx, wy, wz, axes, Glow.color((glow.core() * CORE_GLOW + lift) * open, lift * 0.5F, glow.violet(), glow.tint()));
			}
			if (open < 0.99F) {
				// Farther away the gaps close up, so their light is spread over the whole part instead:
				// about as much as showed through them (a box just around the part and its outer layer).
				final float[] box = voxels.box;
				final float pad = 0.4F;
				final float bx = box[3] + pad, by = box[4] + pad, bz = box[5] + pad;
				final float[] shell = {
					xx * bx, xy * bx, xz * bx,
					yx * by, yy * by, yz * by,
					zx * bz, zy * bz, zz * bz
				};
				final float sx = xx * box[0] + yx * box[1] + zx * box[2] + tx;
				final float sy = xy * box[0] + yy * box[1] + zy * box[2] + ty;
				final float sz = xz * box[0] + yz * box[1] + zz * box[2] + tz;
				Glow.box(buffer, sx, sy, sz, shell, Glow.color((glow.core() * CORE_GLOW + lift) * GAP_LIGHT * (1.0F - open), lift * 0.5F, glow.violet(), glow.tint()));
			}
		}

		if (glow.scanStrength() <= 0.004F) {
			return;
		}
		final float fill = voxels.fill(NanoSettings.cubeFill, open) * sizeMultiplier * BAND_SHELL;
		final boolean shimmer = NanoSettings.shimmer;
		final float[] data = voxels.data;
		for (int n = 0; n < voxels.count; n++) {
			final int o = n * VoxelCube.STRIDE;
			if (splitOff > 0.0F && splitAt(n) < splitOff) {
				continue; // away with the decoy: see-through
			}
			float cx = data[o];
			float cy = data[o + 1];
			float cz = data[o + 2];
			if (shimmer) {
				final float drift = SHIMMER_DISTANCE * Mth.sin(time * 0.17F + data[o + VoxelCube.PHASE]);
				cx += data[o + VoxelCube.OUTWARD] * drift;
				cy += data[o + VoxelCube.OUTWARD + 1] * drift;
				cz += data[o + VoxelCube.OUTWARD + 2] * drift;
			}
			if (toolness > 0.0F && data[o + 1] > voxels.box[1]) {
				continue; // a forearm cube that's off being a tool
			}
			final float wy = xy * cx + yy * cy + zy * cz + ty;
			final float band = glow.band(wy - glow.feetY());
			if (band < 0.03F) {
				continue;
			}
			final float wx = xx * cx + yx * cy + zx * cz + tx;
			final float wz = xz * cx + yz * cy + zz * cz + tz;
			final float hx = data[o + VoxelCube.HALF] * fill;
			final float hy = data[o + VoxelCube.HALF + 1] * fill;
			final float hz = data[o + VoxelCube.HALF + 2] * fill;
			axes[0] = xx * hx; axes[1] = xy * hx; axes[2] = xz * hx;
			axes[3] = yx * hy; axes[4] = yy * hy; axes[5] = yz * hy;
			axes[6] = zx * hz; axes[7] = zy * hz; axes[8] = zz * hz;
			Glow.box(buffer, wx, wy, wz, axes, Glow.color(band * 0.75F, band * 0.65F, glow.violet(), glow.tint()));
		}
	}

}
