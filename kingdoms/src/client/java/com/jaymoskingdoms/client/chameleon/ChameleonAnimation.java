/*
 * Ported from Cold Sweat by Mikul (Momo-Softworks), https://github.com/Momo-Studios/Cold-Sweat (branch 26.2-FG,
 * client/renderer/animation/Animation.java, AnimationBatch.java, Keyframe.java and client/renderer/ChameleonAnimations.java),
 * GNU General Public License v3: see kingdoms/src/main/resources/licenses/cold-sweat/LICENSE. An unofficial Fabric port,
 * with Mikul's blessing (2026-12-24).
 * Changed: the keyframe, track and batch classes live in one file; a batch loads its file on first use rather than at
 * class load (the resource manager may not be ready then); Cold Sweat's blend is written out inline.
 */
package com.jaymoskingdoms.client.chameleon;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymoskingdoms.JaymosKingdoms;
import java.io.InputStreamReader;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/** One of the chameleon's Blockbench animations (assets/jaymoskingdoms/animation/chameleon.animation.*.json). */
final class ChameleonAnimation {
	static final ChameleonAnimation WALK = new ChameleonAnimation("walk");
	static final ChameleonAnimation IDLE = new ChameleonAnimation("idle");
	static final ChameleonAnimation EAT = new ChameleonAnimation("eat");
	static final ChameleonAnimation RIDE = new ChameleonAnimation("ride");

	private record Keyframe(float time, float x, float y, float z) {
	}

	/** One bone's position and rotation keyframes over the animation's length. */
	private static final class Track {
		final List<Keyframe> pos;
		final List<Keyframe> rot;
		final float duration;

		Track(float duration, List<Keyframe> pos, List<Keyframe> rot) {
			this.duration = duration;
			this.pos = pos;
			this.rot = rot;
		}

		void apply(float time, ModelPart part, boolean offset) {
			if (this.duration <= 0) {
				return;
			}
			float progress = time % this.duration;
			if (!this.pos.isEmpty()) {
				Keyframe[] around = around(this.pos, progress);
				part.x = blend(around[0].x, around[1].x, progress, around[0].time, around[1].time) + (offset ? part.x : 0);
				part.y = blend(around[0].y, around[1].y, progress, around[0].time, around[1].time) + (offset ? part.y : 0);
				part.z = blend(around[0].z, around[1].z, progress, around[0].time, around[1].time) + (offset ? part.z : 0);
			}
			if (!this.rot.isEmpty()) {
				Keyframe[] around = around(this.rot, progress);
				part.xRot = Mth.DEG_TO_RAD * blend(around[0].x, around[1].x, progress, around[0].time, around[1].time) + (offset ? part.xRot : 0);
				part.yRot = Mth.DEG_TO_RAD * blend(around[0].y, around[1].y, progress, around[0].time, around[1].time) + (offset ? part.yRot : 0);
				part.zRot = Mth.DEG_TO_RAD * blend(around[0].z, around[1].z, progress, around[0].time, around[1].time) + (offset ? part.zRot : 0);
			}
		}

		private static Keyframe[] around(List<Keyframe> frames, float progress) {
			Keyframe next = frames.get(0);
			Keyframe prev = frames.get(frames.size() - 1);
			for (int i = 0; i < frames.size(); i++) {
				Keyframe frame = frames.get(i);
				if (frame.time >= progress) {
					next = frame;
					prev = frames.get(i == 0 ? frames.size() - 1 : i - 1);
					break;
				}
			}
			return new Keyframe[] {prev, next};
		}
	}

	/** Cold Sweat's blend: from {@code a} to {@code b} as {@code t} goes from {@code min} to {@code max}, held at the ends. */
	static float blend(float a, float b, float t, float min, float max) {
		if (max == min) {
			return t >= max ? b : a;
		}
		return a + (b - a) * Mth.clamp((t - min) / (max - min), 0.0F, 1.0F);
	}

	private final String name;
	private Map<String, Track> tracks;

	private ChameleonAnimation(String name) {
		this.name = name;
	}

	void animateAll(Map<String, ModelPart> parts, float time, boolean offset) {
		parts.forEach((name, part) -> this.animate(name, part, time, offset));
	}

	void animate(String bone, ModelPart part, float time, boolean offset) {
		Track track = this.tracks().get(bone);
		if (track != null) {
			track.apply(time, part, offset);
		}
	}

	private Map<String, Track> tracks() {
		if (this.tracks == null) {
			this.tracks = load(JaymosKingdoms.id("animation/chameleon.animation." + this.name + ".json"));
		}
		return this.tracks;
	}

	private static Map<String, Track> load(Identifier path) {
		Map<String, Track> tracks = new HashMap<>();
		try (Reader reader = new InputStreamReader(Minecraft.getInstance().getResourceManager().getResource(path).orElseThrow().open())) {
			JsonObject animations = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("animations");
			for (Map.Entry<String, JsonElement> animation : animations.entrySet()) {
				JsonObject anim = animation.getValue().getAsJsonObject();
				float length = anim.get("animation_length").getAsFloat();
				for (Map.Entry<String, JsonElement> bone : anim.getAsJsonObject("bones").entrySet()) {
					JsonObject obj = bone.getValue().getAsJsonObject();
					tracks.put(bone.getKey(), new Track(length, frames(obj, "position"), frames(obj, "rotation")));
				}
			}
		} catch (Exception e) {
			JaymosKingdoms.LOGGER.warn("Couldn't read the chameleon animation {}", path, e);
		}
		return tracks;
	}

	private static List<Keyframe> frames(JsonObject bone, String key) {
		List<Keyframe> frames = new ArrayList<>();
		if (!bone.has(key)) {
			return frames;
		}
		JsonObject channel = bone.getAsJsonObject(key);
		if (channel.has("vector")) {
			frames.add(frame(0, channel.getAsJsonArray("vector")));
			return frames;
		}
		for (Map.Entry<String, JsonElement> entry : channel.entrySet()) {
			frames.add(frame(Float.parseFloat(entry.getKey()), entry.getValue().getAsJsonObject().getAsJsonArray("vector")));
		}
		return frames;
	}

	private static Keyframe frame(float time, JsonArray vector) {
		return new Keyframe(time, number(vector.get(0)), number(vector.get(1)), number(vector.get(2)));
	}

	private static float number(JsonElement element) {
		try {
			return element.getAsFloat();
		} catch (Exception e) {
			String text = element.getAsString();
			return text.equals("-") ? 0 : Float.parseFloat(text.replaceAll("[^\\d-.]", ""));
		}
	}
}
