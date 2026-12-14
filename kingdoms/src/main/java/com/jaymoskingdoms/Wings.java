package com.jaymoskingdoms;

import com.jaymoskingdoms.Modules.Room;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A wing added onto a standing 5x5 building (the method's last step, Dege's video: "I can easily add extensions on the
 * side"). A household that has grown, or an inn that's busier, doesn't always get a new building: the realm's masons, who
 * already build on the four-pace grid, add a room or two against a side wall of one that stands, under its own flat roof,
 * and knock a doorway through. A house gets a bedroom or a store, a tavern or a butcher's a back kitchen or a store, a
 * guardhouse more bunks or an arms room.
 * <p>
 * A wing is its own building in the works ({@link #ID}), drawn from its host's kit so the materials match: one to two cells
 * deep one, the host's wall standing for its own on that side. Its variant carries the host's variant (its low bits; a
 * 5x5 host's top bits are always {@link Modules#MARK}), which kind of host and which rooms, so it's drawn the same each
 * time from that alone. It goes on a side or the back of the host, never the front, on the host's grid lines, where the
 * ground is level with the host's floor and nothing else stands. The planner tries it when a town has nothing else to
 * build or nowhere left to put it, and now and then in place of a new house ({@link Planner#plan}). The great hall gets
 * none: it's one tall storey under its eaves, and a wing's roof wouldn't meet its wall.
 * <p>
 * Cost: none per tick; a few hosts are looked at when the planner tries a wing (block reads round them).
 */
final class Wings {
	/** The works' entry for a wing. */
	static final String ID = "wing";
	/** A wing's variant: its top byte. */
	private static final long MARK = 0xA1L << 56;
	/** The bits of the host's variant a wing's carries. */
	private static final long LOW = (1L << 48) - 1;
	/** The most wings one building gets. */
	static final int MAX_WINGS = 2;
	/** The most standing buildings looked at for a wing at one try (nearest the seat first). */
	static final int HOSTS_LOOKED = 6;
	/** One fresh plan in this many that would put up a new house first tries a wing on a standing one. */
	static final int SHARE = 3;
	/** The hosts a wing goes on, by their entry (index into {@link #KINDS}; kept in wings' variants, so a new one goes at the end). */
	private static final List<String> HOSTS = List.of("house", "tavern", "butcher", "barracks");
	/** The wings each host gets: the rooms, one per cell along the host's wall. */
	private static final Room[][][] KINDS = {
		// a house: another bedroom, a bedroom and a store, two bedrooms
		{{Room.BEDROOM}, {Room.BEDROOM, Room.STORE}, {Room.BEDROOM, Room.BEDROOM}},
		// a tavern: a back kitchen, the kitchen and its store, a store
		{{Room.KITCHEN}, {Room.KITCHEN, Room.STORE}, {Room.STORE}},
		// a butcher's: a smoke room, the smoke room and a store, a store
		{{Room.KITCHEN}, {Room.KITCHEN, Room.STORE}, {Room.STORE}},
		// a guardhouse: more bunks, bunks and an arms room, an arms room
		{{Room.BUNKS}, {Room.BUNKS, Room.ARMS}, {Room.ARMS}}
	};

	/** The works' entry ({@link Planner#entry}); never in a catalogue, so never chosen as a building of its own. */
	static final Blueprint.Entry ENTRY = new Blueprint.Entry(ID, (Blueprint.Varied)Wings::draw, Integer.MAX_VALUE, Integer.MAX_VALUE);

	private Wings() {
	}

	// ---- the variant ------------------------------------------------------------------------------------------------

	static long variant(long host, int design, int kind) {
		return host & LOW | MARK | (long)(design & 3 | (kind & 3) << 2) << 48;
	}

	/** The host's variant a wing's was made from. */
	static long host(long wing) {
		return wing & LOW | Modules.MARK;
	}

	private static int design(long wing) {
		return (int)(wing >>> 48) & 3;
	}

	private static int kind(long wing) {
		return ((int)(wing >>> 50) & 3) % KINDS[0].length;
	}

	/** The host's entry a wing was made for ("house", "tavern", ...). */
	static String hostEntry(long wing) {
		return HOSTS.get(design(wing));
	}

	// ---- the drawing ------------------------------------------------------------------------------------------------

	/** Wing {@code variant} in its host's kit, the side toward the host to the north (its wall line just past z = 0). */
	static Blueprint draw(ServerLevel level, Faction f, long variant) {
		long host = host(variant);
		return draw(Buildings.Kit.of(level, f, host, host), KINDS[design(variant)][kind(variant)]);
	}

	/**
	 * The wing's cells drawn as the back row of a two-row plan, a row of bare cells standing in for the host in front of
	 * it (so the wall between is the host's, with its doorway, and the furnishings go against the far wall); then that row
	 * and the wall line are cut away. Two storeys with nothing upstairs: no gable, a flat roof over the wing.
	 */
	static Blueprint draw(Buildings.Kit k, Room[] rooms) {
		int n = rooms.length, cut = Modules.STEP + 1;
		Modules.Plan plan = new Modules.Plan(n, 2, 2).door(-1);
		for (int c = 0; c < n; c++) {
			// (each room its own space: a wall with a doorway between two)
			plan.cell(0, c, 0, 1, Room.OPEN).cell(0, c, 1, 2 + c, rooms[c]);
		}
		Blueprint whole = Modules.draw(ID, k, plan);
		List<Blueprint.Placement> blocks = new ArrayList<>();
		java.util.Set<BlockPos> at = new java.util.HashSet<>();
		int high = 0;
		for (Blueprint.Placement pl : whole.blocks()) {
			if (pl.offset().getZ() >= cut) {
				BlockPos o = pl.offset().offset(0, 0, -cut);
				blocks.add(new Blueprint.Placement(o, pl.state()));
				at.add(o);
				high = Math.max(high, o.getY() + 1);
			}
		}
		// (the flat roofs stop at their cell's posts: the roof over the wall between two rooms)
		int roof = plan.height;
		for (int c = 1; c < n; c++) {
			for (int z = 0; z < Modules.STEP - 1; z++) {
				BlockPos o = new BlockPos(c * Modules.STEP, roof, z);
				if (at.add(o)) {
					blocks.add(new Blueprint.Placement(o, k.roofSlab));
					high = Math.max(high, roof + 1);
				}
			}
		}
		blocks.sort(Comparator.comparingInt(pl -> pl.offset().getY()));
		List<Blueprint.Spot> spots = new ArrayList<>();
		for (Blueprint.Spot s : whole.spots()) {
			if (s.offset().getZ() >= cut) {
				spots.add(new Blueprint.Spot(s.offset().offset(0, 0, -cut), s.role(), s.facing()));
			}
		}
		return new Blueprint(ID, whole.width(), whole.depth() - cut, high, List.copyOf(blocks), List.copyOf(spots));
	}

	// ---- where one goes ---------------------------------------------------------------------------------------------

	/** A wing that fits: where it goes, and its variant. */
	record Fit(Planner.Placing at, long variant) {
	}

	/** Whether {@code entry} is a building a wing can go on. */
	static boolean takes(String entry) {
		return HOSTS.contains(entry);
	}

	/**
	 * A wing for one of {@code f}'s standing 5x5 buildings ({@code only} that entry's, if given), nearest the seat first,
	 * or null if none fits.
	 */
	static @Nullable Fit find(ServerLevel level, Faction f, @Nullable String only) {
		MinecraftServer server = level.getServer();
		Works.Site works = Works.of(server, f.id());
		List<Works.Built> hosts = new ArrayList<>();
		for (Works.Built b : works.built()) {
			if (b.ruined() == 0L && b.rotation().isPresent() && Modules.marked(b.variant()) && takes(b.entry())
				&& (only == null || only.equals(b.entry()))) {
				hosts.add(b);
			}
		}
		if (hosts.isEmpty()) {
			return null;
		}
		hosts.sort(Comparator.comparingDouble(b -> f.seat().distSqr(b.min())));
		// the wings standing and going up ({minX, minZ, maxX, maxZ, 1 if going up})
		List<int[]> wings = new ArrayList<>();
		for (Works.Built b : works.built()) {
			if (b.entry().equals(ID)) {
				wings.add(new int[] {b.min().getX(), b.min().getZ(), b.max().getX(), b.max().getZ(), 0});
			}
		}
		for (Works.Project p : works.projects()) {
			Planner.Layout l = p.entry().equals(ID) ? Construction.layout(level, f, p) : null;
			if (l != null) {
				wings.add(new int[] {l.min().getX(), l.min().getZ(), l.max().getX(), l.max().getZ(), 1});
			}
		}
		List<int[]> taken = null;
		int looked = 0;
		for (Works.Built host : hosts) {
			if (looked >= HOSTS_LOOKED) {
				break;
			}
			int has = 0;
			boolean going = false;
			for (int[] w : wings) {
				// (touching the host: on it)
				if (w[0] <= host.max().getX() + 1 && w[2] >= host.min().getX() - 1 && w[1] <= host.max().getZ() + 1 && w[3] >= host.min().getZ() - 1) {
					has++;
					going |= w[4] == 1;
				}
			}
			if (going || has >= MAX_WINGS) {
				continue;
			}
			Buildings.Kit k = Buildings.Kit.of(level, f, host.variant(), host.variant());
			if (k.blossom && !k.classic) {
				// (drawn the older way among the cherry trees: not on the grid)
				continue;
			}
			looked++;
			if (taken == null) {
				taken = Planner.taken(level, f);
			}
			Fit fit = fit(level, f, works, host, k, has, taken);
			if (fit != null) {
				return fit;
			}
		}
		return null;
	}

	/** A wing on {@code host} (which has {@code has} already), or null: its sides and back in turn, each kind of wing, each place along. */
	private static @Nullable Fit fit(ServerLevel level, Faction f, Works.Site works, Works.Built host, Buildings.Kit k, int has, List<int[]> taken) {
		Rotation hr = host.rotation().orElse(Rotation.NONE);
		int xs = host.max().getX() - host.min().getX() + 1, zs = host.max().getZ() - host.min().getZ() + 1;
		boolean quarter = hr == Rotation.CLOCKWISE_90 || hr == Rotation.COUNTERCLOCKWISE_90;
		int hw = quarter ? zs : xs, hd = quarter ? xs : zs;
		if ((hw - 1) % Modules.STEP != 0 || (hd - 1) % Modules.STEP != 0) {
			return null;
		}
		Blueprint hostBp = new Blueprint(host.entry(), hw, hd, 1, List.of());
		int cw = (hw - 1) / Modules.STEP, cd = (hd - 1) / Modules.STEP;
		int design = HOSTS.indexOf(host.entry());
		Room[][] kinds = KINDS[design];
		long mix = host.variant() * 0x9E3779B97F4A7C15L + has * 0xC2B2AE3D27D4EB4FL;
		mix ^= mix >>> 29;
		Direction[] sides = {Direction.EAST, Direction.SOUTH, Direction.WEST};
		int firstSide = Math.floorMod(mix, sides.length), firstKind = Math.floorMod(mix >>> 8, kinds.length);
		Blueprint[] drawn = new Blueprint[kinds.length];
		for (int si = 0; si < sides.length; si++) {
			Direction side = sides[(firstSide + si) % sides.length];
			// (the wing's side toward the host faces back at it)
			Rotation wr = Planner.facing(hr.rotate(side).getOpposite());
			int run = side == Direction.SOUTH ? cw : cd;
			for (int ki = 0; ki < kinds.length; ki++) {
				int kind = (firstKind + ki) % kinds.length;
				int n = kinds[kind].length;
				if (n > run) {
					continue;
				}
				if (drawn[kind] == null) {
					drawn[kind] = draw(k, kinds[kind]);
				}
				Blueprint bp = drawn[kind];
				for (int a = 0; a + n <= run; a++) {
					// the run's two ends on the host's wall line, as the host stands
					int lo = a * Modules.STEP, hi = (a + n) * Modules.STEP;
					BlockPos pa = switch (side) {
						case EAST -> new BlockPos(hw - 1, 0, lo);
						case WEST -> new BlockPos(0, 0, lo);
						default -> new BlockPos(lo, 0, hd - 1);
					};
					BlockPos pb = switch (side) {
						case EAST -> new BlockPos(hw - 1, 0, hi);
						case WEST -> new BlockPos(0, 0, hi);
						default -> new BlockPos(hi, 0, hd - 1);
					};
					BlockPos wa = host.min().offset(Planner.turn(hostBp, pa, hr)), wb = host.min().offset(Planner.turn(hostBp, pb, hr));
					// the wing's own two ends on that line (just north of it, as drawn)
					BlockPos q0 = Planner.turn(bp, new BlockPos(0, 0, -1), wr), q1 = Planner.turn(bp, new BlockPos(bp.width() - 1, 0, -1), wr);
					BlockPos origin = wa.subtract(q0);
					if (!origin.offset(q1).equals(wb)) {
						origin = wb.subtract(q0);
						if (!origin.offset(q1).equals(wa)) {
							continue;
						}
					}
					if (sits(level, f, works, host, bp, origin, wr, taken)) {
						return new Fit(new Planner.Placing(origin, wr, 0.0, false), variant(host.variant(), design, kind));
					}
				}
			}
		}
		return null;
	}

	/** Whether wing {@code bp} can go up at {@code origin}, turned {@code wr}, against {@code host}. */
	private static boolean sits(ServerLevel level, Faction f, Works.Site works, Works.Built host, Blueprint bp, BlockPos origin, Rotation wr,
		List<int[]> taken) {
		int[] size = Planner.turned(bp, wr);
		int x0 = origin.getX(), z0 = origin.getZ(), x1 = x0 + size[0] - 1, z1 = z0 + size[1] - 1, floor = origin.getY();
		// in its land
		for (int[] c : new int[][] {{x0 - Planner.MARGIN, z0 - Planner.MARGIN}, {x1 + Planner.MARGIN, z0 - Planner.MARGIN},
			{x0 - Planner.MARGIN, z1 + Planner.MARGIN}, {x1 + Planner.MARGIN, z1 + Planner.MARGIN}}) {
			BlockPos at = new BlockPos(c[0], 0, c[1]);
			if (f.claims().isEmpty() ? f.seat().atY(0).distSqr(at) > (double)Planner.NO_LAND_RADIUS * Planner.NO_LAND_RADIUS
				: !f.claims(ChunkPos.containing(at))) {
				return false;
			}
		}
		// clear of the seat
		int sx = f.seat().getX(), sz = f.seat().getZ();
		if (sx >= x0 - Planner.SEAT_CLEAR && sx <= x1 + Planner.SEAT_CLEAR && sz >= z0 - Planner.SEAT_CLEAR && sz <= z1 + Planner.SEAT_CLEAR) {
			return false;
		}
		// clear of everything taken but its host
		for (int[] t : taken) {
			boolean own = t[0] == host.min().getX() && t[1] == host.min().getZ() && t[2] == host.max().getX() && t[3] == host.max().getZ();
			if (!own && x0 - Planner.GAP <= t[2] && x1 + Planner.GAP >= t[0] && z0 - Planner.GAP <= t[3] && z1 + Planner.GAP >= t[1]) {
				return false;
			}
		}
		// inside the walls, as any building
		if (WalledTowns.walled(level.getServer(), f) ? !WalledTowns.plannable(level, f, x0 - Planner.GAP, z0 - Planner.GAP, x1 + Planner.GAP, z1 + Planner.GAP)
			: !Enclosure.inside(works, x0 - Planner.GAP, z0 - Planner.GAP, x1 + Planner.GAP, z1 + Planner.GAP)) {
			return false;
		}
		if (!com.jaymoskingdoms.Loaded.made(level, x0 - 1, z0 - 1, x1 + 1, z1 + 1)) {
			return false;
		}
		// the host's wall all along the run (no gap, no corner of it missing), and a way through it into a room
		int span = bp.width() - 1;
		for (int x = 0; x <= span; x++) {
			for (int y = 1; y < Modules.STOREY; y++) {
				if (open(level.getBlockState(origin.offset(Planner.turn(bp, new BlockPos(x, y, -1), wr))))) {
					return false;
				}
			}
		}
		boolean way = false;
		for (int c = 0; c * Modules.STEP < span && !way; c++) {
			way = doorway(level, bp, origin, wr, c, true) != null;
		}
		if (!way) {
			return false;
		}
		// the ground: natural, dry, within reach of the host's floor, open above up to the wing's roof and a block more
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				int ground = Integer.MIN_VALUE;
				for (int y = floor + bp.height() + 1; y >= floor - Planner.LEVEL_TOLERANCE; y--) {
					BlockState state = level.getBlockState(new BlockPos(x, y, z));
					if (!state.getFluidState().isEmpty()) {
						return false;
					}
					if (!open(state)) {
						ground = y;
						break;
					}
				}
				if (ground == Integer.MIN_VALUE || ground > floor + Planner.LEVEL_TOLERANCE || !Storehouse.ground(level.getBlockState(new BlockPos(x, ground, z)))) {
					return false;
				}
			}
		}
		return true;
	}

	/** Air, or a plant or snow (no fluid): what a wing may stand in. */
	private static boolean open(BlockState state) {
		return state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty();
	}

	/**
	 * The two wall blocks to knock out for a doorway from wing cell {@code c} into the host: the middle of its wall, two
	 * high, with the host's floor open behind it and the wing's in front ({@code planning}: or ground the builders will dig
	 * out). Null if there's no way through there.
	 */
	static @Nullable List<BlockPos> doorway(ServerLevel level, Blueprint bp, BlockPos origin, Rotation wr, int c, boolean planning) {
		int x = c * Modules.STEP + 2;
		List<BlockPos> out = new ArrayList<>(2);
		for (int y = 1; y <= 2; y++) {
			BlockPos wall = origin.offset(Planner.turn(bp, new BlockPos(x, y, -1), wr));
			BlockState state = level.getBlockState(wall);
			if (open(state) || state.getBlock() instanceof DoorBlock || level.getBlockEntity(wall) != null || state.getDestroySpeed(level, wall) < 0) {
				return null;
			}
			BlockState front = level.getBlockState(origin.offset(Planner.turn(bp, new BlockPos(x, y, 0), wr)));
			if (!open(level.getBlockState(origin.offset(Planner.turn(bp, new BlockPos(x, y, -2), wr))))
				|| !(open(front) || planning && Construction.clearable(front))) {
				return null;
			}
			out.add(wall);
		}
		return out;
	}

	/** A wing just finished: the doorway knocked through the host's wall (its blocks to storage), from the middle room out. */
	static void finished(ServerLevel level, Faction f, Planner.Layout l, Rotation wr) {
		Blueprint bp = l.blueprint();
		int n = (bp.width() - 1) / Modules.STEP;
		for (int i = 0; i < n; i++) {
			// (the middle first, then out either way)
			int c = n / 2 + (i % 2 == 0 ? i / 2 : -(i + 1) / 2);
			if (c < 0 || c >= n) {
				continue;
			}
			List<BlockPos> way = doorway(level, bp, l.min(), wr, c, false);
			if (way != null) {
				for (BlockPos at : way) {
					Construction.knockOut(level, f, at);
				}
				return;
			}
		}
	}
}
