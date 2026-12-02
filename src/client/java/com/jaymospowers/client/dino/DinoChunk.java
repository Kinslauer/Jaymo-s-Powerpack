package com.jaymospowers.client.dino;

import com.jaymoskitchen.client.corpse.GibRenderer;
import com.jaymospowers.dino.entity.Dinosaur;
import com.jaymospowers.dino.rig.KModel;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-01), dinosaurs: "do they decompose and gib?" A gib chunk off a dinosaur: one of its bones' own skin and
 * shape (a slab of thigh, a length of tail, its head), cut from its model, since Jaymo's Kitchen can only cut chunks
 * from the game's model parts and a dinosaur has none.
 */
final class DinoChunk implements GibRenderer.Chunk {
	/** Its longest side at a man-sized gib (blocks), as Kitchen's own chunks are cut no longer. */
	private static final float LONGEST = 0.56F;
	/** Bones picked before taking a thin one anyway (a claw, a tooth row). */
	private static final int TRIES = 6;
	/** A bone this much thinner than it is long is passed over while tries remain. */
	private static final float THIN = 0.2F;

	private static final Map<String, DinoChunk> CUT = new HashMap<>();

	private final Identifier skin;
	/** Its quads' corners about its own middle, fitted (x, y, z per corner, four corners a quad), skin u, v and normals. */
	private final float[] pos, uv, normal;
	private final float halfHeight;

	private DinoChunk(Identifier skin, float[] pos, float[] uv, float[] normal, float halfHeight) {
		this.skin = skin;
		this.pos = pos;
		this.uv = uv;
		this.normal = normal;
		this.halfHeight = halfHeight;
	}

	/** Gib chunks of dinosaurs, for Kitchen's gib renderer. */
	static void register() {
		GibRenderer.CHUNK_SOURCES.add((body, random) -> body instanceof Dinosaur dinosaur ? of(DinoModels.get(dinosaur.species()), random) : null);
	}

	/** A chunk of one of {@code entry}'s bones picked by {@code random} (weighted by how much of the body it is). */
	static @Nullable DinoChunk of(DinoModels.Entry entry, RandomSource random) {
		KModel model = entry.model;
		if (model.quadCount == 0) {
			return null;
		}
		int bone = -1;
		for (int i = 0; i < TRIES; i++) {
			int q = random.nextInt(model.quadCount);
			int b = model.quadBone[q];
			String name = model.skeleton.names[b];
			if (name.contains("saddle")) {
				continue;
			}
			bone = b;
			float[] box = bounds(model, b);
			float longest = Math.max(box[3] - box[0], Math.max(box[4] - box[1], box[5] - box[2]));
			float thinnest = Math.min(box[3] - box[0], Math.min(box[4] - box[1], box[5] - box[2]));
			if (thinnest >= longest * THIN) {
				break;
			}
		}
		if (bone < 0) {
			return null;
		}
		int picked = bone;
		return CUT.computeIfAbsent(entry.species.id + "#" + picked, k -> cut(entry, picked));
	}

	/** The box (min x, y, z, max x, y, z) of {@code bone}'s quads. */
	private static float[] bounds(KModel model, int bone) {
		float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		for (int q = 0; q < model.quadCount; q++) {
			if (model.quadBone[q] != bone) {
				continue;
			}
			for (int k = 0; k < 4; k++) {
				int p = q * 12 + k * 3;
				for (int a = 0; a < 3; a++) {
					box[a] = Math.min(box[a], model.pos[p + a]);
					box[a + 3] = Math.max(box[a + 3], model.pos[p + a]);
				}
			}
		}
		return box;
	}

	private static DinoChunk cut(DinoModels.Entry entry, int bone) {
		KModel model = entry.model;
		float[] box = bounds(model, bone);
		float cx = (box[0] + box[3]) / 2.0F, cy = (box[1] + box[4]) / 2.0F, cz = (box[2] + box[5]) / 2.0F;
		float longest = Math.max(box[3] - box[0], Math.max(box[4] - box[1], box[5] - box[2]));
		float fit = longest > 1.0E-4F ? LONGEST / longest : 1.0F;
		int quads = 0;
		for (int q = 0; q < model.quadCount; q++) {
			if (model.quadBone[q] == bone) {
				quads++;
			}
		}
		float[] pos = new float[quads * 12], uv = new float[quads * 8], normal = new float[quads * 3];
		int at = 0;
		for (int q = 0; q < model.quadCount; q++) {
			if (model.quadBone[q] != bone) {
				continue;
			}
			for (int k = 0; k < 4; k++) {
				int from = q * 12 + k * 3, to = at * 12 + k * 3;
				pos[to] = (model.pos[from] - cx) * fit;
				pos[to + 1] = (model.pos[from + 1] - cy) * fit;
				pos[to + 2] = (model.pos[from + 2] - cz) * fit;
			}
			System.arraycopy(model.uv, q * 8, uv, at * 8, 8);
			System.arraycopy(model.normal, q * 3, normal, at * 3, 3);
			at++;
		}
		return new DinoChunk(entry.skin, pos, uv, normal, (box[4] - box[1]) / 2.0F * fit);
	}

	@Override
	public float halfHeight() {
		return halfHeight;
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, int tint) {
		float[] pos = this.pos, uv = this.uv, normal = this.normal;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(skin), (pose, buffer) -> {
			Matrix4f m = pose.pose();
			Matrix3f nm = pose.normal();
			org.joml.Vector3f p = new org.joml.Vector3f(), n = new org.joml.Vector3f();
			for (int q = 0; q < normal.length / 3; q++) {
				nm.transform(normal[q * 3], normal[q * 3 + 1], normal[q * 3 + 2], n);
				n.normalize();
				for (int k = 0; k < 4; k++) {
					int i = q * 12 + k * 3;
					m.transformPosition(pos[i], pos[i + 1], pos[i + 2], p);
					buffer.addVertex(p.x, p.y, p.z, tint, uv[q * 8 + k * 2], uv[q * 8 + k * 2 + 1], OverlayTexture.NO_OVERLAY, light, n.x, n.y,
						n.z);
				}
			}
		});
	}
}
