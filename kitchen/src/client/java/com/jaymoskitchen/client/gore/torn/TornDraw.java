package com.jaymoskitchen.client.gore.torn;

import com.jaymoskitchen.client.mixin.ModelPartAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BiFunction;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Drawing the torn ends ({@link TornMesh}) on a body, in both packs: Vanilla+'s mobs and corpses by the Kitchen alone,
 * and with Jaymo's Powers every stump, neck and severed part it draws (it says what to tear through {@link TornBridge}).
 * <p>
 * What's torn is on the body's render state ({@link #STATE}). While its model is drawn, the boxes of its lost limbs draw
 * their torn stump instead of themselves ({@link #begin}, then {@link #emit} from every box's drawing, put back by
 * {@link #restore}): the skin and the cloth in the body's own texture, so whatever the body is drawn with (its skin, an
 * MCA villager's, the paint of wounds over it) tears with it. The torso draws the torn collar above itself when the head
 * is gone, a severed head its neck under itself. The flesh, bone and the rest are drawn by a second pass of the same
 * model in the torn ends' sheet ({@link TornTile#TEXTURE}), told apart by its overlay ({@link #GORE_OVERLAY}): in it,
 * only the torn ends' insides are drawn. Only the body's own model tears ({@link #MODEL}, set as its layers are
 * submitted), never its armour. A body whose model can't be read for it (not built like a person, a box of odd size, a
 * resource pack's rebuilt model) is drawn as it was before: nothing is changed and the caller keeps its own way.
 */
public final class TornDraw {
	public static final RenderStateDataKey<TornState> STATE = RenderStateDataKey.create(() -> "jaymoskitchen:torn_ends");
	/** The model the body is really drawn with (its renderer's, or MCA's), set while its layers are submitted. */
	public static final RenderStateDataKey<Model<?>> MODEL = RenderStateDataKey.create(() -> "jaymoskitchen:torn_model");
	/**
	 * The overlay the second pass is submitted with: never a real one (the game's are 0 to 15 each way), so a box drawn
	 * with it is drawing the torn ends' insides, and draws nothing else.
	 */
	public static final int GORE_OVERLAY = 0x7EED7EED;
	/** In the mask {@link #begin} returns: the torso carries a torn collar (the head's bit itself means a severed head's neck). */
	public static final int COLLAR = 256;
	private static final int HEAD = 1, LIMBS = 2 | 4 | 8 | 16;
	/**
	 * The Kitchen's ragdolls bend a limb at its knee or elbow by drawing two halves of it hung from it ({@code ragdoll.LimbSplitter},
	 * named so): the upper half, unmoved, carries the stump; the lower half goes with the lost part.
	 */
	private static final String HALF = "jaymoskitchen_", UPPER_HALF = "jaymoskitchen_upper", LOWER_HALF = "jaymoskitchen_lower";
	/** By part bit's index (0 head ... 4 left leg): the outer layer over the limb. */
	private static final String[] OUTER = {"hat", "right_sleeve", "left_sleeve", "right_pants", "left_pants"};

	/**
	 * The model a renderer really draws a body with (Jaymo's Powers sets it: MCA's villagers are drawn with another than
	 * their renderer's), or null for its renderer's own.
	 */
	public static BiFunction<Object, Object, @Nullable Object> activeModel = (renderer, state) -> null;

	/** Each body model's boxes as read once, or {@link Rig#NONE}. */
	private static final Map<Model<?>, Rig> RIGS = new WeakHashMap<>();
	/** The boxes replaced while the model being drawn is drawn. */
	private static final Map<ModelPart.Cube, Emit> ACTIVE = new IdentityHashMap<>();
	private static @Nullable Object begunModel, begunState;
	private static int begunMask;

	private TornDraw() {
	}

	/** What a box draws this time: its torn skin (and its own faces too, for a torso or a head), and in the second pass its insides. */
	private record Emit(List<TornMesh.Quad> skin, List<TornMesh.Quad> gore, boolean keepOwn, Spines.@Nullable Track spine) {
		static final Emit HIDDEN = new Emit(List.of(), List.of(), false, null);
	}

	/** A limb as read: its box, its outer layer's (null if none), and the shape the tear is cut from. */
	private record LimbRig(ModelPart part, ModelPart.Cube cube, @Nullable ModelPart outer, ModelPart.@Nullable Cube outerCube, boolean outerChild,
		TornShape.Limb box) {
	}

	/** A body model's boxes as read once: its limbs (by part bit's index, null where unreadable), torso and head. */
	private static final class Rig {
		static final Rig NONE = new Rig();
		final @Nullable LimbRig[] limbs = new LimbRig[5];
		ModelPart.@Nullable Cube torso, head;
		TornShape.@Nullable Neck collar, hanging;
	}

	/** Every living renderer of a body built like a person gets the second pass ({@link Layer}). */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register((RenderLayer) new Layer((RenderLayerParent) renderer, renderer));
			}
		});
	}

	/** Marks the body's own model on its state, and submits the second pass (the insides) when its ends are torn with gore. */
	static final class Layer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
		private final LivingEntityRenderer<?, ?, ?> renderer;

		Layer(RenderLayerParent<S, M> parent, LivingEntityRenderer<?, ?, ?> renderer) {
			super(parent);
			this.renderer = renderer;
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, S state, float yRot, float xRot) {
			TornState torn = state.getData(STATE);
			if (torn == null || state.isInvisible) {
				state.setData(MODEL, null);
				return;
			}
			Object active = activeModel.apply(this.renderer, state);
			Model<?> body = active instanceof Model<?> model ? model : this.getParentModel();
			submitGore(body, state, poseStack, collector, light, state.outlineColor);
		}
	}

	/**
	 * Marks {@code model} as {@code state}'s own and, if it has torn ends with gore, submits its second pass (for a body drawn
	 * without a renderer's layers: a player's corpse, a player's severed part).
	 */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void submitGore(Model<?> model, EntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, int light,
		int outline) {
		state.setData(MODEL, model);
		TornState torn = state.getData(STATE);
		if (torn == null || !torn.gore() || plan(model, state, false) == 0) {
			return;
		}
		collector.order(2).submitModel((Model) model, state, poseStack, RenderTypes.entityCutout(TornTile.TEXTURE), light, GORE_OVERLAY, outline);
	}

	/**
	 * Right after {@code model} is posed to draw {@code state}: its torn ends set to draw, the same for every pass of it.
	 * Returns the parts drawn torn (part bits, whose boxes draw their torn ends: leave them shown and their length as it is),
	 * and {@link #COLLAR} when the torso carries a torn collar; 0 when nothing is (the caller draws the body its own way).
	 */
	public static int begin(Model<?> model, Object state) {
		if (model == begunModel && state == begunState) {
			return begunMask;
		}
		ACTIVE.clear();
		begunModel = model;
		begunState = state;
		begunMask = plan(model, state, true);
		return begunMask;
	}

	/** What {@link #begin} would return for {@code model} and {@code state}, setting nothing (for the cross-sections drawn without it). */
	public static int planned(Model<?> model, Object state) {
		return plan(model, state, false);
	}

	/** Once the model is drawn: every box draws itself again. */
	public static void restore() {
		if (begunModel != null) {
			ACTIVE.clear();
			begunModel = null;
			begunState = null;
			begunMask = 0;
		}
	}

	private static int plan(Model<?> model, Object stateObject, boolean set) {
		if (!(stateObject instanceof EntityRenderState state)) {
			return 0;
		}
		TornState torn = state.getData(STATE);
		if (torn == null || state.getData(MODEL) != model) {
			return 0;
		}
		Rig rig = rig(model);
		if (rig == Rig.NONE) {
			return 0;
		}
		int mask = 0;
		if (torn.severed() != 0) {
			TornMesh.Piece piece = TornMesh.Piece.of(torn.severed());
			if (piece == TornMesh.Piece.HEAD) {
				if (rig.head != null && rig.hanging != null) {
					if (set) {
						Emit neck = emits(TornMesh.neck(rig.hanging, torn.seed(), TornMesh.Part.SEVERED, torn.gore(), torn.clean(HEAD), torn.kind()),
							true)[0];
						// torn off with its spine: it hangs from the skull, drawn with the neck (Spines)
						Spines.Track spine = state.getData(Spines.TRACK);
						ACTIVE.put(rig.head, spine != null && Spines.drawable(torn.kind()) ? withSpine(neck, spine, rig.hanging, torn) : neck);
					}
					mask |= HEAD;
				}
			} else if (piece != null && limb(rig, piece, torn, TornMesh.Part.SEVERED, set)) {
				mask |= torn.severed();
			}
			return mask;
		}
		for (int bit = 2; bit <= 16; bit <<= 1) {
			TornMesh.Piece piece = TornMesh.Piece.of(bit);
			if ((torn.stumps() & bit) != 0 && piece != null && limb(rig, piece, torn, TornMesh.Part.STUMP, set)) {
				mask |= bit;
			}
		}
		if (torn.neck() && rig.torso != null && rig.collar != null) {
			if (set) {
				put(rig.torso, TornMesh.neck(rig.collar, torn.seed(), TornMesh.Part.STUMP, torn.gore(), torn.clean(HEAD), torn.kind()), true);
			}
			mask |= COLLAR;
		}
		return mask;
	}

	/** Sets one limb's box (and its outer layer's) to draw its torn end; false if the limb can't be torn here. */
	private static boolean limb(Rig rig, TornMesh.Piece piece, TornState torn, TornMesh.Part part, boolean set) {
		int index = piece.ordinal() + 1;
		LimbRig limb = rig.limbs[index];
		if (limb == null) {
			return false;
		}
		if (!set) {
			return true;
		}
		int bit = 1 << index;
		TornMesh mesh = TornMesh.limb(piece, limb.box(), torn.seed(), part, torn.gore(), torn.clean(bit), torn.kind());
		Emit[] emits = emits(mesh, false);
		ACTIVE.put(limb.cube(), emits[0]);
		Emit sleeve = emits[1];
		if (limb.outerCube() != null && limb.outer() != null) {
			// a sleeve beside the arm (not hung from it) goes with it only while it's posed as the arm is
			boolean along = limb.outerChild() || samePose(limb.outer(), limb.part());
			ACTIVE.put(limb.outerCube(), along ? sleeve : Emit.HIDDEN);
		}
		// drawn bent as a ragdoll: the upper half carries the stump (and its sleeve), the lower half is gone
		Map<String, ModelPart> halves = children(limb.part());
		ModelPart upper = halves.get(UPPER_HALF), lower = halves.get(LOWER_HALF);
		if (upper != null && lower != null) {
			Emit end = ACTIVE.get(limb.cube());
			for (ModelPart.Cube cube : cubes(upper)) {
				ACTIVE.put(cube, part == TornMesh.Part.STUMP ? end : Emit.HIDDEN);
			}
			for (ModelPart hung : children(upper).values()) {
				for (ModelPart.Cube cube : cubes(hung)) {
					ACTIVE.put(cube, part == TornMesh.Part.STUMP ? sleeve : Emit.HIDDEN);
				}
			}
			for (ModelPart each : lower.getAllParts()) {
				for (ModelPart.Cube cube : cubes(each)) {
					ACTIVE.put(cube, Emit.HIDDEN);
				}
			}
		}
		return true;
	}

	private static boolean samePose(ModelPart a, ModelPart b) {
		return Math.abs(a.x - b.x) < 1.0E-3F && Math.abs(a.y - b.y) < 1.0E-3F && Math.abs(a.z - b.z) < 1.0E-3F
			&& Math.abs(a.xRot - b.xRot) < 1.0E-3F && Math.abs(a.yRot - b.yRot) < 1.0E-3F && Math.abs(a.zRot - b.zRot) < 1.0E-3F;
	}

	private static void put(ModelPart.Cube cube, TornMesh mesh, boolean keepOwn) {
		ACTIVE.put(cube, emits(mesh, keepOwn)[0]);
	}

	/** A severed head's neck {@code neck} drawn with the spine {@code spine} hanging from it (made once per spine and neck). */
	private static Emit withSpine(Emit neck, Spines.Track spine, TornShape.Neck hanging, TornState torn) {
		spine.dress(hanging, torn);
		if (spine.emitBase != neck || !(spine.emit instanceof Emit made)) {
			Emit fresh = new Emit(neck.skin(), neck.gore(), neck.keepOwn(), spine);
			spine.emitBase = neck;
			spine.emit = fresh;
			return fresh;
		}
		return made;
	}

	/** What {@code mesh}'s boxes draw: its end (with the box's own faces, {@code keepOwn}), and its outer layer's. Made once. */
	private static Emit[] emits(TornMesh mesh, boolean keepOwn) {
		if (mesh.drawn instanceof Emit[] made) {
			return made;
		}
		Emit[] fresh = {new Emit(mesh.quads(TornMesh.Layer.SKIN), mesh.quads(TornMesh.Layer.GORE), keepOwn, null),
			new Emit(mesh.quads(TornMesh.Layer.SLEEVE), List.of(), false, null)};
		mesh.drawn = fresh;
		return fresh;
	}

	/**
	 * From every box's drawing: draws {@code cube}'s torn end in its place, or (in the second pass) its insides, or nothing.
	 * True when the box's own drawing is to be skipped.
	 */
	public static boolean emit(ModelPart.Cube cube, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color) {
		boolean second = overlay == GORE_OVERLAY;
		if (ACTIVE.isEmpty()) {
			return second;
		}
		Emit emit = ACTIVE.get(cube);
		if (emit == null) {
			return second;
		}
		if (second) {
			quads(emit.gore(), pose, buffer, light, OverlayTexture.NO_OVERLAY, -1);
			if (emit.spine() != null) {
				Spines.draw(emit.spine(), pose, buffer, light, -1, true);
			}
			return true;
		}
		if (emit.keepOwn()) {
			own(cube, pose, buffer, light, overlay, color);
		}
		quads(emit.skin(), pose, buffer, light, overlay, color);
		if (emit.spine() != null) {
			Spines.draw(emit.spine(), pose, buffer, light, color, false);
		}
		return true;
	}

	/** The box's own faces, as the game draws them. */
	private static void own(ModelPart.Cube cube, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color) {
		Matrix4f matrix = pose.pose();
		Vector3f scratch = new Vector3f();
		Vector3f normal = new Vector3f();
		for (ModelPart.Polygon polygon : cube.polygons) {
			pose.transformNormal(polygon.normal(), normal);
			for (ModelPart.Vertex vertex : polygon.vertices()) {
				Vector3f at = matrix.transformPosition(vertex.worldX(), vertex.worldY(), vertex.worldZ(), scratch);
				buffer.addVertex(at.x(), at.y(), at.z(), color, vertex.u(), vertex.v(), overlay, light, normal.x(), normal.y(), normal.z());
			}
		}
	}

	/** Torn quads (model pixels), each its own colour times {@code tint}. */
	private static void quads(List<TornMesh.Quad> quads, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int tint) {
		if (quads.isEmpty()) {
			return;
		}
		Matrix4f matrix = pose.pose();
		Vector3f at = new Vector3f();
		Vector3f normal = new Vector3f();
		for (TornMesh.Quad quad : quads) {
			pose.transformNormal(quad.normal(), normal);
			int color = multiply(quad.color(), tint);
			for (float[] corner : quad.corners()) {
				matrix.transformPosition(corner[0] / 16.0F, corner[1] / 16.0F, corner[2] / 16.0F, at);
				buffer.addVertex(at.x(), at.y(), at.z(), color, corner[3], corner[4], overlay, light, normal.x(), normal.y(), normal.z());
			}
		}
	}

	private static int multiply(int a, int b) {
		if (b == -1) {
			return a;
		}
		int alpha = (a >>> 24) * (b >>> 24) / 255;
		int red = (a >> 16 & 0xFF) * (b >> 16 & 0xFF) / 255;
		int green = (a >> 8 & 0xFF) * (b >> 8 & 0xFF) / 255;
		int blue = (a & 0xFF) * (b & 0xFF) / 255;
		return alpha << 24 | red << 16 | green << 8 | blue;
	}

	// --- A severed part drawn loose (a Vanilla+ gib) ---

	/**
	 * A severed part drawn on its own, at rest (Vanilla+'s severed limbs and heads): its skin's quads (the limb's own box from
	 * its tear down, and its outer layer; a head's own boxes and the neck under it), its insides' quads, and its middle and
	 * half its size (model pixels).
	 */
	public record Loose(List<TornMesh.Quad> skin, List<TornMesh.Quad> gore, Vector3f middle, Vector3f half, TornShape.@Nullable Neck neck) {
	}

	/** {@code model}'s part {@code part} (a part bit) severed as {@code torn} says, or null if that part can't be torn. */
	public static @Nullable Loose loose(Model<?> model, int part, TornState torn) {
		Rig rig = rig(model);
		TornMesh.Piece piece = TornMesh.Piece.of(part);
		if (rig == Rig.NONE || piece == null || !(model instanceof HumanoidModel<?> humanoid)) {
			return null;
		}
		if (piece == TornMesh.Piece.HEAD) {
			if (rig.head == null || rig.hanging == null) {
				return null;
			}
			TornMesh neck = TornMesh.neck(rig.hanging, torn.seed(), TornMesh.Part.SEVERED, torn.gore(), torn.clean(HEAD), torn.kind());
			List<TornMesh.Quad> skin = new java.util.ArrayList<>();
			restingQuads(humanoid.head, 0.0F, 0.0F, 0.0F, skin, 2);
			skin.addAll(neck.quads(TornMesh.Layer.SKIN));
			ModelPart.Cube head = rig.head;
			return new Loose(skin, neck.quads(TornMesh.Layer.GORE),
				new Vector3f((head.minX + head.maxX) / 2.0F, (head.minY + head.maxY) / 2.0F + TornTuning.NECK_HANG / 2.0F, (head.minZ + head.maxZ) / 2.0F),
				new Vector3f((head.maxX - head.minX) / 2.0F, (head.maxY - head.minY + TornTuning.NECK_HANG) / 2.0F, (head.maxZ - head.minZ) / 2.0F),
				rig.hanging);
		}
		LimbRig limb = rig.limbs[piece.ordinal() + 1];
		if (limb == null) {
			return null;
		}
		TornMesh mesh = TornMesh.limb(piece, limb.box(), torn.seed(), TornMesh.Part.SEVERED, torn.gore(), torn.clean(part), torn.kind());
		List<TornMesh.Quad> skin = new java.util.ArrayList<>(mesh.quads(TornMesh.Layer.SKIN));
		skin.addAll(mesh.quads(TornMesh.Layer.SLEEVE));
		TornShape.Limb box = limb.box();
		return new Loose(skin, mesh.quads(TornMesh.Layer.GORE),
			new Vector3f((box.x0() + box.x1()) / 2.0F, (box.tear() + box.bottom()) / 2.0F, (box.z0() + box.z1()) / 2.0F),
			new Vector3f((box.x1() - box.x0()) / 2.0F + box.shell(), (box.bottom() - box.tear()) / 2.0F, (box.z1() - box.z0()) / 2.0F + box.shell()),
			null);
	}

	/** {@code part}'s boxes and those hung from it (unturned, {@code depth} deep), at rest, moved by {@code x}, {@code y}, {@code z}. */
	private static void restingQuads(ModelPart part, float x, float y, float z, List<TornMesh.Quad> into, int depth) {
		for (ModelPart.Cube cube : cubes(part)) {
			for (ModelPart.Polygon polygon : cube.polygons) {
				ModelPart.Vertex[] vertices = polygon.vertices();
				if (vertices.length != 4) {
					continue;
				}
				float[][] corners = new float[4][];
				for (int i = 0; i < 4; i++) {
					ModelPart.Vertex v = vertices[i];
					corners[i] = new float[] {v.x() + x, v.y() + y, v.z() + z, v.u(), v.v()};
				}
				into.add(new TornMesh.Quad(corners, new Vector3f(polygon.normal()), -1));
			}
		}
		if (depth <= 0) {
			return;
		}
		for (ModelPart hung : children(part).values()) {
			if (hung.visible && hung.xRot == 0.0F && hung.yRot == 0.0F && hung.zRot == 0.0F) {
				restingQuads(hung, x + hung.x, y + hung.y, z + hung.z, into, depth - 1);
			}
		}
	}

	/** Draws loose quads (model pixels, the pose already in pixels), each its own colour times {@code tint}. */
	public static void drawLoose(List<TornMesh.Quad> quads, PoseStack.Pose pose, VertexConsumer buffer, int light, int tint) {
		Matrix4f matrix = pose.pose();
		Vector3f at = new Vector3f();
		Vector3f normal = new Vector3f();
		for (TornMesh.Quad quad : quads) {
			pose.transformNormal(quad.normal(), normal);
			int color = multiply(quad.color(), tint);
			for (float[] corner : quad.corners()) {
				matrix.transformPosition(corner[0], corner[1], corner[2], at);
				buffer.addVertex(at.x(), at.y(), at.z(), color, corner[3], corner[4], OverlayTexture.NO_OVERLAY, light, normal.x(), normal.y(),
					normal.z());
			}
		}
	}

	// --- Reading a model, once ---

	private static Rig rig(Model<?> model) {
		Rig rig = RIGS.get(model);
		if (rig == null) {
			rig = read(model);
			RIGS.put(model, rig);
		}
		return rig;
	}

	/** A body's boxes: a person's model only, and not a resource pack's rebuilt one (its parts change as it's drawn). */
	private static Rig read(Model<?> model) {
		if (!(model instanceof HumanoidModel<?> humanoid) || rebuilt(model.root())) {
			return Rig.NONE;
		}
		Rig rig = new Rig();
		ModelPart[] limbs = {null, humanoid.rightArm, humanoid.leftArm, humanoid.rightLeg, humanoid.leftLeg};
		boolean any = false;
		for (int i = 1; i < limbs.length; i++) {
			rig.limbs[i] = limb(model.root(), limbs[i], OUTER[i]);
			any |= rig.limbs[i] != null;
		}
		rig.torso = largest(humanoid.body);
		rig.head = largest(humanoid.head);
		if (rig.head != null) {
			SkinMap chin = CubeSkin.of(rig.head);
			float width = Math.round(Math.min(TornTuning.NECK_WIDTH, (rig.head.maxX - rig.head.minX) / 2.0F) * 2.0F) / 2.0F;
			if (width >= 1.0F) {
				rig.hanging = new TornShape.Neck(chin, width, (rig.head.minX + rig.head.maxX) / 2.0F, rig.head.maxY,
					(rig.head.minZ + rig.head.maxZ) / 2.0F);
				if (rig.torso != null) {
					rig.collar = new TornShape.Neck(chin, width, (rig.torso.minX + rig.torso.maxX) / 2.0F, rig.torso.minY,
						(rig.torso.minZ + rig.torso.maxZ) / 2.0F);
				}
			}
		}
		return any || rig.collar != null || rig.hanging != null ? rig : Rig.NONE;
	}

	/**
	 * A limb that can tear: one box of its own, of a size the columns fit, and nothing hung from it but its outer layer
	 * (one box, unmoved) or empty parts; its outer layer may also be beside it, named so.
	 */
	private static @Nullable LimbRig limb(ModelPart root, ModelPart part, String outerName) {
		List<ModelPart.Cube> own = cubes(part);
		if (own.size() != 1) {
			return null;
		}
		ModelPart.Cube cube = own.get(0);
		ModelPart outer = null;
		ModelPart.Cube outerCube = null;
		boolean child = false;
		for (Map.Entry<String, ModelPart> entry : children(part).entrySet()) {
			ModelPart hung = entry.getValue();
			if (entry.getKey().startsWith(HALF)) {
				// (a ragdoll's two halves of the limb, hidden but while it's drawn bent: see the stump's own halves in #limb)
				continue;
			}
			if (entry.getKey().equals(outerName) && cubes(hung).size() == 1 && children(hung).isEmpty()
				&& hung.x == 0.0F && hung.y == 0.0F && hung.z == 0.0F && hung.xRot == 0.0F && hung.yRot == 0.0F && hung.zRot == 0.0F) {
				outer = hung;
				outerCube = cubes(hung).get(0);
				child = true;
			} else if (!empty(hung)) {
				return null;
			}
		}
		if (outer == null) {
			ModelPart beside = find(root, outerName);
			if (beside != null && beside != part && cubes(beside).size() == 1 && children(beside).isEmpty()) {
				outer = beside;
				outerCube = cubes(beside).get(0);
			}
		}
		TornShape.Limb box = TornShape.Limb.of(CubeSkin.of(cube), outerCube == null ? null : CubeSkin.of(outerCube));
		if (!box.tearable()) {
			return null;
		}
		return new LimbRig(part, cube, outer, outerCube, child, box);
	}

	/** Whether nothing is drawn from {@code part} or anything hung from it. */
	private static boolean empty(ModelPart part) {
		if (!cubes(part).isEmpty()) {
			return false;
		}
		for (ModelPart hung : children(part).values()) {
			if (!empty(hung)) {
				return false;
			}
		}
		return true;
	}

	/** The biggest of {@code part}'s own boxes, or null. */
	private static ModelPart.@Nullable Cube largest(ModelPart part) {
		ModelPart.Cube best = null;
		float most = 0.0F;
		for (ModelPart.Cube cube : cubes(part)) {
			float size = (cube.maxX - cube.minX) * (cube.maxY - cube.minY) * (cube.maxZ - cube.minZ);
			if (size > most) {
				most = size;
				best = cube;
			}
		}
		return best;
	}

	private static List<ModelPart.Cube> cubes(ModelPart part) {
		return ((ModelPartAccessor) (Object) part).jaymoskitchen$cubes();
	}

	private static Map<String, ModelPart> children(ModelPart part) {
		return ((ModelPartAccessor) (Object) part).jaymoskitchen$children();
	}

	private static @Nullable ModelPart find(ModelPart root, String name) {
		try {
			return root.hasChild(name) ? root.getChild(name) : root.createPartLookup().apply(name);
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** Whether {@code root} is a model Entity Model Features rebuilt (its parts change between draws). */
	private static boolean rebuilt(ModelPart root) {
		return root.getClass().getName().startsWith("traben.entity_model_features.");
	}
}
