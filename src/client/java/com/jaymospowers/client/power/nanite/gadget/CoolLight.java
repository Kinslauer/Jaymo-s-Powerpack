package com.jaymospowers.client.power.nanite.gadget;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.gadget.Gadgets;
import com.jaymospowers.power.nanite.gadget.GlowNanitesBlock;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The light of Glow Nanites is a cool white, like an LED, where a torch's is warm, like an old bulb. The game has one
 * color for all block light (warm, most of all halfway out from a light), so this works out how far each patch's own
 * light reaches (the way the game spreads light: through air and glass, around corners, one level less a block) and,
 * over the faces of the blocks it reaches, turns the warm light already there into cool light: a little less red, more
 * blue, the most where the game's warmth is strongest. Only where the nanites' light is what lights the face (not a
 * torch's brighter light, not daylight); not with a shader pack on (they light the world their own way).
 */
public final class CoolLight {
	private CoolLight() {
	}

	/** How far from you patches are looked for, and their light drawn (blocks). */
	private static final int RANGE = 40;
	/** How often the patches around you are looked for again and their light worked out (ticks). */
	private static final int REFRESH = 20;
	/** The game's warm block light tint (the overworld's), and the nanites' cool one in its place. */
	private static final float[] WARM = {1.0F, 0.847F, 0.549F};
	private static final float[] COOL = {0.86F, 0.91F, 1.0F};
	/** How far the warm light is turned toward the cool (1 would be all the way). */
	private static final float STRENGTH = 0.82F;

	/** A lit face: the block's position, which side, and at each corner the nanites' light, the game's block and sky light. */
	private record Face(int x, int y, int z, Direction side, float[] nanite, float[] block, float[] sky) {
	}

	private static final List<Face> FACES = new ArrayList<>();
	/** On unless switched off (a test compares the light with and without it). */
	public static volatile boolean enabled = true;
	private static int ticks;
	private static boolean broken;
	/** The patches found last time, and how many times since they were found the same. */
	private static Long2ByteOpenHashMap lastSources = new Long2ByteOpenHashMap();
	private static int unchanged;
	private static RenderType type;

	/** The tint is drawn as (what's already there) × 2 × color: 0.5 changes nothing; nothing written to depth. */
	private static RenderType type() {
		if (type == null) {
			final RenderPipeline pipeline = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
				.withLocation(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "pipeline/cool_light"))
				.withVertexShader(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "core/cool_light"))
				.withFragmentShader(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "core/cool_light"))
				.withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
				.withPrimitiveTopology(PrimitiveTopology.QUADS)
				// (the game's depth runs backwards: nearer is greater)
				.withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
				.withColorTargetState(new ColorTargetState(new BlendFunction(BlendFactor.DST_COLOR, BlendFactor.SRC_COLOR)))
				.build();
			type = RenderType.create("jaymosnanites_cool_light", RenderSetup.builder(pipeline).createRenderSetup());
		}
		return type;
	}

	/** Once a tick: every so often, find the lit patches around you and work out where their light reaches. */
	public static void tick(final Minecraft minecraft) {
		if (minecraft.level == null || minecraft.player == null || broken) {
			return;
		}
		if (++ticks % REFRESH != 1) {
			return;
		}
		try {
			rebuild(minecraft.level, minecraft.player.blockPosition());
		} catch (RuntimeException failure) {
			broken = true;
			NaniteBody.LOG.warn("Glow Nanites' cool light is off: {}", failure.toString());
			synchronized (FACES) {
				FACES.clear();
			}
		}
	}

	/** The faces of the block here and the tint at their corners, now (for tests). */
	public static String describe(final int x, final int y, final int z) {
		final Minecraft minecraft = Minecraft.getInstance();
		final float day = minecraft.level == null ? 1.0F : 1.0F - minecraft.level.getSkyDarken() / 12.0F;
		final StringBuilder out = new StringBuilder();
		synchronized (FACES) {
			for (Face face : FACES) {
				if (face.x == x && face.y == y && face.z == z) {
					out.append(face.side).append(':');
					for (int c = 0; c < 4; c++) {
						out.append(String.format(java.util.Locale.ROOT, " [n%.1f b%.1f s%.1f -> %06X]", face.nanite[c], face.block[c], face.sky[c],
							tint(face.nanite[c], face.block[c], face.sky[c], day) & 0xFFFFFF));
					}
					out.append("; ");
				}
			}
		}
		return out.length() == 0 ? "none" : out.toString() + "day " + day;
	}

	/** How many faces are tinted now (for tests). */
	public static int faceCount() {
		synchronized (FACES) {
			return FACES.size();
		}
	}

	/** Gone with the world. */
	public static void clear() {
		synchronized (FACES) {
			FACES.clear();
		}
		lastSources = new Long2ByteOpenHashMap();
	}

	/** The lit Glow Nanites near here, as packed positions with their light level. */
	private static Long2ByteOpenHashMap sources(final ClientLevel level, final BlockPos around) {
		final Long2ByteOpenHashMap found = new Long2ByteOpenHashMap();
		final int cx0 = (around.getX() - RANGE) >> 4;
		final int cx1 = (around.getX() + RANGE) >> 4;
		final int cz0 = (around.getZ() - RANGE) >> 4;
		final int cz1 = (around.getZ() + RANGE) >> 4;
		final int sy0 = Math.max(level.getMinSectionY(), (around.getY() - RANGE) >> 4);
		final int sy1 = Math.min(level.getMaxSectionY(), (around.getY() + RANGE) >> 4);
		for (int cx = cx0; cx <= cx1; cx++) {
			for (int cz = cz0; cz <= cz1; cz++) {
				final LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
				if (chunk == null) {
					continue;
				}
				for (int sy = sy0; sy <= sy1; sy++) {
					final LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(sy));
					if (section.hasOnlyAir() || !section.maybeHas(state -> state.is(Gadgets.GLOW_NANITES_BLOCK))) {
						continue;
					}
					for (int y = 0; y < 16; y++) {
						for (int z = 0; z < 16; z++) {
							for (int x = 0; x < 16; x++) {
								final BlockState state = section.getBlockState(x, y, z);
								final int light = state.is(Gadgets.GLOW_NANITES_BLOCK) ? GlowNanitesBlock.light(state) : 0;
								if (light > 0) {
									found.put(BlockPos.asLong((cx << 4) + x, (sy << 4) + y, (cz << 4) + z), (byte) light);
								}
							}
						}
					}
				}
			}
		}
		return found;
	}

	/**
	 * Spreads each patch's light the way the game does (through anything that lets light through, a level less each
	 * block, more through water and the like), keeping the brightest, then finds the solid faces it reaches.
	 */
	private static void rebuild(final ClientLevel level, final BlockPos around) {
		final Long2ByteOpenHashMap sources = sources(level, around);
		// the light only needs working out again when the patches change, or every few seconds (for what's been built round them)
		if (sources.equals(lastSources) && ++unchanged % 3 != 0) {
			return;
		}
		lastSources = sources;
		unchanged = 0;
		final List<Face> faces = new ArrayList<>();
		if (!sources.isEmpty()) {
			final Long2ByteOpenHashMap field = new Long2ByteOpenHashMap();
			final LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
			final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			for (Long2ByteOpenHashMap.Entry source : sources.long2ByteEntrySet()) {
				if ((int) field.get(source.getLongKey()) < source.getByteValue()) {
					field.put(source.getLongKey(), source.getByteValue());
					queue.enqueue(source.getLongKey());
				}
			}
			final LongOpenHashSet solid = new LongOpenHashSet();
			while (!queue.isEmpty()) {
				final long cell = queue.dequeueLong();
				final int light = field.get(cell);
				if (light <= 1) {
					continue;
				}
				for (Direction dir : Direction.values()) {
					final long next = BlockPos.offset(cell, dir);
					at.set(next);
					if (!level.isLoaded(at)) {
						continue;
					}
					final BlockState state = level.getBlockState(at);
					if (state.isSolidRender()) {
						solid.add(next);
						continue;
					}
					final int dampening = state.getLightDampening();
					if (dampening >= 15) {
						continue;
					}
					final int nextLight = light - Math.max(1, dampening);
					if (nextLight > field.get(next)) {
						field.put(next, (byte) nextLight);
						queue.enqueue(next);
					}
				}
			}
			// each lit side of each solid block next to the light
			for (long block : solid) {
				final int bx = BlockPos.getX(block);
				final int by = BlockPos.getY(block);
				final int bz = BlockPos.getZ(block);
				for (Direction side : Direction.values()) {
					final long front = BlockPos.offset(block, side);
					if (field.get(front) <= 0) {
						continue;
					}
					faces.add(face(level, field, bx, by, bz, side));
				}
			}
		}
		synchronized (FACES) {
			FACES.clear();
			FACES.addAll(faces);
		}
	}

	/** Corners of each side (offsets in the block, 0 or 1, counter-clockwise seen from outside) and the two ways along it. */
	private static Face face(final ClientLevel level, final Long2ByteOpenHashMap field, final int bx, final int by, final int bz, final Direction side) {
		final float[] nanite = new float[4];
		final float[] block = new float[4];
		final float[] sky = new float[4];
		final Direction[] along = along(side);
		final BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();
		for (int corner = 0; corner < 4; corner++) {
			// the four cells in front of the face that touch this corner, like the game's smooth lighting
			final int su = corner == 1 || corner == 2 ? 1 : -1;
			final int sv = corner >= 2 ? 1 : -1;
			float n = 0.0F;
			float b = 0.0F;
			float s = 0.0F;
			int count = 0;
			for (int k = 0; k < 4; k++) {
				final int du = (k & 1) != 0 ? su : 0;
				final int dv = (k & 2) != 0 ? sv : 0;
				cell.set(bx + side.getStepX() + along[0].getStepX() * du + along[1].getStepX() * dv,
					by + side.getStepY() + along[0].getStepY() * du + along[1].getStepY() * dv,
					bz + side.getStepZ() + along[0].getStepZ() * du + along[1].getStepZ() * dv);
				if (k > 0 && level.getBlockState(cell).isSolidRender()) {
					continue;
				}
				n += field.get(cell.asLong());
				b += level.getBrightness(LightLayer.BLOCK, cell);
				s += level.getBrightness(LightLayer.SKY, cell);
				count++;
			}
			nanite[corner] = n / count;
			block[corner] = b / count;
			sky[corner] = s / count;
		}
		return new Face(bx, by, bz, side, nanite, block, sky);
	}

	/** Two directions along a side (u, v), so that the corners (-u-v, +u-v, +u+v, -u+v) go round it facing out. */
	private static Direction[] along(final Direction side) {
		return switch (side) {
			case DOWN -> new Direction[] {Direction.EAST, Direction.SOUTH};
			case UP -> new Direction[] {Direction.EAST, Direction.NORTH};
			case NORTH -> new Direction[] {Direction.WEST, Direction.UP};
			case SOUTH -> new Direction[] {Direction.EAST, Direction.UP};
			case WEST -> new Direction[] {Direction.SOUTH, Direction.UP};
			case EAST -> new Direction[] {Direction.NORTH, Direction.UP};
		};
	}

	/** The game's curve from a light level to how bright it looks. */
	private static float brightness(final float level) {
		final float l = Mth.clamp(level / 15.0F, 0.0F, 1.0F);
		return l / (4.0F - 3.0F * l);
	}

	/** Draws the tint (in the world, with the other see-through things). */
	public static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || broken || !enabled || ShaderCheck.shadersOn()) {
			return;
		}
		final List<Face> faces;
		synchronized (FACES) {
			if (FACES.isEmpty()) {
				return;
			}
			faces = new ArrayList<>(FACES);
		}
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		// how much daylight there is now (1 by day, a little at night)
		final float day = 1.0F - minecraft.level.getSkyDarken() / 12.0F;
		final PoseStack poseStack = context.poseStack();
		try {
			context.submitNodeCollector().submitCustomGeometry(poseStack, type(), (pose, buffer) -> {
				final Matrix4f m = pose.pose();
				final float[] p = new float[3];
				for (Face face : faces) {
					final double dx = face.x + 0.5 - eye.x;
					final double dy = face.y + 0.5 - eye.y;
					final double dz = face.z + 0.5 - eye.z;
					if (dx * dx + dy * dy + dz * dz > RANGE * RANGE) {
						continue;
					}
					final Direction[] along = along(face.side);
					for (int corner = 0; corner < 4; corner++) {
						corner(face, along, corner, eye, p);
						final int color = tint(face.nanite[corner], face.block[corner], face.sky[corner], day);
						buffer.addVertex(m, p[0], p[1], p[2]).setColor(color);
					}
				}
			});
		} catch (RuntimeException failure) {
			broken = true;
			NaniteBody.LOG.warn("Glow Nanites' cool light is off: {}", failure.toString());
		}
	}

	/** A corner of a face, just off the face (camera-relative). */
	private static void corner(final Face face, final Direction[] along, final int corner, final Vec3 eye, final float[] out) {
		final int su = corner == 1 || corner == 2 ? 1 : 0;
		final int sv = corner >= 2 ? 1 : 0;
		// the face's own plane: the block's side, nudged a hair out
		double x = face.x + (face.side.getStepX() > 0 ? 1.0 : 0.0) + face.side.getStepX() * 0.002;
		double y = face.y + (face.side.getStepY() > 0 ? 1.0 : 0.0) + face.side.getStepY() * 0.002;
		double z = face.z + (face.side.getStepZ() > 0 ? 1.0 : 0.0) + face.side.getStepZ() * 0.002;
		final Direction u = along[0];
		final Direction v = along[1];
		// along u and v: from the face's low edge (0) to its high edge (1), whichever way u and v point
		x += axisOffset(u.getStepX(), su) + axisOffset(v.getStepX(), sv);
		y += axisOffset(u.getStepY(), su) + axisOffset(v.getStepY(), sv);
		z += axisOffset(u.getStepZ(), su) + axisOffset(v.getStepZ(), sv);
		out[0] = (float) (x - eye.x);
		out[1] = (float) (y - eye.y);
		out[2] = (float) (z - eye.z);
	}

	/** Along one axis: where a corner sits (0 or 1 in the block), going s steps the way step points. */
	private static double axisOffset(final int step, final int s) {
		if (step == 0) {
			return 0.0;
		}
		return step > 0 ? s : 1 - s;
	}

	/**
	 * The tint at a corner: how warm the game's light is there at that level, and how cool the nanites' would be; the
	 * nanites' share (none where something else's light is brighter); and less where daylight is what lights it.
	 */
	private static int tint(final float nanite, final float block, final float sky, final float day) {
		if (nanite <= 0.0F || block <= 0.0F) {
			return 0xFF808080;
		}
		final float share = Mth.clamp(1.0F - (block - nanite) / 3.0F, 0.0F, 1.0F);
		final float blockBright = brightness(block);
		final float skyBright = brightness(sky) * day;
		final float weight = STRENGTH * share * blockBright / (blockBright + skyBright + 0.02F);
		final float l = Mth.clamp(block / 15.0F, 0.0F, 1.0F);
		final float white = 0.9F * (2.0F * l - 1.0F) * (2.0F * l - 1.0F);
		int rgb = 0;
		for (int c = 0; c < 3; c++) {
			final float warm = Mth.lerp(white, WARM[c], 1.0F);
			final float cool = Mth.lerp(white, COOL[c], 1.0F);
			final float factor = Mth.clamp(1.0F + weight * (cool / warm - 1.0F), 0.5F, 1.95F);
			rgb = (rgb << 8) | Mth.clamp(Math.round(factor * 0.5F * 255.0F), 0, 255);
		}
		return 0xFF000000 | rgb;
	}
}
