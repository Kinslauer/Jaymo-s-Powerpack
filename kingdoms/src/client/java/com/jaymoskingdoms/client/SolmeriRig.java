package com.jaymoskingdoms.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymoskingdoms.JaymosKingdoms;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * The flying body's bones and its keyframed loops, for {@link SolmeriPose}: ported from baranhan's Viltrumite Flight (its
 * AnimationParser, Channel, Animation, BonePose, PlayerRig and Affine; All Rights Reserved, ported with the author's written
 * leave, see licenses/viltrumite/PERMISSION.md). The loops are its own, in {@code solmeri_flight/poses.json}
 * (Blockbench's format: degrees and pixels, keyframes by the second, linear, smooth or stepped). The body is ten bones:
 * a root, a lower and an upper half, and the six parts of the player model hung off them; a pose is solved down that chain
 * into each part's place and turn.
 */
final class SolmeriRig {
	static final int ROOT = 0, LOWER_BODY = 1, UPPER_BODY = 2, HEAD = 3, BODY = 4, CAPE = 5, RIGHT_ARM = 6, LEFT_ARM = 7,
		RIGHT_LEG = 8, LEFT_LEG = 9, BONES = 10;
	private static final String[] NAMES = {"root", "lower_body", "upper_body", "head", "body", "cape", "right_arm", "left_arm",
		"right_leg", "left_leg"};
	/** Where each bone turns about, in model pixels (the player model's own pivots; the halves turn at the waist). */
	private static final float[][] PIVOT = {{0.0F, 24.0F, 0.0F}, {0.0F, 12.0F, 0.0F}, {0.0F, 12.0F, 0.0F}, {0.0F, 0.0F, 0.0F},
		{0.0F, 0.0F, 0.0F}, {0.0F, 0.0F, 2.0F}, {-5.0F, 2.0F, 0.0F}, {5.0F, 2.0F, 0.0F}, {-1.9F, 12.0F, 0.0F}, {1.9F, 12.0F, 0.0F}};
	private static final Identifier FILE = JaymosKingdoms.id("solmeri_flight/poses.json");

	private static @Nullable Map<String, Animation> loaded;
	private static boolean tried;

	private SolmeriRig() {
	}

	/** The loop called {@code name} ({@code hover_idle}, {@code hover_idle_2}, {@code hover_idle_3}, {@code fly}), or null. */
	static @Nullable Animation get(String name) {
		if (!tried) {
			tried = true;
			try (Reader reader = Minecraft.getInstance().getResourceManager().openAsReader(FILE)) {
				loaded = parse(JsonParser.parseReader(reader).getAsJsonObject());
			} catch (Exception e) {
				JaymosKingdoms.LOGGER.warn("Solmeri flight: couldn't read its poses ({})", e.toString());
				loaded = Map.of();
			}
		}
		return loaded == null ? null : loaded.get("animation.player." + name);
	}

	static BonePose[] newPose() {
		BonePose[] pose = new BonePose[BONES];
		for (int i = 0; i < BONES; i++) {
			pose[i] = new BonePose();
		}
		return pose;
	}

	// ---- the loops ----------------------------------------------------------------------------------------------------

	/** One bone's place (pixels) and turn (degrees) at a moment. */
	static final class BonePose {
		float rotX, rotY, rotZ, posX, posY, posZ;

		void reset() {
			this.rotX = this.rotY = this.rotZ = this.posX = this.posY = this.posZ = 0.0F;
		}

		void set(BonePose o) {
			this.rotX = o.rotX;
			this.rotY = o.rotY;
			this.rotZ = o.rotZ;
			this.posX = o.posX;
			this.posY = o.posY;
			this.posZ = o.posZ;
		}

		void lerpTo(BonePose o, float t) {
			this.rotX += (o.rotX - this.rotX) * t;
			this.rotY += (o.rotY - this.rotY) * t;
			this.rotZ += (o.rotZ - this.rotZ) * t;
			this.posX += (o.posX - this.posX) * t;
			this.posY += (o.posY - this.posY) * t;
			this.posZ += (o.posZ - this.posZ) * t;
		}
	}

	/** A looping animation: each bone's turn and place over its length. */
	static final class Animation {
		final float length;
		final boolean loop;
		private final @Nullable Channel[] rotation, position;
		private final float[] tmp = new float[3];

		Animation(float length, boolean loop, @Nullable Channel[] rotation, @Nullable Channel[] position) {
			this.length = length;
			this.loop = loop;
			this.rotation = rotation;
			this.position = position;
		}

		void sample(float time, BonePose[] out) {
			float t = time;
			if (this.length > 0.0F) {
				if (this.loop) {
					t = time % this.length;
					if (t < 0.0F) {
						t += this.length;
					}
				} else if (t > this.length) {
					t = this.length;
				}
			}
			for (int i = 0; i < BONES; i++) {
				BonePose p = out[i];
				p.reset();
				Channel r = this.rotation[i];
				if (r != null) {
					r.sample(t, this.tmp);
					p.rotX = this.tmp[0];
					p.rotY = this.tmp[1];
					p.rotZ = this.tmp[2];
				}
				Channel s = this.position[i];
				if (s != null) {
					s.sample(t, this.tmp);
					p.posX = this.tmp[0];
					p.posY = this.tmp[1];
					p.posZ = this.tmp[2];
				}
			}
		}
	}

	private enum Lerp {
		LINEAR, STEP, SMOOTH
	}

	/** One channel's keyframes: a value before and after each (they differ at a jump), and how to get to it. */
	private static final class Channel {
		private final float[] times;
		private final float[][] pre, post;
		private final Lerp[] modes;

		Channel(float[] times, float[][] pre, float[][] post, Lerp[] modes) {
			this.times = times;
			this.pre = pre;
			this.post = post;
			this.modes = modes;
		}

		static Channel constant(float[] value) {
			return new Channel(new float[] {0.0F}, new float[][] {value}, new float[][] {value}, new Lerp[] {Lerp.LINEAR});
		}

		void sample(float time, float[] out) {
			int n = this.times.length;
			if (n == 1 || time <= this.times[0]) {
				copy(n == 1 || time < this.times[0] ? this.pre[0] : this.post[0], out);
				return;
			}
			if (time >= this.times[n - 1]) {
				copy(this.post[n - 1], out);
				return;
			}
			int i = Arrays.binarySearch(this.times, time);
			if (i >= 0) {
				copy(this.post[i], out);
				return;
			}
			int b = -i - 1, a = b - 1;
			float t = (time - this.times[a]) / (this.times[b] - this.times[a]);
			if (this.modes[b] == Lerp.STEP) {
				copy(this.post[a], out);
				return;
			}
			float[] p1 = this.post[a], p2 = this.pre[b];
			if (this.modes[b] == Lerp.SMOOTH || this.modes[a] == Lerp.SMOOTH) {
				float[] p0 = a > 0 ? this.post[a - 1] : p1;
				float[] p3 = b < n - 1 ? this.pre[b + 1] : p2;
				for (int k = 0; k < 3; k++) {
					out[k] = catmullRom(t, p0[k], p1[k], p2[k], p3[k]);
				}
				return;
			}
			for (int k = 0; k < 3; k++) {
				out[k] = p1[k] + (p2[k] - p1[k]) * t;
			}
		}

		private static float catmullRom(float t, float p0, float p1, float p2, float p3) {
			float t2 = t * t, t3 = t2 * t;
			return 0.5F * (2.0F * p1 + (-p0 + p2) * t + (2.0F * p0 - 5.0F * p1 + 4.0F * p2 - p3) * t2
				+ (-p0 + 3.0F * p1 - 3.0F * p2 + p3) * t3);
		}

		private static void copy(float[] from, float[] to) {
			to[0] = from[0];
			to[1] = from[1];
			to[2] = from[2];
		}
	}

	private static Map<String, Animation> parse(JsonObject root) {
		Map<String, Animation> out = new HashMap<>();
		for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("animations").entrySet()) {
			JsonObject anim = e.getValue().getAsJsonObject();
			float length = anim.has("animation_length") ? anim.get("animation_length").getAsFloat() : 0.0F;
			boolean loop = anim.has("loop") && anim.get("loop").isJsonPrimitive()
				&& (anim.get("loop").getAsJsonPrimitive().isBoolean() ? anim.get("loop").getAsBoolean()
					: "true".equals(anim.get("loop").getAsString()));
			Channel[] rot = new Channel[BONES], pos = new Channel[BONES];
			if (anim.has("bones")) {
				for (Map.Entry<String, JsonElement> b : anim.getAsJsonObject("bones").entrySet()) {
					int bone = Arrays.asList(NAMES).indexOf(b.getKey());
					if (bone < 0) {
						continue;
					}
					JsonObject ch = b.getValue().getAsJsonObject();
					if (ch.has("rotation")) {
						rot[bone] = channel(ch.get("rotation"));
					}
					if (ch.has("position")) {
						pos[bone] = channel(ch.get("position"));
					}
				}
			}
			out.put(e.getKey(), new Animation(length, loop, rot, pos));
		}
		return out;
	}

	private static Channel channel(JsonElement el) {
		if (el.isJsonArray() || el.isJsonPrimitive()) {
			return Channel.constant(vec(el));
		}
		JsonObject obj = el.getAsJsonObject();
		if (obj.has("vector")) {
			return Channel.constant(vec(obj.get("vector")));
		}
		TreeMap<Float, JsonElement> sorted = new TreeMap<>();
		for (Map.Entry<String, JsonElement> k : obj.entrySet()) {
			sorted.put(Float.parseFloat(k.getKey()), k.getValue());
		}
		int n = sorted.size();
		float[] times = new float[n];
		float[][] pre = new float[n][], post = new float[n][];
		Lerp[] modes = new Lerp[n];
		List<Map.Entry<Float, JsonElement>> list = new ArrayList<>(sorted.entrySet());
		for (int i = 0; i < n; i++) {
			times[i] = list.get(i).getKey();
			JsonElement v = list.get(i).getValue();
			modes[i] = Lerp.LINEAR;
			if (v.isJsonObject()) {
				JsonObject kf = v.getAsJsonObject();
				float[] vector = kf.has("vector") ? vec(kf.get("vector")) : null;
				post[i] = kf.has("post") ? vec(kf.get("post")) : vector;
				pre[i] = kf.has("pre") ? vec(kf.get("pre")) : post[i];
				if (post[i] == null) {
					post[i] = pre[i];
				}
				if (pre[i] == null) {
					pre[i] = post[i] = new float[3];
				}
				if (kf.has("lerp_mode")) {
					String mode = kf.get("lerp_mode").getAsString();
					modes[i] = "catmullrom".equals(mode) ? Lerp.SMOOTH : "step".equals(mode) ? Lerp.STEP : Lerp.LINEAR;
				}
			} else {
				pre[i] = post[i] = vec(v);
			}
		}
		return new Channel(times, pre, post, modes);
	}

	private static float[] vec(JsonElement el) {
		float[] v = new float[3];
		if (el.isJsonArray()) {
			JsonArray arr = el.getAsJsonArray();
			for (int i = 0; i < 3 && i < arr.size(); i++) {
				v[i] = num(arr.get(i));
			}
		} else if (el.isJsonObject()) {
			JsonObject o = el.getAsJsonObject();
			if (o.has("vector")) {
				return vec(o.get("vector"));
			}
		} else {
			v[0] = v[1] = v[2] = num(el);
		}
		return v;
	}

	private static float num(JsonElement el) {
		try {
			return el.getAsFloat();
		} catch (RuntimeException e) {
			return 0.0F;
		}
	}

	// ---- the rig ------------------------------------------------------------------------------------------------------

	/** A bone of a pose in radians and model pixels (y down), with extra turns added on top of the loop's. */
	static final class Bone {
		float xRot, yRot, zRot, px, py, pz;

		void from(BonePose p) {
			this.xRot = p.rotX * DEG;
			this.yRot = p.rotY * DEG;
			this.zRot = p.rotZ * DEG;
			this.px = p.posX;
			this.py = -p.posY;
			this.pz = p.posZ;
		}
	}

	private static final float DEG = (float)(Math.PI / 180.0);

	/** Solves a pose down the chain: the root, then the upper half (head, body, arms) or the lower (legs). */
	static final class Solver {
		private final Affine root = new Affine(), upper = new Affine(), lower = new Affine(), work = new Affine();
		private final float[] euler = new float[3];
		float x, y, z, xRot, yRot, zRot;

		void chains(Bone[] bones) {
			this.root.identity();
			step(this.root, bones[ROOT], PIVOT[ROOT]);
			this.upper.set(this.root);
			step(this.upper, bones[UPPER_BODY], PIVOT[UPPER_BODY]);
			this.lower.set(this.root);
			step(this.lower, bones[LOWER_BODY], PIVOT[LOWER_BODY]);
		}

		private static void step(Affine xf, Bone b, float[] pivot) {
			xf.translate(b.px + pivot[0], b.py + pivot[1], b.pz + pivot[2]);
			xf.rotate(b.xRot, b.yRot, b.zRot);
			xf.translate(-pivot[0], -pivot[1], -pivot[2]);
		}

		/** Where {@code bone} ends up (into this solver's fields), with an extra yaw and pitch on top (the head's look). */
		void part(int bone, Bone b, float extraYaw, float extraPitch) {
			float[] pivot = PIVOT[bone];
			this.work.set(bone == RIGHT_LEG || bone == LEFT_LEG ? this.lower : this.upper);
			this.work.translate(b.px + pivot[0], b.py + pivot[1], b.pz + pivot[2]);
			this.work.rotate(b.xRot, b.yRot, b.zRot);
			if (extraYaw != 0.0F || extraPitch != 0.0F) {
				this.work.rotate(extraPitch, extraYaw, 0.0F);
			}
			this.work.euler(this.euler);
			this.x = this.work.tx;
			this.y = this.work.ty;
			this.z = this.work.tz;
			this.xRot = this.euler[0];
			this.yRot = this.euler[1];
			this.zRot = this.euler[2];
		}

		/** Blends the solved place and turn into {@code part} by {@code w}; {@code yShift} is how far its own pivot sits from
		 * the rig's (slim arms hang half a pixel lower). */
		void blendInto(ModelPart part, float w, float yShift) {
			float y = this.y + yShift;
			part.x += (this.x - part.x) * w;
			part.y += (y - part.y) * w;
			part.z += (this.z - part.z) * w;
			part.xRot += (this.xRot - part.xRot) * w;
			part.yRot += (this.yRot - part.yRot) * w;
			part.zRot += (this.zRot - part.zRot) * w;
		}
	}

	/** A 3x3 turn and a shift. */
	private static final class Affine {
		final float[] m = new float[9];
		float tx, ty, tz;

		void identity() {
			Arrays.fill(this.m, 0.0F);
			this.m[0] = this.m[4] = this.m[8] = 1.0F;
			this.tx = this.ty = this.tz = 0.0F;
		}

		void set(Affine o) {
			System.arraycopy(o.m, 0, this.m, 0, 9);
			this.tx = o.tx;
			this.ty = o.ty;
			this.tz = o.tz;
		}

		void translate(float x, float y, float z) {
			this.tx += this.m[0] * x + this.m[1] * y + this.m[2] * z;
			this.ty += this.m[3] * x + this.m[4] * y + this.m[5] * z;
			this.tz += this.m[6] * x + this.m[7] * y + this.m[8] * z;
		}

		/** Turns by x, then y, then z, as the model's parts do (applied Z·Y·X). */
		void rotate(float x, float y, float z) {
			if (x == 0.0F && y == 0.0F && z == 0.0F) {
				return;
			}
			float cx = (float)Math.cos(x), sx = (float)Math.sin(x), cy = (float)Math.cos(y), sy = (float)Math.sin(y);
			float cz = (float)Math.cos(z), sz = (float)Math.sin(z);
			float[] r = {cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx,
				sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx,
				-sy, cy * sx, cy * cx};
			float[] a = this.m.clone();
			for (int i = 0; i < 3; i++) {
				for (int j = 0; j < 3; j++) {
					this.m[i * 3 + j] = a[i * 3] * r[j] + a[i * 3 + 1] * r[3 + j] + a[i * 3 + 2] * r[6 + j];
				}
			}
		}

		/** The turn as the model's x, y, z angles. */
		void euler(float[] out) {
			float m20 = this.m[6];
			if (m20 < -0.99999F || m20 > 0.99999F) {
				out[1] = (float)Math.asin(Math.max(-1.0F, Math.min(1.0F, -m20)));
				out[0] = (float)Math.atan2(-this.m[5], this.m[4]);
				out[2] = 0.0F;
				return;
			}
			out[1] = (float)Math.asin(-m20);
			out[0] = (float)Math.atan2(this.m[7], this.m[8]);
			out[2] = (float)Math.atan2(this.m[3], this.m[0]);
		}
	}
}
