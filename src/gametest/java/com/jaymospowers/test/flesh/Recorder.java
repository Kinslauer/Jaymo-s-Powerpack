package com.jaymospowers.test.flesh;

import com.geckolib.cache.model.GeoBone;
import com.geckolib.cache.model.GeoQuad;
import com.geckolib.cache.model.GeoVertex;
import com.geckolib.cache.model.cuboid.CuboidGeoBone;
import com.geckolib.cache.model.cuboid.GeoCube;
import com.jaymospowers.test.flesh.mixin.PartAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Test-only: every box the game draws for the bodies being watched, while {@link #on}. The mixins beside it call in from
 * where vanilla parts, GeckoLib cubes, items and free geometry turn into vertices, after every pose has been put on.
 * Render thread only.
 */
public final class Recorder {
	/** A box drawn: whose, its bone path, layer, texture, number in the bone, its own bounds (blocks), the part of them its texture shows (or null: not known) and its 3x4 matrix to the world. */
	public record Box(int entity, String path, String layer, String texture, int n, float[] bounds, float[] shown, double[] matrix) {
	}

	/** Whose drawing something was submitted in, whether it's an item held or worn by them, and the Dark Scythe's cubes that came with it (or null). */
	public record Tag(int entity, boolean item, List<ScytheMesh.Drawn> scythe) {
	}

	public static boolean on;
	/** The entities watched: always drawn, and the only ones recorded. */
	public static final Set<Integer> WATCHED = new HashSet<>();
	/** Entities left out of the picture just now (one in the way of a camera). */
	public static final Set<Integer> HIDDEN = new HashSet<>();
	public static final List<Box> BOXES = new ArrayList<>();
	/** What was drawn for a watched body but couldn't be turned into boxes, and how often: said in the dump's log. */
	public static final Map<String, Integer> SKIPPED = new HashMap<>();

	/** Render states are made anew or used again each frame: the last entity read into each. */
	public static final Map<Object, Entity> STATES = Collections.synchronizedMap(new WeakHashMap<>());
	private static final Deque<Integer> DRAWING = new ArrayDeque<>();
	private static int inItem;
	private static final Map<Object, Tag> TAGS = new IdentityHashMap<>();
	private static final Map<ModelPart, String> PATHS = new WeakHashMap<>();
	static final Map<String, float[]> SHOWN = new HashMap<>();
	private static final Set<String> SEEN = new HashSet<>();
	private static Tag now;
	private static String texture = "", bodyModelKey = "";
	private static RenderType type;
	private static GeoBone bone;
	private static int drawn;
	private static final Map<Integer, Object> BODY = new HashMap<>();
	/** The camera's place, which the drawing leaves out of every matrix, and its projection times view. */
	public static Vec3 camera = Vec3.ZERO;
	public static Matrix4f view = new Matrix4f();

	private Recorder() {
	}

	public static void begin() {
		BOXES.clear();
		SEEN.clear();
		TAGS.clear();
		BODY.clear();
		DRAWING.clear();
		ScytheMesh.take();
		inItem = 0;
		now = null;
		on = true;
	}

	public static void end() {
		on = false;
		TAGS.clear();
		now = null;
	}

	// ---- submitting

	public static void drawing(final Object state) {
		if (on) {
			final Entity entity = STATES.get(state);
			DRAWING.push(entity == null ? -1 : entity.getId());
		}
	}

	public static void drawn() {
		if (on && !DRAWING.isEmpty()) {
			DRAWING.pop();
		}
	}

	public static void item(final int step) {
		if (on) {
			inItem += step;
		}
	}

	/** Something was submitted: remember in whose drawing. */
	public static void submitted(final Object submit) {
		if (watching()) {
			TAGS.put(submit, new Tag(DRAWING.peek(), inItem > 0, submit instanceof net.minecraft.client.renderer.feature.CustomFeatureRenderer.Submit ? ScytheMesh.take() : null));
		}
	}

	/** Whether what is submitted now is a watched body's. */
	static boolean watching() {
		return on && !DRAWING.isEmpty() && WATCHED.contains(DRAWING.peek());
	}

	// ---- drawing

	private static final Pattern TEXTURE = Pattern.compile("[a-z0-9_.-]+:[A-Za-z0-9_/.-]+");

	public static boolean start(final Object submit, final RenderType renderType) {
		now = on ? TAGS.get(submit) : null;
		if (now == null) {
			return false;
		}
		type = renderType;
		texture = "";
		if (renderType != null) {
			final Matcher found = TEXTURE.matcher(String.valueOf(renderType));
			while (found.find()) {
				if (!found.group().contains("glint") && (texture.isEmpty() || found.group().endsWith(".png") && !texture.endsWith(".png"))) {
					texture = found.group();
				}
			}
			if (texture.isEmpty()) {
				texture = String.valueOf(renderType).split("[\\[{]")[0];
			}
		}
		drawn = 0;
		return true;
	}

	/** A whole model starts: the first a body draws is its own. */
	public static void model(final Object model) {
		if (now != null && !now.item) {
			BODY.putIfAbsent(now.entity, model);
			bodyModelKey = BODY.get(now.entity) == model ? "body" : "";
		}
	}

	public static void stop() {
		now = null;
		bodyModelKey = "";
	}

	private static String layer() {
		final String t = texture.toLowerCase(java.util.Locale.ROOT);
		if (now.item) {
			return "held";
		}
		if (bodyModelKey.equals("body")) {
			return "body";
		}
		if (t.contains("cape")) {
			return "cape";
		}
		if (t.contains("wings") || t.contains("elytra")) {
			return "wing";
		}
		if (t.contains("equipment") || t.contains("armor") || t.contains("armour")) {
			return "armour";
		}
		return "other";
	}

	/** The path of {@code part}: read down from its model's root the first time, and again when a part has been added since. */
	public static void paths(final ModelPart root) {
		if (now != null) {
			walk(root, "root");
		}
	}

	private static void walk(final ModelPart part, final String path) {
		PATHS.put(part, path);
		for (Map.Entry<String, ModelPart> child : ((PartAccessor) (Object) part).flesh$children().entrySet()) {
			walk(child.getValue(), path + "/" + child.getKey());
		}
	}

	/** A box of a class of its own may draw something other than its faces, so what it sends is caught. */
	public static VertexConsumer listen(final ModelPart.Cube cube, final VertexConsumer to) {
		return now == null || cube.getClass() == ModelPart.Cube.class ? to : new Catcher(to);
	}

	public static void part(final ModelPart part, final ModelPart.Cube cube, final PoseStack.Pose pose, final VertexConsumer sent) {
		if (now == null) {
			return;
		}
		int n = -1;
		final List<ModelPart.Cube> cubes = ((PartAccessor) (Object) part).flesh$cubes();
		for (int i = 0; i < cubes.size(); i++) {
			if (cubes.get(i) == cube) {
				n = i;
			}
		}
		final String path = PATHS.getOrDefault(part, "loose");
		if (cube.getClass().getSimpleName().equals("Bent")) {
			bent(path, n, cube, pose);
			return;
		}
		if (sent instanceof Catcher caught && caught.size != cube.polygons.length * 4) {
			pieces(path, n * 100, caught, pose);
			return;
		}
		add(path, layer(), n, bounds(cube), shown(cube), pose.pose());
	}

	private static float[] shown(final ModelPart.Cube cube) {
		return Texels.shown(cube, texture, () -> {
			final List<Texels.Face> faces = new ArrayList<>();
			for (ModelPart.Polygon polygon : cube.polygons) {
				final float[][] corners = new float[4][];
				for (int i = 0; i < 4; i++) {
					final ModelPart.Vertex v = polygon.vertices()[i];
					corners[i] = new float[] {v.worldX(), v.worldY(), v.worldZ(), v.u(), v.v()};
				}
				faces.add(new Texels.Face(corners));
			}
			return faces;
		});
	}

	/** The part of {@code d} between two heights, all zero if there's none. */
	private static float[] between(final float[] d, final float from, final float to) {
		return d == null ? null : d[1] >= to || d[4] <= from ? new float[6] : new float[] {d[0], Math.max(d[1], from), d[2], d[3], Math.min(d[4], to), d[5]};
	}

	private static float[] bounds(final ModelPart.Cube cube) {
		final float[] b = empty();
		for (ModelPart.Polygon polygon : cube.polygons) {
			for (ModelPart.Vertex vertex : polygon.vertices()) {
				grow(b, vertex.worldX(), vertex.worldY(), vertex.worldZ());
			}
		}
		return b;
	}

	/**
	 * A limb drawn bent at its knee or elbow (either pack's KneeBend): the box above the joint, and the one below it turned
	 * about the joint, as path + "/shin". The mitre where they meet is left square, so a corner there is out by up to half
	 * the limb's depth times the tangent of half the bend.
	 */
	private static void bent(final String path, final int n, final ModelPart.Cube cube, final PoseStack.Pose pose) {
		try {
			final Class<?> type = cube.getClass();
			final ModelPart.Cube whole = (ModelPart.Cube) read(type, cube, "cube");
			final float angle = (Float) read(type, cube, "angle"), joint = (Float) read(type, cube, "joint") / 16.0F;
			final boolean sideways = (Boolean) read(type, cube, "sideways");
			final float[] b = bounds(whole), d = shown(whole);
			if (b[1] < joint) {
				add(path, layer(), n, new float[] {b[0], b[1], b[2], b[3], Math.min(b[4], joint), b[5]}, between(d, -1e9F, joint), pose.pose());
			}
			if (b[4] > joint + 1.0E-4F) {
				final float x = (whole.minX + whole.maxX) / 32.0F, z = (whole.minZ + whole.maxZ) / 32.0F;
				final Matrix4f turned = new Matrix4f(pose.pose()).translate(x, joint, z);
				(sideways ? turned.rotateZ(angle) : turned.rotateX(angle)).translate(-x, -joint, -z);
				add(path + "/shin", layer(), n, new float[] {b[0], Math.max(b[1], joint), b[2], b[3], b[4], b[5]}, between(d, joint, 1e9F), turned);
			}
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** A limb the Dark Scythe bends, drawn by that mod: each of its boxes as the one above the joint and the one below it. */
	public static void limb(final ModelPart part, final PoseStack pose, final float angle, final float joint) {
		if (now == null || !part.visible || part.skipDraw) {
			return;
		}
		final PoseStack at = new PoseStack();
		at.last().pose().set(pose.last().pose());
		part.translateAndRotate(at);
		final List<ModelPart.Cube> cubes = ((PartAccessor) (Object) part).flesh$cubes();
		for (int n = 0; n < cubes.size(); n++) {
			// (that mod draws a box by its sides: one that has none, as a knee of ours, is nowhere to be seen)
			if (cubes.get(n).polygons.length > 0) {
				folded(PATHS.getOrDefault(part, "loose"), layer(), n, bounds(cubes.get(n)), shown(cubes.get(n)), at.last().pose(), new Matrix4f(), angle, joint / 16.0F,
					(angle > 0.0F ? -2.0F : 2.0F) / 16.0F);
			}
		}
	}

	/**
	 * A box of a limb bent at {@code joint} about its near or far {@code edge}, as that mod cuts them: what is above the joint, and
	 * below it, turned, as path + "/shin". Cut square, as in {@link #bent}. {@code axes}: the box's own in the limb.
	 */
	private static void folded(final String path, final String layer, final int n, final float[] b, final float[] d, final Matrix4f bone, final Matrix4f axes,
		final float angle, final float joint, final float edge) {
		final Matrix4f whole = new Matrix4f(bone).mul(axes);
		if (angle == 0.0F) {
			add(path, layer, n, b, d, whole);
			return;
		}
		final Matrix4f low = new Matrix4f(bone).translate(0.0F, joint, edge).rotateX(angle).translate(0.0F, -joint, -edge).mul(axes);
		// the heights of its corners, and which of its own axes stands most upright
		final float[] up = {axes.m01(), axes.m11(), axes.m21()};
		float least = axes.m31(), most = axes.m31(), middle = axes.m31();
		int along = 0;
		for (int i = 0; i < 3; i++) {
			least += Math.min(up[i] * b[i], up[i] * b[i + 3]);
			most += Math.max(up[i] * b[i], up[i] * b[i + 3]);
			along = Math.abs(up[i]) > Math.abs(up[along]) ? i : along;
		}
		if (most <= joint + 1.0E-4F || least >= joint - 1.0E-4F) {
			add(least >= joint - 1.0E-4F ? path + BELOW : path, layer, n, b, d, least >= joint - 1.0E-4F ? low : whole);
			return;
		}
		for (int i = 0; i < 3; i++) {
			middle += i == along ? 0.0F : up[i] * (b[i] + b[i + 3]) * 0.5F;
		}
		final float cut = Math.clamp((joint - middle) / up[along], b[along], b[along + 3]);
		final boolean down = up[along] > 0.0F;
		add(path, layer, n, kept(b, along, cut, !down), kept(d, along, cut, !down), whole);
		add(path + BELOW, layer, n, kept(b, along, cut, down), kept(d, along, cut, down), low);
	}

	private static final String BELOW = "/shin";

	/** The part of {@code d} past {@code cut} on one of its axes, or short of it: all zero if there's none. */
	private static float[] kept(final float[] d, final int axis, final float cut, final boolean past) {
		if (d == null) {
			return null;
		}
		if (past ? d[axis + 3] <= cut : d[axis] >= cut) {
			return new float[6];
		}
		final float[] out = d.clone();
		out[past ? axis : axis + 3] = past ? Math.max(d[axis], cut) : Math.min(d[axis + 3], cut);
		return out;
	}

	private static Object read(final Class<?> type, final Object from, final String name) throws ReflectiveOperationException {
		final java.lang.reflect.Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		return field.get(from);
	}

	public static void bone(final GeoBone drawing) {
		bone = drawing;
	}

	public static void geo(final GeoCube cube, final PoseStack poseStack) {
		if (now == null) {
			return;
		}
		int n = 0;
		if (bone instanceof CuboidGeoBone cuboid) {
			for (int i = 0; i < cuboid.cubes.length; i++) {
				if (cuboid.cubes[i] == cube) {
					n = i;
				}
			}
		}
		final StringBuilder path = new StringBuilder();
		for (GeoBone up = bone; up != null; up = up.parent()) {
			path.insert(0, "/" + up.name());
		}
		final float[] b = empty();
		for (GeoQuad quad : cube.quads()) {
			if (quad != null) {
				for (GeoVertex vertex : quad.vertices()) {
					grow(b, vertex.posX(), vertex.posY(), vertex.posZ());
				}
			}
		}
		final String t = texture.toLowerCase(java.util.Locale.ROOT);
		final String layer = now.item ? "held" : t.contains("armor") || t.contains("armour") || t.contains("equipment") ? "armour" : "body";
		final float[] shown = Texels.shown(cube, texture, () -> {
			final List<Texels.Face> faces = new ArrayList<>();
			for (GeoQuad quad : cube.quads()) {
				if (quad != null) {
					final float[][] corners = new float[4][];
					for (int i = 0; i < 4; i++) {
						final GeoVertex v = quad.vertices()[i];
						corners[i] = new float[] {v.posX(), v.posY(), v.posZ(), v.texU(), v.texV()};
					}
					faces.add(new Texels.Face(corners));
				}
			}
			return faces;
		});
		add("geo" + path, layer, n, b, shown, poseStack.last().pose());
	}

	public static void item(final List<BakedQuad> quads, final PoseStack.Pose pose) {
		final List<float[]> corners = new ArrayList<>(quads.size());
		for (BakedQuad quad : quads) {
			final float[] q = new float[12];
			for (int i = 0; i < 4; i++) {
				q[i * 3] = quad.position(i).x();
				q[i * 3 + 1] = quad.position(i).y();
				q[i * 3 + 2] = quad.position(i).z();
			}
			corners.add(q);
		}
		if (!quads.isEmpty()) {
			texture = String.valueOf(quads.getFirst().materialInfo().sprite().contents().name());
		}
		final List<Quads.Piece> pieces = Quads.pieces(corners);
		for (int i = 0; i < pieces.size(); i++) {
			add("item", layer(), i, pieces.get(i).bounds(), null, new Matrix4f(pose.pose()).mul(pieces.get(i).axes()));
		}
	}

	/** Free geometry (our own meshes): its corners caught on the way to the buffer, unless it draws parts or GeckoLib cubes. */
	public static VertexConsumer listen(final VertexConsumer to) {
		return now == null ? to : new Catcher(to);
	}

	public static void free(final VertexConsumer consumer, final PoseStack.Pose pose) {
		if (now != null && now.scythe != null) {
			final String its = texture;
			for (ScytheMesh.Drawn each : now.scythe) {
				texture = each.texture();
				folded(each.path(), each.layer(), each.n(), each.bounds(), each.shown(), each.bone(), each.axes(), each.angle(), each.joint(), each.edge());
			}
			texture = its;
		}
		if (now != null && texture.startsWith(ScytheMesh.PICTURES)) {
			return;
		}
		if (now == null || !(consumer instanceof Catcher caught) || drawn > 0 || caught.size == 0) {
			return;
		}
		if (type == null || !"QUADS".equals(String.valueOf(type.primitiveTopology())) || caught.size > 4 * 3000) {
			SKIPPED.merge("geometry " + texture, 1, Integer::sum);
			return;
		}
		pieces("free", 0, caught, pose);
	}

	private static void pieces(final String path, final int from, final Catcher caught, final PoseStack.Pose pose) {
		final Matrix4f back = new Matrix4f(pose.pose()).invert();
		final List<float[]> quads = new ArrayList<>();
		final org.joml.Vector3f at = new org.joml.Vector3f();
		for (int i = 0; i + 4 <= caught.size; i += 4) {
			final float[] q = new float[12];
			for (int c = 0; c < 4; c++) {
				back.transformPosition(caught.at[(i + c) * 3], caught.at[(i + c) * 3 + 1], caught.at[(i + c) * 3 + 2], at);
				q[c * 3] = at.x;
				q[c * 3 + 1] = at.y;
				q[c * 3 + 2] = at.z;
			}
			quads.add(q);
		}
		final List<Quads.Piece> pieces = Quads.pieces(quads);
		if (pieces.size() > 256) {
			SKIPPED.merge("geometry in over 256 pieces " + texture, 1, Integer::sum);
			return;
		}
		for (int i = 0; i < pieces.size(); i++) {
			// (a plane with no thickness is paint over something, such as blood on a blade, mostly see-through)
			final float[] b = pieces.get(i).bounds();
			final boolean flat = b[3] - b[0] < 1.0E-4F || b[4] - b[1] < 1.0E-4F || b[5] - b[2] < 1.0E-4F;
			add(path, flat ? "other" : layer(), from + i, b, null, new Matrix4f(pose.pose()).mul(pieces.get(i).axes()));
		}
	}

	public static void skipped(final String what) {
		if (now != null) {
			SKIPPED.merge(what + " " + texture, 1, Integer::sum);
		}
	}

	private static float[] empty() {
		return new float[] {1e9F, 1e9F, 1e9F, -1e9F, -1e9F, -1e9F};
	}

	static void grow(final float[] b, final float x, final float y, final float z) {
		b[0] = Math.min(b[0], x);
		b[1] = Math.min(b[1], y);
		b[2] = Math.min(b[2], z);
		b[3] = Math.max(b[3], x);
		b[4] = Math.max(b[4], y);
		b[5] = Math.max(b[5], z);
	}

	private static void add(final String path, final String layer, final int n, final float[] b, final float[] shown, final Matrix4f m) {
		drawn++;
		int flat = 0;
		for (int i = 0; i < 3; i++) {
			flat += b[i + 3] - b[i] < 1.0E-5F ? 1 : 0;
		}
		if (flat > 1 || b[3] < b[0] || Math.abs(m.determinant3x3()) < 1.0E-9F) {
			return;
		}
		final double[] out = {m.m00(), m.m10(), m.m20(), m.m30() + camera.x, m.m01(), m.m11(), m.m21(), m.m31() + camera.y, m.m02(), m.m12(), m.m22(),
			m.m32() + camera.z};
		// (a glint, an outline, or paint over the skin draws the same box in the same place again)
		final StringBuilder key = new StringBuilder().append(now.entity).append(path).append('#').append(n).append(now.item);
		for (double v : out) {
			key.append(',').append(Math.round(v * 2000.0));
		}
		for (float v : b) {
			key.append(',').append(Math.round(v * 2000.0F));
		}
		if (SEEN.add(key.toString())) {
			final String same = now.entity + path + '#' + n + layer;
			// (a texture with no name for a few frames is still the one it was)
			// (a corpse is a new entity in a texture made for it: the same boxes as the body it was)
			final String alike = path + '#' + n + layer + java.util.Arrays.toString(b);
			final float[] d = shown != null ? shown : SHOWN.getOrDefault(same, SHOWN.get(alike));
			if (d != null) {
				SHOWN.put(same, d);
				SHOWN.put(alike, d);
				if (d[3] <= d[0] && d[4] <= d[1] && d[5] <= d[2]) {
					return;
				}
			}
			BOXES.add(new Box(now.entity, path, layer, texture, n, b, d, out));
		}
	}

	/** Passes vertices on and keeps where they were. */
	private static final class Catcher implements VertexConsumer {
		private final VertexConsumer to;
		float[] at = new float[96];
		int size;

		Catcher(final VertexConsumer to) {
			this.to = to;
		}

		@Override
		public VertexConsumer addVertex(final float x, final float y, final float z) {
			if (this.at.length < this.size * 3 + 3) {
				this.at = java.util.Arrays.copyOf(this.at, this.at.length * 2);
			}
			this.at[this.size * 3] = x;
			this.at[this.size * 3 + 1] = y;
			this.at[this.size * 3 + 2] = z;
			this.size++;
			this.to.addVertex(x, y, z);
			return this;
		}

		@Override
		public VertexConsumer setColor(final int r, final int g, final int b, final int a) {
			this.to.setColor(r, g, b, a);
			return this;
		}

		@Override
		public VertexConsumer setColor(final int color) {
			this.to.setColor(color);
			return this;
		}

		@Override
		public VertexConsumer setUv(final float u, final float v) {
			this.to.setUv(u, v);
			return this;
		}

		@Override
		public VertexConsumer setUv1(final int u, final int v) {
			this.to.setUv1(u, v);
			return this;
		}

		@Override
		public VertexConsumer setUv2(final int u, final int v) {
			this.to.setUv2(u, v);
			return this;
		}

		@Override
		public VertexConsumer setUv3(final float u, final float v) {
			this.to.setUv3(u, v);
			return this;
		}

		@Override
		public VertexConsumer setNormal(final float x, final float y, final float z) {
			this.to.setNormal(x, y, z);
			return this;
		}

		@Override
		public VertexConsumer setLineWidth(final float width) {
			this.to.setLineWidth(width);
			return this;
		}
	}
}
