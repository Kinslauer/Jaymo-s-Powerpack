package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jspecify.annotations.Nullable;

/**
 * Realms seated in the wrong room before rooms were read ({@link Rooms}) move their court to the right one (Andy's pick r5,
 * 2026-12-22): the next time each realm's seat is loaded, its building is read again, and if its throne isn't in the room
 * court is held in now ({@link Seats#court}), the stair throne and banner we put in go, and the throne, hall, gate and posts
 * and a panic room are set in the right room ({@link Seats#keep}). Each realm once; and again whenever someone marks a room
 * of its building with the Room Marker ({@link #building}). A panic room dug before stays where it was, empty.
 */
final class Reseats {
	/** The realms already looked at (by id), kept on the Overworld. */
	static final AttachmentType<List<Integer>> DONE = AttachmentRegistry.create(JaymosKingdoms.id("room_reseats"),
		builder -> builder.persistent(Codec.INT.listOf()));
	/** How often one realm is looked at (ticks). */
	static final int EVERY = 100;

	private Reseats() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Reseats::tick);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		List<Integer> done = level.getAttachedOrElse(DONE, List.of());
		for (Faction f : Factions.all(server)) {
			if (done.contains(f.id())) {
				continue;
			}
			Castle.Keep keep = Factions.keep(server, f.id());
			BoundingBox box = keep == null || f.fallen() ? null : building(server, f.id(), keep);
			if (box != null && !Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ())) {
				// (not loaded: looked at when it is)
				continue;
			}
			if (box != null) {
				reseat(level, f, keep, box);
			}
			List<Integer> more = new ArrayList<>(done);
			more.add(f.id());
			level.setAttached(DONE, List.copyOf(more));
			// (one realm a time)
			return;
		}
	}

	/** The building faction {@code id}'s throne stands in: the smallest of its guarded buildings that holds it; null if none does. */
	static @Nullable BoundingBox building(MinecraftServer server, int id, Castle.Keep keep) {
		Holds.Hold hold = Holds.get(server, id);
		if (hold == null) {
			return null;
		}
		return hold.guarded().stream().filter(b -> b.inflatedBy(1).isInside(keep.throne()))
			.min(Comparator.comparingLong(b -> (long)b.getXSpan() * b.getYSpan() * b.getZSpan())).orElse(null);
	}

	/** Someone marked a room in {@code box}: any realm seated in that building moves its court if it's in the wrong room now. */
	static void building(ServerLevel level, BoundingBox box) {
		MinecraftServer server = level.getServer();
		// (its rooms are read again for the night too: a bedchamber or barracks may have been marked)
		NightRest.forgetAll();
		if (level != Factions.level(server)) {
			return;
		}
		for (Faction f : Factions.all(server)) {
			Castle.Keep keep = Factions.keep(server, f.id());
			if (keep == null || f.fallen()) {
				continue;
			}
			BoundingBox b = building(server, f.id(), keep);
			if (b != null && b.intersects(box)) {
				reseat(level, f, keep, b);
			}
		}
	}

	/** Faction {@code f}'s court moves to where it's held in {@code box} now, if it isn't there; true if it moved. */
	static boolean reseat(ServerLevel level, Faction f, Castle.Keep keep, BoundingBox box) {
		Seats.Room court = Seats.court(level, new Seats.Building(box, "seat"), keep.gate());
		if (court == null) {
			return false;
		}
		Rooms.Throne own = court.throne();
		boolean right = own != null ? own.front().equals(keep.throne()) : court.has(keep.throne());
		if (right) {
			return false;
		}
		// our stair throne beside where the ruler stood, and the banner over it, go (only ours: a stair of the seat's own stone)
		Block ours = Palette.at(level, box.getCenter()).stairs().getBlock();
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos seat = keep.throne().relative(d);
			BlockState state = level.getBlockState(seat);
			if (!state.is(ours) || !(state.getBlock() instanceof StairBlock) || state.getValue(StairBlock.FACING) != d
				|| own != null && own.seat().equals(seat)) {
				continue;
			}
			level.setBlock(seat, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			BlockPos banner = seat.above(2);
			BlockState b = level.getBlockState(banner);
			if (b.getBlock() instanceof WallBannerBlock && b.getValue(WallBannerBlock.FACING) == d.getOpposite()) {
				level.setBlock(banner, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
			break;
		}
		Castle.Keep moved = Seats.keep(level, f, court, f.seat(), true, true);
		Factions.putKeep(level.getServer(), f.id(), moved);
		NightRest.forget(f.id());
		JaymosKingdoms.LOGGER.info("{} holds court in the right room now: throne {} -> {}, hall {} -> {}{}", f.name(), keep.throne(), moved.throne(),
			keep.hall(), moved.hall(), own != null ? " (on its own throne at " + own.seat() + ")" : "");
		return true;
	}
}
