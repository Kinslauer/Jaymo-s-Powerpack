package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import org.jspecify.annotations.Nullable;

/**
 * A town's grain mills (Andy, 2026-12-09: "Villagers should also have plots for horse drawn work carts grinding wheat into
 * bread. there can also be hand powered ones and the windmills should actually be used."; his picks m1 to m8, all on the
 * suggestion). Three kinds stand in a town:
 * <ul>
 * <li><b>The windmill</b> ({@link TownNeeds#MILL}, or one of Epic Structures: Villages' windmill towers that Kitchen makes
 * turn): its sails on a shaft into a grindstone. (m5) A town on open, windy land with no running water builds one: plains,
 * savanna, meadows, coasts and hills ({@link #windy}); a town in forest, jungle, swamp or taiga keeps the horse mill instead.</li>
 * <li><b>The horse mill</b> ({@link #HORSE_MILL}, m2 and m4): a round fenced plot with Kitchen's horse grindstone in the
 * middle under an open-sided roof, a worn track round it where the horse walks the sweep bar, hay and a water trough by the
 * fence. A farming settlement with neither running water nor open, windy land keeps one ({@link TownNeeds}), a little out
 * from the middle, toward its fields.</li>
 * <li><b>The watermill</b> ({@link Watermills}, Andy's watermill picks): a mill house on a river bank, Kitchen's waterwheel in
 * the current on a shaft into its grindstone.</li>
 * </ul>
 * (Andy's watermill picks, w4) Each town builds one of the three as its main mill: a watermill by running water, else a
 * windmill on windy land, else a horse mill ({@link TownNeeds}). Where a town has more than one, its miller works them in that
 * order ({@link Millers}).
 * (m7) A town that lacks one stakes it as a project its builders work on, finished whole only while nobody is near
 * ({@link TownNeeds}), as the plains windmill always was. Its miller ({@link Millers}) works them. (w5) The stones are the
 * town's: flour taken out of one by a player who doesn't belong to it is a theft, seen or found out later ({@link #used}).
 * <p>
 * Without Jaymo's Kitchen the horse mill is a plain grindstone in its ring, and nothing grinds.
 */
final class Mills {
	/** The horse mill's catalogue entry. */
	static final String HORSE_MILL = "horse_mill";
	/** The horse mill plot's size (its stone in the middle), and how high its roof may reach. */
	static final int SIZE = 11, MID = 5, HEIGHT = 12;
	/** A horse mill goes up this far from the seat (blocks): out toward the fields, not on the square. */
	static final int RING_MIN = 18, RING_MAX = 72;
	/** A town's mills are looked for again after this long (ticks). */
	static final long LOOK_AGAIN = 6000L;
	/** A windmill's (or waterwheel's) hub is looked for this far round its stone (blocks). */
	static final int HUB_REACH = 9;
	/** A mill's kind, as {@link #look} finds them. */
	private static final int HORSE = 0, WIND = 1, WATER = 2;
	/** (m5) The land's words for open, windy country, and for sheltered country (which wins over them). */
	private static final String[] WINDY = {"plains", "meadow", "savanna", "steppe", "prairie", "grassland", "shrubland", "moor", "heath", "field",
		"hills", "highland", "windswept", "slopes", "peaks", "plateau", "downs", "tundra", "beach", "shore", "coast", "cliff"};
	private static final String[] SHELTERED = {"forest", "jungle", "swamp", "taiga", "woods", "woodland", "grove", "mangrove", "bayou", "rainforest",
		"marsh", "bog", "fen", "thicket"};

	/**
	 * One of a town's grindstones: where it is, where its miller stands to work it (beside a horse mill's or a watermill's stone,
	 * at the foot of a windmill's tower), its windmill's or waterwheel's hub (null: a horse mill), the town's, and whether the
	 * hub is a waterwheel's.
	 */
	record Site(BlockPos stone, BlockPos foot, @Nullable BlockPos hub, int faction, boolean water) {
		/** A windmill's stone. */
		boolean wind() {
			return this.hub != null && !this.water;
		}

