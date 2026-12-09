package com.jaymospowers.client.power.nanite.seed;

import com.mojang.blaze3d.platform.NativeImage;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.jaymospowers.client.power.nanite.cloud.BlockPalette;
import com.jaymospowers.client.power.nanite.mixin.SpriteContentsAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3fc;

/**
 * A block as nanites: one tiny cube for every texture pixel on its surface, right where that pixel is drawn, in its color.
 * Worked out from the block's real model, so a slab, a stair or a log is the same shape and colors made of grains as it
 * is as a block. (The same size as the body's own nanites: a body's cubes are its skin's pixels.)
 */
public final class Grains {
	private Grains() {
	}

	/**
	 * One block's grains: for each, where it sits (block space, 0 to 1), which way its pixel faced (0 to 5: -x, +x, -y,
	 * +y, -z, +z), its color (ARGB), and which side of the block it would be hidden by if a neighbor sat there (0 to 5, or
	 * -1 for never hidden).
	 */
	public record Set(float[] spots, byte[] facing, int[] colors, byte[] cull) {
		public int count() {
			return this.colors.length;
		}
	}

	private static final Direction[] SIDES = {Direction.WEST, Direction.EAST, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH};
	private static final Map<BlockState, Set> CACHE = new HashMap<>();
	private static final Map<BlockState, Set> COARSE = new HashMap<>();

	/** The grains of a block (tinted as it would be at {@code pos}: grass and leaves take the biome's green). */
	public static Set of(final BlockState state, final BlockPos pos) {
		return CACHE.computeIfAbsent(state, s -> build(s, pos, 1));
	}

	/** The same at half the detail: one grain for every 2 by 2 pixels, twice the size (for very big masses). */
	public static Set coarse(final BlockState state, final BlockPos pos) {
		return COARSE.computeIfAbsent(state, s -> build(s, pos, 2));
	}

	public static void clear() {
		CACHE.clear();
		COARSE.clear();
	}

	private static Set build(final BlockState state, final BlockPos pos, final int step) {
		final FloatArrayList spots = new FloatArrayList();
		final IntArrayList colors = new IntArrayList();
		final List<Byte> facing = new ArrayList<>();
		final List<Byte> cull = new ArrayList<>();
		final List<BlockStateModelPart> parts = BlockPalette.partsAt(state, pos);
		for (int side = -1; side < 6; side++) {
			for (BlockStateModelPart part : parts) {
				final List<BakedQuad> quads = part.getQuads(side < 0 ? null : SIDES[side]);
				for (BakedQuad quad : quads) {
					paint(quad, state, pos, step, (byte) side, spots, colors, facing, cull);
				}
			}
		}
		final byte[] f = new byte[facing.size()];
		final byte[] c = new byte[cull.size()];
		for (int i = 0; i < f.length; i++) {
			f[i] = facing.get(i);
			c[i] = cull.get(i);
		}
		if (colors.isEmpty()) {
			// nothing to see (an odd model): one grain in the middle, in the block's map color
			return new Set(new float[] {0.5F, 0.5F, 0.5F}, new byte[] {3}, new int[] {0xFF000000 | state.getMapColor(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, pos).col},
				new byte[] {-1});
		}
		return new Set(spots.toFloatArray(), f, colors.toIntArray(), c);
	}

