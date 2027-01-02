package com.jaymoskitchen.client.ragdoll;

import com.geckolib.cache.model.GeoBone;
import com.geckolib.cache.model.GeoQuad;
import com.geckolib.cache.model.GeoVertex;
import com.geckolib.cache.model.cuboid.CuboidGeoBone;
import com.geckolib.cache.model.cuboid.GeoCube;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskitchen.client.mixin.GeoEntityRendererAccessor;
import com.jaymoskitchen.client.mixin.LivingEntityRendererInvoker;
import com.jaymoskitchen.client.mixin.ModelPartAccessor;
import com.jaymoskitchen.ragdoll.LearnedRigs;
import com.jaymoskitchen.ragdoll.MeasuredRig;
import com.jaymoskitchen.ragdoll.ModelMeasure;
import com.jaymoskitchen.ragdoll.RagdollRig;
import com.jaymoskitchen.ragdoll.RagdollShapes;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Measures the bodies of mobs nobody measured beforehand from the models this client draws them with (Ragdoll Deaths
 * builds every body from its model as it dies; ours are built on the server, which has no models, so the first client
 * to draw a mob measures it and the server keeps the measurement, see {@link LearnedRigs}). A game model's parts are read
 * at rest, a GeckoLib model's bones with their modelled turns taken out, as {@link GeoStraighten} lays them; both are
 * handed to {@link ModelMeasure}. Each kind of mob is tried once a session; grown ones only (a baby's body is the grown
 * one's, smaller).
 */
public final class RigMeasure {
	private RigMeasure() {
	}

	private static final Set<String> TRIED = ConcurrentHashMap.newKeySet();
	/** The kinds of mob there's nothing more to ask about: asked of every model drawn, every frame. */
	private static final Set<EntityType<?>> SETTLED = ConcurrentHashMap.newKeySet();

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(LearnedRigs.Rigs.TYPE, (payload, ctx) -> {
			for (String line : payload.lines()) {
				MeasuredRig.learn(line);
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			TRIED.clear();
			SETTLED.clear();
			MeasuredRig.forgetLearned();
		});
	}

	/** The id to measure a mob of this type by, and its shape; null when it needs no measuring. */
	private static String wanted(EntityType<?> type, LivingEntityRenderState state) {
		if (type == null || type == EntityTypes.PLAYER || state.isBaby || SETTLED.contains(type)) {
			return null;
		}
		String id = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
		if (TRIED.contains(id) || MeasuredRig.known(id)) {
			SETTLED.add(type);
			return null;
		}
		if (!ClientPlayNetworking.canSend(LearnedRigs.Measured.TYPE)) {
			return null;
		}
		RagdollRig.Shape shape = RagdollShapes.of(type, type.getWidth(), type.getHeight());
		if (shape != RagdollRig.Shape.HUMANOID && shape != RagdollRig.Shape.QUADRUPED) {
			// (a lump or a snake: never measured, so not asked again every frame)
			TRIED.add(id);
			return null;
		}
		return id;
	}

	/** A game model about to be drawn (see {@code RagdollModelMixin}): measured if it is its mob's own model. */
	public static void model(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living)) {
			return;
		}
		String id = wanted(living.entityType, living);
		if (id == null || PackRig.of(model)) {
			return;
		}
		EntityRenderer<?, ?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(living);
		if (!(renderer instanceof LivingEntityRenderer<?, ?, ?> drawn) || drawn.getModel() != model) {
			// (armour, a layer's model: not the body itself)
			return;
		}
		TRIED.add(id);
		try {
			PoseStack scale = new PoseStack();
			((LivingEntityRendererInvoker) drawn).jaymoskitchen$scale(living, scale);
			Vector3f size = scale.last().pose().getScale(new Vector3f());
			List<ModelMeasure.Part> parts = new ArrayList<>();
			walk(model.root(), "root", -1, new Matrix4f(), parts);
			send(id, living, size.y() * living.scale, size.x() / Math.max(size.y(), 1.0E-4F), parts);
		} catch (RuntimeException e) {
			// a model that can't be read at rest: its mob keeps the guessed body
		}
	}

	/** A GeckoLib model about to be drawn (see {@code GeoLimpMobMixin}). */
	public static void geo(GeoEntityRenderer<?, ?> renderer, RenderPassInfo<?> info) {
		if (!((Object) info.renderState() instanceof LivingEntityRenderState living)) {
			return;
		}
		String id = wanted(living.entityType, living);
		if (id == null) {
			return;
		}
		TRIED.add(id);
		try {
			GeoEntityRendererAccessor access = (GeoEntityRendererAccessor) renderer;
			float high = access.jaymoskitchen$scaleHeight(), wide = access.jaymoskitchen$scaleWidth();
			List<ModelMeasure.Part> parts = new ArrayList<>();
			for (GeoBone bone : info.model().topLevelBones()) {
				bone(bone, -1, parts);
			}
			send(id, living, high * living.scale, wide / Math.max(high, 1.0E-4F), parts);
		} catch (RuntimeException e) {
			// (as above)
		}
	}

	/**
	 * Measures and sends: {@code drawn} how much bigger than its model the mob is drawn, {@code across} how much wider
	 * again than tall (a renderer that stretches its model).
	 */
	private static void send(String id, LivingEntityRenderState state, float drawn, float across, List<ModelMeasure.Part> parts) {
		if (!(drawn > 0.01F) || !(across > 0.01F) || !(state.boundingBoxWidth > 0.0F) || !(state.boundingBoxHeight > 0.0F)) {
			return;
		}
		if (Math.abs(across - 1.0F) > 1.0E-3F) {
			List<ModelMeasure.Part> wide = new ArrayList<>(parts.size());
			for (ModelMeasure.Part p : parts) {
				float[] b = p.box();
				wide.add(new ModelMeasure.Part(p.name(), p.parent(), p.px() * across, p.py(), p.pz() * across,
					b == null ? null : new float[] {b[0] * across, b[1], b[2] * across, b[3] * across, b[4], b[5] * across}));
			}
			parts = wide;
		}
		EntityType<?> type = state.entityType;
		RagdollRig.Shape shape = RagdollShapes.of(type, type.getWidth(), type.getHeight());
		String line = ModelMeasure.measure(id, state.boundingBoxWidth / drawn, state.boundingBoxHeight / drawn, shape, parts);
		if (line != null && line.length() <= 1024) {
			ClientPlayNetworking.send(new LearnedRigs.Measured(line));
		}
	}

	/** A game model's parts at rest, in the mob's space: a limb or head hanging straight, as a ragdoll draws them. */
	private static void walk(ModelPart part, String name, int parent, Matrix4f above, List<ModelMeasure.Part> out) {
		PartPose rest = part.getInitialPose();
		Matrix4f here = new Matrix4f(above).translate(rest.x(), rest.y(), rest.z());
		if (!ModelMeasure.hangsStraight(name)) {
			here.rotateZYX(rest.zRot(), rest.yRot(), rest.xRot());
		}
		if (rest.xScale() != 1.0F || rest.yScale() != 1.0F || rest.zScale() != 1.0F) {
			here.scale(rest.xScale(), rest.yScale(), rest.zScale());
		}
		Vector3f pivot = here.transformPosition(new Vector3f());
		float[] box = null;
		if (part.visible && !part.skipDraw) {
			for (ModelPart.Cube cube : ((ModelPartAccessor) (Object) part).jaymoskitchen$cubes()) {
				box = grow(box, here, cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ);
			}
		}
		int index = out.size();
		out.add(new ModelMeasure.Part(name, parent, pivot.x() / 16.0F, 1.501F - pivot.y() / 16.0F, -pivot.z() / 16.0F, box));
		for (Map.Entry<String, ModelPart> child : ((ModelPartAccessor) (Object) part).jaymoskitchen$children().entrySet()) {
			if (!child.getKey().startsWith("jaymoskitchen_")) {
				walk(child.getValue(), child.getKey(), index, here, out);
			}
		}
	}

	/** Grows a box (in the mob's space) round a cube's corners in model pixels. */
	private static float[] grow(float[] box, Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1) {
		Vector3f v = new Vector3f();
		for (int c = 0; c < 8; c++) {
			m.transformPosition((c & 1) == 0 ? x0 : x1, (c & 2) == 0 ? y0 : y1, (c & 4) == 0 ? z0 : z1, v);
			box = include(box, v.x() / 16.0F, 1.501F - v.y() / 16.0F, -v.z() / 16.0F);
		}
		return box;
	}

	private static float[] include(float[] box, float x, float y, float z) {
		if (box == null) {
			return new float[] {x, y, z, x, y, z};
		}
		box[0] = Math.min(box[0], x);
		box[1] = Math.min(box[1], y);
		box[2] = Math.min(box[2], z);
		box[3] = Math.max(box[3], x);
		box[4] = Math.max(box[4], y);
		box[5] = Math.max(box[5], z);
		return box;
	}

	/**
	 * A GeckoLib bone and those under it, in the mob's space with no bone turned (a hunched body stood straight, as it's
	 * laid on a ragdoll): GeckoLib keeps a model's x the other way round from the game's and its vertices in blocks, its
	 * pivots in pixels.
	 */
	private static void bone(GeoBone bone, int parent, List<ModelMeasure.Part> out) {
		float[] box = null;
		if (bone instanceof CuboidGeoBone cuboid) {
			for (GeoCube cube : cuboid.cubes) {
				PoseStack turn = new PoseStack();
				cube.translateToPivotPoint(turn);
				cube.rotate(turn);
				cube.translateAwayFromPivotPoint(turn);
				Matrix4f m = turn.last().pose();
				Vector3f v = new Vector3f();
				for (GeoQuad quad : cube.quads()) {
					if (quad == null) {
						continue;
					}
					for (GeoVertex vertex : quad.vertices()) {
						m.transformPosition(vertex.posX(), vertex.posY(), vertex.posZ(), v);
						box = include(box, -v.x(), v.y(), -v.z());
					}
				}
			}
		}
		int index = out.size();
		out.add(new ModelMeasure.Part(bone.name(), parent, -bone.pivotX() / 16.0F, bone.pivotY() / 16.0F, -bone.pivotZ() / 16.0F, box));
		for (GeoBone child : bone.children()) {
			bone(child, index, out);
		}
	}
}
