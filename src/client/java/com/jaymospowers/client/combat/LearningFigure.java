package com.jaymospowers.client.combat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.Learning;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * The body of a move being learnt, as the HUD's faint silhouette draws it ({@link LearningHud}): the pose at the moment its
 * blow lands, read from the move's own clip, the same file the body plays when the move is thrown. A swing's key is its
 * clip's id ({@code Learning#SWING}), read from {@code assets/<namespace>/player_animations/<name>.json} in either form
 * the pack's clips come in: Blockbench's (Fiery Combat's, bone rotations in degrees over seconds) or the emote form (our
 * own cuts, part turns over ticks). Moves with no clip to read (a Kingdoms weapon form, a boxing style, or a clip in a
 * jar that isn't ours) stand in a plain fighting stance: fists up for boxing, a weapon raised for the rest.
 * <p>
 * Each part's turn is a vanilla model part's (radians, x then y then z), and the figure is laid out as the vanilla player
 * model is (y down, the front toward -z). Read once a move and kept.
 */
final class LearningFigure {
	/** The parts' turns: x, y, z each (radians). */
	record Pose(float[] torso, float[] head, float[] rightArm, float[] leftArm, float[] rightLeg, float[] leftLeg, boolean weapon) {
	}

	/** A fighting stance with a weapon: sword arm raised in front, the other up on guard, feet apart. */
	static final Pose STANCE = new Pose(new float[] {0.0F, 0.35F, 0.0F}, new float[] {0.0F, -0.3F, 0.0F}, new float[] {-1.4F, 0.2F, 0.15F},
		new float[] {-0.7F, 0.5F, -0.1F}, new float[] {0.15F, 0.0F, 0.2F}, new float[] {-0.25F, 0.0F, -0.2F}, true);
	/** A boxer's guard: both fists up before the face, feet apart. */
	static final Pose FISTS = new Pose(new float[] {0.0F, 0.25F, 0.0F}, new float[] {0.1F, -0.25F, 0.0F}, new float[] {-1.9F, 0.5F, 0.0F},
		new float[] {-1.7F, -0.45F, 0.0F}, new float[] {0.2F, 0.0F, 0.2F}, new float[] {-0.25F, 0.0F, -0.2F}, false);

	/** Read poses, by key and peak. Few: one per move seen this session. */
	private static final Map<String, Pose> POSES = new HashMap<>();
	/** The most kept before starting again. */
	private static final int KEEP = 64;
	/** A clip with no peak told is drawn at this share of its length. */
	static final float DEFAULT_PEAK_SHARE = 0.4F;

	private LearningFigure() {
	}

	static void forget() {
		POSES.clear();
	}

	/** The pose of {@code key}'s move at its blow, {@code peak} ticks into its clip ({@link Learning#NO_PEAK}: not known). */
	static Pose of(String key, int peak) {
		String id = key + "@" + peak;
		Pose pose = POSES.get(id);
		if (pose == null) {
			if (POSES.size() >= KEEP) {
				POSES.clear();
			}
			pose = read(key, peak);
			POSES.put(id, pose);
		}
		return pose;
	}

	private static Pose read(String key, int peak) {
		if (key.startsWith(Learning.BOX)) {
			return FISTS;
		}
		if (!key.startsWith(Learning.SWING)) {
			return STANCE;
		}
		Identifier clip = Identifier.tryParse(key.substring(Learning.SWING.length()));
		if (clip == null) {
			return STANCE;
		}
		JsonObject json = load(clip);
		if (json == null) {
			return STANCE;
		}
		boolean weapon = !clip.getPath().contains("gauntlet") && !clip.getPath().contains("punch");
		try {
			Pose pose = json.has("animations") ? blockbench(json, peak, weapon) : json.has("emote") ? emote(json.getAsJsonObject("emote"), peak, weapon) : null;
			return pose == null ? STANCE : pose;
		} catch (RuntimeException e) {
			JaymosPowers.LOGGER.debug("Couldn't read the pose of {}: {}", key, e.toString());
			return STANCE;
		}
	}

	private static @Nullable JsonObject load(Identifier clip) {
		Minecraft minecraft = Minecraft.getInstance();
		for (String folder : new String[] {"player_animations/", "attack_animations/"}) {
			Identifier file = Identifier.fromNamespaceAndPath(clip.getNamespace(), folder + clip.getPath() + ".json");
			Optional<Resource> resource = minecraft.getResourceManager().getResource(file);
			if (resource.isEmpty()) {
				continue;
			}
			try (InputStream in = resource.get().open()) {
				JsonElement json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
				return json.isJsonObject() ? json.getAsJsonObject() : null;
			} catch (java.io.IOException | RuntimeException e) {
				return null;
			}
		}
		return null;
	}

	// ---- Blockbench's form ---------------------------------------------------------------------------------------------

	private static @Nullable Pose blockbench(JsonObject json, int peak, boolean weapon) {
		JsonObject animations = json.getAsJsonObject("animations");
		if (animations.size() == 0) {
			return null;
		}
		JsonObject anim = animations.entrySet().iterator().next().getValue().getAsJsonObject();
		float length = anim.has("animation_length") ? anim.get("animation_length").getAsFloat() : 1.0F;
		float time = peak > 0 ? Math.min(length, peak / 20.0F) : length * DEFAULT_PEAK_SHARE;
		JsonObject bones = anim.has("bones") ? anim.getAsJsonObject("bones") : new JsonObject();
		return new Pose(bone(bones, time, "torso", "body"), bone(bones, time, "head"), bone(bones, time, "right_arm", "rightArm"),
			bone(bones, time, "left_arm", "leftArm"), bone(bones, time, "right_leg", "rightLeg"), bone(bones, time, "left_leg", "leftLeg"), weapon);
	}

	/** A bone's turn at {@code time} (seconds), as a vanilla part's (Blockbench turns x and y the other way: {@code KeyframeClip}). */
	private static float[] bone(JsonObject bones, float time, String... names) {
		for (String name : names) {
			if (!bones.has(name) || !bones.getAsJsonObject(name).has("rotation")) {
				continue;
			}
			JsonElement rotation = bones.getAsJsonObject(name).get("rotation");
			float[] degrees;
			if (rotation.isJsonArray()) {
				degrees = vector(rotation);
			} else {
				List<float[]> keys = new ArrayList<>();
				for (Map.Entry<String, JsonElement> key : rotation.getAsJsonObject().entrySet()) {
					JsonElement v = key.getValue();
					if (v.isJsonObject()) {
						JsonObject o = v.getAsJsonObject();
						v = o.has("vector") ? o.get("vector") : o.has("post") ? o.get("post") : o.get("pre");
					}
					if (v == null || !v.isJsonArray()) {
						continue;
					}
					float[] value = vector(v);
					keys.add(new float[] {Float.parseFloat(key.getKey()), value[0], value[1], value[2]});
				}
				keys.sort((a, b) -> Float.compare(a[0], b[0]));
				degrees = at(keys, time);
			}
			return new float[] {-degrees[0] * Mth.DEG_TO_RAD, -degrees[1] * Mth.DEG_TO_RAD, degrees[2] * Mth.DEG_TO_RAD};
		}
		return new float[3];
	}

	private static float[] vector(JsonElement v) {
		JsonArray a = v.getAsJsonArray();
		float[] out = new float[3];
		for (int i = 0; i < 3 && i < a.size(); i++) {
			// (Molang in a keyframe reads as no turn)
			out[i] = a.get(i).isJsonPrimitive() && a.get(i).getAsJsonPrimitive().isNumber() ? a.get(i).getAsFloat() : 0.0F;
		}
		return out;
	}

	/** {time, x, y, z} keys, sorted: the value at {@code time}, straight between the keys either side. */
	private static float[] at(List<float[]> keys, float time) {
		if (keys.isEmpty()) {
			return new float[3];
		}
		float[] before = keys.get(0);
		if (time <= before[0]) {
			return new float[] {before[1], before[2], before[3]};
		}
		for (float[] key : keys) {
			if (key[0] >= time) {
				float t = key[0] - before[0] <= 1.0E-5F ? 1.0F : (time - before[0]) / (key[0] - before[0]);
				return new float[] {Mth.lerp(t, before[1], key[1]), Mth.lerp(t, before[2], key[2]), Mth.lerp(t, before[3], key[3])};
			}
			before = key;
		}
		return new float[] {before[1], before[2], before[3]};
	}

	// ---- the emote form --------------------------------------------------------------------------------------------------

	private static final String[] AXES = {"pitch", "yaw", "roll"};

	private static Pose emote(JsonObject emote, int peak, boolean weapon) {
		boolean degrees = emote.has("degrees") && emote.get("degrees").getAsBoolean();
		float tick = peak > 0 ? peak : emote.has("beginTick") ? emote.get("beginTick").getAsFloat()
			: (emote.has("endTick") ? emote.get("endTick").getAsFloat() : 10.0F) * DEFAULT_PEAK_SHARE;
		// part -> axis -> {tick, value} keys
		Map<String, List<List<float[]>>> parts = new HashMap<>();
		JsonArray moves = emote.has("moves") ? emote.getAsJsonArray("moves") : new JsonArray();
		for (JsonElement element : moves) {
			if (!element.isJsonObject()) {
				continue;
			}
			JsonObject move = element.getAsJsonObject();
			float at = move.has("tick") ? move.get("tick").getAsFloat() : 0.0F;
			for (Map.Entry<String, JsonElement> part : move.entrySet()) {
				if (!part.getValue().isJsonObject()) {
					continue;
				}
				JsonObject turns = part.getValue().getAsJsonObject();
				for (int axis = 0; axis < AXES.length; axis++) {
					if (turns.has(AXES[axis]) && turns.get(AXES[axis]).isJsonPrimitive()) {
						float value = turns.get(AXES[axis]).getAsFloat();
						parts.computeIfAbsent(part.getKey(), p -> List.<List<float[]>>of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>())).get(axis)
							.add(new float[] {at, degrees ? value * Mth.DEG_TO_RAD : value});
					}
				}
			}
		}
		return new Pose(part(parts, tick, "torso", "body"), part(parts, tick, "head"), part(parts, tick, "rightArm"), part(parts, tick, "leftArm"),
			part(parts, tick, "rightLeg"), part(parts, tick, "leftLeg"), weapon);
	}

	/** A part's turn at {@code tick}: from rest at tick 0, straight between its keys. */
	private static float[] part(Map<String, List<List<float[]>>> parts, float tick, String... names) {
		for (String name : names) {
			List<List<float[]>> axes = parts.get(name);
			if (axes == null) {
				continue;
			}
			float[] out = new float[3];
			for (int axis = 0; axis < 3; axis++) {
				List<float[]> keys = axes.get(axis);
				keys.sort((a, b) -> Float.compare(a[0], b[0]));
				float[] before = {0.0F, 0.0F};
				float value = 0.0F;
				boolean found = false;
				for (float[] key : keys) {
					if (key[0] >= tick) {
						float t = key[0] - before[0] <= 1.0E-5F ? 1.0F : (tick - before[0]) / (key[0] - before[0]);
						value = Mth.lerp(t, before[1], key[1]);
						found = true;
						break;
					}
					before = key;
				}
				out[axis] = found ? value : before[1];
			}
			return out;
		}
		return new float[3];
	}
}
