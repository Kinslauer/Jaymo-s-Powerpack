package com.jaymospowers.client.power.nanite.cloud;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.client.power.nanite.mixin.SpriteContentsAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3fc;

/**
 * Works out the color of every texel on each side of a block, from the block's real model
 * and textures (with grass/leaf tinting from the biome where the player stands).
 * Result: 6 sides x 16 x 16 ARGB colors, side order -X, +X, -Y, +Y, -Z, +Z. Alpha 0 = see-through.
 */
public final class BlockPalette {
	private BlockPalette() {
	}

	public static final int SIZE = 16;
	private static final Direction[] SIDES = {
		Direction.WEST, Direction.EAST, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH
	};

	public static int[] colors(final BlockState state, final BlockPos pos) {
		final Minecraft minecraft = Minecraft.getInstance();
		final BlockStateModel model = minecraft.getModelManager().getBlockStateModelSet().get(state);
		final List<BlockStateModelPart> parts = new ArrayList<>();
		model.collectParts(RandomSource.create(42L), parts);
		return colors(state, pos, parts);
	}

	/**
	 * The parts of a block's model the game draws at that spot (some blocks, like grass, are turned a different way at
	 * random from spot to spot; the spot decides which way, the same as the game).
	 */
	public static List<BlockStateModelPart> partsAt(final BlockState state, final BlockPos pos) {
		final BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
		final List<BlockStateModelPart> parts = new ArrayList<>();
		final RandomSource random = RandomSource.createThreadLocalInstance(0L);
		random.setSeed(state.getSeed(pos));
		model.collectParts(random, parts);
		return parts;
	}

	/** The colors of a block drawn with these model parts. */
	public static int[] colors(final BlockState state, final BlockPos pos, final List<BlockStateModelPart> parts) {
		final int[] out = new int[6 * SIZE * SIZE];

		for (int face = 0; face < 6; face++) {
			final Direction side = SIDES[face];
			final List<BakedQuad> quads = new ArrayList<>();
			for (BlockStateModelPart part : parts) {
				quads.addAll(part.getQuads(side));
				for (BakedQuad quad : part.getQuads(null)) {
					if (quad.direction() == side) {
						quads.add(quad);
					}
				}
			}
			for (BakedQuad quad : quads) {
				paint(out, face, quad, state, pos);
			}
		}
		return out;
	}

	private static void paint(final int[] out, final int face, final BakedQuad quad, final BlockState state, final BlockPos pos) {
		final int axis = face / 2;
		final int a = axis == 0 ? 1 : 0;
		final int b = axis == 2 ? 1 : 2;

		float minA = Float.MAX_VALUE, maxA = -Float.MAX_VALUE, minB = Float.MAX_VALUE, maxB = -Float.MAX_VALUE;
		for (int v = 0; v < 4; v++) {
			final Vector3fc p = quad.position(v);
			final float pa = component(p, a);
			final float pb = component(p, b);
			minA = Math.min(minA, pa);
			maxA = Math.max(maxA, pa);
			minB = Math.min(minB, pb);
			maxB = Math.max(maxB, pb);
		}
		final float rangeA = maxA - minA;
		final float rangeB = maxB - minB;
		if (rangeA < 1.0E-4F || rangeB < 1.0E-4F) {
			return;
		}

		final TextureAtlasSprite sprite = quad.materialInfo().sprite();
		final SpriteContents contents = sprite.contents();
		final NativeImage image = ((SpriteContentsAccessor) contents).nanotech$getOriginalImage();
		final int tint = tintFor(quad.materialInfo().tintIndex(), state, pos);
		final float u0 = sprite.getU0();
		final float uSpan = sprite.getU1() - sprite.getU0();
		final float v0 = sprite.getV0();
		final float vSpan = sprite.getV1() - sprite.getV0();

		for (int ia = 0; ia < SIZE; ia++) {
			for (int ib = 0; ib < SIZE; ib++) {
				final float pa = (ia + 0.5F) / SIZE;
				final float pb = (ib + 0.5F) / SIZE;
				if (pa < minA || pa > maxA || pb < minB || pb > maxB) {
					continue;
				}
				final float s = (pa - minA) / rangeA;
				final float t = (pb - minB) / rangeB;
				float u = 0.0F;
				float v = 0.0F;
				for (int corner = 0; corner < 4; corner++) {
					final Vector3fc p = quad.position(corner);
					final boolean highA = (component(p, a) - minA) / rangeA > 0.5F;
					final boolean highB = (component(p, b) - minB) / rangeB > 0.5F;
					final float weight = (highA ? s : 1.0F - s) * (highB ? t : 1.0F - t);
					final long packed = quad.packedUV(corner);
					u += UVPair.unpackU(packed) * weight;
					v += UVPair.unpackV(packed) * weight;
				}
				final int px = clamp((int) ((u - u0) / uSpan * contents.width()), contents.width());
				final int py = clamp((int) ((v - v0) / vSpan * contents.height()), contents.height());
				int color = image.getPixel(px, py);
				if (ARGB.alpha(color) == 0) {
					continue; // see-through here: whatever is underneath shows
				}
				if (tint != -1) {
					color = ARGB.multiply(color, tint);
				}
				out[face * SIZE * SIZE + ib * SIZE + ia] = ARGB.opaque(color);
			}
		}
	}

	private static int tintFor(final int tintIndex, final BlockState state, final BlockPos pos) {
		if (tintIndex < 0) {
			return -1;
		}
		final Minecraft minecraft = Minecraft.getInstance();
		final BlockTintSource source = minecraft.getBlockColors().getTintSource(state, tintIndex);
		if (source == null) {
			return -1;
		}
		return minecraft.level != null ? source.colorInWorld(state, minecraft.level, pos) : source.color(state);
	}

	private static float component(final Vector3fc p, final int axis) {
		return axis == 0 ? p.x() : axis == 1 ? p.y() : p.z();
	}

	private static int clamp(final int value, final int size) {
		return Math.max(0, Math.min(size - 1, value));
	}
}
