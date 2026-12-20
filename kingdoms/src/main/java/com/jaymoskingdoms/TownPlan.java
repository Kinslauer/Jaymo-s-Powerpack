package com.jaymoskingdoms;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import org.jspecify.annotations.Nullable;

/**
 * A realm's town plan: a map of its land you plan its growth from (Villager Legion pick p1, ideas only). It opens from a
 * blank building plan used on the land of a realm (or village) you belong to, and from the "Town plan" button of a mason's
 * table standing on that land ({@link MasonTable}). Every member sees it; its lords and the one who wears its crown
 * ({@link Plots#mayMark}) change it:
 * <ul>
 * <li>drag out a plot for the builders ({@link Plots}: the same sizes and rules as stakes; on the plan never over the
 * realm's own buildings, what's going up, or its seat), pick what goes up on a plot from the buildings in its growth
 * order that fit ({@link Planner#eligible}) or leave it to the builders, or clear it;</li>
 * <li>claim a chunk bordering the realm's land, at {@link HavenGrowth#CLAIM_COST} from its treasury, within
 * the reach its land may ever have ({@link HavenGrowth#furthest}), unheld, and while it's at peace: the same price and
 * rules the realm's own growth claims by ({@link HavenGrowth#grow});</li>
 * <li>see what the builders are putting up, how far along and what they still need.</li>
 * </ul>
 * The ground is drawn from the server's loaded chunks, never waiting on one: a chunk's tile is read when a plan of its
 * realm is open and the chunk is loaded and unread (or read over {@link #STALE} ago), {@link #CHUNKS_PER_TICK} at most a
 * tick, kept per realm, and only a tile that changed is sent again to someone who has it ({@link TownPlanNet.Tiles}).
 * Land never loaded since the server started shows dark. Nothing is told in chat: answers show on the plan.
 */
public final class TownPlan {
	/** Chunks of ground shown round the realm's land; the most chunks across a plan shows (about the seat). */
	static final int MARGIN = 2, MOST_SIDE = 56;
	/** Chunks read a tick, for every plan open; how often the chunks wanted are looked over (ticks). */
	static final int CHUNKS_PER_TICK = 12;
	static final long REFILL_TICKS = 100L;
	/** A loaded chunk is read again after this long (ticks), while a plan of its realm is open. */
	static final long STALE = 1200L;
	/** How often tiles go out to an open plan (ticks), and the most in one payload. */
	static final int SEND_TICKS = 5, TILES_PER_PAYLOAD = 256;
	/** A plan not heard from for this long (ticks) is taken as shut (the screen asks again every few seconds). */
	static final long FORGOTTEN = 2400L;
	/** The least gap between one player's changes, and between the plan sent again on asking (ticks). */
	static final long ACT_GAP = 4L, REFRESH_GAP = 20L;
	/** Buildings in the growth order tried against a plot for its choices. */
	static final int CHOICE_TRIES = 32;
	/** Sides of the circle a village's own wall is drawn with. */
	static final int WALL_SIDES = 32;
	/** A road's points kept on the plan: every this many (they're 4 blocks apart). */
	static final int ROAD_EVERY = 2;

	/** A layer of lines on the plan (roads, walls; streets come as their own, {@link Streets#forPlan}). */
	@FunctionalInterface
	public interface Layer {
		void lines(ServerLevel level, Faction f, Area area, List<TownPlanNet.Line> out);
	}

	/** Marks on the plan (sightings a scout brings back, say): kind, where and when. */
	@FunctionalInterface
	public interface Markers {
		void markers(ServerLevel level, Faction f, Area area, List<TownPlanNet.Marker> out);
	}

	private static final List<Layer> LAYERS = new ArrayList<>(List.of(TownPlan::roads, TownPlan::walls));
	private static final List<Markers> MARKERS = new ArrayList<>();

	/** Adds a layer of lines every town plan draws. */
	public static void addLayer(Layer layer) {
		LAYERS.add(layer);
	}

	/** Adds marks every town plan shows. */
	public static void addMarkers(Markers markers) {
		MARKERS.add(markers);
	}

	/** The chunks a plan covers (inclusive). */
	public record Area(int minCx, int minCz, int maxCx, int maxCz) {
		public int minX() {
			return this.minCx << 4;
		}

		public int minZ() {
			return this.minCz << 4;
		}

		public int maxX() {
			return (this.maxCx << 4) + 15;
		}

		public int maxZ() {
			return (this.maxCz << 4) + 15;
		}

		public boolean holds(int x, int z) {
			return x >= minX() && x <= maxX() && z >= minZ() && z <= maxZ();
		}

