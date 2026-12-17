package com.jaymospowers.client.fx;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The spirits' crystal body (Andy, 2026-12-17, after his three clips: "these capture what i want from the spirits"): a
 * see-through warrior of faceted plates, darker where you look straight into it and bright where its faces turn away, every
 * edge lit. Any model can be drawn this way: it is posed as it will be drawn, then every face of every visible cube is cut
 * into two plates of different shade, and every edge drawn as a thin lit line. Each keeper's spirit is cut its own way
 * ({@link Cut}: which way each face splits, where a seam shows, how bright the edges and how deep the shade), so two keepers of
 * the same spirit never look the same (Andy: "it should vary per user"). No texture: the plates and lines are flat colour.
 * <p>
 * The body is drawn alpha-blended, the edges added on as light ({@code lightning}), so a dark kind (the Grue,
 * the Reaper) is dark glass with edges in its own deep colour and a pale one glows.
 * <p>
 * Kingdoms keeps the same class for the spirits ({@code client/spirits/Crystal}); Jaymo's Powers runs without Kingdoms, so it keeps
 * this copy for its ghosts and shades. Change the two together.
 */
public final class Crystal {
	/** How thick an edge is (model pixels at the model's own scale), and a seam across a plate (share of an edge). */
	static final float EDGE_PX = 0.32F, SEAM = 0.55F;
	/** The body: its alpha looking straight in, and how much more where the face turns away; its light looking straight in. */
	static final float FILL_IN = 0.28F, FILL_EDGE = 0.42F, DARK_IN = 0.32F;
	/** How far a plate's shade may stray either way, and how often a face shows a seam across it. */
	static final float FACET = 0.28F, SEAM_CHANCE = 0.45F;
	/** The draw orders after the caller's: the body, then its edges. */
	static final int EDGES_AFTER = 1;

	private Crystal() {
	}

	/** How one keeper's spirit is cut: its own seed, how bright its edges are, and how deep its shade (both about 1). */
	public record Cut(long seed, float edge, float shade) {
		public static final Cut PLAIN = of(0L);

		public static Cut of(long seed) {
			long h = mix(seed, 0x51ED27L);
			float edge = 0.8F + 0.4F * ((h & 0xFFFF) / 65535.0F);
			float shade = 0.85F + 0.3F * (((h >>> 16) & 0xFFFF) / 65535.0F);
			return new Cut(seed, edge, shade);
		}

		public static Cut of(UUID id) {
			return of(id.getMostSignificantBits() ^ id.getLeastSignificantBits() * 31L);
		}

		public static Cut of(Entity entity) {
			return of(entity.getUUID());
		}
	}

	/**
	 * What one draw left behind, for its pieces and its streak: up to {@link #POINTS} face middles (world blocks from the camera),
	 * and the far end of the chosen limb ({@code tipX/Y/Z}, valid when {@code tip}).
	 */
	public static final class Shape {
		public static final int POINTS = 48;
		public final float[] points = new float[POINTS * 3];
		public int count;
		public boolean tip;
		public float tipX, tipY, tipZ;
		float tipFar = -1.0F;
		float pivotX, pivotY, pivotZ;
		boolean pivot;
	}

	// ---- drawing --------------------------------------------------------------------------------------------------------

	/** The posed faces, collected before they are submitted: per face, four corners and its normal. */
	private static float[] faces = new float[4096];
	private static float[] edges = new float[4096];
	private static final Vector3f V = new Vector3f(), N = new Vector3f(), S = new Vector3f();

	/**
	 * Draws {@code model} posed by {@code state} as crystal on {@code collector}, at {@code order} (its edges just after).
	 * {@code tint} is the body's colour, {@code edge} its edges'; {@code fill} 0-1 how solid the body is (0: edges only) and
	 * {@code glow} 0-1 how bright the edges. {@code tipPart}, if given, is a part path ({@code "right_arm/"}) whose farthest
	 * corner from its own pivot is kept in {@code shape} (a blade's or a fist's end, for the streak). Returns {@code shape}
	 * (or a new one) filled in.
	 */
	public static <S> Shape submit(SubmitNodeCollector collector, PoseStack pose, Model<S> model, S state, int order, Cut cut, int tint, int edge,
		float fill, float glow, @Nullable String tipPart, @Nullable Shape shape) {
		model.setupAnim(state);
		return submit(collector, pose, model.root(), order, cut, tint, edge, fill, glow, tipPart, shape);
	}

