package com.jaymospowers.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Fast flight (Wind, Z Fighter, Xenoform, elytra, a ridden mount, anything) never outruns the terrain. Each move of
 * the player, or of what they ride, looks a second ahead along the way they're going; if the ground there hasn't
 * arrived from the server or hasn't been drawn yet, they slow to a speed that reaches it no sooner than it's ready, and
 * pick up again as it loads. Without this they flew into chunks the game hadn't shown and stuck on invisible blocks.
 * Land that hasn't arrived at all is never entered: they wait at its edge. The server takes no moves onto it either
 * ({@code LandUnder}), so going on would only throw them back.
 * Only horizontal speed is held back (chunks are whole columns); momentum is kept, so flight resumes at full speed.
 * Applied from {@code TerrainAheadMixin}.
 */
public final class TerrainAhead {
	/** below this many blocks a tick (14 blocks a second; sprinting is 5.6) nothing is checked */
	static final double FREE_SPEED = 0.7;
	/** never slowed below this many blocks a tick over land that has arrived, drawn or not */
	static final double MIN_SPEED = 0.45;
	/** how many ticks ahead the terrain must be ready */
	static final double LEAD_TICKS = 20;
	/** spacing of the look-ahead checks, in blocks */
	static final double STEP = 8;
	/** blocks round the player that have to have arrived too (as the server's own check, LandUnder) */
	static final double MARGIN = 1;

	private TerrainAhead() {
	}

	/** {@code delta} cut down to what the terrain ahead allows; {@code entity}'s own momentum is left as it was */
	public static Vec3 limit(Entity entity, MoverType type, Vec3 delta) {
		if (type != MoverType.SELF) {
			return delta;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || entity != mc.player.getRootVehicle() || !entity.isLocalInstanceAuthoritative()) {
			return delta;
		}
		ClientLevel level = mc.level;
		double speed = delta.horizontalDistance();
		if (level == null || speed < 1.0E-4 || mc.player.isSpectator()) {
			return delta;
		}
		AABB box = entity.getBoundingBox();
		if (!arrived(level, box.expandTowards(delta.x, 0, delta.z)) && arrived(level, box)) {
			return new Vec3(0, delta.y, 0);
		}
		if (speed <= FREE_SPEED || mc.levelRenderer == null) {
			return delta;
		}
		// no further than the chunks the server will send (its view distance) or the client keeps (its render distance)
		double loaded = (mc.options.getEffectiveRenderDistance() - 1) * 16.0;
		double reach = Math.min(speed * LEAD_TICKS, loaded);
		double dx = delta.x / speed;
		double dz = delta.z / speed;
		int y = Mth.clamp(Mth.floor(entity.getY()), level.getMinY(), level.getMaxY());
		double ready = reach;
		for (double d = 0; d <= reach; d += STEP) {
			if (!ready(mc, level, entity.getX() + dx * d, y, entity.getZ() + dz * d)) {
				ready = d;
				break;
			}
		}
		double allowed = Math.max(MIN_SPEED, ready / LEAD_TICKS);
		if (speed <= allowed) {
			return delta;
		}
		double scale = allowed / speed;
		return new Vec3(delta.x * scale, delta.y, delta.z * scale);
	}

	/** the chunk column there has arrived and the section at that height has been built for drawing */
	private static boolean ready(Minecraft mc, ClientLevel level, double x, int y, double z) {
		int bx = Mth.floor(x);
		int bz = Mth.floor(z);
		return arrived(level, bx >> 4, bz >> 4) && mc.levelRenderer.isSectionCompiledAndVisible(new BlockPos(bx, y, bz), 0L);
	}

	/** every chunk that {@code box}, or {@link #MARGIN} round it, touches has arrived */
	private static boolean arrived(ClientLevel level, AABB box) {
		int maxX = Mth.floor(box.maxX + MARGIN) >> 4;
		int maxZ = Mth.floor(box.maxZ + MARGIN) >> 4;
		for (int cx = Mth.floor(box.minX - MARGIN) >> 4; cx <= maxX; cx++) {
			for (int cz = Mth.floor(box.minZ - MARGIN) >> 4; cz <= maxZ; cz++) {
				if (!arrived(level, cx, cz)) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * The server has sent this chunk. {@code level.hasChunk} is no help: on the client it's always true. Nor is a chunk
	 * Bobby keeps on the player's own disk to show past the server's distance: the server may not have it ready.
	 */
	private static boolean arrived(ClientLevel level, int cx, int cz) {
		LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
		return chunk != null && (chunk.getClass() == LevelChunk.class || !chunk.getClass().getName().startsWith("de.johni0702.minecraft.bobby."));
	}
}
