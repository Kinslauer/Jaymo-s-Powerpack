package com.jaymoskingdoms.client.hair;

import com.jaymoskingdoms.client.disasters.CloudDecks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import de.immersivehairgrowth.client.HairPhysics;
import de.immersivehairgrowth.client.JsonHairModel;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.Arrays;
import java.util.Map;
import java.util.WeakHashMap;
import net.conczin.mca.Config;
import net.conczin.mca.client.model.CommonVillagerModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Immersive Hair Growth's 3D hair laid round the body it hangs on, not through it (Andy, 2026-12-19, of a long straight
 * head of hair in a fight: "it clips through the body and looks bad").
 * <p>
 * The mod keeps hair out of one box only, the chest, and only at the corners of its boxes: its long lengths are flat
 * slabs as wide as the back that hang to the knees or feet, so a leg stepping back went through the middle of a slab,
 * an arm swung back went through its edge, and a body leaning into a stance pushed its back out through the hair.
 * Here, as the hair is drawn on a posed body ({@link IhgHair#drawPosed}):
 * <ul>
 * <li>the hair that hangs behind (and the locks that hang in front) swing out, as a cape does, just as far as they must
 * to clear the legs, and fall back slowly once they needn't ({@link Swing});</li>
 * <li>what still meets a leg or the body is pushed behind it (in front of it, for the front locks), and what meets an
 * arm moves in toward the middle of the back, past the arm. Hair near a limb is cut into small cells first, so a limb
 * through the middle of a slab is found too, not only one at its corners;</li>
 * <li>the hair keeps the clothes' and armour's width off the skin: more over a chestplate, leggings or boots.</li>
 * </ul>
 * Only hair within {@link #NEAR} blocks is cut into cells (none in low-end mode): further off it is swung clear and its
 * corners moved, and past {@link #FAR} blocks it is drawn as the mod draws it.
 */
final class HairFit {
	/**
	 * Within this many blocks of the camera the hair near a limb is cut into cells ({@link #CELL}); out to {@link #FAR} it is
	 * only swung clear and its corners pushed off; past that it is drawn as the mod draws it.
	 */
	private static final double NEAR = 12.0, FAR = 32.0;
	/** Hair cells near a limb: at most this many pixels a side, and at most {@link #MOST_CELLS} of them along a side. */
	private static final float CELL = 4.0F;
	private static final int MOST_CELLS = 8;
	/** How far a limb is looked for beside the hair (pixels): a cell this close to one's side is laid round it. */
	private static final float REACH = 1.2F;
	/** The most the hair is pushed off a limb (pixels): further than this and a cell would stretch across the scene. */
	private static final float MOST_PUSH = 6.0F;
	/**
	 * How far off an arm's near side hair is always pushed past it (pixels), and how far off is too far to push it at all:
	 * between the two the push fades out ({@link #pastArm}).
	 */
	private static final float ARM_PUSH = 3.5F, ARM_LOST = 7.0F;
	/** The furthest the hair swings out to clear the legs (radians), in steps of {@link #SWING_STEP}. */
	private static final float MOST_SWING = (float) Math.toRadians(40.0), SWING_STEP = (float) Math.toRadians(4.0);
	/** How much of a limb the hair may still overlap after a swing (pixels): the push takes care of that much. */
	private static final float SWING_SLACK = 0.6F;
	/** How fast swung hair falls back, radians a tick. */
	private static final float FALL_BACK = 0.12F;

	/** The mod's three kinds of moving hair (tail, back, front) and which way each swings to clear the body (+1 back). */
	private static final float[] SWING_SIDE = {1.0F, 1.0F, -1.0F};

	private HairFit() {
	}

	// ---- the body the hair is on ------------------------------------------------------------------------------------------

	/**
	 * A limb's box (pixels, in its own space): the body, the arms (MCA's looks always have wide arms), the legs, and MCA's
	 * breasts ({@code VillagerEntityBaseModelMCA.newBreasts}), which stand out from the chest under the front locks.
	 */
	private static final float[][] BOX = {
		{-4, 0, -2, 4, 12, 2}, // body
		{-3, -2, -2, 1, 10, 2}, // right arm
		{-1, -2, -2, 3, 10, 2}, // left arm
		{-2, 0, -2, 2, 12, 2}, // right leg
		{-2, 0, -2, 2, 12, 2}, // left leg
		{-3.25F, -1.25F, -1.5F, 2.75F, 1.75F, 1.5F}, // breasts
	};
	private static final int BODY = 0, RIGHT_ARM = 1, LEFT_ARM = 2, RIGHT_LEG = 3, LEFT_LEG = 4, BREASTS = 5;
	/** What the hair is pushed behind (or in front of): all but the arms, which it may go past to the side. */
	private static final int[] TRUNK = {BODY, RIGHT_LEG, LEFT_LEG, BREASTS};
	/** Each box widened by {@link #REACH} across the limb (not along it). */
	private static final float[][] WIDE = new float[BOX.length][];

	static {
		for (int i = 0; i < BOX.length; i++) {
			float[] b = BOX[i];
			WIDE[i] = new float[] {b[0] - REACH, b[1], b[2] - REACH, b[3] + REACH, b[4], b[5] + REACH};
		}
	}

	/**
	 * The posed body the hair is drawn on, taken when it is drawn, all in the body's own space (pixels; +z its back, +x its
	 * left): where the head is (the hair's space), each limb, and how far off the skin the hair keeps over each (what is
	 * worn there). Places move by 3x4 rows ({@link #affine}), as plain sums: this is asked thousands of times a draw.
	 */
	static final class Frame {
		/** Hair space (the head's, in blocks) to the body's (pixels), and back. */
		final Matrix4f hairToBody, bodyToHair;
		/** {@link #hairToBody} as 3x4 rows ({@link #affine}). */
		final float[] toBody = new float[12];
		/** The body's space to each limb's own. */
		final float[][] toLimb = new float[BOX.length][12];
		/** The body's back (+z) and its side (+x), each in each limb's own space. */
		final float[][] backIn = new float[BOX.length][3], sideIn = new float[BOX.length][3];
		/** Each limb's box in the body's space, widened by {@link #REACH}: {minX, minY, minZ, maxX, maxY, maxZ}. */
		final float[][] reach = new float[BOX.length][6];
		/** How far off each limb the hair keeps (pixels). */
		final float[] margin = new float[BOX.length];
		/** Too far off to lay the hair round the body at all, or to cut it into cells (and so only its corners are moved). */
		final boolean far, corners;
		/** The head and body as posed (the mod keeps its own hair off the body by them). */
		final ModelPart headPart, bodyPart;

		Frame(HumanoidModel<?> model, float headScale, @Nullable HumanoidRenderState state) {
			this(model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg, breasts(model), breastSize(model),
				headScale, state);
		}

		/**
		 * {@code breasts}: MCA's breasts part as posed ({@code CommonVillagerModel.applyVillagerDimensions}), drawn on the body
		 * scaled by {@code breastSize} as {@code CommonVillagerModel.renderCommon} draws it; null for none.
		 */
		Frame(ModelPart headPart, ModelPart bodyPart, ModelPart rightArm, ModelPart leftArm, ModelPart rightLeg, ModelPart leftLeg,
			@Nullable ModelPart breasts, float breastSize, float headScale, @Nullable HumanoidRenderState state) {
			this.headPart = headPart;
			this.bodyPart = bodyPart;
			this.far = state != null && state.distanceToCameraSq > FAR * FAR;
			this.corners = state != null && state.distanceToCameraSq > NEAR * NEAR || lowEnd();
			Matrix4f fromModel = partMatrix(bodyPart).invert();
			// the hair is drawn on the head scaled as MCA scales heads, in blocks
			this.hairToBody = fromModel.mul(new Matrix4f().scale(headScale).mul(partMatrix(headPart)).scale(16.0F), new Matrix4f());
			this.bodyToHair = this.hairToBody.invert(new Matrix4f());
			affine(this.hairToBody, this.toBody);
			ModelPart[] limbs = {bodyPart, rightArm, leftArm, rightLeg, leftLeg, breasts};
			Vector3f c = new Vector3f();
			for (int i = 0; i < limbs.length; i++) {
				float[] b = BOX[i], r = this.reach[i];
				if (limbs[i] == null) {
					// none: nothing is ever beside it
					r[0] = r[1] = r[2] = Float.MAX_VALUE;
					r[3] = r[4] = r[5] = -Float.MAX_VALUE;
					continue;
				}
				Matrix4f limbToBody = i == BREASTS
					// on the body, scaled out from it
					? new Matrix4f().scale(breastSize * 0.2F + 1.05F, breastSize * 0.75F + 0.75F, breastSize * 0.75F + 0.75F).mul(partMatrix(limbs[i]))
					: new Matrix4f(fromModel).mul(partMatrix(limbs[i]));
				r[0] = r[1] = r[2] = Float.MAX_VALUE;
				r[3] = r[4] = r[5] = -Float.MAX_VALUE;
				for (int k = 0; k < 8; k++) {
					limbToBody.transformPosition((k & 1) == 0 ? b[0] - REACH : b[3] + REACH, (k & 2) == 0 ? b[1] : b[4],
						(k & 4) == 0 ? b[2] - REACH : b[5] + REACH, c);
					for (int a = 0; a < 3; a++) {
						r[a] = Math.min(r[a], c.get(a));
						r[a + 3] = Math.max(r[a + 3], c.get(a));
					}
				}
				float[] m = this.toLimb[i];
				affine(limbToBody.invert(), m);
				// a direction moves without the place
				for (int a = 0; a < 3; a++) {
					this.backIn[i][a] = m[a * 4 + 2];
					this.sideIn[i][a] = m[a * 4];
				}
			}
			// over the skin and clothes (MCA's clothes sit 0.0625 out, its hair 0.125) as the mod keeps it off the chest;
			// over armour (a chestplate 1.0 out, leggings 0.5, boots 1.0) that much more
			float chest = state != null && !state.chestEquipment.isEmpty() ? 1.3F : 0.7F;
			float legs = state == null ? 0.7F : !state.feetEquipment.isEmpty() ? 1.3F : !state.legsEquipment.isEmpty() ? 1.0F : 0.7F;
			this.margin[BODY] = this.margin[RIGHT_ARM] = this.margin[LEFT_ARM] = this.margin[BREASTS] = chest;
			this.margin[RIGHT_LEG] = this.margin[LEFT_LEG] = legs;
		}

		/** MCA's breasts on {@code model} if they are drawn ({@code CommonVillagerModel.renderCommon}), else null. */
		private static @Nullable ModelPart breasts(HumanoidModel<?> model) {
			return model instanceof CommonVillagerModel<?> mca && mca.getBreastPart().visible && model.body.visible && breastSize(model) > 0.0F
				&& Config.getInstance().enableBoobs ? mca.getBreastPart() : null;
		}

		private static float breastSize(HumanoidModel<?> model) {
			return model instanceof CommonVillagerModel<?> mca ? mca.getBreastSize() * mca.getDimensions().getBreasts() : 0.0F;
		}

		/** {@code part}'s place and turn in the model's space (pixels), as {@code ModelPart.translateAndRotate} lays it. */
		private static Matrix4f partMatrix(ModelPart part) {
			Matrix4f m = new Matrix4f().translate(part.x, part.y, part.z).rotateZYX(part.zRot, part.yRot, part.xRot);
			if (part.xScale != 1.0F || part.yScale != 1.0F || part.zScale != 1.0F) {
				m.scale(part.xScale, part.yScale, part.zScale);
			}
			return m;
		}

		/** {@code m}'s top three rows, a place in and a place out: {@code x' = a[0]x + a[1]y + a[2]z + a[3]}, and so on. */
		private static void affine(Matrix4f m, float[] a) {
			a[0] = m.m00();
			a[1] = m.m10();
			a[2] = m.m20();
			a[3] = m.m30();
			a[4] = m.m01();
			a[5] = m.m11();
			a[6] = m.m21();
			a[7] = m.m31();
			a[8] = m.m02();
			a[9] = m.m12();
			a[10] = m.m22();
			a[11] = m.m32();
		}

		/**
		 * How far a point ({@code px}, {@code py}, {@code pz}) of hair (body space) must move along the body's back
		 * ({@code sideways}: its side) times {@code sign} to clear limb {@code limb}, or 0: the line through it that way
		 * leaves the limb's box (a little wider than the limb) that far on, less the widening and plus the margin. Hair is
		 * never moved along a limb's length.
		 */
		float clear(int limb, float px, float py, float pz, boolean sideways, float sign) {
			float[] r = this.reach[limb];
			// off to one side of the limb (seen along the line): it can't meet it
			if (py < r[1] || py > r[4] || (sideways ? pz < r[2] || pz > r[5] : px < r[0] || px > r[3])) {
				return 0.0F;
			}
			float ox = px, oy = py, oz = pz;
			if (limb != BODY) {
				float[] m = this.toLimb[limb];
				ox = m[0] * px + m[1] * py + m[2] * pz + m[3];
				oy = m[4] * px + m[5] * py + m[6] * pz + m[7];
				oz = m[8] * px + m[9] * py + m[10] * pz + m[11];
			}
			float[] d = sideways ? this.sideIn[limb] : this.backIn[limb], w = WIDE[limb];
			// where the line is inside each pair of the box's faces; it is in the box where all three overlap
			float in = -Float.MAX_VALUE, out = Float.MAX_VALUE;
			float da = d[0] * sign;
			if (Math.abs(da) < 1.0E-6F) {
				if (ox < w[0] || ox > w[3]) {
					return 0.0F;
				}
			} else {
				float t0 = (w[0] - ox) / da, t1 = (w[3] - ox) / da;
				in = t0 < t1 ? t0 : t1;
				out = t0 < t1 ? t1 : t0;
			}
			da = d[1] * sign;
			if (Math.abs(da) < 1.0E-6F) {
				if (oy < w[1] || oy > w[4]) {
					return 0.0F;
				}
			} else {
				float t0 = (w[1] - oy) / da, t1 = (w[4] - oy) / da;
				float near = t0 < t1 ? t0 : t1, far = t0 < t1 ? t1 : t0;
				if (near > in) {
					in = near;
				}
				if (far < out) {
					out = far;
				}
			}
			da = d[2] * sign;
			if (Math.abs(da) < 1.0E-6F) {
				if (oz < w[2] || oz > w[5]) {
					return 0.0F;
				}
			} else {
				float t0 = (w[2] - oz) / da, t1 = (w[5] - oz) / da;
				float near = t0 < t1 ? t0 : t1, far = t0 < t1 ? t1 : t0;
				if (near > in) {
					in = near;
				}
				if (far < out) {
					out = far;
				}
			}
			return in > out ? 0.0F : Math.max(0.0F, out - (REACH - this.margin[limb]));
		}

		/**
		 * Whether a stretch of hair spanning {@code min}..{@code max} (body space) on the {@code back} side (else the front)
		 * could meet limb {@code limb}: beside it seen from behind, and not wholly clear of it.
		 */
		boolean near(int limb, float[] min, float[] max, boolean back) {
			float[] r = this.reach[limb];
			if (max[0] < r[0] || min[0] > r[3] || max[1] < r[1] || min[1] > r[4]) {
				return false;
			}
			return back ? min[2] < r[5] + this.margin[limb] : max[2] > r[2] - this.margin[limb];
		}

		/** All that decides how the hair is laid on this body: the same as the last draw's, and that draw can be drawn again. */
		float[] key(HairPhysics.Pose sway, boolean upright) {
			float[] k = new float[16 + (BOX.length - 1) * 12 + BOX.length + 6 + 1];
			this.hairToBody.get(k, 0);
			for (int i = 1; i < BOX.length; i++) {
				System.arraycopy(this.toLimb[i], 0, k, 4 + i * 12, 12);
			}
			int at = 16 + (BOX.length - 1) * 12;
			System.arraycopy(this.margin, 0, k, at, BOX.length);
			at += BOX.length;
			for (int i = 0; i < 3; i++) {
				k[at++] = sway.pitch[i];
				k[at++] = sway.roll[i];
			}
			k[at] = (upright ? 1 : 0) | (this.corners ? 2 : 0);
			return k;
		}
	}

	// ---- the hair's own shape ---------------------------------------------------------------------------------------------

	/** A head of hair as the mod lays it out (its faces, four corners each, in the head's space in blocks). */
	private static final class Mesh {
		float[] pos = new float[64 * 12], uv = new float[64 * 8], normal = new float[64 * 3];
		boolean[] tinted = new boolean[64];
		int quads;
		/** Which kind of moving hair each corner is (bit k: moves with the mod's kind k), from the hair at rest. */
		byte[] kind;
		/** Which kinds of moving hair it has at all (bit k). */
		int kinds;
	}

	/** Takes what the mod draws, as a {@link Mesh}. */
	private static final class Capture implements VertexConsumer {
		final Mesh mesh = new Mesh();
		private int vertex = -1;

		/** Ready for the next head of hair (the same arrays, drawn over). */
		Capture reset() {
			this.vertex = -1;
			this.mesh.quads = 0;
			return this;
		}

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			Mesh m = this.mesh;
			this.vertex++;
			int q = this.vertex >> 2;
			if (q >= m.tinted.length) {
				int n = m.tinted.length * 2;
				m.pos = Arrays.copyOf(m.pos, n * 12);
				m.uv = Arrays.copyOf(m.uv, n * 8);
				m.normal = Arrays.copyOf(m.normal, n * 3);
				m.tinted = Arrays.copyOf(m.tinted, n);
			}
			m.quads = q + 1;
			m.pos[this.vertex * 3] = x;
			m.pos[this.vertex * 3 + 1] = y;
			m.pos[this.vertex * 3 + 2] = z;
			return this;
		}

		@Override
		public VertexConsumer setColor(int r, int g, int b, int a) {
			// drawn here in half grey: the hair's own faces take the hair's colour, a hair tie's keep their own (white)
			if (this.vertex >= 0) {
				this.mesh.tinted[this.vertex >> 2] = r < 200;
			}
			return this;
		}

		@Override
		public VertexConsumer setColor(int argb) {
			return this.setColor(argb >> 16 & 0xFF, argb >> 8 & 0xFF, argb & 0xFF, argb >>> 24);
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			if (this.vertex >= 0) {
				this.mesh.uv[this.vertex * 2] = u;
				this.mesh.uv[this.vertex * 2 + 1] = v;
			}
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			if (this.vertex >= 0 && (this.vertex & 3) == 0) {
				int q = this.vertex >> 2;
				this.mesh.normal[q * 3] = x;
				this.mesh.normal[q * 3 + 1] = y;
				this.mesh.normal[q * 3 + 2] = z;
			}
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setUv3(float u, float v) {
			return this;
		}

		@Override
		public VertexConsumer setLineWidth(float width) {
			return this;
		}
	}

	private static final PoseStack.Pose PLAIN = new PoseStack().last();

	/** {@code hair} as the mod draws it with {@code sway} (null: at rest), in the head's space, into {@code into}. */
	private static Mesh capture(JsonHairModel hair, HairPhysics.@Nullable Pose sway, Capture into) {
		hair.render(PLAIN, into.reset(), 0, 0, 0.5F, 0.5F, 0.5F, sway);
		return into.mesh;
	}

	/** {@code hair} as the mod draws it with {@code sway}, its corners in the body's space (its normals stay the head's). */
	private static Mesh captureOnBody(JsonHairModel hair, HairPhysics.Pose sway, Frame frame) {
		Mesh mesh = capture(hair, sway, POSED);
		float[] pos = mesh.pos, m = frame.toBody;
		for (int v = 0, at = 0, n = mesh.quads * 4; v < n; v++, at += 3) {
			float x = pos[at], y = pos[at + 1], z = pos[at + 2];
			pos[at] = m[0] * x + m[1] * y + m[2] * z + m[3];
			pos[at + 1] = m[4] * x + m[5] * y + m[6] * z + m[7];
			pos[at + 2] = m[8] * x + m[9] * y + m[10] * z + m[11];
		}
		return mesh;
	}

	/** The hair as each swing is tried, and at rest (drawing is on the render thread only, one head at a time). */
	private static final Capture TRYING = new Capture(), POSED = new Capture();

	/** Each head of hair at rest (in its own space), with which of its corners move with which kind of the mod's sway. */
	private static final Map<JsonHairModel, Mesh> REST = new WeakHashMap<>();

	private static Mesh rest(JsonHairModel hair) {
		return REST.computeIfAbsent(hair, h -> {
			Mesh rest = capture(h, null, new Capture());
			rest.kind = new byte[rest.quads * 4];
			for (int k = 0; k < 3; k++) {
				HairPhysics.Pose test = new HairPhysics.Pose();
				test.pitch[k] = 0.6F;
				Mesh moved = capture(h, test, TRYING);
				for (int v = 0; v < rest.quads * 4 && v < moved.quads * 4; v++) {
					float d = Math.abs(moved.pos[v * 3 + 1] - rest.pos[v * 3 + 1]) + Math.abs(moved.pos[v * 3 + 2] - rest.pos[v * 3 + 2]);
					if (d > 1.0E-4F) {
						rest.kind[v] |= (byte) (1 << k);
						rest.kinds |= 1 << k;
					}
				}
			}
			return rest;
		});
	}

	// ---- swinging clear ---------------------------------------------------------------------------------------------------

	/**
	 * One person's hair between draws: how far it is swung out now (radians, by the mod's kinds) and when that was, and the
	 * hair as last laid round them, to be drawn again as it is when nothing has moved (a second pass of the same frame, as
	 * shaders draw the shadows).
	 */
	private static final class Swing {
		final float[] angle = new float[3];
		float age;
		long seen;
		final Laid laid = new Laid();
		/** The body's space to the head's as it was laid ({@link Laid}). */
		final Matrix4f laidOn = new Matrix4f();
		float @Nullable [] key;
		@Nullable JsonHairModel hair;
	}

	private static final Int2ObjectMap<Swing> SWINGS = new Int2ObjectOpenHashMap<>();
	private static long sweep;

	private static Swing swingOf(int who, float age) {
		long now = System.currentTimeMillis();
		if (now - sweep > 5000L) {
			sweep = now;
			// people no longer drawn let their swing go
			SWINGS.values().removeIf(s -> now - s.seen > 5000L);
		}
		Swing s = SWINGS.get(who);
		if (s == null) {
			s = new Swing();
			SWINGS.put(who, s);
		}
		if (now - s.seen > 1000L) {
			Arrays.fill(s.angle, 0.0F);
			s.age = age;
			s.key = null;
		}
		s.seen = now;
		return s;
	}

	/** {@code sway} with {@code extra} more swing on each kind of the mod's moving hair. */
	private static HairPhysics.Pose swung(HairPhysics.Pose sway, float[] extra, Frame frame, boolean upright) {
		HairPhysics.Pose p = new HairPhysics.Pose();
		for (int k = 0; k < 3; k++) {
			p.pitch[k] = sway.pitch[k] + extra[k];
			p.roll[k] = sway.roll[k];
		}
		p.setFrame(frame.headPart, frame.bodyPart, upright);
		return p;
	}

	// ---- drawing ----------------------------------------------------------------------------------------------------------

	/** Hair laid round a body, ready to draw: per corner its place (body space), texture place, face's normal (head space) and whether it takes the hair's colour. */
	private static final class Laid {
		private static final int STRIDE = 9;
		float[] v = new float[256 * STRIDE];
		int corners;

		void clear() {
			this.corners = 0;
		}

		void put(float x, float y, float z, float u, float w, float nx, float ny, float nz, boolean tinted) {
			int at = this.corners * STRIDE;
			if (at + STRIDE > this.v.length) {
				this.v = Arrays.copyOf(this.v, this.v.length * 2);
			}
			float[] o = this.v;
			o[at] = x;
			o[at + 1] = y;
			o[at + 2] = z;
			o[at + 3] = u;
			o[at + 4] = w;
			o[at + 5] = nx;
			o[at + 6] = ny;
			o[at + 7] = nz;
			o[at + 8] = tinted ? 1.0F : 0.0F;
			this.corners++;
		}

		/** Draws it: {@code place} takes the body's space to the screen's, {@code head} is the head's place (for the normals). */
		void draw(Matrix4f place, PoseStack.Pose head, VertexConsumer out, int light, int overlay, float r, float g, float b) {
			float[] o = this.v;
			Vector3f at3 = new Vector3f();
			for (int i = 0, at = 0; i < this.corners; i++, at += STRIDE) {
				boolean tinted = o[at + 8] != 0.0F;
				place.transformPosition(o[at], o[at + 1], o[at + 2], at3);
				out.addVertex(at3.x, at3.y, at3.z).setColor(tinted ? r : 1.0F, tinted ? g : 1.0F, tinted ? b : 1.0F, 1.0F)
					.setUv(o[at + 3], o[at + 4]).setOverlay(overlay).setLight(light).setNormal(head, o[at + 5], o[at + 6], o[at + 7]);
			}
		}
	}

	/**
	 * Laying hair takes at most this share of the time (6%: about 1 ms of a 60 fps frame; half that in low-end mode), counted
	 * over {@link #WINDOW}: past it, everyone's hair this time is drawn as it was last laid (if it was within {@link #STALE}
	 * ticks), on the head as it was then. A crowd of long-haired folk costs no more than this.
	 */
	private static final long WINDOW = 100_000_000L, ALLOWED = WINDOW * 6 / 100;
	private static final float STALE = 4.0F;
	private static long windowAt, spent;

	private static boolean overBudget() {
		long now = System.nanoTime();
		if (now - windowAt > WINDOW) {
			windowAt = now;
			spent = 0L;
		}
		return spent > (lowEnd() ? ALLOWED / 2 : ALLOWED);
	}

	/** Hair laid for someone unknown (a preview): not kept. */
	private static final Laid NOBODY = new Laid();

	/**
	 * Draws {@code hair} with the mod's {@code sway} on the head as {@code frame} found it, for person {@code who}
	 * (an entity id, 0 for none: their hair's swing carries over from frame to frame) at {@code age} ticks: {@code pose}
	 * is the head's place (as the mod draws there), {@code out} the hair's buffer.
	 * <p>
	 * Each kind of moving hair swings out as far as it must to clear the legs (the least swing, in steps, that
	 * leaves no more than {@link #SWING_SLACK} of them in it, or the best it can do by {@link #MOST_SWING}), at once, so no
	 * limb shows through; it falls back no faster than {@link #FALL_BACK}, as hair does. Mostly the first try does it.
	 */
	static void render(JsonHairModel hair, HairPhysics.Pose sway, Frame frame, boolean upright, int who, float age,
		PoseStack.Pose pose, VertexConsumer out, int light, int overlay, float r, float g, float b) {
		if (frame.far) {
			sway.setFrame(frame.headPart, frame.bodyPart, upright);
			hair.render(pose, out, light, overlay, r, g, b, sway);
			return;
		}
		Swing swing = swingOf(who, age);
		float[] key = who == 0 ? null : frame.key(sway, upright);
		Laid laid = who == 0 ? NOBODY : swing.laid;
		if (key != null && swing.hair == hair && swing.key != null
			&& (swing.age == age && Arrays.equals(key, swing.key) || age - swing.age < STALE && overBudget())) {
			// drawn already this frame, just so (shaders draw everyone again for the shadows); or there's been a great deal of
			// hair to lay this frame, and it is drawn as it was laid a moment ago, on the head as it was then
			laid.draw(new Matrix4f(pose.pose()).mul(swing.laidOn), pose, out, light, overlay, r, g, b);
			return;
		}
		long began = System.nanoTime();
		Mesh rest = rest(hair);
		float dt = Math.clamp(age - swing.age, 0.0F, 10.0F);
		swing.age = age;
		float[] angle = new float[3], best = new float[3], bestAngle = new float[3], worst = new float[3], signed = new float[3];
		int[] stalled = new int[3];
		for (int k = 0; k < 3; k++) {
			angle[k] = (rest.kinds & 1 << k) == 0 ? 0.0F : Math.max(0.0F, Math.abs(swing.angle[k]) - FALL_BACK * dt);
			best[k] = Float.MAX_VALUE;
		}
		Mesh posed;
		while (true) {
			for (int k = 0; k < 3; k++) {
				worst[k] = 0.0F;
				signed[k] = angle[k] * SWING_SIDE[k];
			}
			posed = captureOnBody(hair, swung(sway, signed, frame, upright), frame);
			float[] pos = posed.pos;
			int verts = Math.min(rest.quads, posed.quads) * 4;
			for (int v = 0, at = 0; v < verts; v++, at += 3) {
				int kinds = rest.kind[v];
				if (kinds == 0) {
					continue;
				}
				float x = pos[at], y = pos[at + 1], z = pos[at + 2];
				// how deep in the legs it is (pixels), on the side its kind swings to
				for (int k = 0; k < 3; k++) {
					if ((kinds & 1 << k) != 0) {
						float side = SWING_SIDE[k];
						worst[k] = Math.max(worst[k], Math.max(frame.clear(RIGHT_LEG, x, y, z, false, side),
							frame.clear(LEFT_LEG, x, y, z, false, side)));
					}
				}
			}
			boolean more = false;
			for (int k = 0; k < 3; k++) {
				if (worst[k] < best[k] - 0.5F) {
					best[k] = worst[k];
					bestAngle[k] = angle[k];
					stalled[k] = 0;
				} else {
					stalled[k]++;
				}
				// (swinging further that doesn't help, three steps running: it won't)
				if (worst[k] > SWING_SLACK && stalled[k] < 3 && angle[k] + SWING_STEP <= MOST_SWING + 1.0E-4F) {
					angle[k] += SWING_STEP;
					more = true;
				}
			}
			if (!more) {
				break;
			}
		}
		// as far as it could go and still in the way: it goes no further than did the most good
		boolean again = false;
		for (int k = 0; k < 3; k++) {
			if (worst[k] > SWING_SLACK && bestAngle[k] != angle[k]) {
				angle[k] = bestAngle[k];
				again = true;
			}
			swing.angle[k] = angle[k] * SWING_SIDE[k];
		}
		if (again) {
			posed = captureOnBody(hair, swung(sway, swing.angle, frame, upright), frame);
		}
		laid.clear();
		lay(rest, posed, frame, laid);
		swing.key = key;
		swing.hair = hair;
		swing.laidOn.set(frame.bodyToHair);
		if (who != 0) {
			spent += System.nanoTime() - began;
		}
		// the hair is laid in the body's space, and drawn back from it (its normals are the head's still)
		laid.draw(new Matrix4f(pose.pose()).mul(frame.bodyToHair), pose, out, light, overlay, r, g, b);
	}

	/** A face's cells' corners: place (body space) and texture place, five floats each. */
	private static final float[] GRID = new float[(MOST_CELLS + 1) * (MOST_CELLS + 1) * 5];

	/** The hair {@code posed} (taken down in the body's space), laid round the body as {@code frame} has it, into {@code into}. */
	private static void lay(Mesh rest, Mesh posed, Frame frame, Laid into) {
		float[] corner = new float[12], min = new float[3], max = new float[3], p = new float[3];
		float[] pos = posed.pos, uv = posed.uv, grid = GRID;
		int quads = Math.min(rest.quads, posed.quads);
		for (int q = 0; q < quads; q++) {
			// the corners in the body's space, and which side of the body each hangs on at rest
			min[0] = min[1] = min[2] = Float.MAX_VALUE;
			max[0] = max[1] = max[2] = -Float.MAX_VALUE;
			boolean backs = false, fronts = false;
			for (int i = 0; i < 4; i++) {
				int at = (q * 4 + i) * 3;
				for (int a = 0; a < 3; a++) {
					float c = pos[at + a];
					corner[i * 3 + a] = c;
					if (c < min[a]) {
						min[a] = c;
					}
					if (c > max[a]) {
						max[a] = c;
					}
				}
				boolean behind = rest.pos[at + 2] >= 0.0F;
				backs |= behind;
				fronts |= !behind;
			}
			// the limbs it may meet (most of a head of hair meets none, and is drawn as it is); one of the arms or legs may go
			// through the middle of this face, so it is cut into cells (the body's flat back only meets its corners)
			int touches = 0;
			for (int limb = 0; limb < BOX.length; limb++) {
				if (backs && frame.near(limb, min, max, true) || fronts && frame.near(limb, min, max, false)) {
					touches |= 1 << limb;
				}
			}
			boolean tinted = posed.tinted[q];
			float nx = posed.normal[q * 3], ny = posed.normal[q * 3 + 1], nz = posed.normal[q * 3 + 2];
			if (touches == 0) {
				for (int i = 0; i < 4; i++) {
					int v = q * 4 + i;
					into.put(pos[v * 3], pos[v * 3 + 1], pos[v * 3 + 2], uv[v * 2], uv[v * 2 + 1], nx, ny, nz, tinted);
				}
				continue;
			}
			int na = 1, nd = 1;
			if ((touches & ~(1 << BODY)) != 0 && !frame.corners) {
				na = Math.clamp((int) Math.ceil(dist(corner, 0, 1) / CELL), 1, MOST_CELLS);
				nd = Math.clamp((int) Math.ceil(dist(corner, 0, 3) / CELL), 1, MOST_CELLS);
			}
			int base = q * 12, u = q * 8;
			for (int i = 0; i <= na; i++) {
				for (int j = 0; j <= nd; j++) {
					float s = (float) i / na, t = (float) j / nd;
					float w0 = (1 - s) * (1 - t), w1 = s * (1 - t), w2 = s * t, w3 = (1 - s) * t;
					for (int a = 0; a < 3; a++) {
						p[a] = w0 * corner[a] + w1 * corner[3 + a] + w2 * corner[6 + a] + w3 * corner[9 + a];
					}
					// which side it hangs on: its place at rest, between the corners
					float restZ = w0 * rest.pos[base + 2] + w1 * rest.pos[base + 5] + w2 * rest.pos[base + 8] + w3 * rest.pos[base + 11];
					layRound(frame, touches, p, restZ >= 0.0F ? 1.0F : -1.0F);
					int at = (i * (nd + 1) + j) * 5;
					grid[at] = p[0];
					grid[at + 1] = p[1];
					grid[at + 2] = p[2];
					grid[at + 3] = w0 * uv[u] + w1 * uv[u + 2] + w2 * uv[u + 4] + w3 * uv[u + 6];
					grid[at + 4] = w0 * uv[u + 1] + w1 * uv[u + 3] + w2 * uv[u + 5] + w3 * uv[u + 7];
				}
			}
			for (int i = 0; i < na; i++) {
				for (int j = 0; j < nd; j++) {
					cell(into, grid, (i * (nd + 1) + j) * 5, nx, ny, nz, tinted);
					cell(into, grid, ((i + 1) * (nd + 1) + j) * 5, nx, ny, nz, tinted);
					cell(into, grid, ((i + 1) * (nd + 1) + j + 1) * 5, nx, ny, nz, tinted);
					cell(into, grid, (i * (nd + 1) + j + 1) * 5, nx, ny, nz, tinted);
				}
			}
		}
	}

	private static void cell(Laid into, float[] grid, int at, float nx, float ny, float nz, boolean tinted) {
		into.put(grid[at], grid[at + 1], grid[at + 2], grid[at + 3], grid[at + 4], nx, ny, nz, tinted);
	}

	/**
	 * Moves {@code p} (body space) off the limbs it {@code touches} (bit by limb): behind the body and legs if it hangs at
	 * the back ({@code sign} +1; in front of them if -1), then past either arm the shorter way: behind it (in front, for the
	 * front locks), or in toward the middle of the back.
	 */
	private static void layRound(Frame frame, int touches, float[] p, float sign) {
		float push = 0.0F;
		for (int limb : TRUNK) {
			if ((touches & 1 << limb) != 0) {
				push = Math.max(push, frame.clear(limb, p[0], p[1], p[2], false, sign));
			}
		}
		if (push > 0.0F) {
			p[2] += Math.min(push, MOST_PUSH) * sign;
		}
		for (int arm = RIGHT_ARM; arm <= LEFT_ARM; arm++) {
			if ((touches & 1 << arm) == 0) {
				continue;
			}
			float behind = frame.clear(arm, p[0], p[1], p[2], false, sign);
			if (behind <= 0.0F) {
				continue;
			}
			// the right arm is at -x, so in is +x there; the left the other way
			float in = arm == RIGHT_ARM ? 1.0F : -1.0F;
			float by = frame.clear(arm, p[0], p[1], p[2], true, in);
			if (by > 0.0F && by < behind) {
				p[0] += pastArm(by) * in;
			} else {
				p[2] += pastArm(behind) * sign;
			}
		}
	}

	/**
	 * How far hair {@code far} pixels from clearing an arm is pushed. An arm held out in front (a guard, a grab) can't be
	 * gone round: hair pushed part of the way along it stood out in a spike before the face. Such hair hangs on down behind
	 * the arm instead; the push fades rather than stops, so an arm coming up doesn't make it jump.
	 */
	private static float pastArm(float far) {
		return far <= ARM_PUSH ? far : ARM_PUSH * Math.max(0.0F, (ARM_LOST - far) / (ARM_LOST - ARM_PUSH));
	}

	private static boolean lowEnd;
	private static long lowEndAt;

	/** Whether low-end mode is on (asked again once a second: asking costs a lookup). */
	private static boolean lowEnd() {
		long now = System.currentTimeMillis();
		if (now - lowEndAt > 1000L) {
			lowEndAt = now;
			lowEnd = CloudDecks.lowEnd();
		}
		return lowEnd;
	}

	private static float dist(float[] c, int a, int b) {
		float dx = c[b * 3] - c[a * 3], dy = c[b * 3 + 1] - c[a * 3 + 1], dz = c[b * 3 + 2] - c[a * 3 + 2];
		return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

}
