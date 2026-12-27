package com.jaymospowers.power.chrono;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.power.chrono.future.Future;
import com.jaymospowers.power.chrono.future.FutureRuins;
import com.jaymospowers.power.zfighter.wroth.Wroth;
import com.jaymospowers.power.zfighter.wroth.WrothLand;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;

/**
 * What a runner sees through the window in the wormhole's wall: the land where they are about to come out. The tunnel's film
 * starts at once ({@link Bound} tells it which trip it is, for its colours) while that land's chunks load in the background,
 * never waited on; once they're in (and burnt or ruined, where the land is), their heights and map colours go to the client ({@link View}), which paints the picture.
 * The same chunks are the ones the runner lands in, so they are already there on arrival.
 */
public final class ChronoGlimpse {
	/** Columns across the glimpse, and the bytes of each: the top (2) and its colour, the ground under any leaves (2) and its colour. */
	public static final int SIZE = 64, CELL = 6;
	/** Chunks loaded round the landing (enough for {@link #SIZE}), and how long they are kept for the arrival (ticks). */
	private static final int CHUNKS = 2;
	private static final TicketType KEEP = new TicketType(ChronoWormhole.FILM_TICKS + 120L, TicketType.FLAG_LOADING);
	/** Under a roof: how far over the feet the look down starts, how far down it goes, and how high a wall is shown (blocks). */
	private static final int ROOM = 5, DROP = 32, WALL = 16;
	/** A roof this far over the feet (blocks) makes the landing an inside one. */
	private static final int HEADROOM = 4;
	private static final int DARK = 0x07070C;
	/** How often land still burning or falling to ruin is looked at again (ticks). */
	private static final int LOOK_AGAIN = 2;

	private ChronoGlimpse() {
	}

	/** Server to client: the film about to play is a trip of this {@code kind} ({@code ChronoWormhole.FATE_*}), which this player {@code leads} or only follows. */
	public record Bound(int kind, boolean leads) implements CustomPacketPayload {
		public static final Type<Bound> TYPE = new Type<>(JaymosPowers.id("chrono_wormhole_bound"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Bound> CODEC =
			CustomPacketPayload.codec((p, buf) -> {
				buf.writeVarInt(p.kind);
				buf.writeBoolean(p.leads);
			}, buf -> new Bound(buf.readVarInt(), buf.readBoolean()));

		@Override
		public Type<Bound> type() {
			return TYPE;
		}
	}

	/** Server to client: the trip is over, so its film is too (the leader went through the window early). */
	public record Landed() implements CustomPacketPayload {
		public static final Type<Landed> TYPE = new Type<>(JaymosPowers.id("chrono_wormhole_landed"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Landed> CODEC = StreamCodec.unit(new Landed());

		@Override
		public Type<Landed> type() {
			return TYPE;
		}
	}

	/**
	 * Server to client: the land round the landing, {@link #SIZE} rows (north to south) of {@link #SIZE} columns, heights
	 * counted from the runner's feet. {@code yaw} is the way they will face, {@code light} how bright its sky is (0-100).
	 */
	public record View(float yaw, int sky, int fog, int light, byte[] cells) implements CustomPacketPayload {
		public static final Type<View> TYPE = new Type<>(JaymosPowers.id("chrono_wormhole_view"));
		public static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeFloat(p.yaw);
				buf.writeInt(p.sky);
				buf.writeInt(p.fog);
				buf.writeVarInt(p.light);
				buf.writeByteArray(p.cells);
			},
			buf -> new View(buf.readFloat(), buf.readInt(), buf.readInt(), buf.readVarInt(), buf.readByteArray(SIZE * SIZE * CELL)));

		@Override
		public Type<View> type() {
			return TYPE;
		}

		/** The highest block of column ({@code i}, {@code j}), leaves and water included, from the feet. */
		public int top(int i, int j) {
			return this.height((j * SIZE + i) * CELL);
		}

		/** The ground of column ({@code i}, {@code j}) under any leaves, from the feet. */
		public int floor(int i, int j) {
			return this.height((j * SIZE + i) * CELL + 3);
		}

		/** The map colour of the top or, {@code under}, of the ground (an id). */
		public int colour(int i, int j, boolean under) {
			return this.cells[(j * SIZE + i) * CELL + (under ? 5 : 2)] & 0xFF;
		}

		private int height(int at) {
			return (short)((this.cells[at] & 0xFF) << 8 | this.cells[at + 1] & 0xFF);
		}
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Bound.TYPE, Bound.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(View.TYPE, View.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Landed.TYPE, Landed.CODEC);
	}

	/** Tells {@code player}'s film which trip it is, and whether it's theirs to steer. Send it just before the film. */
	static void bound(ServerPlayer player, int kind, boolean leads) {
		if (ServerPlayNetworking.canSend(player, Bound.TYPE)) {
			ServerPlayNetworking.send(player, new Bound(kind, leads));
		}
	}

	/** Ends {@code player}'s tunnel, if it still plays: their trip is over. */
	static void landed(ServerPlayer player) {
		if (ServerPlayNetworking.canSend(player, Landed.TYPE)) {
			ServerPlayNetworking.send(player, new Landed());
		}
	}

	/** Loads the land round {@code at} and shows it to {@code player} if they're still on their way; {@code ground}: they land on the ground there, whatever {@code at}'s height. */
	public static void show(ServerPlayer player, ServerLevel to, Vec3 at, boolean ground, float yaw) {
		if (!ServerPlayNetworking.canSend(player, View.TYPE)) {
			return;
		}
		BlockPos spot = BlockPos.containing(at);
		to.getChunkSource().addTicketAndLoadWithRadius(KEEP, ChunkPos.containing(spot), CHUNKS).thenRunAsync(() -> look(player, to, spot, ground, yaw), to.getServer()).exceptionally(e -> {
			JaymosPowers.LOGGER.warn("The wormhole's window couldn't show where it leads", e);
			return null;
		});
	}

	/** Sends the land round {@code spot} once it's as they will find it, unless their trip ends first. */
	private static void look(ServerPlayer player, ServerLevel to, BlockPos spot, boolean ground, float yaw) {
		int half = SIZE / 2;
		if (player.hasDisconnected() || !ChronoWormhole.inTrip(player)
			|| !Loaded.made(to, spot.getX() - half, spot.getZ() - half, spot.getX() + half - 1, spot.getZ() + half - 1)) {
			return;
		}
		if (changing(to, spot)) {
			UltimateFilm.later(player, LOOK_AGAIN, p -> look(p, to, spot, ground, yaw));
			return;
		}
		BlockPos feet = ground ? to.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spot) : spot;
		ServerPlayNetworking.send(player, read(to, feet, yaw));
	}

