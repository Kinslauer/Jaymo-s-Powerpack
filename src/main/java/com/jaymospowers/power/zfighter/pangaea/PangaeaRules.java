package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.compat.Stacked;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.Spot;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Each piece of the joined land keeps its own world's rules (Andy's pick: "felt as you cross"): what asks which world somebody is
 * in, for their weight or the heat, asks here first. A rule comes on over the first {@link #EASE} blocks past a seam, so nobody
 * drops out of the air at a border.
 */
public final class PangaeaRules {
	private static final double EASE = 14.0;

	private PangaeaRules() {
	}

	/** The world whose piece somebody is on, and how much of its rules they feel (0 to 1). */
	public record Piece(ResourceKey<Level> world, double strength) {
	}

	/** Whose piece {@code entity} is on or over; null off the joined land, at sea, and on ground that was kept. */
	public static @Nullable Piece under(Entity entity) {
		PangaeaLand land = Pangaea.land(entity.level());
		Spot spot = spot(entity);
		PangaeaSource source = spot == null || spot.world() == World.FELL ? null : land.source(spot.world());
		return source == null ? null : new Piece(source.realm, Math.min(1.0, Math.min(spot.seam(), spot.shore()) / EASE));
	}

	/** The Far Shore's world whose piece {@code entity} is on, or null: its beasts came down with it ({@code farshore.life.ShoreLife}). */
	public static @Nullable ShoreWorld shore(Entity entity) {
		Spot spot = spot(entity);
		return spot == null ? null : spot.world().shore();
	}

	/** Whether (x, z) of {@code level} is well in on a piece of {@code world}. */
	public static boolean shore(Level level, int x, int z, ShoreWorld world) {
		PangaeaLand land = Pangaea.land(level);
		Spot spot = land == null ? null : land.spot(x, z);
		return spot != null && spot.world().shore() == world && spot.seam() > EASE && spot.shore() > EASE;
	}

	/** What lies under {@code entity} on the joined land; null off it, at sea, and on ground that was kept. */
	static @Nullable Spot spot(Entity entity) {
		PangaeaLand land = Pangaea.land(entity.level());
		if (land == null) {
			return null;
		}
		ChunkPos chunk = entity.chunkPosition();
		PangaeaJoined joined = PangaeaJoined.now();
		if (entity.level().dimension() == Level.OVERWORLD && (joined == null || !joined.remade(chunk.pack()))) {
			return null;
		}
		Spot spot = land.spot(entity.getBlockX(), entity.getBlockZ());
		return spot.land() ? spot : null;
	}

	/**
	 * Whether a way down to the Nether at {@code pos} is shut: the lands have joined, and it stands on the Overworld's own ground. Only where the Nether
	 * lay under the Overworld in one world: where it's a place of its own, so is whatever somebody built there, and the way stays open. */
	public static boolean closed(ServerLevel level, BlockPos pos) {
		return level.dimension() == Level.OVERWORLD && PangaeaJoined.now() != null && Stacked.joined(level.getServer(), Level.NETHER) && Stacked.at(level, pos, Level.OVERWORLD);
	}

	/** Whether {@code entity} stands on a piece of {@code world}, well in from its edge. */
	public static boolean on(Entity entity, ResourceKey<Level> world) {
		Piece piece = under(entity);
		return piece != null && piece.world() == world && piece.strength() >= 1.0;
	}
}
