package com.jaymoskitchen.client.corpse;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.client.bb.BbModel;
import com.jaymoskitchen.corpse.Gib;
import com.mojang.blaze3d.vertex.PoseStack;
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
	 * A box bigger than this (pixels, its longest side) is drawn shrunk to it: a chunk, not a whole torso. Andy
	 * (2026-12-11, two clips of bodies blown apart): "we need to go back to our old gibs, these chunks are too uniform and
	 * cartoony". The chunks torn to 3-8 pixel slabs with pale meat sides (2026-12-03) came out all alike, so a chunk is a
	 * whole box of the body again (a head, an arm, a leg, a piece of trunk), each its own shape, as before. It keeps the
	 * skin the body is really drawn with ({@link DrawnAs}), so an old dead zombie's chunks still wear its own skin.
	 */
	static final float MAX_PIXELS = 9.0F;
	/** Tries for a box that is solid (no side under a pixel: not a flat hair or whisker plane) before taking any. */
	static final int TRIES = 6;
	/** A flattened piece is drawn this much wider and thinner. */
	static final float FLAT_WIDE = 1.5F, FLAT_THIN = 0.3F;
	/** How deep it has sunk at the end (blocks, for a man's size). */
	static final float SINK_DEPTH = 0.25F;
	/**
	 * Dege (2026-12-13): the skeleton inside a body shows "through the new chunks and gibs". A chunk that's an arm, a leg
	 * or a slab of trunk off a body of flesh has its bone through it, in the skeleton mob's own skin ({@link #BONE_SKIN}):
	 * this share of the box's thickness (at most {@link #BONE_THICK} pixels), sticking {@link #BONE_POKE} pixels out of both
	 * torn ends. A head stays shut.
	 */
	static final Identifier BONE_SKIN = Identifier.withDefaultNamespace("textures/entity/skeleton/skeleton.png");
	static final float BONE_SHARE = 0.5F, BONE_THICK = 2.0F, BONE_POKE = 1.0F;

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

	/** Lays a scrap's faces, drawn over {@code from} on the insides' sheet, over {@code to} on another texture (a skin). */
	record Cut(float fromU0, float fromV0, float fromU1, float fromV1, float u0, float v0, float u1, float v1) implements UvMapping {
		@Override
		public float getU(float u) {
			return Mth.lerp(Mth.clamp((u - fromU0) / (fromU1 - fromU0), 0.0F, 1.0F), u0, u1);
		}

		@Override
		public float getV(float v) {
			return Mth.lerp(Mth.clamp((v - fromV0) / (fromV1 - fromV0), 0.0F, 1.0F), v0, v1);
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
	 * What a gib is drawn as, worked out once: a part drawn alone (an inside, a scrap, a lump of meat, a box of the body's
	 * model) about its middle, or a chunk drawn by whoever knows the body ({@link Chunk}); half its size as drawn (pixels);
	 * how much it's shrunk ({@link #MAX_PIXELS}); and its skin: the texture named for it, until the body it came off has been asked what it's really
	 * drawn with ({@link #drawn}).
	 */
	static final class Piece {
		final @Nullable ModelPart part;
		final @Nullable Chunk chunk;
		final Identifier texture;
		final Vector3f middle;
		final Vector3f half;
		final float fit;
		final @Nullable UvMapping uv;
		/** The bone through it ({@link #BONE_SKIN}), or null. */
		@Nullable ModelPart bone;
		/** A severed part ({@link Gib#LIMB}) drawn torn or cut at its end, or null; and how it was torn. */
		com.jaymoskitchen.client.gore.torn.TornDraw.@Nullable Loose loose;
		com.jaymoskitchen.client.gore.torn.@Nullable TornState torn;
		/** The body it came off, its look and model, to ask once what it's drawn with; null once asked (or for no body). */
		@Nullable EntityRenderer<?, ?> bodyRenderer;
		@Nullable EntityRenderState bodyState;
		@Nullable Model<?> bodyModel;
		/** What the body is really drawn with, once asked. */
		@Nullable RenderType drawn;

		Piece(@Nullable ModelPart part, @Nullable Chunk chunk, Identifier texture, Vector3f middle, Vector3f half, float fit,
			@Nullable UvMapping uv) {
			this.part = part;
			this.chunk = chunk;
			this.texture = texture;
			this.middle = middle;
			this.half = half;
			this.fit = fit;
			this.uv = uv;
		}

		static Piece of(Chunk chunk) {
			float half = chunk.halfHeight() * 16.0F;
			return new Piece(null, chunk, MEAT, new Vector3f(), new Vector3f(half, half, half), 1.0F, null);
		}

		static Piece of(Inside inside, Identifier texture, @Nullable UvMapping uv) {
			return new Piece(inside.part(), null, texture, inside.middle(), inside.half(), 1.0F, uv);
		}

		/** One whole box of the body's model, cut loose (alone in a part of its own, at no pose), shrunk to {@link #MAX_PIXELS}. */
		static Piece of(ModelPart.Cube cube, Identifier texture) {
			float longest = Math.max(cube.maxX - cube.minX, Math.max(cube.maxY - cube.minY, cube.maxZ - cube.minZ));
			float fit = longest > MAX_PIXELS ? MAX_PIXELS / longest : 1.0F;
			Vector3f middle = new Vector3f((cube.minX + cube.maxX) / 2.0F, (cube.minY + cube.maxY) / 2.0F, (cube.minZ + cube.maxZ) / 2.0F);
			Vector3f half = new Vector3f(cube.maxX - cube.minX, cube.maxY - cube.minY, cube.maxZ - cube.minZ).mul(fit / 2.0F);
			return new Piece(new ModelPart(List.of(cube), Map.of()), null, texture, middle, half, fit, null);
		}

		/** A severed part, drawn torn (or cut) at its end, in its skin {@code texture}. */
		static Piece of(com.jaymoskitchen.client.gore.torn.TornDraw.Loose loose, Identifier texture) {
			Piece piece = new Piece(null, null, texture, loose.middle(), loose.half(), 1.0F, null);
			piece.loose = loose;
			return piece;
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
		/** Its tint (ARGB; -1 for none). */
		int tint = -1;
		/** The viewer has blood turned off: not drawn. */
		boolean hidden;
		/** Squashed flat by a falling block: drawn wide and thin. */
		boolean flat;
		/** Blood is shown: a severed part's torn end's insides are drawn. */
		boolean gore;
		/** A head torn off with its spine: the spine hanging from it ({@code client.gore.torn.Spines}), or null. */
		com.jaymoskitchen.client.gore.torn.Spines.@Nullable Track spine;
		/** How far it has sunk into the ground at the end of its time (blocks). */
		double sink;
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
		// the piece's own size, for the side it comes to rest on
		float blocks = gib.size() / 16.0F;
		float wide = gib.flat() ? FLAT_WIDE : 1.0F, thin = gib.flat() ? FLAT_THIN : 1.0F;
		gib.extents(piece.half.x * blocks * wide, piece.half.y * blocks * thin, piece.half.z * blocks * wide);
		// ice and sweets aren't gore: they're drawn whatever the blood setting says
		state.hidden = gib.piece() == Gib.LIMB ? StreamerSafe.on() : (bloodOff() || StreamerSafe.on()) && !gib.clean() || gib.brutal() && !brutal();
		// (a severed part with blood off keeps its torn end's shape, in its skin's own colours)
		state.gore = com.jaymoskitchen.client.splat.BloodSettings.on();
		state.flat = gib.flat();
		state.sink = SINK_DEPTH * state.size * state.sunk;
		state.spine = null;
		com.jaymoskitchen.client.gore.torn.TornDraw.Loose loose = piece.loose;
		if (!state.hidden && gib.hasSpine() && loose != null && loose.neck() != null && piece.torn != null) {
			// torn off with its spine: it hangs from the head's neck as the head is drawn
			com.jaymoskitchen.client.gore.torn.Spines.Track spine = com.jaymoskitchen.client.gore.torn.Spines.track(gib.getId(),
				(gib.limb() & Gib.SPINE_COMING) != 0);
			spine.at(gib.getX(), gib.getY(), gib.getZ());
			spine.blood(gib.tint() == com.jaymoskitchen.KitchenBlood.NONE ? -1 : gib.tint());
			spine.dress(loose.neck(), piece.torn.seed(), piece.torn.kind(), state.gore);
			state.spine = spine;
		}
		this.shadowRadius = state.hidden ? 0.0F : 0.12F * state.size * (1.0F - state.sunk);
	}

	/** A head with its spine hanging from it is culled by the spine's reach too, not its own little box. */
	@Override
	protected net.minecraft.world.phys.AABB getBoundingBoxForCulling(Gib gib, float partialTicks) {
		net.minecraft.world.phys.AABB box = super.getBoundingBoxForCulling(gib, partialTicks);
		return gib.hasSpine() ? box.inflate(1.0) : box;
	}

	/**
	 * One box of the body's model, in its skin, picked by the chunk's id; one of the insides; a lump of meat if there's no
	 * body to ask.
	 */
	@SuppressWarnings("unchecked")
	private Piece piece(Gib gib, float partialTicks) {
		int inside = gib.piece();
		if (inside == Gib.LIMB) {
			Piece limb = limb(gib, partialTicks);
			if (limb != null) {
				return limb;
			}
			build();
			return new Piece(meat, null, MEAT, new Vector3f(), new Vector3f(2.0F, 1.5F, 2.0F), 1.0F, null);
		}
		if (inside != Gib.CHUNK) {
			build();
			Inside[] looks = gore[Mth.clamp(inside, 1, gore.length - 1)];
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
					Piece piece = Piece.of(cube, texture);
					piece.bone = bone(model, body, cube);
					piece.asks(renderer, bodyState, model);
					return piece;
				}
			}
		}
		build();
		return new Piece(meat, null, MEAT, new Vector3f(), new Vector3f(2.0F, 1.5F, 2.0F), 1.0F, null);
	}

	/**
	 * A severed head, arm or leg ({@link Gib#LIMB}): that part of the body's own model, in the skin it's drawn with, its end
	 * cut clean or torn as its stump is ({@code client.gore.torn}); where the part can't be torn, its whole box. Null for a
	 * body the client can't rebuild, or a part it hasn't got.
	 */
	@SuppressWarnings("unchecked")
	private @Nullable Piece limb(Gib gib, float partialTicks) {
		Entity body = gib.clientBody();
		int part = gib.limb() & 31;
		if (body == null || part == 0) {
			return null;
		}
		EntityRenderer<? super Entity, ?> renderer = this.entityRenderDispatcher.getRenderer(body);
		if (!(renderer instanceof LivingEntityRenderer<?, ?, ?> living)
			|| !(renderer.createRenderState(body, partialTicks) instanceof LivingEntityRenderState bodyState)) {
			return null;
		}
		Identifier texture = ((LivingEntityRenderer<?, LivingEntityRenderState, ?>) living).getTextureLocation(bodyState);
		Model<?> model = living.getModel();
		com.jaymoskitchen.client.gore.torn.TornState torn = new com.jaymoskitchen.client.gore.torn.TornState(0, false, part,
			(gib.limb() & Gib.CLEAN_CUT) != 0 ? part : 0, com.jaymoskitchen.client.gore.torn.TornBodies.seed(body.getUUID()),
			com.jaymoskitchen.client.gore.torn.TornKind.of(body), com.jaymoskitchen.client.splat.BloodSettings.on());
		com.jaymoskitchen.client.gore.torn.TornDraw.Loose loose = com.jaymoskitchen.client.gore.torn.TornDraw.loose(model, part, torn);
		Piece piece;
		if (loose != null) {
			piece = Piece.of(loose, texture);
			piece.torn = torn;
		} else {
			// a part of a model that can't be torn: its whole box
			ModelPart own = Severed.part(model.root(), Integer.numberOfTrailingZeros(part));
			if (own == null || own.isEmpty()) {
				return null;
			}
			piece = Piece.of(own.getRandomCube(RandomSource.create(0L)), texture);
		}
		piece.asks(renderer, bodyState, model);
		return piece;
	}

	/**
	 * The bone through {@code cube}, a box of {@code model} off {@code body}: along its length, out of both ends (see
	 * {@link #BONE_SHARE}); null for a head, a box of no humanoid's arm, leg or trunk, or a body with no flesh round its bones.
	 */
	private static @Nullable ModelPart bone(Model<?> model, Entity body, ModelPart.Cube cube) {
		if (!(model instanceof HumanoidModel<?> humanoid) || body instanceof net.minecraft.world.entity.monster.skeleton.AbstractSkeleton) {
			return null;
		}
		ModelPart owner = null;
		for (ModelPart part : List.of(humanoid.body, humanoid.rightArm, humanoid.leftArm, humanoid.rightLeg, humanoid.leftLeg)) {
			if (cubes(part).contains(cube)) {
				owner = part;
				break;
			}
		}
		float w = cube.maxX - cube.minX, h = cube.maxY - cube.minY, d = cube.maxZ - cube.minZ;
		// (a box no thicker than a bone has no bone in it)
		if (owner == null || Math.min(w, d) < 3.0F) {
			return null;
		}
		boolean left = owner == humanoid.leftArm || owner == humanoid.leftLeg;
		boolean leg = owner == humanoid.rightLeg || owner == humanoid.leftLeg;
		// the skeleton's arm, leg or (for the trunk, its spine) arm bone: 2 x 12 x 2, a left one mirrored
		ModelPart.Cube stick = new ModelPart.Cube(leg ? 0 : 40, 16, -1.0F, 0.0F, -1.0F, 2.0F, 12.0F, 2.0F, 0.0F, 0.0F, 0.0F, left, 64.0F, 32.0F,
			java.util.EnumSet.allOf(net.minecraft.core.Direction.class));
		ModelPart bone = new ModelPart(List.of(stick), Map.of());
		bone.setPos((cube.minX + cube.maxX) / 2.0F, cube.minY - BONE_POKE, (cube.minZ + cube.maxZ) / 2.0F);
		bone.xScale = Math.min(w * BONE_SHARE, BONE_THICK) / 2.0F;
		bone.zScale = Math.min(d * BONE_SHARE, BONE_THICK) / 2.0F;
		bone.yScale = (h + 2.0F * BONE_POKE) / 12.0F;
		return bone;
	}

	private static List<ModelPart.Cube> cubes(ModelPart part) {
		List<ModelPart.Cube> found = new java.util.ArrayList<>();
		part.visit(new PoseStack(), (pose, path, index, cube) -> found.add(cube));
		return found;
	}

	/** The boxes a chunk can be torn from: a humanoid's head, trunk and limbs (not its hat or sleeves); any other body's every part. */
	private static List<ModelPart> body(Model<?> model) {
		List<ModelPart> parts = model instanceof HumanoidModel<?> humanoid
			? List.of(humanoid.head, humanoid.body, humanoid.rightArm, humanoid.leftArm, humanoid.rightLeg, humanoid.leftLeg)
			: model.allParts();
		return parts.stream().filter(part -> !part.isEmpty()).toList();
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
		float scale = size * piece.fit / 16.0F;
		poseStack.scale(-scale * wide, -scale * thin, scale * wide);
		poseStack.translate(-piece.middle.x, -piece.middle.y, -piece.middle.z);
		RenderType skin = drawn(piece, camera);
		com.jaymoskitchen.client.gore.torn.TornDraw.Loose loose = piece.loose;
		if (loose != null) {
			int light = state.lightCoords;
			com.jaymoskitchen.client.gore.torn.Spines.Track spine = state.spine;
			double sink = state.sink;
			collector.submitCustomGeometry(poseStack, skin, (pose, buffer) -> {
				com.jaymoskitchen.client.gore.torn.TornDraw.drawLoose(loose.skin(), pose, buffer, light, -1);
				if (spine != null) {
					com.jaymoskitchen.client.gore.torn.Spines.drawLoose(spine, pose, buffer, light, false, sink);
				}
			});
			if (state.gore && !loose.gore().isEmpty()) {
				collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(com.jaymoskitchen.client.gore.torn.TornTile.TEXTURE), (pose, buffer) -> {
					com.jaymoskitchen.client.gore.torn.TornDraw.drawLoose(loose.gore(), pose, buffer, light, -1);
					if (spine != null) {
						com.jaymoskitchen.client.gore.torn.Spines.drawLoose(spine, pose, buffer, light, true, sink);
					}
				});
			}
		}
		if (piece.part != null) {
			collector.submitModelPart(piece.part, poseStack, skin, state.lightCoords, OverlayTexture.NO_OVERLAY, piece.uv, state.tint);
		}
		if (piece.bone != null) {
			collector.submitModelPart(piece.bone, poseStack, RenderTypes.entityCutout(BONE_SKIN), state.lightCoords, OverlayTexture.NO_OVERLAY, null,
				state.tint);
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
