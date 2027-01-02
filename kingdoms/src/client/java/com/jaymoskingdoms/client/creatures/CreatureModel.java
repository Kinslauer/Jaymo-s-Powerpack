package com.jaymoskingdoms.client.creatures;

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
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import org.jspecify.annotations.Nullable;

/**
 * A creature's model, built from its shape file ({@code assets/jaymoskingdoms/creature_models/<name>.json}, written together
 * with its texture by {@code tools/gen_creatures.py}): a list of boxes, each with a pivot, a size, where it sits on the
 * sheet, and how it moves ("head" turns, "legR"/"legL" and "armR"/"armL" swing, "tail" sways, "feeler" quivers, "wingL"/"wingR"
 * flap, "wobble" bobs, "crawl" writhes, "neck" turns half as far as a head and lowers in pose 1; in flight, when its creature flaps, "flyneck" and
 * "flyhead" stretch the neck out ahead, "beatL"/"beatR" beat slow and deep, and "tuckR"/"tuckL" legs fold back). A box may lean ("rot", degrees),
 * and one with a "kind" is drawn only when its creature's pose number ({@link CreatureState#look}) is that kind: one sheet
 * holds a creature's every shape (the digger's six kinds).
 */
final class CreatureModel extends EntityModel<CreatureState> implements ArmedModel<CreatureState> {
	/** A shape file read: its sheet size, scale, whether it is drawn see-through, and its boxes. */
	record Spec(int width, int height, float scale, boolean translucent, List<Box> parts) {
	}

	record Box(String name, String parent, float[] pivot, float[] box, int[] uv, String anim, float @Nullable [] rot, int kind) {
	}

	private record Moving(ModelPart part, String anim, int index) {
	}

	/** How far a "neck" swings down in pose 1 (radians). */
	private static final float NECK_DOWN = 1.1F;
	/** In flight ("flyneck", "flyhead", "beatL"/"beatR", "tuckR"/"tuckL", the wild goose): how far the neck leans out ahead and the legs fold back (radians), and how fast the slow, deep wingbeat goes. */
	private static final float NECK_OUT = 1.35F, LEGS_BACK = 1.3F, BEAT = 0.45F;

	/** A small bird ("birdbody", "birdhead", "songwingL"/"songwingR", the songbirds): how far it tips forward to fly and to peck (radians), how far its wings turn to lie flat on the air, and its quick wingbeat. */
	private static final float BIRD_LEVEL = 0.6F, BIRD_PECK = 0.9F, BIRD_SPREAD = 0.9F, BIRD_BEAT = 1.3F;

	private final ModelPart root;
	private final List<Moving> moving = new ArrayList<>();
	/** The boxes drawn only for one kind, and which. */
	private final List<Moving> kinds = new ArrayList<>();
	/** Each kind's right arm, from the body down to it (key -1: a shape with no kinds), where a held item sits; and the parts hidden while one is held (a staff, a stake). */
	private final Map<Integer, List<ModelPart>> rightArms = new HashMap<>();
	private final List<ModelPart> handsFull = new ArrayList<>();
	/** How far down the arm (pixels) the vanilla hand holds an item, and the arm's length here: the item is drawn that much nearer the shoulder. */
	private static final float HAND_AT = 10.0F, ARM_LENGTH = 7.0F;

	CreatureModel(ModelPart root, Spec spec) {
		super(root);
		this.root = root;
		Map<String, ModelPart> found = new HashMap<>();
		Map<String, String> parentOf = new HashMap<>();
		for (Box b : spec.parts()) {
			parentOf.put(b.name(), b.parent());
		}
		int i = 0;
		for (Box b : spec.parts()) {
			ModelPart parent = b.parent() == null ? root : found.get(b.parent());
			ModelPart part = parent.getChild(b.name());
			found.put(b.name(), part);
			if (b.anim().equals("armR")) {
				List<ModelPart> chain = new ArrayList<>();
				for (String n = b.parent(); n != null; n = parentOf.get(n)) {
					chain.add(0, found.get(n));
				}
				chain.add(part);
				this.rightArms.put(b.kind(), chain);
			}
			if (b.name().endsWith("_staff") || b.name().endsWith("_held")) {
				this.handsFull.add(part);
			}
			if (b.kind() >= 0) {
				this.kinds.add(new Moving(part, "", b.kind()));
			}
			if (!b.anim().isEmpty()) {
				this.moving.add(new Moving(part, b.anim(), i++));
			}
		}
	}

