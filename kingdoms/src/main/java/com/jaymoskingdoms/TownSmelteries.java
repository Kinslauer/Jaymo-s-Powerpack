package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.TreeLocks;
import com.mojang.serialization.Codec;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's smeltery picks, 2026-12-16) Every settlement with a smith has a Tinkers smeltery beside its smithy: a lean-to
 * annex against the smithy's side wall, on levelled ground with the path joined up (w1, p1). Our own smithy has it drawn
 * into its plan ({@link Buildings#smithy}); another mod's smithy gets one built on the nearest clear flat ground within
 * {@link #REACH} of its forge, when the town is fitted ({@link TownFitting}), when the builders finish one
 * ({@link TownFitting#built}), or, for any other place a town smith works (citadel courtyards, havens, sky towns), the first
 * time its smith is seen at work with none near ({@link #want}).
 * <ul>
 * <li><b>Sizes</b> (w3): a village's is 3 by 3 inside and 2 high; a town's or a realm's seat's 3 by 3 and 3 high with
 * seared glass windows; a capital's 5 by 5 and 3 high with an alloyer beside it on a seared heater.</li>
 * <li><b>What's at it</b> (p3): the controller on the front, a drain with a faucet over a casting table (an ingot cast set
 * on it) and a casting basin beside it, a seared tank in its wall that its smith keeps in lava to heat it, and a cauldron
 * of lava as the store that's filled from. Its pour-offs are set one of four ways (a town's own, by its
 * place): the drain left or right of the controller, two drains (the table and the basin each under a faucet), or the
 * drain in the far side wall.</li>
 * <li><b>Its look</b> (p4): seared brick and glass; the lean-to's posts, roof and floor in the town's wood and stone;
 * a few cracked bricks on an old town's (one already standing when it's fitted).</li>
 * <li><b>Cover</b> (c1 to c3): a roof wherever the land gets rain or snow; in dry lands it stands open, a grate of chains
 * and iron bars over its top so nothing falls in to be cooked into blood. A short stone chimney with a campfire's smoke
 * stands at its back corner.</li>
 * <li><b>Players</b> (u1, u2): ask the smith on the hail wheel to hire it ({@link SmelteryWork#hire}) until you walk off
 * ({@link #WALK_OFF}); hired, the Smelter trade isn't needed for it ({@link TreeLocks}). Used unhired it's the town's work
 * block used without leave ({@link Theft.Crime#JOB_BLOCK}).</li>
 * </ul>
 * The smeltery's blocks (Jaymo's Tinkering's) are found by their ids, so Kingdoms runs without it (nothing is built then).
 */
public final class TownSmelteries {
	/** How far from the smithy's forge its smeltery may stand (blocks). */
	static final int REACH = 6;
	/** How near a smith's work place a town smeltery counts as theirs (blocks). */
	static final int NEAR = 16;
	/** A hired smeltery is yours until you're this far from it (blocks). */
	static final double WALK_OFF = 24.0;
	/** Nobody this near when one is raised for a smith seen at work (they'd see it appear). */
	static final double UNSEEN = 24.0;
	/** A smith's work place with no room for one is tried again after this long (ticks: three days). */
	static final long RETRY_TICKS = 3 * 24000L;
	/** The ground under a smeltery may rise and fall this much. */
	static final int SPREAD = 2;
	/** How far out its front path looks for the town's own path to join (blocks). */
	static final int PATH_REACH = 8;
	/** How many of an old town's smeltery bricks are cracked. */
	static final int OLD_CRACKS = 3;
	/** How often a player using a town smeltery unhired is taken up for it (ticks). */
	static final long THEFT_EVERY = 200L;

	static final String CONTROLLER = "tconstruct:smeltery_controller", BRICKS = "tconstruct:seared_bricks",
		CRACKED = "tconstruct:seared_cracked_bricks", TANK = "tconstruct:seared_fuel_tank", HEATER = "tconstruct:seared_heater",
		GLASS = "tconstruct:seared_glass", DRAIN = "tconstruct:seared_drain", FAUCET = "tconstruct:seared_faucet",
		TABLE = "tconstruct:seared_table", BASIN = "tconstruct:seared_basin", ALLOYER = "tconstruct:scorched_alloyer",
		MELTER = "tconstruct:seared_melter";
	/** The blocks of a smeltery a player works (the Smelter trade's stations, and the lava store). */
	static final Set<String> PARTS = Set.of(CONTROLLER, DRAIN, FAUCET, TABLE, BASIN, ALLOYER, TANK, HEATER,
		"tconstruct:seared_channel", MELTER);

	/** How big a settlement's smeltery is (w3): inside across, and high. */
	public enum Size {
		VILLAGE(3, 2, false, false), TOWN(3, 3, true, false), CAPITAL(5, 3, true, true);

		final int inside, high;
		final boolean glass, alloyer;

		Size(int inside, int high, boolean glass, boolean alloyer) {
			this.inside = inside;
			this.high = high;
			this.glass = glass;
			this.alloyer = alloyer;
		}

		/** Across its walls. */
		int outer() {
			return this.inside + 2;
		}

		/** The annex: the smeltery and a column beside it for the lean-to's posts. */
		int width() {
			return this.outer() + 1;
		}

		/** The annex: a row in front for the casting table and the smith, and the smeltery behind it. */
		int depth() {
			return this.outer() + 1;
		}
	}

	/** The town smelteries standing (their controllers, packed), in the Overworld. */
	static final AttachmentType<List<Long>> STANDING = AttachmentRegistry.create(JaymosKingdoms.id("town_smelteries"),
		builder -> builder.persistent(Codec.LONG.listOf()));
	/** The town smeltery a player has hired (its controller, packed): known to their own game too, for the trade's lock. */
	static final AttachmentType<Long> HIRED = AttachmentRegistry.create(JaymosKingdoms.id("hired_smeltery"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));

	/** Smiths' work places with none near, waiting for nobody to be looking (place → faction). */
	private static final Map<BlockPos, Integer> WANTED = new LinkedHashMap<>();
	/** Work places tried (place → when it may be tried again). */
	private static final Map<BlockPos, Long> TRIED = new HashMap<>();
	/** Players last taken up for using a town smeltery unhired (player → when). */
	private static final Map<UUID, Long> TAKEN_UP = new HashMap<>();

	private TownSmelteries() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TownSmelteries::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WANTED.clear();
			TRIED.clear();
			TAKEN_UP.clear();
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (player instanceof ServerPlayer sp && level instanceof ServerLevel server) {
				used(sp, server, hit.getBlockPos());
			}
			return InteractionResult.PASS;
		});
	}

	/** Whether Jaymo's Tinkering's smeltery is in the game. */
	static boolean available() {
		return JobHalls.byId(CONTROLLER) != null;
	}

	/** The smeltery's size for a settlement held by {@code f} (null: nobody's, a village). */
	static Size size(MinecraftServer server, @Nullable Faction f) {
		if (f == null || f.fallen() || !f.type().isRealm()) {
			return Size.VILLAGE;
		}
		return capital(server, f) ? Size.CAPITAL : Size.TOWN;
	}

	/** A kingdom that answers to nobody and has towns of its own answering to it. */
	static boolean capital(MinecraftServer server, Faction f) {
		if (f.type() != FactionType.KINGDOM || f.overlord() >= 0) {
			return false;
		}
		for (Faction other : Factions.all(server)) {
			if (other.overlord() == f.id() && !other.fallen()) {
				return true;
			}
		}
		return false;
	}

	/** Whether the land at {@code pos} gets no rain or snow (a desert, the badlands, a savanna): its smeltery stands open. */
	static boolean dry(ServerLevel level, BlockPos pos) {
		return Loaded.biome(level, pos).value().getPrecipitationAt(pos, level.getSeaLevel()) == Biome.Precipitation.NONE;
	}

	// ---- the design -------------------------------------------------------------------------------------------------

	/**
	 * Draws a smeltery annex into {@code s} with its left side at {@code ox} (against the smithy's wall, at {@code ox - 1}),
	 * its front at z 0: {@code layout} sets its pour-offs (0 to 3), {@code roofed} whether it has a roof (else a grate),
	 * {@code old} whether a few of its bricks are cracked. Nothing is drawn without Jaymo's Tinkering.
	 */
	static void draw(Buildings.Sketch s, int ox, Size size, Palette p, boolean roofed, int layout, boolean old, long salt) {
		BlockState bricks = JobHalls.byId(BRICKS), glass = JobHalls.byId(GLASS), controller = JobHalls.byId(CONTROLLER),
			drain = JobHalls.byId(DRAIN), faucet = JobHalls.byId(FAUCET), table = JobHalls.byId(TABLE), basin = JobHalls.byId(BASIN),
			tank = JobHalls.byId(TANK), cracked = JobHalls.byId(CRACKED);
		if (bricks == null || controller == null || drain == null || faucet == null || table == null || tank == null) {
			return;
		}
		if (glass == null) {
			glass = bricks;
		}
		int o = size.outer(), w = size.width(), d = size.depth(), h = size.high, cx = o / 2;
		// the floor: the town's stone round it, seared brick under it, the path in front
		for (int x = 0; x < w; x++) {
			for (int z = 0; z < d; z++) {
				boolean under = x < o && z >= 1;
				s.set(ox + x, 0, z, under ? bricks : z == 0 ? p.path() : p.floor());
			}
		}
		// the walls: seared brick all round, glass windows along the open side and the back for a town's and up
		List<int[]> walls = new ArrayList<>();
		for (int y = 1; y <= h; y++) {
			for (int x = 0; x < o; x++) {
				for (int z = 1; z <= o; z++) {
					boolean edge = x == 0 || x == o - 1 || z == 1 || z == o;
					if (!edge) {
						continue;
					}
					boolean corner = (x == 0 || x == o - 1) && (z == 1 || z == o);
					boolean window = size.glass && y == 2 && !corner && (x == o - 1 || z == o);
					s.set(ox + x, y, z, window ? glass : bricks);
					if (!window) {
						walls.add(new int[] {x, y, z});
					}
				}
			}
		}
		s.set(ox + cx, 1, 1, Buildings.Sketch.facing(controller.getBlock(), Direction.NORTH));
		// (Andy's pick p3, and his note: other ways of setting it out) the pour-offs, set one of four ways
		BlockState lava = Blocks.LAVA_CAULDRON.defaultBlockState();
		int store;
		// the tank that heats it: in the front wall on the controller's free side, or in the side wall when both sides pour
		int[] fuel = {cx + 1, 1};
		switch (Math.floorMod(layout, 4)) {
			case 1 -> {
				// the drain right of the controller, the basin beyond the table, the lava at the left
				pour(s, ox + cx + 1, Direction.NORTH, drain, faucet, table);
				set(s, ox + cx + 2, 1, 0, basin);
				store = 0;
				fuel = new int[] {cx - 1, 1};
			}
			case 2 -> {
				// two drains: the table and the basin each under a faucet
				pour(s, ox + cx - 1, Direction.NORTH, drain, faucet, table);
				if (basin != null) {
					pour(s, ox + cx + 1, Direction.NORTH, drain, faucet, basin);
				}
				store = -1;
				fuel = new int[] {o - 1, 1 + o / 2};
			}
			case 3 -> {
				// the drain in the far side wall, pouring out the side under the lean-to
				int z = 1 + o / 2;
				s.set(ox + o - 1, 2, z, Buildings.Sketch.facing(drain.getBlock(), Direction.EAST));
				s.set(ox + o, 1, z, table);
				s.set(ox + o, 2, z, Buildings.Sketch.facing(faucet.getBlock(), Direction.EAST));
				set(s, ox + o, 1, z + 1, basin);
				store = cx - 1;
			}
			default -> {
				// the drain left of the controller, the basin beyond the table, the lava at the right
				pour(s, ox + cx - 1, Direction.NORTH, drain, faucet, table);
				set(s, ox + Math.max(0, cx - 2), 1, 0, cx - 2 >= 0 && cx - 2 != cx - 1 ? basin : null);
				store = o - 1;
			}
		}
		s.set(ox + fuel[0], 1, fuel[1], tank);
		if (store >= 0) {
			s.set(ox + store, 1, 0, lava);
		} else {
			// (both drains in front: the lava stands beside the smeltery, under the lean-to)
			s.set(ox + o, 1, o - 1, lava);
		}
		if (size.alloyer) {
			BlockState alloyer = JobHalls.byId(ALLOYER);
			if (alloyer != null) {
				// on a heater, for its fuel
				BlockState heater = JobHalls.byId(HEATER);
				s.set(ox + o, 1, 2, heater == null ? Blocks.MAGMA_BLOCK.defaultBlockState() : Buildings.Sketch.facing(heater.getBlock(), Direction.EAST));
				s.set(ox + o, 2, 2, Buildings.Sketch.facing(alloyer.getBlock(), Direction.EAST));
			}
		}
		if (old) {
			// (p4) an old town's: a few bricks cracked (its mason grouts them in time: SmelteryWork)
			// (left as they were: the drains, the tank and the controller, set over the bricks above)
			walls.removeIf(at -> at[2] == 1 && at[1] <= 2 && at[0] >= cx - 1 && at[0] <= cx + 1 || at[0] == o - 1 && at[2] == 1 + o / 2);
			if (cracked != null && !walls.isEmpty()) {
				for (int i = 0; i < OLD_CRACKS; i++) {
					int[] at = walls.get((int) Math.floorMod(salt * 31L + i * 7919L, walls.size()));
					s.set(ox + at[0], at[1], at[2], cracked);
				}
			}
		}
		// the lean-to: posts at its open corners, and on the smeltery's back corners up to the roof
		int low = h + 2;
		int top = low + (w - 1) / 2;
		if (roofed) {
			for (int y = 1; y < low; y++) {
				s.set(ox + w - 1, y, 0, p.log());
			}
			for (int y = h + 1; y < top; y++) {
				s.set(ox, y, 1, p.log());
				s.set(ox, y, o, p.log());
			}
			// (c1) a roof of slabs falling away from the smithy's wall, half a block a step
			for (int x = 0; x < w; x++) {
				int i = w - 1 - x;
				int y = low + i / 2;
				BlockState slab = p.woodSlab().hasProperty(BlockStateProperties.SLAB_TYPE)
					? p.woodSlab().setValue(BlockStateProperties.SLAB_TYPE, i % 2 == 0 ? SlabType.BOTTOM : SlabType.TOP) : p.woodSlab();
				for (int z = 0; z < d; z++) {
					s.set(ox + x, y, z, slab);
				}
			}
		} else {
			// (c2, and Andy's note: iron bars as well) open to the sky: a grate of chains and iron bars over its top
			for (int x = 1; x < o - 1; x++) {
				for (int z = 2; z < o; z++) {
					s.set(ox + x, h + 1, z, z % 2 == 0 ? bars(true) : Buildings.Sketch.lying(Blocks.IRON_CHAIN.defaultBlockState(), Direction.Axis.X));
				}
			}
		}
		// (c3) a short stone chimney at the back corner, a campfire's smoke over it
		int chimney = (roofed ? top : h) + 2;
		for (int y = 1; y < chimney; y++) {
			s.set(ox + w - 1, y, d - 1, p.wall());
		}
		s.set(ox + w - 1, chimney, d - 1, Blocks.CAMPFIRE.defaultBlockState());
	}

	/** A drain in the front wall at {@code x}, 2 up, a faucet on it and {@code under} below the faucet. */
	private static void pour(Buildings.Sketch s, int x, Direction out, BlockState drain, BlockState faucet, BlockState under) {
		s.set(x, 2, 1, Buildings.Sketch.facing(drain.getBlock(), out));
		s.set(x, 1, 0, under);
		s.set(x, 2, 0, Buildings.Sketch.facing(faucet.getBlock(), out));
	}

	private static void set(Buildings.Sketch s, int x, int y, int z, @Nullable BlockState state) {
		if (state != null) {
			s.set(x, y, z, state);
		}
	}

	/** Iron bars run east and west (joined to their neighbours in the grate), or a plain post. */
	private static BlockState bars(boolean across) {
		BlockState bars = Blocks.IRON_BARS.defaultBlockState();
		return across ? bars.setValue(BlockStateProperties.EAST, true).setValue(BlockStateProperties.WEST, true) : bars;
	}

	/** The annex alone, as a blueprint (its left side is the one against a wall). */
	static Blueprint annex(Size size, Palette p, boolean roofed, int layout, boolean old, long salt) {
		Buildings.Sketch s = new Buildings.Sketch("smeltery_annex", size.width(), size.depth(), 16);
		draw(s, 0, size, p, roofed, layout, old, salt);
		return s.done();
	}

	// ---- raising one ------------------------------------------------------------------------------------------------

	/**
	 * Raises a smeltery for the smithy whose forge is at {@code site}: on the clearest flat ground within {@link #REACH},
	 * against a wall if one stands there, never inside {@code avoid} (the town's buildings). True if one went up.
	 */
	static boolean raise(ServerLevel level, BlockPos site, Size size, List<BoundingBox> avoid, boolean old) {
		if (!available() || level != Factions.level(level.getServer())) {
			return false;
		}
		Palette p = Palette.at(level, site);
		boolean roofed = !dry(level, site);
		long salt = site.asLong();
		Blueprint plan = annex(size, p, roofed, (int) Math.floorMod(salt ^ salt >>> 17, 4L), old, salt);
		Spot best = null;
		int r = REACH + Math.max(plan.width(), plan.depth());
		for (Direction facing : Direction.Plane.HORIZONTAL) {
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					CampBuildings.Placer placer = new CampBuildings.Placer(site.offset(dx, 0, dz), facing, plan.width());
					Spot spot = spot(level, placer, plan, site, avoid);
					if (spot != null && (best == null || spot.score < best.score)) {
						best = spot;
					}
				}
			}
		}
		if (best == null) {
			return false;
		}
		CampBuildings.Placer at = new CampBuildings.Placer(best.placer.anchor().atY(best.floor), best.placer.facing(), plan.width());
		clear(level, at, plan);
		CampBuildings.place(level, plan, at);
		path(level, at, plan, p);
		BlockPos a = at.at(0, 0, 0), b = at.at(plan.width() - 1, plan.height(), plan.depth() - 1);
		settle(level, BoundingBox.fromCorners(a, b));
		JaymosKingdoms.LOGGER.info("Raised a {} smeltery for the smithy at {} ({})", size, site.toShortString(), roofed ? "roofed" : "open");
		return true;
	}

	private record Spot(CampBuildings.Placer placer, int floor, double score) {
	}

	/** Whether {@code plan} fits at {@code placer} (loaded, dry, flat, clear, near the forge), and how well. */
	private static @Nullable Spot spot(ServerLevel level, CampBuildings.Placer placer, Blueprint plan, BlockPos site, List<BoundingBox> avoid) {
		double nearest = Double.MAX_VALUE;
		int lowest = Integer.MAX_VALUE, highest = Integer.MIN_VALUE;
		List<Integer> heights = new ArrayList<>();
		for (int x = 0; x < plan.width(); x++) {
			for (int z = 0; z < plan.depth(); z++) {
				BlockPos column = placer.at(x, 0, z);
				nearest = Math.min(nearest, Math.sqrt(column.atY(site.getY()).distSqr(site)));
			}
		}
		if (nearest > REACH) {
			return null;
		}
		for (int x = 0; x < plan.width(); x++) {
			for (int z = 0; z < plan.depth(); z++) {
				BlockPos column = placer.at(x, 0, z);
				if (!Loaded.made(level, column.getX(), column.getZ())) {
					return null;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
				BlockPos ground = top.below();
				BlockState g = level.getBlockState(ground);
				if (!level.getFluidState(ground).isEmpty() || !level.getFluidState(top).isEmpty()
					|| !(Storehouse.ground(g) || g.is(Blocks.DIRT_PATH) || g.is(Blocks.GRAVEL))) {
					return null;
				}
				for (BoundingBox box : avoid) {
					if (box.isInside(top) || box.isInside(ground)) {
						return null;
					}
				}
				lowest = Math.min(lowest, ground.getY());
				highest = Math.max(highest, ground.getY());
				if (highest - lowest > SPREAD || Math.abs(ground.getY() - (site.getY() - 1)) > SPREAD + 1) {
					return null;
				}
				heights.add(ground.getY());
			}
		}
		heights.sort(Integer::compare);
		int floor = heights.get(heights.size() / 2);
		// nothing built over it (only plants and snow are cleared)
		for (int x = 0; x < plan.width(); x++) {
			for (int z = 0; z < plan.depth(); z++) {
				for (int y = 1; y <= plan.height(); y++) {
					BlockState there = level.getBlockState(placer.at(x, 0, z).atY(floor + y));
					if (!there.isAir() && !there.canBeReplaced() && !there.is(BlockTags.LEAVES)) {
						return null;
					}
				}
			}
		}
		// (p1) against a wall (its left side), the nearer the better
		int wall = 0;
		for (int z = 1; z < plan.depth(); z++) {
			BlockPos beside = placer.at(-1, 0, z).atY(floor + 2);
			BlockState there = level.getBlockState(beside);
			if (there.isSolidRender() && !Storehouse.ground(there)) {
				wall++;
			}
		}
		double score = nearest + (wall >= plan.depth() / 2 ? 0.0 : 6.0) + (highest - lowest);
		return new Spot(placer, floor, score);
	}

	/** Levels the annex's footprint: earth under it, the air cleared over it. */
	private static void clear(ServerLevel level, CampBuildings.Placer at, Blueprint plan) {
		for (int x = 0; x < plan.width(); x++) {
			for (int z = 0; z < plan.depth(); z++) {
				for (int y = -3; y < 0; y++) {
					BlockPos p = at.at(x, y, z);
					BlockState there = level.getBlockState(p);
					if (there.isAir() || there.canBeReplaced()) {
						level.setBlock(p, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
				for (int y = 1; y <= plan.height() + 1; y++) {
					BlockPos p = at.at(x, y, z);
					if (!level.getBlockState(p).isAir()) {
						level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
		}
	}

	/** (p1) Its front path joined up to the town's, if one runs within {@link #PATH_REACH} of it. */
	private static void path(ServerLevel level, CampBuildings.Placer at, Blueprint plan, Palette p) {
		Direction out = at.facing();
		BlockPos from = at.at(plan.width() / 2, 0, 0);
		List<BlockPos> way = new ArrayList<>();
		for (int i = 1; i <= PATH_REACH; i++) {
			BlockPos column = from.relative(out, i);
			if (!Loaded.made(level, column.getX(), column.getZ())) {
				return;
			}
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).below();
			BlockState g = level.getBlockState(ground);
			if (g.is(Blocks.DIRT_PATH) || g.is(Blocks.GRAVEL) || g.is(p.path().getBlock()) || g.is(Blocks.COBBLESTONE)
				|| g.is(BlockTags.STONE_BRICKS)) {
				for (BlockPos step : way) {
					level.setBlock(step, p.path(), Block.UPDATE_CLIENTS);
				}
				return;
			}
			if (!g.is(BlockTags.DIRT) && !g.is(BlockTags.SAND) || Math.abs(ground.getY() - from.getY()) > 1) {
				return;
			}
			way.add(ground.immutable());
		}
	}

	/**
	 * A smeltery just built between {@code box}'s corners (by the builders, or raised here): noted as standing, and an
	 * ingot cast set on each of its casting tables.
	 */
	static void settle(ServerLevel level, BoundingBox box) {
		if (!available()) {
			return;
		}
		Block controller = JobHalls.byId(CONTROLLER).getBlock(), table = JobHalls.byId(TABLE).getBlock();
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			BlockState state = level.getBlockState(p);
			if (state.is(controller)) {
				note(level, p.immutable());
			} else if (state.is(table)) {
				Reach.cast(level, p.immutable());
			}
		}
	}

	/** Whether a smeltery stands in {@code box} already. */
	static boolean in(ServerLevel level, BoundingBox box) {
		BlockState controller = JobHalls.byId(CONTROLLER);
		if (controller == null) {
			return false;
		}
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			if (level.getBlockState(p).is(controller.getBlock())) {
				return true;
			}
		}
		return false;
	}

	/**
	 * (w1) A smithy the builders just finished between {@code min} and {@code max}: ours has its smeltery drawn in (noted
	 * here, its cast set); another mod's gets one raised beside it.
	 */
	static void built(ServerLevel level, @Nullable Faction f, BoundingBox box) {
		if (!available()) {
			return;
		}
		if (in(level, box)) {
			settle(level, box.inflatedBy(1));
			return;
		}
		BlockPos forge = forge(level, box);
		raise(level, forge != null ? forge : box.getCenter(), size(level.getServer(), f), List.of(box), false);
	}

	/** The forge in {@code box}: a blast furnace, else a smithing table, anvil or grindstone; null if none. */
	static @Nullable BlockPos forge(ServerLevel level, BoundingBox box) {
		BlockPos second = null;
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			BlockState state = level.getBlockState(p);
			if (state.is(Blocks.BLAST_FURNACE)) {
				return p.immutable();
			}
			if (second == null && (state.is(Blocks.SMITHING_TABLE) || state.is(BlockTags.ANVIL) || state.is(Blocks.GRINDSTONE))) {
				second = p.immutable();
			}
		}
		return second;
	}

	// ---- the ones standing --------------------------------------------------------------------------------------------

	private static void note(ServerLevel level, BlockPos controller) {
		ServerLevel home = Factions.level(level.getServer());
		List<Long> standing = new ArrayList<>(home.getAttachedOrElse(STANDING, List.of()));
		if (!standing.contains(controller.asLong())) {
			standing.add(controller.asLong());
			home.setAttached(STANDING, List.copyOf(standing));
		}
	}

	/**
	 * The town smeltery nearest {@code at} within {@code reach} (its controller), or null: one noted as standing whose
	 * controller is still there, or failing that any smeltery controller in reach no player placed.
	 */
	static @Nullable BlockPos near(ServerLevel level, BlockPos at, int reach) {
		BlockState controller = JobHalls.byId(CONTROLLER);
		if (controller == null || level != Factions.level(level.getServer())) {
			return null;
		}
		BlockPos best = null;
		double bestD = (double) reach * reach;
		List<Long> standing = level.getAttachedOrElse(STANDING, List.of());
		List<Long> gone = new ArrayList<>();
		for (long packed : standing) {
			BlockPos p = BlockPos.of(packed);
			double d = p.distSqr(at);
			if (d > bestD || !Loaded.made(level, p)) {
				continue;
			}
			if (!level.getBlockState(p).is(controller.getBlock())) {
				gone.add(packed);
				continue;
			}
			best = p;
			bestD = d;
		}
		if (!gone.isEmpty()) {
			List<Long> left = new ArrayList<>(standing);
			left.removeAll(gone);
			level.setAttached(STANDING, List.copyOf(left));
		}
		return best;
	}

	/** Whether {@code pos} is part of a town's smeltery (no player placed it, and a realm's law holds there). */
	static @Nullable Faction townOf(ServerLevel level, BlockPos pos) {
		if (Placed.any(level, pos)) {
			return null;
		}
		return Theft.lawAt(level, pos);
	}

	/**
	 * (w1) A town smith is at work at {@code site} with no smeltery near: one is raised for them once nobody's near enough
	 * to see it go up ({@link #UNSEEN}).
	 */
	static void want(ServerLevel level, BlockPos site, Faction f) {
		if (!available() || WANTED.containsKey(site) || level.getGameTime() < TRIED.getOrDefault(site, 0L)) {
			return;
		}
		if (near(level, site, NEAR) != null) {
			return;
		}
		WANTED.put(site.immutable(), f.id());
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 100 != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		hires(server, level);
		if (WANTED.isEmpty()) {
			return;
		}
		Map.Entry<BlockPos, Integer> next = WANTED.entrySet().iterator().next();
		BlockPos site = next.getKey();
		if (level.hasNearbyAlivePlayer(site.getX(), site.getY(), site.getZ(), UNSEEN)) {
			// (someone's watching: wait, at the back of the line)
			WANTED.remove(site);
			WANTED.put(site, next.getValue());
			return;
		}
		WANTED.remove(site);
		TRIED.put(site, level.getGameTime() + RETRY_TICKS);
		if (!Loaded.made(level, site) || near(level, site, NEAR) != null) {
			return;
		}
		Faction f = Factions.get(server, next.getValue());
		List<BoundingBox> avoid = new ArrayList<>();
		for (Works.Built b : f == null ? List.<Works.Built>of() : Works.of(server, f.id()).built()) {
			avoid.add(BoundingBox.fromCorners(b.min(), b.max()));
		}
		raise(level, site, size(server, f), avoid, true);
	}

	// ---- hiring it --------------------------------------------------------------------------------------------------

	/** {@code player} has hired the town smeltery at {@code controller} (until they walk off). */
	static void hire(ServerPlayer player, BlockPos controller) {
		player.setAttached(HIRED, controller.asLong());
	}

	/** Whether {@code player} has hired the town smeltery {@code pos} is part of (asked on both sides, for the trade's lock). */
	public static boolean hired(Player player, BlockPos pos) {
		Long controller = player.getAttached(HIRED);
		return controller != null && BlockPos.of(controller).distSqr(pos) <= 10 * 10 && player.level().dimension() == Level.OVERWORLD;
	}

	/** Hires end when their player walks off ({@link #WALK_OFF}) or leaves the Overworld. */
	private static void hires(MinecraftServer server, ServerLevel level) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Long controller = player.getAttached(HIRED);
			if (controller != null && (player.level() != level
				|| player.position().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(BlockPos.of(controller))) > WALK_OFF * WALK_OFF)) {
				player.removeAttached(HIRED);
			}
		}
	}

	/** {@code player} works a part of a town's smeltery: without hiring it, that's using the town's work block unasked. */
	private static void used(ServerPlayer player, ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
		if (!PARTS.contains(id) && !state.is(Blocks.LAVA_CAULDRON) || player.isCreative() || hired(player, pos)
			|| !TreeLocks.has(player, TreeLocks.Lock.SMELTER) && PARTS.contains(id)) {
			// (one who hasn't the trade is turned away by its lock before they've used anything: TreeLocks)
			return;
		}
		if (near(level, pos, 10) == null) {
			return;
		}
		Faction f = townOf(level, pos);
		if (f == null || Theft.exempt(player, f)) {
			return;
		}
		long now = level.getGameTime();
		Long last = TAKEN_UP.get(player.getUUID());
		if (last != null && now - last < THEFT_EVERY && now >= last) {
			return;
		}
		TAKEN_UP.put(player.getUUID(), now);
		Theft.commit(player, level, f, Theft.Crime.JOB_BLOCK, pos, null, false);
	}

	// ---- Powers' smeltery, by reflection ----------------------------------------------------------------------------

	/** Powers' town smelting calls ({@code com.jaymospowers.tinkering.smeltery.TownSmelting}); each false/empty without it. */
	static final class Reach {
		private static boolean looked;
		private static @Nullable MethodHandle formed, fuel, light, insert, melting, pooled, pours, fine, pour, pouring, filling, take, cast,
			meltable, poured, melterInsert, melterBusy;

		static {
			// (before the first call of any: a call hands its handle on before it could look for it, and the first table laid
			// after every start got no cast)
			look();
		}

		private Reach() {
		}

		private static void look() {
			if (looked) {
				return;
			}
			looked = true;
			try {
				Class<?> c = Class.forName("com.jaymospowers.tinkering.smeltery.TownSmelting");
				MethodHandles.Lookup l = MethodHandles.publicLookup();
				MethodType atPos = MethodType.methodType(boolean.class, Level.class, BlockPos.class);
				formed = l.findStatic(c, "formed", atPos);
				light = l.findStatic(c, "light", atPos);
				melting = l.findStatic(c, "melting", atPos);
				pours = l.findStatic(c, "pours", atPos);
				pour = l.findStatic(c, "pour", atPos);
				pouring = l.findStatic(c, "pouring", atPos);
				filling = l.findStatic(c, "filling", atPos);
				cast = l.findStatic(c, "cast", atPos);
				melterBusy = l.findStatic(c, "melterBusy", atPos);
				fuel = l.findStatic(c, "fuel", MethodType.methodType(int.class, Level.class, BlockPos.class));
				pooled = l.findStatic(c, "pooled", MethodType.methodType(int.class, Level.class, BlockPos.class));
				insert = l.findStatic(c, "insert", MethodType.methodType(boolean.class, Level.class, BlockPos.class, net.minecraft.world.item.ItemStack.class));
				melterInsert = l.findStatic(c, "melterInsert", MethodType.methodType(boolean.class, Level.class, BlockPos.class,
					net.minecraft.world.item.ItemStack.class));
				fine = l.findStatic(c, "fine", MethodType.methodType(boolean.class, Level.class, BlockPos.class, int.class));
				take = l.findStatic(c, "take", MethodType.methodType(net.minecraft.world.item.ItemStack.class, Level.class, BlockPos.class));
				meltable = l.findStatic(c, "meltable", MethodType.methodType(boolean.class, net.minecraft.world.item.ItemStack.class));
				poured = l.findStatic(c, "poured", MethodType.methodType(List.class, net.minecraft.world.item.ItemStack.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Town smelteries: Powers' smeltery calls not found ({})", e.toString());
				formed = null;
			}
		}

		private static boolean bool(@Nullable MethodHandle h, Level level, BlockPos pos) {
			look();
			if (h == null || formed == null) {
				return false;
			}
			try {
				return (boolean) h.invokeExact(level, pos);
			} catch (Throwable t) {
				return false;
			}
		}

		private static int num(@Nullable MethodHandle h, Level level, BlockPos pos) {
			look();
			if (h == null || formed == null) {
				return 0;
			}
			try {
				return (int) h.invokeExact(level, pos);
			} catch (Throwable t) {
				return 0;
			}
		}

		static boolean formed(Level level, BlockPos controller) {
			return bool(formed, level, controller);
		}

		static int fuel(Level level, BlockPos controller) {
			return num(fuel, level, controller);
		}

		static boolean light(Level level, BlockPos controller) {
			return bool(light, level, controller);
		}

		static boolean melting(Level level, BlockPos controller) {
			return bool(melting, level, controller);
		}

		static int pooled(Level level, BlockPos controller) {
			return num(pooled, level, controller);
		}

		static boolean pours(Level level, BlockPos controller) {
			return bool(pours, level, controller);
		}

		static boolean pour(Level level, BlockPos faucet) {
			return bool(pour, level, faucet);
		}

		static boolean pouring(Level level, BlockPos faucet) {
			return bool(pouring, level, faucet);
		}

		static boolean filling(Level level, BlockPos table) {
			return bool(filling, level, table);
		}

		static boolean cast(Level level, BlockPos table) {
			return bool(cast, level, table);
		}

		static boolean melterBusy(Level level, BlockPos melter) {
			return bool(melterBusy, level, melter);
		}

		static boolean insert(Level level, BlockPos controller, net.minecraft.world.item.ItemStack stack) {
			look();
			if (insert == null || formed == null) {
				return false;
			}
			try {
				return (boolean) insert.invokeExact(level, controller, stack);
			} catch (Throwable t) {
				return false;
			}
		}

		static boolean melterInsert(Level level, BlockPos melter, net.minecraft.world.item.ItemStack stack) {
			look();
			if (melterInsert == null || formed == null) {
				return false;
			}
			try {
				return (boolean) melterInsert.invokeExact(level, melter, stack);
			} catch (Throwable t) {
				return false;
			}
		}

		static boolean fine(Level level, BlockPos controller, int mb) {
			look();
			if (fine == null || formed == null) {
				return false;
			}
			try {
				return (boolean) fine.invokeExact(level, controller, mb);
			} catch (Throwable t) {
				return false;
			}
		}

		static net.minecraft.world.item.ItemStack take(Level level, BlockPos table) {
			look();
			if (take == null || formed == null) {
				return net.minecraft.world.item.ItemStack.EMPTY;
			}
			try {
				return (net.minecraft.world.item.ItemStack) take.invokeExact(level, table);
			} catch (Throwable t) {
				return net.minecraft.world.item.ItemStack.EMPTY;
			}
		}

		static boolean meltable(net.minecraft.world.item.ItemStack stack) {
			look();
			if (meltable == null || formed == null) {
				return false;
			}
			try {
				return (boolean) meltable.invokeExact(stack);
			} catch (Throwable t) {
				return false;
			}
		}

		@SuppressWarnings("unchecked")
		static List<net.minecraft.world.item.ItemStack> poured(net.minecraft.world.item.ItemStack stack) {
			look();
			if (poured == null || formed == null) {
				return List.of();
			}
			try {
				return (List<net.minecraft.world.item.ItemStack>) poured.invokeExact(stack);
			} catch (Throwable t) {
				return List.of();
			}
		}
	}
}