	private static void paint(final BakedQuad quad, final BlockState state, final BlockPos pos, final int step, final byte cullSide,
		final FloatArrayList spots, final IntArrayList colors, final List<Byte> facing, final List<Byte> cull) {
		final TextureAtlasSprite sprite = quad.materialInfo().sprite();
		final SpriteContents contents = sprite.contents();
		final NativeImage image = ((SpriteContentsAccessor) contents).nanotech$getOriginalImage();
		if (image == null) {
			return;
		}
		final int tint = tintFor(quad.materialInfo().tintIndex(), state, pos);
		final float u0 = sprite.getU0();
		final float uSpan = sprite.getU1() - sprite.getU0();
		final float v0 = sprite.getV0();
		final float vSpan = sprite.getV1() - sprite.getV0();
		// how many texture pixels the quad shows along its two edges (corner 0 to 1, and 1 to 2)
		final float ua = UVPair.unpackU(quad.packedUV(0));
		final float va = UVPair.unpackV(quad.packedUV(0));
		final float ub = UVPair.unpackU(quad.packedUV(1));
		final float vb = UVPair.unpackV(quad.packedUV(1));
		final float uc = UVPair.unpackU(quad.packedUV(2));
		final float vc = UVPair.unpackV(quad.packedUV(2));
		final int alongS = Math.max(1, Math.round(Math.max(Math.abs(ub - ua) / uSpan * contents.width(), Math.abs(vb - va) / vSpan * contents.height()) / step));
		final int alongT = Math.max(1, Math.round(Math.max(Math.abs(uc - ub) / uSpan * contents.width(), Math.abs(vc - vb) / vSpan * contents.height()) / step));
		final Vector3fc p0 = quad.position(0);
		final Vector3fc p1 = quad.position(1);
		final Vector3fc p2 = quad.position(2);
		final Vector3fc p3 = quad.position(3);
		final byte dir = sideIndex(quad.direction());
		for (int is = 0; is < alongS; is++) {
			for (int it = 0; it < alongT; it++) {
				final float s = (is + 0.5F) / alongS;
				final float t = (it + 0.5F) / alongT;
				// corners go 0 -> 1 -> 2 -> 3 round the quad: s runs 0 to 1, t runs 1 to 2
				final float w0 = (1.0F - s) * (1.0F - t);
				final float w1 = s * (1.0F - t);
				final float w2 = s * t;
				final float w3 = (1.0F - s) * t;
				final float u = ua * w0 + ub * w1 + uc * w2 + UVPair.unpackU(quad.packedUV(3)) * w3;
				final float v = va * w0 + vb * w1 + vc * w2 + UVPair.unpackV(quad.packedUV(3)) * w3;
				final int px = Math.max(0, Math.min(contents.width() - 1, (int) ((u - u0) / uSpan * contents.width())));
				final int py = Math.max(0, Math.min(contents.height() - 1, (int) ((v - v0) / vSpan * contents.height())));
				int color = image.getPixel(px, py);
				if (step > 1) {
					color = average(image, px, py, step, contents.width(), contents.height());
				}
				if (ARGB.alpha(color) < 26) {
					continue; // see-through here (a hole in a leaf, bars, a door's window)
				}
				if (tint != -1) {
					color = ARGB.multiply(color, tint);
				}
				spots.add(p0.x() * w0 + p1.x() * w1 + p2.x() * w2 + p3.x() * w3);
				spots.add(p0.y() * w0 + p1.y() * w1 + p2.y() * w2 + p3.y() * w3);
				spots.add(p0.z() * w0 + p1.z() * w1 + p2.z() * w2 + p3.z() * w3);
				colors.add(ARGB.opaque(color));
				facing.add(dir);
				cull.add(cullSide);
			}
		}
	}

	private static int average(final NativeImage image, final int px, final int py, final int step, final int width, final int height) {
		int a = 0;
		int r = 0;
		int g = 0;
		int b = 0;
		int n = 0;
		for (int dx = 0; dx < step; dx++) {
			for (int dy = 0; dy < step; dy++) {
				final int c = image.getPixel(Math.min(width - 1, px + dx), Math.min(height - 1, py + dy));
				if (ARGB.alpha(c) < 26) {
					continue;
				}
				a += ARGB.alpha(c);
				r += ARGB.red(c);
				g += ARGB.green(c);
				b += ARGB.blue(c);
				n++;
			}
		}
		if (n * 2 < step * step) {
			return 0;
		}
		return ARGB.color(a / n, r / n, g / n, b / n);
	}

	private static byte sideIndex(final Direction direction) {
		return switch (direction) {
			case WEST -> 0;
			case EAST -> 1;
			case DOWN -> 2;
			case UP -> 3;
			case NORTH -> 4;
			case SOUTH -> 5;
		};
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
}
