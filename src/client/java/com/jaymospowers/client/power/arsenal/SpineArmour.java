package com.jaymospowers.client.power.arsenal;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymospowers.JaymosPowers;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/** The plate a form's folded spines carry, made by {@code tools/arsenal_armour.py}. Only the left side's is kept. */
final class SpineArmour {
	/** What a piece moves with. */
	enum On { BODY, ARM, LEG }

	/** What one pair of wings carries: a piece for each finger. */
	record Pair(Identifier texture, Piece[] pieces) {}

	/** The points a finger lies along, one for each joint past the wrist, and the faces that hang from it. */
	record Piece(On on, Vec3[] spine, Face[] faces) {}

	/** A face in the space of what it's on, its texture coordinates, and which of the finger's joints each corner hangs from. */
	record Face(On on, Vec3[] at, float[] uv, int[] joint) {}

	private SpineArmour() {}

	static Pair[] load(String name) {
		String path = "/assets/" + JaymosPowers.MOD_ID + "/spine_armour/" + name + ".json";
		Identifier texture = JaymosPowers.id("textures/entity/spine_armour/" + name + ".png");
		try (InputStream in = Objects.requireNonNull(SpineArmour.class.getResourceAsStream(path), path)) {
			JsonArray pairs = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray();
			Pair[] read = new Pair[pairs.size()];
			for (int i = 0; i < read.length; i++) {
				JsonArray fingers = pairs.get(i).getAsJsonArray();
				Piece[] pieces = new Piece[fingers.size()];
				for (int k = 0; k < pieces.length; k++) pieces[k] = piece(fingers.get(k).getAsJsonObject());
				read[i] = new Pair(texture, pieces);
			}
			return read;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static Piece piece(JsonObject json) {
		JsonArray points = json.getAsJsonArray("spine"), quads = json.getAsJsonArray("quads");
		Vec3[] spine = new Vec3[points.size()];
		for (int i = 0; i < spine.length; i++) spine[i] = point(points.get(i).getAsJsonArray(), 0);
		Face[] faces = new Face[quads.size()];
		for (int i = 0; i < faces.length; i++) faces[i] = face(quads.get(i), spine);
		return new Piece(On.valueOf(json.get("on").getAsString().toUpperCase(Locale.ROOT)), spine, faces);
	}

	/** What it's on, then x, y, z, u, v for each corner. */
	private static Face face(JsonElement json, Vec3[] spine) {
		JsonArray n = json.getAsJsonArray();
		Vec3[] at = new Vec3[4];
		float[] uv = new float[8];
		int[] joint = new int[4];
		for (int k = 0; k < 4; k++) {
			at[k] = point(n, 1 + k * 5);
			uv[k * 2] = n.get(4 + k * 5).getAsFloat();
			uv[k * 2 + 1] = n.get(5 + k * 5).getAsFloat();
			int nearest = 0;
			for (int i = 1; i < spine.length; i++) {
				if (spine[i].distanceToSqr(at[k]) < spine[nearest].distanceToSqr(at[k])) nearest = i;
			}
			joint[k] = nearest + 1;
		}
		return new Face(On.values()[n.get(0).getAsInt()], at, uv, joint);
	}

	private static Vec3 point(JsonArray n, int from) {
		return new Vec3(n.get(from).getAsDouble(), n.get(from + 1).getAsDouble(), n.get(from + 2).getAsDouble());
	}
}
