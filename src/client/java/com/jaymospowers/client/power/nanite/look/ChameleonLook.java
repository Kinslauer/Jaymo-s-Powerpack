package com.jaymospowers.client.power.nanite.look;

import java.util.LinkedHashMap;
import java.util.Map;
import com.jaymospowers.client.power.nanite.cloud.BlockPalette;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Vector3fc;

/**
 * The chameleon's colors: for one cube, what is behind it as seen from the camera (the block, water or sky its
 * line of sight would land on if the body weren't there), lit the way that spot is lit and hazed the way the game
 * hazes it. Each viewer works this out for their own camera, so the body blends in from every angle.
 */
public final class ChameleonLook {
	private ChameleonLook() {
	}

	/** How far behind the body to look at most (blocks); past that it's haze or sky. */
	private static final double RANGE = 128.0;
	/** Glass, leaves and the like can be seen through this many times before giving up. */
	private static final int SEE_THROUGH = 3;
	private static final Direction[] FACE_ORDER = {Direction.WEST, Direction.EAST, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH};

	/** Each block's sides at every level of detail (see {@link Mips}), by block picture, for the blocks seen lately. */
	private static final Map<Picture, int[]> PALETTES = new LinkedHashMap<>(64, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(final Map.Entry<Picture, int[]> eldest) {
			return this.size() > 192;
		}
	};

	/** Which picture a block shows: its state, and which of its model's random turns (the same at the same spot). */
	record Picture(BlockState state, @org.jspecify.annotations.Nullable Object turn) {
	}

	/** The pictures of the spots looked at lately (a spot keeps its picture until its block changes). */
	private static final Map<Long, Picture> SPOTS = lru(4096);
	/** The smooth lighting of the block sides looked at lately, and when it was worked out (it's worked out again after a second). */
	private static final Map<Long, int[]> LIGHTING = lru(4096);

	private static <V> Map<Long, V> lru(final int size) {
		return new LinkedHashMap<>(256, 0.75F, true) {
			@Override
			protected boolean removeEldestEntry(final Map.Entry<Long, V> eldest) {
				return this.size() > size;
			}
		};
	}

	/** Time spent working out colors (for the tests). */
	private static long spentNanos;
	private static long looks;

	/**
	 * One viewer's frame: where the camera is, the sky's color and the haze (its color, and where it starts and ends),
	 * as the game draws them this frame.
	 */
	public record View(
		double x, double y, double z, float skyR, float skyG, float skyB, float fogR, float fogG, float fogB,
		float environmentalStart, float environmentalEnd, float renderDistanceStart, float renderDistanceEnd, float skyEnd,
		float pixel, int detailLevels
	) {
		public static View of(final CameraRenderState camera) {
			final FogData fog = camera.fogData;
			final Minecraft minecraft = Minecraft.getInstance();
			final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
			final Vector3fc sky = minecraft.gameRenderer.mainCamera().attributeProbe().getValue(EnvironmentAttributes.SKY_COLOR, partial);
			// how wide one pixel of the screen is, seen from the camera (radians)
			final float pixel = 2.0F / (Math.max(0.01F, camera.projectionMatrix.m11()) * Math.max(1, minecraft.getWindow().getHeight()));
			return new View(
				camera.pos.x, camera.pos.y, camera.pos.z, sky.x(), sky.y(), sky.z(), fog.color.x(), fog.color.y(), fog.color.z(),
				fog.environmentalStart, fog.environmentalEnd, fog.renderDistanceStart, fog.renderDistanceEnd, fog.skyEnd,
				pixel, minecraft.options.mipmapLevels().get()
			);
		}

		/** How hazed something this far away is (0 = clear, 1 = all haze), like the game's own fog. */
		float hazeAt(final double dx, final double dy, final double dz) {
			final double spherical = Math.sqrt(dx * dx + dy * dy + dz * dz);
			final double cylindrical = Math.max(Math.sqrt(dx * dx + dz * dz), Math.abs(dy));
			return (float) Math.max(ramp(spherical, this.environmentalStart, this.environmentalEnd), ramp(cylindrical, this.renderDistanceStart, this.renderDistanceEnd));
		}
	}

	/** Room needed in {@code out} for {@link #behind}. */
	public static final int OUT = 17;

	/** Within this far (blocks), the game draws block pictures at full detail: a cube can wear the part behind it. */
	private static final double TILE_RANGE = 24.0;

