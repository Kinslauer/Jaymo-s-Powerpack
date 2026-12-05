package com.jaymospowers.client.power.chrono;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/**
 * A Kaiju Buster's model: a Rim rig (CC0), ported by {@code tools/rim_port.py --busters} to
 * {@code assets/jaymospowers/buster_models/<form>.json}: parts, each with a pivot and rotation (degrees) relative to its parent
 * and its boxes (origin, size, where on the sheet), the way a vanilla model is built. It walks with long slow strides, and moves
 * by the names the rigs give their parts for its signature move: the Tempest throws up all three arms ({@code third_arm}) to call
 * the storm, the Stinger drives both arms through with its {@code *_sting_blade}s, the Drill fires its {@code harpoon_head} and
 * spins its {@code *_drill}s.
 */
final class BusterModel extends EntityModel<BusterState> {
	record Spec(int width, int height, List<Part> parts) {
		/** How tall it stands at its own size (model units, a sixteenth of a block), from its feet at 24 up to its highest box. */
		float tall() {
			Map<String, float[]> at = new HashMap<>();
			float top = 24.0F;
			for (Part p : this.parts) {
				float[] base = at.getOrDefault(p.parent(), new float[3]);
				float[] here = {base[0] + p.pivot()[0], base[1] + p.pivot()[1], base[2] + p.pivot()[2]};
				at.put(p.name(), here);
				for (Cube c : p.cubes()) {
					top = Math.min(top, here[1] + c.origin()[1]);
				}
			}
			return 24.0F - top;
		}
	}

	record Part(String name, String parent, float[] pivot, float[] rotation, List<Cube> cubes) {
	}

	record Cube(float[] origin, float[] size, int[] uv) {
	}

	/** How far a stride swings the legs and arms, and how fast the stride turns over (a giant's slow steps). */
	static final float LEG_SWING = 0.55F, ARM_SWING = 0.35F, STRIDE = 0.22F;

	private final Map<String, ModelPart> parts = new HashMap<>();

	BusterModel(ModelPart root, Spec spec) {
		super(root);
		for (Part p : spec.parts()) {
			ModelPart parent = this.parts.getOrDefault(p.parent(), root);
			this.parts.put(p.name(), parent.getChild(p.name()));
		}
	}

	static Spec load(String name) {
		String path = "/assets/jaymospowers/buster_models/" + name + ".json";
		try (Reader in = new InputStreamReader(BusterModel.class.getResourceAsStream(path), StandardCharsets.UTF_8)) {
			JsonObject o = JsonParser.parseReader(in).getAsJsonObject();
			List<Part> parts = new ArrayList<>();
			for (JsonElement e : o.getAsJsonArray("parts")) {
				JsonObject p = e.getAsJsonObject();
				List<Cube> cubes = new ArrayList<>();
				for (JsonElement c : p.getAsJsonArray("cubes")) {
					JsonObject cube = c.getAsJsonObject();
					int[] uv = {cube.getAsJsonArray("uv").get(0).getAsInt(), cube.getAsJsonArray("uv").get(1).getAsInt()};
					cubes.add(new Cube(floats(cube.getAsJsonArray("origin")), floats(cube.getAsJsonArray("size")), uv));
				}
				parts.add(new Part(p.get("name").getAsString(), p.get("parent").getAsString(), floats(p.getAsJsonArray("pivot")),
					floats(p.getAsJsonArray("rotation")), cubes));
			}
			return new Spec(o.get("width").getAsInt(), o.get("height").getAsInt(), parts);
		} catch (Exception e) {
			throw new IllegalStateException("kaiju buster model " + name, e);
		}
	}

	private static float[] floats(JsonArray a) {
		float[] out = new float[a.size()];
		for (int i = 0; i < out.length; i++) {
			out[i] = a.get(i).getAsFloat();
		}
		return out;
	}

