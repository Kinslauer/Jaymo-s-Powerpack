package com.jaymospowers.client;

import com.jaymospowers.client.hud.HudBars;
import com.jaymospowers.core.HudBar;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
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
 * Sent a long way off onto land that hasn't arrived, they hang where they were put until it does: they don't fall through
 * the nothing that is there so far.
 * Otherwise only horizontal speed is held back (chunks are whole columns); momentum is kept, so flight resumes at full speed.
 * While they're held back, a thin bar under the crosshair (HudBars' hold) fills as the land ahead of them comes in, so a
 * wait reads as a wait and not as lag (Andy's fast flight picks, 2026-12-27).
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

	/** held to less than this share of the speed they asked for counts as held back */
	static final double HELD_SHARE = 0.9;
	/** held this many ticks before the bar shows, so a hitch of a moment doesn't flash it */
	static final int SHOW_AFTER = 6;
	/** moving freely this many ticks before the bar's wait starts over: land comes in by fits and starts */
	static final int FORGET_AFTER = 10;
	/** the bar looks at least this many blocks ahead, however slow they were going */
	static final double BAR_REACH = 64;
	private static final String BAR = "terrain_ahead";

	/** how much of the land ahead is ready, when this tick's move was held back; else below 0 */
	private static float share = -1;
	private static int heldTicks, freeTicks;

	private TerrainAhead() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(mc -> tick());
	}

	/** shows the bar while the moves are held back; it goes by itself a moment after the last time it's shown */
	private static void tick() {
		if (share < 0) {
			if (++freeTicks >= FORGET_AFTER) {
				heldTicks = 0;
			}
			return;
		}
		freeTicks = 0;
		if (++heldTicks >= SHOW_AFTER) {
			HudBars.show(BAR, HudBar.style(HudBar.HOLD, HudBar.GREY, 0, false), share, null, null);
		}
		share = -1;
	}

	/** how much of the land ahead along {@code dx, dz} is ready: the way they're going, and a chunk to each side of it */
	private static float share(Minecraft mc, ClientLevel level, Entity entity, double dx, double dz, int y, double reach) {
		int in = 0;
		int all = 0;
		for (double d = 16; d <= reach; d += 16) {
			for (int side = -16; side <= 16; side += 16) {
				double x = entity.getX() + dx * d - dz * side;
				double z = entity.getZ() + dz * d + dx * side;
				all++;
				// (only what they're looking along is sure to be drawn soon; land to the sides counts once it's here)
				if (side == 0 ? ready(mc, level, x, y, z) : arrived(level, Mth.floor(x) >> 4, Mth.floor(z) >> 4)) {
					in++;
				}
			}
		}
		return all == 0 ? 0 : (float) in / all;
	}

	/** how much of the land round where they were put has arrived: their own chunk and the two beyond it each way */
	private static float around(ClientLevel level, Entity entity) {
		int in = 0;
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				if (arrived(level, entity.chunkPosition().x() + dx, entity.chunkPosition().z() + dz)) {
					in++;
				}
			}
		}
		return in / 25.0F;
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
		if (level == null || mc.player.isSpectator()) {
			return delta;
		}
		AABB box = entity.getBoundingBox();
		boolean here = arrived(level, box);
		if (!here) {
			// (the server takes no step of theirs until their land is made; the fall doesn't gather speed meanwhile)
			Vec3 going = entity.getDeltaMovement();
			entity.setDeltaMovement(going.x, 0, going.z);
			entity.fallDistance = 0;
			share = around(level, entity);
			return Vec3.ZERO;
		}
		if (speed < 1.0E-4) {
			return delta;
		}
		// no further than the chunks the server will send (its view distance) or the client keeps (its render distance)
		double loaded = (mc.options.getEffectiveRenderDistance() - 1) * 16.0;
		double dx = delta.x / speed;
		double dz = delta.z / speed;
		int y = Mth.clamp(Mth.floor(entity.getY()), level.getMinY(), level.getMaxY());
		if (!arrived(level, box.expandTowards(delta.x, 0, delta.z))) {
			if (mc.levelRenderer != null) {
				share = share(mc, level, entity, dx, dz, y, Math.min(BAR_REACH, loaded));
			}
			return new Vec3(0, delta.y, 0);
		}
		if (speed <= FREE_SPEED || mc.levelRenderer == null || level.dimension() == com.jaymospowers.power.zfighter.SpaceFlight.DEEP_SPACE) {
			return delta;
		}
		double reach = Math.min(speed * LEAD_TICKS, loaded);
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
		if (scale < HELD_SHARE) {
			share = share(mc, level, entity, dx, dz, y, Math.min(Math.max(BAR_REACH, reach), loaded));
		}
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