	/** As {@link #submit(SubmitNodeCollector, PoseStack, Model, Object, int, Cut, int, int, float, float, String, Shape)}, for a part already posed. */
	public static Shape submit(SubmitNodeCollector collector, PoseStack pose, ModelPart root, int order, Cut cut, int tint, int edge, float fill,
		float glow, @Nullable String tipPart, @Nullable Shape shape) {
		Shape out = shape == null ? new Shape() : shape;
		out.count = 0;
		out.tip = false;
		out.tipFar = -1.0F;
		out.pivot = false;
		if (fill <= 0.01F && glow <= 0.01F) {
			return out;
		}
		int[] nf = {0};
		int[] ne = {0};
		int[] cubeIndex = {0};
		root.visit(pose, (p, path, index, cube) -> {
			int ci = cubeIndex[0]++;
			if (!visible(root, path)) {
				return;
			}
			Matrix4f m = p.pose();
			Matrix3f nm = p.normal();
			float px = m.getScale(S).x / 16.0F;
			boolean tipHere = tipPart != null && path.startsWith(tipPart);
			if (tipHere && !out.pivot && path.equals(tipPart)) {
				m.getTranslation(S);
				out.pivotX = S.x;
				out.pivotY = S.y;
				out.pivotZ = S.z;
				out.pivot = true;
			}
			int fi = 0;
			for (ModelPart.Polygon poly : cube.polygons) {
				ModelPart.Vertex[] vs = poly.vertices();
				if (vs.length < 4) {
					continue;
				}
				faces = grow(faces, nf[0] + 16);
				int base = nf[0];
				for (int k = 0; k < 4; k++) {
					m.transformPosition(vs[k].worldX(), vs[k].worldY(), vs[k].worldZ(), V);
					faces[base + k * 3] = V.x;
					faces[base + k * 3 + 1] = V.y;
					faces[base + k * 3 + 2] = V.z;
					if (tipHere && out.pivot) {
						float dx = V.x - out.pivotX, dy = V.y - out.pivotY, dz = V.z - out.pivotZ;
						float d = dx * dx + dy * dy + dz * dz;
						if (d > out.tipFar) {
							out.tipFar = d;
							out.tipX = V.x;
							out.tipY = V.y;
							out.tipZ = V.z;
							out.tip = true;
						}
					}
				}
				nm.transform(poly.normal().x(), poly.normal().y(), poly.normal().z(), N);
				N.normalize();
				faces[base + 12] = N.x;
				faces[base + 13] = N.y;
				faces[base + 14] = N.z;
				long h = mix(cut.seed(), ci * 7L + fi);
				// which way the face splits into its two plates, and its shade
				faces[base + 15] = Float.intBitsToFloat((int)(h & 0x7FFFFFFF));
				nf[0] += 16;
				// its four edges, and now and then a seam across it
				edges = grow(edges, ne[0] + 35);
				for (int k = 0; k < 4; k++) {
					int a = base + k * 3, b = base + ((k + 1) & 3) * 3;
					putEdge(faces[a], faces[a + 1], faces[a + 2], faces[b], faces[b + 1], faces[b + 2], EDGE_PX * px, 1.0F, ne);
				}
				if (((h >>> 20) & 0xFF) / 255.0F < SEAM_CHANCE) {
					boolean other = ((h >>> 28) & 1L) == 0L;
					int a = base + (other ? 1 : 0) * 3, b = base + (other ? 3 : 2) * 3;
					putEdge(faces[a], faces[a + 1], faces[a + 2], faces[b], faces[b + 1], faces[b + 2], EDGE_PX * px * 0.7F, SEAM, ne);
				}
				if (out.count < Shape.POINTS && ((h >>> 8) & 3L) == 0L) {
					int i = out.count * 3;
					out.points[i] = (faces[base] + faces[base + 6]) * 0.5F;
					out.points[i + 1] = (faces[base + 1] + faces[base + 7]) * 0.5F;
					out.points[i + 2] = (faces[base + 2] + faces[base + 8]) * 0.5F;
					out.count++;
				}
				fi++;
			}
		});
		if (nf[0] == 0) {
			return out;
		}
		float[] f = java.util.Arrays.copyOf(faces, nf[0]);
		float[] e = java.util.Arrays.copyOf(edges, ne[0]);
		PoseStack flat = new PoseStack();
		float shade = cut.shade();
		if (fill > 0.01F) {
			collector.order(order).submitCustomGeometry(flat, RenderTypes.debugQuads(), (p, buffer) -> body(buffer, p, f, tint, fill, shade));
		}
		if (glow > 0.01F) {
			float g = glow * cut.edge();
			collector.order(order + EDGES_AFTER).submitCustomGeometry(flat, RenderTypes.lightning(), (p, buffer) -> lines(buffer, p, e, edge, g));
		}
		return out;
	}

