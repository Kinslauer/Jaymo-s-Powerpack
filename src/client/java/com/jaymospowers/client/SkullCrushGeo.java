package com.jaymospowers.client;

import com.geckolib.cache.model.BakedGeoModel;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.cache.model.GeoQuad;
import com.geckolib.cache.model.GeoVertex;
import com.geckolib.cache.model.cuboid.CuboidGeoBone;
import com.geckolib.cache.model.cuboid.GeoCube;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.wounds.WoundMarks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Dege (2026-12-13): skulls crush on GeckoLib mobs too (a Kingdoms Imp). GeckoLib draws its own cubes, not the game's
 * boxes, so {@link SkullCrush} never sees them: here the head bone's biggest cube (and any cube over it the same size, a
 * hat) is turned into the same kind of box ({@link SkullCrush.Shape}) and drawn crushed in its place
 * ({@code SkullCrushGeoBoneMixin}), and the crater's inside is drawn after the model in the body's cut-face texture, on
 * the same bone ({@link #inside}, from {@code DismemberGeoEntityRendererMixin}).
 * <p>
 * A GeckoLib model has no rest pose to turn a mark's side by, so the sides are its own: it faces minus z, its right is plus x.
 */
public final class SkullCrushGeo {
	/** A model's head: the bone, its biggest cube, and the cubes drawn crushed (it and any the same size). */
	private record Head(@Nullable CuboidGeoBone bone, @Nullable GeoCube main, GeoCube[] crushed) {
	}

	private static final Head NONE = new Head(null, null, new GeoCube[0]);
	private static final Map<BakedGeoModel, Head> HEADS = new WeakHashMap<>();
	private static final Map<GeoCube, SkullCrush.Shape> SHAPES = new WeakHashMap<>();

	private SkullCrushGeo() {
	}

	/**
	 * In place of a GeckoLib bone's drawing: draws the head bone's cubes, the crushed ones crushed. False (the bone drawn
	 * as GeckoLib does) if it isn't a crushed head.
	 */
	public static boolean render(CuboidGeoBone bone, RenderPassInfo<?> info, PoseStack poseStack, VertexConsumer buffer, int light, int overlay,
		int color) {
		Gouges.Gouged gouged = gouged(info);
		if (gouged == null || bone.frameSnapshot != null && bone.frameSnapshot.isHidden()) {
			return false;
		}
		Head head = head(info.model());
		if (head.bone() != bone || head.main() == null) {
			return false;
		}
		List<SkullCrush.Crater> craters = craters(gouged.crushes());
		for (GeoCube cube : bone.cubes) {
			poseStack.pushPose();
			if (crushed(head, cube)) {
				cube.translateToPivotPoint(poseStack);
				cube.rotate(poseStack);
				cube.translateAwayFromPivotPoint(poseStack);
				SkullCrush.draw(cube, shape(cube), craters, poseStack.last(), buffer, light, overlay, color);
			} else {
				cube.render(poseStack, buffer, light, overlay, color);
			}
			poseStack.popPose();
		}
		return true;
	}

	/** In each render pass (after the bones are posed): the crater's inside, drawn on the head bone once the model's drawn. */
	public static <R extends GeoRenderState> void inside(RenderPassInfo<R> info) {
		Gouges.Gouged gouged = gouged(info);
		if (gouged == null || ((Object) info.renderState() instanceof EntityRenderState state && state.isInvisible)) {
			return;
		}
		Head head = head(info.model());
		CuboidGeoBone headBone = head.bone();
		GeoCube main = head.main();
		if (headBone == null || main == null) {
			return;
		}
		SkullCrush.Shape shape = shape(main);
		SkullCrush.Carve carve = SkullCrush.carve(main, shape, craters(gouged.crushes()));
		if (carve == null) {
			// (a head bent in has no hole to see into)
			return;
		}
		Dismembered.CutKind kind = gouged.kind();
		info.addPerBoneRender(headBone, (pass, bone, tasks) -> {
			if (bone.frameSnapshot != null && bone.frameSnapshot.isHidden()) {
				return;
			}
			PoseStack poseStack = pass.poseStack();
			// (GeckoLib leaves the pose at the bone's pivot here: back to where its cubes are drawn from)
			bone.translateAwayFromPivotPoint(poseStack);
			main.translateToPivotPoint(poseStack);
			main.rotate(poseStack);
			main.translateAwayFromPivotPoint(poseStack);
			int light = pass.packedLight(), overlay = pass.packedOverlay();
			tasks.order(2).submitCustomGeometry(poseStack, RenderTypes.entityCutout(kind.limb),
				(pose, buffer) -> SkullCrush.inside(carve, shape.box(), pose, buffer, light, overlay, -1));
		});
	}

	/** The crushes on the body drawn in {@code info}, or null if none show (none, the head's gone, or it's a cut-off piece). */
	private static Gouges.@Nullable Gouged gouged(RenderPassInfo<?> info) {
		if (!((Object) info.renderState() instanceof EntityRenderState state)) {
			return null;
		}
		Gouges.Gouged gouged = state.getData(Gouges.KEY);
		if (gouged == null || gouged.crushes().isEmpty() || (gouged.lost() & Dismember.HEAD) != 0 || state.getData(Dismembered.ONLY) != null) {
			return null;
		}
		return gouged;
	}

	/** Each crush as a crater on the head's box: on the side it struck, across and down it where it landed (kept off the edges). */
	static List<SkullCrush.Crater> craters(List<WoundMarks.Mark> crushes) {
		List<SkullCrush.Crater> craters = new ArrayList<>(crushes.size());
		for (WoundMarks.Mark mark : crushes) {
			int axis = mark.side() == WoundMarks.RIGHT || mark.side() == WoundMarks.LEFT ? 0 : 2;
			int sign = mark.side() == WoundMarks.RIGHT || mark.side() == WoundMarks.BACK ? 1 : -1;
			float across = Mth.clamp(mark.across(), 0.25F, 0.75F), up = 1.0F - Mth.clamp(mark.down(), 0.25F, 0.75F);
			float struck = sign > 0 ? 1.0F : 0.0F;
			craters.add(new SkullCrush.Crater(axis == 0 ? struck : across, up, axis == 2 ? struck : across, axis, sign,
				Mth.clamp(mark.depth(), 1, 3), mark.seed()));
		}
		return craters;
	}

	private static boolean crushed(Head head, GeoCube cube) {
		for (GeoCube crushed : head.crushed()) {
			if (crushed == cube) {
				return true;
			}
		}
		return false;
	}

	private static Head head(BakedGeoModel model) {
		return HEADS.computeIfAbsent(model, SkullCrushGeo::findHead);
	}

	/**
	 * The model's head: the first bone named as one ({@link Dismembered#names}) that has cubes, or has a bone under it that
	 * does; its biggest cube, and any other cube on it as big and in the same place (a hat over it).
	 */
	private static Head findHead(BakedGeoModel model) {
		CuboidGeoBone bone = null;
		for (String name : Dismembered.names(Dismember.HEAD)) {
			GeoBone named = model.getBone(name).orElse(null);
			bone = named == null ? null : withCubes(named);
			if (bone != null) {
				break;
			}
		}
		if (bone == null) {
			return NONE;
		}
		GeoCube main = null;
		double most = 0.0;
		for (GeoCube cube : bone.cubes) {
			double volume = cube.size().x * cube.size().y * cube.size().z;
			if (volume > most) {
				most = volume;
				main = cube;
			}
		}
		if (main == null) {
			return NONE;
		}
		float[] at = shape(main).box();
		List<GeoCube> crushed = new ArrayList<>(2);
		for (GeoCube cube : bone.cubes) {
			float[] box = shape(cube).box();
			boolean same = cube == main || cube.size().distanceToSqr(main.size()) < 1.0E-4 && cube.pivot().distanceToSqr(main.pivot()) < 1.0E-4
				&& cube.rotation().distanceToSqr(main.rotation()) < 1.0E-6 && Math.abs(box[0] + box[3] - at[0] - at[3]) < 1.0E-2F
				&& Math.abs(box[1] + box[4] - at[1] - at[4]) < 1.0E-2F && Math.abs(box[2] + box[5] - at[2] - at[5]) < 1.0E-2F;
			if (same) {
				crushed.add(cube);
			}
		}
		return new Head(bone, main, crushed.toArray(new GeoCube[0]));
	}

	private static @Nullable CuboidGeoBone withCubes(GeoBone bone) {
		if (bone instanceof CuboidGeoBone cuboid && cuboid.cubes.length > 0) {
			return cuboid;
		}
		for (GeoBone child : bone.children()) {
			CuboidGeoBone found = withCubes(child);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/**
	 * A GeckoLib cube as a {@link SkullCrush.Shape}: its corners in pixels (GeckoLib keeps them in blocks), its texture as
	 * it is, and each side facing out of the box (worked out from where the side is, so a mirrored cube's sides do too).
	 */
	static SkullCrush.Shape shape(GeoCube cube) {
		return SHAPES.computeIfAbsent(cube, SkullCrushGeo::build);
	}

	private static SkullCrush.Shape build(GeoCube cube) {
		float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		List<GeoVertex[]> sides = new ArrayList<>(6);
		List<GeoQuad> quads = new ArrayList<>(6);
		for (GeoQuad quad : cube.quads()) {
			if (quad == null) {
				continue;
			}
			quads.add(quad);
			sides.add(quad.vertices());
			for (GeoVertex vertex : quad.vertices()) {
				float[] p = {vertex.posX() * 16.0F, vertex.posY() * 16.0F, vertex.posZ() * 16.0F};
				for (int i = 0; i < 3; i++) {
					box[i] = Math.min(box[i], p[i]);
					box[i + 3] = Math.max(box[i + 3], p[i]);
				}
			}
		}
		if (box[0] > box[3]) {
			box = new float[6];
		}
		ModelPart.Polygon[] polygons = new ModelPart.Polygon[quads.size()];
		for (int q = 0; q < quads.size(); q++) {
			GeoQuad quad = quads.get(q);
			GeoVertex[] vertices = sides.get(q);
			ModelPart.Vertex[] corners = new ModelPart.Vertex[vertices.length];
			float[] mid = new float[3];
			for (int k = 0; k < vertices.length; k++) {
				GeoVertex vertex = vertices[k];
				corners[k] = new ModelPart.Vertex(vertex.posX() * 16.0F, vertex.posY() * 16.0F, vertex.posZ() * 16.0F, vertex.texU(), vertex.texV());
				mid[0] += corners[k].x() / vertices.length;
				mid[1] += corners[k].y() / vertices.length;
				mid[2] += corners[k].z() / vertices.length;
			}
			float ax = Math.abs(quad.normalX()), ay = Math.abs(quad.normalY()), az = Math.abs(quad.normalZ());
			int axis = ax >= ay && ax >= az ? 0 : ay >= az ? 1 : 2;
			Vector3f normal = new Vector3f(quad.normalX(), quad.normalY(), quad.normalZ());
			if (box[axis + 3] - box[axis] > 1.0E-3F) {
				float out = mid[axis] - (box[axis] + box[axis + 3]) * 0.5F >= 0.0F ? 1.0F : -1.0F;
				normal.set(axis == 0 ? out : 0.0F, axis == 1 ? out : 0.0F, axis == 2 ? out : 0.0F);
			}
			polygons[q] = new ModelPart.Polygon(corners, normal);
		}
		float[] size = {(float) cube.size().x, (float) cube.size().y, (float) cube.size().z};
		return new SkullCrush.Shape(polygons, box, size);
	}
}