	/**
	 * What's behind the point {@code (x, y, z)} looking along {@code (dx, dy, dz)} (from the camera, unit length), for a
	 * cube about {@code size} across: {@code out[0]} the color to draw it (opaque), {@code out[1]} the light to draw it with;
	 * and when the block behind is close enough to show in full detail, {@code out[2]} its tile on the picture sheet (see
	 * {@link BlendTiles}; 0 = none, draw the flat color), {@code out[3]} which side of it (west, east, down, up, north,
	 * south), {@code out[4..6]} where it is, {@code out[7]} the shading of that side (float bits), {@code out[8]} how far
	 * into the block that side is (float bits: 0 or 1 for a full block's sides, 0.5 for the top of a slab), then the game's
	 * smooth lighting at the side's four corners (see {@link #corners}): {@code out[9..12]} how bright (float bits, side
	 * shading included) and {@code out[13..16]} their light.
	 */
	public static void behind(final ClientLevel level, final View view, final double x, final double y, final double z, final double dx, final double dy,
		final double dz, final double size, final int[] out) {
		final long start = System.nanoTime();
		look(level, view, x, y, z, dx, dy, dz, size, out);
		spentNanos += System.nanoTime() - start;
		looks++;
	}

	private static void look(final ClientLevel level, final View view, final double x, final double y, final double z, final double dx, final double dy,
		final double dz, final double size, final int[] out) {
		// the cube's own haze (the game hazes it too, by its distance): the color is set so that what shows is right
		final float ownHaze = view.hazeAt(x - view.x, y - view.y, z - view.z);
		final double cubeDistance = Math.sqrt((x - view.x) * (x - view.x) + (y - view.y) * (y - view.y) + (z - view.z) * (z - view.z));
		final double range = Math.min(RANGE, Math.max(16.0, view.renderDistanceEnd));
		final Vec3 dir = new Vec3(dx, dy, dz);
		Vec3 from = new Vec3(x, y, z);
		boolean backedUp = false;
		out[2] = 0;
		for (int tries = 0; tries <= SEE_THROUGH; tries++) {
			final BlockHitResult hit = level.clip(new ClipContext(from, from.add(dir.scale(range)), ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, CollisionContext.empty()));
			if (hit.getType() == HitResult.Type.MISS) {
				sky(view, dx, dy, dz, ownHaze, out);
				return;
			}
			BlockPos pos = hit.getBlockPos();
			if (!drawn(view, pos)) {
				// out past what the game draws (or not drawn yet): there it shows the sky, or the haze
				sky(view, dx, dy, dz, ownHaze, out);
				return;
			}
			Direction face = hit.getDirection();
			Vec3 at = hit.getLocation();
			if (hit.isInside()) {
				if (!backedUp) {
					// this cube is partly inside a block (feet sunk into the ground while crouching): what shows around it is
					// that block's surface, just in front of it
					backedUp = true;
					from = from.subtract(dir.scale(Math.min(0.75, cubeDistance * 0.9)));
					tries--;
					continue;
				}
				face = Direction.UP;
				at = new Vec3(x, pos.getY() + 1.0, z);
			}
			final BlockState state = level.getBlockState(pos);
			final BlockPos lit = pos.relative(face);
			int light = LightCoordsUtil.pack(level.getBrightness(LightLayer.BLOCK, lit), level.getBrightness(LightLayer.SKY, lit));
			final float shade = level.cardinalLighting().byFace(face);
			final double hx = at.x - view.x;
			final double hy = at.y - view.y;
			final double hz = at.z - view.z;
			final float haze = view.hazeAt(hx, hy, hz);
			final FluidState fluid = level.getFluidState(pos);
			int color;
			if (!fluid.isEmpty() && state.getShape(level, pos).isEmpty()) {
				// water or lava: its own color
				final boolean lava = fluid.is(FluidTags.LAVA);
				color = ARGB.scaleRGB(lava ? 0xFFD25A14 : ARGB.opaque(BiomeColors.getAverageWaterColor(level, pos)), lava ? 1.0F : 0.8F * shade);
				if (lava) {
					light = LightCoordsUtil.FULL_BRIGHT;
				}
			} else {
				// how many texels of that side the cube covers, seen from here: more than one, and it shows their average
				final double distance = Math.sqrt(hx * hx + hy * hy + hz * hz);
				final double texels = size * distance / Math.max(0.05, cubeDistance) * BlockPalette.SIZE;
				final Picture picture = picture(state, pos);
				final int[] mips = mips(picture, pos);
				// how blurred the game draws that side from here: a level of detail for each doubling of texels per pixel
				// (more when it's seen side-on), like the game's own
				final double facing = Math.abs(face.getStepX() * dx + face.getStepY() * dy + face.getStepZ() * dz);
				final double perPixel = view.pixel * distance * BlockPalette.SIZE / Math.max(0.05, facing);
				final int detail = Math.min(view.detailLevels, Math.max(0, (int) Math.round(Math.log(perPixel) / Math.log(2.0))));
				if (out[2] == 0 && distance < TILE_RANGE && texels < 8.0 && detail <= 2 && haze < 0.02F && ownHaze < 0.02F) {
					// close enough to make out the texels: the cube wears that part of the block (glass and leaves included:
					// where they're see-through, so is the cube, and what's really there shows)
					final int side = faceIndex(face);
					final int tile = BlendTiles.tile(picture, mips, side, detail);
					if (tile != 0) {
						out[2] = tile;
						out[3] = side;
						out[4] = pos.getX();
						out[5] = pos.getY();
						out[6] = pos.getZ();
						out[7] = Float.floatToIntBits(shade);
						final int axis = side / 2;
						out[8] = Float.floatToIntBits((float) ((axis == 0 ? at.x : axis == 1 ? at.y : at.z) - (axis == 0 ? pos.getX() : axis == 1 ? pos.getY() : pos.getZ())));
						out[1] = light;
						corners(level, pos, face, shade, out);
					}
				}
				color = texel(mips, pos, face, at, Mips.levelFor(texels));
				if (color == 0) {
					// see-through there (glass, a gap in the leaves): look on past it
					from = at.add(dir.scale(0.02));
					continue;
				}
				color = ARGB.scaleRGB(color, shade);
			}
			out[0] = shown(view, color, haze, ownHaze);
			if (out[2] == 0) {
				out[1] = light;
			}
			return;
		}
		sky(view, dx, dy, dz, ownHaze, out);
	}