		public boolean holdsChunk(int cx, int cz) {
			return cx >= this.minCx && cx <= this.maxCx && cz >= this.minCz && cz <= this.maxCz;
		}
	}

	/** One chunk's ground: its map colours, the ground's height under each (for a plot's floor), when it changed and was read. */
	private record Tile(byte[] colours, short[] floors, int stamp, long read) {
	}

	/** A realm's ground, kept while the server runs: its tiles, and the chunks waiting to be read. */
	private static final class Ground {
		final Map<Long, Tile> tiles = new HashMap<>();
		final ArrayDeque<Long> queue = new ArrayDeque<>();
		final Set<Long> queued = new HashSet<>();
		/** When its chunks were last looked over (ticks; far enough back that the first look is now). */
		long refilled = -REFILL_TICKS;
	}

	/** Someone with a plan open: its realm, the table it was opened from (null: a plan in hand), when last heard, last change. */
	private static final class Viewer {
		final int realm;
		final @Nullable BlockPos table;
		long heard;
		long acted = -ACT_GAP, refreshed = -REFRESH_GAP;

		Viewer(int realm, @Nullable BlockPos table, long heard) {
			this.realm = realm;
			this.table = table;
			this.heard = heard;
		}
	}

	private static final Map<Integer, Ground> GROUND = new HashMap<>();
	private static final Map<UUID, Viewer> VIEWERS = new HashMap<>();
	/** The tiles each player has (by realm, chunk → stamp), so only changed ones go again; dropped when they leave. */
	private static final Map<UUID, Map<Integer, Map<Long, Integer>>> SENT = new HashMap<>();

