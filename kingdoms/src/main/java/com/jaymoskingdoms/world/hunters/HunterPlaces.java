package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.Blueprint;
import com.jaymoskingdoms.CampBuildings;
import com.jaymoskingdoms.Construction;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Outliers;
import com.jaymoskingdoms.OutlyingDesigns;
import com.jaymoskingdoms.Professions;
import com.jaymoskingdoms.Roads;
import com.jaymoskingdoms.Sorcery;
import com.jaymoskingdoms.VillageStyles;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Hunter's Road's places out in the land, raised the way {@link Outliers} raises its buildings (one near a player now and then,
 * remembered in {@link Outliers#SITES}), each with its reason for being where it is, said in the log when it is made:
 * <ul>
 * <li><b>The expelled alchemist's house</b> (T-F1): a scholar's timber house, at a village's far edge, or, near a town with
 * a court wizard (an academy), in the woods well outside it. Why: he was cast out of the academy for his craft, and no one will
 * have him within its walls (or the village's). His journal, which teaches the craft page by page ({@link AlchemistJournal}), is in
 * the chest by his lectern.</li>
 * <li><b>A hunters' watchtower</b> (T-F2): a tower beside a road where it passes monster ground ({@link #GROUNDS}: a swamp, a
 * corpse nest; the troll holds add theirs with {@link #addGround}), with two hunters who tell what a monster fears ({@link HuntTalk}).
 * Why: those who walk the road need warning of what the ground beside it holds, and a hunter keeps watch where the hunting is.</li>
 * <li><b>A silver mine</b> (T-F4), small or large, working or abandoned, in mountain country, with a seam of silver ore at the
 * mouth. Why: a mine is dug where the vein shows at the surface, and abandoned where it ran out or the roof came down.</li>
 * </ul>
 */
public final class HunterPlaces {
	// ---- tuning ----
	/** The alchemist: how far out from a village's seat (min, max) at its edge, and in the woods outside an academy town. */
	static final int EDGE_MIN = 56, EDGE_MAX = 78, WOODS_MIN = 76, WOODS_MAX = 104;
	/** A court wizard this near a town's seat makes it an academy town (blocks). */
	static final double ACADEMY_REACH = 64.0;
	/** The watchtower beside a road: how far off it, how far apart from the same, and the tries along a road. */
	static final int WATCH_BESIDE = 9, WATCH_TRIES = 6;
	/** Monster ground is looked for this far round a point on a road (blocks), for a nest this high and low. */
	static final int GROUND_REACH = 24, NEST_HEIGHT = 6;
	/** A mine: tunnel length for a small and a large one, and the chance each is large, and abandoned. */
	static final int SMALL_TUNNEL = 12, LARGE_TUNNEL = 30, BRANCH_AT = 16;
	static final float LARGE_CHANCE = 0.35F, ABANDONED_CHANCE = 0.5F;
	/** How much rock a mine's tunnel must have over its far end (blocks), and a frame's spacing. */
	static final int ROCK_OVER = 5, FRAME_EVERY = 4;
	/** Silver in the walls: the share of a tunnel's wall blocks (each way) that are ore, and how many in the chamber. */
	static final float ORE_WALL = 0.18F;
	static final int ORE_CHAMBER = 6, ORE_OUTCROP = 3;
	/** How many hunters keep a tower, and miners work a large mine. */
	static final int TOWER_HUNTERS = 2, LARGE_MINERS = 3, SMALL_MINERS = 1;

	/** On the alchemist, and on a tower's hunters. */
	static final String ALCHEMIST_TAG = "jaymoskingdoms.expelled_alchemist", WATCH_TAG = "jaymoskingdoms.hunter_watch";
	private static final List<String> HUNTERS = List.of("Corwin", "Aldis", "Maren", "Torvald", "Edda", "Brannoc", "Hild", "Rurik", "Sefa", "Garran");
	private static final List<String> SCHOLARS = List.of("Orlen", "Ysmay", "Berholt", "Imre", "Vessa", "Anselm");

	/** A kind of monster ground a road may pass: its id (for the log), its reason, and how to tell it is near a point. */
	public record Ground(String id, String reason, BiPredicate<ServerLevel, BlockPos> near) {
	}

	/** The ground a hunters' tower watches. The troll holds (a later patch) add theirs here. */
	private static final List<Ground> GROUNDS = new ArrayList<>(List.of(
		new Ground("swamp", "the road crosses a swamp, and what comes out of the water takes the walkers",
			(level, at) -> wet(level, at)),
		new Ground("nest", "the road passes a corpse nest, and what hatches there walks the verge",
			(level, at) -> nest(level, at))));

	private HunterPlaces() {
	}

	/** A hook: more monster ground (the troll holds) a road may be watched for. */
	public static void addGround(Ground ground) {
		GROUNDS.add(ground);
	}

	// ---- helpers --------------------------------------------------------------------------------------------------------

	private static boolean wet(ServerLevel level, BlockPos at) {
		for (int[] d : new int[][] {{0, 0}, {GROUND_REACH, 0}, {-GROUND_REACH, 0}, {0, GROUND_REACH}, {0, -GROUND_REACH}}) {
			if (VillageStyles.has(VillageStyles.biome(level, at.offset(d[0], 0, d[1])), "swamp", "mangrove")) {
				return true;
			}
		}
		return false;
	}

	private static boolean nest(ServerLevel level, BlockPos at) {
		if (com.jaymoskingdoms.monsters.corpse.CorpseEaters.CORPSE_NEST == null) {
			return false;
		}
		for (int dx = -GROUND_REACH; dx <= GROUND_REACH; dx += 3) {
			for (int dz = -GROUND_REACH; dz <= GROUND_REACH; dz += 3) {
				BlockPos column = at.offset(dx, 0, dz);
				if (!Loaded.made(level, column)) {
					continue;
				}
				int y = VillageStyles.groundY(level, column.getX(), column.getZ());
				for (int dy = -NEST_HEIGHT; dy <= NEST_HEIGHT; dy++) {
					if (level.getBlockState(new BlockPos(column.getX(), y + dy, column.getZ())).is(com.jaymoskingdoms.monsters.corpse.CorpseEaters.CORPSE_NEST)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** One of the place's people: a villager of {@code job}, called {@code name}, tagged and kept near {@code at}. */
	private static @Nullable Villager person(ServerLevel level, BlockPos at, @Nullable VillagerProfession job, String name, String tag) {
		Villager v = McaCompat.talePerson(level, Vec3.atBottomCenterOf(at), job, null, name, false);
		if (v != null) {
			v.addTag(tag);
			v.setPersistenceRequired();
			v.setHomeTo(at, 6);
		}
		return v;
	}

	private static String pick(List<String> list, RandomSource random) {
		return list.get(random.nextInt(list.size()));
	}

	/** Whether {@code f}'s seat has a court wizard about: an academy town. */
	static boolean academy(ServerLevel level, Faction f) {
		AABB around = new AABB(f.seat()).inflate(ACADEMY_REACH);
		if (!level.getEntitiesOfClass(Villager.class, around, v -> v.isAlive() && v.getVillagerData().profession().value() == Professions.WIZARD).isEmpty()) {
			return true;
		}
		return !level.getEntitiesOfClass(Folk.class, around, folk -> folk.isAlive() && folk.role() == Sorcery.WIZARD).isEmpty();
	}

	// ---- T-F1: the expelled alchemist's house ----------------------------------------------------------------------------

	public static boolean alchemist(ServerLevel level, ServerPlayer player, RandomSource random) {
		Faction town = Outliers.settlementNear(level, player, random, Outliers.VILLAGE_REACH + WOODS_MAX);
		if (town == null || !HunterLink.present()) {
			return false;
		}
		for (String v : Outliers.sites(level).values()) {
			if (v.startsWith(Outliers.Kind.ALCHEMIST_HOUSE.id + ":" + town.id() + ":")) {
				return false;
			}
		}
		boolean academy = academy(level, town);
		int r = academy ? WOODS_MIN + random.nextInt(WOODS_MAX - WOODS_MIN + 1) : EDGE_MIN + random.nextInt(EDGE_MAX - EDGE_MIN + 1);
		double angle = random.nextDouble() * Math.PI * 2.0;
		BlockPos at = town.seat().offset((int)Math.round(Math.cos(angle) * r), 0, (int)Math.round(Math.sin(angle) * r));
		if (!Loaded.made(level, at) || !Outliers.free(level, at, Outliers.Kind.ALCHEMIST_HOUSE)) {
			return false;
		}
		if (academy && Outliers.trees(level, at) < Outliers.TREES_WOOD) {
			return false;
		}
		Direction facing = Direction.getApproximateNearest(town.seat().getX() - at.getX(), 0, town.seat().getZ() - at.getZ());
		if (!Outliers.flat(level, at.relative(facing.getOpposite(), 4), 7, 3)) {
			return false;
		}
		Blueprint house = HunterDesigns.alchemistHouse();
		CampBuildings.Placer door = Outliers.stamp(level, house, at, facing);
		BlockPos chest = door.at(HunterDesigns.JOURNAL_CHEST[0], HunterDesigns.JOURNAL_CHEST[1], HunterDesigns.JOURNAL_CHEST[2]);
		if (level.getBlockEntity(chest) instanceof ChestBlockEntity c) {
			c.setItem(0, new ItemStack(AlchemistJournal.ITEM));
			c.setItem(1, new ItemStack(Items.GLASS_BOTTLE, 3 + random.nextInt(4)));
			c.setItem(2, new ItemStack(Items.BOOK, 1 + random.nextInt(2)));
			c.setChanged();
		}
		BlockPos inside = Construction.standable(level, door.at(house.width() / 2, 1, house.depth() / 2 - 1), 3);
		person(level, inside, BuiltInRegistries.VILLAGER_PROFESSION.getValue(VillagerProfession.LIBRARIAN), pick(SCHOLARS, random), ALCHEMIST_TAG);
		Outliers.mark(level, at, Outliers.Kind.ALCHEMIST_HOUSE, town.id());
		JaymosKingdoms.LOGGER.info("The expelled alchemist's house rose at {} {} {}: he was cast out of {} for his craft, and {}", at,
			academy ? "in the woods" : "at the edge of", town.name(), academy ? "the academy's wizards would not have him within its walls" : "nobody here lets him closer in");
		return true;
	}

	// ---- T-F2: the hunters' watchtower ---------------------------------------------------------------------------------------

	public static boolean watch(ServerLevel level, ServerPlayer player, RandomSource random) {
		MinecraftServer server = level.getServer();
		List<Roads.Road> roads = new ArrayList<>(Roads.network(server).roads().stream().filter(r -> r.points().size() >= 2).toList());
		Collections.shuffle(roads, new java.util.Random(random.nextLong()));
		for (Roads.Road road : roads) {
			Roads.Line line = Roads.line(road);
			if (line.length() < 120.0) {
				continue;
			}
			for (int t = 0; t < WATCH_TRIES; t++) {
				double s = 40.0 + random.nextDouble() * (line.length() - 80.0);
				Vec3 mid = line.at(s), next = line.at(s + 6.0);
				if (Math.hypot(mid.x - player.getX(), mid.z - player.getZ()) > Outliers.VILLAGE_REACH || !Loaded.made(level, BlockPos.containing(mid))) {
					continue;
				}
				BlockPos on = BlockPos.containing(mid);
				Ground ground = null;
				for (Ground g : GROUNDS) {
					if (g.near().test(level, on)) {
						ground = g;
						break;
					}
				}
				if (ground == null) {
					continue;
				}
				double dx = next.x - mid.x, dz = next.z - mid.z, len = Math.max(1.0, Math.hypot(dx, dz));
				int sign = random.nextBoolean() ? 1 : -1;
				BlockPos at = BlockPos.containing(mid.x - dz / len * WATCH_BESIDE * sign, mid.y, mid.z + dx / len * WATCH_BESIDE * sign);
				Direction facing = Direction.getApproximateNearest(mid.x - at.getX(), 0, mid.z - at.getZ());
				if (!Outliers.free(level, at, Outliers.Kind.HUNTER_WATCH) || Outliers.near(level, at, Outliers.Kind.HUNTER_WATCH, Outliers.APART_SAME) > 0
					|| !Outliers.flat(level, at, 3, 3)) {
					continue;
				}
				CampBuildings.Placer placer = Outliers.stamp(level, OutlyingDesigns.watchtower(false), at, facing);
				BlockPos guard = placer.at(OutlyingDesigns.TOWER_GUARD[0], OutlyingDesigns.TOWER_GUARD[1], OutlyingDesigns.TOWER_GUARD[2]);
				BlockPos door = Construction.standable(level, placer.at(2, 1, 2), 3);
				for (int i = 0; i < TOWER_HUNTERS; i++) {
					person(level, i == 0 ? guard : door, BuiltInRegistries.VILLAGER_PROFESSION.getValue(VillagerProfession.FLETCHER), pick(HUNTERS, random), WATCH_TAG);
				}
				Outliers.mark(level, at, Outliers.Kind.HUNTER_WATCH, road.a());
				JaymosKingdoms.LOGGER.info("A hunters' watchtower rose at {} beside a road: {}", at, ground.reason());
				return true;
			}
		}
		return false;
	}

	// ---- T-F4: silver mines ------------------------------------------------------------------------------------------------------

	private static @Nullable Block silverOre(boolean deep) {
		Identifier id = Identifier.fromNamespaceAndPath("jaymospowers", deep ? "deepslate_silver_ore" : "silver_ore");
		return BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
	}

	private static boolean solid(ServerLevel level, BlockPos p) {
		BlockState s = level.getBlockState(p);
		return s.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || s.is(Blocks.DIRT) || s.is(Blocks.GRAVEL) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.SNOW_BLOCK)
			|| s.is(Blocks.COARSE_DIRT) || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.TUFF) || s.is(Blocks.CALCITE);
	}

	/** Silver ore (deepslate's below ground zero) in place of {@code p}, if it is plain rock. */
	private static boolean ore(ServerLevel level, BlockPos p) {
		Block ore = silverOre(p.getY() < 0);
		if (ore == null || !level.getBlockState(p).is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)) {
			return false;
		}
		level.setBlock(p, ore.defaultBlockState(), Block.UPDATE_CLIENTS);
		return true;
	}

	public static boolean mine(ServerLevel level, ServerPlayer player, RandomSource random) {
		if (!HunterLink.present() || silverOre(false) == null) {
			return false;
		}
		BlockPos at = VillageStyles.ring(player, random);
		if (!Loaded.made(level, at) || !VillageStyles.has(VillageStyles.biome(level, at), "peaks", "slopes", "windswept", "mountain")
			|| !Outliers.free(level, at, Outliers.Kind.SILVER_MINE) || Outliers.near(level, at, Outliers.Kind.SILVER_MINE, Outliers.APART_SAME) > 0) {
			return false;
		}
		boolean large = random.nextFloat() < LARGE_CHANCE, abandoned = random.nextFloat() < ABANDONED_CHANCE;
		int length = large ? LARGE_TUNNEL : SMALL_TUNNEL;
		int y = VillageStyles.groundY(level, at.getX(), at.getZ());
		// into the hill: the way the ground rises most
		Direction into = null;
		int best = Integer.MIN_VALUE;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos far = at.relative(d, HunterDesigns.MINE_DEPTH + length);
			if (!Loaded.made(level, far)) {
				return false;
			}
			int rise = VillageStyles.groundY(level, far.getX(), far.getZ()) - y;
			if (rise > best) {
				best = rise;
				into = d;
			}
		}
		if (into == null || best < ROCK_OVER + 3) {
			return false;
		}
		Direction facing = into.getOpposite();
		CampBuildings.Placer mouth = Outliers.stamp(level, HunterDesigns.mineMouth(), at, facing);
		int floorY = mouth.at(3, 0, 0).getY();
		tunnel(level, mouth, floorY, length, random, abandoned, large);
		// the outcrop that showed the vein: silver in the rock above the mouth
		int placed = 0;
		for (int i = 0; i < 24 && placed < ORE_OUTCROP; i++) {
			BlockPos p = mouth.at(random.nextInt(HunterDesigns.MINE_WIDTH), 4 + random.nextInt(3), 1 + random.nextInt(HunterDesigns.MINE_DEPTH + 2));
			if (ore(level, p)) {
				placed++;
			}
		}
		BlockPos endChamber = mouth.at(3, 1, HunterDesigns.MINE_DEPTH + length + 3);
		if (!abandoned) {
			int miners = large ? LARGE_MINERS : SMALL_MINERS;
			for (int i = 0; i < miners; i++) {
				Villager v = McaCompat.talePerson(level, Vec3.atBottomCenterOf(Construction.standable(level, mouth.at(3, 1, HunterDesigns.MINE_DEPTH + 2 + i * 5), 2)),
					Professions.MINER, null, "", false);
				if (v != null) {
					v.setPersistenceRequired();
					v.setHomeTo(endChamber, 24);
				}
			}
		}
		Outliers.mark(level, at, Outliers.Kind.SILVER_MINE, -1);
		JaymosKingdoms.LOGGER.info("A {} {} silver mine rose at {} in mountain country: {}", abandoned ? "abandoned" : "working", large ? "large" : "small", at,
			abandoned ? "the vein ran thin or the roof came down, and the miners left" : "silver outcrops at the mouth, and a mine is dug where the vein shows");
		return true;
	}

	/** Digs the tunnel on from the mouth's back, five wide and three high, framed in timber, with silver in its walls and a chamber at its end. */
	private static void tunnel(ServerLevel level, CampBuildings.Placer mouth, int floorY, int length, RandomSource random, boolean abandoned, boolean large) {
		BlockState air = Blocks.AIR.defaultBlockState();
		int z0 = HunterDesigns.MINE_DEPTH;
		for (int i = 0; i < length; i++) {
			int z = z0 + i;
			for (int dx = -2; dx <= 2; dx++) {
				BlockPos floor = mouth.at(3 + dx, 0, z);
				if (!solid(level, floor)) {
					level.setBlock(floor, Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
				for (int y = 1; y <= 3; y++) {
					level.setBlock(mouth.at(3 + dx, y, z), air, Block.UPDATE_CLIENTS);
				}
			}
			if (i % FRAME_EVERY == 0) {
				frame(level, mouth, z, abandoned && random.nextInt(3) == 0);
			}
			if (abandoned && random.nextInt(5) == 0) {
				level.setBlock(mouth.at(3 + random.nextInt(3) - 1, 3, z), Blocks.COBWEB.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			for (int side : new int[] {-3, 3}) {
				for (int y = 1; y <= 3; y++) {
					if (random.nextFloat() < ORE_WALL / 3.0F) {
						ore(level, mouth.at(3 + side, y, z));
					}
				}
			}
		}
		// the chamber: seven by seven, four high, the ore thick in its walls
		int c0 = z0 + length;
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = 0; dz < 7; dz++) {
				BlockPos floor = mouth.at(3 + dx, 0, c0 + dz);
				if (!solid(level, floor)) {
					level.setBlock(floor, Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
				for (int y = 1; y <= 4; y++) {
					level.setBlock(mouth.at(3 + dx, y, c0 + dz), air, Block.UPDATE_CLIENTS);
				}
			}
		}
		int placed = 0;
		for (int i = 0; i < 80 && placed < ORE_CHAMBER + (large ? 6 : 0); i++) {
			boolean sideWall = random.nextBoolean();
			BlockPos p = sideWall ? mouth.at(3 + (random.nextBoolean() ? -4 : 4), 1 + random.nextInt(4), c0 + random.nextInt(7))
				: mouth.at(3 + random.nextInt(7) - 3, 1 + random.nextInt(4), c0 + 7);
			if (ore(level, p)) {
				placed++;
			}
		}
		BlockPos chest = mouth.at(3, 1, c0 + 5);
		if (abandoned) {
			// (what the last miners left: a chest of what such places hold, and webs)
			level.setBlock(chest, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
			if (level.getBlockEntity(chest) instanceof ChestBlockEntity c) {
				c.setLootTable(BuiltInLootTables.ABANDONED_MINESHAFT, random.nextLong());
				c.setChanged();
			}
			for (int i = 0; i < 6; i++) {
				level.setBlock(mouth.at(3 + random.nextInt(5) - 2, 1 + random.nextInt(3), c0 + random.nextInt(6)), Blocks.COBWEB.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			// (a fall of rock partway: gravel and rubble in the way)
			int fall = z0 + length / 2;
			for (int dx = -2; dx <= 2; dx++) {
				for (int y = 1; y <= 2; y++) {
					if (random.nextInt(3) != 0) {
						level.setBlock(mouth.at(3 + dx, y, fall), Blocks.GRAVEL.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
		} else {
			level.setBlock(chest, Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
			level.setBlock(mouth.at(3 - 2, 1, c0 + 5), Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
			level.setBlock(mouth.at(3, 3, c0 + 3), Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true), Block.UPDATE_CLIENTS);
		}
	}

	/** One timber frame across the tunnel at {@code z}: a log either side and planks over, a lantern on a working one ({@code broken}: a post gone). */
	private static void frame(ServerLevel level, CampBuildings.Placer mouth, int z, boolean broken) {
		for (int y = 1; y <= 3; y++) {
			level.setBlock(mouth.at(1, y, z), Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_CLIENTS);
			if (!broken) {
				level.setBlock(mouth.at(5, y, z), Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		for (int x = 2; x <= 4; x++) {
			level.setBlock(mouth.at(x, 3, z), Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	/** Used by {@link Outliers#rise}: whether this level is the overworld the places belong to. */
	static boolean here(ServerLevel level) {
		return level.dimension() == Level.OVERWORLD;
	}
}
