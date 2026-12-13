package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Dege's picks: "explored") Home's map from deep space with the land as it really is where it's been explored: when an
 * Overworld chunk loads or is put away, each map texel that lies in it takes the colour its top block shows on a map (what
 * has been built, cut down or flooded), and players get the change a few seconds later. Water keeps the map's own colour,
 * so explored and unexplored seas match. Kept in the world's folder beside the map ({@code home_map_seen.bin}).
 */
public final class HomeMapSeen {
	/** Ticks between sending what changed, and between keeping it on disk. */
	private static final int SEND_EVERY = 100, KEEP_EVERY = 6000;
	/** The most texels in one message. */
	private static final int MOST_PER_MESSAGE = 8192;
	private static final int MAGIC = 0x484D5345, VERSION = 1;

	/** Each texel's real colour (0xFF and rgb), or 0 where it hasn't been seen; for the server running now. */
	private static int @Nullable [] seen;
	private static @Nullable Path file;
	private static final Set<Integer> CHANGED = new LinkedHashSet<>();
	private static boolean dirty;
	private static int clock;

	private HomeMapSeen() {
	}

	/** Server → client: texels whose real colour is known ({@code rgb} 0xFF and rgb, one for each of {@code at}). */
	public record Seen(int[] at, int[] rgb) implements CustomPacketPayload {
		public static final Type<Seen> TYPE = new Type<>(JaymosPowers.id("home_map_seen"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Seen> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.at.length);
				for (int k = 0; k < p.at.length; k++) {
					buf.writeVarInt(p.at[k]);
					buf.writeInt(p.rgb[k]);
				}
			},
			buf -> {
				int count = Math.min(buf.readVarInt(), MOST_PER_MESSAGE);
				int[] at = new int[count], rgb = new int[count];
				for (int k = 0; k < count; k++) {
					at[k] = buf.readVarInt();
					rgb[k] = buf.readInt();
				}
				return new Seen(at, rgb);
			});

