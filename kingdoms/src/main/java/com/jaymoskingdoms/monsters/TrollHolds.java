package com.jaymoskingdoms.monsters;

import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Raids;
import com.jaymoskingdoms.Roads;
import com.jaymoskingdoms.Stacked;
import com.jaymoskingdoms.VillageStyles;
import com.jaymoskingdoms.creatures.Creatures;
import com.jaymoskingdoms.creatures.Troll;
import com.jaymoskingdoms.creatures.Trolls;
import com.jaymoskingdoms.world.hunters.HunterPlaces;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jspecify.annotations.Nullable;

/**
 * Troll holds (Hunter's Road 5, row C2): a small home for one to three trolls, dug half into the ground and roofed over with
 * stone and earth, with the barrels of what they have taken, a toll sign out in front where the way goes by and a pile of
 * the bones of those who would not pay. Why they are where they are: <b>a troll settles where it can take a toll</b>, where the
 * way narrows and the travellers must come by one at a time. So a hold stands
 * <ul>
 * <li><b>by a road's bridge</b>: where a King's Road ({@link Roads}) goes over water on its plank bridge, in the bank at the
 * bridge's end (Kingdoms' bridges are planks on the water, with no room beneath them, so the hold is dug into the bank at the
 * foot of the bridge);</li>
 * <li><b>at a mountain pass</b>: where a road goes between two flanks of high ground at least {@link #PASS_WALLS} blocks above it, in
 * mountain country, dug into the flank beside the road;</li>
 * <li><b>at an old quarry</b>: beside the stone-cut workings a quarry or an old mine leaves ({@link #QUARRIES}), where the
 * haulers' track comes out of it.</li>
 * </ul>
 * One is raised near a player now and then, the way {@link Outliers} raises its buildings, and each is remembered in {@link #HOLDS}
 * (for spacing, and for a hunters' watch to know the road passes one: {@link #near}). The kind of troll that lives there is the
 * kind of its land ({@link Trolls}); they are not rabid, and keep to the hold ({@code setHomeTo}). The reason of each is said in the log
 * when it is made.
 * <p>
 * One rock-troll home in {@link TrollCaves#ONE_IN} is not a hold but a cave cut into a hillside ({@link TrollCaves}), where the
 * ground at the site has a hill to cut it in; the site, the spacing and the record in {@link #HOLDS} are the same.
 */
public final class TrollHolds {
	// ---- tuning ----
	/** How often (ticks) one may rise near a player, and the chance each time. */
	static final int RISE_TICKS = 20 * 90;
	static final float RISE_CHANCE = 0.3F;
	/** The site is looked for this far from the player (least and most, blocks), and none lies this near a player once built (blocks). */
	static final int FIND_MIN = 40, FIND_MAX = 100;
	static final double HIDE_RANGE = 40.0;
	/** Holds stand this far apart (blocks), and this far from any settlement's seat. */
	static final double APART = 140.0, SEAT_CLEAR = 60.0;
	/** A pass: how much higher (blocks) the ground is on both flanks, how far out each flank is looked at. */
	static final int PASS_WALLS = 8, PASS_LOOK = 14;
	/** A quarry: how far round the player it is looked for, and how far apart the looks are (blocks). */
	static final int QUARRY_LOOK = 80, QUARRY_STEP = 16;
	/** A hold's ground may be this uneven (blocks), and a pass's flank this much more. */
	static final int SLOPE_BANK = 3, SLOPE_PASS = 6;
	/** How many trolls, at least and at most, and the home they keep (blocks). */
	static final int TROLLS_LEAST = 1, TROLLS_MOST = 3, HOME_RADIUS = 14;
	/** Barrels inside, at least and at most. */
	static final int BARRELS_LEAST = 2, BARRELS_MOST = 4;
	/** Hold bodies: half-width, depth (blocks), walls' height above the floor. */
	static final int HALF = 3, DEPTH = 7, WALL = 4;
	/** A watch's reach: a road within this of a hold (blocks) passes it. */
	static final double WATCH_REACH = 50.0;

