package com.jaymoskitchen.client.corpse;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.client.bb.BbModel;
import com.jaymoskitchen.corpse.Gib;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.21) A chunk of a body blown apart ({@link Gib}): one box of the creature's own model (a head, a leg, a slab of
 * torso), cut loose and drawn alone in the skin its renderer gives it, so a zombie's chunks are a zombie's and a
 * Kingdoms kind's are its own. Each chunk picks its box by its id. A body the client can't rebuild (a player's) throws
 * plain lumps of meat ({@link #MEAT}). It tumbles as it flies, lies at rest, and sinks into the ground at the end.
 * <p>
 * A piece of the body's insides ({@link Gib#piece}) is one of our own Blockbench models instead
 * ({@code tools/bbmodels/gore-pieces.bbmodel}, baked to {@code bbmodels/gore.json}): an organ and a rope of gut in the
 * body's blood colour, ribs, spine, a bone shard, a scrap of cloth. Andy: "the tatters should use the colors on the
 * corpse' model that it came from": a scrap is cut from the body's own clothes (an MCA villager's or player's
 * clothing texture), a player's skin, or a patch off the creature's own model ({@link #tatters}); only a body the
 * client can't rebuild leaves plain cloth. None of it is drawn for a player who has blood turned off (Jaymo's Powers'
 * Video Settings button).
 */
public class GibRenderer extends EntityRenderer<Gib, GibRenderer.State> {
	static final Identifier MEAT = JaymosKitchen.id("textures/entity/gib.png");
	/**
	 * Andy (2026-12-03, a zombie burst): "the zombie gibs dont look right ... also looks like a small default skinned
	 * peice fell as well". A chunk was a whole box of the model (an arm, a head) shrunk to a toy of itself, in the skin
	 * its renderer's {@code getTextureLocation} named, which isn't always the skin on the body (an old dead zombie's
	 * came out in the game's own zombie skin). Now a chunk is torn out of one box at its true size ({@link #slab}): a
	 * thin side stays whole, a long one is cut to {@link #CHUNK_SHARE_MIN}-{@link #CHUNK_SHARE_MAX} of its length (at
	 * least {@link #CHUNK_MIN}, at most {@link #CHUNK_MAX} pixels), showing the body's skin where the box's own sides
	 * were and raw meat in its blood's colour where it was torn ({@link #MEAT_FACE}). Its skin is whatever the body's
	 * own renderer really draws it with ({@link DrawnAs}), asked once, the first time the chunk is drawn.
	 */
	static final float CHUNK_WHOLE = 4.0F, CHUNK_SHARE_MIN = 0.35F, CHUNK_SHARE_MAX = 0.65F, CHUNK_MIN = 3.0F, CHUNK_MAX = 8.0F;
	/** The patch of the meat sheet a torn side shows (u0, v0, u1, v1 of 16): the top of the lump of meat. */
	static final float[] MEAT_FACE = {4.0F / 16.0F, 0.0F, 8.0F / 16.0F, 4.0F / 16.0F};
	/** A torn side's meat is its body's blood this much of the way to white (the sheet is already red meat). */
	static final float MEAT_PALE = 0.55F;
	/** Tries for a box that is solid (no side under a pixel: not a flat hair or whisker plane) before taking any. */
	static final int TRIES = 6;
	/** A flattened piece is drawn this much wider and thinner. */
	static final float FLAT_WIDE = 1.5F, FLAT_THIN = 0.3F;
	/** How deep it has sunk at the end (blocks, for a man's size). */
	static final float SINK_DEPTH = 0.25F;

	/**
	 * The insides' bones in the Blockbench model, by {@link Gib#piece} (none for a chunk): each piece's looks, one picked by
	 * the gib's id. Andy (2026-11-19): "there should be more entrail variations": a heart, a liver, a lung and kidneys among
	 * the organs, and a long trailing rope, a loop and a heap of gut beside the coil. Brain matter and pieces of skull are a
	 * crushed head's ({@code Gibs#skullCrushed}).
	 */
	static final String[][] GORE_BONES = {{}, {"organ", "heart", "liver", "lung", "kidney"}, {"guts", "guts_rope", "guts_loop", "guts_skein"},
		{"ribs"}, {"spine"}, {"bone"}, {"tatters"}, {"brain"}, {"skull", "jaw"},
		// ice shards are the bone shard in pale blue; a sweet is a bone, spine, rib, jaw or skull in a candy colour
		{"bone"}, {"bone", "spine", "ribs", "jaw", "skull"}};
	/**
	 * Where clothes lie on a skin laid out as a player's (64x64; x, y, width, height): the front and back of the trunk,
	 * an arm and a leg of each side. A scrap is a {@link #PATCH}-pixel square of one of them (smaller on a limb).
	 */
	static final int[][] CLOTHED = {{20, 20, 8, 12}, {32, 20, 8, 12}, {44, 20, 4, 12}, {4, 20, 4, 12}, {20, 52, 4, 12}, {36, 52, 4, 12}};
	static final int PATCH = 6;
	/** A soft piece is its body's blood this much brighter, and a rope of gut this far toward {@link #GUT_PINK}. */
	static final float SOFT_BRIGHT = 1.6F, GUT_PALE = 0.3F;
	static final int GUT_PINK = 0xFFC8C8;

	private static @Nullable ModelPart meat;
	/** The insides by {@link Gib#piece} (none for a chunk), and their sheet. */
	private static Inside @Nullable [][] gore;
	private static @Nullable Identifier goreTexture;

	/** One of the insides: its bone, its middle and half its size (pixels, as it stands in the bone); the rectangle of the sheet its faces use. */
	record Inside(ModelPart part, Vector3f middle, Vector3f half, float u0, float v0, float u1, float v1) {
	}

	/**
	 * A chunk torn from one box of a body's model: its sides (four corners each, in the model's pixels), each with its
	 * place on the body's skin, or on {@link #MEAT_FACE} for a torn side; its middle and half its size (pixels).
	 */
	record Slab(List<Face> faces, Vector3f middle, Vector3f half) {
	}

	/** One side of a {@link Slab}: corners (x, y, z four times), their places on the sheet (u, v four times), its normal, and whether it's torn. */
	record Face(float[] corners, float[] uvs, Vector3fc normal, boolean torn) {
	}

	/** Lays a scrap's faces, drawn over {@code from} on the insides' sheet, over {@code to} on another texture (a skin). */
	record Cut(float fromU0, float fromV0, float fromU1, float fromV1, float u0, float v0, float u1, float v1) implements UvMapping {
		@Override
		public float getU(float u) {
			return Mth.lerp(KMth.clamp((u - fromU0) / (fromU1 - fromU0), 0.0F, 1.0F), u0, u1);
		}

		@Override
		public float getV(float v) {
			return Mth.lerp(KMth.clamp((v - fromV0) / (fromV1 - fromV0), 0.0F, 1.0F), v0, v1);
		}
	}
	/** Each chunk's box and skin, worked out once. */
	private final Map<Gib, Piece> pieces = new java.util.WeakHashMap<>();

	/**
	 * Andy (2026-12-01), dinosaurs: "do they decompose and gib?" A chunk of a body whose renderer doesn't draw the game's
	 * model parts, so there's no box to cut (Jaymo's Powers' dinosaurs, drawn from their own skeleton): drawn by whoever
	 * knows that model. It's drawn about its own middle in blocks, y up, as if the body were man-sized ({@link Gib#size}
	 * scales it after).
	 */
	public interface Chunk {
		/** Half its height lying at rest (blocks). */
		float halfHeight();

		void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, int tint);
	}

	/** Gives a chunk of {@code body} (a body only it can draw; null for any other), picked by {@code random}. */
	public interface ChunkSource {
		@Nullable Chunk chunk(Entity body, RandomSource random);
	}

	/** Who can cut chunks from bodies the game's model parts don't draw (see {@link Chunk}). */
	public static final List<ChunkSource> CHUNK_SOURCES = new java.util.concurrent.CopyOnWriteArrayList<>();

	/**
	 * What a gib is drawn as, worked out once: a part drawn alone (an inside, a scrap, a lump of meat) about its middle, a
	 * chunk torn from the body's model ({@link Slab}), or a chunk drawn by whoever knows the body ({@link Chunk}); half its
	 * size (pixels); and its skin: the texture named for it, until the body it came off has been asked what it's really
	 * drawn with ({@link #drawn}).
	 */
	static final class Piece {
		final @Nullable ModelPart part;
		final @Nullable Slab slab;
		final @Nullable Chunk chunk;
		final Identifier texture;
		final Vector3f middle;
		final Vector3f half;
		final @Nullable UvMapping uv;
		/** The body it came off, its look and model, to ask once what it's drawn with; null once asked (or for no body). */
		@Nullable EntityRenderer<?, ?> bodyRenderer;
		@Nullable EntityRenderState bodyState;
		@Nullable Model<?> bodyModel;
		/** What the body is really drawn with, once asked. */
		@Nullable RenderType drawn;

		Piece(@Nullable ModelPart part, @Nullable Slab slab, @Nullable Chunk chunk, Identifier texture, Vector3f middle, Vector3f half,
			@Nullable UvMapping uv) {
			this.part = part;
			this.slab = slab;
			this.chunk = chunk;
			this.texture = texture;
			this.middle = middle;
			this.half = half;
			this.uv = uv;
		}

		static Piece of(Chunk chunk) {
			float half = chunk.halfHeight() * 16.0F;
			return new Piece(null, null, chunk, MEAT, new Vector3f(), new Vector3f(half, half, half), null);
		}

		static Piece of(Inside inside, Identifier texture, @Nullable UvMapping uv) {
			return new Piece(inside.part(), null, null, texture, inside.middle(), inside.half(), uv);
		}

		static Piece of(Slab slab, Identifier texture) {
			return new Piece(null, slab, null, texture, slab.middle(), slab.half(), null);
		}

		/** Asks the body, the first time, what it's drawn with ({@link DrawnAs}). */
		void asks(EntityRenderer<?, ?> renderer, EntityRenderState state, @Nullable Model<?> model) {
			this.bodyRenderer = renderer;
			this.bodyState = state;
			this.bodyModel = model;
		}
	}

	public static class State extends EntityRenderState {
		@Nullable Piece piece;
		float size;
		/** How it's turned, and how squashed by a landing (0 = not). */
		final Quaternionf turn = new Quaternionf();
		float squash;
		float sunk;
		/** A torn side's meat (ARGB). */
		int meat = -1;
		/** Its tint (ARGB; -1 for none). */
		int tint = -1;
		/** The viewer has blood turned off: not drawn. */
		boolean hidden;
		/** Squashed flat by a falling block: drawn wide and thin. */
		boolean flat;
	}

	public GibRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.12F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Gib gib, State state, float partialTicks) {
		super.extractRenderState(gib, state, partialTicks);
		state.size = gib.size();
		gib.turn(partialTicks, state.turn);
		state.squash = gib.squash(partialTicks);
		state.sunk = gib.sunk(partialTicks);
		Piece piece = this.pieces.computeIfAbsent(gib, g -> piece(g, partialTicks));
		state.piece = piece;
		state.tint = tint(gib);
		state.meat = meat(gib);
		// the piece's own size, for the side it comes to rest on
		float blocks = gib.size() / 16.0F;
		float wide = gib.flat() ? FLAT_WIDE : 1.0F, thin = gib.flat() ? FLAT_THIN : 1.0F;
		gib.extents(piece.half.x * blocks * wide, piece.half.y * blocks * thin, piece.half.z * blocks * wide);
		// ice and sweets aren't gore: they're drawn whatever the blood setting says
		state.hidden = (bloodOff() || StreamerSafe.on()) && !gib.clean() || gib.brutal() && !brutal();
		state.flat = gib.flat();
		this.shadowRadius = state.hidden ? 0.0F : 0.12F * state.size * (1.0F - state.sunk);
	}

	/**
	 * A chunk torn from one box of the body's model, in its skin, picked by the chunk's id; one of the insides; a lump of
	 * meat if there's no body to ask.
	 */
	@SuppressWarnings("unchecked")
	private Piece piece(Gib gib, float partialTicks) {
		int inside = gib.piece();
		if (inside != Gib.CHUNK) {
			build();
			Inside[] looks = gore[KMth.clamp(inside, 1, gore.length - 1)];
			Inside which = looks[Math.floorMod(gib.getId() * 31 + 7, looks.length)];
			if (inside == Gib.TATTERS) {
				Tatters cloth = tatters(gib, partialTicks);
				if (cloth != null) {
					float[] to = cloth.rect();
					Piece piece = Piece.of(which, cloth.texture(),
						new Cut(which.u0(), which.v0(), which.u1(), which.v1(), to[0], to[1], to[2], to[3]));
					if (cloth.renderer() != null && cloth.state() != null) {
						piece.asks(cloth.renderer(), cloth.state(), cloth.model());
					}
					return piece;
				}
			}
			return Piece.of(which, goreTexture, null);
		}
		Entity body = gib.clientBody();
		if (body != null) {
			for (ChunkSource source : CHUNK_SOURCES) {
				Chunk chunk = source.chunk(body, RandomSource.create(gib.getId() * 7919L));
				if (chunk != null) {
					return Piece.of(chunk);
				}
			}
			EntityRenderer<? super Entity, ?> renderer = this.entityRenderDispatcher.getRenderer(body);
			if (renderer instanceof LivingEntityRenderer<?, ?, ?> living
				&& renderer.createRenderState(body, partialTicks) instanceof LivingEntityRenderState bodyState) {
				Identifier texture = ((LivingEntityRenderer<?, LivingEntityRenderState, ?>) living).getTextureLocation(bodyState);
				Model<?> model = living.getModel();
				List<ModelPart> parts = body(model);
				if (!parts.isEmpty()) {
					RandomSource random = RandomSource.create(gib.getId() * 7919L);
					ModelPart.Cube cube = null;
					for (int i = 0; i < TRIES; i++) {
						cube = parts.get(random.nextInt(parts.size())).getRandomCube(random);
						if (cube.maxX - cube.minX >= 1.0F && cube.maxY - cube.minY >= 1.0F && cube.maxZ - cube.minZ >= 1.0F) {
							break;
						}
					}
					Slab slab = slab(cube, random, gib.tint() != com.jaymoskitchen.KitchenBlood.NONE);
					if (slab != null) {
						Piece piece = Piece.of(slab, texture);
						piece.asks(renderer, bodyState, model);
						return piece;
					}
				}
			}
		}
		build();
		return new Piece(meat, null, null, MEAT, new Vector3f(), new Vector3f(2.0F, 1.5F, 2.0F), null);
	}

	/** The boxes a chunk can be torn from: a humanoid's head, trunk and limbs (not its hat or sleeves); any other body's every part. */
	private static List<ModelPart> body(Model<?> model) {
		List<ModelPart> parts = model instanceof HumanoidModel<?> humanoid
			? List.of(humanoid.head, humanoid.body, humanoid.rightArm, humanoid.leftArm, humanoid.rightLeg, humanoid.leftLeg)
			: model.allParts();
		return parts.stream().filter(part -> !part.isEmpty()).toList();
	}

	/**
	 * A chunk torn from {@code cube} at its true size (see {@link #CHUNK_WHOLE}): where the chunk's sides lie on the box's
	 * own they keep the box's skin, and where it was torn they're meat ({@code bleeds}), or the skin stretched over for a
	 * body with no blood in it (a golem's, a skeleton's). Null for a box with no sides.
	 */
	static @Nullable Slab slab(ModelPart.Cube cube, RandomSource random, boolean bleeds) {
		// the box as drawn: its sides' corners (an inflated box is drawn bigger than its min and max)
		float[] lo = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, hi = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		for (ModelPart.Polygon polygon : cube.polygons) {
			for (ModelPart.Vertex vertex : polygon.vertices()) {
				float[] at = {vertex.x(), vertex.y(), vertex.z()};
				for (int axis = 0; axis < 3; axis++) {
					lo[axis] = Math.min(lo[axis], at[axis]);
					hi[axis] = Math.max(hi[axis], at[axis]);
				}
			}
		}
		if (lo[0] > hi[0]) {
			return null;
		}
		float[] from = new float[3], to = new float[3];
		for (int axis = 0; axis < 3; axis++) {
			float size = hi[axis] - lo[axis];
			float length = size <= CHUNK_WHOLE ? size
				: KMth.clamp(size * (CHUNK_SHARE_MIN + random.nextFloat() * (CHUNK_SHARE_MAX - CHUNK_SHARE_MIN)), CHUNK_MIN, Math.min(CHUNK_MAX, size));
			// torn along whole pixels of the skin
			if (length < size) {
				length = Math.max(1.0F, Math.round(length));
			}
			float start = lo[axis] + (length < size ? Math.round(random.nextFloat() * (size - length)) : 0.0F);
			from[axis] = start;
			to[axis] = Math.min(hi[axis], start + length);
		}
		List<Face> faces = new ArrayList<>();
		for (ModelPart.Polygon polygon : cube.polygons) {
			ModelPart.Vertex[] vertices = polygon.vertices();
			if (vertices.length != 4) {
				continue;
			}
			int flat = flatAxis(vertices);
			if (flat < 0) {
				continue;
			}
			float on = coord(vertices[0], flat);
			boolean low = Math.abs(on - lo[flat]) <= Math.abs(on - hi[flat]);
			float side = low ? from[flat] : to[flat];
			boolean torn = low ? side > lo[flat] + 1.0E-3F : side < hi[flat] - 1.0E-3F;
			int a = (flat + 1) % 3, b = (flat + 2) % 3;
			// the box side's corners on the skin, by which end of each of its two edges they're at
			float[][] skin = new float[4][];
			for (ModelPart.Vertex vertex : vertices) {
				int corner = (coord(vertex, a) > (lo[a] + hi[a]) / 2.0F ? 1 : 0) + (coord(vertex, b) > (lo[b] + hi[b]) / 2.0F ? 2 : 0);
				skin[corner] = new float[] {vertex.u(), vertex.v()};
			}
			if (skin[0] == null || skin[1] == null || skin[2] == null || skin[3] == null) {
				continue;
			}
			float[] corners = new float[12], uvs = new float[8];
			for (int i = 0; i < 4; i++) {
				float[] at = {vertices[i].x(), vertices[i].y(), vertices[i].z()};
				for (int axis = 0; axis < 3; axis++) {
					at[axis] = axis == flat ? side : KMth.clamp(at[axis], from[axis], to[axis]);
				}
				System.arraycopy(at, 0, corners, i * 3, 3);
				if (torn && bleeds) {
					// raw meat, laid over the torn side
					float ta = (at[a] - from[a]) / Math.max(to[a] - from[a], 1.0E-3F), tb = (at[b] - from[b]) / Math.max(to[b] - from[b], 1.0E-3F);
					uvs[i * 2] = Mth.lerp(ta, MEAT_FACE[0], MEAT_FACE[2]);
					uvs[i * 2 + 1] = Mth.lerp(tb, MEAT_FACE[1], MEAT_FACE[3]);
				} else {
					// the skin under that spot of the box's side
					float ta = (at[a] - lo[a]) / Math.max(hi[a] - lo[a], 1.0E-3F), tb = (at[b] - lo[b]) / Math.max(hi[b] - lo[b], 1.0E-3F);
					uvs[i * 2] = Mth.lerp(tb, Mth.lerp(ta, skin[0][0], skin[1][0]), Mth.lerp(ta, skin[2][0], skin[3][0]));
					uvs[i * 2 + 1] = Mth.lerp(tb, Mth.lerp(ta, skin[0][1], skin[1][1]), Mth.lerp(ta, skin[2][1], skin[3][1]));
				}
			}
			faces.add(new Face(corners, uvs, polygon.normal(), torn && bleeds));
		}
		if (faces.isEmpty()) {
			return null;
		}
		Vector3f middle = new Vector3f((from[0] + to[0]) / 2.0F, (from[1] + to[1]) / 2.0F, (from[2] + to[2]) / 2.0F);
		Vector3f half = new Vector3f((to[0] - from[0]) / 2.0F, (to[1] - from[1]) / 2.0F, (to[2] - from[2]) / 2.0F);
		return new Slab(faces, middle, half);
	}

	/** The axis all four corners of a box's side share (0 x, 1 y, 2 z), or -1. */
	private static int flatAxis(ModelPart.Vertex[] vertices) {
		for (int axis = 0; axis < 3; axis++) {
			float first = coord(vertices[0], axis);
			boolean same = true;
			for (ModelPart.Vertex vertex : vertices) {
				same &= Math.abs(coord(vertex, axis) - first) < 1.0E-4F;
			}
			if (same) {
				return axis;
			}
		}
		return -1;
	}

	private static float coord(ModelPart.Vertex vertex, int axis) {
		return axis == 0 ? vertex.x() : axis == 1 ? vertex.y() : vertex.z();
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		Piece piece = state.piece;
		if (piece == null || state.hidden) {
			return;
		}
		float size = state.size;
		float wide = state.flat ? FLAT_WIDE : 1.0F, thin = state.flat ? FLAT_THIN : 1.0F;
		// its lowest corner on the ground as it turns, so it never sinks into it mid-tumble
		Matrix3f turned = new Matrix3f().rotation(state.turn);
		float hx = piece.half.x * size / 16.0F * wide, hy = piece.half.y * size / 16.0F * thin, hz = piece.half.z * size / 16.0F * wide;
		float low = Math.abs(turned.m01) * hx + Math.abs(turned.m11) * hy + Math.abs(turned.m21) * hz;
		float squash = state.squash;
		poseStack.pushPose();
		poseStack.translate(0.0F, low * (1.0F - squash) - SINK_DEPTH * size * state.sunk, 0.0F);
		// slapped down: squashed flat and spread, springing back
		poseStack.scale(1.0F + squash * 0.5F, 1.0F - squash, 1.0F + squash * 0.5F);
		poseStack.rotate(state.turn);
		if (piece.chunk != null) {
			// its own geometry, in blocks and the right way up, about its middle
			poseStack.scale(size * wide, size * thin, size * wide);
			piece.chunk.submit(poseStack, collector, state.lightCoords, state.tint);
			poseStack.popPose();
			super.submit(state, poseStack, collector, camera);
			return;
		}
		float scale = size / 16.0F;
		poseStack.scale(-scale * wide, -scale * thin, scale * wide);
		poseStack.translate(-piece.middle.x, -piece.middle.y, -piece.middle.z);
		RenderType skin = drawn(piece, camera);
		if (piece.slab != null) {
			submitSlab(piece.slab, skin, poseStack, collector, state.lightCoords, state.tint, false);
			submitSlab(piece.slab, RenderTypes.entityCutout(MEAT), poseStack, collector, state.lightCoords, state.meat, true);
		} else if (piece.part != null) {
			collector.submitModelPart(piece.part, poseStack, skin, state.lightCoords, OverlayTexture.NO_OVERLAY, piece.uv, state.tint);
		}
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}

	/** What {@code piece} is drawn with: what its body is really drawn with (asked the first time), else its texture. */
	private static RenderType drawn(Piece piece, CameraRenderState camera) {
		if (piece.drawn == null && piece.bodyRenderer != null && piece.bodyState != null) {
			DrawnAs drawnAs = new DrawnAs(piece.bodyModel);
			try {
				submitBody(piece.bodyRenderer, piece.bodyState, new PoseStack(), drawnAs, camera);
			} catch (RuntimeException e) {
				// a body that won't draw out of the world: its texture it is
			}
			piece.drawn = drawnAs.type();
			piece.bodyRenderer = null;
			piece.bodyState = null;
			piece.bodyModel = null;
		}
		return piece.drawn != null ? piece.drawn : RenderTypes.entityCutout(piece.texture);
	}

	@SuppressWarnings("unchecked")
	private static <S extends EntityRenderState> void submitBody(EntityRenderer<?, S> renderer, EntityRenderState state, PoseStack poseStack,
		SubmitNodeCollector collector, CameraRenderState camera) {
		renderer.submit((S) state, poseStack, collector, camera);
	}

	/** A torn chunk's sides: its skin ({@code torn} false) or its torn, meaty sides ({@code torn} true), in {@code type}. */
	private static void submitSlab(Slab slab, RenderType type, PoseStack poseStack, SubmitNodeCollector collector, int light, int tint,
		boolean torn) {
		boolean any = false;
		for (Face face : slab.faces()) {
			any |= face.torn() == torn;
		}
		if (!any) {
			return;
		}
		collector.submitCustomGeometry(poseStack, type, (pose, buffer) -> {
			for (Face face : slab.faces()) {
				if (face.torn() != torn) {
					continue;
				}
				float[] corners = face.corners(), uvs = face.uvs();
				Vector3fc normal = face.normal();
				for (int i = 0; i < 4; i++) {
					buffer.addVertex(pose, corners[i * 3], corners[i * 3 + 1], corners[i * 3 + 2]).setColor(tint).setUv(uvs[i * 2], uvs[i * 2 + 1])
						.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, normal.x(), normal.y(), normal.z());
				}
			}
		});
	}

	/**
	 * What a scrap of cloth off {@code gib}'s body is cut from: a texture and the rectangle of it (u0, v0, u1, v1) the scrap
	 * shows. The body's MCA clothes first (a villager's, or the villager MCA draws that player as), then a player's own
	 * skin, both where clothes lie on a player's skin ({@link #CLOTHED}); for any other creature a face of one box of its
	 * model (a humanoid's trunk, arms or legs, never its head). Null for a body the client can't rebuild.
	 */
	/** A scrap's cloth: the texture and rectangle of it (u0, v0, u1, v1); and the body, look and model it's off, when it's a creature's own skin. */
	record Tatters(Identifier texture, float[] rect, @Nullable EntityRenderer<?, ?> renderer, @Nullable EntityRenderState state,
		@Nullable Model<?> model) {
	}

	@SuppressWarnings("unchecked")
	private @Nullable Tatters tatters(Gib gib, float partialTicks) {
		RandomSource random = RandomSource.create(gib.getId() * 7919L);
		java.util.Optional<java.util.UUID> owner = gib.owner();
		Entity body = owner.isPresent() ? McaLooks.of(owner) : gib.clientBody();
		Identifier clothes = McaLooks.clothes(body);
		if (clothes == null && owner.isPresent()) {
			clothes = Skins.of(owner).body().texturePath();
		}
		if (clothes != null) {
			int[] where = CLOTHED[random.nextInt(CLOTHED.length)];
			int w = Math.min(PATCH, where[2]), h = Math.min(PATCH, where[3]);
			int x = where[0] + random.nextInt(where[2] - w + 1), y = where[1] + random.nextInt(where[3] - h + 1);
			return new Tatters(clothes, new float[] {x / 64.0F, y / 64.0F, (x + w) / 64.0F, (y + h) / 64.0F}, null, null, null);
		}
		if (body == null) {
			return null;
		}
		EntityRenderer<? super Entity, ?> renderer = this.entityRenderDispatcher.getRenderer(body);
		if (!(renderer instanceof LivingEntityRenderer<?, ?, ?> living)
			|| !(renderer.createRenderState(body, partialTicks) instanceof LivingEntityRenderState bodyState)) {
			return null;
		}
		Identifier texture = ((LivingEntityRenderer<?, LivingEntityRenderState, ?>) living).getTextureLocation(bodyState);
		List<ModelPart> parts = living.getModel() instanceof HumanoidModel<?> humanoid
			? List.of(humanoid.body, humanoid.rightArm, humanoid.leftArm, humanoid.rightLeg, humanoid.leftLeg)
			: living.getModel().allParts();
		parts = parts.stream().filter(part -> !part.isEmpty()).toList();
		if (parts.isEmpty()) {
			return null;
		}
		// the widest face of one of its boxes
		ModelPart.Cube cube = parts.get(random.nextInt(parts.size())).getRandomCube(random);
		float[] best = null;
		float bestArea = 0.0F;
		for (ModelPart.Polygon polygon : cube.polygons) {
			float u0 = 1.0F, v0 = 1.0F, u1 = 0.0F, v1 = 0.0F;
			for (ModelPart.Vertex vertex : polygon.vertices()) {
				u0 = Math.min(u0, vertex.u());
				v0 = Math.min(v0, vertex.v());
				u1 = Math.max(u1, vertex.u());
				v1 = Math.max(v1, vertex.v());
			}
			float area = (u1 - u0) * (v1 - v0);
			if (area > bestArea) {
				bestArea = area;
				best = new float[] {u0, v0, u1, v1};
			}
		}
		return best == null ? null : new Tatters(texture, best, renderer, bodyState, living.getModel());
	}

	/** A soft piece's tint: its body's blood, brightened (gut paler and pinker); none for bone, cloth and chunks. */
	private static int tint(Gib gib) {
		int piece = gib.piece();
		if (gib.clean()) {
			return 0xFF000000 | gib.tint();
		}
		if (piece != Gib.ORGAN && piece != Gib.GUTS) {
			return -1;
		}
		int blood = gib.tint();
		float r = Math.min(255.0F, (blood >> 16 & 255) * SOFT_BRIGHT), g = Math.min(255.0F, (blood >> 8 & 255) * SOFT_BRIGHT),
			b = Math.min(255.0F, (blood & 255) * SOFT_BRIGHT);
		if (piece == Gib.GUTS) {
			r = Mth.lerp(GUT_PALE, r, GUT_PINK >> 16 & 255);
			g = Mth.lerp(GUT_PALE, g, GUT_PINK >> 8 & 255);
			b = Mth.lerp(GUT_PALE, b, GUT_PINK & 255);
		}
		return 0xFF000000 | (int) r << 16 | (int) g << 8 | (int) b;
	}

	/** A torn chunk's meat (ARGB): its body's blood, brightened and paled (see {@link #MEAT_PALE}); plain for no blood said. */
	private static int meat(Gib gib) {
		int blood = gib.tint();
		if (gib.piece() != Gib.CHUNK || blood == com.jaymoskitchen.KitchenBlood.NONE) {
			return -1;
		}
		float r = Math.min(255.0F, (blood >> 16 & 255) * SOFT_BRIGHT), g = Math.min(255.0F, (blood >> 8 & 255) * SOFT_BRIGHT),
			b = Math.min(255.0F, (blood & 255) * SOFT_BRIGHT);
		return 0xFF000000 | (int) Mth.lerp(MEAT_PALE, r, 255.0F) << 16 | (int) Mth.lerp(MEAT_PALE, g, 255.0F) << 8 | (int) Mth.lerp(MEAT_PALE, b, 255.0F);
	}

	private static java.lang.invoke.@Nullable MethodHandle bloodOff;
	private static boolean lookedForBloodOff;

	/** Whether this player has blood turned off (Jaymo's Powers' {@code BloodSettings.off()}, by name; never without Powers). */
	private static boolean lookedForGore;
	private static java.lang.invoke.@org.jspecify.annotations.Nullable MethodHandle goreLevel;

	/**
	 * Whether this player is on Jaymo's Powers' Brutal gore preset (its gore level is HIGH): the only players who see guts
	 * spilled from a living body ({@link Gib#brutal}). False without Powers (which is the only one to spill them).
	 */
	public static boolean brutal() {
		if (!lookedForGore) {
			lookedForGore = true;
			try {
				Class<?> settings = Class.forName("com.jaymospowers.client.blood.BloodSettings");
				goreLevel = java.lang.invoke.MethodHandles.publicLookup().findStatic(settings, "gore",
					java.lang.invoke.MethodType.methodType(Class.forName("com.jaymospowers.client.blood.BloodSettings$Gore")));
			} catch (ReflectiveOperationException | LinkageError e) {
				goreLevel = null;
			}
		}
		if (goreLevel == null) {
			return false;
		}
		try {
			return goreLevel.invoke() instanceof Enum<?> level && "HIGH".equals(level.name());
		} catch (Throwable e) {
			goreLevel = null;
			return false;
		}
	}

	public static boolean bloodOff() {
		if (!lookedForBloodOff) {
			lookedForBloodOff = true;
			try {
				bloodOff = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.blood.BloodSettings"),
					"off", java.lang.invoke.MethodType.methodType(boolean.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				bloodOff = null;
			}
		}
		if (bloodOff != null) {
			try {
				return (boolean) bloodOff.invokeExact();
			} catch (Throwable e) {
				bloodOff = null;
			}
		}
		return false;
	}

	/** A lump of meat, 4x3x4 about its middle (texture 16x16, the box's strip at 0,0); and the insides, off their Blockbench model. */
	private static void build() {
		if (meat != null) {
			return;
		}
		BbModel model = BbModel.load(JaymosKitchen.MOD_ID, "gore");
		goreTexture = model.texture;
		gore = new Inside[GORE_BONES.length][];
		for (int i = 1; i < GORE_BONES.length; i++) {
			gore[i] = new Inside[GORE_BONES[i].length];
			for (int look = 0; look < GORE_BONES[i].length; look++) {
				gore[i][look] = inside(model.part(GORE_BONES[i][look]));
			}
		}
		MeshDefinition mesh = new MeshDefinition();
		mesh.getRoot().addOrReplaceChild("meat", CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, -1.5F, -2.0F, 4.0F, 3.0F, 4.0F),
			PartPose.ZERO);
		meat = LayerDefinition.create(mesh, 16, 16).bakeRoot().getChild("meat");
	}

	/** One of the insides' looks, off its bone: drawn alone, about its own middle (not where it stands in the Blockbench file). */
	private static Inside inside(ModelPart part) {
		part.setPos(0.0F, 0.0F, 0.0F);
		// its boxes' corners as they stand in the bone (blocks, its child bones turned and moved as drawn), and its sheet
		float[] bounds = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		float[] sheet = {1.0F, 1.0F, 0.0F, 0.0F};
		part.visit(new PoseStack(), (pose, path, index, cube) -> {
			for (ModelPart.Polygon polygon : cube.polygons) {
				for (ModelPart.Vertex vertex : polygon.vertices()) {
					Vector3f at = pose.pose().transformPosition(vertex.worldX(), vertex.worldY(), vertex.worldZ(), new Vector3f());
					bounds[0] = Math.min(bounds[0], at.x);
					bounds[1] = Math.min(bounds[1], at.y);
					bounds[2] = Math.min(bounds[2], at.z);
					bounds[3] = Math.max(bounds[3], at.x);
					bounds[4] = Math.max(bounds[4], at.y);
					bounds[5] = Math.max(bounds[5], at.z);
					sheet[0] = Math.min(sheet[0], vertex.u());
					sheet[1] = Math.min(sheet[1], vertex.v());
					sheet[2] = Math.max(sheet[2], vertex.u());
					sheet[3] = Math.max(sheet[3], vertex.v());
				}
			}
		});
		if (bounds[0] > bounds[3]) {
			return new Inside(part, new Vector3f(), new Vector3f(1.0F, 1.0F, 1.0F), sheet[0], sheet[1], sheet[2], sheet[3]);
		}
		Vector3f middle = new Vector3f(bounds[0] + bounds[3], bounds[1] + bounds[4], bounds[2] + bounds[5]).mul(8.0F);
		Vector3f half = new Vector3f(bounds[3] - bounds[0], bounds[4] - bounds[1], bounds[5] - bounds[2]).mul(8.0F);
		return new Inside(part, middle, half, sheet[0], sheet[1], sheet[2], sheet[3]);
	}
}