	/** The plates: each face in two, its halves shaded apart, dark looking straight in and brighter (and more solid) where it turns away. */
	private static void body(VertexConsumer buffer, PoseStack.Pose pose, float[] f, int tint, float fill, float cutShade) {
		for (int i = 0; i + 15 < f.length; i += 16) {
			float cx = (f[i] + f[i + 6]) * 0.5F, cy = (f[i + 1] + f[i + 7]) * 0.5F, cz = (f[i + 2] + f[i + 8]) * 0.5F;
			float len = Mth.sqrt(cx * cx + cy * cy + cz * cz);
			float facing = len < 1.0E-4F ? 1.0F : Math.abs(f[i + 12] * cx + f[i + 13] * cy + f[i + 14] * cz) / len;
			float turned = 1.0F - facing;
			int h = Float.floatToRawIntBits(f[i + 15]);
			float sa = 1.0F + FACET * (((h & 0xFF) / 255.0F) * 2.0F - 1.0F);
			float sb = 1.0F + FACET * ((((h >>> 8) & 0xFF) / 255.0F) * 2.0F - 1.0F);
			float light = (DARK_IN + (1.0F - DARK_IN) * turned) * cutShade;
			float alpha = Mth.clamp((FILL_IN + FILL_EDGE * turned) * fill, 0.0F, 1.0F);
			int ca = shade(tint, light * sa, alpha), cb = shade(tint, light * sb, alpha);
			boolean split = ((h >>> 16) & 1) == 0;
			// two triangles, each sent as a quad with its last corner doubled
			if (split) {
				tri(buffer, pose, f, i, 0, 1, 2, ca);
				tri(buffer, pose, f, i, 0, 2, 3, cb);
			} else {
				tri(buffer, pose, f, i, 0, 1, 3, ca);
				tri(buffer, pose, f, i, 1, 2, 3, cb);
			}
		}
	}

	private static void tri(VertexConsumer buffer, PoseStack.Pose pose, float[] f, int i, int a, int b, int c, int color) {
		buffer.addVertex(pose, f[i + a * 3], f[i + a * 3 + 1], f[i + a * 3 + 2]).setColor(color);
		buffer.addVertex(pose, f[i + b * 3], f[i + b * 3 + 1], f[i + b * 3 + 2]).setColor(color);
		buffer.addVertex(pose, f[i + c * 3], f[i + c * 3 + 1], f[i + c * 3 + 2]).setColor(color);
		buffer.addVertex(pose, f[i + c * 3], f[i + c * 3 + 1], f[i + c * 3 + 2]).setColor(color);
	}