	/** Quarries and old workings, whose haulers' track a troll can take a toll on. */
	static final TagKey<Structure> QUARRIES = TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("troll_quarries"));
	/** What the barrels hold. */
	static final ResourceKey<LootTable> BARREL_LOOT = ResourceKey.create(Registries.LOOT_TABLE, JaymosKingdoms.id("chests/troll_hold"));

	/** Where each hold stands (packed block positions). */
	public static final AttachmentType<List<Long>> HOLDS = AttachmentRegistry.create(JaymosKingdoms.id("troll_holds"),
		builder -> builder.persistent(Codec.LONG.listOf()));

	enum Why {
		BRIDGE("the road goes over water on its bridge, and a troll takes a toll of whoever must cross"),
		PASS("the road goes through a pass between high ground, and a troll takes a toll of whoever must squeeze by"),
		QUARRY("the haulers' track comes out of an old quarry here, and a troll takes a toll of the carts");

		final String reason;

		Why(String reason) {
			this.reason = reason;
		}
	}

	/** A place a hold may be dug: where, and which way the road is (the door faces it). */
	record Site(BlockPos at, Direction toRoad, Why why, int slope) {
	}

	private TrollHolds() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TrollHolds::tick);
		HunterPlaces.addGround(new HunterPlaces.Ground("troll hold",
			"the road passes a troll hold, and the trolls there take a toll from the walkers", TrollHolds::near));
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.getGameTime() % RISE_TICKS == 0 && level.getDifficulty() != Difficulty.PEACEFUL && level.getRandom().nextFloat() < RISE_CHANCE) {
			rise(level);
		}
	}

	/** Whether a troll hold stands within {@link #WATCH_REACH} of {@code at}: the hunters' watchtowers read it as monster ground. */
	public static boolean near(ServerLevel level, BlockPos at) {
		for (long held : level.getAttachedOrElse(HOLDS, List.<Long>of())) {
			if (Raids.horizontal(BlockPos.of(held), at) <= WATCH_REACH * WATCH_REACH) {
				return true;
			}
		}
		return false;
	}

	// ---- finding a place -----------------------------------------------------------------------------------------------

	private static void rise(ServerLevel level) {
		List<ServerPlayer> players = level.players().stream().filter(p -> !p.isSpectator() && Stacked.at(level, p.blockPosition(), Level.OVERWORLD)).toList();
		if (players.isEmpty()) {
			return;
		}
		RandomSource random = level.getRandom();
		ServerPlayer player = players.get(random.nextInt(players.size()));
		List<Why> order = new ArrayList<>(List.of(Why.values()));
		Collections.shuffle(order, new java.util.Random(random.nextLong()));
		for (Why why : order) {
			Site site = switch (why) {
				case BRIDGE -> byBridge(level, player, random);
				case PASS -> atPass(level, player, random);
				case QUARRY -> atQuarry(level, player, random);
			};
			if (site == null || !free(level, site.at)) {
				continue;
			}
			// one rock-troll home in TrollCaves.ONE_IN is a cave in a hillside, if the hill will take one
			if (random.nextInt(TrollCaves.ONE_IN) == 0 && Trolls.kindOf(level, site.at) == Troll.ROCK && TrollCaves.dig(level, site, random)) {
				return;
			}
			if (build(level, site, random)) {
				return;
			}
		}
	}

	/** A road's point as a position. */
	private static BlockPos point(Roads.Road road, int i) {
		return BlockPos.of(road.points().get(i));
	}

	/** The roads' points within the find range of {@code player}, as (road, index). */
	private static List<int[]> roadPoints(ServerLevel level, ServerPlayer player) {
		List<int[]> out = new ArrayList<>();
		List<Roads.Road> roads = Roads.network(level.getServer()).roads();
		for (int r = 0; r < roads.size(); r++) {
			List<Long> pts = roads.get(r).points();
			for (int i = 2; i < pts.size() - 2; i++) {
				double d = Raids.horizontal(BlockPos.of(pts.get(i)), player.blockPosition());
				if (d >= (double)FIND_MIN * FIND_MIN && d <= (double)FIND_MAX * FIND_MAX) {
					out.add(new int[] {r, i});
				}
			}
		}
		return out;
	}

	/** The way of the road at point {@code i}, as the horizontal direction it runs. */
	private static Direction run(Roads.Road road, int i) {
		BlockPos a = point(road, i - 1), b = point(road, i + 1);
		return Direction.getApproximateNearest(b.getX() - a.getX(), 0, b.getZ() - a.getZ());
	}

	/** Whether the road's deck at {@code p} is a bridge: spruce planks on water. */
	private static boolean bridge(ServerLevel level, BlockPos p) {
		if (!Loaded.made(level, p)) {
			return false;
		}
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p).below();
		return level.getBlockState(top).is(Blocks.SPRUCE_PLANKS) && level.getFluidState(top.below()).is(net.minecraft.tags.FluidTags.WATER);
	}

	/** The bank at the foot of a road's bridge. */
	private static @Nullable Site byBridge(ServerLevel level, ServerPlayer player, RandomSource random) {
		List<int[]> points = roadPoints(level, player);
		Collections.shuffle(points, new java.util.Random(random.nextLong()));
		for (int[] rp : points) {
			Roads.Road road = Roads.network(level.getServer()).roads().get(rp[0]);
			int i = rp[1];
			// the point just before the deck: land, with the deck at the next point
			if (bridge(level, point(road, i - 1)) || !bridge(level, point(road, i + 1)) && !bridge(level, point(road, i))) {
				continue;
			}
			Direction along = run(road, i);
			Direction side = random.nextBoolean() ? along.getClockWise() : along.getCounterClockWise();
			for (Direction s : new Direction[] {side, side.getOpposite()}) {
				BlockPos at = point(road, i).relative(s, 6);
				if (Loaded.made(level, at) && level.getFluidState(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at).below()).isEmpty()) {
					return new Site(at.atY(VillageStyles.groundY(level, at.getX(), at.getZ())), s.getOpposite(), Why.BRIDGE, SLOPE_BANK);
				}
			}
		}
		return null;
	}

	/** A road between two high flanks, in mountain country. */
	private static @Nullable Site atPass(ServerLevel level, ServerPlayer player, RandomSource random) {
		List<int[]> points = roadPoints(level, player);
		Collections.shuffle(points, new java.util.Random(random.nextLong()));
		int looked = 0;
		for (int[] rp : points) {
			if (looked++ > 400) {
				break;
			}
			Roads.Road road = Roads.network(level.getServer()).roads().get(rp[0]);
			BlockPos on = point(road, rp[1]);
			if (!Loaded.made(level, on) || !level.getBiome(on).is(BiomeTags.IS_MOUNTAIN) && !level.getBiome(on).is(BiomeTags.IS_HILL)) {
				continue;
			}
			Direction across = run(road, rp[1]).getClockWise();
			BlockPos left = on.relative(across, PASS_LOOK), right = on.relative(across.getOpposite(), PASS_LOOK);
			if (!Loaded.made(level, left) || !Loaded.made(level, right)) {
				continue;
			}
			int floor = VillageStyles.groundY(level, on.getX(), on.getZ());
			if (VillageStyles.groundY(level, left.getX(), left.getZ()) - floor < PASS_WALLS || VillageStyles.groundY(level, right.getX(), right.getZ()) - floor < PASS_WALLS) {
				continue;
			}
			Direction s = random.nextBoolean() ? across : across.getOpposite();
			BlockPos at = on.relative(s, 7);
			return new Site(at.atY(VillageStyles.groundY(level, on.getX(), on.getZ())), s.getOpposite(), Why.PASS, SLOPE_PASS);
		}
		return null;
	}

	/** Beside an old quarry's cut. */
	private static @Nullable Site atQuarry(ServerLevel level, ServerPlayer player, RandomSource random) {
		BlockPos here = player.blockPosition();
		for (int tries = 0; tries < 24; tries++) {
			BlockPos look = here.offset((random.nextInt(2 * QUARRY_LOOK / QUARRY_STEP + 1) - QUARRY_LOOK / QUARRY_STEP) * QUARRY_STEP, 0,
				(random.nextInt(2 * QUARRY_LOOK / QUARRY_STEP + 1) - QUARRY_LOOK / QUARRY_STEP) * QUARRY_STEP);
			if (!Loaded.made(level, look)) {
				continue;
			}
			StructureStart start = Loaded.structureWithPieceAt(level, look.atY(VillageStyles.groundY(level, look.getX(), look.getZ())), h -> h.is(QUARRIES));
			if (!start.isValid()) {
				continue;
			}
			var box = start.getBoundingBox();
			Direction out = Direction.Plane.HORIZONTAL.getRandomDirection(random);
			BlockPos edge = new BlockPos((box.minX() + box.maxX()) / 2, 0, (box.minZ() + box.maxZ()) / 2)
				.relative(out, Math.max(box.getXSpan(), box.getZSpan()) / 2 + 9);
			if (!Loaded.made(level, edge)) {
				continue;
			}
			return new Site(edge.atY(VillageStyles.groundY(level, edge.getX(), edge.getZ())), out.getOpposite(), Why.QUARRY, SLOPE_PASS);
		}
		return null;
	}

	/** {@code at} is open for a hold: loaded, entity-ticking, unwatched, outside every realm's land, not over a deep town, apart from other holds. */
	private static boolean free(ServerLevel level, BlockPos at) {
		MinecraftServer server = level.getServer();
		if (!Loaded.made(level, at.offset(-6, 0, -6), at.offset(6, 0, 6)) || !level.isPositionEntityTicking(at) || Raids.playerNear(level, at, HIDE_RANGE)) {
			return false;
		}
		for (Faction f : Factions.all(server)) {
			if (!f.fallen() && Raids.horizontal(f.seat(), at) < SEAT_CLEAR * SEAT_CLEAR) {
				return false;
			}
		}
		if (Factions.at(server, level, at) != null || com.jaymoskingdoms.deeptowns.DeepTowns.over(level, at)) {
			// (nor over a deep town: Andy's pick t4 keeps the first delvers' towns out from under the troll caves)
			return false;
		}
		for (long held : level.getAttachedOrElse(HOLDS, List.<Long>of())) {
			if (Raids.horizontal(BlockPos.of(held), at) < APART * APART) {
				return false;
			}
		}
		return true;
	}

	// ---- building ------------------------------------------------------------------------------------------------------

	/** A block of the hold's walls and roof in its kind's stone. */
	private static BlockState walls(int kind, RandomSource random) {
		int roll = random.nextInt(100);
		return switch (kind) {
			case Troll.ICE -> (roll < 40 ? Blocks.PACKED_ICE : roll < 80 ? Blocks.SNOW_BLOCK : Blocks.STONE).defaultBlockState();
			case Troll.FOREST -> (roll < 50 ? Blocks.MOSSY_COBBLESTONE : roll < 80 ? Blocks.SPRUCE_LOG : Blocks.COBBLESTONE).defaultBlockState();
			default -> (roll < 60 ? Blocks.COBBLESTONE : roll < 85 ? Blocks.MOSSY_COBBLESTONE : Blocks.STONE).defaultBlockState();
		};
	}

	/** What is heaped over the roof: snow, moss or earth. */
	private static BlockState mound(int kind) {
		return (kind == Troll.ICE ? Blocks.SNOW_BLOCK : kind == Troll.FOREST ? Blocks.MOSS_BLOCK : Blocks.COARSE_DIRT).defaultBlockState();
	}

	/** The world position {@code u} across (to its right) and {@code v} deep (away from the road) from the door's foot at {@code door}. */
	private static BlockPos at(BlockPos door, Direction toRoad, int u, int v, int y) {
		Direction right = toRoad.getClockWise();
		return door.relative(right, u).relative(toRoad.getOpposite(), v).atY(y);
	}

	/**
	 * Digs the hold at {@code site}: ground cut or filled to the floor level, walls and roof, a door toward the road, a bed of
	 * hide, a cold fire, barrels of what they've taken, the toll sign and the bone pile, and the trolls. False if the ground is
	 * too broken for it.
	 */
	private static boolean build(ServerLevel level, Site site, RandomSource random) {
		BlockPos door = site.at;
		int floor = door.getY();
		int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
		for (int u = -HALF - 1; u <= HALF + 1; u++) {
			for (int v = -1; v <= DEPTH; v++) {
				BlockPos column = at(door, site.toRoad, u, v, floor);
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
				if (!level.getFluidState(top.below()).isEmpty() || !level.getFluidState(top).isEmpty()) {
					return false;
				}
				int y = VillageStyles.groundY(level, column.getX(), column.getZ());
				lo = Math.min(lo, y);
				hi = Math.max(hi, y);
			}
		}
		if (hi - lo > site.slope + 2 * SLOPE_BANK) {
			return false;
		}
		int kind = Trolls.kindOf(level, door);
		BlockState foundation = (kind == Troll.ICE ? Blocks.PACKED_ICE : Blocks.DIRT).defaultBlockState();
		Direction f = site.toRoad;
		// the ground: cut above the floor, filled beneath it
		for (int u = -HALF - 1; u <= HALF + 1; u++) {
			for (int v = -1; v <= DEPTH; v++) {
				BlockPos base = at(door, f, u, v, floor);
				int ground = VillageStyles.groundY(level, base.getX(), base.getZ());
				for (int y = ground + 1; y <= floor; y++) {
					level.setBlock(base.atY(y), foundation, Block.UPDATE_CLIENTS);
				}
				for (int y = floor + 1; y <= floor + WALL + 4; y++) {
					if (!level.getBlockState(base.atY(y)).isAir()) {
						level.setBlock(base.atY(y), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
		}
		// the shell: floor, four walls, roof, and the earth heaped over it
		for (int u = -HALF; u <= HALF; u++) {
			for (int v = 0; v < DEPTH; v++) {
				boolean wall = Math.abs(u) == HALF || v == 0 || v == DEPTH - 1;
				level.setBlock(at(door, f, u, v, floor), (kind == Troll.ICE ? Blocks.PACKED_ICE : Blocks.COBBLESTONE).defaultBlockState(), Block.UPDATE_CLIENTS);
				for (int y = floor + 1; y <= floor + WALL; y++) {
					level.setBlock(at(door, f, u, v, y), wall ? walls(kind, random) : Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
				level.setBlock(at(door, f, u, v, floor + WALL + 1), walls(kind, random), Block.UPDATE_CLIENTS);
				if (Math.abs(u) <= HALF - 1 && v >= 1 && v <= DEPTH - 2) {
					level.setBlock(at(door, f, u, v, floor + WALL + 2), mound(kind), Block.UPDATE_CLIENTS);
				}
			}
		}
		// the door: two wide, three high
		for (int u = -1; u <= 0; u++) {
			for (int y = floor + 1; y <= floor + 3; y++) {
				level.setBlock(at(door, f, u, 0, y), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		// inside: a bed of hide, a cold fire, the barrels
		BlockState bed = (kind == Troll.FOREST ? Blocks.MOSS_CARPET : Blocks.MOSS_CARPET).defaultBlockState();
		for (int u = -HALF + 1; u <= 0; u++) {
			for (int v = DEPTH - 3; v < DEPTH - 1; v++) {
				level.setBlock(at(door, f, u, v, floor + 1), bed, Block.UPDATE_CLIENTS);
			}
		}
		level.setBlock(at(door, f, 1, 3, floor + 1), Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false), Block.UPDATE_CLIENTS);
		int barrels = BARRELS_LEAST + random.nextInt(BARRELS_MOST - BARRELS_LEAST + 1);
		for (int b = 0; b < barrels; b++) {
			BlockPos spot = at(door, f, HALF - 1 - (b % 2), DEPTH - 2 - b / 2, floor + 1);
			level.setBlock(spot, Blocks.BARREL.defaultBlockState().setValue(net.minecraft.world.level.block.BarrelBlock.FACING, Direction.UP), Block.UPDATE_CLIENTS);
			if (level.getBlockEntity(spot) instanceof BarrelBlockEntity barrel) {
				barrel.setLootTable(BARREL_LOOT, random.nextLong());
			}
		}
		// outside: the toll sign at the door's side where the way goes by, and the bones
		level.setBlock(at(door, f, 2, -1, floor + 1), Trolls.TOLL_SIGN.defaultBlockState().setValue(com.jaymoskingdoms.creatures.TrollPropBlock.FACING, f), Block.UPDATE_CLIENTS);
		level.setBlock(at(door, f, -3, -1, floor + 1), Trolls.BONE_PILE.defaultBlockState().setValue(com.jaymoskingdoms.creatures.TrollPropBlock.FACING,
			Direction.Plane.HORIZONTAL.getRandomDirection(random)), Block.UPDATE_CLIENTS);
		// the trolls
		int count = TROLLS_LEAST + random.nextInt(TROLLS_MOST - TROLLS_LEAST + 1);
		for (int i = 0; i < count; i++) {
			BlockPos spot = at(door, f, -1 + i, 3 + (i % 2), floor + 1);
			Troll troll = Creatures.TROLL.create(level, EntitySpawnReason.EVENT);
			if (troll == null) {
				continue;
			}
			troll.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
			troll.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), EntitySpawnReason.EVENT, null);
			troll.become(kind, false);
			troll.setHomeTo(door.atY(floor + 1), HOME_RADIUS);
			troll.setPersistenceRequired();
			level.addFreshEntity(troll);
		}
		List<Long> held = new ArrayList<>(level.getAttachedOrElse(HOLDS, List.<Long>of()));
		held.add(door.asLong());
		level.setAttached(HOLDS, List.copyOf(held));
		JaymosKingdoms.LOGGER.info("Troll hold ({}) at {}: {}", site.why.name().toLowerCase(java.util.Locale.ROOT), door, site.why.reason);
		return true;
	}
}
