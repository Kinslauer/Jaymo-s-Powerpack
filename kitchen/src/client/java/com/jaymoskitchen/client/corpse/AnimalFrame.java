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
import java.util.Objects;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;

/** The bone stand's animal, removed from its support and lying on one side. */
record AnimalFrame(ModelPart model, ModelPart ribs, float height, float halfWidth, float centreZ) {
	private static final Map<String, AnimalFrame> MODELS = new HashMap<>();

	static void extract(CorpseEntity corpse, CorpseRenderer.State state) {
		state.frame = null;
		state.inside = null;
		if (!Wear.flag(corpse.wear(), Wear.FRAME_BIT)) {
			return;
		}
		var type = corpse.sourceType();
		if (type == null || type == EntityTypes.SKELETON) {
			return;
		}
		var kind = Skeletons.ANIMALS.get(BuiltInRegistries.ENTITY_TYPE.getKey(type));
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
	}

	private static AnimalFrame model(String name, boolean headless) {
		return MODELS.computeIfAbsent(headless ? name + "_headless" : name, key -> load(name, headless));
	}

	static void inside(CorpseRenderer.State state, LivingEntity mob) {
		var kind = Skeletons.ANIMALS.get(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()));
		String name = kind != null ? kind.model() : Corpses.isBird(mob.getType()) ? "chicken" : "wolf";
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
			return new AnimalFrame(part(bones, bones.get(0).getAsJsonObject(), 0, 0, 0, headless),
				part(new JsonArray(), Objects.requireNonNull(spine), 0, 0, 0, false), (top - 4) / 16, width / 16, (front + back) / 32);
		} catch (java.io.IOException e) {
			throw new IllegalStateException(path, e);
		}
	}

	private static float at(JsonArray v, int i) {
		return v.get(i).getAsFloat();
	}

	private static ModelPart part(JsonArray bones, JsonObject bone, float px, float py, float pz, boolean headless) {
		var pivot = bone.getAsJsonArray("pivot");
		float x = at(pivot, 0), y = at(pivot, 1), z = at(pivot, 2);
		var children = new HashMap<String, ModelPart>();
		for (var entry : bones) {
			var child = entry.getAsJsonObject();
			String name = child.get("name").getAsString();
			if (!(headless && name.equals("head")) && !name.equals("rod") && child.has("parent") && child.get("parent").equals(bone.get("name"))) {
				children.put(name, part(bones, child, x, y, z, headless));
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