	/** The lit edges: thin strips turned to the camera (which sits at the origin). */
	private static void lines(VertexConsumer buffer, PoseStack.Pose pose, float[] e, int edge, float glow) {
		for (int i = 0; i + 7 < e.length; i += 8) {
			float ax = e[i], ay = e[i + 1], az = e[i + 2], bx = e[i + 3], by = e[i + 4], bz = e[i + 5];
			float w = e[i + 6], k = e[i + 7];
			float dx = bx - ax, dy = by - ay, dz = bz - az;
			float mx = (ax + bx) * 0.5F, my = (ay + by) * 0.5F, mz = (az + bz) * 0.5F;
			// side = d x (eye - mid), the eye at the origin
			float sx = dy * -mz - dz * -my, sy = dz * -mx - dx * -mz, sz = dx * -my - dy * -mx;
			float sl = Mth.sqrt(sx * sx + sy * sy + sz * sz);
			if (sl < 1.0E-7F) {
				continue;
			}
			float s = w * 0.5F / sl;
			sx *= s;
			sy *= s;
			sz *= s;
			int c = ARGB.color(Mth.clamp((int)(255.0F * glow * k), 0, 255), edge);
			buffer.addVertex(pose, ax - sx, ay - sy, az - sz).setColor(c);
			buffer.addVertex(pose, ax + sx, ay + sy, az + sz).setColor(c);
			buffer.addVertex(pose, bx + sx, by + sy, bz + sz).setColor(c);
			buffer.addVertex(pose, bx - sx, by - sy, bz - sz).setColor(c);
		}
	}

	private static void putEdge(float ax, float ay, float az, float bx, float by, float bz, float width, float bright, int[] n) {
		int i = n[0];
		edges[i] = ax;
		edges[i + 1] = ay;
		edges[i + 2] = az;
		edges[i + 3] = bx;
		edges[i + 4] = by;
		edges[i + 5] = bz;
		edges[i + 6] = width;
		edges[i + 7] = bright;
		n[0] += 8;
	}

	private static int shade(int tint, float light, float alpha) {
		float l = Math.max(light, 0.0F);
		int r = Math.min(255, (int)(ARGB.red(tint) * l)), g = Math.min(255, (int)(ARGB.green(tint) * l)), b = Math.min(255, (int)(ARGB.blue(tint) * l));
		return ARGB.color((int)(alpha * 255.0F), r, g, b);
	}

	private static float[] grow(float[] a, int need) {
		return need <= a.length ? a : java.util.Arrays.copyOf(a, Math.max(need, a.length * 2));
	}

	// ---- which parts show ------------------------------------------------------------------------------------------------

	/** Each model's parts down each visited path, so a hidden part (and everything under it) is skipped as a draw would. */
	private static final Map<ModelPart, Map<String, ModelPart[]>> CHAINS = new IdentityHashMap<>();

	private static boolean visible(ModelPart root, String path) {
		if (!root.visible) {
			return false;
		}
		if (path.isEmpty()) {
			return !root.skipDraw;
		}
		ModelPart[] chain = CHAINS.computeIfAbsent(root, r -> new HashMap<>()).computeIfAbsent(path, p -> chain(root, p));
		for (int i = 0; i < chain.length; i++) {
			if (!chain[i].visible || i == chain.length - 1 && chain[i].skipDraw) {
				return false;
			}
		}
		return true;
	}

	private static ModelPart[] chain(ModelPart root, String path) {
		String[] names = path.split("/");
		java.util.List<ModelPart> out = new java.util.ArrayList<>();
		ModelPart at = root;
		for (String name : names) {
			if (name.isEmpty()) {
				continue;
			}
			if (!at.hasChild(name)) {
				break;
			}
			at = at.getChild(name);
			out.add(at);
		}
		return out.toArray(new ModelPart[0]);
	}

	/** A colour taken toward white for the edges ({@code k} 0 none, 1 all white). */
	public static int edgeOf(int color, float k) {
		return ARGB.srgbLerp(k, color, 0xFFFFFFFF);
	}

	static long mix(long a, long b) {
		long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL;
		h ^= h >>> 31;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 29;
		return h;
	}
}
