package com.jaymoskingdoms.client;

import com.jaymoskingdoms.world.woodland.ChoppedLog;
import com.jaymoskingdoms.world.woodland.WoodVolume;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.25) A chopped log: the log it was, with the bites the axe has cut out of it ({@link WoodVolume}; Andy, 2026-11-16:
 * "i want the trunk to carve out, retaining the interior texture and all"): its bark outside and its end grain inside
 * the cut, the way Immersive Tree Chop draws one (Litewer, MIT; {@code docs/licenses/Immersive-Tree-Chop-MIT.txt}). A
 * log nothing has been cut from is drawn whole, with the game's own cracks while someone's axe is at it. A tree stump
 * ({@code TreeStump}) is drawn the same way: what's left of its log under the cut, darker as it rots.
 */
public final class ChoppedLogRenderer<T extends BlockEntity & ChoppedLog.Carved> implements BlockEntityRenderer<T, ChoppedLogRenderer.State> {
	public static final class State extends BlockEntityRenderState {
		final MovingBlockRenderState block = new MovingBlockRenderState();
		/** The log's cracks (null: none), how deep (0-9), and whether its model is see-through. */
		@Nullable List<BlockStateModelPart> cracks;
		int crackStage;
		boolean cutout;
		/** A carved log's faces (null: whole), each side's texture and light (by {@link Direction#ordinal}), and its grain's axis. */
		@Nullable List<WoodVolume.Face> faces;
		final TextureAtlasSprite[] sprites = new TextureAtlasSprite[6];
		final int[] light = new int[6];
		int axis;
		/** How dark it's drawn (1 as the log is). */
		float shade = 1.0F;
		/** What's drawn on its top (a mossy stump's moss; null: nothing), and how high that is. */
		final MovingBlockRenderState topping = new MovingBlockRenderState();
		boolean topped;
		float toppingY;
	}

	/** How much darker the wood inside a cut is drawn (1 the same). */
	static final float INSIDE_SHADE = 0.85F;
	/** The side a face looks out of, by its axis and which way. */
	private static final Direction[][] SIDES = {{Direction.WEST, Direction.EAST}, {Direction.DOWN, Direction.UP}, {Direction.NORTH, Direction.SOUTH}};

	/**
	 * What each log's drawing needs that only changes when the log does: its model's parts (picked by the same seed every
	 * time), each side's texture, its grain's axis, and the biome where it stands. Kept here, not rebuilt every frame;
	 * weak keys, so a log that's gone (broken, unloaded, a world left) drops out on its own.
	 */
	private final Map<BlockEntity, Parts> parts = new WeakHashMap<>();

	/**
	 * One log's kept drawing, good while its log, its model (new after a resource reload) and its place are the same.
	 * Holds nothing that leads back to the log or its world, so the weak key can still let go.
	 */
	private static final class Parts {
		final BlockState log;
		final BlockStateModel model;
		final BlockPos pos;
		final List<BlockStateModelPart> list;
		/** Each side's texture (by {@link Direction#ordinal}), or null if a side has none (drawn whole instead). */
		final TextureAtlasSprite @Nullable [] sprites;
		final int axis;
		final boolean cutout;
		/** The biome where it stands, looked up the first frame it's drawn in a world. */
		@Nullable Holder<Biome> biome;

		Parts(BlockState log, BlockStateModel model, BlockPos pos) {
			this.log = log;
			this.model = model;
			this.pos = pos.immutable();
			List<BlockStateModelPart> collected = new ArrayList<>();
			model.collectParts(RandomSource.create(log.getSeed(pos)), collected);
			this.list = List.copyOf(collected);
			TextureAtlasSprite[] found = new TextureAtlasSprite[6];
			this.sprites = sprites(this.list, found) ? found : null;
			this.axis = log.hasProperty(ChoppedLog.AXIS) ? log.getValue(ChoppedLog.AXIS).ordinal() : 1;
			this.cutout = model.hasMaterialFlag(1);
		}

		boolean fits(BlockState log, BlockStateModel model, BlockPos pos) {
			return this.log == log && this.model == model && this.pos.equals(pos);
		}
	}

