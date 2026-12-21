package com.jaymospowers.client;

import com.jaymospowers.client.blood.BloodSettings;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.core.wounds.WoundMarks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-11): "there should be chunks of flesh taken out of bodies, not just the painted overlays we have now". A
 * chunk taken out ({@link WoundMarks#GOUGES}, {@link WoundMarks#CORPSE_GOUGES}) is a real notch in the body's model where
 * its mark lies: the side of the box it's on is drawn with a hole in it (every box of that part facing that way, so a
 * sleeve, a jacket, a robe or MCA's clothes over it are holed too), and inside the hole is a pit 1 to 3 pixels deep, lined
 * with the raw insides of the body's cut faces ({@link Dismembered.CutKind}: meat, rot, bone, stone, wood...).
 * <p>
 * The hole: while a model is drawn ({@code Dismembered#hide} to {@code #restore}) the boxes that have one are listed
 * ({@link #punch}), and drawing such a box ({@code GougeCubeMixin}, and Entity Model Features' own boxes) lays its holed
 * sides out of the pieces round the hole instead ({@link #emit}). The pit: a copy of the model's chain down to each part
 * ({@link Rig}) holds a few pit boxes per part, posed each draw where that body's chunks are, drawn in the cut-face
 * texture by {@link Layer}.
 * <p>
 * Bodies whose model isn't made of the game's boxes (GeckoLib mobs) keep their painted marks only. Nothing is drawn with
 * blood off or streamer safe on.
 */
public final class Gouges {
	/** A body's chunks taken out and what its insides are, on its render state. */
	public static final RenderStateDataKey<Gouged> KEY = RenderStateDataKey.create(() -> "jaymospowers:gouges");
	/** Pits a part's copy holds: no more than this many chunks show on one part. */
	static final int SLOTS = 12;
	/** A hole's half width across its side and half height down it (pixels): a share of the side, at least and at most. */
	static final float HALF_SHARE_ACROSS = 0.25F, HALF_SHARE_DOWN = 0.15F, HALF_MIN = 0.75F, HALF_MAX = 1.75F;
	/** A hole is never taller than this times its width. */
	static final float TALL_MOST = 1.6F;
	/** How deep the pit goes: this share of the part's thickness behind the side, within Andy's 2 to 3 pixels (1 on a thin part). */
	static final float DEPTH_SHARE = 0.5F, DEPTH_MIN = 1.0F, DEPTH_MAX = 3.0F;
	/** At least this much of the side (pixels) is left round a hole. */
	static final float RIM = 0.4F;
	/** Where on the cut-face texture the pit's floor and its walls come from (u0, v0, u1, v1 of 16): raw meat, and the darker edge. */
	static final float[] FLOOR_UV = {2.0F / 16.0F, 2.0F / 16.0F, 5.0F / 16.0F, 5.0F / 16.0F};
	static final float[] WALL_UV = {1.0F / 16.0F, 12.0F / 16.0F, 4.0F / 16.0F, 15.0F / 16.0F};

	/** The boxes being drawn with holes in them, for this draw only. */
	private static final Map<ModelPart.Cube, List<Hole>> HOLES = new IdentityHashMap<>();
	/** The pit boxes (drawn as they are built, inward faces and all, whatever else changes how boxes are drawn). */
	private static final Set<ModelPart.Cube> PITS = Collections.newSetFromMap(new IdentityHashMap<>());
	private static final Map<Model<?>, Rig> RIGS = Collections.synchronizedMap(new WeakHashMap<>());
	private static final Map<Model<?>, Boolean> RIG_MODELS = Collections.synchronizedMap(new WeakHashMap<>());

	/** A body's chunks, where its skull is caved in ({@link SkullCrush}), and the cut-face look of its insides. */
	public record Gouged(List<WoundMarks.Mark> gouges, List<WoundMarks.Mark> crushes, Dismembered.CutKind kind, int lost) {
	}

	/**
	 * A hole, in its part's own space (pixels): its middle on the side, the side's outward normal, the unit directions across
	 * and down the side (the way its texture runs), its half width and half height, and the pit's depth.
	 */
	record Hole(Vector3f centre, Vector3f normal, Vector3f across, Vector3f down, float halfAcross, float halfDown, float depth) {
	}

	/** The part a chunk is in: the part that holds its box, the box, and the side the hole is on. */
	record Target(ModelPart part, ModelPart.Cube cube, ModelPart.Polygon side) {
	}

	private Gouges() {
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> helper.register((RenderLayer) new Layer(renderer)));
	}

	// ---- what a body carries ---------------------------------------------------------------------------------------------

	/** From every living renderer's extractRenderState: the chunks taken out of {@code entity}. */
	public static void extract(LivingEntity entity, EntityRenderState state) {
		Integer singed = entity.getAttached(com.jaymospowers.core.Vaporize.SINGED);
		List<WoundMarks.Mark> gouges = unsinged(WoundMarks.gouges(entity), singed == null ? 0 : singed), crushes = WoundMarks.crushes(entity);
		Integer lost = state.getData(Dismembered.MISSING);
		state.setData(KEY, gouges.isEmpty() && crushes.isEmpty() || hidden() ? null
			: new Gouged(gouges, crushes, Dismembered.resolveEntity(entity), lost == null ? 0 : lost));
	}

	/** A corpse's chunks, on the render state of the body it's drawn as (Kitchen's corpse hook). */
	public static void corpse(Entity corpse, EntityRenderState state, int lost) {
		List<WoundMarks.Mark> gouges = unsinged(WoundMarks.corpseGouges(corpse), Dismembered.corpseSinged(corpse)),
			crushes = WoundMarks.corpseCrushes(corpse);
		state.setData(KEY, gouges.isEmpty() && crushes.isEmpty() || hidden() ? null : new Gouged(gouges, crushes, Dismembered.resolveCorpse(corpse), lost));
	}

	private static boolean hidden() {
		return BloodSettings.off() || BloodSettings.streamerSafe();
	}

	/** {@code gouges} but those on parts singed to the bone ({@link Bones#SINGED}): no flesh is left there to hole. */
	private static List<WoundMarks.Mark> unsinged(List<WoundMarks.Mark> gouges, int singed) {
		if (singed == 0 || gouges.isEmpty() || hidden()) {
			return gouges;
		}
		List<WoundMarks.Mark> kept = new ArrayList<>(gouges.size());
		for (WoundMarks.Mark gouge : gouges) {
			int limb = limb(gouge);
			if ((singed & (limb == 0 ? com.jaymospowers.core.Vaporize.SINGED_TRUNK : limb)) == 0) {
				kept.add(gouge);
			}
		}
		return kept;
	}

	// ---- the holes -------------------------------------------------------------------------------------------------------

	/**
	 * Right after {@code model} animates for {@code state} (from {@code Dismembered#hide}): its boxes where the body's chunks
	 * are get their holes for this draw.
	 */
	static void punch(Model<?> model, EntityRenderState state) {
		Gouged gouged = state.getData(KEY);
		if (gouged == null || state.getData(Dismembered.ONLY) != null || RIG_MODELS.containsKey(model)) {
			return;
		}
		ModelPart root = model.root();
		Map<BodyPart, Integer> perPart = new HashMap<>();
		for (WoundMarks.Mark gouge : gouged.gouges()) {
			int limb = limb(gouge);
			if (perPart.merge(gouge.part(), 1, Integer::sum) > SLOTS) {
				continue;
			}
			Target target = target(root, limb);
			if (target == null || !target.part().visible) {
				continue;
			}
			Hole hole = hole(target, gouge);
			for (ModelPart part : holed(root, target.part(), limb)) {
				for (ModelPart.Cube cube : cubes(part)) {
					HOLES.computeIfAbsent(cube, c -> new ArrayList<>(2)).add(hole);
				}
			}
		}
		SkullCrush.punch(root, gouged);
	}

	/** No holes in {@code part} (and what hangs from it) this draw: it's drawn as its torn stump (Jaymo's Kitchen's TornDraw). */
	static void spare(@Nullable ModelPart part) {
		if (part == null || HOLES.isEmpty()) {
			return;
		}
		for (ModelPart each : part.getAllParts()) {
			for (ModelPart.Cube cube : cubes(each)) {
				HOLES.remove(cube);
			}
		}
	}

	/** True for the models that draw the pits (posed from their parent model, never punched or hidden themselves). */
	static boolean rig(Model<?> model) {
		return RIG_MODELS.containsKey(model);
	}

	/** Once the model's drawn: no box has a hole any more. */
	static void clear() {
		if (!HOLES.isEmpty()) {
			HOLES.clear();
		}
		SkullCrush.clear();
	}

	/**
	 * Draws {@code cube} if it is a pit or has a hole this draw (in place of the game's own drawing, and Sodium's); false to
	 * leave it to them.
	 */
	public static boolean emit(ModelPart.Cube cube, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color) {
		// (the second pass of a body with torn ends draws only their insides: Jaymo's Kitchen's TornDraw)
		if (overlay == TornLink.GORE_OVERLAY) {
			return false;
		}
		if (cube instanceof Bones.BoneCube bone && !bone.windows.isEmpty()) {
			masked(cube, pose, buffer, light, overlay, color, bone.windows, true);
			return true;
		}
		if (PITS.contains(cube)) {
			for (ModelPart.Polygon polygon : cube.polygons) {
				put(pose, buffer, polygon, light, overlay, color);
			}
			return true;
		}
		// (a crushed skull is drawn whole by SkullCrush, a hole in the same box with it)
		if (SkullCrush.emit(cube, pose, buffer, light, overlay, color)) {
			return true;
		}
		if (HOLES.isEmpty()) {
			return false;
		}
		List<Hole> holes = HOLES.get(cube);
		if (holes == null) {
			return false;
		}
		masked(cube, pose, buffer, light, overlay, color, holes, false);
		return true;
	}

	/** Skin draws outside each opening. A bone draws only the matching face inside it. */
	static void masked(ModelPart.Cube cube, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color,
		List<Hole> holes, boolean inside) {
		for (ModelPart.Polygon polygon : cube.polygons) {
			List<Hole> on = null;
			for (Hole hole : holes) {
				if (polygon.normal().dot(hole.normal()) > 0.9F) {
					if (on == null) {
						on = new ArrayList<>(2);
					}
					on.add(hole);
				}
			}
			boolean cut = on != null && holed(pose, buffer, polygon, on, light, overlay, color, inside);
			if (!inside && !cut) {
				put(pose, buffer, polygon, light, overlay, color);
			}
		}
	}

	static void put(PoseStack.Pose pose, VertexConsumer buffer, ModelPart.Polygon polygon, int light, int overlay, int color) {
		Matrix4f matrix = pose.pose();
		Vector3f scratch = new Vector3f();
		Vector3f normal = pose.transformNormal(polygon.normal(), scratch);
		float nx = normal.x(), ny = normal.y(), nz = normal.z();
		for (ModelPart.Vertex vertex : polygon.vertices()) {
			Vector3f at = matrix.transformPosition(vertex.worldX(), vertex.worldY(), vertex.worldZ(), scratch);
			buffer.addVertex(at.x(), at.y(), at.z(), color, vertex.u(), vertex.v(), overlay, light, nx, ny, nz);
		}
	}

	/**
	 * Lays {@code polygon} out as the pieces of it round {@code holes}: the side cut into a grid at the holes' edges, every
	 * cell outside a hole drawn, its corners and texture taken from the side's own (so each piece shows the skin that was
	 * there). False if the side can't be cut (not a rectangle, or no hole on it after all).
	 */
	private static boolean holed(PoseStack.Pose pose, VertexConsumer buffer, ModelPart.Polygon polygon, List<Hole> holes, int light,
		int overlay, int color, boolean inside) {
		ModelPart.Vertex[] corners = polygon.vertices();
		if (corners.length != 4) {
			return false;
		}
		Hole frame = holes.get(0);
		// each corner's place across and down the side, measured along the first hole's directions
		float[] s = new float[4], t = new float[4];
		float sMin = Float.MAX_VALUE, sMax = -Float.MAX_VALUE, tMin = Float.MAX_VALUE, tMax = -Float.MAX_VALUE;
		for (int i = 0; i < 4; i++) {
			Vector3f at = new Vector3f(corners[i].x(), corners[i].y(), corners[i].z());
			s[i] = at.dot(frame.across());
			t[i] = at.dot(frame.down());
			sMin = Math.min(sMin, s[i]);
			sMax = Math.max(sMax, s[i]);
			tMin = Math.min(tMin, t[i]);
			tMax = Math.max(tMax, t[i]);
		}
		if (sMax - sMin < 0.01F || tMax - tMin < 0.01F) {
			return false;
		}
		// which corner is which: low or high across (a), low or high down (b)
		int[] a = new int[4], b = new int[4];
		ModelPart.Vertex[] at = new ModelPart.Vertex[4];
		for (int i = 0; i < 4; i++) {
			a[i] = s[i] - sMin > (sMax - sMin) * 0.5F ? 1 : 0;
			b[i] = t[i] - tMin > (tMax - tMin) * 0.5F ? 1 : 0;
			int slot = a[i] + b[i] * 2;
			if (at[slot] != null) {
				return false;
			}
			at[slot] = corners[i];
		}
		// the grid: the side's edges and every hole's edges that fall on it
		List<Float> cutsA = new ArrayList<>(List.of(0.0F, 1.0F)), cutsB = new ArrayList<>(List.of(0.0F, 1.0F));
		List<float[]> gaps = new ArrayList<>(holes.size());
		for (Hole hole : holes) {
			float cs = hole.centre().dot(frame.across()), ct = hole.centre().dot(frame.down());
			float a0 = (cs - hole.halfAcross() - sMin) / (sMax - sMin), a1 = (cs + hole.halfAcross() - sMin) / (sMax - sMin);
			float b0 = (ct - hole.halfDown() - tMin) / (tMax - tMin), b1 = (ct + hole.halfDown() - tMin) / (tMax - tMin);
			a0 = Mth.clamp(a0, 0.0F, 1.0F);
			a1 = Mth.clamp(a1, 0.0F, 1.0F);
			b0 = Mth.clamp(b0, 0.0F, 1.0F);
			b1 = Mth.clamp(b1, 0.0F, 1.0F);
			if (a1 - a0 < 0.01F || b1 - b0 < 0.01F) {
				continue;
			}
			gaps.add(new float[] {a0, a1, b0, b1});
			cutsA.add(a0);
			cutsA.add(a1);
			cutsB.add(b0);
			cutsB.add(b1);
		}
		if (gaps.isEmpty()) {
			return false;
		}
		Collections.sort(cutsA);
		Collections.sort(cutsB);
		Matrix4f matrix = pose.pose();
		Vector3f scratch = new Vector3f();
		Vector3f normal = pose.transformNormal(polygon.normal(), scratch);
		float nx = normal.x(), ny = normal.y(), nz = normal.z();
		for (int i = 0; i + 1 < cutsA.size(); i++) {
			float a0 = cutsA.get(i), a1 = cutsA.get(i + 1);
			if (a1 - a0 < 1.0E-4F) {
				continue;
			}
			for (int j = 0; j + 1 < cutsB.size(); j++) {
				float b0 = cutsB.get(j), b1 = cutsB.get(j + 1);
				if (b1 - b0 < 1.0E-4F || inGap(gaps, (a0 + a1) * 0.5F, (b0 + b1) * 0.5F) != inside) {
					continue;
				}
				// the cell's corners in the same turn as the side's own, so it faces the same way
				for (int k = 0; k < 4; k++) {
					float fa = a[k] == 0 ? a0 : a1, fb = b[k] == 0 ? b0 : b1;
					float x = lerp2(at[0].x(), at[1].x(), at[2].x(), at[3].x(), fa, fb);
					float y = lerp2(at[0].y(), at[1].y(), at[2].y(), at[3].y(), fa, fb);
					float z = lerp2(at[0].z(), at[1].z(), at[2].z(), at[3].z(), fa, fb);
					float u = lerp2(at[0].u(), at[1].u(), at[2].u(), at[3].u(), fa, fb);
					float v = lerp2(at[0].v(), at[1].v(), at[2].v(), at[3].v(), fa, fb);
					Vector3f p = matrix.transformPosition(x / 16.0F, y / 16.0F, z / 16.0F, scratch);
					buffer.addVertex(p.x(), p.y(), p.z(), color, u, v, overlay, light, nx, ny, nz);
				}
			}
		}
		return true;
	}

	private static boolean inGap(List<float[]> gaps, float a, float b) {
		for (float[] gap : gaps) {
			if (a > gap[0] && a < gap[1] && b > gap[2] && b < gap[3]) {
				return true;
			}
		}
		return false;
	}

	/** Across a rectangle whose corners are (low, low), (high, low), (low, high), (high, high). */
	private static float lerp2(float c00, float c10, float c01, float c11, float fa, float fb) {
		return Mth.lerp(fb, Mth.lerp(fa, c00, c10), Mth.lerp(fa, c01, c11));
	}

	// ---- where a chunk is --------------------------------------------------------------------------------------------------

	/**
	 * The part bit ({@link Dismember#HEAD} and the limbs, 0 for the trunk) a chunk's {@link BodyPart} is drawn on: a foot
	 * is low on its leg, a beast's front or hind legs one of the pair (by the chunk's seed), wings on the trunk.
	 */
	static int limb(WoundMarks.Mark gouge) {
		boolean left = (gouge.seed() & 1) == 0;
		return switch (gouge.part()) {
			case HEAD -> Dismember.HEAD;
			case LEFT_ARM -> Dismember.LEFT_ARM;
			case RIGHT_ARM -> Dismember.RIGHT_ARM;
			case LEFT_LEG, LEFT_FOOT -> Dismember.LEFT_LEG;
			case RIGHT_LEG, RIGHT_FOOT -> Dismember.RIGHT_LEG;
			case FRONT_LEGS -> left ? Dismember.LEFT_ARM : Dismember.RIGHT_ARM;
			case HIND_LEGS -> left ? Dismember.LEFT_LEG : Dismember.RIGHT_LEG;
			case LEGS -> (gouge.seed() & 2) == 0 ? left ? Dismember.LEFT_LEG : Dismember.RIGHT_LEG : left ? Dismember.LEFT_ARM : Dismember.RIGHT_ARM;
			default -> 0;
		};
	}

	/**
	 * The part a chunk on {@code limb} (0 the trunk) is drawn in on the model at {@code root}: the first of its names that
	 * has a box of its own (a rebuilt model can keep a part's name with no box on it, its boxes on a part below), its
	 * biggest box, and the side of that box facing the body's front (the side a chunk picks is then turned from it).
	 */
	static @Nullable Target target(ModelPart root, int limb) {
		ModelPart part = limb == 0 ? Dismembered.findTorso(root) : Dismembered.limb(root, limb);
		if (part != null && cubes(part).isEmpty()) {
			ModelPart found = null;
			if (limb != 0) {
				for (String name : Dismembered.names(limb)) {
					ModelPart named = Dismembered.find(root, name);
					if (named != null && !cubes(named).isEmpty()) {
						found = named;
						break;
					}
				}
			}
			if (found == null) {
				for (ModelPart below : part.getAllParts()) {
					if (!cubes(below).isEmpty() && sitsOn(below)) {
						found = below;
						break;
					}
				}
			}
			part = found;
		}
		if (part == null) {
			return null;
		}
		ModelPart.Cube biggest = null;
		float most = 0.0F;
		for (ModelPart.Cube cube : cubes(part)) {
			float volume = (cube.maxX - cube.minX) * (cube.maxY - cube.minY) * (cube.maxZ - cube.minZ);
			if (volume > most) {
				most = volume;
				biggest = cube;
			}
		}
		return biggest == null ? null : new Target(part, biggest, biggest.polygons.length > 0 ? biggest.polygons[0] : null);
	}

	/** The outward normal of the body's side {@code side} ({@link WoundMarks#FRONT} and so on): a model faces minus z, its right is minus x. */
	private static Vector3f sideNormal(int side) {
		return switch (side) {
			case WoundMarks.RIGHT -> new Vector3f(-1.0F, 0.0F, 0.0F);
			case WoundMarks.BACK -> new Vector3f(0.0F, 0.0F, 1.0F);
			case WoundMarks.LEFT -> new Vector3f(1.0F, 0.0F, 0.0F);
			default -> new Vector3f(0.0F, 0.0F, -1.0F);
		};
	}

	/**
	 * Where {@code gouge}'s hole is on {@code target}: on the side of its box that, as the part stands at rest, faces the
	 * way the chunk's side does (a beast's trunk lies along its length, so its front is a long side's end), at the mark's
	 * place across and down that side, sized to it.
	 */
	static Hole hole(Target target, WoundMarks.Mark gouge) {
		PartPose rest = target.part().getInitialPose();
		Quaternionf turn = new Quaternionf().rotationZYX(rest.zRot(), rest.yRot(), rest.xRot());
		Vector3f want = sideNormal(gouge.side());
		ModelPart.Polygon best = null;
		float bestDot = -2.0F;
		for (ModelPart.Polygon polygon : target.cube().polygons) {
			Vector3f n = new Vector3f(polygon.normal()).rotate(turn);
			// (a side, not the top or bottom, unless the box has nothing else facing that way)
			float dot = n.dot(want) - (Math.abs(polygon.normal().y()) > 0.9F && Math.abs(n.y()) > 0.9F ? 0.5F : 0.0F);
			if (dot > bestDot) {
				bestDot = dot;
				best = polygon;
			}
		}
		ModelPart.Vertex[] corners = best.vertices();
		// the side's corners by its texture: (u low, v low) is where across and down start
		ModelPart.Vertex origin = corners[0], uEnd = corners[0], vEnd = corners[0];
		for (ModelPart.Vertex v : corners) {
			if (v.u() + v.v() < origin.u() + origin.v()) {
				origin = v;
			}
		}
		float bestU = 0.0F, bestV = 0.0F;
		for (ModelPart.Vertex v : corners) {
			float du = v.u() - origin.u(), dv = v.v() - origin.v();
			if (Math.abs(du) > bestU && Math.abs(dv) < 1.0E-5F) {
				bestU = Math.abs(du);
				uEnd = v;
			}
			if (Math.abs(dv) > bestV && Math.abs(du) < 1.0E-5F) {
				bestV = Math.abs(dv);
				vEnd = v;
			}
		}
		Vector3f o = new Vector3f(origin.x(), origin.y(), origin.z());
		Vector3f across = new Vector3f(uEnd.x(), uEnd.y(), uEnd.z()).sub(o);
		Vector3f down = new Vector3f(vEnd.x(), vEnd.y(), vEnd.z()).sub(o);
		float width = across.length(), height = down.length();
		if (width < 1.0E-3F || height < 1.0E-3F) {
			// (a side whose texture doesn't run along its edges: measured along its corners instead)
			across.set(corners[1].x() - corners[0].x(), corners[1].y() - corners[0].y(), corners[1].z() - corners[0].z());
			down.set(corners[3].x() - corners[0].x(), corners[3].y() - corners[0].y(), corners[3].z() - corners[0].z());
			o.set(corners[0].x(), corners[0].y(), corners[0].z());
			width = Math.max(across.length(), 1.0E-3F);
			height = Math.max(down.length(), 1.0E-3F);
		}
		across.div(width);
		down.div(height);
		float size = 0.85F + (gouge.seed() >> 8 & 0xFF) / 255.0F * 0.3F;
		float halfAcross = Mth.clamp(width * HALF_SHARE_ACROSS, HALF_MIN, HALF_MAX) * size;
		float halfDown = Math.min(Mth.clamp(height * HALF_SHARE_DOWN, HALF_MIN, HALF_MAX) * size, halfAcross * TALL_MOST);
		halfAcross = Math.min(halfAcross, Math.max(width * 0.5F - RIM, 0.25F));
		halfDown = Math.min(halfDown, Math.max(height * 0.5F - RIM, 0.25F));
		float downAt = gouge.part() == BodyPart.LEFT_FOOT || gouge.part() == BodyPart.RIGHT_FOOT ? 0.85F : gouge.down();
		float s = clampIn(gouge.across() * width, halfAcross, width);
		float t = clampIn(downAt * height, halfDown, height);
		Vector3f centre = new Vector3f(o).add(new Vector3f(across).mul(s)).add(new Vector3f(down).mul(t));
		Vector3f normal = new Vector3f(best.normal());
		// how thick the box is behind the side
		float thick = Math.abs(normal.x()) * (target.cube().maxX - target.cube().minX) + Math.abs(normal.y()) * (target.cube().maxY - target.cube().minY)
			+ Math.abs(normal.z()) * (target.cube().maxZ - target.cube().minZ);
		float depth = Mth.clamp(thick * DEPTH_SHARE, DEPTH_MIN, DEPTH_MAX);
		return new Hole(centre, normal, across, down, halfAcross, halfDown, depth);
	}

	private static float clampIn(float at, float half, float length) {
		float low = half + RIM, high = length - half - RIM;
		return high <= low ? length * 0.5F : Mth.clamp(at, low, high);
	}

	/**
	 * The parts holed with {@code main} for a chunk on {@code limb}: it and what lies over it (a sleeve, a jacket, a hat, the
	 * parts below it that sit right on it), so a layer drawn over the skin doesn't cover the hole.
	 */
	static List<ModelPart> holed(ModelPart root, ModelPart main, int limb) {
		List<ModelPart> parts = new ArrayList<>(4);
		parts.add(main);
		for (ModelPart below : main.getAllParts()) {
			if (below != main && sitsOn(below) && !parts.contains(below)) {
				parts.add(below);
			}
		}
		String[] names = limb == 0 ? new String[] {"jacket"} : Dismembered.names(limb);
		for (String name : names) {
			ModelPart named = Dismembered.find(root, name);
			if (named != null && !parts.contains(named) && main.getAllParts().contains(named) && sitsOn(named)) {
				parts.add(named);
			}
		}
		return parts;
	}

	/** Whether a part sits right where the part it hangs from is, unturned (its boxes are then in that part's space). */
	private static boolean sitsOn(ModelPart part) {
		PartPose rest = part.getInitialPose();
		return Math.abs(rest.x()) + Math.abs(rest.y()) + Math.abs(rest.z()) < 1.0E-3F
			&& Math.abs(rest.xRot()) + Math.abs(rest.yRot()) + Math.abs(rest.zRot()) < 1.0E-3F;
	}

	static List<ModelPart.Cube> cubes(ModelPart part) {
		return ((com.jaymospowers.client.power.nanite.mixin.ModelPartAccessor) (Object) part).nanotech$getCubes();
	}

	// ---- the pits ----------------------------------------------------------------------------------------------------------

	/**
	 * Draws the pits behind the holes, over every living body (and every corpse drawn as one), in its cut-face texture.
	 */
	static final class Layer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
		private final LivingEntityRenderer<?, S, M> renderer;

		Layer(LivingEntityRenderer<?, S, M> renderer) {
			super(renderer);
			this.renderer = renderer;
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			Gouged gouged = state.getData(KEY);
			if (gouged == null || state.isInvisible || state.getData(Dismembered.ONLY) != null || hidden()) {
				return;
			}
			Model<?> target = Dismembered.McaRef.activeModel(this.renderer, state, this.getParentModel());
			Gouges.submit(target, gouged, state, poseStack, collector, lightCoords, LivingEntityRenderer.getOverlayCoords(state, 0.0F), state.outlineColor);
		}
	}

	/** Submits the pits of {@code body}'s chunks, drawn on {@code target} (a corpse's player body comes here from Kitchen's hook). */
	static void submit(Model<?> target, Gouged gouged, EntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, int light,
		int overlay, int outline) {
		if (RIG_MODELS.containsKey(target)) {
			return;
		}
		Rig rig = RIGS.computeIfAbsent(target, Rig::build);
		if (rig.model == null) {
			return;
		}
		collector.order(2).submitModel(rig.model, state, poseStack, RenderTypes.entityCutout(gouged.kind().limb), light, overlay, outline);
	}

	/**
	 * A copy of a model's chain down to each part a chunk can be in, each copied part holding {@link #SLOTS} pits (hidden
	 * until a chunk is put in one). Its pose is the model's own, copied each draw.
	 */
	static final class Rig {
		@Nullable Model<EntityRenderState> model;
		final ModelPart[] mains = new ModelPart[6];
		final ModelPart[][] slots = new ModelPart[6][];
		/** The head copy's crater inside ({@link SkullCrush}), and the part holding it. */
		@Nullable ModelPart crushPart;
		final SkullCrush.InnerCube crushInner = new SkullCrush.InnerCube();

		/** The limb bits by index: the trunk, then the head and limbs. */
		static final int[] LIMBS = {0, Dismember.HEAD, Dismember.RIGHT_ARM, Dismember.LEFT_ARM, Dismember.RIGHT_LEG, Dismember.LEFT_LEG};

		static Rig build(Model<?> parent) {
			Rig rig = new Rig();
			ModelPart root = parent.root();
			Map<ModelPart, Node> nodes = new IdentityHashMap<>();
			Node top = new Node(root, "root");
			nodes.put(root, top);
			boolean any = false;
			for (int i = 0; i < LIMBS.length; i++) {
				Target target = target(root, LIMBS[i]);
				if (target == null) {
					continue;
				}
				// the chain from the root down to the part, each step a copy
				List<ModelPart> chain = new ArrayList<>();
				for (ModelPart candidate : root.getAllParts()) {
					if (candidate.getAllParts().contains(target.part())) {
						chain.add(candidate);
					}
				}
				chain.sort((p, q) -> Integer.compare(q.getAllParts().size(), p.getAllParts().size()));
				Node at = top;
				for (ModelPart step : chain) {
					if (step == root) {
						continue;
					}
					Node next = nodes.get(step);
					if (next == null) {
						next = new Node(step, nameOf(root, step, at));
						nodes.put(step, next);
						at.children.add(next);
					}
					at = next;
				}
				rig.mains[i] = target.part();
				at.slotsFor = i;
				any = true;
			}
			if (!any) {
				return rig;
			}
			List<ModelPart> sources = new ArrayList<>(), targets = new ArrayList<>();
			ModelPart baked = bake(top, rig, sources, targets);
			RigModel model = new RigModel(baked, parent, rig, sources.toArray(ModelPart[]::new), targets.toArray(ModelPart[]::new));
			rig.model = model;
			RIG_MODELS.put(model, Boolean.TRUE);
			return rig;
		}

		/** The copy's name for {@code step}: its own name where the parent model has one (so a lost limb's copy is hidden too). */
		private static String nameOf(ModelPart root, ModelPart step, Node parent) {
			for (String name : new String[] {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg", "torso", "nose", "hi_head", "neck",
				"armR", "armL", "legR", "legL", "arm_right", "arm_left", "leg_right", "leg_left", "armR0", "armL0", "legR0", "legL0",
				"right_front_leg", "left_front_leg", "right_hind_leg", "left_hind_leg", "thigh", "thigh2", "upper_body", "chest", "abdomen"}) {
				if (Dismembered.find(root, name) == step) {
					return name;
				}
			}
			return "chain_" + parent.children.size() + "_" + System.identityHashCode(step);
		}

		private static ModelPart bake(Node node, Rig rig, List<ModelPart> sources, List<ModelPart> targets) {
			Map<String, ModelPart> children = new HashMap<>();
			for (Node child : node.children) {
				children.put(child.name, bake(child, rig, sources, targets));
			}
			if (node.slotsFor >= 0) {
				ModelPart[] slots = new ModelPart[SLOTS];
				for (int k = 0; k < SLOTS; k++) {
					ModelPart slot = new ModelPart(List.of(pit()), Map.of());
					slot.visible = false;
					slots[k] = slot;
					children.put("jaymospowers_gouge_" + k, slot);
				}
				rig.slots[node.slotsFor] = slots;
				if (LIMBS[node.slotsFor] == Dismember.HEAD) {
					ModelPart crush = new ModelPart(List.of(rig.crushInner), Map.of());
					crush.visible = false;
					rig.crushPart = crush;
					children.put("jaymospowers_skull_crush", crush);
				}
			}
			ModelPart part = new ModelPart(List.of(), children);
			part.setInitialPose(node.source.getInitialPose());
			part.resetPose();
			sources.add(node.source);
			targets.add(part);
			return part;
		}

		/**
		 * Puts {@code gouged}'s chunks in the pits (after the copy has taken the model's pose): each pit at its hole, turned so
		 * it opens out of the side and runs into the part, as wide, tall and deep as the hole.
		 */
		void place(Model<?> parent, Gouged gouged) {
			for (ModelPart[] slots : this.slots) {
				if (slots != null) {
					for (ModelPart slot : slots) {
						slot.visible = false;
					}
				}
			}
			ModelPart root = parent.root();
			if (this.crushPart != null) {
				this.crushPart.visible = SkullCrush.prepare(this.crushInner, SkullCrush.crushed(root, gouged), this.mains[indexOf(Dismember.HEAD)]);
			}
			int[] used = new int[LIMBS.length];
			for (WoundMarks.Mark gouge : gouged.gouges()) {
				int limb = limb(gouge);
				int i = indexOf(limb);
				// (a lost limb's chunks go with it)
				if (limb != 0 && (gouged.lost() & limb) != 0) {
					continue;
				}
				if (i < 0 || this.slots[i] == null || used[i] >= SLOTS || this.mains[i] == null) {
					continue;
				}
				Target target = target(root, limb);
				if (target == null || target.part() != this.mains[i]) {
					continue;
				}
				Hole hole = hole(target, gouge);
				ModelPart slot = this.slots[i][used[i]++];
				// the pit's own x along across, y along down, z into the part
				Vector3f in = new Vector3f(hole.normal()).negate();
				Matrix3f axes = new Matrix3f().setColumn(0, hole.across()).setColumn(1, hole.down()).setColumn(2, in);
				float flip = 1.0F;
				if (axes.determinant() < 0.0F) {
					// (a mirrored box: its across runs the other way) the pit is turned as if it didn't and drawn mirrored
					axes.setColumn(0, new Vector3f(hole.across()).negate());
					flip = -1.0F;
				}
				// a turn about z, then y, then x, as a model part turns: back out of the axes
				float yRot = (float) Math.asin(Mth.clamp(-axes.m02(), -1.0F, 1.0F));
				float xRot = (float) Math.atan2(axes.m12(), axes.m22());
				float zRot = (float) Math.atan2(axes.m01(), axes.m00());
				slot.setPos(hole.centre().x(), hole.centre().y(), hole.centre().z());
				slot.setRotation(xRot, yRot, zRot);
				slot.xScale = hole.halfAcross() * 2.0F * flip;
				slot.yScale = hole.halfDown() * 2.0F;
				slot.zScale = hole.depth();
				slot.visible = true;
			}
		}

		private static int indexOf(int limb) {
			for (int i = 0; i < LIMBS.length; i++) {
				if (LIMBS[i] == limb) {
					return i;
				}
			}
			return -1;
		}
	}

	/** One step of a {@link Rig} being built: the model's part it copies, its name, the steps below it, and which part's pits it holds. */
	private static final class Node {
		final ModelPart source;
		final String name;
		final List<Node> children = new ArrayList<>();
		int slotsFor = -1;

		Node(ModelPart source, String name) {
			this.source = source;
			this.name = name;
		}
	}

	/** A {@link Rig}'s model: poses itself as its parent model would be posed for the body, then lays the pits out. */
	private static final class RigModel extends EntityModel<EntityRenderState> {
		private final Model<?> parent;
		private final Rig rig;
		private final ModelPart[] sources;
		private final ModelPart[] targets;

		RigModel(ModelPart root, Model<?> parent, Rig rig, ModelPart[] sources, ModelPart[] targets) {
			super(root);
			this.parent = parent;
			this.rig = rig;
			this.sources = sources;
			this.targets = targets;
		}

		@Override
		public void setupAnim(EntityRenderState state) {
			resetPose();
			Dismembered.syncFromParent(this.parent, state, this.sources, this.targets);
			Gouged gouged = state.getData(KEY);
			if (gouged != null) {
				this.rig.place(this.parent, gouged);
			}
		}
	}

	/**
	 * A pit one pixel each way, open toward minus z and running back to plus z: its floor and four walls, each drawn both
	 * ways round so it shows whichever way a render type culls, in the cut-face texture's meat ({@link #FLOOR_UV}, {@link #WALL_UV}).
	 */
	private static ModelPart.Cube pit() {
		List<ModelPart.Polygon> faces = new ArrayList<>(10);
		float x0 = -0.5F, x1 = 0.5F, y0 = -0.5F, y1 = 0.5F, z0 = 0.0F, z1 = 1.0F;
		// the floor, at the back, looking out
		quad(faces, FLOOR_UV, new float[] {x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1}, new Vector3f(0.0F, 0.0F, -1.0F));
		// the walls, looking in
		quad(faces, WALL_UV, new float[] {x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0}, new Vector3f(1.0F, 0.0F, 0.0F));
		quad(faces, WALL_UV, new float[] {x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1}, new Vector3f(-1.0F, 0.0F, 0.0F));
		quad(faces, WALL_UV, new float[] {x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1}, new Vector3f(0.0F, 1.0F, 0.0F));
		quad(faces, WALL_UV, new float[] {x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0}, new Vector3f(0.0F, -1.0F, 0.0F));
		Set<Direction> sides = EnumSet.allOf(Direction.class);
		// the game only builds boxes from a texture layout: one is built and its faces swapped for the pit's (ten: two boxes' worth)
		ModelPart.Cube first = new ModelPart.Cube(0, 0, x0, y0, z0, 1.0F, 1.0F, 1.0F, 0.0F, 0.0F, 0.0F, false, 16.0F, 16.0F, sides);
		ModelPart.Polygon[] polygons = new ModelPart.Polygon[faces.size()];
		faces.toArray(polygons);
		ModelPart.Cube cube = new PitCube(first, polygons);
		PITS.add(cube);
		return cube;
	}

	/** Adds a face both ways round. */
	private static void quad(List<ModelPart.Polygon> faces, float[] uv, float[] c, Vector3f normal) {
		ModelPart.Vertex[] front = {
			new ModelPart.Vertex(c[0], c[1], c[2], uv[0], uv[1]),
			new ModelPart.Vertex(c[3], c[4], c[5], uv[2], uv[1]),
			new ModelPart.Vertex(c[6], c[7], c[8], uv[2], uv[3]),
			new ModelPart.Vertex(c[9], c[10], c[11], uv[0], uv[3])};
		ModelPart.Vertex[] back = {front[3], front[2], front[1], front[0]};
		faces.add(new ModelPart.Polygon(front, normal));
		faces.add(new ModelPart.Polygon(back, new Vector3f(normal).negate()));
	}

	/** A box whose faces are given, not laid out from a texture (the pit's ten). */
	private static final class PitCube extends ModelPart.Cube {
		private final ModelPart.Polygon[] faces;

		PitCube(ModelPart.Cube from, ModelPart.Polygon[] faces) {
			super(0, 0, from.minX, from.minY, from.minZ, from.maxX - from.minX, from.maxY - from.minY, from.maxZ - from.minZ, 0.0F, 0.0F, 0.0F,
				false, 16.0F, 16.0F, EnumSet.allOf(Direction.class));
			this.faces = faces;
		}

		@Override
		public void compile(PoseStack.Pose pose, VertexConsumer builder, int lightCoords, int overlayCoords, int color) {
			for (ModelPart.Polygon polygon : this.faces) {
				put(pose, builder, polygon, lightCoords, overlayCoords, color);
			}
		}
	}
}
