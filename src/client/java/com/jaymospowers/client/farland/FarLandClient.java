package com.jaymospowers.client.farland;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.farland.FarLand;
import com.jaymospowers.farland.ThinLand;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.ticks.LevelChunkTicks;
import org.jspecify.annotations.Nullable;

/**
 * The player's half of {@link FarLand}: asks a Reason server for finished land Distant Horizons doesn't have yet, the
 * nearest first, and hands each chunk to it, so the land further out than the server's view is there before you've been.
 * <p>
 * Distant Horizons takes in the chunks the game loads by itself, so those are only noted. What it has is kept in a file
 * in its own folder for that server ({@link #FILE}, gone with its data), for one world: on another world all of it is
 * asked for again, over whatever the last world left there. Nothing is asked for while land is still coming in, in
 * low-end mode (which hides far land), or outside the Overworld.
 */
public final class FarLandClient {
	static final String FILE = "jaymospowers-far-land.dat";
	/** how often (ticks) more land is asked for, if the last has come */
	static final int EVERY = 10;
	/** ticks without a chunk loading before any far land is asked for: the land round the player comes first */
	static final int SETTLED = 40;
	/** an ask not answered in this many ticks is made again */
	static final int LOST = 20 * 60;
	/** how long (ticks) until chunks that weren't finished are asked for again */
	static final int AGAIN = 20 * 60 * 5;
	/** how often (ticks) what Distant Horizons has is written down; and on leaving */
	static final int SAVE = 20 * 60 * 5;