	static LayerDefinition layer(Spec spec) {
		MeshDefinition mesh = new MeshDefinition();
		Map<String, PartDefinition> defs = new HashMap<>();
		for (Part p : spec.parts()) {
			PartDefinition parent = defs.getOrDefault(p.parent(), mesh.getRoot());
			CubeListBuilder cubes = CubeListBuilder.create();
			for (Cube c : p.cubes()) {
				cubes.texOffs(c.uv()[0], c.uv()[1]).addBox(c.origin()[0], c.origin()[1], c.origin()[2], c.size()[0], c.size()[1], c.size()[2]);
			}
			float[] r = p.rotation();
			defs.put(p.name(), parent.addOrReplaceChild(p.name(), cubes, PartPose.offsetAndRotation(p.pivot()[0], p.pivot()[1], p.pivot()[2],
				r[0] * Mth.DEG_TO_RAD, r[1] * Mth.DEG_TO_RAD, r[2] * Mth.DEG_TO_RAD)));
		}
		return LayerDefinition.create(mesh, spec.width(), spec.height());
	}

	private void add(String name, float x, float y, float z) {
		ModelPart p = this.parts.get(name);
		if (p != null) {
			p.xRot += x;
			p.yRot += y;
			p.zRot += z;
		}
	}

	private void push(String name, float z) {
		ModelPart p = this.parts.get(name);
		if (p != null) {
			p.z += z;
		}
	}

	@Override
	public void setupAnim(BusterState state) {
		super.setupAnim(state);
		float phase = state.walkAnimationPos * STRIDE, speed = Math.min(1.0F, state.walkAnimationSpeed * 2.0F), age = state.ageInTicks;
		float swing = Mth.cos(phase), counter = Mth.cos(phase + Mth.PI);
		add("right_leg", swing * LEG_SWING * speed, 0.0F, 0.0F);
		add("left_leg", counter * LEG_SWING * speed, 0.0F, 0.0F);
		add("right_shin", Math.max(0.0F, -swing) * LEG_SWING * speed, 0.0F, 0.0F);
		add("left_shin", Math.max(0.0F, -counter) * LEG_SWING * speed, 0.0F, 0.0F);
		add("right_arm", counter * ARM_SWING * speed, 0.0F, 0.0F);
		add("left_arm", swing * ARM_SWING * speed, 0.0F, 0.0F);
		add("third_arm", swing * ARM_SWING * speed, 0.0F, 0.0F);
		float yaw = Mth.clamp(state.yRot, -40.0F, 40.0F) * Mth.DEG_TO_RAD, pitch = Mth.clamp(state.xRot, -25.0F, 25.0F) * Mth.DEG_TO_RAD;
		add("head", pitch, yaw, 0.0F);
		add("torso", Mth.sin(age * 0.04F) * 0.01F, 0.0F, 0.0F);
		// the move: up and out, then back (a sine over its length)
		float m = state.moving <= 0.0F ? 0.0F : Mth.sin(state.moving * Mth.PI);
		switch (state.kind) {
			case TEMPEST -> {
				add("right_arm", -2.6F * m, 0.0F, 0.35F * m);
				add("left_arm", -2.6F * m, 0.0F, -0.35F * m);
				add("third_arm", -2.9F * m, 0.0F, 0.0F);
				add("head", -0.4F * m, 0.0F, 0.0F);
			}
			case STINGER -> {
				add("right_arm", -1.5F * m, 0.0F, 0.0F);
				add("left_arm", -1.5F * m, 0.0F, 0.0F);
				push("right_sting_blade", -10.0F * m);
				push("left_sting_blade", -10.0F * m);
				add("torso", 0.2F * m, 0.0F, 0.0F);
			}
			case DRILL -> {
				add("right_arm", -1.4F * m, 0.0F, 0.0F);
				add("left_arm", -1.4F * m, 0.0F, 0.0F);
				push("harpoon_head", -14.0F * m);
				float spin = state.moving > 0.0F ? age * 1.2F : 0.0F;
				add("right_drill", 0.0F, spin, 0.0F);
				add("left_drill", 0.0F, -spin, 0.0F);
			}
		}
	}
}
