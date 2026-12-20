package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * A town's streets (Villager Legion pick p2, its idea only; Andy: "the npcs should be able to plan and build proper
 * streets too, taking into account elevation and npc accessibility for pathfinding").
 *
 * <p><b>Drawn.</b> A realm's lords draw a street on its town plan ({@link TownPlan}): a line of clicks on its land, three
 * blocks wide or five for a main street. Its way is found between the clicks ({@link StreetRoutes}): round buildings,
 * plots and what players placed, round steep ground, over short bridges where it must.
 *
 * <p><b>Laid.</b> Its builders lay it as they put up a building ({@link Construction}): a stretch of
 * {@link #SEGMENT} blocks at a time, each a works project ({@link Works.Project} of {@link #ID}, its street and stretch in
 * its variant), staked at its two ends, its columns cut or filled to grade, cleared to {@link Construction#CLEAR_ABOVE}
 * and more over it, paved, then its half steps, bridge rails and lantern posts, all paid from the realm's stores. A
 * street climbs at most a block from one column to the next, with a half step where it does, so folk walk it; a gap or
 * water under it takes a plank bridge. The paving is the town's: dirt path and gravel in the green, the land's own stone
 * where that's the style, and the town's own masonry down a main street ({@link Townscape}).
 *
 * <p><b>Fronted.</b> A new building near a street turns its door to it and is sited fronting it ({@link Planner}), never
 * on it, and gets a short path from its door to it when it's done ({@link #built}).
 *
 * <p>Saved on the factions' level by faction ({@link Plan}). Removing a street stops its builders where they are; what's
 * laid stays.
 */
public final class Streets {
	/** The works entry of a street's stretch. */
	public static final String ID = "street";
	/** Who planned it: the lords on the plan, or the town itself (its main streets out, its side streets). */
	public static final int DRAWN = 0, MAIN = 1, SIDE = 2;
	/** Where it stands: its way being found, waiting for (or under) its builders, laid, or no way found. */
	public static final int ROUTING = 0, WAITING = 1, LAID = 2, FAILED = 3;
	/** Why no way was found: none; nothing but buildings or cliffs; a bridge too long; ground never loaded; too big. */
	public static final int NO_PROBLEM = 0, NO_WAY = 1, LONG_BRIDGE = 2, UNKNOWN_GROUND = 3, TOO_BIG = 4;
	/** A street's width, and a main street's. */
	public static final int NARROW = 3, WIDE = 5;
	/** Points of a street (blocks along it) laid as one works project. */
	static final int SEGMENT = 32;
	/** A drawn street: the most clicks, its shortest and longest (blocks), and the most streets a realm keeps. */
	public static final int MOST_POINTS = 32, LEAST_LENGTH = 4, MOST_LENGTH = 320, MOST_STREETS = 48;
	/** How often streets whose way was being found when the server stopped are set to be routed again (ticks). */
	static final int REQUEUE_TICKS = 200;
	/** A door's path to a street: how far it looks for one, and the most blocks it lays. */
	static final int DOOR_REACH = 16, PATH_MOST = 20;
	/** How far the side of a street's stakes stand from its middle, past its edge. */
	static final int STAKE_OUT = 1;
	/**
	 * A stretch's height as its builders see it: the land's own ground, plants and wild trees are cleared this high over its
	 * paving (and {@link Construction#CLEAR_ABOVE} more), so a cut leaves no overhang to walk under.
	 */
	static final int CUT = 4;

	/**
	 * One street: its id, who planned it ({@link #DRAWN}...), its width, the points it was drawn through (x, z pairs), its
	 * state ({@link #ROUTING}...) and why it has no way ({@link #NO_WAY}...), and once routed its middle line a block a
	 * point at the heights it's graded to (packed block positions), which of those points are bridges, its lantern posts'
	 * feet, and how many of its stretches are laid.
	 */
	public record Street(int id, int kind, int width, List<Integer> via, int state, int problem, List<Long> centre, List<Integer> bridges,
		List<Long> lamps, int laid) {
		public static final Codec<Street> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("id").forGetter(Street::id),
				Codec.INT.optionalFieldOf("kind", DRAWN).forGetter(Street::kind),
				Codec.INT.optionalFieldOf("width", NARROW).forGetter(Street::width),
				Codec.INT.listOf().optionalFieldOf("via", List.of()).forGetter(Street::via),
				Codec.INT.optionalFieldOf("state", ROUTING).forGetter(Street::state),
				Codec.INT.optionalFieldOf("problem", NO_PROBLEM).forGetter(Street::problem),
				Codec.LONG.listOf().optionalFieldOf("centre", List.of()).forGetter(Street::centre),
				Codec.INT.listOf().optionalFieldOf("bridges", List.of()).forGetter(Street::bridges),
				Codec.LONG.listOf().optionalFieldOf("lamps", List.of()).forGetter(Street::lamps),
				Codec.INT.optionalFieldOf("laid", 0).forGetter(Street::laid))
			.apply(i, Street::new));

		/** A new street, its way still to be found. */
		static Street drawn(int id, int kind, int width, List<Integer> via) {
			return new Street(id, kind, width, List.copyOf(via), ROUTING, NO_PROBLEM, List.of(), List.of(), List.of(), 0);
		}

		Street routed(StreetRoutes.Route route) {
			return route.centre().isEmpty() ? new Street(this.id, this.kind, this.width, this.via, FAILED, route.problem(), List.of(), List.of(), List.of(), 0)
				: new Street(this.id, this.kind, this.width, this.via, WAITING, NO_PROBLEM, List.copyOf(route.centre()), List.copyOf(route.bridges()),
					List.copyOf(route.lamps()), 0);
		}

		Street withLaid(int laid) {
			return new Street(this.id, this.kind, this.width, this.via, laid >= segments(this) ? LAID : this.state, this.problem, this.centre, this.bridges,
				this.lamps, laid);
		}
	}

	/**
	 * One faction's streets, the id its next one takes, whether its lords have taken its streets in hand (a town whose lords
	 * draw or remove its streets stops planning its own), and how many streets of its own it has tried.
	 */
	public record Plan(List<Street> streets, int nextId, boolean lords, int tries) {
		static final Plan EMPTY = new Plan(List.of(), 1, false, 0);
		public static final Codec<Plan> CODEC = RecordCodecBuilder.create(i -> i.group(
				Street.CODEC.listOf().optionalFieldOf("streets", List.of()).forGetter(Plan::streets),
				Codec.INT.optionalFieldOf("next_id", 1).forGetter(Plan::nextId),
				Codec.BOOL.optionalFieldOf("lords", false).forGetter(Plan::lords),
				Codec.INT.optionalFieldOf("tries", 0).forGetter(Plan::tries))
			.apply(i, Plan::new));

		Plan with(Street street) {
			List<Street> list = new ArrayList<>(this.streets);
			list.removeIf(s -> s.id() == street.id());
			list.add(street);
			return new Plan(List.copyOf(list), Math.max(this.nextId, street.id() + 1), this.lords, this.tries);
		}

		Plan without(int id) {
			List<Street> list = new ArrayList<>(this.streets);
			list.removeIf(s -> s.id() == id);
			return new Plan(List.copyOf(list), this.nextId, this.lords, this.tries);
		}

		Plan byLords() {
			return new Plan(this.streets, this.nextId, true, this.tries);
		}

		Plan tried() {
			return new Plan(this.streets, this.nextId, this.lords, this.tries + 1);
		}

		@Nullable Street street(int id) {
			for (Street s : this.streets) {
				if (s.id() == id) {
					return s;
				}
			}
			return null;
		}
	}

	/** Faction id → its streets. */
	static final AttachmentType<Map<String, Plan>> STREETS = AttachmentRegistry.create(JaymosKingdoms.id("streets"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Plan.CODEC)));

	/**
	 * A routed street's ground: each column (x, z packed) with {the height it's graded to, the point along it it belongs to,
	 * how far from its middle (0 to half its width), 1 if a bridge}, in order along it, and the box round them.
	 */
	record Shape(Map<Long, int[]> columns, int minX, int minZ, int maxX, int maxZ) {
		boolean has(int x, int z) {
			return x >= this.minX && x <= this.maxX && z >= this.minZ && z <= this.maxZ && this.columns.containsKey(pack(x, z));
		}
	}

	private static final Map<Street, Shape> SHAPES = new IdentityHashMap<>();
	private static @Nullable Map<String, Plan> shaped;

	private Streets() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			StreetRoutes.tick(server);
			if (server.getTickCount() % REQUEUE_TICKS == 0) {
				requeue(server);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			StreetRoutes.clear();
			SHAPES.clear();
			shaped = null;
		});
	}

	// ---- the store --------------------------------------------------------------------------------------------------

	static Map<String, Plan> all(MinecraftServer server) {
		Map<String, Plan> all = Factions.level(server).getAttachedOrElse(STREETS, Map.of());
		if (all != shaped) {
			// (shapes of streets no longer kept go)
			Set<Street> live = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
			all.values().forEach(p -> live.addAll(p.streets()));
			SHAPES.keySet().retainAll(live);
			shaped = all;
		}
		return all;
	}

	static Plan plan(MinecraftServer server, int faction) {
		return all(server).getOrDefault(Integer.toString(faction), Plan.EMPTY);
	}

	/** Changes faction {@code faction}'s streets; returns them as stored. */
	static Plan update(MinecraftServer server, int faction, UnaryOperator<Plan> change) {
		Map<String, Plan> all = new HashMap<>(Factions.level(server).getAttachedOrElse(STREETS, Map.of()));
		Plan plan = change.apply(all.getOrDefault(Integer.toString(faction), Plan.EMPTY));
		all.put(Integer.toString(faction), plan);
		Factions.level(server).setAttached(STREETS, Map.copyOf(all));
		return plan;
	}

	/** Its stretches: one works project each. */
	static int segments(Street s) {
		return Math.max(1, (s.centre().size() + SEGMENT - 1) / SEGMENT);
	}

	/** A street's stretch as a project's variant, and back. */
	static long variant(int street, int segment) {
		return ((long)street << 20) | (segment & 0xFFFFF);
	}

	static int streetOf(long variant) {
		return (int)(variant >> 20);
	}

	static int segmentOf(long variant) {
		return (int)(variant & 0xFFFFF);
	}

	static long pack(int x, int z) {
		return ((long)x << 32) | (z & 0xFFFFFFFFL);
	}

	static int unpackX(long key) {
		return (int)(key >> 32);
	}

	static int unpackZ(long key) {
		return (int)key;
	}

	/** Column ({@code x}, {@code z}) is on {@code f}'s land (round its seat, for a settlement that holds none). */
	static boolean onLand(Faction f, int x, int z) {
		if (f.claims().isEmpty()) {
			double dx = x - f.seat().getX(), dz = z - f.seat().getZ();
			return dx * dx + dz * dz <= (double)Planner.NO_LAND_RADIUS * Planner.NO_LAND_RADIUS;
		}
		return f.claims(ChunkPos.containing(new BlockPos(x, 0, z)));
	}

	/** Streets whose way was being found when the server stopped, set to be routed again. */
	private static void requeue(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		for (Map.Entry<String, Plan> e : all(server).entrySet()) {
			int id = Integer.parseInt(e.getKey());
			Faction f = Factions.get(server, id);
			if (f == null || f.fallen()) {
				continue;
			}
			for (Street s : e.getValue().streets()) {
				if (s.state() == ROUTING && !StreetRoutes.has(id, s.id())) {
					StreetRoutes.queue(level, f, s, s.kind() == DRAWN);
				}
			}
		}
	}

	// ---- the lords' plan ----------------------------------------------------------------------------------------------

	/**
	 * {@code player} draws a street through {@code points} (x, z pairs) on {@code f}'s plan, {@code width} wide: every
	 * point on its land, not too short or long, not past {@link #MOST_STREETS}. Its way is found next. Answers on the plan.
	 */
	static void draw(ServerPlayer player, Faction f, int width, int[] points) {
		MinecraftServer server = player.level().getServer();
		int n = points.length / 2;
		if (n < 2 || n > MOST_POINTS) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.streets.points", MOST_POINTS).withStyle(ChatFormatting.RED));
			return;
		}
		double length = 0;
		for (int i = 1; i < n; i++) {
			length += Math.hypot(points[i * 2] - points[i * 2 - 2], points[i * 2 + 1] - points[i * 2 - 1]);
		}
		if (length < LEAST_LENGTH || length > MOST_LENGTH) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.streets.length", LEAST_LENGTH, MOST_LENGTH).withStyle(ChatFormatting.RED));
			return;
		}
		for (int i = 0; i < n; i++) {
			if (!onLand(f, points[i * 2], points[i * 2 + 1])) {
				MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.streets.off_land", f.name()).withStyle(ChatFormatting.RED));
				return;
			}
		}
		Plan plan = plan(server, f.id());
		if (plan.streets().size() >= MOST_STREETS) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.streets.too_many", MOST_STREETS).withStyle(ChatFormatting.RED));
			return;
		}
		List<Integer> via = new ArrayList<>();
		for (int v : points) {
			via.add(v);
		}
		Street street = Street.drawn(plan.nextId(), DRAWN, width >= WIDE ? WIDE : NARROW, via);
		update(server, f.id(), p -> p.with(street).byLords());
		StreetRoutes.queue(Factions.level(server), f, street, true);
		JaymosKingdoms.LOGGER.info("{} draws street {} ({} wide, {} blocks) for {} on its town plan", player.getName().getString(), street.id(),
			street.width(), (int)length, f.name());
		MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.streets.drawn").withStyle(ChatFormatting.GREEN));
	}

	/** {@code player} takes street {@code id} off {@code f}'s plan: its builders stop where they are; what's laid stays. */
	static void remove(ServerPlayer player, Faction f, int id) {
		MinecraftServer server = player.level().getServer();
		if (plan(server, f.id()).street(id) == null) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.streets.none", id).withStyle(ChatFormatting.RED));
			return;
		}
		forget(Factions.level(server), f, id);
		update(server, f.id(), p -> p.without(id).byLords());
		MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.streets.removed").withStyle(ChatFormatting.GREEN));
	}

	/** Street {@code id}'s way no longer sought, and any stretch of it under way stopped (half-laid as it stands). */
	static void forget(ServerLevel level, Faction f, int id) {
		StreetRoutes.forget(f.id(), id);
		for (Works.Project p : Works.of(level.getServer(), f.id()).projects()) {
			if (ID.equals(p.entry()) && streetOf(p.variant()) == id) {
				Construction.cancel(level, f, p);
			}
		}
	}

	/** Street {@code id} of faction {@code faction} has its way ({@link StreetRoutes}), or none: a town's own is dropped then. */
	static void routed(MinecraftServer server, int faction, int id, StreetRoutes.Route route) {
		Plan plan = plan(server, faction);
		Street s = plan.street(id);
		if (s == null) {
			return;
		}
		if (route.centre().isEmpty() && s.kind() != DRAWN) {
			// (a town's own street that found no way is let go; it may try others)
			update(server, faction, p -> p.without(id));
			JaymosKingdoms.LOGGER.debug("faction {}'s street {} found no way ({})", faction, id, route.problem());
			return;
		}
		update(server, faction, p -> p.with(s.routed(route)));
		JaymosKingdoms.LOGGER.debug("faction {}'s street {}: {} points, {} bridges", faction, id, route.centre().size(), route.bridges().size());
		Faction f = Factions.get(server, faction);
		if (f != null && !route.centre().isEmpty()) {
			// (its builders look for work again now, not after their wait)
			Construction.stopWaiting(f);
		}
	}

	// ---- laying -----------------------------------------------------------------------------------------------------

	/**
	 * Starts the next stretch of {@code f}'s streets, if one is waiting and none is under way: the lords' first, then its
	 * main streets, then its side streets. Called by the planner in place of siting a building ({@link Planner#plan}).
	 */
	static Works.@Nullable Project next(ServerLevel level, Faction f) {
		MinecraftServer server = level.getServer();
		Plan plan = plan(server, f.id());
		if (plan.streets().isEmpty()) {
			return null;
		}
		Works.Site works = Works.of(server, f.id());
		for (Works.Project p : works.projects()) {
			if (ID.equals(p.entry())) {
				return null;
			}
		}
		Street pick = null;
		for (Street s : plan.streets()) {
			if (s.state() == WAITING && !s.centre().isEmpty() && (pick == null || s.kind() < pick.kind())) {
				pick = s;
			}
		}
		if (pick == null) {
			return null;
		}
		int segment = pick.laid();
		if (segment >= segments(pick)) {
			Street done = pick.withLaid(segment);
			update(server, f.id(), p -> p.with(done));
			return null;
		}
		BlockPos origin = BlockPos.of(pick.centre().get(Math.min(pick.centre().size() - 1, segment * SEGMENT)));
		Works.Project project = new Works.Project(ID, origin, Rotation.NONE, Works.STAKE, 0, Map.of(), List.of(), -1, level.getGameTime(), false,
			variant(pick.id(), segment));
		Works.update(server, f.id(), s -> {
			List<Works.Project> list = new ArrayList<>(s.projects());
			list.add(project);
			return s.withProjects(list);
		});
		Planner.forget(f.id());
		JaymosKingdoms.LOGGER.info("{} begins stretch {} of {} of its street {} at {}", f.name(), segment + 1, segments(pick), pick.id(), origin);
		return project;
	}

	/** A stretch of a street is laid ({@link Construction}): the street goes on to its next, or is done. */
	static void laid(ServerLevel level, Faction f, Works.Project p) {
		MinecraftServer server = level.getServer();
		int id = streetOf(p.variant()), segment = segmentOf(p.variant());
		Street s = plan(server, f.id()).street(id);
		if (s == null) {
			return;
		}
		Street now = s.withLaid(Math.max(s.laid(), segment + 1));
		update(server, f.id(), x -> x.with(now));
		if (now.state() == LAID) {
			JaymosKingdoms.LOGGER.info("{} finished its street {}", f.name(), id);
		}
	}

	/** The street stretch project {@code p} is, or null. */
	private static @Nullable Street streetFor(MinecraftServer server, Faction f, Works.Project p) {
		Street s = plan(server, f.id()).street(streetOf(p.variant()));
		return s == null || s.centre().isEmpty() ? null : s;
	}

	/**
	 * A street stretch's layout ({@link Construction#layout}): its columns in order along it, each at its graded height;
	 * its paving (a plank deck where it's a bridge), then its half steps, its bridge rails and its lantern posts. Columns
	 * on ground spoken for since its way was found (a building, a plot) are left out.
	 */
	static Planner.@Nullable Layout layout(ServerLevel level, Faction f, Works.Project p) {
		Street s = streetFor(level.getServer(), f, p);
		if (s == null) {
			return null;
		}
		int segment = segmentOf(p.variant());
		Shape shape = shape(s);
		int half = s.width() / 2;
		Palette palette = Palette.at(level, f.seat());
		BlockState stone = stone(level, f, palette);
		boolean green = green(palette);
		List<int[]> taken = Planner.taken(level, f);
		List<BlockPos> cells = new ArrayList<>();
		List<Planner.Op> paving = new ArrayList<>(), extras = new ArrayList<>(), lamps = new ArrayList<>();
		Set<BlockPos> filled = new HashSet<>();
		int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE, minY = Integer.MAX_VALUE;
		for (Map.Entry<Long, int[]> e : shape.columns().entrySet()) {
			int[] c = e.getValue();
			if (c[1] / SEGMENT != segment) {
				continue;
			}
			int x = unpackX(e.getKey()), z = unpackZ(e.getKey()), y = c[0];
			if (inside(taken, x, z)) {
				continue;
			}
			boolean bridge = c[3] == 1, edge = c[2] >= half;
			BlockPos at = new BlockPos(x, y, z);
			cells.add(at);
			minX = Math.min(minX, x);
			maxX = Math.max(maxX, x);
			minZ = Math.min(minZ, z);
			maxZ = Math.max(maxZ, z);
			minY = Math.min(minY, y);
			RandomSource random = RandomSource.create(e.getKey() * 31L + s.id());
			BlockState top = bridge ? palette.planks() : paving(palette, stone, green, s.width() >= WIDE && c[2] <= 1, random);
			paving.add(op(level, f, at, top));
			if (bridge) {
				if (edge && half >= 2) {
					// a rail along a wide bridge's edges (a narrow one keeps its three blocks to walk)
					extras.add(op(level, f, at.above(), palette.fence()));
					filled.add(at.above());
				}
				continue;
			}
			filled.add(at);
			// a half step where the street climbs a block to the next column
			BlockState slab = EarthSlabs.stepFor(top);
			if (slab != null) {
				for (Direction d : Direction.Plane.HORIZONTAL) {
					int[] n = shape.columns().get(pack(x + d.getStepX(), z + d.getStepZ()));
					if (n != null && n[3] == 0 && n[0] == y + 1) {
						extras.add(op(level, f, at.above(), slab));
						filled.add(at.above());
						break;
					}
				}
			}
		}
		// lantern posts beside it, each with the stretch whose point it's nearest
		for (long lamp : s.lamps()) {
			BlockPos foot = BlockPos.of(lamp);
			if (nearestPoint(s, foot.getX(), foot.getZ()) / SEGMENT != segment || inside(taken, foot.getX(), foot.getZ())) {
				continue;
			}
			BlockState post = palette.fence();
			lamps.add(op(level, f, foot, post));
			lamps.add(op(level, f, foot.above(), post));
			lamps.add(op(level, f, foot.above(2), Blocks.LANTERN.defaultBlockState()));
			filled.add(foot);
			filled.add(foot.above());
			filled.add(foot.above(2));
		}
		if (cells.isEmpty()) {
			// (nothing of it left to lay here: an empty stretch, done as soon as it's staked)
			BlockPos at = p.origin();
			cells.add(at);
			minX = maxX = at.getX();
			minZ = maxZ = at.getZ();
			minY = at.getY();
		}
		List<Planner.Op> ops = new ArrayList<>(paving);
		ops.addAll(extras);
		ops.addAll(lamps);
		BlockPos min = new BlockPos(minX, minY, minZ), max = new BlockPos(maxX, minY, maxZ);
		Blueprint bp = new Blueprint(ID, maxX - minX + 1, maxZ - minZ + 1, CUT, List.of());
		return new Planner.Layout(bp, ID, min, max, CUT, List.copyOf(ops), filled, false, false, List.of(), List.copyOf(cells));
	}

	private static Planner.Op op(ServerLevel level, Faction f, BlockPos at, BlockState state) {
		return new Planner.Op(at, state, Materials.cost(level, f, state));
	}

	private static boolean inside(List<int[]> boxes, int x, int z) {
		for (int[] b : boxes) {
			if (x >= b[0] && x <= b[2] && z >= b[1] && z <= b[3]) {
				return true;
			}
		}
		return false;
	}

	/** Where a street stretch's stakes go: beside its first and last points, just off its edges, at their heights. */
	static List<BlockPos> stakes(ServerLevel level, Faction f, Works.Project p) {
		Street s = streetFor(level.getServer(), f, p);
		if (s == null) {
			return List.of();
		}
		int segment = segmentOf(p.variant()), n = s.centre().size();
		int first = Math.min(n - 1, segment * SEGMENT), last = Math.min(n - 1, (segment + 1) * SEGMENT - 1);
		int out = s.width() / 2 + STAKE_OUT + 1;
		return List.of(beside(s.centre(), first, out), beside(s.centre(), last, -out));
	}

	/** The column {@code off} blocks to the side of point {@code i} of a line (left of the way it runs for positive). */
	static BlockPos beside(List<Long> pts, int i, int off) {
		long p = pts.get(i), q = pts.get(Math.min(pts.size() - 1, i + 1)), o = pts.get(Math.max(0, i - 1));
		double dx = BlockPos.getX(q) - BlockPos.getX(o), dz = BlockPos.getZ(q) - BlockPos.getZ(o);
		double len = Math.max(1.0E-3, Math.hypot(dx, dz));
		return new BlockPos(Mth.floor(BlockPos.getX(p) + 0.5 - dz / len * off), BlockPos.getY(p), Mth.floor(BlockPos.getZ(p) + 0.5 + dx / len * off));
	}

	/** Which point of {@code s}'s middle line is nearest column ({@code x}, {@code z}). */
	private static int nearestPoint(Street s, int x, int z) {
		int best = 0;
		double bestD = Double.MAX_VALUE;
		for (int i = 0; i < s.centre().size(); i++) {
			long p = s.centre().get(i);
			double dx = BlockPos.getX(p) - x, dz = BlockPos.getZ(p) - z, d = dx * dx + dz * dz;
			if (d < bestD) {
				bestD = d;
				best = i;
			}
		}
		return best;
	}

	// ---- paving -----------------------------------------------------------------------------------------------------

	/** Palettes whose towns walk dirt paths (the rest pave in their own stone or sand). */
	private static boolean green(Palette palette) {
		return palette != Palette.DESERT && palette != Palette.BADLANDS && palette != Palette.SNOWY;
	}

	/**
	 * The town's own stone for a main street: the commonest of its masonry that's paving (not coloured), else its land's
	 * path if that's stone, else cobblestone.
	 */
	private static BlockState stone(ServerLevel level, Faction f, Palette palette) {
		for (Block b : Townscape.of(level, f).masonry().keySet()) {
			String name = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath();
			if (!name.contains("terracotta") && !name.contains("concrete") && !name.contains("quartz") && !name.contains("prismarine")) {
				return b.defaultBlockState();
			}
		}
		BlockState path = palette.path();
		return path.instrument() == NoteBlockInstrument.BASEDRUM && !path.is(Blocks.PACKED_ICE) ? path : Blocks.COBBLESTONE.defaultBlockState();
	}

	/**
	 * One column's paving: down a main street's middle ({@code main}), the town's stone, now and then its land's path; elsewhere
	 * dirt path with gravel and coarse dirt in the green, the land's path (or gravel and cobble in the snow) where it isn't.
	 */
	private static BlockState paving(Palette palette, BlockState stone, boolean green, boolean main, RandomSource random) {
		int roll = random.nextInt(100);
		if (main) {
			return roll < 82 ? stone : green ? Blocks.GRAVEL.defaultBlockState() : landPath(palette);
		}
		if (green) {
			return (roll < 70 ? Blocks.DIRT_PATH : roll < 88 ? Blocks.GRAVEL : Blocks.COARSE_DIRT).defaultBlockState();
		}
		if (palette == Palette.SNOWY) {
			return (roll < 60 ? Blocks.GRAVEL : Blocks.COBBLESTONE).defaultBlockState();
		}
		return landPath(palette);
	}

	private static BlockState landPath(Palette palette) {
		return palette.path().is(Blocks.PACKED_ICE) ? Blocks.GRAVEL.defaultBlockState() : palette.path();
	}

	// ---- its ground, for siting ---------------------------------------------------------------------------------------

	/** {@code s}'s columns (kept while the street is as it is). */
	static Shape shape(Street s) {
		Shape cached = SHAPES.get(s);
		if (cached != null) {
			return cached;
		}
		List<Long> c = s.centre();
		int n = c.size(), half = s.width() / 2;
		Set<Integer> bridges = new HashSet<>(s.bridges());
		Map<Long, int[]> cols = new LinkedHashMap<>();
		for (int i = 0; i < n; i++) {
			long p = c.get(i), a = c.get(Math.max(0, i - 1)), b = c.get(Math.min(n - 1, i + 1));
			double dx = BlockPos.getX(b) - BlockPos.getX(a), dz = BlockPos.getZ(b) - BlockPos.getZ(a);
			double len = Math.max(1.0E-3, Math.hypot(dx, dz));
			double ox = -dz / len, oz = dx / len;
			// (half a block on toward the next point too, so a diagonal leaves no gaps)
			double tx = i + 1 < n ? BlockPos.getX(c.get(i + 1)) - BlockPos.getX(p) : 0.0, tz = i + 1 < n ? BlockPos.getZ(c.get(i + 1)) - BlockPos.getZ(p) : 0.0;
			for (int step = 0; step < 2; step++) {
				double mx = BlockPos.getX(p) + 0.5 + tx * step * 0.5, mz = BlockPos.getZ(p) + 0.5 + tz * step * 0.5;
				for (int w = -half; w <= half; w++) {
					long key = pack(Mth.floor(mx + ox * w), Mth.floor(mz + oz * w));
					int[] had = cols.get(key);
					if (had == null) {
						cols.put(key, new int[] {BlockPos.getY(p), i, Math.abs(w), bridges.contains(i) ? 1 : 0});
					} else if (Math.abs(w) < had[2]) {
						had[2] = Math.abs(w);
					}
				}
			}
		}
		// no column more than a block under the one beside it, across a diagonal too: the lower is raised (filled)
		for (int pass = 0; pass < 3; pass++) {
			for (Map.Entry<Long, int[]> e : cols.entrySet()) {
				int x = unpackX(e.getKey()), z = unpackZ(e.getKey());
				int[] me = e.getValue();
				for (Direction d : Direction.Plane.HORIZONTAL) {
					int[] o = cols.get(pack(x + d.getStepX(), z + d.getStepZ()));
					if (o != null && o[0] - me[0] > 1) {
						me[0] = o[0] - 1;
					}
				}
			}
		}
		int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
		for (long key : cols.keySet()) {
			minX = Math.min(minX, unpackX(key));
			maxX = Math.max(maxX, unpackX(key));
			minZ = Math.min(minZ, unpackZ(key));
			maxZ = Math.max(maxZ, unpackZ(key));
		}
		Shape shape = new Shape(cols, minX, minZ, maxX, maxZ);
		SHAPES.put(s, shape);
		return shape;
	}

	/** Any faction's routed street has a column in {@code x0..x1}, {@code z0..z1}. */
	static boolean crosses(MinecraftServer server, int x0, int z0, int x1, int z1) {
		for (Plan plan : all(server).values()) {
			for (Street s : plan.streets()) {
				if (s.centre().isEmpty()) {
					continue;
				}
				Shape sh = shape(s);
				if (x1 < sh.minX() || x0 > sh.maxX() || z1 < sh.minZ() || z0 > sh.maxZ()) {
					continue;
				}
				for (int x = Math.max(x0, sh.minX()); x <= Math.min(x1, sh.maxX()); x++) {
					for (int z = Math.max(z0, sh.minZ()); z <= Math.min(z1, sh.maxZ()); z++) {
						if (sh.columns().containsKey(pack(x, z))) {
							return true;
						}
					}
				}
			}
		}
		return false;
	}

	/** Column ({@code x}, {@code z}) is one of any faction's routed streets'. */
	static boolean isColumn(MinecraftServer server, int x, int z) {
		for (Plan plan : all(server).values()) {
			for (Street s : plan.streets()) {
				if (!s.centre().isEmpty() && shape(s).has(x, z)) {
					return true;
				}
			}
		}
		return false;
	}

	/** The way to the nearest street of {@code f} from a site's middle, and how far its edge is (blocks). */
	record Front(Direction way, double distance) {
	}

	/** {@code f}'s nearest routed street within {@code reach} of {@code center}: which way and how far its edge; null if none. */
	static @Nullable Front front(MinecraftServer server, Faction f, BlockPos center, int reach) {
		double best = Double.MAX_VALUE;
		long at = 0;
		int bestHalf = 0;
		int cx = center.getX(), cz = center.getZ();
		for (Street s : plan(server, f.id()).streets()) {
			if (s.centre().isEmpty()) {
				continue;
			}
			Shape sh = shape(s);
			if (cx < sh.minX() - reach || cx > sh.maxX() + reach || cz < sh.minZ() - reach || cz > sh.maxZ() + reach) {
				continue;
			}
			int half = s.width() / 2;
			for (long p : s.centre()) {
				double dx = BlockPos.getX(p) - cx, dz = BlockPos.getZ(p) - cz, d = dx * dx + dz * dz;
				if (d < best) {
					best = d;
					at = p;
					bestHalf = half;
				}
			}
		}
		double d = Math.sqrt(best);
		if (best == Double.MAX_VALUE || d - bestHalf > reach) {
			return null;
		}
		Direction way = Direction.getApproximateNearest(BlockPos.getX(at) - cx, 0, BlockPos.getZ(at) - cz);
		return new Front(way, Math.max(0.0, d - bestHalf - 0.5));
	}

	/** {@code f}'s street column nearest ({@code x}, {@code z}) within {@code reach} (at its graded height), or null. */
	static @Nullable BlockPos nearest(MinecraftServer server, Faction f, int x, int z, int reach) {
		BlockPos best = null;
		long bestD = (long)reach * reach + 1;
		for (Street s : plan(server, f.id()).streets()) {
			if (s.centre().isEmpty()) {
				continue;
			}
			Shape sh = shape(s);
			if (x < sh.minX() - reach || x > sh.maxX() + reach || z < sh.minZ() - reach || z > sh.maxZ() + reach) {
				continue;
			}
			for (Map.Entry<Long, int[]> e : sh.columns().entrySet()) {
				long dx = unpackX(e.getKey()) - x, dz = unpackZ(e.getKey()) - z, d = dx * dx + dz * dz;
				if (d < bestD) {
					bestD = d;
					best = new BlockPos(unpackX(e.getKey()), e.getValue()[0], unpackZ(e.getKey()));
				}
			}
		}
		return best;
	}

	// ---- paths to it --------------------------------------------------------------------------------------------------

	/**
	 * A building of {@code f}'s is done ({@link Construction}): a short dirt path from its door (the middle of its front, the
	 * way {@code rotation} turned it) to the nearest street, if there's one within {@link #DOOR_REACH}.
	 */
	static void built(ServerLevel level, Faction f, String entry, Planner.Layout l, Rotation rotation) {
		if (l.street() || Enclosure.piece(entry) || Wings.ID.equals(entry) || plan(level.getServer(), f.id()).streets().isEmpty()) {
			return;
		}
		BlockPos door = door(l.min(), l.max(), rotation.rotate(Direction.NORTH));
		BlockPos to = nearest(level.getServer(), f, door.getX(), door.getZ(), DOOR_REACH);
		if (to != null) {
			footpath(level, door, to);
		}
	}

	/** The column just outside the middle of a footprint's front ({@code min} to {@code max}, its front toward {@code front}). */
	static BlockPos door(BlockPos min, BlockPos max, Direction front) {
		int mx = (min.getX() + max.getX()) / 2, mz = (min.getZ() + max.getZ()) / 2;
		return switch (front) {
			case SOUTH -> new BlockPos(mx, min.getY(), max.getZ() + 1);
			case EAST -> new BlockPos(max.getX() + 1, min.getY(), mz);
			case WEST -> new BlockPos(min.getX() - 1, min.getY(), mz);
			default -> new BlockPos(mx, min.getY(), min.getZ() - 1);
		};
	}

	/**
	 * A footpath from {@code from} toward {@code to} (a street's column), the long way first: grass, dirt and podzol made dirt
	 * path, plants over it cleared, nothing a player placed touched. It stops at a street, at water, where the ground steps
	 * more than a block (it's left as it is there), or after {@link #PATH_MOST}. Returns how many blocks it laid.
	 */
	static int footpath(ServerLevel level, BlockPos from, BlockPos to) {
		MinecraftServer server = level.getServer();
		int x = from.getX(), z = from.getZ(), laid = 0, lastY = Integer.MIN_VALUE;
		for (int n = 0; n < PATH_MOST; n++) {
			if (isColumn(server, x, z) || !Loaded.made(level, x, z)) {
				break;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z)).below();
			if (!level.getFluidState(top).isEmpty() || lastY != Integer.MIN_VALUE && Math.abs(top.getY() - lastY) > 1) {
				break;
			}
			lastY = top.getY();
			BlockState s = level.getBlockState(top);
			BlockState over = level.getBlockState(top.above());
			if ((s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.PODZOL) || s.is(Blocks.ROOTED_DIRT))
				&& (over.isAir() || over.canBeReplaced() && over.getFluidState().isEmpty()) && !Placed.any(level, top)) {
				if (!over.isAir()) {
					level.setBlock(top.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				}
				level.setBlock(top, Blocks.DIRT_PATH.defaultBlockState(), Block.UPDATE_ALL);
				laid++;
			}
			int dx = to.getX() - x, dz = to.getZ() - z;
			if (dx == 0 && dz == 0) {
				break;
			}
			if (Math.abs(dx) >= Math.abs(dz)) {
				x += Integer.signum(dx);
			} else {
				z += Integer.signum(dz);
			}
		}
		return laid;
	}

	// ---- on the plan --------------------------------------------------------------------------------------------------

	/** {@code f}'s streets for its town plan: each one's id, width, who planned it, state, how far laid and its line. */
	static List<TownPlanNet.Street> forPlan(ServerLevel level, Faction f) {
		MinecraftServer server = level.getServer();
		Set<Integer> laying = new HashSet<>();
		for (Works.Project p : Works.of(server, f.id()).projects()) {
			if (ID.equals(p.entry())) {
				laying.add(streetOf(p.variant()));
			}
		}
		List<TownPlanNet.Street> out = new ArrayList<>();
		for (Street s : plan(server, f.id()).streets()) {
			if (out.size() >= TownPlanNet.MOST_STREETS) {
				break;
			}
			int[] pts;
			if (s.centre().isEmpty()) {
				pts = s.via().stream().mapToInt(Integer::intValue).toArray();
			} else {
				// (every other point: they're a block apart)
				List<Integer> run = new ArrayList<>();
				List<Long> c = s.centre();
				for (int i = 0; i < c.size() && run.size() / 2 < TownPlanNet.MOST_POINTS; i++) {
					if (i % 2 == 0 || i == c.size() - 1) {
						run.add(BlockPos.getX(c.get(i)));
						run.add(BlockPos.getZ(c.get(i)));
					}
				}
				pts = run.stream().mapToInt(Integer::intValue).toArray();
			}
			int state = switch (s.state()) {
				case WAITING -> laying.contains(s.id()) ? TownPlanNet.STREET_LAYING : TownPlanNet.STREET_WAITING;
				case LAID -> TownPlanNet.STREET_LAID;
				case FAILED -> TownPlanNet.STREET_FAILED;
				default -> TownPlanNet.STREET_ROUTING;
			};
			int percent = s.state() == LAID ? 100 : s.centre().isEmpty() ? 0 : Math.min(100, 100 * s.laid() / segments(s));
			out.add(new TownPlanNet.Street(s.id(), s.width(), s.kind(), state, percent, s.problem(), pts));
		}
		return out;
	}
}
