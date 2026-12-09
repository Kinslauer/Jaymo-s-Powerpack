package com.jaymospowers.client.power.nanite.seed;

import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import com.jaymospowers.power.nanite.seed.SeedPayloads;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Your own nanite wall letting you through: while a seeded block is open, it's still there as its nanites (one tiny cube
 * for every pixel of its faces), and they part around your body like a liquid, piling up round your outline, and flow
 * back together behind you. When it closes, the real block is back right where its nanites were.
 */
final class WallParting {
	private WallParting() {
	}

	/** How far around a body the nanites keep (blocks): the hole's rim, round the body's middle line. */
	private static final float CLEAR = 0.36F;
	private static final float SPRING = 16.0F;

	private static final class Opening {
		final BlockPos pos;
		final float[] spot;
		final int[] color;
		final float[] p;
		final float[] v;
		final byte[] facing;
		final float half;
		float time = Float.NaN;
		/** How long the block has been back while this was still showing (seconds): a safety net if the close is missed. */
		float backFor;

		Opening(final BlockPos pos, final float[] spot, final int[] color, final byte[] facing, final float half) {
			this.pos = pos;
			this.spot = spot;
			this.color = color;
			this.facing = facing;
			this.half = half;
			this.p = spot.clone();
			this.v = new float[spot.length];
		}
	}

	private static final Long2ObjectOpenHashMap<Opening> OPEN = new Long2ObjectOpenHashMap<>();

	/** A seeded block just opened: its nanites take its place. */
	static void opened(final BlockPos pos, final BlockState state) {
		final ClientLevel level = Minecraft.getInstance().level;
		if (level == null || state.isAir()) {
			return;
		}
		final Grains.Set grains = Grains.of(state, pos);
		// only the faces you could see (not ones pressed against a solid neighbor)
		int hidden = 0;
		for (int side = 0; side < 6; side++) {
			final Direction dir = switch (side) {
				case 0 -> Direction.WEST;
				case 1 -> Direction.EAST;
				case 2 -> Direction.DOWN;
				case 3 -> Direction.UP;
				case 4 -> Direction.NORTH;
				default -> Direction.SOUTH;
			};
			final BlockPos next = pos.relative(dir);
			if (level.getBlockState(next).isSolidRender() && (SeedClient.flags(next.asLong()) & SeedPayloads.OPEN) == 0) {
				hidden |= 1 << side;
			}
		}
		final List<Integer> keep = new ArrayList<>();
		for (int g = 0; g < grains.count(); g++) {
			final int cull = grains.cull()[g];
			if (cull < 0 || (hidden & (1 << cull)) == 0) {
				keep.add(g);
			}
		}
		final float[] spot = new float[keep.size() * 3];
		final int[] color = new int[keep.size()];
		final byte[] facing = new byte[keep.size()];
		for (int k = 0; k < keep.size(); k++) {
			final int g = keep.get(k);
			spot[k * 3] = grains.spots()[g * 3];
			spot[k * 3 + 1] = grains.spots()[g * 3 + 1];
			spot[k * 3 + 2] = grains.spots()[g * 3 + 2];
			color[k] = grains.colors()[g];
			facing[k] = grains.facing()[g];
		}
		OPEN.put(pos.asLong(), new Opening(pos.immutable(), spot, color, facing, 0.5F / 16.0F));
	}

	/** It closed: the real block is back where its nanites were. */
	static void closed(final BlockPos pos) {
		OPEN.remove(pos.asLong());
	}

	static void clear() {
		OPEN.clear();
	}

