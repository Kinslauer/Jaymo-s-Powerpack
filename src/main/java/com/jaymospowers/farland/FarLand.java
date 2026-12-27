package com.jaymospowers.farland;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.WorldStamp;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import org.jspecify.annotations.Nullable;

/**
 * Finished land out to {@link #CHUNKS} chunks, for the player's own Distant Horizons to draw (Andy's fast flight picks,
 * 2026-12-27: "Send it out to 1,000 blocks"). Distant Horizons on its own only shows a server's land after you've been
 * near it. The player's game asks for the chunks it doesn't have, the nearest first ({@code client.farland}), and the
 * server answers with a thin copy ({@link ThinLand}) read from the world's files: nothing is loaded, ticked or made for
 * it. A chunk that isn't finished is answered with nothing, and asked for again later.
 * <p>
 * Players' own land always comes first. Nothing is read while the server's ticks take {@link #BUSY_MS} or while any
 * player still has land to come in their view, and never more than one chunk each {@link #EVERY} ticks for everyone
 * together. The reading and thinning is done off the server's own thread, on one thread of low priority.
 */
public final class FarLand {
	/** how far out land is sent, in chunks: 1,024 blocks */
	public static final int CHUNKS = 64;
	/** the most chunks one ask may name */
	public static final int ASK = 32;
	/** ticks between chunks */
	static final int EVERY = 2;
	/** chunks being read at once */
	static final int AT_ONCE = 4;
	/** an average tick this long (ms) is a busy server; 50 is the most that keeps up */
	static final double BUSY_MS = 35;
	/** how often (ticks) players are looked at for land still to come */
	static final int LOOK_EVERY = 20;
	/** rings at the edge of a player's view that aren't waited for: the outer one fills last as a matter of course */
	static final int VIEW_EDGE = 1;

	/** Server to player, on joining: this server sends far land, and which world it's on ({@link WorldStamp}). */
	public record Offer(String world) implements CustomPacketPayload {
		public static final Type<Offer> TYPE = new Type<>(JaymosPowers.id("far_land_offer"));
		public static final StreamCodec<ByteBuf, Offer> CODEC = ByteBufCodecs.stringUtf8(256).map(Offer::new, Offer::world);

		@Override
		public Type<Offer> type() {
			return TYPE;
		}
	}

	/** Player to server: the chunks wanted next, the first first. A new ask takes the place of what was left of the last. */
	public record Ask(List<Long> chunks) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(JaymosPowers.id("far_land_ask"));
		public static final StreamCodec<ByteBuf, Ask> CODEC = ByteBufCodecs.LONG.apply(ByteBufCodecs.list(ASK)).map(Ask::new, Ask::chunks);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/** Server to player: one chunk's thin copy, its sections {@code low} to {@code high}; no {@code land} for one not finished. */
	public record Land(long chunk, int low, int high, byte[] land) implements CustomPacketPayload {
		public static final Type<Land> TYPE = new Type<>(JaymosPowers.id("far_land"));
		public static final StreamCodec<ByteBuf, Land> CODEC = StreamCodec.composite(ByteBufCodecs.LONG, Land::chunk, ByteBufCodecs.VAR_INT, Land::low,
			ByteBufCodecs.VAR_INT, Land::high, ByteBufCodecs.BYTE_ARRAY, Land::land, Land::new);

		@Override
		public Type<Land> type() {
			return TYPE;
		}
	}

	private static final byte[] NONE = new byte[0];
	/** What each player has asked for and not had yet. */
	private static final Map<UUID, LongArrayFIFOQueue> ASKED = new HashMap<>();
	/** Whose turn it is among them. */
	private static int turn;
	private static int reading;
	private static boolean waiting;
	private static @Nullable ExecutorService thinner;
	private static @Nullable PalettedContainerFactory containers;