	private TownPlan() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TownPlan::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			VIEWERS.remove(handler.player.getUUID());
			SENT.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			GROUND.clear();
			VIEWERS.clear();
			SENT.clear();
		});
	}

	// ---- opening ----------------------------------------------------------------------------------------------------

	/** {@code player} may change {@code f}'s plan: a lord of it, its sovereign, or a creative player. */
	static boolean mayPlan(ServerPlayer player, Faction f) {
		return Plots.mayMark(player, f);
	}

	/** The faction whose land {@code pos} is in, if {@code player} belongs to it; null otherwise. */
	private static @Nullable Faction ownLand(ServerPlayer player, BlockPos pos) {
		MinecraftServer server = player.level().getServer();
		Faction f = Factions.at(server, player.level(), pos);
		return f == null || f.fallen() || !f.members().containsKey(player.getUUID()) ? null : f;
	}

	/** The realm whose plan the mason's table at {@code table} opens for {@code player} (it stands on their realm's land), or null. */
	static @Nullable Faction tableRealm(ServerPlayer player, BlockPos table) {
		return ownLand(player, table);
	}

	/** A blank building plan used: the plan of the land {@code player} stands on, if it's their realm's. False if not. */
	static boolean openFromPlan(ServerPlayer player) {
		Faction f = ownLand(player, player.blockPosition());
		if (f == null) {
			return false;
		}
		open(player, f, null);
		return true;
	}

	/** The mason's table at {@code table}'s Town plan button (the caller checked {@code player} is at the table). */
	static void openFromTable(ServerPlayer player, BlockPos table) {
		Faction f = tableRealm(player, table);
		if (f != null) {
			open(player, f, table.immutable());
		}
	}

	private static void open(ServerPlayer player, Faction f, @Nullable BlockPos table) {
		MinecraftServer server = player.level().getServer();
		long now = server.getTickCount();
		VIEWERS.put(player.getUUID(), new Viewer(f.id(), table, now));
		// (look over its chunks now, not at the next round)
		GROUND.computeIfAbsent(f.id(), k -> new Ground()).refilled = now - REFILL_TICKS;
		send(player, f, table, Component.empty());
	}

	// ---- what the screen asks -----------------------------------------------------------------------------------------

	static void act(ServerPlayer player, TownPlanNet.Act act) {
		MinecraftServer server = player.level().getServer();
		UUID id = player.getUUID();
		Viewer v = VIEWERS.get(id);
		if (v == null || v.realm != act.realm()) {
			return;
		}
		Faction f = Factions.get(server, v.realm);
		if (f == null || f.fallen() || !f.members().containsKey(id)) {
			VIEWERS.remove(id);
			return;
		}
		long now = server.getTickCount();
		v.heard = now;
		switch (act.action()) {
			case TownPlanNet.CLOSE -> {
				VIEWERS.remove(id);
				return;
			}
			case TownPlanNet.REFRESH -> {
				if (now - v.refreshed >= REFRESH_GAP) {
					v.refreshed = now;
					send(player, f, v.table, Component.empty());
				}
				return;
			}
			default -> {
			}
		}
		if (now - v.acted < ACT_GAP) {
			return;
		}
		v.acted = now;
		if (!mayPlan(player, f)) {
			send(player, f, v.table, Component.translatable("message.jaymoskingdoms.plot.lords_only", f.name()).withStyle(ChatFormatting.RED));
			return;
		}
		if (act.action() == TownPlanNet.CHOICES) {
			choices(player, f, act.a());
			return;
		}
		Component note = MasonTable.captured(() -> {
			switch (act.action()) {
				case TownPlanNet.MARK -> mark(player, f, act.a(), act.b(), act.c(), act.d());
				case TownPlanNet.CHOOSE -> withPlot(player, f, act.a(), plot -> Plots.choose(player, f, plot, act.name()));
				case TownPlanNet.ANY -> withPlot(player, f, act.a(), plot -> Plots.choose(player, f, plot, null));
				case TownPlanNet.CLEAR -> withPlot(player, f, act.a(), plot -> Plots.clear(player, f, plot));
				case TownPlanNet.CLAIM -> claim(player, f, act.a(), act.b());
				case TownPlanNet.REMOVE_STREET -> Streets.remove(player, f, act.a());
				default -> {
				}
			}
		});
		Faction now2 = Factions.get(server, f.id());
		send(player, now2 != null ? now2 : f, v.table, note);
	}

	/** A street drawn on the plan ({@link Streets#draw}): by a lord, the plan open, not too soon after the last change. */
	static void street(ServerPlayer player, TownPlanNet.DrawStreet draw) {
		MinecraftServer server = player.level().getServer();
		UUID id = player.getUUID();
		Viewer v = VIEWERS.get(id);
		if (v == null || v.realm != draw.realm()) {
			return;
		}
		Faction f = Factions.get(server, v.realm);
		if (f == null || f.fallen() || !f.members().containsKey(id)) {
			VIEWERS.remove(id);
			return;
		}
		long now = server.getTickCount();
		v.heard = now;
		if (now - v.acted < ACT_GAP) {
			return;
		}
		v.acted = now;
		if (!mayPlan(player, f)) {
			send(player, f, v.table, Component.translatable("message.jaymoskingdoms.plot.lords_only", f.name()).withStyle(ChatFormatting.RED));
			return;
		}
		Component note = MasonTable.captured(() -> Streets.draw(player, f, draw.width(), draw.points()));
		Faction now2 = Factions.get(server, f.id());
		send(player, now2 != null ? now2 : f, v.table, note);
	}

	private static void withPlot(ServerPlayer player, Faction f, int plotId, java.util.function.Consumer<Works.Plot> then) {
		Works.Plot plot = Works.of(player.level().getServer(), f.id()).plot(plotId);
		if (plot == null) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.town_plan.no_plot", plotId).withStyle(ChatFormatting.RED));
			return;
		}
		then.accept(plot);
	}

	/** Marks the plot between (ax, az) and (bx, bz) for {@code f}, on the ground's own height there. */
	private static void mark(ServerPlayer player, Faction f, int ax, int az, int bx, int bz) {
		MinecraftServer server = player.level().getServer();
		int x0 = Math.min(ax, bx), x1 = Math.max(ax, bx), z0 = Math.min(az, bz), z1 = Math.max(az, bz);
		int w = x1 - x0 + 1, d = z1 - z0 + 1;
		if (w < Plots.MIN_SIDE || d < Plots.MIN_SIDE || w > Plots.MAX_SIDE || d > Plots.MAX_SIDE) {
			// (refused there, with the sizes)
			Plots.markFromMap(player, f, new BlockPos(x0, 0, z0), new BlockPos(x1, 0, z1));
			return;
		}
		if (f.seat().getX() >= x0 && f.seat().getX() <= x1 && f.seat().getZ() >= z0 && f.seat().getZ() <= z1) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.town_plan.over_seat").withStyle(ChatFormatting.RED));
			return;
		}
		ServerLevel level = Factions.level(server);
		Works.Site works = Works.of(server, f.id());
		for (Works.Built b : works.built()) {
			if (b.ruined() == 0 && overlaps(x0, z0, x1, z1, b.min(), b.max())) {
				MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.town_plan.over_building", buildingName(b.entry()))
					.withStyle(ChatFormatting.RED));
				return;
			}
		}
		for (Works.Project p : works.projects()) {
			// (a street's stretch has no footprint: its columns are looked at below)
			Planner.Layout l = p.plot() >= 0 || Streets.ID.equals(p.entry()) ? null : Construction.layout(level, f, p);
			if (l != null && overlaps(x0, z0, x1, z1, l.min(), l.max())) {
				MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.town_plan.over_building", buildingName(p.entry()))
					.withStyle(ChatFormatting.RED));
				return;
			}
		}
		if (Streets.crosses(server, x0, z0, x1, z1)) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.streets.plot_over").withStyle(ChatFormatting.RED));
			return;
		}
		Integer floor = floor(level, f, (x0 + x1) / 2, (z0 + z1) / 2);
		if (floor == null) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.town_plan.unknown_ground").withStyle(ChatFormatting.RED));
			return;
		}
		Plots.markFromMap(player, f, new BlockPos(x0, floor, z0), new BlockPos(x1, floor, z1));
	}

	private static boolean overlaps(int x0, int z0, int x1, int z1, BlockPos min, BlockPos max) {
		return x0 <= max.getX() && x1 >= min.getX() && z0 <= max.getZ() && z1 >= min.getZ();
	}

	private static Component buildingName(String id) {
		return Component.translatableWithFallback("building.jaymoskingdoms." + id, id);
	}

	/** The ground's height at (x, z) in {@code f}'s band: read from the chunk if it's loaded, else from its tile; null if unknown. */
	private static @Nullable Integer floor(ServerLevel level, Faction f, int x, int z) {
		int[] band = band(level, f);
		LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (chunk != null) {
			int y = ground(chunk, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15, band[0], band[1]);
			return y < band[0] ? null : y;
		}
		Ground g = GROUND.get(f.id());
		Tile tile = g == null ? null : g.tiles.get(new ChunkPos(x >> 4, z >> 4).pack());
		if (tile == null) {
			return null;
		}
		short y = tile.floors()[((z & 15) / TownPlanNet.STEP) * TownPlanNet.CELLS + (x & 15) / TownPlanNet.STEP];
		return y == Short.MIN_VALUE ? null : (int)y;
	}

	// ---- land -------------------------------------------------------------------------------------------------------

	/** Every chunk held by a standing faction in {@code f}'s band but {@code f}, by chunk. */
	private static Map<Long, Faction> heldByOthers(MinecraftServer server, Faction f) {
		Map<Long, Faction> out = new HashMap<>();
		int band = Stacked.band(server, f.seat().getY());
		for (Faction other : Factions.all(server)) {
			if (other.id() != f.id() && !other.fallen() && Stacked.band(server, other.seat().getY()) == band) {
				for (long c : other.claims()) {
					out.put(c, other);
				}
			}
		}
		return out;
	}

	/** The chunks {@code f} may claim now: next to its land, unheld, within its reach, on the plan. */
	private static List<Long> claimable(MinecraftServer server, Faction f, Area area) {
		Set<Long> own = new HashSet<>(f.claims());
		Map<Long, Faction> taken = heldByOthers(server, f);
		ChunkPos seat = ChunkPos.containing(f.seat());
		int reach = HavenGrowth.furthest(f);
		Set<Long> out = new LinkedHashSet<>();
		int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
		for (long c : f.claims()) {
			int cx = ChunkPos.getX(c), cz = ChunkPos.getZ(c);
			for (int[] s : sides) {
				int nx = cx + s[0], nz = cz + s[1];
				long n = new ChunkPos(nx, nz).pack();
				if (!own.contains(n) && !taken.containsKey(n) && area.holdsChunk(nx, nz)
					&& Math.max(Math.abs(nx - seat.x()), Math.abs(nz - seat.z())) <= reach) {
					out.add(n);
				}
			}
		}
		return new ArrayList<>(out);
	}

	/** Claims chunk ({@code cx}, {@code cz}) for realm {@code f}, paid from its treasury, if every rule allows. */
	private static void claim(ServerPlayer player, Faction f, int cx, int cz) {
		MinecraftServer server = player.level().getServer();
		if (!f.type().isRealm()) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.town_plan.claim.realms_only").withStyle(ChatFormatting.RED));
			return;
		}
		if (!Economy.atPeace(server, f)) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.town_plan.claim.war").withStyle(ChatFormatting.RED));
			return;
		}
		long chunk = new ChunkPos(cx, cz).pack();
		if (f.claims().contains(chunk)) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.town_plan.claim.yours").withStyle(ChatFormatting.RED));
			return;
		}
		Faction other = heldByOthers(server, f).get(chunk);
		if (other != null) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.town_plan.claim.held", other.name()).withStyle(ChatFormatting.RED));
			return;
		}
		boolean next = false;
		for (long c : f.claims()) {
			if (Math.abs(ChunkPos.getX(c) - cx) + Math.abs(ChunkPos.getZ(c) - cz) == 1) {
				next = true;
				break;
			}
		}
		if (!next) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.town_plan.claim.not_next").withStyle(ChatFormatting.RED));
			return;
		}
		ChunkPos seat = ChunkPos.containing(f.seat());
		int reach = HavenGrowth.furthest(f);
		if (Math.max(Math.abs(cx - seat.x()), Math.abs(cz - seat.z())) > reach) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.town_plan.claim.too_far", reach).withStyle(ChatFormatting.RED));
			return;
		}
		long cost = HavenGrowth.CLAIM_COST;
		if (f.treasury() < cost) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.town_plan.claim.cost", cost, f.treasury()).withStyle(ChatFormatting.RED));
			return;
		}
		Faction after = Factions.update(server, f.id(), x -> {
			if (x.treasury() < cost || x.claims().contains(chunk)) {
				return x;
			}
			List<Long> claims = new ArrayList<>(x.claims());
			claims.add(chunk);
			return x.withTreasury(x.treasury() - cost).withClaims(claims);
		});
		if (after == null || !after.claims().contains(chunk)) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.town_plan.claim.cost", cost, f.treasury()).withStyle(ChatFormatting.RED));
			return;
		}
		JaymosKingdoms.LOGGER.info("{} claims chunk {},{} for {} from its treasury (its town plan, {})", f.name(), cx, cz, cost, player.getName().getString());
		MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.town_plan.claim.done", cost).withStyle(ChatFormatting.GREEN));
	}

	/** Sends {@code player} the buildings from {@code f}'s growth order that fit plot {@code plotId}. */
	private static void choices(ServerPlayer player, Faction f, int plotId) {
		MinecraftServer server = player.level().getServer();
		Works.Plot plot = Works.of(server, f.id()).plot(plotId);
		if (plot == null) {
			return;
		}
		ServerLevel level = Factions.level(server);
		List<String> ids = new ArrayList<>();
		int tried = 0;
		for (Blueprint.Entry e : Planner.eligible(server, f)) {
			if (ids.size() >= TownPlanNet.MOST_CHOICES || tried++ >= CHOICE_TRIES) {
				break;
			}
			try {
				Blueprint bp = e.maker().make(level, f, 0L);
				if (bp != null && Planner.onPlot(f, plot, bp) != null) {
					ids.add(e.id());
				}
			} catch (RuntimeException ex) {
				JaymosKingdoms.LOGGER.debug("Town plan: {} couldn't be drawn for plot {} of {}", e.id(), plotId, f.name(), ex);
			}
		}
		ServerPlayNetworking.send(player, new TownPlanNet.Choices(f.id(), plotId, ids));
	}

	// ---- the plan sent ------------------------------------------------------------------------------------------------

	/** The chunks {@code f}'s plan covers: its land and a margin, at most {@link #MOST_SIDE} across about its seat. */
	static Area area(Faction f) {
		ChunkPos seat = ChunkPos.containing(f.seat());
		int minX = seat.x(), maxX = seat.x(), minZ = seat.z(), maxZ = seat.z();
		if (f.claims().isEmpty()) {
			int r = Planner.NO_LAND_RADIUS / 16 + 1;
			minX -= r;
			maxX += r;
			minZ -= r;
			maxZ += r;
		}
		for (long c : f.claims()) {
			int x = ChunkPos.getX(c), z = ChunkPos.getZ(c);
			minX = Math.min(minX, x);
			maxX = Math.max(maxX, x);
			minZ = Math.min(minZ, z);
			maxZ = Math.max(maxZ, z);
		}
		int half = MOST_SIDE / 2;
		return new Area(Math.max(minX - MARGIN, seat.x() - half), Math.max(minZ - MARGIN, seat.z() - half), Math.min(maxX + MARGIN, seat.x() + half - 1),
			Math.min(maxZ + MARGIN, seat.z() + half - 1));
	}

	/** Sends {@code player} realm {@code f}'s plan, with {@code note} as the last answer. */
	private static void send(ServerPlayer player, Faction f, @Nullable BlockPos table, Component note) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = Factions.level(server);
		Area area = area(f);
		boolean editable = mayPlan(player, f);
		boolean canClaim = editable && f.type().isRealm();
		Works.Site works = Works.of(server, f.id());
		List<TownPlanNet.Box> boxes = new ArrayList<>();
		for (Works.Built b : works.built()) {
			if (boxes.size() >= TownPlanNet.MOST_BOXES / 2) {
				break;
			}
			if (area.holds(b.min().getX(), b.min().getZ()) || area.holds(b.max().getX(), b.max().getZ())) {
				String kind = b.ruined() != 0 ? "ruin" : "gatehouse".equals(b.entry()) ? "gate" : Enclosure.piece(b.entry()) ? "wall" : "built";
				boxes.add(new TownPlanNet.Box(kind, b.entry(), b.min().getX(), b.min().getZ(), b.max().getX(), b.max().getZ()));
			}
		}
		List<TownPlanNet.Work> workList = new ArrayList<>();
		boolean peace = Economy.atPeace(server, f);
		for (Works.Project p : works.projects()) {
			Planner.Layout l = Construction.layout(level, f, p);
			if (l == null) {
				continue;
			}
			if (!l.street()) {
				// (a street's stretch shows as its street, not a box)
				boxes.add(new TownPlanNet.Box("project", p.entry(), l.min().getX(), l.min().getZ(), l.max().getX(), l.max().getZ()));
			}
			if (workList.size() >= TownPlanNet.MOST_WORKS) {
				continue;
			}
			// (how far along, as the builders count it)
			int total = l.columns() + l.ops().size();
			int done = p.stage() == Works.BUILD ? l.columns() + p.index() : p.stage() == Works.PREP ? p.index() : 0;
			int state = !peace ? TownPlanNet.PAUSED : Construction.waiting(level, f) ? TownPlanNet.SHORT : TownPlanNet.GOING;
			List<TownPlanNet.Need> needs = new ArrayList<>();
			Construction.remaining(level, f, p).entrySet().stream().filter(e -> e.getValue() > 0)
				.sorted(Map.Entry.<Item, Integer>comparingByValue().reversed()).limit(TownPlanNet.MOST_NEEDS)
				.forEach(e -> needs.add(new TownPlanNet.Need(new ItemStack(e.getKey()), e.getValue())));
			workList.add(new TownPlanNet.Work(p.entry(), l.min().getX(), l.min().getZ(), l.max().getX(), l.max().getZ(), p.stage(),
				Math.min(100, 100 * done / Math.max(1, total)), state, needs));
		}
		List<TownPlanNet.Plot> plots = new ArrayList<>();
		for (Works.Plot p : works.plots()) {
			if (plots.size() >= TownPlanNet.MOST_PLOTS) {
				break;
			}
			int state = p.done() ? TownPlanNet.BUILT
				: works.projects().stream().anyMatch(x -> x.plot() == p.id()) ? TownPlanNet.BUILDING : TownPlanNet.WAITING;
			plots.add(new TownPlanNet.Plot(p.id(), p.min().getX(), p.min().getZ(), p.max().getX(), p.max().getZ(), p.building().orElse(""), state));
		}
		List<TownPlanNet.Line> lines = new ArrayList<>();
		for (Layer layer : LAYERS) {
			layer.lines(level, f, area, lines);
		}
		if (lines.size() > TownPlanNet.MOST_LINES) {
			lines = new ArrayList<>(lines.subList(0, TownPlanNet.MOST_LINES));
		}
		List<TownPlanNet.Marker> markers = new ArrayList<>();
		for (Markers m : MARKERS) {
			m.markers(level, f, area, markers);
		}
		if (markers.size() > TownPlanNet.MOST_MARKERS) {
			markers = new ArrayList<>(markers.subList(0, TownPlanNet.MOST_MARKERS));
		}
		String next = "";
		if (works.projects().isEmpty()) {
			List<Blueprint.Entry> eligible = Planner.eligible(server, f);
			next = eligible.isEmpty() ? "" : eligible.getFirst().id();
		}
		List<Long> claims = f.claims().size() > TownPlanNet.MOST_CLAIMS ? f.claims().subList(0, TownPlanNet.MOST_CLAIMS) : f.claims();
		List<Long> claimable = canClaim ? claimable(server, f, area) : List.of();
		int colour = 0xFF000000 | f.color().getTextureDiffuseColor() & 0xFFFFFF;
		ServerPlayNetworking.send(player, new TownPlanNet.Open(f.id(), f.name(), colour, editable, canClaim, f.treasury(), HavenGrowth.CLAIM_COST,
			area.minCx(), area.minCz(), area.maxCx(), area.maxCz(), claims, claimable, f.seat().getX(), f.seat().getZ(), f.holdings().depot(),
			Optional.ofNullable(table), boxes, plots, lines, markers, workList, next, note, Streets.forPlan(level, f)));
	}

	/** The King's Roads through the plan, as runs of points inside it. */
	private static void roads(ServerLevel level, Faction f, Area area, List<TownPlanNet.Line> out) {
		for (Roads.Road road : Roads.network(level.getServer()).roads()) {
			List<Long> pts = road.points();
			List<Integer> run = new ArrayList<>();
			for (int i = 0; i < pts.size(); i++) {
				BlockPos p = BlockPos.of(pts.get(i));
				boolean in = area.holds(p.getX(), p.getZ());
				if (in && (i % ROAD_EVERY == 0 || i == pts.size() - 1 || run.isEmpty()) && run.size() / 2 < TownPlanNet.MOST_POINTS) {
					run.add(p.getX());
					run.add(p.getZ());
				}
				if (!in || i == pts.size() - 1) {
					if (run.size() >= 4) {
						out.add(new TownPlanNet.Line("road", false, run.stream().mapToInt(Integer::intValue).toArray()));
					}
					run.clear();
				}
			}
		}
	}

	/** The realm's wall: the ring laid out for its builders' wall ({@link Enclosure}), or a walled village's own round wall ({@link WalledTowns}). */
	private static void walls(ServerLevel level, Faction f, Area area, List<TownPlanNet.Line> out) {
		List<Integer> wall = Works.of(level.getServer(), f.id()).wall();
		if (wall.size() == 4) {
			int x0 = wall.get(0), z0 = wall.get(1), x1 = wall.get(2), z1 = wall.get(3);
			out.add(new TownPlanNet.Line("wall", true, new int[] {x0, z0, x1, z0, x1, z1, x0, z1}));
		}
		if (WalledTowns.walled(level.getServer(), f)) {
			int r = WalledTowns.radius(level, f);
			if (r > 0) {
				int[] pts = new int[WALL_SIDES * 2];
				for (int i = 0; i < WALL_SIDES; i++) {
					double a = Math.PI * 2 * i / WALL_SIDES;
					pts[i * 2] = f.seat().getX() + (int)Math.round(Math.sin(a) * r);
					pts[i * 2 + 1] = f.seat().getZ() + (int)Math.round(-Math.cos(a) * r);
				}
				out.add(new TownPlanNet.Line("wall", true, pts));
			}
		}
	}

	// ---- the ground -------------------------------------------------------------------------------------------------

	/** {@code f}'s band of the world (its seat's: in a stacked world, the land under the sky, not an island over it): {lowest, highest}. */
	private static int[] band(ServerLevel level, Faction f) {
		MinecraftServer server = level.getServer();
		ResourceKey<Level> realm = Stacked.realm(level, f.seat().getY());
		return new int[] {Stacked.minY(server, realm), Stacked.maxY(server, realm)};
	}

	private static void tick(MinecraftServer server) {
		if (VIEWERS.isEmpty()) {
			return;
		}
		long now = server.getTickCount();
		ServerLevel level = Factions.level(server);
		VIEWERS.entrySet().removeIf(e -> now - e.getValue().heard > FORGOTTEN || server.getPlayerList().getPlayer(e.getKey()) == null);
		Set<Integer> realms = new LinkedHashSet<>();
		for (Viewer v : VIEWERS.values()) {
			realms.add(v.realm);
		}
		int budget = CHUNKS_PER_TICK;
		for (int realm : realms) {
			Faction f = Factions.get(server, realm);
			if (f == null || f.fallen()) {
				continue;
			}
			Ground g = GROUND.computeIfAbsent(realm, k -> new Ground());
			if (now - g.refilled >= REFILL_TICKS) {
				refill(level, f, g, now);
			}
			if (budget > 0 && !g.queue.isEmpty()) {
				budget = read(level, f, g, budget, now);
			}
		}
		if (now % SEND_TICKS == 0) {
			for (Map.Entry<UUID, Viewer> e : VIEWERS.entrySet()) {
				ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
				Ground g = GROUND.get(e.getValue().realm);
				if (player != null && g != null) {
					sendTiles(player, e.getValue().realm, g);
				}
			}
		}
	}

	/** Queues the plan's loaded chunks not yet read (or read long ago), and forgets tiles that have fallen off the plan. */
	private static void refill(ServerLevel level, Faction f, Ground g, long now) {
		g.refilled = now;
		Area area = area(f);
		g.tiles.keySet().removeIf(c -> !area.holdsChunk(ChunkPos.getX(c), ChunkPos.getZ(c)));
		for (int cx = area.minCx(); cx <= area.maxCx(); cx++) {
			for (int cz = area.minCz(); cz <= area.maxCz(); cz++) {
				if (level.getChunkSource().getChunkNow(cx, cz) == null) {
					continue;
				}
				long key = new ChunkPos(cx, cz).pack();
				Tile t = g.tiles.get(key);
				if ((t == null || now - t.read() >= STALE) && g.queued.add(key)) {
					g.queue.add(key);
				}
			}
		}
	}

	/** Reads up to {@code budget} queued chunks of {@code g} that are still loaded; returns the budget left. */
	private static int read(ServerLevel level, Faction f, Ground g, int budget, long now) {
		int[] band = band(level, f);
		while (budget > 0 && !g.queue.isEmpty()) {
			long key = g.queue.poll();
			g.queued.remove(key);
			LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
			if (chunk == null) {
				continue;
			}
			budget--;
			Tile old = g.tiles.get(key);
			Tile fresh = sample(level, chunk, band[0], band[1], old, now);
			g.tiles.put(key, fresh);
		}
		return budget;
	}

	/** One chunk's tile: a map colour and the ground's height every {@link TownPlanNet#STEP} blocks, shaded by the slope from the north. */
	private static Tile sample(ServerLevel level, LevelChunk chunk, int bottom, int top, @Nullable Tile old, long now) {
		int cells = TownPlanNet.CELLS, step = TownPlanNet.STEP;
		byte[] colours = new byte[cells * cells];
		short[] floors = new short[cells * cells];
		int[] north = new int[cells];
		Arrays.fill(north, Integer.MIN_VALUE);
		int bx = chunk.getPos().getMinBlockX(), bz = chunk.getPos().getMinBlockZ();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int row = 0; row < cells; row++) {
			for (int col = 0; col < cells; col++) {
				int lx = col * step + step / 2, lz = row * step + step / 2, i = row * cells + col;
				int y = ground(chunk, Heightmap.Types.WORLD_SURFACE, lx, lz, bottom, top);
				int floor = ground(chunk, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, lx, lz, bottom, top);
				floors[i] = floor < bottom ? Short.MIN_VALUE : (short)floor;
				if (y < bottom) {
					north[col] = Integer.MIN_VALUE;
					continue;
				}
				pos.set(bx + lx, y, bz + lz);
				BlockState state = chunk.getBlockState(pos);
				MapColor colour;
				MapColor.Brightness light;
				if (state.getFluidState().is(FluidTags.WATER)) {
					// (deeper water darker, as a map shows it)
					int depth = 0;
					while (depth < 12 && y - depth - 1 >= bottom && chunk.getBlockState(pos.setY(y - depth - 1)).getFluidState().is(FluidTags.WATER)) {
						depth++;
					}
					colour = MapColor.WATER;
					light = depth < 3 ? MapColor.Brightness.HIGH : depth > 8 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
				} else {
					colour = state.getMapColor(level, pos);
					int above = north[col];
					light = above == Integer.MIN_VALUE ? MapColor.Brightness.NORMAL
						: y > above ? MapColor.Brightness.HIGH : y < above ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
				}
				north[col] = y;
				colours[i] = colour == MapColor.NONE ? 0 : (byte)(colour.id << 2 | light.id);
			}
		}
		int stamp = old == null ? 1 : Arrays.equals(old.colours(), colours) ? old.stamp() : old.stamp() + 1;
		return new Tile(colours, floors, stamp, now);
	}

	/**
	 * The top block of column ({@code lx}, {@code lz}) of {@code chunk} that {@code type} counts, inside the band
	 * {@code bottom..top}: below {@code bottom} where there's none. Over the band (an island in the sky over a stacked
	 * world's land) it walks down from the band's top, skipping empty sections.
	 */
	private static int ground(LevelChunk chunk, Heightmap.Types type, int lx, int lz, int bottom, int top) {
		Predicate<BlockState> counts = type.isOpaque();
		int y = Math.min(chunk.getHeight(type, lx, lz), top);
		LevelChunkSection[] sections = chunk.getSections();
		while (y >= bottom) {
			int index = chunk.getSectionIndex(y);
			if (index < 0 || index >= sections.length) {
				return bottom - 1;
			}
			LevelChunkSection section = sections[index];
			if (section.hasOnlyAir()) {
				y = (y & ~15) - 1;
				continue;
			}
			if (counts.test(section.getBlockState(lx, y & 15, lz))) {
				return y;
			}
			y--;
		}
		return bottom - 1;
	}

	/** Sends {@code player} the tiles of {@code realm} they don't have as they are now, a payload's worth. */
	private static void sendTiles(ServerPlayer player, int realm, Ground g) {
		if (g.tiles.isEmpty()) {
			return;
		}
		Map<Long, Integer> sent = SENT.computeIfAbsent(player.getUUID(), k -> new HashMap<>()).computeIfAbsent(realm, k -> new HashMap<>());
		List<Long> chunks = new ArrayList<>();
		List<byte[]> colours = new ArrayList<>();
		for (Map.Entry<Long, Tile> e : g.tiles.entrySet()) {
			Integer had = sent.get(e.getKey());
			if (had != null && had == e.getValue().stamp()) {
				continue;
			}
			chunks.add(e.getKey());
			colours.add(e.getValue().colours());
			sent.put(e.getKey(), e.getValue().stamp());
			if (chunks.size() >= TILES_PER_PAYLOAD) {
				break;
			}
		}
		if (!chunks.isEmpty()) {
			ServerPlayNetworking.send(player, new TownPlanNet.Tiles(realm, chunks, colours));
		}
	}
}
