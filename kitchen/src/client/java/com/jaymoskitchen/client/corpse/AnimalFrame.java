package com.jaymoskitchen.client.corpse;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.butchery.Skeletons;
import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.corpse.Corpses;
import com.jaymoskitchen.corpse.Wear;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;

/**
 * The bone stand's animal, removed from its support: posed on the body's ragdoll as it lies (Andy 2026-12-26: "the skeletons
 * that drop from butchered animals should have a ragdoll for the model too, it sits flat as of now"), or, with no ragdoll
 * to go by, laid on one side where the corpse is.
 */
record AnimalFrame(ModelPart model, ModelPart ribs, float height, float halfWidth, float centreZ, ModelPart trunk, List<Limb> limbs) {
	private static final Map<String, AnimalFrame> MODELS = new HashMap<>();

	/**
	 * A bone turned to follow the ragdoll's limb {@code limb} (RagdollPose#HEAD and on), drawn on its own from its pivot
	 * ({@code px, py, pz}, pixels) so the shared model is never changed: its way at rest ({@code restX, restY, restZ}, the
	 * model's space) turned onto the limb's.
	 */
	record Limb(ModelPart part, int limb, float px, float py, float pz, float restX, float restY, float restZ) {
	}

	static void extract(CorpseEntity corpse, CorpseRenderer.State state, float partialTicks) {
		state.frame = null;
		state.inside = null;
		state.framePose = null;
		if (!Wear.flag(corpse.wear(), Wear.FRAME_BIT)) {
			return;
		}
		var type = corpse.sourceType();
		if (type == null || type == EntityTypes.SKELETON) {
			return;
		}
		var kind = Skeletons.kind(type);
		if (kind == null) {
			// only the animals with a skeleton model leave a frame (CharredBones#hasSkeleton)
			return;
		}
		String name = kind.model();
		boolean headless = (corpse.missing() & CorpseEntity.PART_HEAD) != 0;
		state.frame = model(name, headless);
		float scale = corpse.clientBody(0) instanceof LivingEntity mob ? mob.getScale() : 1.0F;
		state.frameScale = type.getDimensions().height() * scale / state.frame.height;
		state.frameYaw = corpse.getYRot();
		state.frameTint = Wear.get(corpse.wear(), Wear.CHAR) > 0 ? 0xFF403733 : 0xFFE6D5B4;
		state.frameScraps = CorpseRenderer.scraps(corpse);
		if (corpse.carrier() != null || corpse.isPassenger() || corpse.slungOn() != null || corpse.pinned() >= 0) {
			// held, slung, in a cart or nailed up: its old points are no good (as CorpseRenderer forgets a body's)
			com.jaymoskitchen.client.ragdoll.ClientRagdolls.forget(corpse.getId());
			return;
		}
		var track = com.jaymoskitchen.client.ragdoll.ClientRagdolls.get(corpse.getId());
		if (track != null) {
			state.framePose = com.jaymoskitchen.client.ragdoll.RagdollPose.of(track.rig, track.points(partialTicks), state.x, state.y,
				state.z, track.side(partialTicks), track.sideUp(), false, Corpses.isBird(type), track.spin(partialTicks),
				track.loose(partialTicks));
		}
	}

	private static AnimalFrame model(String name, boolean headless) {
		return MODELS.computeIfAbsent(headless ? name + "_headless" : name, key -> load(name, headless));
	}

	static void inside(CorpseRenderer.State state, LivingEntity mob) {
		var kind = Skeletons.kind(mob.getType());
		String name = kind != null ? kind.model() : Corpses.isBird(mob.getType()) ? "bird" : "quadruped";
		state.inside = model(name, false);
		state.frameScale = mob.getType().getDimensions().height() * mob.getScale() / state.inside.height;
	}

	void submitInside(CorpseRenderer.State state, PoseStack pose, SubmitNodeCollector collector) {
		pose.pushPose();
		pose.rotate(Axis.YP.rotationDegrees(180));
		float scale = state.frameScale;
		pose.scale(scale, scale, scale);
		pose.translate(0, -4 / 16.0F, 0);
		collector.submitModelPart(ribs, pose, RenderTypes.entityCutout(JaymosKitchen.id("textures/block/skeleton.png")),
			state.lightCoords, OverlayTexture.NO_OVERLAY, null, 0xFFE6D5B4);
		pose.popPose();
	}

