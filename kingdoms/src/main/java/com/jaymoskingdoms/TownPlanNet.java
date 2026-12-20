package com.jaymoskingdoms;

import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

/**
 * The payloads of a realm's town plan ({@link TownPlan} on the server, {@code TownPlanScreen} on the client): the plan
 * itself (its land, what stands and is going up on it, its plots, its lines and markers), the ground drawn under it a
 * chunk at a time, the buildings that fit a plot, and what the screen asks for. The server decides everything and sends
 * the plan again with the answer.
 *
 * <p>New kinds of line and of marker (a sighting a scout brings back) need no new payload: {@link Line} and
 * {@link Marker} carry a kind, and {@link TownPlan#addLayer} and {@link TownPlan#addMarkers} add them. Streets have their
 * own ({@link Street}, {@link DrawStreet}): the screen picks one to remove, and draws each its own width.
 */
public final class TownPlanNet {
	/** What the screen asks for: the plan sent again; a plot marked, given a building, cleared; a chunk claimed. */
	public static final int REFRESH = 0, MARK = 1, CHOOSE = 2, CLEAR = 3, CLAIM = 4;
	/** The buildings that fit plot {@code a}; the plan shut; plot {@code a} left to the builders to decide. */
	public static final int CHOICES = 5, CLOSE = 6, ANY = 7;
	/** Street {@code a} taken off the plan ({@link Streets}; a street is drawn with {@link DrawStreet}). */
	public static final int REMOVE_STREET = 8;
	/** A street's state on the plan: its way being found, waiting for the builders, being laid, laid, no way found. */
	public static final int STREET_ROUTING = 0, STREET_WAITING = 1, STREET_LAYING = 2, STREET_LAID = 3, STREET_FAILED = 4;
	/** A street's widths, and the most points a drawn one has ({@link Streets}). */
	public static final int STREET_NARROW = Streets.NARROW, STREET_WIDE = Streets.WIDE, STREET_POINTS = Streets.MOST_POINTS;
	/** A plot's state on the plan. */
	public static final int WAITING = 0, BUILDING = 1, BUILT = 2;
	/** A work's state: under way, waiting for materials, stopped (an attack or a war). */
	public static final int GOING = 0, SHORT = 1, PAUSED = 2;
	/** A plot's least and greatest side, as {@link Plots} takes them. */
	public static final int PLOT_MIN = Plots.MIN_SIDE, PLOT_MAX = Plots.MAX_SIDE;
	/** One sample of ground every this many blocks: a chunk's tile is this many across. */
	public static final int STEP = 2, CELLS = 16 / STEP;
	/** The most of each a payload carries (more than any realm has; a payload past them is refused). */
	static final int MOST_BOXES = 2048, MOST_PLOTS = 256, MOST_LINES = 256, MOST_POINTS = 2048, MOST_MARKERS = 256, MOST_WORKS = 8,
		MOST_NEEDS = 6, MOST_CLAIMS = 8192, MOST_TILES = 512, MOST_CHOICES = 64, MOST_STREETS = 128;

	/** A thing on the plan with a footprint: its kind ({@code built}, {@code ruin}, {@code project}, {@code wall}, {@code gate}), what it is, its corners (inclusive). */
	public record Box(String kind, String label, int x0, int z0, int x1, int z1) {
		static void write(FriendlyByteBuf buf, Box b) {
			buf.writeUtf(b.kind, 32);
			buf.writeUtf(b.label, 128);
			buf.writeVarInt(b.x0);
			buf.writeVarInt(b.z0);
			buf.writeVarInt(b.x1);
			buf.writeVarInt(b.z1);
		}

		static Box read(FriendlyByteBuf buf) {
			return new Box(buf.readUtf(32), buf.readUtf(128), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
		}
	}