	/** Whether any of the land round {@code spot} is still to burn (the Wroth) or fall to ruin (the future): both start as they were before, a few chunks a tick. */
	private static boolean changing(ServerLevel level, BlockPos spot) {
		boolean wroth = level.dimension() == Wroth.LEVEL;
		if (!wroth && level.dimension() != Future.FUTURE) {
			return false;
		}
		ChunkPos middle = ChunkPos.containing(spot);
		for (int x = middle.x() - CHUNKS; x <= middle.x() + CHUNKS; x++) {
			for (int z = middle.z() - CHUNKS; z <= middle.z() + CHUNKS; z++) {
				ChunkPos pos = new ChunkPos(x, z);
				if (wroth ? WrothLand.waiting(pos) : FutureRuins.waiting(pos)) {
					return true;
				}
			}
		}
		return false;
	}

	/** The land round {@code feet}, whose chunks are loaded. */
	static View read(ServerLevel level, BlockPos feet, float yaw) {
		boolean inside = level.dimensionType().hasCeiling()
			|| feet.getY() + HEADROOM < level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.getX(), feet.getZ());
		byte[] cells = new byte[SIZE * SIZE * CELL];
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int j = 0; j < SIZE; j++) {
			for (int i = 0; i < SIZE; i++) {
				int x = feet.getX() - SIZE / 2 + i, z = feet.getZ() - SIZE / 2 + j;
				int top, floor;
				int topColour, floorColour;
				if (inside) {
					int y = feet.getY() + ROOM;
					boolean wall = colour(level, at.set(x, y, z)) != 0;
					for (int least = Math.max(level.getMinY(), feet.getY() - DROP); y > least && colour(level, at.set(x, y, z)) == 0; ) {
						y--;
					}
					topColour = floorColour = colour(level, at.set(x, y, z));
					top = floor = wall ? feet.getY() + WALL : y;
				} else {
					top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
					floor = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
					topColour = colour(level, at.set(x, top, z));
					floorColour = colour(level, at.set(x, floor, z));
				}
				int cell = (j * SIZE + i) * CELL;
				put(cells, cell, top - feet.getY(), topColour);
				put(cells, cell + 3, floor - feet.getY(), floorColour);
			}
		}
		if (inside) {
			return new View(yaw, DARK, DARK, 55, cells);
		}
		Vec3 eye = Vec3.atCenterOf(feet);
		var sky = level.environmentAttributes();
		return new View(yaw, ARGB.colorFromVector3f(sky.getValue(EnvironmentAttributes.SKY_COLOR, eye)) & 0xFFFFFF,
			ARGB.colorFromVector3f(sky.getValue(EnvironmentAttributes.FOG_COLOR, eye)) & 0xFFFFFF,
			Mth.clamp(Math.round(sky.getValue(EnvironmentAttributes.SKY_LIGHT_FACTOR, eye) * 100.0F), 0, 100), cells);
	}

	/** The map colour's id at {@code pos}: 0 for air, glass and the like. */
	private static int colour(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.isAir() ? MapColor.NONE.id : state.getMapColor(level, pos).id;
	}

	private static void put(byte[] cells, int at, int height, int colour) {
		int h = Mth.clamp(height, Short.MIN_VALUE, Short.MAX_VALUE);
		cells[at] = (byte)(h >> 8);
		cells[at + 1] = (byte)h;
		cells[at + 2] = (byte)colour;
	}
}