	void submit(CorpseRenderer.State state, PoseStack pose, SubmitNodeCollector collector) {
		if (state.framePose != null) {
			submitPosed(state, state.framePose, pose, collector);
			return;
		}
		pose.pushPose();
		pose.rotate(Axis.YP.rotationDegrees(180 - state.frameYaw));
		float scale = state.frameScale;
		pose.scale(scale, scale, scale);
		pose.translate(0, halfWidth, -centreZ);
		pose.rotate(Axis.ZP.rotationDegrees(90));
		pose.translate(0, -height / 2 - 4 / 16.0F, 0);
		// fresh bones are red with what's left on them (Dressed#withScraps), bleaching as they lie
		collector.submitModelPart(model, pose, RenderTypes.entityCutout(Dressed.withScraps(JaymosKitchen.id("textures/block/skeleton.png"),
			state.frameScraps)), state.lightCoords, OverlayTexture.NO_OVERLAY, null, state.frameTint);
		pose.popPose();
	}

	/**
	 * Drawn on its ragdoll: stood as the mob's own model stands (as the rib cage inside a gutted body is, {@link
	 * #submitInside}), moved onto the ragdoll, its legs and neck each turned the way the body's are drawn.
	 */
	private void submitPosed(CorpseRenderer.State state, com.jaymoskitchen.client.ragdoll.RagdollPose ragdoll, PoseStack pose,
		SubmitNodeCollector collector) {
		var texture = RenderTypes.entityCutout(Dressed.withScraps(JaymosKitchen.id("textures/block/skeleton.png"), state.frameScraps));
		pose.pushPose();
		pose.mulPose(ragdoll.body);
		pose.rotate(Axis.YP.rotationDegrees(180));
		float scale = state.frameScale;
		pose.scale(scale, scale, scale);
		pose.translate(0, -4 / 16.0F, 0);
		collector.submitModelPart(trunk, pose, texture, state.lightCoords, OverlayTexture.NO_OVERLAY, null, state.frameTint);
		float[] way = new float[3];
		for (Limb limb : limbs) {
			pose.pushPose();
			pose.translate(limb.px() / 16.0F, limb.py() / 16.0F, limb.pz() / 16.0F);
			if (ragdoll.drawnDirection(limb.limb(), way)) {
				// the standing body's space to the model's, as turned above (half a turn about y)
				pose.rotate(new Quaternionf().rotationTo(limb.restX(), limb.restY(), limb.restZ(), -way[0], way[1], -way[2]));
			}
			collector.submitModelPart(limb.part(), pose, texture, state.lightCoords, OverlayTexture.NO_OVERLAY, null, state.frameTint);
			pose.popPose();
		}
		pose.popPose();
	}

	// The generated stand models use absolute pixel coordinates, a four-pixel plinth and X-axis joint rotations.
	private static AnimalFrame load(String name, boolean headless) {
		String path = "/assets/jaymoskitchen/geckolib/models/block/skeleton_" + name + ".geo.json";
		try (var reader = new InputStreamReader(Objects.requireNonNull(AnimalFrame.class.getResourceAsStream(path)), StandardCharsets.UTF_8)) {
			JsonArray bones = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("minecraft:geometry")
				.get(0).getAsJsonObject().getAsJsonArray("bones");
			JsonObject spine = null;
			float top = 0, width = 0, front = 0, back = 0;
			for (var entry : bones) {
				var bone = entry.getAsJsonObject();
				if (bone.get("name").getAsString().equals("spine")) {
					spine = bone;
				}
				if (!bone.has("cubes") || bone.get("name").getAsString().equals("rod")) {
					continue;
				}
				for (var element : bone.getAsJsonArray("cubes")) {
					var cube = element.getAsJsonObject();
					var o = cube.getAsJsonArray("origin");
					var s = cube.getAsJsonArray("size");
					width = Math.max(width, at(o, 0) + at(s, 0));
					top = Math.max(top, at(o, 1) + at(s, 1));
					front = Math.min(front, at(o, 2));
					back = Math.max(back, at(o, 2) + at(s, 2));
				}
			}
			// the bones that follow the ragdoll's legs and head, cut off the trunk to be drawn turned on their own
			var limbs = new ArrayList<Limb>();
			var cut = new java.util.HashSet<String>();
			for (var entry : bones) {
				var bone = entry.getAsJsonObject();
				String bname = bone.get("name").getAsString();
				int limb = ragdollLimb(bone);
				if (limb < 0 || !unturnedAbove(bones, bone)) {
					continue;
				}
				var pivot = bone.getAsJsonArray("pivot");
				float px = at(pivot, 0), py = at(pivot, 1), pz = at(pivot, 2);
				boolean head = limb == com.jaymoskitchen.client.ragdoll.RagdollPose.HEAD;
				limbs.add(new Limb(part(bones, bone, px, py, pz, headless, Set.of()), limb, px, py, pz, 0, head ? 0 : -1, head ? -1 : 0));
				cut.add(bname);
			}
			return new AnimalFrame(part(bones, bones.get(0).getAsJsonObject(), 0, 0, 0, headless, Set.of()),
				part(new JsonArray(), Objects.requireNonNull(spine), 0, 0, 0, false, Set.of()), (top - 4) / 16, width / 16, (front + back) / 32,
				part(bones, bones.get(0).getAsJsonObject(), 0, 0, 0, headless, cut), List.copyOf(limbs));
		} catch (java.io.IOException e) {
			throw new IllegalStateException(path, e);
		}
	}

