package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

/**
 * Home's real land, for its ball in deep space (Dege's picks): the ball's top is read as the world, the same way flying up
 * and coming back down go ({@link SpaceFlight#homeFacing}), so the world's middle is the top of the ball and the land you
 * flew up from lies under you. Past {@link SpaceFlight#MOST_LEAN} the way in no longer reaches, so the rest of the ball is
 * deep ocean.
 * <p>
 * The map is made once per world in the background when the server starts, from the Overworld's own generator, so no chunk
 * is made for it, and kept in the world's folder; each player gets it on joining (the painted ball shows till then). The way
 * of reading it, a coarse grid of ground heights, water depths and biomes sampled from the generator on low-priority
 * threads, is borrowed from Cubism's planet map (MIT, Coolpick; see {@code licenses/cubism}). The server sends heights and
 * biomes, not colours: a biome's grass and water colours are the game's own on the client (and seasons tint them there).
 */
public final class HomeMap {
	/** Texels across the map (Dege: 256). */
	public static final int SIZE = 256;
	/** Bytes per texel: the ground or water top (2), the water's depth (1, 0 on land), the biome (2, an index into the names). */
	public static final int CELL = 5;
	/** The biome index of a texel past the mapped top: deep ocean. */
	public static final int DEEP = 0xFFFF;
	/** Bumped when the bytes change, so a world's kept map is made again. */
	private static final int VERSION = 1;
	private static final int MAGIC = 0x484D4150;
	/** The most biome names a map may hold (a guard on what comes in). */
	private static final int MOST_BIOMES = 4096;

	/** The finished map of the server running now, and its sending. */
	private static volatile @Nullable Picture made;
	/** The making under way, if any. */
	private static volatile @Nullable Build build;

	private HomeMap() {
	}

	/** Server → client: home's map. {@code cells} is {@link #SIZE} rows of {@link #SIZE} texels of {@link #CELL} bytes. */
	public record Picture(int sea, List<String> biomes, byte[] cells) implements CustomPacketPayload {
		public static final Type<Picture> TYPE = new Type<>(JaymosPowers.id("home_map"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Picture> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.sea);
				buf.writeVarInt(p.biomes.size());
				for (String name : p.biomes) {
					buf.writeUtf(name);
				}
				buf.writeByteArray(p.cells);
			},
			buf -> {
				int sea = buf.readVarInt();
				int count = Math.min(buf.readVarInt(), MOST_BIOMES);
				List<String> biomes = new ArrayList<>(count);
				for (int i = 0; i < count; i++) {
					biomes.add(buf.readUtf());
				}
				return new Picture(sea, biomes, buf.readByteArray(SIZE * SIZE * CELL));
			});

		@Override
		public Type<Picture> type() {
			return TYPE;
		}

		/** The top (ground, or the water's surface) of texel {@code at} (a row times {@link #SIZE} plus a column). */
		public int top(int at) {
			return (short) ((this.cells[at * CELL] & 0xFF) << 8 | this.cells[at * CELL + 1] & 0xFF);
		}

		/** The water's depth over texel {@code at}: 0 on land. */
		public int depth(int at) {
			return this.cells[at * CELL + 2] & 0xFF;
		}