	/**
	 * Whether the game draws the blocks there right now: within the render distance (the game's own round-ish test, chunk
	 * by chunk from the camera's), built and faded in.
	 */
	private static boolean drawn(final View view, final BlockPos pos) {
		final Minecraft minecraft = Minecraft.getInstance();
		final int distance = minecraft.options.getEffectiveRenderDistance();
		final long dx = Math.max(0, Math.abs((pos.getX() >> 4) - (Mth.floor(view.x) >> 4)) - 1);
		final long dz = Math.max(0, Math.abs((pos.getZ() >> 4) - (Mth.floor(view.z) >> 4)) - 1);
		if (dx * dx + dz * dz >= (long) distance * distance) {
			return false;
		}
		return minecraft.levelRenderer.isSectionCompiledAndVisible(pos, net.minecraft.util.Util.toMillis(minecraft.options.chunkSectionFadeInTime().get()));
	}

	/**
	 * The sky in a direction, the way the game draws it: a flat disc 16 blocks overhead and 512 across, hazed by how far
	 * away each part of it is (worked out at its middle and its rim and spread between them), with plain haze below its rim.
	 */
	private static void sky(final View view, final double dx, final double dy, final double dz, final float ownHaze, final int[] out) {
		final double flat = Math.sqrt(dx * dx + dz * dz);
		float haze = 1.0F;
		if (dy > 1.0E-6) {
			final double across = 16.0 * flat / dy;
			// the disc is drawn as eight wedges, so the haze spreads to the straight edge between two rim points
			final double wedge = Math.PI / 4.0;
			final double angle = Math.atan2(dz, dx);
			final double within = angle - Math.floor(angle / wedge) * wedge - wedge / 2.0;
			final double toRim = across * Math.cos(within) / (512.0 * Math.cos(wedge / 2.0));
			if (toRim < 1.0) {
				final double spherical = 16.0 * (1.0 - toRim) + Math.sqrt(512.0 * 512.0 + 16.0 * 16.0) * toRim;
				final double cylindrical = 16.0 * (1.0 - toRim) + 512.0 * toRim;
				haze = cylindrical >= view.skyEnd ? 1.0F : (float) ramp(spherical, 0.0, view.skyEnd);
			}
		}
		final int sky = ARGB.colorFromFloat(1.0F, view.skyR, view.skyG, view.skyB);
		out[0] = shown(view, sky, haze, ownHaze);
		if (out[2] == 0) {
			out[1] = LightCoordsUtil.FULL_BRIGHT;
		}
	}

	/**
	 * The color to draw a cube so that it shows as {@code color} hazed by {@code haze}, when the game will haze the cube
	 * itself by {@code ownHaze} on top.
	 */
	private static int shown(final View view, final int color, final float haze, final float ownHaze) {
		final float keep = (1.0F - haze) / Math.max(0.03F, 1.0F - ownHaze);
		final int r = channel(view.fogR, ARGB.red(color), keep);
		final int g = channel(view.fogG, ARGB.green(color), keep);
		final int b = channel(view.fogB, ARGB.blue(color), keep);
		return ARGB.color(255, r, g, b);
	}