		/** Turned by a wheel (a windmill's sails or a waterwheel), not a horse or hands. */
		boolean powered() {
			return this.hub != null;
		}
	}

	private record Found(List<Site> sites, long at) {
	}

	private static final Map<Integer, Found> FOUND = new HashMap<>();
	/** A player's look into one of a town's stones: what was in it then (to be checked once they're done). */
	private record Opened(int faction, BlockPos pos, int had, int carried, long at) {
	}

	private static final Map<UUID, Opened> OPEN = new HashMap<>();

	private Mills() {
	}

	static void register() {
		Planner.setRings(HORSE_MILL, RING_MIN, RING_MAX);
		Watermills.register();
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FOUND.clear();
			OPEN.clear();
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (player instanceof ServerPlayer sp && level instanceof ServerLevel server) {
				opened(sp, server, hit.getBlockPos());
			}
			return InteractionResult.PASS;
		});
	}

	/** The horse mill in every settlement's catalogue, built only when a farming town lacks one ({@link TownNeeds}). */
	static void registerCatalogue() {
		for (FactionType type : new FactionType[] {FactionType.KINGDOM, FactionType.FIEFDOM, FactionType.VILLAGE}) {
			Blueprint.register(type, new Blueprint.Entry(HORSE_MILL, (level, faction, variant) -> horseMill(Buildings.Kit.of(level, faction, variant, variant)),
				1, Integer.MAX_VALUE));
		}
		Watermills.registerCatalogue();
	}

	// ---- where mills go ----------------------------------------------------------------------------------------------------

	/** (m4) {@code f} farms, so it keeps a horse mill: a kingdom, fiefdom or village of the Overworld, not a sky village. */
	static boolean farming(ServerLevel level, Faction f) {
		return !f.fallen() && f.type() != FactionType.BARBARIAN && Stacked.at(level, f.seat(), Level.OVERWORLD) && !Havens.sky(level.getServer(), f);
	}

	/** {@code f} works what mills it has: a farming settlement, or the hanging town, whose windmills came with it. */
	static boolean working(ServerLevel level, Faction f) {
		return farming(level, f) || !f.fallen() && FarRealms.is(level.getServer(), f, FarRealms.HANGING);
	}

	/**
	 * (m5) {@code seat} stands on open, windy land: by the sea (a beach or shore round it), or on land whose commonest biome
	 * round it is plains, savanna, meadow, hills and the like, and not a forest, jungle, swamp or taiga.
	 */
	static boolean windy(ServerLevel level, BlockPos seat) {
		Map<String, Integer> votes = new HashMap<>();
		int coast = 0;
		for (int r = 0; r <= 48; r += 16) {
			for (int i = 0; i < (r == 0 ? 1 : 8); i++) {
				double a = i / 8.0 * Math.PI * 2.0;
				Holder<Biome> biome = Loaded.biome(level, seat.offset((int)Math.round(Math.cos(a) * r), 0, (int)Math.round(Math.sin(a) * r)));
				String name = biome.unwrapKey().map(key -> key.identifier().getPath()).orElse("plains");
				if (name.contains("beach") || name.contains("shore") || name.contains("ocean")) {
					coast++;
				} else if (!name.contains("river")) {
					votes.merge(name, 1, Integer::sum);
				}
			}
		}
		if (coast >= 3) {
			return true;
		}
		String land = votes.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("plains");
		for (String word : SHELTERED) {
			if (land.contains(word)) {
				return false;
			}
		}
		for (String word : WINDY) {
			if (land.contains(word)) {
				return true;
			}
		}
		return false;
	}

	// ---- the horse mill ----------------------------------------------------------------------------------------------------

	/**
	 * (m2) The horse mill (11 x 11, its gate north): a fence round a ring of worn track, Kitchen's horse grindstone on a stone
	 * step in the middle where the sweep bar turns, an open-sided hipped roof on four posts clear of the horse's walk, a
	 * lantern hung over the stone, hay and a water trough by the fence for the horse, and a barrel of sacks. Without Kitchen
	 * the stone is a plain grindstone.
	 */
	static Blueprint horseMill(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch(HORSE_MILL, SIZE, SIZE, HEIGHT);
		BlockState rail = k.pick(k.p.fence(), k.p.fence(), k.wallTop);
		BlockState track = k.pick(Blocks.COARSE_DIRT.defaultBlockState(), Blocks.DIRT_PATH.defaultBlockState(), Blocks.PACKED_MUD.defaultBlockState());
		for (int x = 0; x < SIZE; x++) {
			for (int z = 0; z < SIZE; z++) {
				double d = Math.sqrt((x - MID) * (x - MID) + (z - MID) * (z - MID));
				boolean edge = x == 0 || x == SIZE - 1 || z == 0 || z == SIZE - 1;
				s.set(x, 0, z, d < 1.0 ? k.p.floor() : d >= 2.0 && d <= 4.2 ? track : Blocks.GRASS_BLOCK.defaultBlockState());
				if (edge) {
					s.set(x, 1, z, rail);
				}
			}
		}
		s.set(MID, 1, 0, Buildings.Sketch.facing(k.gate, Direction.NORTH));
		// the posts, the roof and the lantern over the stone
		for (int[] c : new int[][] {{1, 1}, {SIZE - 2, 1}, {1, SIZE - 2}, {SIZE - 2, SIZE - 2}}) {
			for (int y = 1; y <= 4; y++) {
				s.set(c[0], y, c[1], k.p.log());
			}
		}
		s.hip(1, SIZE - 2, 1, SIZE - 2, 5, k.roofStairs, k.roofSlab);
		s.set(MID, 4, MID, Buildings.Sketch.hanging(Blocks.LANTERN));
		// the stone
		s.set(MID, 1, MID, stone(k));
		// for the horse: hay and a water trough by the fence (clear of its walk), and the sacks' barrel
		boolean mirrored = k.chance(0.5);
		int west = mirrored ? SIZE - 2 : 1, east = mirrored ? 1 : SIZE - 2;
		s.set(west, 1, 7, Blocks.HAY_BLOCK.defaultBlockState());
		s.set(west, 1, 8, Blocks.HAY_BLOCK.defaultBlockState());
		s.set(east, 1, 7, Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3));
		s.set(east, 1, 8, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
		return s.done();
	}

	/** Kitchen's horse grindstone, facing north; vanilla's grindstone without Kitchen. */
	private static BlockState stone(Buildings.Kit k) {
		Block block = SteamGoods.block(SteamGoods.KITCHEN, "grindstone");
		if (block == null) {
			return Blocks.GRINDSTONE.defaultBlockState();
		}
		BlockState state = block.defaultBlockState();
		return state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH) : state;
	}

	// ---- finding a town's mills ---------------------------------------------------------------------------------------------

	/** {@code f}'s grindstones (watermills, windmills and horse mills) in loaded land, looked for again every {@link #LOOK_AGAIN}. */
	static List<Site> of(ServerLevel level, Faction f) {
		long now = level.getGameTime();
		Found found = FOUND.get(f.id());
		if (found != null && now - found.at() < LOOK_AGAIN) {
			return found.sites();
		}
		List<Site> sites = look(level, f);
		FOUND.put(f.id(), new Found(sites, now));
		return sites;
	}

	/** Forget {@code f}'s mills (one was just built or torn down). */
	static void forget(int faction) {
		FOUND.remove(faction);
	}

	/**
	 * Whether {@code f} has a mill, as far as is known without its land loaded: one it built, or one seen there last look (an
	 * Epic windmill). For caravans choosing where flour is wanted.
	 */
	static boolean has(net.minecraft.server.MinecraftServer server, Faction f) {
		Found found = FOUND.get(f.id());
		if (found != null && !found.sites().isEmpty()) {
			return true;
		}
		for (Works.Built b : Works.of(server, f.id()).built()) {
			if (b.ruined() == 0L && (b.entry().equals(TownNeeds.MILL) || b.entry().equals(HORSE_MILL) || b.entry().equals(Watermills.ENTRY))) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code f} has a mill a miller can work. */
	static boolean any(ServerLevel level, Faction f) {
		return !of(level, f).isEmpty();
	}

	private static List<Site> look(ServerLevel level, Faction f) {
		Block grindstone = SteamGoods.block(SteamGoods.KITCHEN, "grindstone");
		if (grindstone == null) {
			return List.of();
		}
		// (each with its kind: a horse mill's, a windmill's or a watermill's)
		Map<BoundingBox, Integer> boxes = new java.util.LinkedHashMap<>();
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			if (b.ruined() == 0L && (b.entry().equals(TownNeeds.MILL) || b.entry().equals(HORSE_MILL) || b.entry().equals(Watermills.ENTRY))) {
				// (a watermill's wheel may have been set a block down to the water: Watermills.built)
				BoundingBox box = BoundingBox.fromCorners(b.min(), b.top());
				boxes.put(b.entry().equals(Watermills.ENTRY) ? box.inflatedBy(0, 1, 0) : box,
					b.entry().equals(TownNeeds.MILL) ? WIND : b.entry().equals(Watermills.ENTRY) ? WATER : HORSE);
			}
		}
		Seats.Found village = Seats.structureAt(level, f.seat(), Seats::village);
		if (village.start() != null) {
			for (StructurePiece piece : village.start().getPieces()) {
				String name = Seats.name(piece);
				if (TownNeeds.WINDMILL_PIECES.stream().anyMatch(name::contains)) {
					boxes.put(piece.getBoundingBox(), WIND);
				}
			}
		}
		if (FarRealms.is(level.getServer(), f, FarRealms.HANGING)) {
			// (the windmills on the hanging town's mill hall, cut into its tiles)
			Seats.Found town = Seats.structureAt(level, f.seat(), h -> h.is(JaymosKingdoms.id(FarRealms.HANGING)));
			if (town.start() != null) {
				for (StructurePiece piece : town.start().getPieces()) {
					boxes.put(piece.getBoundingBox(), WIND);
				}
			}
		}
		Block windmill = SteamGoods.block(SteamGoods.KITCHEN, "windmill"), waterwheel = SteamGoods.block(SteamGoods.KITCHEN, "waterwheel");
		List<Site> out = new ArrayList<>();
		for (Map.Entry<BoundingBox, Integer> e : boxes.entrySet()) {
			BoundingBox box = e.getKey();
			if (!Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ())) {
				continue;
			}
			for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
				if (level.getBlockState(p).is(grindstone) && out.stream().noneMatch(s -> s.stone().equals(p))) {
					BlockPos stone = p.immutable();
					int kind = e.getValue();
					Block wheel = kind == WIND ? windmill : kind == WATER ? waterwheel : null;
					BlockPos hub = wheel == null ? null : hub(level, stone, wheel);
					// (a windmill's stone is up in its tower: its miller works the sack hoist from the ground floor)
					BlockPos foot = Construction.standable(level, kind != WIND || hub == null ? stone : new BlockPos(stone.getX(), box.minY() + 1, stone.getZ()), 6);
					out.add(new Site(stone, foot, hub, f.id(), kind == WATER && hub != null));
				}
			}
		}
		return List.copyOf(out);
	}

	/** The wheel whose shaft runs to {@code stone}: the nearest windmill (or waterwheel) hub round it, or null (a horse mill). */
	private static @Nullable BlockPos hub(ServerLevel level, BlockPos stone, Block wheel) {
		BlockPos best = null;
		for (BlockPos p : BlockPos.betweenClosed(stone.offset(-HUB_REACH, -2, -HUB_REACH), stone.offset(HUB_REACH, HUB_REACH, HUB_REACH))) {
			if (level.getBlockState(p).is(wheel) && (best == null || p.distSqr(stone) < best.distSqr(stone))) {
				best = p.immutable();
			}
		}
		return best;
	}

	/** The town site of the grindstone at {@code pos}, or null if it's no town's. */
	static @Nullable Site at(ServerLevel level, BlockPos pos) {
		Faction f = Factions.around(level.getServer(), level, pos, Economy.POPULATION_RANGE);
		if (f == null) {
			return null;
		}
		for (Site s : of(level, f)) {
			if (s.stone().equals(pos)) {
				return s;
			}
		}
		return null;
	}

	// ---- the stones' contents ------------------------------------------------------------------------------------------------

	/** What's waiting to be ground in the stone at {@code site} (its input), or empty. */
	static ItemStack input(ServerLevel level, Site site) {
		return level.getBlockEntity(site.stone()) instanceof Container c && c.getContainerSize() > 1 ? c.getItem(0) : ItemStack.EMPTY;
	}

	/** What's been ground (its output), or empty. */
	static ItemStack output(ServerLevel level, Site site) {
		return level.getBlockEntity(site.stone()) instanceof Container c && c.getContainerSize() > 1 ? c.getItem(1) : ItemStack.EMPTY;
	}

	/** Loads {@code stack} into the stone (as a hopper would, from above); what didn't go in. */
	static ItemStack load(ServerLevel level, Site site, ItemStack stack) {
		if (!(level.getBlockEntity(site.stone()) instanceof net.minecraft.world.WorldlyContainer c) || !c.canPlaceItemThroughFace(0, stack, Direction.UP)) {
			return stack;
		}
		ItemStack in = c.getItem(0);
		int room = in.isEmpty() ? stack.getMaxStackSize() : in.getMaxStackSize() - in.getCount();
		int moved = Math.min(room, stack.getCount());
		if (moved <= 0) {
			return stack;
		}
		c.setItem(0, in.isEmpty() ? stack.copyWithCount(moved) : in.copyWithCount(in.getCount() + moved));
		c.setChanged();
		return stack.copyWithCount(stack.getCount() - moved);
	}

	/** Takes what's been ground out of the stone. */
	static ItemStack takeOutput(ServerLevel level, Site site) {
		if (!(level.getBlockEntity(site.stone()) instanceof Container c) || c.getContainerSize() < 2) {
			return ItemStack.EMPTY;
		}
		ItemStack out = c.removeItem(1, c.getItem(1).getCount());
		c.setChanged();
		return out;
	}

	// ---- (w5) the town's stones are the town's --------------------------------------------------------------------------------

	/** A player's hand on one of a town's stones: what was in it is noted, and looked at again next tick. */
	private static void opened(ServerPlayer player, ServerLevel level, BlockPos pos) {
		if (level != Factions.level(level.getServer()) || player.isSpectator() || player.isCreative()) {
			return;
		}
		Block grindstone = SteamGoods.block(SteamGoods.KITCHEN, "grindstone");
		if (grindstone == null || !level.getBlockState(pos).is(grindstone)) {
			return;
		}
		Site site = at(level, pos);
		if (site == null || Placed.byPlayer(player, level, pos, level.getBlockState(pos))) {
			return;
		}
		Faction f = Factions.get(level.getServer(), site.faction());
		if (f == null || Theft.exempt(player, f)) {
			return;
		}
		ItemStack had = output(level, site);
		Item flour = had.isEmpty() ? null : had.getItem();
		if (flour == null) {
			return;
		}
		int carried = player.getInventory().countItem(flour);
		Opened open = new Opened(f.id(), pos.immutable(), had.getCount(), carried, level.getGameTime());
		OPEN.put(player.getUUID(), open);
		level.getServer().execute(() -> checked(player, level, open, flour));
	}

	/** The stone a moment after: what went from it into the player's pack was taken. */
	private static void checked(ServerPlayer player, ServerLevel level, Opened open, Item flour) {
		if (OPEN.get(player.getUUID()) != open) {
			return;
		}
		OPEN.remove(player.getUUID());
		Faction f = Factions.get(level.getServer(), open.faction());
		Site site = at(level, open.pos());
		if (f == null || site == null) {
			return;
		}
		ItemStack now = output(level, site);
		int out = open.had() - (now.is(flour) ? now.getCount() : 0);
		int gained = player.getInventory().countItem(flour) - open.carried();
		int taken = Math.min(out, gained);
		if (taken <= 0 || Wars.plunder(player, level, f, taken)) {
			return;
		}
		StolenGoods.markTaken(player, level, flour, taken, f);
		Theft.commit(player, level, f, Theft.Crime.TAKE, open.pos(), null, true);
	}
}