		/** Texel {@code at}'s biome, an index into {@link #biomes}, or {@link #DEEP}. */
		public int biome(int at) {
			return (this.cells[at * CELL + 3] & 0xFF) << 8 | this.cells[at * CELL + 4] & 0xFF;
		}
	}

	/**
	 * Where texel ({@code i}, {@code j}) of the map lies in the world (x, z), or null where the ball is deep ocean. The map is
	 * the ball's top seen from straight above: across is the ball's x (east), down is its z (south).
	 */
	public static double @Nullable [] spot(int i, int j) {
		double nx = (i + 0.5) / SIZE * 2.0 - 1.0, nz = (j + 0.5) / SIZE * 2.0 - 1.0;
		double flat = nx * nx + nz * nz;
		if (flat >= 1.0) {
			return null;
		}
		double ny = Math.sqrt(1.0 - flat);
		if (ny < SpaceFlight.MOST_LEAN) {
			return null;
		}
		return new double[] {nx / ny * SpaceFlight.HOME_SPREAD, nz / ny * SpaceFlight.HOME_SPREAD};
	}

	/** Which way out from home's middle the land at (x, z) lies on its ball, or null past the mapped top (the way in agrees). */
	public static net.minecraft.world.phys.@Nullable Vec3 facing(double x, double z) {
		net.minecraft.world.phys.Vec3 facing = SpaceFlight.homeFacing(x, z);
		return facing.y < SpaceFlight.MOST_LEAN ? null : facing;
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Picture.TYPE, Picture.CODEC);
		HomeMapSeen.init();
		HomeMapTowns.init();
		HomeMapWeather.init();
		ServerLifecycleEvents.SERVER_STARTED.register(HomeMap::start);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			Build making = build;
			if (making != null) {
				making.stopped = true;
			}
			build = null;
			made = null;
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			Picture picture = made;
			if (picture != null) {
				send(handler.getPlayer(), picture);
			}
		});
	}

	private static void send(ServerPlayer player, Picture picture) {
		if (ServerPlayNetworking.canSend(player, Picture.TYPE)) {
			ServerPlayNetworking.send(player, picture);
		}
	}

	/** Whether the map being made for the land as it is now is done, and sent. */
	public static boolean ready() {
		return build == null || build.over;
	}

	/** The Overworld's land isn't what it was: its map is made again (or read again, if this land was there before), and sent to everyone. */
	public static void again(MinecraftServer server) {
		Build making = build;
		if (making != null) {
			making.stopped = true;
		}
		start(server);
	}

	private static void start(MinecraftServer server) {
		Stacked.Ground ground;
		try {
			// (the joined land's, once the lands have joined)
			ground = com.jaymospowers.power.zfighter.pangaea.PangaeaView.now(server, Stacked.overworldGround(server.overworld()));
		} catch (RuntimeException e) {
			JaymosPowers.LOGGER.warn("Home's map from deep space couldn't read the Overworld's ground", e);
			return;
		}
		int round = com.jaymospowers.power.zfighter.pangaea.PangaeaView.round();
		Build making = new Build(server, ground, server.overworld().getSeed(),
			server.getWorldPath(LevelResource.ROOT).resolve(JaymosPowers.MOD_ID).resolve(round == 0 ? "home_map.bin" : "home_map_pangaea" + round + ".bin"), SIZE, HomeMap::spot, done -> {
				made = done;
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					send(player, done);
				}
			});
		build = making;
		making.start("Jaymo's Powers home map");
	}

	/** Where texel (i, j) of a map lies in its world (x, z), or null where the map has no land there (the texel is {@link #DEEP}). */
	@FunctionalInterface
	interface Spot {
		double @Nullable [] at(int i, int j);
	}

	/**
	 * One making of a map ({@code size} texels across, laid on its world by {@code spot}): read from the world's folder if
	 * it's there and fits, else sampled and kept; then handed to {@code done} on the server thread, unless stopped first.
	 */
	static final class Build implements Runnable {
		private final MinecraftServer server;
		private final Stacked.Ground ground;
		private final long seed;
		private final Path file;
		private final int size;
		private final Spot spot;
		private final java.util.function.Consumer<Picture> done;
		private final Map<String, Integer> names = new HashMap<>();
		private final List<String> biomes = new ArrayList<>();
		volatile boolean stopped;
		/** Its map has been handed on, or couldn't be made. */
		volatile boolean over;

		Build(MinecraftServer server, Stacked.Ground ground, long seed, Path file, int size, Spot spot, java.util.function.Consumer<Picture> done) {
			this.server = server;
			this.ground = ground;
			this.seed = seed;
			this.file = file;
			this.size = size;
			this.spot = spot;
			this.done = done;
		}

		/** Starts the making on a low-priority thread of its own. */
		void start(String name) {
			Thread thread = new Thread(this, name);
			thread.setDaemon(true);
			thread.setPriority(Thread.MIN_PRIORITY);
			thread.start();
		}

		@Override
		public void run() {
			Picture picture = this.read();
			if (picture == null) {
				picture = this.sample();
				if (picture == null) {
					this.over = true;
					return;
				}
				this.write(picture);
			}
			Picture finished = picture;
			this.server.execute(() -> {
				if (!this.stopped) {
					this.done.accept(finished);
				}
				this.over = true;
			});
		}

		private @Nullable Picture sample() {
			int sea = this.ground.generator().getSeaLevel();
			byte[] cells = new byte[this.size * this.size * CELL];
			// a thread for each core but one, under the chunk workers, one row at a time (as Cubism's planet map)
			int threads = Math.max(1, Runtime.getRuntime().availableProcessors() - 1);
			ExecutorService pool = Executors.newFixedThreadPool(threads, task -> {
				Thread thread = new Thread(task, "Jaymo's Powers map rows");
				thread.setDaemon(true);
				thread.setPriority(Thread.MIN_PRIORITY);
				return thread;
			});
			try {
				List<Future<?>> rows = new ArrayList<>(this.size);
				for (int j = 0; j < this.size; j++) {
					int row = j;
					rows.add(pool.submit(() -> this.row(row, sea, cells)));
				}
				for (Future<?> row : rows) {
					row.get();
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return null;
			} catch (ExecutionException e) {
				JaymosPowers.LOGGER.warn("A map from deep space ({}) couldn't be made", this.file.getFileName(), e.getCause());
				return null;
			} finally {
				pool.shutdownNow();
			}
			if (this.stopped) {
				return null;
			}
			synchronized (this.names) {
				return new Picture(sea, List.copyOf(this.biomes), cells);
			}
		}

		private void row(int j, int sea, byte[] cells) {
			if (this.stopped) {
				return;
			}
			ChunkGenerator generator = this.ground.generator();
			// (this thread's own: a resolver's caches aren't shared between threads)
			var resolver = generator.getBiomeSource().createUncachedResolver(this.ground.randomState());
			for (int i = 0; i < this.size; i++) {
				int at = (j * this.size + i) * CELL;
				double[] spot = this.spot.at(i, j);
				if (spot == null) {
					put(cells, at, sea, 0, DEEP);
					continue;
				}
				int x = (int) Math.floor(spot[0]), z = (int) Math.floor(spot[1]);
				int floor = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, this.ground.heights(), this.ground.randomState());
				boolean water = floor < sea;
				int top = water ? sea : floor;
				Holder<Biome> biome = resolver.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(top), QuartPos.fromBlock(z));
				put(cells, at, top, water ? Math.min(255, sea - floor) : 0, this.index(biome.getRegisteredName()));
			}
		}

		private int index(String name) {
			synchronized (this.names) {
				Integer known = this.names.get(name);
				if (known != null) {
					return known;
				}
				if (this.biomes.size() >= MOST_BIOMES) {
					return DEEP;
				}
				this.biomes.add(name);
				this.names.put(name, this.biomes.size() - 1);
				return this.biomes.size() - 1;
			}
		}

		private static void put(byte[] cells, int at, int top, int depth, int biome) {
			cells[at] = (byte) (top >> 8);
			cells[at + 1] = (byte) top;
			cells[at + 2] = (byte) depth;
			cells[at + 3] = (byte) (biome >> 8);
			cells[at + 4] = (byte) biome;
		}

		/** The kept map, if it was made for this world's seed at this size and version. */
		private @Nullable Picture read() {
			if (!Files.isRegularFile(this.file)) {
				return null;
			}
			try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(this.file)))) {
				if (in.readInt() != MAGIC || in.readInt() != VERSION || in.readLong() != this.seed || in.readInt() != this.size) {
					return null;
				}
				int sea = in.readInt();
				int count = in.readInt();
				if (count < 0 || count > MOST_BIOMES) {
					return null;
				}
				List<String> biomes = new ArrayList<>(count);
				for (int i = 0; i < count; i++) {
					biomes.add(in.readUTF());
				}
				byte[] cells = new byte[this.size * this.size * CELL];
				in.readFully(cells);
				return new Picture(sea, List.copyOf(biomes), cells);
			} catch (IOException | RuntimeException e) {
				JaymosPowers.LOGGER.warn("A kept map from deep space ({}) couldn't be read, so it's made again", this.file.getFileName(), e);
				return null;
			}
		}

		private void write(Picture picture) {
			try {
				Files.createDirectories(this.file.getParent());
				Path part = this.file.resolveSibling(this.file.getFileName() + ".part");
				try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(part)))) {
					out.writeInt(MAGIC);
					out.writeInt(VERSION);
					out.writeLong(this.seed);
					out.writeInt(this.size);
					out.writeInt(picture.sea());
					out.writeInt(picture.biomes().size());
					for (String name : picture.biomes()) {
						out.writeUTF(name);
					}
					out.write(picture.cells());
				}
				Files.move(part, this.file, StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException e) {
				JaymosPowers.LOGGER.warn("A map from deep space ({}) couldn't be kept; it's made again next time", this.file.getFileName(), e);
			}
		}
	}
}