	static Spec load(String name) {
		String path = "/assets/jaymoskingdoms/creature_models/" + name + ".json";
		try (Reader in = new InputStreamReader(CreatureModel.class.getResourceAsStream(path), StandardCharsets.UTF_8)) {
			JsonObject o = JsonParser.parseReader(in).getAsJsonObject();
			List<Box> parts = new ArrayList<>();
			for (JsonElement e : o.getAsJsonArray("parts")) {
				JsonObject p = e.getAsJsonObject();
				parts.add(new Box(p.get("name").getAsString(), p.get("parent").isJsonNull() ? null : p.get("parent").getAsString(), floats(p.getAsJsonArray("pivot")),
					floats(p.getAsJsonArray("box")), ints(p.getAsJsonArray("uv")), p.get("anim").getAsString(),
					p.has("rot") && !p.get("rot").isJsonNull() ? floats(p.getAsJsonArray("rot")) : null, p.has("kind") ? p.get("kind").getAsInt() : -1));
			}
			return new Spec(o.get("width").getAsInt(), o.get("height").getAsInt(), o.get("scale").getAsFloat(), o.get("translucent").getAsBoolean(), parts);
		} catch (Exception e) {
			throw new IllegalStateException("creature model " + name, e);
		}
	}

	private static float[] floats(JsonArray a) {
		float[] out = new float[a.size()];
		for (int i = 0; i < out.length; i++) {
			out[i] = a.get(i).getAsFloat();
		}
		return out;
	}

	private static int[] ints(JsonArray a) {
		int[] out = new int[a.size()];
		for (int i = 0; i < out.length; i++) {
			out[i] = a.get(i).getAsInt();
		}
		return out;
	}

	static LayerDefinition layer(Spec spec) {
		MeshDefinition mesh = new MeshDefinition();
		Map<String, PartDefinition> defs = new HashMap<>();
		for (Box b : spec.parts()) {
			PartDefinition parent = b.parent() == null ? mesh.getRoot() : defs.get(b.parent());
			float[] x = b.box();
			PartDefinition def = parent.addOrReplaceChild(b.name(), CubeListBuilder.create().texOffs(b.uv()[0], b.uv()[1])
				.addBox(x[0], x[1], x[2], x[3], x[4], x[5]), b.rot() == null ? PartPose.offset(b.pivot()[0], b.pivot()[1], b.pivot()[2])
					: PartPose.offsetAndRotation(b.pivot()[0], b.pivot()[1], b.pivot()[2], b.rot()[0] * Mth.DEG_TO_RAD, b.rot()[1] * Mth.DEG_TO_RAD, b.rot()[2] * Mth.DEG_TO_RAD));
			defs.put(b.name(), def);
		}
		return LayerDefinition.create(mesh, spec.width(), spec.height());
	}

