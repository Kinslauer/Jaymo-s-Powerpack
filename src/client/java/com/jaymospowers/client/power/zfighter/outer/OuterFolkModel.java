package com.jaymospowers.client.power.zfighter.outer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.util.Mth;

/** The shape of one of the ten peoples, as {@code tools/gen_outer_folk.py} writes them all: change the shapes there. */
final class OuterFolkModel extends EntityModel<OuterFolkRenderer.State> {
	private static final int SIZE = 128;
	private static final String[] PARTS = {"body", "head", "right_arm", "left_arm", "right_leg", "left_leg", "right_arm2", "left_arm2"};

	private final ModelPart body, head, rightArm, leftArm, rightLeg, leftLeg, rightArm2, leftArm2;
	/** Whether they've four arms: those are held apart. */
	private final boolean four;

	private OuterFolkModel(ModelPart root, boolean four) {
		super(root);
		this.body = root.getChild("body");
		this.head = root.getChild("head");
		this.rightArm = root.getChild("right_arm");
		this.leftArm = root.getChild("left_arm");
		this.rightLeg = root.getChild("right_leg");
		this.leftLeg = root.getChild("left_leg");
		this.rightArm2 = root.getChild("right_arm2");
		this.leftArm2 = root.getChild("left_arm2");
		this.four = four;
	}

	/** Every people's, by its key. */
	static Map<String, OuterFolkModel> all() {
		try (InputStream in = OuterFolkModel.class.getResourceAsStream("/assets/jaymospowers/outer_folk/shapes.json")) {
			JsonObject shapes = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
			Map<String, OuterFolkModel> out = new HashMap<>();
			for (Map.Entry<String, JsonElement> one : shapes.entrySet()) {
				out.put(one.getKey(), make(one.getValue().getAsJsonObject()));
			}
			return out;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static OuterFolkModel make(JsonObject shape) {
		Map<String, CubeListBuilder> cubes = new HashMap<>();
		for (JsonElement e : shape.getAsJsonArray("boxes")) {
			JsonArray b = e.getAsJsonArray();
			cubes.computeIfAbsent(b.get(0).getAsString(), k -> CubeListBuilder.create()).texOffs(b.get(1).getAsInt(), b.get(2).getAsInt())
				.addBox(b.get(3).getAsFloat(), b.get(4).getAsFloat(), b.get(5).getAsFloat(), b.get(6).getAsFloat(), b.get(7).getAsFloat(), b.get(8).getAsFloat());
		}
		JsonObject pivots = shape.getAsJsonObject("pivots");
		MeshDefinition mesh = new MeshDefinition();
		for (String part : PARTS) {
			JsonArray p = pivots.getAsJsonArray(part);
			mesh.getRoot().addOrReplaceChild(part, cubes.getOrDefault(part, CubeListBuilder.create()),
				p == null ? PartPose.ZERO : PartPose.offset(p.get(0).getAsFloat(), p.get(1).getAsFloat(), p.get(2).getAsFloat()));
		}
		return new OuterFolkModel(LayerDefinition.create(mesh, SIZE, SIZE).bakeRoot(), cubes.containsKey("right_arm2"));
	}

	@Override
	public void setupAnim(OuterFolkRenderer.State state) {
		super.setupAnim(state);
		this.head.yRot = state.yRot * Mth.DEG_TO_RAD;
		this.head.xRot = state.xRot * Mth.DEG_TO_RAD;
		float speed = Math.min(state.walkAnimationSpeed, 1.0F), step = state.walkAnimationPos * 0.62F, idle = Mth.sin(state.ageInTicks * 0.05F) * 0.045F;
		this.rightLeg.xRot = Mth.cos(step) * 0.95F * speed;
		this.leftLeg.xRot = Mth.cos(step + Mth.PI) * 0.95F * speed;
		this.rightArm.xRot = Mth.cos(step + Mth.PI) * 0.6F * speed;
		this.leftArm.xRot = Mth.cos(step) * 0.6F * speed;
		this.rightArm.zRot = 0.05F + idle;
		this.leftArm.zRot = -0.05F - idle;
		if (this.four) {
			// (the upper pair up and busy, the lower folded)
			this.rightArm.zRot = 0.55F + idle;
			this.leftArm.zRot = -0.55F - idle;
			this.rightArm.xRot -= 0.35F + 0.1F * Mth.sin(state.ageInTicks * 0.21F);
			this.leftArm.xRot -= 0.35F + 0.1F * Mth.sin(state.ageInTicks * 0.17F + 1.0F);
			this.rightArm2.xRot = -0.85F + idle;
			this.leftArm2.xRot = -0.85F - idle;
			this.rightArm2.zRot = -0.25F;
			this.leftArm2.zRot = 0.25F;
		}
		if (state.attack > 0.0F) {
			this.rightArm.xRot -= Mth.sin(state.attack * Mth.PI) * 1.7F;
		}
	}
}
