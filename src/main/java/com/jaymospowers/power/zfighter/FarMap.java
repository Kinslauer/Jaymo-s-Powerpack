package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

/**
 * The far worlds' real land, for their balls in deep space (Dege's picks: "all"): each mapped world's ground round its middle,
 * read from its own generator the way home's is ({@link HomeMap}), so no chunk is made for it, kept in the world's folder and
 * sent to each player on joining (the painted ball shows till then).
 * <p>
 * A far world's ball is the land round its middle seen from over its north pole, out to {@link #SPREAD} blocks at its south
 * pole: the map is a disc, its middle the ball's top and its rim the ball's bottom, so a world that turns ({@code Solar#turned})
 * turns its map with it and no seam ever comes round. Cinder (roofed like the Nether, so all a top view shows is its roof)
 * and the Maw (a void of wrecks, no ground) keep their painted look.
 */
public final class FarMap {
	/** Texels across a far world's map: smaller than home's, as they are smaller and further off. */
	public static final int SIZE = 128;
	/** How far from a far world's middle (blocks) its map reaches, at the ball's south pole. Landings are well inside it. */
	public static final double SPREAD = 2000.0;
	/** The far worlds mapped, by destination index. */
	public static final int[] WORLDS = {ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA, ZFighterSpace.VERDANT};

	/** The finished maps of the server running now, by world, and the makings under way. */
	private static final Map<Integer, HomeMap.Picture> MADE = new ConcurrentHashMap<>();
	private static final List<HomeMap.Build> BUILDS = new CopyOnWriteArrayList<>();

	private FarMap() {
	}

	/** Server → client: far world {@code world}'s map, {@link #SIZE} across. */
	public record Picture(int world, HomeMap.Picture map) implements CustomPacketPayload {
		public static final Type<Picture> TYPE = new Type<>(JaymosPowers.id("far_map"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Picture> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.world);
				HomeMap.Picture.CODEC.encode(buf, p.map);
			},
			buf -> new Picture(buf.readVarInt(), HomeMap.Picture.CODEC.decode(buf)));

		@Override
		public Type<Picture> type() {
			return TYPE;
		}
	}

	/** Whether far world {@code world} gets a map. */
	public static boolean mapped(int world) {
		for (int each : WORLDS) {
			if (each == world) {
				return true;
			}
		}
		return false;
	}

	/** Where texel ({@code i}, {@code j}) of a far world's map lies in it (x, z), or null past the map's disc. */
	public static double @Nullable [] spot(int i, int j) {
		double nx = (i + 0.5) / SIZE * 2.0 - 1.0, nz = (j + 0.5) / SIZE * 2.0 - 1.0;
		if (nx * nx + nz * nz > 1.0) {
			return null;
		}
		return new double[] {nx * SPREAD, nz * SPREAD};
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Picture.TYPE, Picture.CODEC);
		ServerLifecycleEvents.SERVER_STARTED.register(FarMap::start);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (HomeMap.Build making : BUILDS) {
				making.stopped = true;
			}
			BUILDS.clear();
			MADE.clear();
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			for (Map.Entry<Integer, HomeMap.Picture> map : MADE.entrySet()) {
				send(handler.getPlayer(), new Picture(map.getKey(), map.getValue()));
			}
		});
	}

	private static void send(ServerPlayer player, Picture picture) {
		if (ServerPlayNetworking.canSend(player, Picture.TYPE)) {
			ServerPlayNetworking.send(player, picture);
		}
	}

	private static void start(MinecraftServer server) {
		for (int world : WORLDS) {
			ServerLevel level = server.getLevel(ZFighterSpace.DESTS[world].level());
			if (level == null) {
				continue;
			}
			Stacked.Ground ground;
			try {
				ground = Stacked.ground(level, level.dimension());
			} catch (RuntimeException e) {
				JaymosPowers.LOGGER.warn("A far world's map from deep space couldn't read {}'s ground", level.dimension().identifier(), e);
				continue;
			}
			HomeMap.Build making = new HomeMap.Build(server, ground, level.getSeed(),
				server.getWorldPath(LevelResource.ROOT).resolve(JaymosPowers.MOD_ID).resolve("far_map_" + world + ".bin"), SIZE, FarMap::spot, done -> {
					MADE.put(world, done);
					for (ServerPlayer player : server.getPlayerList().getPlayers()) {
						send(player, new Picture(world, done));
					}
				});
			BUILDS.add(making);
			making.start("Jaymo's Powers far world map " + world);
		}
	}
}
