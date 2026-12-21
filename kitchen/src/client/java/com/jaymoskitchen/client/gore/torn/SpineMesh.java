/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb), client/gore/SpineMesh.java.
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors.
 * Licensed under the GNU Lesser General Public License, version 3 only (LGPL-3.0-only); see LICENSE_limb_by_limb.
 * Changed here: our torn ends' sheet and faces, the chin read from any model's head, and a bare-bone spine (a skeleton's)
 * with no flesh on it, tinted as its kind's bone.
 */
package com.jaymoskitchen.client.gore.torn;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import org.joml.Vector3f;

/**
 * One vertebra of the spine a torn-off head pulls out, as quads ready to draw, in its own space: model pixels, its middle
 * at the origin, y along the spine towards the pelvis, z to the back. The body of the vertebra, its spinous process
 * pointing back, a transverse process either side, and below it the disc that joins it to the next; the vertebrae grow
 * wider down the spine. The first carries shreds of the neck, some others lumps of flesh; the last ends in torn meat and
 * the spinal cord hanging out. Each is drawn turned as its link of the chain ({@link Spine}) by {@link Spines}. Built once
 * per vertebra, variant, kind and gore setting, then cached.
 * <p>
 * Without gore, the same shapes in the colours of the chin (the head's underside, in its own skin), darker: no bone, no
 * red (drawn with the body's texture). With gore, the torn ends' sheet ({@link TornTile#TEXTURE}). A bare-bone body's
 * spine (a skeleton's) has no flesh on it, no meat or cord at its end.
 */
final class SpineMesh {
	private record Key(int index, int seed, boolean gore, TornKind kind, SkinMap chin) {
	}

	private static final Map<Key, List<TornMesh.Quad>> CACHE = new HashMap<>();
	private static final int MAX_CACHED = 256;
	private static final float PLAIN_SHADE = 0.62F;

	private SpineMesh() {
	}

	/**
	 * Vertebra {@code index} (from 0 under the skull to {@link SpineTuning#VERTEBRAE} - 1), variant {@code seed} (the same on
	 * every client), of a body of {@code kind}; without gore, in the texels of {@code chin}, darker.
	 */
	static List<TornMesh.Quad> of(int index, int seed, boolean gore, TornKind kind, SkinMap chin) {
		Key key = new Key(index, seed, gore, kind, chin);
		List<TornMesh.Quad> quads = CACHE.get(key);
		if (quads == null) {
			if (CACHE.size() > MAX_CACHED) {
				CACHE.clear();
			}
			quads = new Builder(key).build();
			CACHE.put(key, quads);
		}
		return quads;
	}

	/** Forgets every vertebra (the models they took their skin from were remade). */
	static void forget() {
		CACHE.clear();
	}

	private static final class Builder {
		private final int index;
		private final boolean gore, last, flesh;
		private final TornKind kind;
		private final RandomSource random;
		private final float size;
		private final SkinMap chin;
		private final List<TornMesh.Quad> quads = new ArrayList<>();

		Builder(Key key) {
			this.index = key.index();
			this.gore = key.gore();
			this.kind = key.kind();
			this.flesh = this.kind.style() == TornKind.Style.FLESH;
			this.last = this.index == SpineTuning.VERTEBRAE - 1;
			this.random = RandomSource.create(key.seed() * 131L + this.index);
			this.size = 0.85F + 0.3F * this.index / (SpineTuning.VERTEBRAE - 1);
			this.chin = key.chin();
		}

		List<TornMesh.Quad> build() {
			float half = SpineTuning.PITCH / 2.0F;
			float body = 0.36F;
			// the body, its round end plates bone; the arch and its spinous process behind, slanting down
			box(-0.8F * this.size, 0.8F * this.size, -body, body, -0.75F * this.size, 0.45F * this.size, TornTile.VERTEBRA, TornTile.BONE, 1.0F);
			box(-0.28F, 0.28F, -0.15F, body + 0.2F, 0.45F * this.size, 0.45F * this.size + 1.05F * this.size, TornTile.BONE, TornTile.BONE, 0.95F);
			for (float side : new float[] {-1.0F, 1.0F}) {
				float inner = 0.8F * this.size;
				float outer = inner + 0.6F * this.size;
				box(side < 0 ? -outer : inner, side < 0 ? -inner : outer, -0.2F, 0.2F, 0.0F, 0.55F * this.size, TornTile.BONE, TornTile.BONE, 0.9F);
			}
			if (!this.last) {
				// the disc, filling the gap to the next vertebra (a little into it, so that a bend shows no gap)
				box(-0.7F * this.size, 0.7F * this.size, body, SpineTuning.PITCH - body, -0.68F * this.size, 0.38F * this.size, TornTile.DISC,
					TornTile.DISC, 1.0F);
			}
			if (!this.gore || !this.flesh) {
				return this.quads;
			}
			if (this.index == 0) {
				// shreds of the neck, still on the first vertebra
				lump(-half, 0.9F);
				lump(-half + 0.2F, 0.7F);
			} else if (this.random.nextFloat() < 0.4F) {
				lump(this.random.nextFloat() * body * 2.0F - body, 0.45F + 0.35F * this.random.nextFloat());
			}
			if (this.last) {
				tornEnd(body);
			}
			return this.quads;
		}

		/** A lump of flesh stuck on a side of the vertebra at {@code y} along it. */
		private void lump(float y, float side) {
			float angle = this.random.nextFloat() * (float) Math.PI * 2.0F;
			float reach = 0.8F * this.size;
			float cx = (float) Math.cos(angle) * reach;
			float cz = (float) Math.sin(angle) * reach * 0.8F - 0.15F;
			TornTile tile = this.random.nextFloat() < 0.6F ? TornTile.FLESH : this.random.nextBoolean() ? TornTile.FLESH_DARK : TornTile.CLOT;
			box(cx - side / 2, cx + side / 2, y - side / 2, y + side / 2, cz - side / 2, cz + side / 2, tile, tile, 0.95F);
		}

		/** Below the last vertebra: torn meat, strands of sinew, and the spinal cord hanging out. */
		private void tornEnd(float body) {
			box(-0.65F * this.size, 0.65F * this.size, body, body + 0.55F, -0.6F * this.size, 0.35F * this.size, TornTile.FLESH_DARK, TornTile.CLOT,
				0.9F);
			box(-0.2F, 0.2F, body, body + 1.6F, 0.45F, 0.85F, TornTile.SINEW, TornTile.CLOT, 0.85F);
			for (int s = 0; s < 2; s++) {
				float x = (this.random.nextFloat() - 0.5F) * this.size;
				float z = (this.random.nextFloat() - 0.6F) * this.size;
				box(x, x + 0.25F, body, body + 0.9F + this.random.nextFloat() * 0.9F, z, z + 0.25F, TornTile.SINEW, TornTile.CLOT, 0.75F);
			}
		}

		/** A box, its sides of one tile, its two ends (along the spine) of another. */
		private void box(float xa, float xb, float ya, float yb, float za, float zb, TornTile sides, TornTile ends, float shade) {
			for (Direction direction : Direction.values()) {
				float[][] corners = TornFaces.corners(direction, xa, xb, ya, yb, za, zb);
				float tint = shade * (direction.getAxis() == Direction.Axis.Y ? 1.0F : 0.92F);
				int color;
				if (this.gore) {
					TornTile tile = direction.getAxis() == Direction.Axis.Y ? ends : sides;
					TornFaces.tileUv(corners, direction, tile, this.random);
					tint *= 0.9F + 0.1F * this.random.nextFloat();
					boolean bone = tile == TornTile.VERTEBRA || tile == TornTile.BONE || tile == TornTile.DISC;
					color = TornFaces.tinted(tint, bone ? this.kind.boneTint : this.kind.fleshTint);
				} else {
					TornFaces.skinUv(corners, this.chin, Direction.UP, Float.NaN);
					color = TornFaces.grey(tint * PLAIN_SHADE);
				}
				this.quads.add(new TornMesh.Quad(corners, new Vector3f(direction.getStepX(), direction.getStepY(), direction.getStepZ()), color));
			}
		}
	}
}