	public ChoppedLogRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(T log, State state, float partialTicks, Vec3 camera,
		ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
		BlockEntityRenderer.super.extractRenderState(log, state, partialTicks, camera, breakProgress);
		BlockState logState = log.log();
		BlockPos pos = log.getBlockPos();
		state.block.blockState = logState;
		state.block.blockPos = pos;
		state.block.randomSeedPos = pos;
		Parts kept = null;
		if (logState.getRenderShape() == RenderShape.MODEL) {
			BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(logState);
			kept = this.parts.get(log);
			if (kept == null || !kept.fits(logState, model, pos)) {
				kept = new Parts(logState, model, pos);
				this.parts.put(log, kept);
			}
		}
		if (log.getLevel() instanceof ClientLevel level) {
			if (kept == null) {
				state.block.biome = level.getBiome(pos);
			} else {
				if (kept.biome == null) {
					kept.biome = level.getBiome(pos);
				}
				state.block.biome = kept.biome;
			}
			state.block.cardinalLighting = level.cardinalLighting();
			state.block.lightEngine = level.getLightEngine();
		}
		state.cracks = null;
		state.faces = null;
		state.shade = log.shade();
		BlockState topping = log.topping();
		state.topped = topping != null;
		if (topping != null) {
			state.topping.blockState = topping;
			state.topping.blockPos = pos;
			state.topping.randomSeedPos = pos;
			state.topping.biome = state.block.biome;
			state.topping.cardinalLighting = state.block.cardinalLighting;
			state.topping.lightEngine = state.block.lightEngine;
			state.toppingY = log.toppingY();
		}
		if (kept == null) {
			return;
		}
		if (!log.wood().whole() && log.getLevel() instanceof ClientLevel level && kept.sprites != null) {
			System.arraycopy(kept.sprites, 0, state.sprites, 0, kept.sprites.length);
			state.faces = log.wood().faces();
			state.axis = kept.axis;
			for (Direction side : Direction.values()) {
				state.light[side.ordinal()] = LightCoordsUtil.getLightCoords(level, pos.relative(side));
			}
		} else if (breakProgress != null) {
			// (the game draws a block's cracks on its own model, empty here: so a swing in progress cracks the log)
			state.cracks = kept.list;
			state.crackStage = breakProgress.progress();
			state.cutout = kept.cutout;
		}
	}

	/** Each side's texture off the log's own model, into {@code out}; false if a side has none (drawn whole instead). */
	private static boolean sprites(List<BlockStateModelPart> parts, TextureAtlasSprite[] out) {
		for (Direction side : Direction.values()) {
			out[side.ordinal()] = null;
			for (BlockStateModelPart part : parts) {
				List<BakedQuad> quads = part.getQuads(side);
				if (!quads.isEmpty()) {
					out[side.ordinal()] = quads.get(0).materialInfo().sprite();
					break;
				}
			}
			if (out[side.ordinal()] == null) {
				return false;
			}
		}
		return true;
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		if (state.block.blockState == null || state.block.blockState.getRenderShape() != RenderShape.MODEL) {
			return;
		}
		if (state.topped) {
			poseStack.pushPose();
			poseStack.translate(0.0F, state.toppingY, 0.0F);
			collector.submitMovingBlock(poseStack, state.topping, 0);
			poseStack.popPose();
		}
		poseStack.pushPose();
		if (state.faces != null) {
			carved(state, poseStack, collector);
		} else {
			collector.submitMovingBlock(poseStack, state.block, 0);
			if (state.cracks != null) {
				collector.submitBreakingBlockModel(poseStack, state.cracks, state.crackStage, state.cutout);
			}
		}
		poseStack.popPose();
	}

	/**
	 * The carved wood, face by face: bark on what's left of the log's own sides, and inside every cut (and on its ends)
	 * the end grain, each laid by where it is in the block so the texture runs unbroken across the cut.
	 */
	private static void carved(State state, PoseStack poseStack, SubmitNodeCollector collector) {
		List<WoodVolume.Face> faces = state.faces;
		int grain = state.axis;
		// (copied: the state is filled again for the next frame)
		TextureAtlasSprite[] sprites = state.sprites.clone();
		int[] light = state.light.clone();
		float dark = state.shade;
		TextureAtlasSprite end = sprites[SIDES[grain][1].ordinal()];
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(TextureAtlas.LOCATION_BLOCKS), (pose, buffer) -> {
			for (WoodVolume.Face face : faces) {
				float plane = face.plane() / (float)WoodVolume.N;
				float u0 = face.u0() / (float)WoodVolume.N, v0 = face.v0() / (float)WoodVolume.N;
				float u1 = face.u1() / (float)WoodVolume.N, v1 = face.v1() / (float)WoodVolume.N;
				float[][] corners = {WoodVolume.point(face.axis(), plane, u0, v0), WoodVolume.point(face.axis(), plane, u1, v0),
					WoodVolume.point(face.axis(), plane, u1, v1), WoodVolume.point(face.axis(), plane, u0, v1)};
				if (face.positive() != (face.axis() == 2)) {
					// (wound so the face looks outward)
					float[] swap = corners[1];
					corners[1] = corners[3];
					corners[3] = swap;
				}
				Direction side = SIDES[face.axis()][face.positive() ? 1 : 0];
				boolean bark = face.outside() && face.axis() != grain;
				TextureAtlasSprite sprite = bark ? sprites[side.ordinal()] : end;
				int shade = Math.round((face.outside() ? 255 : 255 * INSIDE_SHADE) * dark);
				int argb = 0xFF000000 | shade << 16 | shade << 8 | shade;
				// across the grain the texture goes by the two ways across it; along it, the grain runs down the texture
				int a = face.axis() == grain ? (grain + 1) % 3 : 3 - face.axis() - grain;
				int b = face.axis() == grain ? (grain + 2) % 3 : grain;
				for (float[] corner : corners) {
					float u = corner[a], v = face.axis() == grain ? corner[b] : 1.0F - corner[b];
					buffer.addVertex(pose, corner[0], corner[1], corner[2]).setColor(argb).setUv(sprite.getU(u), sprite.getV(v))
						.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light[side.ordinal()])
						.setNormal(pose, side.getStepX(), side.getStepY(), side.getStepZ());
				}
			}
		});
	}
}