	private static int channel(final float fog, final int value, final float keep) {
		final float haze = fog * 255.0F;
		return Mth.clamp(Math.round(haze + (value - haze) * keep), 0, 255);
	}

	private static double ramp(final double value, final double start, final double end) {
		if (value <= start) {
			return 0.0;
		}
		if (value >= end) {
			return 1.0;
		}
		return (value - start) / (end - start);
	}

	/**
	 * The game's smooth lighting at the four corners of one side of a block, worked out the way the game does it for a
	 * full block: each corner is darker the more the blocks around it crowd in, and takes the average light there. Corner
	 * {@code (sa, sb)} (0 or 1 along the side's two axes, in BlockPalette's order) goes to {@code out[9 + sa + 2 sb]} (how
	 * bright, times {@code shade}, float bits) and {@code out[13 + sa + 2 sb]} (its light).
	 */
	private static void corners(final ClientLevel level, final BlockPos pos, final Direction face, final float shade, final int[] out) {
		final long key = pos.asLong() * 6 + face.ordinal();
		final int[] known = LIGHTING.get(key);
		final int now = (int) level.getGameTime();
		if (known != null && now - known[8] < 20 && now >= known[8]) {
			System.arraycopy(known, 0, out, 9, 8);
			return;
		}
		cornersNow(level, pos, face, shade, out);
		final int[] keep = new int[9];
		System.arraycopy(out, 9, keep, 0, 8);
		keep[8] = now;
		LIGHTING.put(key, keep);
	}

	private static void cornersNow(final ClientLevel level, final BlockPos pos, final Direction face, final float shade, final int[] out) {
		final int axis = face.getAxis().ordinal();
		final int a = axis == 0 ? 1 : 0;
		final int b = axis == 2 ? 1 : 2;
		final BlockPos base = pos.relative(face);
		final int centerLight = lightAt(level, base);
		final float centerShade = crowding(level, base);
		final int[] step = new int[3];
		for (int sb = 0; sb < 2; sb++) {
			for (int sa = 0; sa < 2; sa++) {
				step[0] = step[1] = step[2] = 0;
				step[a] = sa == 0 ? -1 : 1;
				final BlockPos edgeA = base.offset(step[0], step[1], step[2]);
				step[a] = 0;
				step[b] = sb == 0 ? -1 : 1;
				final BlockPos edgeB = base.offset(step[0], step[1], step[2]);
				final float shadeA = crowding(level, edgeA);
				final float shadeB = crowding(level, edgeB);
				final int lightA = lightAt(level, edgeA);
				final int lightB = lightAt(level, edgeB);
				final boolean openA = level.getBlockState(edgeA.relative(face)).isLightPermeable();
				final boolean openB = level.getBlockState(edgeB.relative(face)).isLightPermeable();
				final float shadeAB;
				final int lightAB;
				if (!openA && !openB) {
					shadeAB = shadeA;
					lightAB = lightA;
				} else {
					final BlockPos corner = edgeA.offset(step[0], step[1], step[2]);
					shadeAB = crowding(level, corner);
					lightAB = lightAt(level, corner);
				}
				out[9 + sa + 2 * sb] = Float.floatToIntBits((shadeA + shadeB + shadeAB + centerShade) * 0.25F * shade);
				out[13 + sa + 2 * sb] = LightCoordsUtil.smoothBlend(lightA, lightB, lightAB, centerLight);
			}
		}
	}

	private static int lightAt(final ClientLevel level, final BlockPos pos) {
		return LightCoordsUtil.getLightCoords(LightCoordsUtil.BrightnessGetter.DEFAULT, level, level.getBlockState(pos), pos);
	}

	private static float crowding(final ClientLevel level, final BlockPos pos) {
		return level.getBlockState(pos).getShadeBrightness(level, pos);
	}

	/** Which picture the block at that spot shows. */
	private static Picture picture(final BlockState state, final BlockPos pos) {
		final Picture known = SPOTS.get(pos.asLong());
		if (known != null && known.state() == state) {
			return known;
		}
		final java.util.List<net.minecraft.client.renderer.block.dispatch.BlockStateModelPart> parts = BlockPalette.partsAt(state, pos);
		final Picture picture = new Picture(state, parts.isEmpty() ? null : parts.getFirst());
		SPOTS.put(pos.asLong(), picture);
		return picture;
	}