		@Override
		public Type<Seen> type() {
			return TYPE;
		}
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Seen.TYPE, Seen.CODEC);
		ServerLifecycleEvents.SERVER_STARTED.register(HomeMapSeen::start);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			keep(true);
			seen = null;
			file = null;
			CHANGED.clear();
		});
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> look(level, chunk));
		ServerChunkEvents.CHUNK_UNLOAD.register(HomeMapSeen::look);
		ServerTickEvents.END_SERVER_TICK.register(HomeMapSeen::tick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sendAll(handler.getPlayer()));
	}

	private static void start(MinecraftServer server) {
		Path at = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve(JaymosPowers.MOD_ID).resolve("home_map_seen.bin");
		int[] read = new int[HomeMap.SIZE * HomeMap.SIZE];
		if (Files.isRegularFile(at)) {
			try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(at)))) {
				if (in.readInt() == MAGIC && in.readInt() == VERSION && in.readInt() == HomeMap.SIZE) {
					for (int k = 0; k < read.length; k++) {
						read[k] = in.readInt();
					}
				}
			} catch (IOException | RuntimeException e) {
				JaymosPowers.LOGGER.warn("Home's explored map couldn't be read; it starts again", e);
				Arrays.fill(read, 0);
			}
		}
		file = at;
		seen = read;
		CHANGED.clear();
		dirty = false;
	}

	/** Takes the real colour of each map texel that lies in {@code chunk}, if it's the Overworld's. */
	private static void look(ServerLevel level, LevelChunk chunk) {
		int[] colours = seen;
		if (colours == null || level.dimension() != Level.OVERWORLD) {
			return;
		}
		int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
		Vec3 facing = SpaceFlight.homeFacing(x0 + 8.0, z0 + 8.0);
		if (facing.y < SpaceFlight.MOST_LEAN) {
			return;
		}
		int ci = (int) Math.floor((facing.x + 1.0) / 2.0 * HomeMap.SIZE), cj = (int) Math.floor((facing.z + 1.0) / 2.0 * HomeMap.SIZE);
		for (int j = cj - 1; j <= cj + 1; j++) {
			for (int i = ci - 1; i <= ci + 1; i++) {
				if (i < 0 || j < 0 || i >= HomeMap.SIZE || j >= HomeMap.SIZE) {
					continue;
				}
				double[] spot = HomeMap.spot(i, j);
				if (spot == null) {
					continue;
				}
				int x = (int) Math.floor(spot[0]), z = (int) Math.floor(spot[1]);
				if (x < x0 || x >= x0 + 16 || z < z0 || z >= z0 + 16) {
					continue;
				}
				int rgb = top(level, chunk, x, z);
				int at = j * HomeMap.SIZE + i;
				if (rgb != colours[at]) {
					colours[at] = rgb;
					CHANGED.add(at);
					dirty = true;
				}
			}
		}
	}

	/**
	 * The map colour of the Overworld's top block at (x, z) in {@code chunk} (0xFF and rgb), or 0 for water or nothing found,
	 * so the map's own colour shows. In a stacked world the column is read from the Overworld band's top, under the skies.
	 */
	private static int top(ServerLevel level, LevelChunk chunk, int x, int z) {
		MinecraftServer server = level.getServer();
		int high = Stacked.maxY(server, Level.OVERWORLD), low = Stacked.minY(server, Level.OVERWORLD);
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, high, z);
		for (int y = high; y >= low; y--) {
			at.setY(y);
			BlockState state = chunk.getBlockState(at);
			if (state.isAir()) {
				continue;
			}
			if (!state.getFluidState().isEmpty()) {
				return 0;
			}
			MapColor colour = state.getMapColor(level, at);
			if (colour != MapColor.NONE) {
				return 0xFF000000 | colour.col;
			}
		}
		return 0;
	}

	private static void tick(MinecraftServer server) {
		int[] colours = seen;
		if (colours == null) {
			return;
		}
		clock++;
		if (clock % SEND_EVERY == 0 && !CHANGED.isEmpty()) {
			int[] at = CHANGED.stream().limit(MOST_PER_MESSAGE).mapToInt(Integer::intValue).toArray();
			int[] rgb = new int[at.length];
			for (int k = 0; k < at.length; k++) {
				rgb[k] = colours[at[k]];
				CHANGED.remove(at[k]);
			}
			Seen message = new Seen(at, rgb);
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (ServerPlayNetworking.canSend(player, Seen.TYPE)) {
					ServerPlayNetworking.send(player, message);
				}
			}
		}
		if (clock % KEEP_EVERY == 0) {
			keep(false);
		}
	}

	/** Everything seen so far, to a player who has just come in. */
	private static void sendAll(ServerPlayer player) {
		int[] colours = seen;
		if (colours == null || !ServerPlayNetworking.canSend(player, Seen.TYPE)) {
			return;
		}
		int[] at = new int[MOST_PER_MESSAGE], rgb = new int[MOST_PER_MESSAGE];
		int count = 0;
		for (int k = 0; k < colours.length; k++) {
			if (colours[k] == 0) {
				continue;
			}
			at[count] = k;
			rgb[count] = colours[k];
			if (++count == MOST_PER_MESSAGE) {
				ServerPlayNetworking.send(player, new Seen(at.clone(), rgb.clone()));
				count = 0;
			}
		}
		if (count > 0) {
			ServerPlayNetworking.send(player, new Seen(Arrays.copyOf(at, count), Arrays.copyOf(rgb, count)));
		}
	}

	/** Puts what's been seen on disk, now (the server is stopping) or on a background thread. */
	private static void keep(boolean now) {
		int[] colours = seen;
		Path at = file;
		if (colours == null || at == null || !dirty) {
			return;
		}
		dirty = false;
		int[] copy = colours.clone();
		Runnable write = () -> {
			try {
				Files.createDirectories(at.getParent());
				Path part = at.resolveSibling(at.getFileName() + ".part");
				try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(part)))) {
					out.writeInt(MAGIC);
					out.writeInt(VERSION);
					out.writeInt(HomeMap.SIZE);
					for (int colour : copy) {
						out.writeInt(colour);
					}
				}
				Files.move(part, at, StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException e) {
				JaymosPowers.LOGGER.warn("Home's explored map couldn't be kept", e);
			}
		};
		if (now) {
			write.run();
		} else {
			net.minecraft.util.Util.backgroundExecutor().execute(write);
		}
	}
}