	static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		final ClientLevel level = minecraft.level;
		if (level == null || OPEN.isEmpty()) {
			return;
		}
		final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		final float now = (float) ((level.getGameTime() % 1_000_000L) + partial) / 20.0F;
		// the bodies around (their middle lines, from just above the feet to just under the top of the head)
		final List<double[]> bodies = new ArrayList<>();
		for (Player player : level.players()) {
			final Vec3 at = player.getPosition(partial);
			// which way it's going through (the way it's moving, or else the way it faces): the hole runs that way
			double tx = player.getX() - player.xo;
			double ty = player.getY() - player.yo;
			double tz = player.getZ() - player.zo;
			if (Math.abs(ty) > Math.sqrt(tx * tx + tz * tz) && Math.abs(ty) > 0.02) {
				tx = 0.0;
				ty = Math.signum(ty);
				tz = 0.0;
			} else {
				ty = 0.0;
				double flat = Math.sqrt(tx * tx + tz * tz);
				if (flat < 0.01) {
					final float yaw = player.getYRot() * Mth.DEG_TO_RAD;
					tx = -Mth.sin(yaw);
					tz = Mth.cos(yaw);
					flat = 1.0;
				}
				tx /= flat;
				tz /= flat;
			}
			bodies.add(new double[] {at.x, at.y + 0.3, at.z, at.y + Math.max(0.35, player.getBbHeight() - 0.3), tx, ty, tz});
		}
		final List<Opening> drawn = new ArrayList<>();
		for (Opening open : OPEN.values().toArray(new Opening[0])) {
			// (the news that it opened can come before the block itself goes: it's gone when it says it closed, or
			// if the block has been back a good while)
			final boolean back = (SeedClient.flags(open.pos.asLong()) & SeedPayloads.OPEN) == 0 && !level.getBlockState(open.pos).isAir();
			open.backFor = back ? open.backFor + (Float.isNaN(open.time) ? 0.0F : Mth.clamp(now - open.time, 0.0F, 0.1F)) : 0.0F;
			if (open.backFor > 1.5F) {
				OPEN.remove(open.pos.asLong());
				continue;
			}
			step(open, now, bodies);
			if (!back) {
				drawn.add(open); // (while the real block is there, it shows itself)
			}
		}
		if (drawn.isEmpty()) {
			return;
		}
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(CloudDraw.WHITE), (pose, buffer) -> {
			final CubeBatch batch = new CubeBatch(pose);
			for (Opening open : drawn) {
				// (the light of the open space and around it: the spot itself can still be dark just after it opens)
				final int light = MassSwarms.brightestAround(level, open.pos);
				final float bx = (float) (open.pos.getX() - eye.x);
				final float by = (float) (open.pos.getY() - eye.y);
				final float bz = (float) (open.pos.getZ() - eye.z);
				for (int g = 0; g < open.color.length; g++) {
					final int o = g * 3;
					final float dx = open.p[o] - open.spot[o];
					final float dy = open.p[o + 1] - open.spot[o + 1];
					final float dz = open.p[o + 2] - open.spot[o + 2];
					final float moved = dx * dx + dy * dy + dz * dz;
					if (moved < 0.003F * 0.003F) {
						// in its place: flush in the face, so the wall looks just like the block
						batch.side(buffer, bx + open.p[o], by + open.p[o + 1], bz + open.p[o + 2], open.half, open.facing[g], open.color[g], light,
							OverlayTexture.NO_OVERLAY);
					} else {
						// parted: a tiny cube of its own, a little smaller the farther it's been pushed
						final float shrink = 1.0F - 0.2F * Math.min(1.0F, (float) Math.sqrt(moved) / 0.15F);
						batch.cubeToward(buffer, bx + open.p[o], by + open.p[o + 1], bz + open.p[o + 2], open.half * shrink, open.color[g], light,
							OverlayTexture.NO_OVERLAY, true);
					}
				}
			}
		});
	}

	/** Each nanite heads for its spot in the block, or, if a body is there, the rim of the hole round it. */
	private static void step(final Opening open, final float now, final List<double[]> bodies) {
		final float dt = Float.isNaN(open.time) ? 0.0F : Mth.clamp(now - open.time, 0.0F, 0.1F);
		open.time = now;
		final double ox = open.pos.getX();
		final double oy = open.pos.getY();
		final double oz = open.pos.getZ();
		final float k = SPRING * SPRING;
		final float damp = 2.0F * SPRING;
		final int steps = Math.max(1, (int) Math.ceil(dt / (1.0F / 120.0F)));
		final float h = steps == 0 ? 0.0F : dt / steps;
		for (int g = 0; g < open.color.length; g++) {
			final int o = g * 3;
			float tx = open.spot[o];
			float ty = open.spot[o + 1];
			float tz = open.spot[o + 2];
			for (double[] body : bodies) {
				final double wx = ox + tx;
				final double wy = oy + ty;
				final double wz = oz + tz;
				final double cy = Mth.clamp(wy, body[1], body[3]);
				final double dx = wx - body[0];
				final double dy = wy - cy;
				final double dz = wz - body[2];
				// apart from the way through (the hole runs right through the block that way), how far from the body
				final double along = dx * body[4] + dy * body[5] + dz * body[6];
				final double lx = dx - along * body[4];
				final double ly = dy - along * body[5];
				final double lz = dz - along * body[6];
				final double across = Math.sqrt(lx * lx + ly * ly + lz * lz);
				final double d = Math.sqrt(across * across + 0.12 * along * along);
				if (d >= CLEAR) {
					continue;
				}
				// pushed out across the way through, to the rim (straight sideways if it's right in the middle)
				double nx;
				double ny;
				double nz;
				if (across < 1.0E-3) {
					nx = body[6] != 0.0 || body[4] != 0.0 ? -body[6] : 1.0;
					ny = 0.0;
					nz = body[6] != 0.0 || body[4] != 0.0 ? body[4] : 0.0;
				} else {
					nx = lx / across;
					ny = ly / across;
					nz = lz / across;
				}
				// (a little thicker at the rim: those nanites bunch up there)
				final double out = Math.sqrt(Math.max(0.0, CLEAR * CLEAR - 0.12 * along * along)) + 0.04 * ((g * 0x9E3779B1 >>> 24) / 255.0);
				tx = (float) (body[0] + along * body[4] + nx * out - ox);
				ty = (float) (cy + along * body[5] + ny * out - oy);
				tz = (float) (body[2] + along * body[6] + nz * out - oz);
			}
			for (int s = 0; s < steps; s++) {
				open.v[o] += (k * (tx - open.p[o]) - damp * open.v[o]) * h;
				open.v[o + 1] += (k * (ty - open.p[o + 1]) - damp * open.v[o + 1]) * h;
				open.v[o + 2] += (k * (tz - open.p[o + 2]) - damp * open.v[o + 2]) * h;
				open.p[o] += open.v[o] * h;
				open.p[o + 1] += open.v[o + 1] * h;
				open.p[o + 2] += open.v[o + 2] * h;
			}
		}
	}
}