	@Override
	public void setupAnim(CreatureState state) {
		super.setupAnim(state);
		float walk = state.walkAnimationPos, speed = state.walkAnimationSpeed, age = state.ageInTicks;
		if (state.lie) {
			this.root.xRot = -Mth.HALF_PI;
		}
		for (Moving k : this.kinds) {
			k.part().visible = k.index() == state.look;
		}
		if (state.armed) {
			for (ModelPart p : this.handsFull) {
				p.visible = false;
			}
		}
		for (Moving m : this.moving) {
			ModelPart p = m.part();
			switch (m.anim()) {
				case "head" -> {
					p.yRot += state.yRot * Mth.DEG_TO_RAD;
					p.xRot += state.xRot * Mth.DEG_TO_RAD;
				}
				case "neck" -> {
					// a long neck: it turns a little with the head, and goes down to feed, to bow or to sleep (pose 1)
					p.yRot += state.yRot * Mth.DEG_TO_RAD * 0.5F;
					p.xRot += state.look == 1 ? NECK_DOWN : state.xRot * Mth.DEG_TO_RAD * 0.5F;
				}
				case "legR" -> p.xRot += Mth.cos(walk * 0.6662F) * 1.4F * speed;
				case "legL" -> p.xRot += Mth.cos(walk * 0.6662F + Mth.PI) * 1.4F * speed;
				case "armR" -> {
					p.xRot += Mth.cos(walk * 0.6662F + Mth.PI) * 1.2F * speed;
					if (state.armed && state.swingAnimation > 0.0F) {
						// a swing of what it holds: up and over
						p.xRot -= Mth.sin(state.swingAnimation * Mth.PI) * 2.2F;
					}
					p.zRot += Mth.cos(age * 0.09F) * 0.05F + 0.05F;
				}
				case "armL" -> {
					p.xRot += Mth.cos(walk * 0.6662F) * 1.2F * speed;
					p.zRot -= Mth.cos(age * 0.09F) * 0.05F + 0.05F;
				}
				case "tail" -> p.yRot += Mth.cos(walk * 0.6662F) * 0.4F * speed + Mth.sin(age * 0.08F + m.index()) * 0.12F;
				case "feeler" -> {
					p.yRot += Mth.sin(age * 0.3F + m.index() * 1.7F) * 0.25F;
					p.xRot += Mth.sin(age * 0.21F + m.index()) * 0.1F;
				}
				case "flyneck" -> {
					// a goose's neck: as "neck" on the ground, stretched out ahead in flight
					p.yRot += state.yRot * Mth.DEG_TO_RAD * 0.5F;
					p.xRot += state.flaps ? NECK_OUT : state.look == 1 ? NECK_DOWN : state.xRot * Mth.DEG_TO_RAD * 0.5F;
				}
				case "flyhead" -> p.xRot -= state.flaps ? NECK_OUT : 0.0F;
				case "beatL" -> p.zRot += state.flaps ? Mth.sin(age * BEAT) * 0.85F : 1.1F;
				case "beatR" -> p.zRot -= state.flaps ? Mth.sin(age * BEAT) * 0.85F : 1.1F;
				case "tuckR" -> p.xRot += state.flaps ? LEGS_BACK : Mth.cos(walk * 0.6662F) * 1.4F * speed;
				case "tuckL" -> p.xRot += state.flaps ? LEGS_BACK : Mth.cos(walk * 0.6662F + Mth.PI) * 1.4F * speed;
				case "wingL" -> p.zRot += state.flaps ? Mth.sin(age * 0.9F) * 0.7F : 1.1F;
				case "wingR" -> p.zRot -= state.flaps ? Mth.sin(age * 0.9F) * 0.7F : 1.1F;
				case "birdbody" -> p.xRot += state.flaps ? BIRD_LEVEL : state.look == 1 ? BIRD_PECK : 0.0F;
				case "birdhead" -> {
					// a small bird's head stays level while its body tips forward to fly
					p.yRot += state.yRot * Mth.DEG_TO_RAD;
					p.xRot += (state.flaps ? -BIRD_LEVEL : 0.0F) + state.xRot * Mth.DEG_TO_RAD * 0.7F;
				}
				case "songwingL" -> {
					// spread flat to the air, and beating
					if (state.flaps) {
						p.yRot -= BIRD_SPREAD;
						p.zRot -= Mth.HALF_PI + Mth.sin(age * BIRD_BEAT) * 0.9F;
					}
				}
				case "songwingR" -> {
					if (state.flaps) {
						p.yRot += BIRD_SPREAD;
						p.zRot += Mth.HALF_PI + Mth.sin(age * BIRD_BEAT) * 0.9F;
					}
				}
				case "wobble" -> {
					p.y += Mth.sin(age * 0.1F) * 0.8F;
					p.yScale = 1.0F + Mth.sin(age * 0.12F) * 0.03F;
				}
				case "crawl" -> p.zRot += Mth.sin(age * 0.6F) * 0.3F;
				default -> {
				}
			}
		}
	}

	@Override
	public void translateToHand(CreatureState state, HumanoidArm arm, PoseStack poseStack) {
		// (the item is held in the right hand; the left has none)
		List<ModelPart> chain = this.rightArms.getOrDefault(state.look, this.rightArms.get(-1));
		if (chain == null) {
			return;
		}
		this.root.translateAndRotate(poseStack);
		for (ModelPart part : chain) {
			part.translateAndRotate(poseStack);
		}
		poseStack.translate(0.0F, -(HAND_AT - ARM_LENGTH) / 16.0F, 0.0F);
	}
}