	private FarLand() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Offer.TYPE, Offer.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Land.TYPE, Land.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (payload, context) -> asked(context.player(), payload.chunks()));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			if (server.isDedicatedServer() && ServerPlayNetworking.canSend(handler, Offer.TYPE)) {
				sender.sendPacket(new Offer(WorldStamp.current()));
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ASKED.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ASKED.clear();
			reading = 0;
			containers = null;
			if (thinner != null) {
				thinner.shutdownNow();
				thinner = null;
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(FarLand::tick);
	}

	private static void asked(final ServerPlayer player, final List<Long> chunks) {
		final LongArrayFIFOQueue queue = new LongArrayFIFOQueue(ASK);
		final ChunkPos at = player.chunkPosition();
		for (final long chunk : chunks) {
			// (a little over, for how far they've gone since they asked)
			if (Math.abs(ChunkPos.getX(chunk) - at.x()) <= CHUNKS + 8 && Math.abs(ChunkPos.getZ(chunk) - at.z()) <= CHUNKS + 8) {
				queue.enqueue(chunk);
			}
		}
		ASKED.put(player.getUUID(), queue);
	}

	private static void tick(final MinecraftServer server) {
		if (ASKED.isEmpty()) {
			return;
		}
		final int now = server.getTickCount();
		if (now % LOOK_EVERY == 0) {
			waiting = server.getPlayerList().getPlayers().stream().anyMatch(FarLand::waits);
		}
		if (now % EVERY != 0 || waiting || reading >= AT_ONCE || server.getAverageTickTimeNanos() > BUSY_MS * 1.0e6) {
			return;
		}
		final List<ServerPlayer> asking = new ArrayList<>();
		for (final ServerPlayer player : server.getPlayerList().getPlayers()) {
			final LongArrayFIFOQueue queue = ASKED.get(player.getUUID());
			if (queue != null && !queue.isEmpty()) {
				asking.add(player);
			}
		}
		if (!asking.isEmpty()) {
			final ServerPlayer player = asking.get(Math.floorMod(turn++, asking.size()));
			send(server, player, ASKED.get(player.getUUID()).dequeueLong());
		}
	}

	/** Whether {@code player} still has land to come in their view. */
	private static boolean waits(final ServerPlayer player) {
		final int reach = Math.max(2, Math.min(player.requestedViewDistance(), player.level().getServer().getPlayerList().getViewDistance()) - VIEW_EDGE);
		final ChunkPos at = player.chunkPosition();
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				if (dx * dx + dz * dz <= reach * reach && player.level().getChunkSource().getChunkNow(at.x() + dx, at.z() + dz) == null) {
					return true;
				}
			}
		}
		return false;
	}

	private static void send(final MinecraftServer server, final ServerPlayer player, final long chunk) {
		final ServerLevel level = server.overworld();
		if (thinner == null) {
			thinner = Executors.newSingleThreadExecutor(task -> {
				final Thread thread = new Thread(task, "Jaymo's Powers far land");
				thread.setDaemon(true);
				thread.setPriority(Thread.MIN_PRIORITY);
				return thread;
			});
			containers = PalettedContainerFactory.create(level.registryAccess());
		}
		final PalettedContainerFactory kinds = containers;
		final int[] band = ThinLand.band(level);
		reading++;
		level.getChunkSource().chunkMap.read(ChunkPos.unpack(chunk))
			.thenApplyAsync(saved -> saved.map(tag -> thin(level, kinds, tag, band[0], band[1])).orElse(NONE), thinner)
			.exceptionally(e -> {
				JaymosPowers.LOGGER.debug("Couldn't read far land at {}", ChunkPos.unpack(chunk), e);
				return NONE;
			}).thenAcceptAsync(land -> {
				reading--;
				if (!player.hasDisconnected() && ServerPlayNetworking.canSend(player, Land.TYPE)) {
					ServerPlayNetworking.send(player, new Land(chunk, band[0], band[1], land));
				}
			}, server);
	}

	/** The thin copy of a saved chunk, or nothing if it isn't finished or was saved by another version of the game. */
	static byte[] thin(final Level level, final PalettedContainerFactory kinds, final CompoundTag saved, final int low, final int high) {
		if (!saved.getStringOr("Status", "").equals("minecraft:full")
			|| NbtUtils.getDataVersion(saved, 0) != SharedConstants.getCurrentVersion().dataVersion().version()) {
			return NONE;
		}
		final SerializableChunkData chunk = SerializableChunkData.parse(level, kinds, saved);
		if (chunk == null) {
			return NONE;
		}
		final LevelChunkSection[] sections = new LevelChunkSection[level.getSectionsCount()];
		for (final SerializableChunkData.SectionData part : chunk.sectionData()) {
			final int i = level.getSectionIndexFromSectionY(part.y());
			if (i >= 0 && i < sections.length) {
				sections[i] = part.chunkSection();
			}
		}
		final FriendlyByteBuf to = new FriendlyByteBuf(Unpooled.buffer(8192));
		try {
			ThinLand.write(to, sections, low, high, level);
			final byte[] land = new byte[to.readableBytes()];
			to.readBytes(land);
			return land;
		} finally {
			to.release();
		}
	}
}