	/**
	 * The ragdoll limb a bone follows (RagdollPose's order), or -1: the neck the head, each leg its own. The model's +x is the
	 * animal's right as it's drawn (turned half round to stand as the mob's model does).
	 */
	private static int ragdollLimb(JsonObject bone) {
		String name = bone.get("name").getAsString();
		boolean right = at(bone.getAsJsonArray("pivot"), 0) > 0;
		if (name.equals("neck")) {
			return com.jaymoskitchen.client.ragdoll.RagdollPose.HEAD;
		}
		if (name.startsWith("front_")) {
			return right ? com.jaymoskitchen.client.ragdoll.RagdollPose.RIGHT_FRONT : com.jaymoskitchen.client.ragdoll.RagdollPose.LEFT_FRONT;
		}
		if (name.startsWith("hind_")) {
			return right ? com.jaymoskitchen.client.ragdoll.RagdollPose.RIGHT_HIND : com.jaymoskitchen.client.ragdoll.RagdollPose.LEFT_HIND;
		}
		return -1;
	}

	/** Whether no bone it hangs from is turned (so its pivot is where it's drawn from, in the model's own space). */
	private static boolean unturnedAbove(JsonArray bones, JsonObject bone) {
		JsonObject at = bone;
		while (at.has("parent")) {
			String parent = at.get("parent").getAsString();
			JsonObject next = null;
			for (var entry : bones) {
				if (entry.getAsJsonObject().get("name").getAsString().equals(parent)) {
					next = entry.getAsJsonObject();
				}
			}
			if (next == null) {
				return false;
			}
			if (next.has("rotation")) {
				for (var angle : next.getAsJsonArray("rotation")) {
					if (angle.getAsFloat() != 0) {
						return false;
					}
				}
			}
			at = next;
		}
		return true;
	}

	private static float at(JsonArray v, int i) {
		return v.get(i).getAsFloat();
	}

	/** A bone and the bones under it, but none named in {@code cut}. */
	private static ModelPart part(JsonArray bones, JsonObject bone, float px, float py, float pz, boolean headless, Set<String> cut) {
		var pivot = bone.getAsJsonArray("pivot");
		float x = at(pivot, 0), y = at(pivot, 1), z = at(pivot, 2);
		var children = new HashMap<String, ModelPart>();
		for (var entry : bones) {
			var child = entry.getAsJsonObject();
			String name = child.get("name").getAsString();
			if (!(headless && name.equals("head")) && !name.equals("rod") && !cut.contains(name) && child.has("parent")
					&& child.get("parent").equals(bone.get("name"))) {
				children.put(name, part(bones, child, x, y, z, headless, cut));
			}
		}
		var cubes = new ArrayList<ModelPart.Cube>();
		if (bone.has("cubes")) {
			for (var entry : bone.getAsJsonArray("cubes")) {
				var cube = entry.getAsJsonObject();
				var o = cube.getAsJsonArray("origin");
				var s = cube.getAsJsonArray("size");
				cubes.add(new ModelPart.Cube(0, 0, at(o, 0) - x, at(o, 1) - y, at(o, 2) - z,
					at(s, 0), at(s, 1), at(s, 2), 0, 0, 0, false, 16, 16, EnumSet.allOf(Direction.class)));
			}
		}
		ModelPart part = new ModelPart(cubes, children);
		part.setPos(x - px, y - py, z - pz);
		if (bone.has("rotation")) {
			part.xRot = -at(bone.getAsJsonArray("rotation"), 0) * Mth.DEG_TO_RAD;
		}
		return part;
	}
}
