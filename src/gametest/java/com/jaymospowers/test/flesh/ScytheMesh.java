package com.jaymospowers.test.flesh;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Test-only: the Dark Scythe's own meshes (the suit and the scythe) as boxes, a box for each cube they were modelled of. The mod
 * hands the game one heap of corners, in which the two halves of a bent sleeve hang together and would pass for one thick box:
 * so they are read where it draws each bone, and wait ({@link #pending}) till that heap is submitted. Reached by name: the rig
 * is built without the mod. Render thread only.
 */
public final class ScytheMesh {
	/** One cube: where it is among its bone's, its bounds and what its texture shows of them (blocks, along its own axes), those axes in the bone. */
	private record Cube(int n, float[] bounds, float[] shown, Matrix4f axes) {
	}

	/** A cube as it was drawn: {@code bone} to the world less the camera, {@code axes} in the bone; bent by {@code angle} about {@code joint} and {@code edge} (blocks). */
	record Drawn(String path, String layer, String texture, int n, float[] bounds, float[] shown, Matrix4f bone, Matrix4f axes, float angle, float joint, float edge) {
	}

	private static final String IN = "com.wope.armorrebalance.core.client.";
	/** The mod's pictures: whatever it draws loose in them has been read cube by cube already, or is light. */
	static final String PICTURES = "darkscythe:";
	private static final Map<Object, Map<String, List<Cube>>> CUBES = new WeakHashMap<>();
	private static List<Drawn> pending = new ArrayList<>();
	private static String texture = "";

	private ScytheMesh() {
	}

	public static void suit(final Object mesh) {
		texture = String.valueOf(Mods.get(mesh, "texture"));
	}

	/** A bone of the suit, on {@code part} as it stands now. */
	public static void worn(final Object bone, final ModelPart part, final Object bend, final Matrix4f before, final PoseStack pose) {
		if (!Recorder.watching()) {
			return;
		}
		final String name = (String) Mods.get(bone, "name");
		final float[] start = (float[]) ((Map<?, ?>) Mods.field(IN + "ArmorModel", "START")).get(name);
		final PoseStack at = new PoseStack();
		at.last().pose().set(pose.last().pose());
		part.translateAndRotate(at);
		if (name.equals("left_leg")) {
			// (the mod draws this one a hair wider)
			at.scale(1.006F, 1.0F, 1.006F);
		}
		// the mesh is modelled on its feet, the part hangs from its joint
		final Matrix4f to = new Matrix4f().translation((8.0F - (start == null ? 0.0F : start[0])) / 16.0F, (24.0F - (start == null ? 0.0F : start[1])) / 16.0F, -0.5F)
			.scale(-1.0F, -1.0F, 1.0F).mul(blocks(before));
		final boolean bent = start != null && bend != null;
		final String path = "root/" + switch (name) {
			case "right_arm", "left_arm", "right_leg", "left_leg", "head", "body" -> name;
			// (the halo, the flaps and the tail are bones of their own: they swing)
			case "halo" -> "head/halo";
			default -> "body/" + name;
		};
		keep(path, "armour", texture, bone, at.last().pose(), to, bent ? (Float) Mods.on(bend, "angle") : 0.0F, bent ? (Float) Mods.on(bend, "joint") / 16.0F : 0.0F,
			bent ? (Float) Mods.on(bend, "edge") / 16.0F : 0.0F);
	}

	/** A bone of the scythe. */
	public static void held(final Object mesh, final Object bone, final Matrix4f before, final PoseStack pose) {
		if (Recorder.watching()) {
			keep("item/" + Mods.get(bone, "name"), "held", String.valueOf(Mods.get(mesh, "texture")), bone, pose.last().pose(), blocks(before), 0.0F, 0.0F, 0.0F);
		}
	}

	private static void keep(final String path, final String layer, final String texture, final Object bone, final Matrix4f pose, final Matrix4f to,
		final float angle, final float joint, final float edge) {
		for (Cube cube : CUBES.computeIfAbsent(bone, key -> new java.util.HashMap<>()).computeIfAbsent(texture, key -> cubes(bone, key))) {
			pending.add(new Drawn(path, layer, texture, cube.n, cube.bounds, cube.shown, new Matrix4f(pose), new Matrix4f(to).mul(cube.axes), angle, joint, edge));
		}
	}

	/** What has been drawn since the last time, for the heap now submitted; null if nothing was. */
	static List<Drawn> take() {
		if (pending.isEmpty()) {
			return null;
		}
		final List<Drawn> out = pending;
		pending = new ArrayList<>();
		return out;
	}

	/** A turn of the mod's (in pixels) in blocks. */
	private static Matrix4f blocks(final Matrix4f pixels) {
		final Matrix4f out = pixels == null ? new Matrix4f() : new Matrix4f(pixels);
		return out.setTranslation(out.m30() / 16.0F, out.m31() / 16.0F, out.m32() / 16.0F);
	}

	private static List<Cube> cubes(final Object bone, final String texture) {
		final List<Cube> out = new ArrayList<>();
		final List<?> quads = (List<?>) Mods.get(bone, "quads");
		for (Object box : (List<?>) Mods.get(bone, "boxes")) {
			final List<float[]> corners = new ArrayList<>();
			final List<float[]> uvs = new ArrayList<>();
			for (Object quad : quads.subList((Integer) Mods.on(box, "from"), (Integer) Mods.on(box, "to"))) {
				final Vector3f[] at = (Vector3f[]) Mods.on(quad, "pos");
				final float[] q = new float[12];
				for (int i = 0; i < 4; i++) {
					q[i * 3] = at[i].x / 16.0F;
					q[i * 3 + 1] = at[i].y / 16.0F;
					q[i * 3 + 2] = at[i].z / 16.0F;
				}
				corners.add(q);
				uvs.add((float[]) Mods.on(quad, "uv"));
			}
			final Quads.Piece piece = Quads.whole(corners);
			final Matrix4f back = new Matrix4f(piece.axes()).invert();
			final List<Texels.Face> faces = new ArrayList<>();
			for (int f = 0; f < corners.size(); f++) {
				final float[][] face = new float[4][];
				for (int i = 0; i < 4; i++) {
					final Vector3f p = back.transformPosition(new Vector3f(corners.get(f)[i * 3], corners.get(f)[i * 3 + 1], corners.get(f)[i * 3 + 2]));
					face[i] = new float[] {p.x, p.y, p.z, uvs.get(f)[i * 2], uvs.get(f)[i * 2 + 1]};
				}
				faces.add(new Texels.Face(face));
			}
			out.add(new Cube(out.size(), piece.bounds(), Texels.shown(piece, texture, () -> faces), piece.axes()));
		}
		return out;
	}

	// ---- its blows

	private static final String[] SCYTHE = {"REAP", "CHOP", "WHIRL"}, BARE = {"JAB", "CROSS", "HOOK", "KICK"};

	/** Which of the mod's blows or tricks {@code entity} is in, for the log and a case's "clip"; empty without the mod or a blow. */
	static String shows(final net.minecraft.world.entity.Entity entity) {
		if (!(entity instanceof LivingEntity) || !Mods.has(IN + "Fighters")) {
			return "";
		}
		final Object fighter = Mods.call(IN + "Fighters", "of", entity);
		if (fighter == null) {
			return "";
		}
		final Object blow = Mods.get(fighter, "blow"), trick = Mods.get(fighter, "trick"), style = Mods.get(fighter, "style");
		String out = "";
		if ((Boolean) Mods.on(blow, "on")) {
			final int code = (Integer) Mods.get(blow, "code");
			final String[] chain = style.getClass().getSimpleName().equals("BareStyle") ? BARE : SCYTHE;
			out = " SCYTHE " + (code >= 0 && code < chain.length ? chain[code] : code == 20 ? "RUNNING" : code == 21 ? "FALLING" : "OTHER" + code);
		}
		if ((Boolean) Mods.on(trick, "on")) {
			final Object act = Mods.get(trick, "act");
			for (String name : List.of("hop", "slide", "land")) {
				out += act == Mods.get(style, name) ? " TRICK " + name.toUpperCase(java.util.Locale.ROOT) : "";
			}
		}
		return out;
	}

	/** Its blows leave no light behind them: a trail is no part of a body, and would pass for one in the pictures. */
	static void noTrail() {
		if (Mods.has("com.wope.armorrebalance.core.Settings")) {
			Mods.on(Mods.field("com.wope.armorrebalance.core.Settings", "TRAIL"), "set", false);
		}
	}
}
