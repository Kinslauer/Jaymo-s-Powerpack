package com.jaymospowers.client.power.nanite.voxel;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.look.Glow;
import com.jaymospowers.client.power.nanite.look.NaniteArmor;
import com.jaymospowers.client.power.nanite.look.Pixels;
import com.jaymospowers.client.power.nanite.look.SuitLook;
import com.jaymospowers.client.power.nanite.mixin.ModelPartAccessor;
import com.jaymospowers.power.nanite.form.Looks;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Suited up. The suit is built around whatever armor you wear: every armor slot you leave empty gets a nanite
 * piece (the same shape as real armor, see {@link NaniteArmor}), and the nanites add what real armor leaves
 * open: a mask over your face (a dark faceplate with two glowing eye slits) and gauntlets from the elbows
 * down. Your skin's outer layers (hat, jacket, sleeves, trouser legs) fold away under it all.
 *
 * Going on, it ripples out from the back unit between the shoulders (Andy's nanite suit pick a3, {@link
 * com.jaymospowers.client.power.nanite.look.BackUnitLook}): the nanite pieces grow into place a cube at a time, with a flash
 * of light, and the face and forearms flip over into plates. Coming off, it lets go the same way, back into the unit.
 *
 * Three kinds of drawing, each told apart by {@link Frame}:
 *  - the skin: the normal cube pass leaves out the cubes that are mask or gauntlet now ({@link #active} tells
 *    it which), and the plates are drawn in a pass of their own (plain tiles, given their colors), then their light
 *  - a nanite armor piece: its cubes grow into place as the ripple passes, and its light lines glow
 *  - real armor: drawn as it always is
 */
public final class SuitRenderer {
	private SuitRenderer() {
	}

	/** How fast the change runs out from the back unit (blocks a second), and how long each cube takes to change. */
	private static final float RIPPLE_SPEED = 1.7F;
	private static final float FLIP_TIME = 0.2F;
	/** First person (just your arm): the whole arm changes over this long. */
	private static final float ARM_TIME = 0.35F;
	/** Plates sit a hair apart, so the machined tiles still read as separate plates. */
	private static final float PLATE_FILL = 0.97F;
	/** Where the elbow is, in the arm's own pixels: below it, the gauntlet (real armor's sleeves stop about here). */
	private static final float ELBOW = 3.0F;
	/** The wrist: a band of light around each gauntlet. */
	private static final float WRIST = 6.5F;

	/** What a part does when suiting up. */
	static final int UNTOUCHED = 0;
	static final int OVERLAY = 2;
	static final int ARMOR = 3;
	static final int MASK = 4;
	static final int GAUNTLET = 5;
	static final int WHOLE = 6;

	private static final int FACEPLATE = 0xFF20242C;
	private static final int VISOR = 0xFF0C1C24;
	private static final int GAUNTLET_BASE = 0xFF3A404A;
	private static final int GAUNTLET_EDGE = 0xFF626C7A;
	private static final int GAUNTLET_SEAM = 0xFF21252C;

	/** The suit of the model being drawn right now (set around a draw), or null. */
	static @Nullable Frame active;

	/** One player's suit for one draw: how far along the change is, and which parts do what. */
	public static final class Frame {
		final SuitLook.Pose pose;
		final Set<ModelPart> overlays;
		final @Nullable ModelPart head;
		final Set<ModelPart> arms;
		final boolean uniform;
		/** A nanite armor piece (its texture tells which of its cubes glow). */
		final boolean armor;
		final @Nullable Identifier texture;
		/** A nanite armor piece's model (to tell which piece a part belongs to), or null. */
		@Nullable PlayerModel model;
		/** Which pieces carry suit enchantments (bits from SuitRules.bit): those shimmer violet, the way enchanted armor glints. */
		int glint;
		/** Just soaked an enchanted book in: the whole suit flashes violet (0 to 1). */
		float flash;
		/** Atmospheric reentry heat on the suit's plates (0 to 1). */
		float heat;
		/** The suit's colors (SuitColors, packed): the plates' and the lights'. */
		int colors;
		/** How the suit looks beside its colors (Looks, packed): its plates' style, its chest light, its eyes, its pattern. */
		int looks;
		private float fromX;
		private float fromY;
		private float fromZ;
		/** Model blocks per camera-space unit, as a normal-sized player in the world (1 there). */
		private float perBlock = 1.0F;

		Frame(final SuitLook.Pose pose, final Set<ModelPart> overlays, final @Nullable ModelPart head, final Set<ModelPart> arms,
			final boolean uniform, final boolean armor, final @Nullable Identifier texture) {
			this.pose = pose;
			this.overlays = overlays;
			this.head = head;
			this.arms = arms;
			this.uniform = uniform;
			this.armor = armor;
			this.texture = texture;
		}

		/**
		 * Where the back unit is (camera space), from the model's own placement: the ripple starts there. Also how big the
		 * model is drawn, so the ripple takes the same time on a player in the world as on the one in your inventory
		 * screen (drawn many times bigger, which used to leave its nanite armor waiting for a ripple that never came).
		 */
		void place(final PoseStack.Pose root) {
			final Vector3f from = root.pose().transformPosition(com.jaymospowers.client.power.nanite.look.BackUnitLook.RIPPLE_X / 16.0F,
				com.jaymospowers.client.power.nanite.look.BackUnitLook.RIPPLE_Y / 16.0F, com.jaymospowers.client.power.nanite.look.BackUnitLook.RIPPLE_Z / 16.0F,
				new Vector3f());
			this.fromX = from.x;
			this.fromY = from.y;
			this.fromZ = from.z;
			final float size = root.pose().transformDirection(0.0F, 1.0F, 0.0F, new Vector3f()).length();
			this.perBlock = size > 1.0E-4F ? 0.9375F / size : 1.0F;
		}

		/** The skin's hat and trouser layers (the hat follows the helmet, the trousers the legs; the rest the chest). */
		@Nullable ModelPart hat;
		Set<ModelPart> pants = Set.of();
		/** The suit piece (SuitRules.bit) of the part being drawn, set as its role is worked out (0: the suit as a whole). */
		private int bit;

		/** How far this cube (camera space) has changed: 0 not yet, 1 done (by its own piece, when pieces are called one by one). */
		float maskProgress(float y) {
			float height = Math.clamp(-y / 8, 0, 1);
			boolean on = (pose.pieces() & 1) != 0;
			float flow = smooth((pose.since()[0] - (on ? height : 1 - height) * 0.35F) / FLIP_TIME);
			return on ? flow : 1 - flow;
		}

		float progress(final float wx, final float wy, final float wz) {
			final SuitLook.Pose pose = this.pose.piece(this.bit);
			float done;
			if (this.uniform) {
				done = smooth(pose.seconds() / ARM_TIME);
			} else {
				final float dx = wx - this.fromX;
				final float dy = wy - this.fromY;
				final float dz = wz - this.fromZ;
				final float arrive = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) * this.perBlock / RIPPLE_SPEED;
				done = smooth((pose.seconds() - arrive) / FLIP_TIME);
			}
			return pose.on() ? done : 1.0F - done;
		}

		/** The style of the suit's plates (Looks.LAYERED and the rest; the layered plates themselves are the Rig's, see RigSuit). */
		public int style() {
			return Looks.style(this.looks);
		}

		/** A worn piece's sleeve: -1 the right (its outside toward -x), 1 the left, 0 not a sleeve. */
		int arm(final ModelPart part) {
			final PlayerModel model = this.model;
			if (!this.armor || model == null) {
				return 0;
			}
			return part == model.rightArm ? -1 : part == model.leftArm ? 1 : 0;
		}

		/** Which of the suit's pieces a part of a nanite armor piece's model is part of (a bit from SuitRules.bit; 0: none). */
		int piece(final ModelPart part) {
			final PlayerModel model = this.model;
			if (model == null) {
				return 0;
			}
			final boolean leggings = this.texture != null && this.texture.getPath().contains("humanoid_leggings");
			if (part == model.head || part == model.hat) {
				return 1;
			}
			if (part == model.body || part == model.rightArm || part == model.leftArm) {
				return leggings ? 4 : 2;
			}
			if (part == model.rightLeg || part == model.leftLeg) {
				return leggings ? 4 : 8;
			}
			return 0;
		}

		/** What this part does when suiting up (and which piece's call it follows). */
		int role(final ModelPart part) {
			if (this.armor) {
				this.bit = this.piece(part);
				return ARMOR;
			}
			if (this.overlays.contains(part)) {
				this.bit = this.overlayPiece(part);
				return OVERLAY;
			}
			if (this.uniform) {
				this.bit = com.jaymospowers.power.nanite.form.NanoAttachments.SUIT_GLOVES; // your own arm in first person: the glove's gauntlet
				return WHOLE;
			}
			if (part == this.head) {
				this.bit = 1;
				return MASK;
			}
			this.bit = this.arms.contains(part) ? com.jaymospowers.power.nanite.form.NanoAttachments.SUIT_GLOVES : 0;
			return this.bit != 0 ? GAUNTLET : UNTOUCHED;
		}

		/** The skin's folding layers: the hat goes with the helmet, the jacket and sleeves with the chest, the trousers with the legs. */
		private int overlayPiece(final ModelPart part) {
			return part == this.hat ? 1 : this.pants.contains(part) ? 4 : 2;
		}
	}

	/**
	 * The suit to draw for this model: the skin's (the mask, gauntlets and folding layers), a nanite armor piece's,
	 * or none (real armor, a trim, or not suited).
	 *
	 * @param skinPass whether this is the body's own skin (armor passes are drawn on the armor's own models)
	 */
	public static @Nullable Frame frame(final Model model, final Object state, final @Nullable Identifier texture, final boolean skinPass) {
		if (!(model instanceof PlayerModel player) || !(state instanceof FabricRenderState data)) {
			return null;
		}
		final SuitLook.Pose pose = data.getData(CloudRegistry.SUIT);
		if (pose == null || !pose.any()) {
			return null;
		}
		if (!skinPass) {
			if (!NaniteArmor.isNanite(texture)) {
				return null;
			}
			final Frame armor = new Frame(pose, Set.of(), null, Set.of(), false, true, texture);
			armor.model = player;
			final Integer glint = data.getData(CloudRegistry.SUIT_GLINT);
			armor.glint = glint != null ? glint : 0;
			final Float flash = data.getData(CloudRegistry.SUIT_FLASH);
			armor.flash = flash != null ? flash : 0.0F;
			final Float heat = data.getData(CloudRegistry.SUIT_HEAT);
			armor.heat = heat != null ? heat : 0.0F;
			armor.colors = colors(data);
			armor.looks = looks(data);
			return armor;
		}
		final Frame skin = new Frame(pose, Set.of(player.hat, player.jacket, player.leftSleeve, player.rightSleeve, player.leftPants, player.rightPants),
			player.head, Set.of(player.rightArm, player.leftArm), false, false, texture);
		skin.model = player;
		skin.hat = player.hat;
		skin.pants = Set.of(player.leftPants, player.rightPants);
		final Float heat = data.getData(CloudRegistry.SUIT_HEAT);
		skin.heat = heat != null ? heat : 0.0F;
		skin.colors = colors(data);
		skin.looks = looks(data);
		return skin;
	}

	private static int colors(final FabricRenderState data) {
		final Integer colors = data.getData(CloudRegistry.SUIT_COLORS);
		return colors != null ? colors : 0;
	}

	private static int looks(final FabricRenderState data) {
		final Integer looks = data.getData(CloudRegistry.LOOKS);
		return looks != null ? looks : 0;
	}

	/** Your own arm in first person (no ripple: the whole arm turns into a gauntlet together). */
	public static @Nullable Frame arm(final PlayerModel model, final SuitLook.Pose pose, final @Nullable Identifier skin) {
		if (!pose.any()) {
			return null;
		}
		final Frame frame = new Frame(pose, Set.of(model.leftSleeve, model.rightSleeve), null, Set.of(), true, false, skin);
		final net.minecraft.client.player.LocalPlayer self = net.minecraft.client.Minecraft.getInstance().player;
		frame.model = model;
		frame.colors = self != null ? com.jaymospowers.power.nanite.form.SuitColors.of(self) : 0;
		frame.looks = self != null ? Looks.of(self) : 0;
		return frame;
	}

	/** Around a normal cube pass: the cubes that are plates now are left out of it. */
	public static void begin(final @Nullable Frame frame, final PoseStack.Pose root) {
		if (frame != null) {
			frame.place(root);
		}
		active = frame;
	}

	public static void end() {
		active = null;
	}

	/** Is this cube (in its part's own pixels) part of the mask or a gauntlet? */
	private static boolean plated(final int role, final float x, final float y, final float z, final float[] box) {
		return role == WHOLE || role == MASK && z < box[2] - box[5] + 1.0F || role == GAUNTLET && y > ELBOW;
	}

	/** A heavy suit's or a symbiote's armor pieces: one solid slab, their cubes all but touching and holding still. */
	static boolean solid(final Frame frame, final int role) {
		final int style = frame.style();
		return role == ARMOR && (style == Looks.HEAVY || style == Looks.SYMBIOTE);
	}

	/**
	 * The normal pass: how big to draw this cube (0 = leave it out: a plate now, a folded-away layer, or armor not formed yet).
	 * {@code fill}: the share of its slot a cube usually fills.
	 */
	static float skinScale(final Frame frame, final int role, final float wx, final float wy, final float wz,
		final float x, final float y, final float z, final float[] box, final float fill) {
		if (role == UNTOUCHED) {
			return 1.0F;
		}
		if (role == ARMOR) {
			// grows into place, overshooting a little as it lands (a heavy suit's or a symbiote's cubes close up, all but
			// touching; the lights' picture is drawn a little bigger, so they still sit proud of the plates)
			final float p = frame.progress(wx, wy, wz);
			final float target = NaniteArmor.isLights(frame.texture) ? 0.995F : 0.985F;
			final float solid = solid(frame, role) && fill > 0.0F ? Math.max(1.0F, target / fill) : 1.0F;
			return p <= 0.02F ? 0.0F : p * (1.0F + 0.25F * Mth.sin(p * Mth.PI)) * solid;
		}
		if (role == OVERLAY) {
			final float p = frame.progress(wx, wy, wz);
			return p >= 0.98F ? 0.0F : 1.0F - p;
		}
		if (!plated(role, x, y, z, box)) {
			return 1.0F;
		}
		// swells a little as the change reaches it, then flips over to a plate
		final float p = role == MASK ? frame.maskProgress(y) : frame.progress(wx, wy, wz);
		return p >= 0.5F ? 0.0F : 1.0F + 0.35F * Mth.sin(p * Mth.PI);
	}

	// ------------------------------------------------------------------ the plates (mask and gauntlets)

	public static void renderPlates(
		final ModelPart root, final PoseStack.Pose pose, final VertexConsumer buffer, final int light, final int overlay,
		final Frame frame, final VoxelLevels.Detail detail, final boolean tiled
	) {
		frame.place(pose);
		final PoseStack poseStack = new PoseStack();
		poseStack.last().set(pose);
		platePart(root, poseStack, buffer, light, overlay, frame, detail, tiled);
	}

	/** Your first-person arm's plates. */
	public static void renderPlatesPart(
		final ModelPart part, final PoseStack poseStack, final VertexConsumer buffer, final int light, final int overlay,
		final Frame frame, final VoxelLevels.Detail detail, final boolean tiled
	) {
		platePart(part, poseStack, buffer, light, overlay, frame, detail, tiled);
	}

	private static final ModelPart.Cube TILE = new ModelPart.Cube(0, 0, -0.5F, -0.5F, -0.5F, 1, 1, 1,
		0, 0, 0, false, 8, 8, java.util.EnumSet.allOf(net.minecraft.core.Direction.class));

	private static void tile(PoseStack stack, VertexConsumer out, int light, int overlay, int color,
		float x, float y, float z, float width, float height, float depth) {
		stack.pushPose();
		stack.translate(x / 16, y / 16, z / 16);
		stack.scale(width, height, depth);
		TILE.compile(stack.last(), out, light, overlay, color);
		stack.popPose();
	}

	private static void fittings(ModelPart part, PoseStack stack, VertexConsumer out, int light, int overlay, Frame frame) {
		if (frame.armor || frame.model == null || !frame.pose.on()) return;
		int rim = plate(frame.colors, GAUNTLET_EDGE, 1, frame.style());
		if (part == frame.model.body && (frame.pose.pieces() & 1) == 0) {
			float h = Math.min(1, frame.pose.since()[0] * 4);
			if (h > 0) {
				tile(stack, out, light, overlay, rim, 0, 0, -2.5F, 7, h, 1);
				tile(stack, out, light, overlay, rim, 0, 0, 2.5F, 7, h, 1);
				for (int x = -3; x <= 3; x += 6) tile(stack, out, light, overlay, rim, x, 0, 0, 1, h, 4);
			}
		}
		if (frame.pose.offer() != 0 && part == (frame.pose.right() ? frame.model.leftArm : frame.model.rightArm)) {
			float x = frame.pose.right() ? 1 : -1;
			float width = frame.pose.offer() == 2 ? 5 : 3;
			tile(stack, out, light, overlay, rim, x, 11, -2, width, 3, 1);
			tile(stack, out, light, overlay, visorColor(frame.colors, frame.style()), x, 11, -2.6F, width - 1, 1, 0.5F);
		}
		float progress = frame.pose.shield();
		if (progress <= 0 || part != (frame.pose.right() ? frame.model.rightArm : frame.model.leftArm)) return;
		int side = frame.pose.right() ? -1 : 1;
		int base = plate(frame.colors, GAUNTLET_BASE, 0.7F, frame.style());
		// Two streams race up and down the forearm, then join into a solid faceted face.
		int rows = com.jaymospowers.client.LowEndMode.on() ? 2 : 4;
		for (int row = 0; row < rows; row++) {
			float t = (row + 0.5F) / rows;
			float fill = Math.clamp(progress * 2 - t, 0, 1);
			if (fill <= 0) continue;
			for (int sign = -1; sign <= 1; sign += 2) {
				tile(stack, out, light, overlay, row == rows - 1 ? rim : base,
					side * (1 + 3 * fill), 6 + sign * t * 7 * fill, 0, 1.5F * fill, 7F / rows * fill, (11 - 4 * t * t) * fill);
			}
		}
	}

	private static void platePart(
		final ModelPart part, final PoseStack poseStack, final VertexConsumer buffer, final int light, final int overlay,
		final Frame frame, final VoxelLevels.Detail detail, final boolean tiled
	) {
		if (!part.visible || VoxelStretch.stretches(part)) {
			return; // (a stretched grapple arm draws only its own cubes)
		}
		final ModelPartAccessor access = (ModelPartAccessor) (Object) part;
		final List<ModelPart.Cube> cubes = access.nanotech$getCubes();
		final Map<String, ModelPart> children = access.nanotech$getChildren();
		poseStack.pushPose();
		part.translateAndRotate(poseStack);
		fittings(part, poseStack, buffer, light, overlay, frame);
		final int role = frame.role(part);
		if (!part.skipDraw && (role == MASK || role == GAUNTLET || role == WHOLE)) {
			for (ModelPart.Cube cube : cubes) {
				drawPlates(VoxelCube.of(cube, detail.texture(), detail.level()), role, poseStack.last(), buffer, light, overlay, frame, tiled);
			}
		}
		for (ModelPart child : children.values()) {
			platePart(child, poseStack, buffer, light, overlay, frame, detail, tiled);
		}
		poseStack.popPose();
	}

	private static void drawPlates(
		final VoxelCube voxels, final int role, final PoseStack.Pose pose, final VertexConsumer buffer, final int light, final int overlay,
		final Frame frame, final boolean tiled
	) {
		if (voxels.count == 0) {
			return;
		}
		final Matrix4f m = pose.pose();
		final float xx = m.m00() / 16.0F, xy = m.m01() / 16.0F, xz = m.m02() / 16.0F;
		final float yx = m.m10() / 16.0F, yy = m.m11() / 16.0F, yz = m.m12() / 16.0F;
		final float zx = m.m20() / 16.0F, zy = m.m21() / 16.0F, zz = m.m22() / 16.0F;
		final float tx = m.m30(), ty = m.m31(), tz = m.m32();
		final float[] normals = new float[18];
		final Vector3f scratch = new Vector3f();
		for (int face = 0; face < 6; face++) {
			pose.transformNormal(FACE_NORMALS[face][0], FACE_NORMALS[face][1], FACE_NORMALS[face][2], scratch);
			normals[face * 3] = scratch.x();
			normals[face * 3 + 1] = scratch.y();
			normals[face * 3 + 2] = scratch.z();
		}
		final boolean upsideDown = m.m11() > 0.0F;
		final float half = tiled ? 0.5F : 0.0F;
		final float[] data = voxels.data;
		final float[] box = voxels.box;
		final boolean fine = voxels.merge == 1;
		final float[] corners = new float[24];
		for (int n = 0; n < voxels.count; n++) {
			final int o = n * VoxelCube.STRIDE;
			final float cx = data[o];
			final float cy = data[o + 1];
			final float cz = data[o + 2];
			if (!plated(role, cx, cy, cz, box)) {
				continue;
			}
			final float wx = xx * cx + yx * cy + zx * cz + tx;
			final float wy = xy * cx + yy * cy + zy * cz + ty;
			final float wz = xz * cx + yz * cy + zz * cz + tz;
			final float p = role == MASK ? frame.maskProgress(cy) : frame.progress(wx, wy, wz);
			if (p < 0.5F) {
				continue;
			}
			final float grow = PLATE_FILL * (1.0F + 0.35F * Mth.sin(p * Mth.PI));
			final int style = frame.style();
			final int color;
			if (role == MASK) {
				color = fine && eyes(frame, cx, cy) ? visorColor(frame.colors, style) : plate(frame.colors, FACEPLATE, 0.33F, style);
			} else if (cy > box[1] + box[4] - 1.0F) {
				color = plate(frame.colors, GAUNTLET_SEAM, 0.35F, style); // the palm and knuckles
			} else if (Math.abs(cy - WRIST) < 0.5F) {
				color = plate(frame.colors, GAUNTLET_SEAM, 0.35F, style);
			} else {
				color = edge(cx, cy, cz, box) ? plate(frame.colors, GAUNTLET_EDGE, 1.0F, style) : plate(frame.colors, GAUNTLET_BASE, 0.6F, style);
			}
			final float hx = data[o + VoxelCube.HALF] * grow;
			final float hy = data[o + VoxelCube.HALF + 1] * grow;
			final float hz = data[o + VoxelCube.HALF + 2] * grow;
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
			final int mask = (int) data[o + VoxelCube.FACES];
			for (int face = 0; face < 6; face++) {
				if ((mask & (1 << face)) == 0) {
					continue;
				}
				final int[] faceCorners = FACE_CORNERS[face];
				for (int k = 0; k < 4; k++) {
					final int corner = faceCorners[k];
					final float u = half > 0.0F ? (k == 0 || k == 3 ? 0.5F - half : 0.5F + half) : 0.5F;
					final float v = half > 0.0F ? ((k < 2) != upsideDown ? 0.5F - half : 0.5F + half) : 0.5F;
					buffer.addVertex(corners[corner * 3], corners[corner * 3 + 1], corners[corner * 3 + 2], color, u, v, overlay, light,
						normals[face * 3], normals[face * 3 + 1], normals[face * 3 + 2]);
				}
			}
		}
	}

	/**
	 * A plate's color: the suit's own shade, or that shade of the player's plate color ({@code level}: how bright the
	 * shade is next to the plates' brightest edges, the way the armor pieces' gray picture is painted).
	 */
	private static int plate(final int colors, final int own, final float level, final int style) {
		final int index = com.jaymospowers.power.nanite.form.SuitColors.plates(colors);
		if (style == Looks.SYMBIOTE) {
			// near black, with only a hint of the plates' color
			return index == 0 ? 0xFF101217 : 0xFF000000 | times(com.jaymospowers.power.nanite.form.SuitColors.plateTint(index), 0.16F);
		}
		final int rgb = index == 0 ? own & 0xFFFFFF : times(com.jaymospowers.power.nanite.form.SuitColors.plateTint(index), level);
		return 0xFF000000 | (style == Looks.HEAVY ? times(rgb, 0.82F) : rgb);
	}

	/** The suit's plates as its cape and companion take them (RGB): dark like a gauntlet's, or its plates' color. */
	public static int capeColor(final int colors, final int style) {
		return plate(colors, GAUNTLET_BASE, 0.6F, style) & 0xFFFFFF;
	}

	/** The lights' color: the suit's (a symbiote's, unless picked: white). */
	private static int lightRgb(final int colors, final int style) {
		final int index = com.jaymospowers.power.nanite.form.SuitColors.lights(colors);
		return style == Looks.SYMBIOTE && index == 0 ? 0xFFFFFF : com.jaymospowers.power.nanite.form.SuitColors.lightColor(index);
	}

	/** How bright the suit's lights are for its style: a heavy suit's dimmer, a symbiote's dim. */
	private static float lightLevel(final int style) {
		return style == Looks.HEAVY ? 0.72F : style == Looks.SYMBIOTE ? 0.5F : 1.0F;
	}

	/**
	 * On the faceplate: the eyes (the slits, a symbiote's big slanting ones, or whichever were picked, whatever the style).
	 * {@code x} across the face from its middle, {@code y} up from the chin (pixels, negative).
	 */
	private static boolean eyes(final Frame frame, final float x, final float y) {
		final int picked = Looks.Part.EYES.in(frame.looks);
		if (picked != Looks.EYES_SLITS) {
			return Looks.eyeShape(picked, x, y);
		}
		if (frame.style() != Looks.SYMBIOTE) {
			return visor(x, y);
		}
		final float ax = Math.abs(x);
		if (Math.abs(y + 4.5F) < 0.5F) {
			return ax > 2.0F; // the outer corners sweep up
		}
		if (Math.abs(y + 3.5F) < 0.5F) {
			return ax > 1.0F;
		}
		return Math.abs(y + 2.5F) < 0.5F && ax > 1.0F && ax < 3.0F;
	}

	/** Under the eyes' light: a dark shade of the lights' color (a symbiote's big eyes: white). */
	private static int visorColor(final int colors, final int style) {
		if (style == Looks.SYMBIOTE) {
			return 0xFFE8ECF0;
		}
		final int index = com.jaymospowers.power.nanite.form.SuitColors.lights(colors);
		return index == 0 ? VISOR : 0xFF000000 | times(com.jaymospowers.power.nanite.form.SuitColors.lightColor(index), 0.2F);
	}

	private static int times(final int rgb, final float by) {
		final int r = Math.min(255, Math.round(((rgb >> 16) & 0xFF) * by));
		final int g = Math.min(255, Math.round(((rgb >> 8) & 0xFF) * by));
		final int b = Math.min(255, Math.round((rgb & 0xFF) * by));
		return r << 16 | g << 8 | b;
	}

	/** On the faceplate: the two eye slits (where a skin's eyes are). */
	private static boolean visor(final float x, final float y) {
		final float ax = Math.abs(x);
		return Math.abs(y + 3.5F) < 0.5F && ax > 1.0F && ax < 3.0F;
	}

	// ------------------------------------------------------------------ the light

	/** The skin's light (the eye slits, the wrist bands, the flash of the change), or a nanite armor piece's (its light lines). */
	public static void renderGlow(final ModelPart root, final PoseStack.Pose pose, final VertexConsumer buffer, final Frame frame,
		final VoxelLevels.Detail detail, final float time) {
		frame.place(pose);
		final PoseStack poseStack = new PoseStack();
		poseStack.last().set(pose);
		glowPart(root, poseStack, buffer, frame, detail, time);
	}

	public static void renderGlowPart(final ModelPart part, final PoseStack poseStack, final VertexConsumer buffer, final Frame frame,
		final VoxelLevels.Detail detail, final float time) {
		glowPart(part, poseStack, buffer, frame, detail, time);
	}

	private static void glowPart(final ModelPart part, final PoseStack poseStack, final VertexConsumer buffer, final Frame frame,
		final VoxelLevels.Detail detail, final float time) {
		if (!part.visible || VoxelStretch.stretches(part)) {
			return; // (a stretched grapple arm draws only its own cubes)
		}
		final ModelPartAccessor access = (ModelPartAccessor) (Object) part;
		poseStack.pushPose();
		part.translateAndRotate(poseStack);
		final int role = frame.role(part);
		if (!part.skipDraw && (role == MASK || role == GAUNTLET || role == WHOLE || role == ARMOR)) {
			final boolean glint = role == ARMOR && (frame.glint & frame.piece(part)) != 0;
			final int arm = frame.arm(part);
			for (ModelPart.Cube cube : access.nanotech$getCubes()) {
				glowCube(VoxelCube.of(cube, detail.texture(), detail.level()), role, poseStack.last(), buffer, frame, time, glint, arm);
			}
		}
		for (ModelPart child : access.nanotech$getChildren().values()) {
			glowPart(child, poseStack, buffer, frame, detail, time);
		}
		poseStack.popPose();
	}

	/** An enchanted piece's shimmer: a band of violet light that sweeps slowly up across it (blocks, per tick, band's share). */
	private static final float GLINT_SPACING = 1.5F;
	private static final float GLINT_SPEED = 0.016F;
	private static final float GLINT_BAND = 0.12F;
	private static final float GLINT_STRENGTH = 0.36F;

	private static void glowCube(final VoxelCube voxels, final int role, final PoseStack.Pose pose, final VertexConsumer buffer,
		final Frame frame, final float time, final boolean glint, final int arm) {
		final Matrix4f m = pose.pose();
		final float xx = m.m00() / 16.0F, xy = m.m01() / 16.0F, xz = m.m02() / 16.0F;
		final float yx = m.m10() / 16.0F, yy = m.m11() / 16.0F, yz = m.m12() / 16.0F;
		final float zx = m.m20() / 16.0F, zy = m.m21() / 16.0F, zz = m.m22() / 16.0F;
		final float tx = m.m30(), ty = m.m31(), tz = m.m32();
		final float[] axes = new float[9];
		final float[] data = voxels.data;
		final float[] box = voxels.box;
		final boolean fine = voxels.merge == 1;
		final byte[] lights = role == ARMOR ? lights(voxels, frame.texture, frame.looks) : null;
		final int style = frame.style();
		final int lightRgb = lightRgb(frame.colors, style);
		final float level = lightLevel(style);
		final float[] shaped = role == ARMOR ? new float[7] : null;
		final float pulse = 0.88F + 0.12F * Mth.sin(time * 0.12F);
		for (int n = 0; n < voxels.count; n++) {
			final int o = n * VoxelCube.STRIDE;
			float cx = data[o];
			float cy = data[o + 1];
			float cz = data[o + 2];
			if (role != ARMOR && !plated(role, cx, cy, cz, box)) {
				continue;
			}
			if (shaped != null) {
				// the style's own silhouette, the same as the piece's cubes
				SuitFit.shape(style, arm, box, data, o, shaped);
				cx = shaped[0];
				cy = shaped[1];
				cz = shaped[2];
			}
			final float wx = xx * cx + yx * cy + zx * cz + tx;
			final float wy = xy * cx + yy * cy + zy * cz + ty;
			final float wz = xz * cx + yz * cy + zz * cz + tz;
			final float p = role == MASK ? frame.maskProgress(cy) : frame.progress(wx, wy, wz);
			if (p <= 0.0F) {
				continue;
			}
			float strength = 0.0F;
			float hot = 0.0F;
			// the front of the change: a bright flash as each cube flips or lands
			if (p < 0.98F) {
				strength = 0.85F * Mth.sin(p * Mth.PI);
				hot = 0.5F;
			}
			if (role == ARMOR) {
				final int light = lights != null ? lights[n] : 0;
				if (light == 2) {
					strength = Math.max(strength, p * pulse * level);
					hot = 0.9F;
				} else if (light == 1) {
					strength = Math.max(strength, 0.55F * p * pulse * level);
					hot = Math.max(hot, 0.3F);
				} else if (light == 3) {
					// the picked pattern: a little fainter than the suit's own lines, breathing slowly, as bright whatever the style
					strength = Math.max(strength, (0.40F + 0.04F * Mth.sin(time * 0.07F + cy * 0.35F)) * p * pulse);
					hot = Math.max(hot, 0.22F);
				}
			} else if (p >= 0.5F) {
				if (role == MASK && fine && eyes(frame, cx, cy)) {
					strength = Math.max(strength, 0.95F * p * level);
					hot = 0.65F;
				} else if (role != MASK && Math.abs(cy - WRIST) < 0.5F) {
					// the wrist band
					strength = Math.max(strength, 0.4F * p * pulse * level);
					hot = Math.max(hot, 0.25F);
				}
			}
			float violet = 0.0F;
			if (role == ARMOR && frame.flash > 0.0F && p > 0.5F) {
				// a book just soaked in: every piece lights up violet, then fades
				final float shine = 0.42F * frame.flash * p;
				if (shine > strength) {
					strength = shine;
					hot = 0.25F;
					violet = 1.0F;
				}
			}
			if (glint && p > 0.5F) {
				// enchanted: a slanting band of violet light passes over the piece every few seconds
				final float phase = (wy + (wx + wz) * 0.35F) * frame.perBlock / GLINT_SPACING - time * GLINT_SPEED;
				final float band = phase - (float) Math.floor(phase);
				if (band < GLINT_BAND) {
					final float shine = GLINT_STRENGTH * Mth.sin(band / GLINT_BAND * Mth.PI) * p;
					if (shine > strength) {
						strength = shine;
						hot = 0.3F;
						violet = 1.0F;
					}
				}
			}
			int glowRgb = lightRgb;
			if (frame.heat > 0.0F && p > 0.5F) {
				// Atmospheric reentry: the suit's plates glow hot orange-amber as they absorb the burn.
				final float heatGlow = (role == ARMOR ? 0.68F : 0.52F) * frame.heat * p;
				if (heatGlow > strength) {
					strength = heatGlow;
					hot = Math.max(hot, 0.32F * frame.heat);
					violet = 0.0F;
					glowRgb = 0xFF6A1E;
				}
			}
			if (strength < 0.02F) {
				continue;
			}
			final float grow = 1.06F;
			final float hx = data[o + VoxelCube.HALF] * grow * (shaped != null ? shaped[3] : 1.0F);
			final float hy = data[o + VoxelCube.HALF + 1] * grow * (shaped != null ? shaped[4] : 1.0F);
			final float hz = data[o + VoxelCube.HALF + 2] * grow * (shaped != null ? shaped[5] : 1.0F);
			axes[0] = xx * hx; axes[1] = xy * hx; axes[2] = xz * hx;
			axes[3] = yx * hy; axes[4] = yy * hy; axes[5] = yz * hy;
			axes[6] = zx * hz; axes[7] = zy * hz; axes[8] = zz * hz;
			Glow.box(buffer, wx, wy, wz, axes, Glow.color(strength, hot, violet, glowRgb));
		}
	}

	/** On an edge of its box (at the outside of two of its three directions). */
	private static boolean edge(final float x, final float y, final float z, final float[] box) {
		int out = 0;
		if (Math.abs(x - box[0]) > box[3] - 1.0F) {
			out++;
		}
		if (Math.abs(y - box[1]) > box[4] - 1.0F) {
			out++;
		}
		if (Math.abs(z - box[2]) > box[5] - 1.0F) {
			out++;
		}
		return out >= 2;
	}

	// ------------------------------------------------------------------ which armor cubes are lights

	private static final Map<VoxelCube, byte[]> LIGHTS = Collections.synchronizedMap(new WeakHashMap<>());
	/** The same with a chest light and a pattern picked: a map for each pair but the usual. */
	private static final Map<Integer, Map<VoxelCube, byte[]>> PICKED_LIGHTS = new java.util.concurrent.ConcurrentHashMap<>();
	private static final Map<Identifier, Pixels.@Nullable Image> PICTURES = new HashMap<>();

	/**
	 * A nanite armor piece's lights with the picked chest light and pattern: on the chestplate's front, the 6 by 6 pixels round
	 * the usual little core take the picked shape or go dark; the pattern (3) runs across the plates where the picture has no
	 * light of its own.
	 */
	private static byte @Nullable [] lights(final VoxelCube voxels, final @Nullable Identifier texture, final int looks) {
		final byte[] usual = lights(voxels, texture);
		if (usual == null || texture == null) {
			return usual;
		}
		final boolean body = texture.getPath().contains("/humanoid/");
		final boolean legs = texture.getPath().contains("humanoid_leggings");
		final int chest = body ? Looks.Part.CHEST.in(looks) : Looks.CHEST_CORE;
		final int pattern = body || legs ? Looks.Part.PATTERN.in(looks) : Looks.PATTERN_NONE;
		if (chest == Looks.CHEST_CORE && pattern == Looks.PATTERN_NONE) {
			return usual;
		}
		return PICKED_LIGHTS.computeIfAbsent(chest << 8 | pattern, key -> Collections.synchronizedMap(new WeakHashMap<>())).computeIfAbsent(voxels, v -> {
			final byte[] out = usual.clone();
			for (int n = 0; n < v.count; n++) {
				final int o = n * VoxelCube.STRIDE;
				final int faces = (int) v.data[o + VoxelCube.FACES];
				if (faces == 0) {
					continue;
				}
				final int face = Integer.numberOfTrailingZeros(faces);
				final int px = (int) Math.floor(v.data[o + VoxelCube.UV + face * 2] * 64.0F);
				final int py = (int) Math.floor(v.data[o + VoxelCube.UV + face * 2 + 1] * 32.0F);
				if (out[n] == 0 && onPattern(pattern, px, py)) {
					out[n] = 3;
				}
				if (chest == Looks.CHEST_CORE) {
					continue;
				}
				// (the chestplate's front, in its 64 by 32 picture: 20..28 across, 20..32 down; the core sits round 24, 24)
				for (int side = face; side < 6; side++) {
					if ((faces & 1 << side) == 0) {
						continue;
					}
					final float dx = (float) Math.floor(v.data[o + VoxelCube.UV + side * 2] * 64.0F) + 0.5F - 24.0F;
					final float dy = (float) Math.floor(v.data[o + VoxelCube.UV + side * 2 + 1] * 32.0F) + 0.5F - 24.0F;
					if (Math.abs(dx) < 3.0F && Math.abs(dy) < 3.0F) {
						out[n] = (byte) (Looks.chestShape(chest, dx, dy) ? 2 : 0);
						break;
					}
				}
			}
			return out;
		});
	}

	/**
	 * Is this pixel of an armor piece's picture (64 by 32: legs, body and arms side by side, each face 12 pixels tall) on the
	 * picked pattern? The helmet (the top half of the picture) has none.
	 */
	private static boolean onPattern(final int pattern, final int px, final int py) {
		if (pattern == Looks.PATTERN_NONE || py < 20 || py >= 32 || px < 0 || px >= 56) {
			return false;
		}
		// which face: legs 0..16 and arms 40..56 are four faces 4 wide; the body 16..40 is a side 4, the front 8, a side 4, the back 8
		final int start;
		final int wide;
		if (px >= 16 && px < 40) {
			start = px < 20 ? 16 : px < 28 ? 20 : px < 32 ? 28 : 32;
			wide = start == 20 || start == 32 ? 8 : 4;
		} else {
			start = px - Math.floorMod(px, 4);
			wide = 4;
		}
		return Looks.onPattern(pattern, px - start, py - 20, wide, 4);
	}

	/** For each cube of a nanite armor piece: 2 for its brightest light (the chest's core), 1 for a light line, 0 for none. */
	private static byte @Nullable [] lights(final VoxelCube voxels, final @Nullable Identifier texture) {
		if (texture == null) {
			return null;
		}
		final boolean lightsPicture = NaniteArmor.isLights(texture);
		return LIGHTS.computeIfAbsent(voxels, v -> {
			final Pixels.Image image = PICTURES.computeIfAbsent(texture, Pixels::read);
			final byte[] out = new byte[v.count];
			if (image == null) {
				return out;
			}
			for (int n = 0; n < v.count; n++) {
				final int o = n * VoxelCube.STRIDE;
				final int faces = (int) v.data[o + VoxelCube.FACES];
				for (int face = 0; face < 6; face++) {
					if ((faces & (1 << face)) == 0) {
						continue;
					}
					final float u = v.data[o + VoxelCube.UV + face * 2];
					final float w = v.data[o + VoxelCube.UV + face * 2 + 1];
					final int argb = image.at(Mth.clamp((int) (u * image.width()), 0, image.width() - 1),
						Mth.clamp((int) (w * image.height()), 0, image.height() - 1));
					out[n] = (byte) Math.max(out[n], NaniteArmor.light(argb, lightsPicture));
				}
			}
			return out;
		});
	}

	/** Forgets what it read off pictures (a skin or resource pack can change between worlds). */
	public static void clear() {
		LIGHTS.clear();
		PICKED_LIGHTS.clear();
		PICTURES.clear();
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

	private static final int[][] FACE_CORNERS = {
		{0, 4, 6, 2}, {5, 1, 3, 7}, {5, 4, 0, 1}, {3, 2, 6, 7}, {1, 0, 2, 3}, {4, 5, 7, 6}
	};
	private static final float[][] FACE_NORMALS = {
		{-1.0F, 0.0F, 0.0F}, {1.0F, 0.0F, 0.0F}, {0.0F, -1.0F, 0.0F}, {0.0F, 1.0F, 0.0F}, {0.0F, 0.0F, -1.0F}, {0.0F, 0.0F, 1.0F}
	};
}