	/** A plot a lord marked: its id, corners, what's to go up on it ("" for whatever the builders decide), and its state. */
	public record Plot(int id, int x0, int z0, int x1, int z1, String building, int state) {
		static void write(FriendlyByteBuf buf, Plot p) {
			buf.writeVarInt(p.id);
			buf.writeVarInt(p.x0);
			buf.writeVarInt(p.z0);
			buf.writeVarInt(p.x1);
			buf.writeVarInt(p.z1);
			buf.writeUtf(p.building, 128);
			buf.writeVarInt(p.state);
		}

		static Plot read(FriendlyByteBuf buf) {
			return new Plot(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(128), buf.readVarInt());
		}

		public int width() {
			return this.x1 - this.x0 + 1;
		}

		public int depth() {
			return this.z1 - this.z0 + 1;
		}
	}

	/**
	 * A line on the plan: its kind ({@code road}, {@code wall}; a later street layer adds {@code street}), whether it
	 * closes on itself, and its points as x, z pairs (blocks).
	 */
	public record Line(String kind, boolean closed, int[] points) {
		static void write(FriendlyByteBuf buf, Line l) {
			buf.writeUtf(l.kind, 32);
			buf.writeBoolean(l.closed);
			buf.writeVarInt(l.points.length / 2);
			for (int v : l.points) {
				buf.writeVarInt(v);
			}
		}

		static Line read(FriendlyByteBuf buf) {
			String kind = buf.readUtf(32);
			boolean closed = buf.readBoolean();
			int n = count(buf, MOST_POINTS);
			int[] points = new int[n * 2];
			for (int i = 0; i < points.length; i++) {
				points[i] = buf.readVarInt();
			}
			return new Line(kind, closed, points);
		}
	}

	/**
	 * A street on the plan ({@link Streets}): its id, width, who planned it ({@link Streets#DRAWN}: the lords; else the town),
	 * its state ({@link #STREET_ROUTING}...), how far laid (percent), why it found no way ({@link Streets#NO_WAY}...), and its
	 * line as x, z pairs (blocks): the way it takes once found, the points it was drawn through before.
	 */
	public record Street(int id, int width, int kind, int state, int percent, int problem, int[] points) {
		static void write(FriendlyByteBuf buf, Street s) {
			buf.writeVarInt(s.id);
			buf.writeVarInt(s.width);
			buf.writeVarInt(s.kind);
			buf.writeVarInt(s.state);
			buf.writeVarInt(s.percent);
			buf.writeVarInt(s.problem);
			buf.writeVarInt(s.points.length / 2);
			for (int v : s.points) {
				buf.writeVarInt(v);
			}
		}

		static Street read(FriendlyByteBuf buf) {
			int id = buf.readVarInt(), width = buf.readVarInt(), kind = buf.readVarInt(), state = buf.readVarInt(), percent = buf.readVarInt(),
				problem = buf.readVarInt();
			int n = count(buf, MOST_POINTS);
			int[] points = new int[n * 2];
			for (int i = 0; i < points.length; i++) {
				points[i] = buf.readVarInt();
			}
			return new Street(id, width, kind, state, percent, problem, points);
		}

		public boolean drawn() {
			return this.kind == Streets.DRAWN;
		}
	}

	/** A mark on the plan: its kind (a sighting a scout reported, say), where (blocks) and when (game time). */
	public record Marker(String kind, int x, int z, long time) {
		static void write(FriendlyByteBuf buf, Marker m) {
			buf.writeUtf(m.kind, 32);
			buf.writeVarInt(m.x);
			buf.writeVarInt(m.z);
			buf.writeVarLong(m.time);
		}

		static Marker read(FriendlyByteBuf buf) {
			return new Marker(buf.readUtf(32), buf.readVarInt(), buf.readVarInt(), buf.readVarLong());
		}
	}

	/** One material a work still needs, and how many. */
	public record Need(ItemStack item, int count) {
	}

