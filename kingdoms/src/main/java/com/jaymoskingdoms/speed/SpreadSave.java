package com.jaymoskingdoms.speed;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/**
 * The autosave every 5 minutes, with somebody on, spread over {@link #OVER} ticks: players and the world's own data are
 * saved at once as ever, then a share of the changed chunks and of the creatures in every chunk each tick, instead of all
 * of them in one. Any other save (stopping, /save-all, pausing with nobody on) saves everything there and then, and ends
 * a spread one still going.
 * <p>
 * A creature that walks, while the spread runs, out of a chunk still to be saved into one already saved would be in
 * neither on the disk, and gone if the server crashed before the next save. So every chunk somebody comes into is saved
 * again before the end ({@link Creatures#jaymoskingdoms$saving}).
 */
public final class SpreadSave {
	/** How many ticks one autosave is spread over. */
	public static final int OVER = 60;

	/** A level's chunks, as {@code ChunkMap} saves them. */
	public interface Chunks {
		/** Every chunk that has changed since it was last saved, and the short rest between two saves of one cleared as an autosave does. */
		LongArrayList jaymoskingdoms$changed();

		/** Saves one of them if it still needs it. */
		void jaymoskingdoms$saveOne(long chunk);
	}

	/** A level's creatures, as {@code PersistentEntitySectionManager} saves them, a chunk at a time. */
	public interface Creatures {
		/** Every chunk whose creatures an autosave saves. */
		LongLinkedOpenHashSet jaymoskingdoms$all();

		/** Saves the creatures of one of them. */
		void jaymoskingdoms$saveOne(long chunk);

		/** From now on every chunk a creature comes into is added to {@code left}; null: no longer. */
		void jaymoskingdoms$saving(@Nullable LongLinkedOpenHashSet left);
	}

	/** Where a level keeps its creatures: writes down each chunk one comes into, while told to. */
	public interface Moves {
		/** Every chunk a creature comes into is added to {@code chunks} from now on; null: no longer. */
		void jaymoskingdoms$tell(@Nullable LongLinkedOpenHashSet chunks);
	}

	/** One level's part of the save going on. */
	private static final class Part {
		final ServerLevel level;
		LongArrayList chunks = new LongArrayList();
		LongLinkedOpenHashSet left = new LongLinkedOpenHashSet();
		@Nullable
		Creatures creatures;

		Part(ServerLevel level) {
			this.level = level;
		}
	}

	private static final List<Part> PARTS = new ArrayList<>();
	private static int ticksLeft;
	/** The autosave is being handed out right now: {@link #chunks} and {@link #creatures} take what they're given. */
	private static boolean handingOut;

	private SpreadSave() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> tick());
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> drop());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> drop());
	}

	/** The game's own autosave, {@code save}: spread out if anybody is on to notice it. */
	public static boolean autosave(MinecraftServer server, BooleanSupplier save) {
		if (server.getPlayerList().getPlayerCount() == 0) {
			return save.getAsBoolean();
		}
		return handOut(save);
	}

	static boolean handOut(BooleanSupplier save) {
		// (one can't still be going 5 minutes on, but a sprinting server saves every 100 ticks)
		finish();
		handingOut = true;
		try {
			return save.getAsBoolean();
		} finally {
			handingOut = false;
			ticksLeft = OVER;
		}
	}

	/** Everything is being saved at once: nothing is left to spread, unless this is the save being spread. */
	public static void savingEverything() {
		if (!handingOut) {
			drop();
		}
	}

	/** Takes {@code level}'s chunks to save bit by bit; false: save them all now. */
	public static boolean chunks(ServerLevel level) {
		if (!handingOut) {
			return false;
		}
		part(level).chunks = ((Chunks) level.getChunkSource().chunkMap).jaymoskingdoms$changed();
		return true;
	}

	/** Takes {@code level}'s creatures to save bit by bit; false: save them all now. */
	public static boolean creatures(ServerLevel level, Creatures creatures) {
		if (!handingOut) {
			return false;
		}
		Part part = part(level);
		part.creatures = creatures;
		part.left = creatures.jaymoskingdoms$all();
		creatures.jaymoskingdoms$saving(part.left);
		return true;
	}

	private static Part part(ServerLevel level) {
		for (Part part : PARTS) {
			if (part.level == level) {
				return part;
			}
		}
		Part part = new Part(level);
		PARTS.add(part);
		return part;
	}

	static void tick() {
		if (PARTS.isEmpty()) {
			return;
		}
		for (Part part : PARTS) {
			if (!part.level.noSave()) {
				share(part, ticksLeft);
			}
		}
		if (--ticksLeft <= 0) {
			drop();
		}
	}

	/** This tick's share of what is left, with {@code ticks} to go; all of it at 1. */
	private static void share(Part part, int ticks) {
		Chunks chunks = (Chunks) part.level.getChunkSource().chunkMap;
		for (int n = shareOf(part.chunks.size(), ticks); n > 0; n--) {
			chunks.jaymoskingdoms$saveOne(part.chunks.removeLong(part.chunks.size() - 1));
		}
		for (int n = shareOf(part.left.size(), ticks); n > 0; n--) {
			part.creatures.jaymoskingdoms$saveOne(part.left.removeFirstLong());
		}
	}

	/** {@code left} shared out evenly over {@code ticks} ticks, rounded up. */
	static int shareOf(int left, int ticks) {
		return ticks <= 1 ? left : (left + ticks - 1) / ticks;
	}

	/** Saves all that is left now. */
	private static void finish() {
		for (Part part : PARTS) {
			if (!part.level.noSave()) {
				share(part, 1);
			}
		}
		drop();
	}

	private static void drop() {
		for (Part part : PARTS) {
			if (part.creatures != null) {
				part.creatures.jaymoskingdoms$saving(null);
			}
		}
		PARTS.clear();
		ticksLeft = 0;
	}

	/** How many chunks' creatures are still to be saved in {@code level}. */
	static int left(ServerLevel level) {
		for (Part part : PARTS) {
			if (part.level == level) {
				return part.left.size() + part.chunks.size();
			}
		}
		return 0;
	}
}