	/** A block picture's sides at every level of detail (see {@link Mips}). */
	private static int[] mips(final Picture picture, final BlockPos pos) {
		synchronized (PALETTES) {
			return PALETTES.computeIfAbsent(picture, p -> Mips.of(BlockPalette.colors(p.state(), pos, BlockPalette.partsAt(p.state(), pos))));
		}
	}

	/** The texel of a block's side at a point on it, at a level of detail (0 = see-through there). */
	private static int texel(final int[] palette, final BlockPos pos, final Direction face, final Vec3 at, final int mip) {
		final int side = faceIndex(face);
		final int axis = side / 2;
		final double[] local = {at.x - pos.getX(), at.y - pos.getY(), at.z - pos.getZ()};
		final int a = axis == 0 ? 1 : 0;
		final int b = axis == 2 ? 1 : 2;
		return Mips.get(palette, side, mip, local[a], local[b]);
	}

	private static int faceIndex(final Direction face) {
		for (int i = 0; i < FACE_ORDER.length; i++) {
			if (FACE_ORDER[i] == face) {
				return i;
			}
		}
		return 3;
	}

	/**
	 * One pixel of a block's side, where a point is on it (a and b, 0 to 1 across the side, read the way the chameleon reads
	 * them: across x then z on the top, across x then up the south side), with its biome's tint; 0 where it's see-through.
	 * For a nanite sheep's wool (see SheepWool).
	 */
	public static int pixel(final BlockState state, final BlockPos pos, final Direction face, final double a, final double b) {
		return Mips.get(mips(picture(state, pos), pos), faceIndex(face), 0, a, b);
	}

	/** Forget the block pictures (a resource reload can change them). */
	public static void clear() {
		synchronized (PALETTES) {
			PALETTES.clear();
		}
		SPOTS.clear();
		LIGHTING.clear();
	}

	/** Colors worked out so far and the average time each took (microseconds), then starts counting again. */
	public static String stats() {
		final String text = String.format("%d colors worked out, %.1f microseconds each", looks, looks == 0 ? 0.0 : spentNanos / 1000.0 / looks);
		looks = 0;
		spentNanos = 0;
		return text;
	}

	/**
	 * A block's six sides at five levels of detail, like the game's own: 16 by 16 texels, then 8 by 8 (each the average of
	 * four), down to one color for the whole side. A texel is see-through (0) when most of what it covers is.
	 */
	static final class Mips {
		private Mips() {
		}

		static final int LEVELS = 5;
		/** Where each level starts within a side, and how much room a side takes. */
		private static final int[] OFFSET = {0, 256, 320, 336, 340};
		static final int PER_SIDE = 341;

		static int levelFor(final double texels) {
			if (texels < 2.0) {
				return 0;
			}
			return Math.min(LEVELS - 1, (int) Math.floor(Math.log(texels) / Math.log(2.0)));
		}

		static int[] of(final int[] sides) {
			final int full = BlockPalette.SIZE;
			final int[] out = new int[6 * PER_SIDE];
			for (int side = 0; side < 6; side++) {
				System.arraycopy(sides, side * full * full, out, side * PER_SIDE, full * full);
				for (int level = 1; level < LEVELS; level++) {
					final int width = full >> level;
					final int below = full >> (level - 1);
					for (int row = 0; row < width; row++) {
						for (int column = 0; column < width; column++) {
							int r = 0, g = 0, b = 0, count = 0;
							for (int k = 0; k < 4; k++) {
								final int c = out[side * PER_SIDE + OFFSET[level - 1] + (row * 2 + k / 2) * below + column * 2 + k % 2];
								if (c != 0) {
									r += ARGB.red(c);
									g += ARGB.green(c);
									b += ARGB.blue(c);
									count++;
								}
							}
							out[side * PER_SIDE + OFFSET[level] + row * width + column] = count >= 2 ? ARGB.color(255, r / count, g / count, b / count) : 0;
						}
					}
				}
			}
			return out;
		}

		/** Texel {@code index} (row by row) of one side at a level of detail. */
		static int at(final int[] mips, final int side, final int level, final int index) {
			return mips[side * PER_SIDE + OFFSET[level] + index];
		}

		/** The texel at {@code (a, b)} (0 to 1 across the side) at a level of detail. */
		static int get(final int[] mips, final int side, final int level, final double a, final double b) {
			final int width = BlockPalette.SIZE >> level;
			final int ia = Mth.clamp((int) (a * width), 0, width - 1);
			final int ib = Mth.clamp((int) (b * width), 0, width - 1);
			return mips[side * PER_SIDE + OFFSET[level] + ib * width + ia];
		}
	}
}