	/**
	 * What the builders are putting up: the building, its footprint, its stage ({@link Works#STAKE}...), how far along
	 * (percent), its state ({@link #GOING}...) and what it still needs, most first.
	 */
	public record Work(String entry, int x0, int z0, int x1, int z1, int stage, int percent, int state, List<Need> needs) {
	}

	/**
	 * Server to client: open (or refresh) realm {@code realm}'s town plan. {@code editable}: the player may change it (a
	 * lord, the sovereign); {@code canClaim}: it may also claim land ({@code claimable}: the chunks it may claim now, at
	 * {@code claimCost} each from its {@code treasury}). The plan covers chunks {@code minCx..maxCx},
	 * {@code minCz..maxCz}; {@code claims}: the realm's land; {@code table}: the mason's table it was opened from, if any;
	 * {@code next}: what the builders would put up next when nothing is under way ("" for nothing); {@code note}: the last
	 * answer; {@code streets}: its streets.
	 */
	public record Open(int realm, String name, int colour, boolean editable, boolean canClaim, long treasury, int claimCost, int minCx, int minCz,
		int maxCx, int maxCz, List<Long> claims, List<Long> claimable, int seatX, int seatZ, Optional<BlockPos> store, Optional<BlockPos> table,
		List<Box> boxes, List<Plot> plots, List<Line> lines, List<Marker> markers, List<Work> works, String next, Component note, List<Street> streets)
		implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(JaymosKingdoms.id("town_plan_open"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.realm);
			buf.writeUtf(p.name, 128);
			buf.writeInt(p.colour);
			buf.writeBoolean(p.editable);
			buf.writeBoolean(p.canClaim);
			buf.writeVarLong(p.treasury);
			buf.writeVarInt(p.claimCost);
			buf.writeVarInt(p.minCx);
			buf.writeVarInt(p.minCz);
			buf.writeVarInt(p.maxCx);
			buf.writeVarInt(p.maxCz);
			buf.writeVarInt(p.claims.size());
			for (long c : p.claims) {
				buf.writeLong(c);
			}
			buf.writeVarInt(p.claimable.size());
			for (long c : p.claimable) {
				buf.writeLong(c);
			}
			buf.writeVarInt(p.seatX);
			buf.writeVarInt(p.seatZ);
			buf.writeOptional(p.store, BlockPos.STREAM_CODEC);
			buf.writeOptional(p.table, BlockPos.STREAM_CODEC);
			buf.writeVarInt(p.boxes.size());
			p.boxes.forEach(b -> Box.write(buf, b));
			buf.writeVarInt(p.plots.size());
			p.plots.forEach(x -> Plot.write(buf, x));
			buf.writeVarInt(p.lines.size());
			p.lines.forEach(l -> Line.write(buf, l));
			buf.writeVarInt(p.markers.size());
			p.markers.forEach(m -> Marker.write(buf, m));
			buf.writeVarInt(p.works.size());
			for (Work w : p.works) {
				buf.writeUtf(w.entry, 128);
				buf.writeVarInt(w.x0);
				buf.writeVarInt(w.z0);
				buf.writeVarInt(w.x1);
				buf.writeVarInt(w.z1);
				buf.writeVarInt(w.stage);
				buf.writeVarInt(w.percent);
				buf.writeVarInt(w.state);
				buf.writeVarInt(w.needs.size());
				for (Need n : w.needs) {
					ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, n.item);
					buf.writeVarInt(n.count);
				}
			}
			buf.writeUtf(p.next, 128);
			ComponentSerialization.STREAM_CODEC.encode(buf, p.note);
			buf.writeVarInt(p.streets.size());
			p.streets.forEach(x -> Street.write(buf, x));
		}, buf -> {
			int realm = buf.readVarInt();
			String name = buf.readUtf(128);
			int colour = buf.readInt();
			boolean editable = buf.readBoolean(), canClaim = buf.readBoolean();
			long treasury = buf.readVarLong();
			int claimCost = buf.readVarInt();
			int minCx = buf.readVarInt(), minCz = buf.readVarInt(), maxCx = buf.readVarInt(), maxCz = buf.readVarInt();
			List<Long> claims = new ArrayList<>();
			for (int i = count(buf, MOST_CLAIMS); i > 0; i--) {
				claims.add(buf.readLong());
			}
			List<Long> claimable = new ArrayList<>();
			for (int i = count(buf, MOST_CLAIMS); i > 0; i--) {
				claimable.add(buf.readLong());
			}
			int seatX = buf.readVarInt(), seatZ = buf.readVarInt();
			Optional<BlockPos> store = buf.readOptional(BlockPos.STREAM_CODEC);
			Optional<BlockPos> table = buf.readOptional(BlockPos.STREAM_CODEC);
			List<Box> boxes = new ArrayList<>();
			for (int i = count(buf, MOST_BOXES); i > 0; i--) {
				boxes.add(Box.read(buf));
			}
			List<Plot> plots = new ArrayList<>();
			for (int i = count(buf, MOST_PLOTS); i > 0; i--) {
				plots.add(Plot.read(buf));
			}
			List<Line> lines = new ArrayList<>();
			for (int i = count(buf, MOST_LINES); i > 0; i--) {
				lines.add(Line.read(buf));
			}
			List<Marker> markers = new ArrayList<>();
			for (int i = count(buf, MOST_MARKERS); i > 0; i--) {
				markers.add(Marker.read(buf));
			}
			List<Work> works = new ArrayList<>();
			for (int i = count(buf, MOST_WORKS); i > 0; i--) {
				String entry = buf.readUtf(128);
				int x0 = buf.readVarInt(), z0 = buf.readVarInt(), x1 = buf.readVarInt(), z1 = buf.readVarInt();
				int stage = buf.readVarInt(), percent = buf.readVarInt(), state = buf.readVarInt();
				List<Need> needs = new ArrayList<>();
				for (int k = count(buf, MOST_NEEDS); k > 0; k--) {
					needs.add(new Need(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf), buf.readVarInt()));
				}
				works.add(new Work(entry, x0, z0, x1, z1, stage, percent, state, needs));
			}
			String next = buf.readUtf(128);
			Component note = ComponentSerialization.STREAM_CODEC.decode(buf);
			List<Street> streets = new ArrayList<>();
			for (int i = count(buf, MOST_STREETS); i > 0; i--) {
				streets.add(Street.read(buf));
			}
			return new Open(realm, name, colour, editable, canClaim, treasury, claimCost, minCx, minCz, maxCx, maxCz, claims, claimable, seatX, seatZ,
				store, table, boxes, plots, lines, markers, works, next, note, streets);
		});

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/**
	 * Server to client: ground under realm {@code realm}'s plan, a chunk at a time: each chunk ({@code ChunkPos} packed)
	 * and its {@link #CELLS} x {@link #CELLS} samples, row by row from the north-west, each a map colour packed as a vanilla
	 * map packs it (colour id times 4 plus brightness; 0 for nothing known).
	 */
	public record Tiles(int realm, List<Long> chunks, List<byte[]> colours) implements CustomPacketPayload {
		public static final Type<Tiles> TYPE = new Type<>(JaymosKingdoms.id("town_plan_tiles"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Tiles> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.realm);
			buf.writeVarInt(p.chunks.size());
			for (int i = 0; i < p.chunks.size(); i++) {
				buf.writeLong(p.chunks.get(i));
				buf.writeBytes(p.colours.get(i), 0, CELLS * CELLS);
			}
		}, buf -> {
			int realm = buf.readVarInt();
			int n = count(buf, MOST_TILES);
			List<Long> chunks = new ArrayList<>(n);
			List<byte[]> colours = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				chunks.add(buf.readLong());
				byte[] c = new byte[CELLS * CELLS];
				buf.readBytes(c);
				colours.add(c);
			}
			return new Tiles(realm, chunks, colours);
		});

		@Override
		public Type<Tiles> type() {
			return TYPE;
		}
	}

	/** Server to client: the buildings that fit plot {@code plot} of realm {@code realm}, growth order first. */
	public record Choices(int realm, int plot, List<String> ids) implements CustomPacketPayload {
		public static final Type<Choices> TYPE = new Type<>(JaymosKingdoms.id("town_plan_choices"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Choices> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.realm);
			buf.writeVarInt(p.plot);
			buf.writeVarInt(p.ids.size());
			p.ids.forEach(id -> buf.writeUtf(id, 128));
		}, buf -> {
			int realm = buf.readVarInt(), plot = buf.readVarInt();
			List<String> ids = new ArrayList<>();
			for (int i = count(buf, MOST_CHOICES); i > 0; i--) {
				ids.add(buf.readUtf(128));
			}
			return new Choices(realm, plot, ids);
		});

		@Override
		public Type<Choices> type() {
			return TYPE;
		}
	}

	/**
	 * Client to server: {@code action} on realm {@code realm}'s plan. MARK: corners {@code a, b} to {@code c, d} (x, z);
	 * CHOOSE: plot {@code a} gets building {@code name}; ANY, CLEAR, CHOICES: plot {@code a}; CLAIM: chunk {@code a, b};
	 * REMOVE_STREET: street {@code a}.
	 */
	public record Act(int realm, int action, int a, int b, int c, int d, String name) implements CustomPacketPayload {
		public static final Type<Act> TYPE = new Type<>(JaymosKingdoms.id("town_plan_act"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.realm);
			buf.writeVarInt(p.action);
			buf.writeVarInt(p.a);
			buf.writeVarInt(p.b);
			buf.writeVarInt(p.c);
			buf.writeVarInt(p.d);
			buf.writeUtf(p.name, 128);
		}, buf -> new Act(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(128)));

		@Override
		public Type<Act> type() {
			return TYPE;
		}
	}

	/**
	 * Client to server: a street drawn on realm {@code realm}'s plan, {@code width} wide ({@link #STREET_NARROW} or
	 * {@link #STREET_WIDE}), through {@code points} (x, z pairs, blocks), in the order clicked.
	 */
	public record DrawStreet(int realm, int width, int[] points) implements CustomPacketPayload {
		public static final Type<DrawStreet> TYPE = new Type<>(JaymosKingdoms.id("town_plan_street"));
		public static final StreamCodec<RegistryFriendlyByteBuf, DrawStreet> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.realm);
			buf.writeVarInt(p.width);
			buf.writeVarInt(p.points.length / 2);
			for (int v : p.points) {
				buf.writeVarInt(v);
			}
		}, buf -> {
			int realm = buf.readVarInt(), width = buf.readVarInt();
			int n = count(buf, STREET_POINTS);
			int[] points = new int[n * 2];
			for (int i = 0; i < points.length; i++) {
				points[i] = buf.readVarInt();
			}
			return new DrawStreet(realm, width, points);
		});

		@Override
		public Type<DrawStreet> type() {
			return TYPE;
		}
	}

	/** A list's length, refused past {@code most} (a payload no server of ours sends). */
	private static int count(FriendlyByteBuf buf, int most) {
		int n = buf.readVarInt();
		if (n < 0 || n > most) {
			throw new DecoderException("Town plan list of " + n + " (most " + most + ")");
		}
		return n;
	}

	private TownPlanNet() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Tiles.TYPE, Tiles.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Choices.TYPE, Choices.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Act.TYPE, Act.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(DrawStreet.TYPE, DrawStreet.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Act.TYPE, (payload, context) -> TownPlan.act(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(DrawStreet.TYPE, (payload, context) -> TownPlan.street(context.player(), payload));
	}
}
