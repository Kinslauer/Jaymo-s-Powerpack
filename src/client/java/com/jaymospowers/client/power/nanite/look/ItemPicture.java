package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.power.nanite.mixin.SpriteContentsAccessor;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** An item as its own pixel picture, for looks that build it out of cubes (from Nanotech Body's TakeLook). */
final class ItemPicture {
	private ItemPicture() {
	}

	/** A thing's picture: its pixels that show (x right, y down), their colors, and the order they go in or come out (0 first). */
	record Picture(int width, int height, int[] xs, int[] ys, int[] colors, float[] tipFirst) {
		int count() {
			return this.xs.length;
		}
	}

	/** {@code stack}'s picture as its icon shows it, at most 16 pixels across (null: it has none to read). */
	static @Nullable Picture picture(final ItemStack stack) {
		final Minecraft minecraft = Minecraft.getInstance();
		try {
			final ItemStackRenderState state = new ItemStackRenderState();
			minecraft.getItemModelResolver().updateForTopItem(state, stack, ItemDisplayContext.GUI, minecraft.level, null, 0);
			final var material = state.pickParticleMaterial(RandomSource.create(7L));
			if (material == null) {
				return null;
			}
			final TextureAtlasSprite sprite = material.sprite();
			final SpriteContents contents = sprite.contents();
			final NativeImage image = ((SpriteContentsAccessor) contents).nanotech$getOriginalImage();
			final int step = Math.max(1, Math.max(contents.width(), contents.height()) / 16);
			final int w = contents.width() / step;
			final int h = contents.height() / step;
			final int[] colors = new int[w * h];
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					colors[y * w + x] = image.getPixel(x * step, y * step);
				}
			}
			return picture(w, h, colors, true);
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** The pixels that show, and their order: a tool's tip is at the top right of its picture, its handle at the bottom left. */
	static Picture picture(final int w, final int h, final int[] colors, final boolean tool) {
		final List<int[]> shown = new ArrayList<>();
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				final int c = colors[y * w + x];
				if (ARGB.alpha(c) > 40) {
					shown.add(new int[] {x, y, ARGB.opaque(c)});
				}
			}
		}
		final int n = shown.size();
		final int[] xs = new int[n];
		final int[] ys = new int[n];
		final int[] cs = new int[n];
		final float[] order = new float[n];
		for (int i = 0; i < n; i++) {
			final int[] p = shown.get(i);
			xs[i] = p[0];
			ys[i] = p[1];
			cs[i] = p[2];
			// (a tool: along its diagonal; anything else: from the top down)
			final float tip = tool ? (p[0] + 0.5F) / w + 1.0F - (p[1] + 0.5F) / h : 2.0F * (1.0F - (p[1] + 0.5F) / h);
			order[i] = net.minecraft.util.Mth.clamp(1.0F - tip * 0.5F, 0.0F, 1.0F);
		}
		return new Picture(w, h, xs, ys, cs, order);
	}
}
