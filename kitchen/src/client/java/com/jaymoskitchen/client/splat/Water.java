package com.jaymoskitchen.client.splat;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Blood in water (Andy's picks, 2026-12-17). A drop or a washed-off stain makes a cloud: a few soft puffs in layers under
 * the surface that billow out, drift with the current and thin away over {@link #CLOUD_LIFE} to
 * {@link #CLOUD_LIFE}{@code +}{@link #CLOUD_LIFE_SPREAD} ticks (20 to 30 seconds). And the water it fell in takes a deep red
 * tint that carries downstream and lasts about five minutes ({@link #TINT_LIFE}).
 *
 * <p>Cost: at most {@link #MAX_PUFFS} puffs and {@link #MAX_CELLS} tinted blocks; a tick moves the puffs (one fluid lookup
 * each) and, every {@link #TINT_EVERY} ticks, fades and spreads the tint; a frame draws a quad a puff and two a tinted
 * block within {@link #RANGE} blocks, in one batch.
 */
final class Water {
	static final int MAX_PUFFS = 192, MAX_PUFFS_REDUCED = 64;
	/** A puff's life (ticks: at least this, up to this many more), how big it starts and how much bigger it grows. */
	static final int CLOUD_LIFE = 400, CLOUD_LIFE_SPREAD = 200;
	static final float PUFF_SIZE = 0.45F, PUFF_GROWS = 2.6F, PUFF_ALPHA = 0.42F;
	/** How hard the current carries a puff, how fast it wanders on its own, how fast it sinks (blocks a tick). */
	static final double CURRENT = 0.03, WANDER = 0.004, SINK = 0.0015;
	/** Tinted blocks at most; how long a full tint lasts (ticks: 5 minutes); how often it fades and spreads (ticks). */
	static final int MAX_CELLS = 400, TINT_LIFE = 6000, TINT_EVERY = 20;
	/** A tint gives this share of itself to the block downstream (or a still neighbour) when it spreads, if it's past this much. */
	static final float TINT_SHARE = 0.75F, TINT_SPREADS = 0.3F, TINT_ALPHA = 0.55F;
	/** The deep red tinted water takes. */
	static final int DEEP_RED = 0x5A0006;
	static final double RANGE = 48.0;

	private static final double[] X = new double[MAX_PUFFS], Y = new double[MAX_PUFFS], Z = new double[MAX_PUFFS], OX = new double[MAX_PUFFS],
		OY = new double[MAX_PUFFS], OZ = new double[MAX_PUFFS], VX = new double[MAX_PUFFS], VZ = new double[MAX_PUFFS];
	private static final float[] SIZE = new float[MAX_PUFFS];
	private static final int[] COLOR = new int[MAX_PUFFS], AGE = new int[MAX_PUFFS], LIFE = new int[MAX_PUFFS];
	private static int puffs;

	/** A tinted block of water: how red (0 to 1) and in what blood. */
	private static final class Cell {
		float amount;
		int color;
	}

	private static final Long2ObjectMap<Cell> CELLS = new Long2ObjectOpenHashMap<>();
	private static final RandomSource RANDOM = RandomSource.create();
	private static int ticks;

	private Water() {
	}

	static int count() {
		return puffs + CELLS.size();
	}

	static void clear() {
		puffs = 0;
		CELLS.clear();
	}

	/** {@code amount} (about a drop's size: 0.3 to 2) of {@code color} blood falls into the water at {@code x, y, z}: a cloud, and the water tints. */
	static void spill(ClientLevel level, double x, double y, double z, int color, float amount) {
		BlockPos pos = BlockPos.containing(x, y, z);
		FluidState fluid = level.getFluidState(pos);
		if (!fluid.is(FluidTags.WATER)) {
			pos = pos.below();
			fluid = level.getFluidState(pos);
			if (!fluid.is(FluidTags.WATER)) {
				return;
			}
		}
		double surface = pos.getY() + fluid.getHeight(level, pos);
		int layers = 2 + Math.min(2, Math.round(amount));
		for (int k = 0; k < layers; k++) {
			// a few layers under the surface, the first nearly at it
			double depth = 0.08 + k * (0.18 + 0.1 * RANDOM.nextFloat());
			add(x + (RANDOM.nextFloat() - 0.5F) * 0.3F, surface - depth, z + (RANDOM.nextFloat() - 0.5F) * 0.3F, color,
				PUFF_SIZE * Mth.clamp(amount, 0.5F, 2.0F) * (1.0F - 0.15F * k));
		}
		tint(pos, color, Mth.clamp(amount * 0.5F, 0.2F, 1.0F));
	}

	/** A stain the water washed off: its blood drifts away as a cloud, as much as it held. */
	static void wash(ClientLevel level, Stains.Stain stain) {
		int covered = 0;
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				if (StainSheet.cover(stain.slot, x, y) >= 60) {
					covered++;
				}
			}
		}
		if (covered < 4) {
			return;
		}
		Vec3 at = Stains.point(stain, 8.0F, 8.0F, 0.15);
		spill(level, at.x, at.y + 0.3, at.z, Stains.tint(stain, level.getGameTime()) & 0xFFFFFF, Mth.clamp(covered / 96.0F, 0.4F, 2.0F));
	}

	private static void add(double x, double y, double z, int color, float size) {
		int cap = BloodSettings.reduced() ? MAX_PUFFS_REDUCED : MAX_PUFFS;
		if (puffs >= cap) {
			// the oldest makes way
			int oldest = 0;
			for (int i = 1; i < puffs; i++) {
				if (AGE[i] * (long) LIFE[oldest] > AGE[oldest] * (long) LIFE[i]) {
					oldest = i;
				}
			}
			kill(oldest);
		}
		int i = puffs++;
		X[i] = OX[i] = x;
		Y[i] = OY[i] = y;
		Z[i] = OZ[i] = z;
		VX[i] = (RANDOM.nextFloat() - 0.5F) * WANDER * 2.0;
		VZ[i] = (RANDOM.nextFloat() - 0.5F) * WANDER * 2.0;
		SIZE[i] = size;
		COLOR[i] = color;
		AGE[i] = 0;
		LIFE[i] = CLOUD_LIFE + RANDOM.nextInt(CLOUD_LIFE_SPREAD);
	}

	private static void kill(int i) {
		int last = --puffs;
		if (i != last) {
			X[i] = X[last];
			Y[i] = Y[last];
			Z[i] = Z[last];
			OX[i] = OX[last];
			OY[i] = OY[last];
			OZ[i] = OZ[last];
			VX[i] = VX[last];
			VZ[i] = VZ[last];
			SIZE[i] = SIZE[last];
			COLOR[i] = COLOR[last];
			AGE[i] = AGE[last];
			LIFE[i] = LIFE[last];
		}
	}

	/** {@code pos}'s water reddens by {@code amount} (to at most full). */
	private static void tint(BlockPos pos, int color, float amount) {
		long key = pos.asLong();
		Cell cell = CELLS.get(key);
		if (cell == null) {
			if (CELLS.size() >= MAX_CELLS) {
				return;
			}
			cell = new Cell();
			cell.color = color;
			CELLS.put(key, cell);
		}
		cell.amount = Math.min(1.0F, Math.max(cell.amount, amount));
	}

	static void tick(ClientLevel level) {
		for (int i = puffs - 1; i >= 0; i--) {
			OX[i] = X[i];
			OY[i] = Y[i];
			OZ[i] = Z[i];
			BlockPos pos = BlockPos.containing(X[i], Y[i], Z[i]);
			FluidState fluid = level.getFluidState(pos);
			if (++AGE[i] >= LIFE[i] || !fluid.is(FluidTags.WATER)) {
				kill(i);
				continue;
			}
			// the current carries it; it wanders a little and sinks slowly
			Vec3 flow = fluid.getFlow(level, pos);
			X[i] += VX[i] + flow.x * CURRENT;
			Z[i] += VZ[i] + flow.z * CURRENT;
			Y[i] -= SINK * (0.5 + RANDOM.nextFloat());
			if (!level.getFluidState(BlockPos.containing(X[i], Y[i], Z[i])).is(FluidTags.WATER)) {
				// (kept in the water)
				X[i] = OX[i];
				Y[i] = OY[i];
				Z[i] = OZ[i];
			}
		}
		if (++ticks % TINT_EVERY != 0 || CELLS.isEmpty()) {
			return;
		}
		List<long[]> spreads = new ArrayList<>();
		float fade = TINT_EVERY / (float) TINT_LIFE;
		var it = CELLS.long2ObjectEntrySet().iterator();
		while (it.hasNext()) {
			var e = it.next();
			Cell cell = e.getValue();
			BlockPos pos = BlockPos.of(e.getLongKey());
			cell.amount -= fade;
			if (cell.amount <= 0.0F || level.hasChunkAt(pos) && !level.getFluidState(pos).is(FluidTags.WATER)) {
				it.remove();
				continue;
			}
			if (cell.amount > TINT_SPREADS && RANDOM.nextInt(3) == 0) {
				FluidState fluid = level.getFluidState(pos);
				Vec3 flow = fluid.getFlow(level, pos);
				Direction way = flow.lengthSqr() > 1.0E-4 ? Direction.getApproximateNearest(flow.x, 0.0, flow.z)
					: Direction.Plane.HORIZONTAL.getRandomDirection(RANDOM);
				BlockPos next = pos.relative(way);
				if (!level.getFluidState(next).is(FluidTags.WATER) && level.getFluidState(pos.below()).is(FluidTags.WATER)) {
					next = pos.below();
				}
				if (level.getFluidState(next).is(FluidTags.WATER)) {
					spreads.add(new long[] {next.asLong(), cell.color, Float.floatToIntBits(cell.amount * TINT_SHARE)});
				}
			}
		}
		for (long[] s : spreads) {
			tint(BlockPos.of(s[0]), (int) s[1], Float.intBitsToFloat((int) s[2]));
		}
	}

	static void render(LevelRenderContext context, ClientLevel level) {
		if (puffs == 0 && CELLS.isEmpty()) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float opacity = BloodSettings.opacity();
		List<float[]> quads = new ArrayList<>();
		List<int[]> looks = new ArrayList<>();
		for (int i = 0; i < puffs; i++) {
			double x = Mth.lerp(partial, OX[i], X[i]), y = Mth.lerp(partial, OY[i], Y[i]), z = Mth.lerp(partial, OZ[i], Z[i]);
			if (camera.distanceToSqr(x, y, z) > RANGE * RANGE) {
				continue;
			}
			float t = (AGE[i] + partial) / LIFE[i];
			float size = SIZE[i] * (1.0F + PUFF_GROWS * Mth.sqrt(t));
			// thickens in for a moment, then thins away
			float alpha = PUFF_ALPHA * opacity * Math.min(1.0F, t * 12.0F) * (1.0F - t) * (1.0F - t);
			quads.add(new float[] {(float) (x - camera.x), (float) (y - camera.y), (float) (z - camera.z), size, 0});
			looks.add(new int[] {Math.round(alpha * 255) << 24 | COLOR[i] & 0xFFFFFF, LightCoordsUtil.getLightCoords(level, BlockPos.containing(x, y, z))});
		}
		for (var e : CELLS.long2ObjectEntrySet()) {
			BlockPos pos = BlockPos.of(e.getLongKey());
			if (pos.distToCenterSqr(camera) > RANGE * RANGE) {
				continue;
			}
			FluidState fluid = level.getFluidState(pos);
			if (!fluid.is(FluidTags.WATER)) {
				continue;
			}
			Cell cell = e.getValue();
			float height = fluid.getHeight(level, pos);
			// the top, just under the surface (if open to the air), and the water's floor: seen from above and below
			boolean surface = !level.getFluidState(pos.above()).is(FluidTags.WATER);
			int color = Math.round(TINT_ALPHA * opacity * Math.min(1.0F, cell.amount * 1.5F) * 255) << 24 | Stains.mix(cell.color, DEEP_RED, 0.5F);
			int light = LightCoordsUtil.getLightCoords(level, surface ? pos.above() : pos);
			if (surface) {
				quads.add(new float[] {(float) (pos.getX() - camera.x), (float) (pos.getY() + height - 0.01 - camera.y), (float) (pos.getZ() - camera.z), 1.0F, 1});
				looks.add(new int[] {color, light});
			}
			quads.add(new float[] {(float) (pos.getX() - camera.x), (float) (pos.getY() + 0.02 - camera.y), (float) (pos.getZ() - camera.z), 1.0F, 1});
			looks.add(new int[] {color & 0xFFFFFF | (color >>> 24) / 2 << 24, light});
		}
		if (quads.isEmpty()) {
			return;
		}
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityTranslucent(StainSheet.id(0)), (pose, buffer) -> {
			for (int k = 0; k < quads.size(); k++) {
				float[] q = quads.get(k);
				int color = looks.get(k)[0], light = looks.get(k)[1];
				Vector3f[] corners;
				int slot;
				if (q[4] == 0) {
					// a puff: a soft round quad facing the camera
					Vector3f centre = new Vector3f(q[0], q[1], q[2]);
					Vector3f toCamera = new Vector3f(centre).negate().normalize();
					Vector3f right = new Vector3f(0.0F, 1.0F, 0.0F).cross(toCamera);
					if (right.lengthSquared() < 1.0E-6F) {
						right.set(1.0F, 0.0F, 0.0F);
					}
					right.normalize(q[3] * 0.5F);
					Vector3f up = new Vector3f(toCamera).cross(right).normalize(q[3] * 0.5F);
					corners = new Vector3f[] {new Vector3f(centre).sub(right).sub(up), new Vector3f(centre).add(right).sub(up),
						new Vector3f(centre).add(right).add(up), new Vector3f(centre).sub(right).add(up)};
					slot = 0;
				} else {
					// a tinted block's layer, flat across it
					corners = new Vector3f[] {new Vector3f(q[0], q[1], q[2]), new Vector3f(q[0], q[1], q[2] + 1.0F),
						new Vector3f(q[0] + 1.0F, q[1], q[2] + 1.0F), new Vector3f(q[0] + 1.0F, q[1], q[2])};
					slot = 1;
				}
				float[][] uv = {{0.0F, 1.0F}, {1.0F, 1.0F}, {1.0F, 0.0F}, {0.0F, 0.0F}};
				for (int pass = 0; pass < (slot == 1 ? 2 : 1); pass++) {
					// a layer is seen from above and from below
					for (int c = 0; c < 4; c++) {
						int at = pass == 0 ? c : 3 - c;
						Vector3f p = corners[at];
						buffer.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(StainSheet.u(slot, uv[at][0]), StainSheet.v(slot, uv[at][1]))
							.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0.0F, 1.0F, 0.0F);
					}
				}
			}
		});
	}
}