	/** Every chunk out to {@link FarLand#CHUNKS} from the middle one, as {x, z}, the nearest first. */
	private static int @Nullable [][] rings;
	/** The server's world, once it has offered far land. */
	private static @Nullable String world;
	private static @Nullable ClientLevel level;
	/** The file for {@link #level}, once Distant Horizons has opened it. */
	private static @Nullable Path file;
	private static final LongOpenHashSet HAVE = new LongOpenHashSet(), UNFINISHED = new LongOpenHashSet(), ASKED = new LongOpenHashSet();
	private static int ticks, askedAt, loadedAt, forgetAt, savedAt;
	private static boolean changed;
	/** Builds the chunks; one thread, so the sections {@link ThinLand.Reader} shares are only made by one. */
	private static final ExecutorService BUILDER = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "Jaymo's Powers far land");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY);
		return thread;
	});
	private static ThinLand.@Nullable Reader reader;
	private static @Nullable ClientLevel readerLevel;

	private FarLandClient() {
	}

	public static void init() {
		if (!FabricLoader.getInstance().isModLoaded("distanthorizons")) {
			return;
		}
		ClientPlayNetworking.registerGlobalReceiver(FarLand.Offer.TYPE, (payload, context) -> world = payload.world());
		ClientPlayNetworking.registerGlobalReceiver(FarLand.Land.TYPE, (payload, context) -> came(payload));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
			leave();
			world = null;
		}));
		ClientChunkEvents.CHUNK_LOAD.register(FarLandClient::loaded);
		ClientTickEvents.END_CLIENT_TICK.register(FarLandClient::tick);
	}

	private static void loaded(ClientLevel from, LevelChunk chunk) {
		// (a chunk Bobby shows from the player's own disk isn't the server's land)
		if (from != level || chunk.getClass() != LevelChunk.class) {
			return;
		}
		loadedAt = ticks;
		if (file != null && !LowEndMode.on() && HAVE.add(chunk.getPos().pack())) {
			changed = true;
		}
	}

	private static void leave() {
		save();
		level = null;
		file = null;
		HAVE.clear();
		UNFINISHED.clear();
		ASKED.clear();
	}

	private static void tick(Minecraft minecraft) {
		ticks++;
		if (world == null || minecraft.player == null || minecraft.level == null) {
			return;
		}
		if (minecraft.level != level) {
			leave();
			level = minecraft.level;
			loadedAt = ticks;
		}
		if (ticks % EVERY != 0 || level.dimension() != Level.OVERWORLD || LowEndMode.on()) {
			return;
		}
		if (file == null) {
			Path folder = FarLandDh.folder(level);
			if (folder == null) {
				return;
			}
			file = folder.resolve(FILE);
			load();
		}
		if (ticks - savedAt >= SAVE) {
			save();
		}
		if (ticks - forgetAt >= AGAIN) {
			forgetAt = ticks;
			UNFINISHED.clear();
		}
		if (!ASKED.isEmpty() && ticks - askedAt < LOST || ticks - loadedAt < SETTLED
			|| Stacked.realm(level, minecraft.player.getY()) != Level.OVERWORLD || !ClientPlayNetworking.canSend(FarLand.Ask.TYPE)) {
			return;
		}
		ask(minecraft.player.chunkPosition());
	}

	private static void ask(ChunkPos at) {
		if (rings == null) {
			rings = rings();
		}
		List<Long> next = new ArrayList<>(FarLand.ASK);
		for (int[] step : rings) {
			long chunk = ChunkPos.pack(at.x() + step[0], at.z() + step[1]);
			if (!HAVE.contains(chunk) && !UNFINISHED.contains(chunk)) {
				next.add(chunk);
				if (next.size() == FarLand.ASK) {
					break;
				}
			}
		}
		ASKED.clear();
		if (!next.isEmpty()) {
			ASKED.addAll(new LongArrayList(next));
			askedAt = ticks;
			ClientPlayNetworking.send(new FarLand.Ask(next));
		}
	}

	private static int[][] rings() {
		List<int[]> all = new ArrayList<>();
		for (int x = -FarLand.CHUNKS; x <= FarLand.CHUNKS; x++) {
			for (int z = -FarLand.CHUNKS; z <= FarLand.CHUNKS; z++) {
				if (x * x + z * z <= FarLand.CHUNKS * FarLand.CHUNKS) {
					all.add(new int[] {x, z});
				}
			}
		}
		all.sort((a, b) -> Integer.compare(a[0] * a[0] + a[1] * a[1], b[0] * b[0] + b[1] * b[1]));
		return all.toArray(new int[0][]);
	}

	private static void came(FarLand.Land land) {
		long chunk = land.chunk();
		ASKED.remove(chunk);
		ClientLevel to = level;
		if (to == null || file == null) {
			return;
		}
		if (land.land().length == 0) {
			UNFINISHED.add(chunk);
			return;
		}
		if (HAVE.contains(chunk)) {
			// (they went there while it was on its way: what the game loaded is newer)
			return;
		}
		BUILDER.execute(() -> {
			boolean taken = false;
			try {
				taken = FarLandDh.give(to, build(to, land));
			} catch (RuntimeException | LinkageError e) {
				JaymosPowers.LOGGER.warn("Couldn't give Distant Horizons the land at {}", ChunkPos.unpack(chunk), e);
			}
			boolean kept = taken;
			Minecraft.getInstance().execute(() -> {
				if (level == to) {
					if (kept) {
						changed |= HAVE.add(chunk);
					} else {
						UNFINISHED.add(chunk);
					}
				}
			});
		});
	}

	/** A chunk of its own, not in the level, for Distant Horizons to read. */
	private static LevelChunk build(ClientLevel level, FarLand.Land land) {
		if (reader == null || readerLevel != level) {
			reader = new ThinLand.Reader(level);
			readerLevel = level;
		}
		FriendlyByteBuf from = new FriendlyByteBuf(Unpooled.wrappedBuffer(land.land()));
		LevelChunkSection[] sections = reader.read(from, land.low(), land.high());
		return new LevelChunk(level, ChunkPos.unpack(land.chunk()), UpgradeData.EMPTY, new LevelChunkTicks<>(), new LevelChunkTicks<>(), 0L, sections, null, null);
	}

	/** Reads what Distant Horizons already has of this world. */
	private static void load() {
		savedAt = ticks;
		changed = false;
		if (!Files.exists(file)) {
			return;
		}
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
			if (in.readUTF().equals(world)) {
				for (int left = in.readInt(); left > 0; left--) {
					HAVE.add(in.readLong());
				}
			}
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't read {}; its land is asked for again", file, e);
		}
	}

	private static void save() {
		savedAt = ticks;
		if (!changed || file == null || world == null) {
			return;
		}
		changed = false;
		Path to = file;
		String of = world;
		long[] all = HAVE.toLongArray();
		BUILDER.execute(() -> {
			Path fresh = to.resolveSibling(FILE + ".new");
			try {
				try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(fresh)))) {
					out.writeUTF(of);
					out.writeInt(all.length);
					for (long chunk : all) {
						out.writeLong(chunk);
					}
				}
				Files.move(fresh, to, StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException e) {
				JaymosPowers.LOGGER.warn("Couldn't write {}", to, e);
			}
		});
	}
}
