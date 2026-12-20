package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Country villa estates (after Andy's Legacy of Iberia pick v2), one of the {@link Outliers}: a lone walled estate out in the
 * warm open land (savanna, plains, meadow) a walk from a settlement. Behind a low light wall with a gate toward the town: rows of
 * vines on one side of the lane and olive trees on the other, the landowner's house round a small courtyard with a basin, a
 * press under a roofed shed, and three small workers' cottages (two lived in, one kept for a hired hand). Red tile roofs.
 *
 * <p>Why it stands there: the land round a town is shared out as fields, so one family took the warm, open ground further out
 * where vines and olives do well, and built a wall round it all.
 *
 * <p>The people: the landowner and two hands, villagers of the farmer's trade, counted as the nearby settlement's
 * ({@link #ESTATE}: so {@link Quests#settlement} and {@link Currencies#localize} treat them as its own, and its coin is theirs).
 * The landowner hires hands: he gives work as any quest giver does (the estate's own trade in {@link QuestBoard}: picking the
 * grapes, sheaves for the workers' bread, bone meal for the vines, foxes and rabbits out of the rows, bottles for the
 * wine), more days than not ({@link #WORK_CHANCE}), paid in the settlement's coin. He sells the estate's wine
 * (Jaymo's Kitchen's grape wine and grapes, when Kitchen is loaded; bread and berries without it) on his counter
 * ({@link #offers}, priced in emeralds and then turned into the town's coin like every counter). When a player comes up to
 * him, once a day, he says (a speech bubble) whether he has work and what he sells.
 *
 * <p>Built in code from vanilla blocks, with Kitchen's grape vines, treading tub, casks and olive trees in their place when
 * Kitchen is loaded.
 */
public final class VillaEstates {
	/** How far (blocks) a settlement's seat may be from the player for its estate to rise; how far out from the seat it stands. */
	static final int REACH = 220, OUT_MIN = 100, OUT_MAX = 150;
	/** The chance when a site is found; no other estate this near (blocks). */
	static final float CHANCE = 0.35F;
	static final double APART = 700.0;
	/** The ground under it may rise and fall this much at most. */
	static final int SPREAD = 4;
	/** The landowner has work on this share of days (an ordinary giver: {@link Quests#OFFER_CHANCE}). */
	static final float WORK_CHANCE = 0.8F;
	/** How often (ticks) the landowners look up for players; a player this near an estate's gate wakes the look; he speaks to one this near. */
	static final int GREET_TICKS = 40;
	static final double WAKE_RANGE = 48.0, GREET_RANGE = 7.0;
	/** Counter prices (emeralds) and how many come for them: wine, grapes; without Kitchen, bread and berries. */
	static final int WINE_PRICE = 2, GRAPES_PRICE = 1, GRAPES_SOLD = 8, BREAD_PRICE = 1, BREAD_SOLD = 6, BERRIES_PRICE = 1, BERRIES_SOLD = 16;
	static final int USES = 8, XP = 3;
	static final float PRICE_MULT = 0.05F;

	/** The landowner's and the hands' tags. */
	static final String LANDOWNER_TAG = "jaymoskingdoms.estate_landowner", HAND_TAG = "jaymoskingdoms.estate_hand";
	/** On an estate's people: the settlement (faction id) whose coin and good name they share. */
	static final AttachmentType<Integer> ESTATE = AttachmentRegistry.create(JaymosKingdoms.id("villa_estate"), builder -> builder.persistent(Codec.INT));

	// ---- the drawing (facing north, its gate at the front's middle, x = 16) ----------------------------------------------
	static final int W = 33, D = 29, H = 9;
	/** Where the landowner and the two hands start (x, y, z in the drawing). */
	static final int[] LANDOWNER = {16, 1, 23};
	static final int[][] HANDS = {{3, 1, 16}, {29, 1, 16}};
	/** The olive trees' trunks (x, z). */
	static final int[][] OLIVES = {{22, 4}, {28, 4}, {22, 10}, {28, 10}};

	/** Players greeted today (game day), so the landowner speaks to each once a day. */
	private static final Map<UUID, Long> GREETED = new HashMap<>();

	private VillaEstates() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("villa estate attachment: {}", ESTATE);
		ServerTickEvents.END_SERVER_TICK.register(VillaEstates::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> GREETED.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> GREETED.clear());
	}

	// ---- who they are ---------------------------------------------------------------------------------------------------

	/** {@code who} is an estate's landowner. */
	static boolean landowner(LivingEntity who) {
		return who instanceof Villager && who.entityTags().contains(LANDOWNER_TAG);
	}

	/** The settlement an estate's person counts as one of (for {@link Quests#settlement}), or null if {@code v} isn't one or it has fallen. */
	static @Nullable Faction settlement(MinecraftServer server, Villager v) {
		Integer id = v.getAttached(ESTATE);
		if (id == null) {
			return null;
		}
		Faction f = Factions.get(server, id);
		return f == null || f.fallen() || f.type() == FactionType.BARBARIAN ? null : f;
	}

	private static boolean kitchen() {
		return OliveLands.item("grape_wine") != Items.AIR;
	}

	// ---- rising (from Outliers) ------------------------------------------------------------------------------------------

	/** One rises near {@code player}, if the land is right: a walk out from a settlement, in warm open land. */
	static boolean rise(ServerLevel level, ServerPlayer player, RandomSource random) {
		MinecraftServer server = level.getServer();
		Faction town = Outliers.settlementNear(level, player, random, REACH);
		if (town == null || random.nextFloat() >= CHANCE) {
			return false;
		}
		for (String v : Outliers.sites(level).values()) {
			if (v.startsWith(Outliers.Kind.VILLA_ESTATE.id + ":" + town.id() + ":")) {
				return false;
			}
		}
		double angle = random.nextDouble() * Math.PI * 2.0;
		int r = OUT_MIN + random.nextInt(OUT_MAX - OUT_MIN + 1);
		BlockPos at = town.seat().offset((int)Math.round(Math.cos(angle) * r), 0, (int)Math.round(Math.sin(angle) * r));
		if (!Loaded.made(level, at)) {
			return false;
		}
		String biome = VillageStyles.biome(level, at);
		if (!VillageStyles.has(biome, "savanna", "plains", "meadow") || VillageStyles.has(biome, "snow", "frozen", "ice", "windswept")) {
			return false;
		}
		if (!Outliers.free(level, at, Outliers.Kind.VILLA_ESTATE) || Outliers.near(level, at, Outliers.Kind.VILLA_ESTATE, APART) > 0) {
			return false;
		}
		// (the gate faces the town)
		Direction facing = Direction.getApproximateNearest(town.seat().getX() - at.getX(), 0, town.seat().getZ() - at.getZ());
		Direction back = facing.getOpposite(), right = facing.getClockWise();
		BlockPos middle = at.relative(back, D / 2);
		if (!Outliers.flat(level, middle, W / 2, SPREAD)) {
			return false;
		}
		// (no realm's land under any corner of it)
		for (BlockPos corner : List.of(at.relative(right, W / 2), at.relative(right, -(W / 2)), at.relative(back, D).relative(right, W / 2),
			at.relative(back, D).relative(right, -(W / 2)))) {
			if (!Loaded.made(level, corner) || Factions.at(server, level, corner) != null) {
				return false;
			}
		}
		boolean kitchen = kitchen();
		CampBuildings.Placer placer = Outliers.stamp(level, design(kitchen), at, facing);
		for (int[] o : OLIVES) {
			olive(level, placer.at(o[0], 1, o[1]), random, kitchen);
		}
		Villager owner = person(level, placer.at(LANDOWNER[0], LANDOWNER[1], LANDOWNER[2]), town, LANDOWNER_TAG, placer.at(16, 1, 20));
		for (int[] h : HANDS) {
			person(level, placer.at(h[0], h[1], h[2]), town, HAND_TAG, placer.at(h[0], h[1], h[2]));
		}
		Outliers.mark(level, at, Outliers.Kind.VILLA_ESTATE, town.id());
		JaymosKingdoms.LOGGER.info("A villa estate rose at {}, {} blocks out from {}: warm open land for vines and olives, its landowner {}", at, r,
			town.name(), owner != null ? owner.getName().getString() : "(none)");
		return true;
	}

	/** One of the estate's people: a grown villager of the farmer's trade at {@code at}, kept, counted as {@code town}'s. */
	private static @Nullable Villager person(ServerLevel level, BlockPos at, Faction town, String tag, BlockPos home) {
		BlockPos stand = Construction.standable(level, at, 3);
		Villager v = McaCompat.talePerson(level, Vec3.atBottomCenterOf(stand), BuiltInRegistries.VILLAGER_PROFESSION.getValue(VillagerProfession.FARMER),
			null, "", false);
		if (v == null) {
			return null;
		}
		v.setVillagerData(v.getVillagerData().withProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.FARMER)).withLevel(2));
		v.setVillagerXp(Math.max(v.getVillagerXp(), VillagerData.getMinXpPerLevel(2)));
		v.addTag(tag);
		v.setAttached(ESTATE, town.id());
		v.setPersistenceRequired();
		v.setHomeTo(home, 14);
		return v;
	}

	/** An olive tree on the estate: Kitchen's own (its feature) when it is loaded and the tree takes, else a small one drawn here. */
	private static void olive(ServerLevel level, BlockPos at, RandomSource random, boolean kitchen) {
		if (kitchen && Loaded.made(level, at.getX() - 8, at.getZ() - 8, at.getX() + 8, at.getZ() + 8)) {
			var tree = level.registryAccess().lookupOrThrow(Registries.FEATURE).get(OliveLands.OLIVE_TREE);
			if (tree.isPresent() && tree.get().value().place(level, level.getChunkSource().getGenerator(), random, at)) {
				return;
			}
		}
		// a short grey trunk and a low, round crown
		BlockState trunk = Blocks.ACACIA_LOG.defaultBlockState(), leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
		for (int y = 0; y < 3; y++) {
			level.setBlock(at.above(y), trunk, Block.UPDATE_ALL);
		}
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				int d = Math.abs(dx) + Math.abs(dz);
				if (d == 0 || d > 3) {
					continue;
				}
				leaf(level, at.offset(dx, 2, dz), leaves);
				if (d <= 2) {
					leaf(level, at.offset(dx, 3, dz), leaves);
				}
			}
		}
		leaf(level, at.above(3), leaves);
		leaf(level, at.above(4), leaves);
	}

	private static void leaf(ServerLevel level, BlockPos at, BlockState leaves) {
		if (level.getBlockState(at).canBeReplaced()) {
			level.setBlock(at, leaves, Block.UPDATE_ALL);
		}
	}

	// ---- the drawing -----------------------------------------------------------------------------------------------------

	private static BlockState b(Block block) {
		return block.defaultBlockState();
	}

	/** Kitchen's block {@code path}, or {@code plain} without Kitchen. */
	private static BlockState kb(String path, BlockState plain) {
		Block block = OliveLands.block(path);
		return block == Blocks.AIR ? plain : block.defaultBlockState();
	}

	/**
	 * The estate (33 x 29): a low wall of calcite capped with tile, a gate at the front's middle and a lane from it; vine rows to
	 * the left of the lane and the olive ground to the right; the landowner's house at the back round a courtyard with a
	 * basin (two wings and a back range, red tile roofs); two cottages down the left side and one down the right, each with a
	 * walk beside it; the press under its shed at the right back.
	 */
	static Blueprint design(boolean kitchen) {
		Buildings.Sketch s = new Buildings.Sketch("villa_estate", W, D, H);
		BlockState grass = b(Blocks.GRASS_BLOCK), path = b(Blocks.DIRT_PATH), rows = b(Blocks.COARSE_DIRT);
		BlockState wall = b(Blocks.CALCITE), cap = b(Blocks.BRICK_SLAB).setValue(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM);
		BlockState lantern = b(Blocks.LANTERN);
		// the ground, levelled
		for (int x = 0; x < W; x++) {
			for (int z = 0; z < D; z++) {
				s.set(x, 0, z, grass);
			}
		}
		// the lane from the gate, the cross lane in front of the house, the walks down each side
		for (int z = 0; z <= 14; z++) {
			for (int x = 15; x <= 17; x++) {
				s.set(x, 0, z, path);
			}
		}
		for (int x = 1; x < W - 1; x++) {
			for (int z = 12; z <= 13; z++) {
				s.set(x, 0, z, path);
			}
		}
		for (int z = 12; z < D - 1; z++) {
			for (int x : new int[] {6, 7, 25, 26}) {
				s.set(x, 0, z, path);
			}
		}
		// the estate wall, the gate and its posts
		for (int x = 0; x < W; x++) {
			for (int z = 0; z < D; z++) {
				boolean edge = x == 0 || x == W - 1 || z == 0 || z == D - 1;
				if (!edge || z == 0 && x >= 15 && x <= 17) {
					continue;
				}
				s.set(x, 1, z, wall);
				s.set(x, 2, z, cap);
			}
		}
		for (int x : new int[] {14, 18}) {
			s.set(x, 1, 0, wall);
			s.set(x, 2, 0, wall);
			s.set(x, 3, 0, lantern);
		}
		vines(s, kitchen, rows);
		house(s, kitchen);
		cottage(s, 1, 14, true);
		cottage(s, 1, 20, true);
		cottage(s, 27, 14, false);
		press(s, kitchen);
		return s.done();
	}

	/** Six rows of vines left of the lane: Kitchen's grape vines between trellis posts, or (without it) leaves trained on fences. */
	private static void vines(Buildings.Sketch s, boolean kitchen, BlockState rows) {
		BlockState post = b(Blocks.OAK_FENCE), vine = kb("grape_vine", b(Blocks.AIR));
		BlockState leaves = b(Blocks.OAK_LEAVES).setValue(LeavesBlock.PERSISTENT, true);
		BlockState berries = b(Blocks.SWEET_BERRY_BUSH).setValue(SweetBerryBushBlock.AGE, 3);
		for (int x = 2; x <= 12; x += 2) {
			for (int z = 2; z <= 10; z++) {
				s.set(x, 0, z, rows);
				boolean end = z == 2 || z == 10;
				if (kitchen && !vine.isAir()) {
					s.set(x, 1, z, end ? post : vine);
				} else {
					s.set(x, 1, z, post);
					s.set(x, 2, z, leaves);
				}
			}
		}
		if (!kitchen || vine.isAir()) {
			// (a few berry bushes at the rows' feet, the nearest the plain land has to a grape)
			for (int x = 3; x <= 11; x += 4) {
				s.set(x, 1, 6, berries);
			}
		}
	}

	/** A gabled tile roof with its ridge along z, over x0..x0+4 from z0 to z1, from {@code y}, its ends filled. */
	private static void roofAlongZ(Buildings.Sketch s, int x0, int z0, int z1, int y, BlockState fill) {
		BlockState stairs = b(Blocks.BRICK_STAIRS), ridge = b(Blocks.BRICK_SLAB);
		for (int z = z0; z <= z1; z++) {
			s.set(x0, y, z, stairs.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
			s.set(x0 + 4, y, z, stairs.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));
			s.set(x0 + 1, y + 1, z, stairs.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
			s.set(x0 + 3, y + 1, z, stairs.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));
			s.set(x0 + 2, y + 2, z, ridge);
		}
		for (int z : new int[] {z0, z1}) {
			for (int x = x0 + 1; x <= x0 + 3; x++) {
				s.set(x, y, z, fill);
			}
			s.set(x0 + 2, y + 1, z, fill);
		}
	}

	/** The same with its ridge along x, over z0..z0+4 from x0 to x1. */
	private static void roofAlongX(Buildings.Sketch s, int x0, int x1, int z0, int y, BlockState fill) {
		BlockState stairs = b(Blocks.BRICK_STAIRS), ridge = b(Blocks.BRICK_SLAB);
		for (int x = x0; x <= x1; x++) {
			s.set(x, y, z0, stairs.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
			s.set(x, y, z0 + 4, stairs.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
			s.set(x, y + 1, z0 + 1, stairs.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
			s.set(x, y + 1, z0 + 3, stairs.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
			s.set(x, y + 2, z0 + 2, ridge);
		}
		for (int x : new int[] {x0, x1}) {
			for (int z = z0 + 1; z <= z0 + 3; z++) {
				s.set(x, y, z, fill);
			}
			s.set(x, y + 1, z0 + 2, fill);
		}
	}

	/** Walls y1..3 round x0..x1, z0..z1 (calcite, stripped oak at the corners), a tile floor inside. */
	private static void room(Buildings.Sketch s, int x0, int x1, int z0, int z1) {
		BlockState wall = b(Blocks.CALCITE), post = b(Blocks.STRIPPED_OAK_LOG), floor = b(Blocks.TERRACOTTA);
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				s.set(x, 0, z, floor);
				boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
				boolean corner = (x == x0 || x == x1) && (z == z0 || z == z1);
				for (int y = 1; y <= 3; y++) {
					s.set(x, y, z, corner ? post : edge ? wall : b(Blocks.AIR));
				}
			}
		}
	}

	/**
	 * The landowner's house: a west wing (the kitchen and stores), an east wing (the wine cellar) and the back range (his own
	 * rooms), round a courtyard with a basin, its front closed by a low wall with an opening on the lane.
	 */
	private static void house(Buildings.Sketch s, boolean kitchen) {
		BlockState wall = b(Blocks.CALCITE), cap = b(Blocks.BRICK_SLAB), pane = b(Blocks.GLASS_PANE), air = b(Blocks.AIR);
		BlockState court = b(Blocks.SMOOTH_SANDSTONE), rim = b(Blocks.SMOOTH_SANDSTONE_SLAB), lantern = b(Blocks.LANTERN);
		BlockState barrel = b(Blocks.BARREL), cask = kb("cask", barrel);
		// the courtyard and its basin
		for (int x = 13; x <= 19; x++) {
			for (int z = 14; z <= 20; z++) {
				s.set(x, 0, z, court);
			}
		}
		for (int x = 13; x <= 19; x++) {
			if (x < 15 || x > 17) {
				s.set(x, 1, 14, wall);
				s.set(x, 2, 14, cap);
			}
		}
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				s.set(16 + dx, dx == 0 && dz == 0 ? 0 : 1, 17 + dz, dx == 0 && dz == 0 ? b(Blocks.WATER) : rim);
			}
		}
		s.set(13, 1, 20, b(Blocks.POTTED_RED_TULIP));
		s.set(19, 1, 20, b(Blocks.POTTED_RED_TULIP));
		s.set(13, 1, 15, b(Blocks.POTTED_RED_TULIP));
		s.set(19, 1, 15, b(Blocks.POTTED_RED_TULIP));
		// the rooms
		room(s, 8, 12, 14, 21);
		room(s, 20, 24, 14, 21);
		room(s, 8, 24, 21, 25);
		// (the wings open into the back range)
		for (int y = 1; y <= 2; y++) {
			s.set(10, y, 21, air);
			s.set(22, y, 21, air);
		}
		s.door(12, 1, 17, Direction.EAST, Blocks.OAK_DOOR);
		s.door(20, 1, 17, Direction.WEST, Blocks.OAK_DOOR);
		s.door(16, 1, 21, Direction.NORTH, Blocks.OAK_DOOR);
		// windows: out over the land, onto the courtyard, and to the front
		for (int z : new int[] {16, 19}) {
			s.set(8, 2, z, pane);
			s.set(24, 2, z, pane);
		}
		s.set(10, 2, 14, pane);
		s.set(22, 2, 14, pane);
		s.set(12, 2, 19, pane);
		s.set(20, 2, 19, pane);
		s.set(13, 2, 21, pane);
		s.set(19, 2, 21, pane);
		for (int x : new int[] {11, 16, 21}) {
			s.set(x, 2, 25, pane);
		}
		// the west wing: the kitchen and stores
		s.set(9, 1, 15, b(Blocks.SMOKER));
		s.set(9, 1, 16, barrel);
		s.set(11, 1, 15, b(Blocks.CRAFTING_TABLE));
		s.set(9, 1, 19, barrel);
		s.set(9, 2, 19, lantern);
		// the east wing: the cellar, its casks of the estate's wine
		for (int z : new int[] {15, 16, 19, 20}) {
			s.set(23, 1, z, cask);
		}
		s.set(21, 1, 15, barrel);
		s.set(21, 2, 15, lantern);
		// the back range: the landowner's rooms (his bed, a table, his books, the composter his trade keeps)
		s.bed(22, 1, 23, Direction.EAST, b(Blocks.BED.pick(DyeColor.RED)));
		s.set(22, 1, 24, b(Blocks.COMPOSTER));
		s.set(12, 1, 23, b(Blocks.OAK_FENCE));
		s.set(12, 2, 23, lantern);
		s.set(11, 1, 23, b(Blocks.OAK_STAIRS).setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));
		s.set(13, 1, 23, b(Blocks.OAK_STAIRS).setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
		s.set(9, 1, 22, b(Blocks.BOOKSHELF));
		s.set(9, 1, 24, b(Blocks.BOOKSHELF));
		s.set(19, 1, 24, b(Blocks.CHEST));
		s.set(16, 2, 24, lantern);
		s.set(16, 1, 24, barrel);
		// the red tile roofs
		roofAlongZ(s, 8, 14, 20, 4, wall);
		roofAlongZ(s, 20, 14, 20, 4, wall);
		roofAlongX(s, 8, 24, 21, 4, wall);
	}

	/** A worker's cottage (5 x 5) at x0, z0: a bed, the composter of the trade, a barrel; its door on the walk beside it. */
	private static void cottage(Buildings.Sketch s, int x0, int z0, boolean doorEast) {
		BlockState floor = b(Blocks.SPRUCE_PLANKS);
		room(s, x0, x0 + 4, z0, z0 + 4);
		for (int x = x0 + 1; x <= x0 + 3; x++) {
			for (int z = z0 + 1; z <= z0 + 3; z++) {
				s.set(x, 0, z, floor);
			}
		}
		// (a lower cottage: its walls stop at 2, its roof starts at 3)
		for (int x = x0; x <= x0 + 4; x++) {
			for (int z = z0; z <= z0 + 4; z++) {
				s.set(x, 3, z, b(Blocks.AIR));
			}
		}
		int doorX = doorEast ? x0 + 4 : x0, farX = doorEast ? x0 + 1 : x0 + 3, nearX = doorEast ? x0 + 3 : x0 + 1;
		s.door(doorX, 1, z0 + 2, doorEast ? Direction.EAST : Direction.WEST, Blocks.SPRUCE_DOOR);
		s.set(doorEast ? x0 : x0 + 4, 2, z0 + 2, b(Blocks.GLASS_PANE));
		s.bed(farX, 1, z0 + 1, Direction.SOUTH, b(Blocks.BED.pick(DyeColor.WHITE)));
		s.set(farX, 1, z0 + 3, b(Blocks.COMPOSTER));
		s.set(nearX, 1, z0 + 1, b(Blocks.BARREL));
		s.set(nearX, 2, z0 + 1, b(Blocks.LANTERN));
		roofAlongZ(s, x0, z0, z0 + 4, 3, b(Blocks.CALCITE));
	}

	/**
	 * The press under its shed (x 27..31, z 20..24): a log beam on two posts over the basin the fruit is trodden in (Kitchen's
	 * treading tub; else a composter for the basin and a cauldron for the juice), casks (or barrels) beside it, a tile roof on
	 * four posts.
	 */
	private static void press(Buildings.Sketch s, boolean kitchen) {
		BlockState post = b(Blocks.OAK_FENCE), slab = b(Blocks.BRICK_SLAB), floor = b(Blocks.TERRACOTTA);
		BlockState beam = b(Blocks.STRIPPED_OAK_LOG).setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
		for (int x = 27; x <= 31; x++) {
			for (int z = 20; z <= 24; z++) {
				s.set(x, 0, z, floor);
				s.set(x, 4, z, slab);
				boolean corner = (x == 27 || x == 31) && (z == 20 || z == 24);
				if (corner) {
					for (int y = 1; y <= 3; y++) {
						s.set(x, y, z, post);
					}
				}
			}
		}
		s.set(28, 1, 22, post);
		s.set(28, 2, 22, post);
		s.set(30, 1, 22, post);
		s.set(30, 2, 22, post);
		for (int x = 28; x <= 30; x++) {
			s.set(x, 3, 22, beam);
		}
		BlockState tub = kb("treading_tub", b(Blocks.COMPOSTER)), cask = kb("cask", b(Blocks.BARREL));
		s.set(29, 1, 22, tub);
		if (!kitchen || tub.is(Blocks.COMPOSTER)) {
			s.set(29, 1, 23, b(Blocks.CAULDRON));
		}
		s.set(31, 1, 21, cask);
		s.set(31, 1, 23, cask);
		s.set(28, 1, 24, b(Blocks.HAY_BLOCK));
	}

	// ---- his counter (VillagerPriceMixin) ----------------------------------------------------------------------------------

	/**
	 * As a trade with a landowner opens: the estate's wine and grapes on his counter (bread and berries without Kitchen), priced
	 * in emeralds here and turned into the town's coin after ({@link Currencies#localize}).
	 */
	public static void offers(Villager v, Player player) {
		if (v.isBaby() || !landowner(v)) {
			return;
		}
		MerchantOffers offers = v.getOffers();
		if (kitchen()) {
			offer(offers, new ItemStack(OliveLands.item("grape_wine")), WINE_PRICE);
			offer(offers, new ItemStack(OliveLands.item("grapes"), GRAPES_SOLD), GRAPES_PRICE);
		} else {
			offer(offers, new ItemStack(Items.BREAD, BREAD_SOLD), BREAD_PRICE);
			offer(offers, new ItemStack(Items.SWEET_BERRIES, BERRIES_SOLD), BERRIES_PRICE);
		}
	}

	private static void offer(MerchantOffers offers, ItemStack stack, int price) {
		Item item = stack.getItem();
		if (!stack.isEmpty() && item != Items.AIR && offers.stream().noneMatch(o -> o.getResult().is(item) && o.getXp() == XP && o.getMaxUses() == USES)) {
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, price), stack, USES, XP, PRICE_MULT));
		}
	}

	// ---- his word to those who come up to him ------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.getGameTime() % GREET_TICKS != 0 || level.players().isEmpty()) {
			return;
		}
		long day = Quests.day(level);
		for (var e : Outliers.sites(level).entrySet()) {
			String[] p = e.getValue().split(":");
			if (!p[0].equals(Outliers.Kind.VILLA_ESTATE.id)) {
				continue;
			}
			BlockPos gate = Outliers.keyPos(e.getKey(), Integer.parseInt(p[2]));
			if (!Loaded.made(level, gate) || !Raids.playerNear(level, gate, WAKE_RANGE)) {
				continue;
			}
			for (Villager owner : level.getEntitiesOfClass(Villager.class, new AABB(gate).inflate(WAKE_RANGE, 16.0, WAKE_RANGE),
				v -> v.isAlive() && landowner(v))) {
				greet(level, owner, day);
			}
		}
	}

	/** {@code owner} speaks to each player who has come up to him today and not yet heard him: whether he has work, and what he sells. */
	private static void greet(ServerLevel level, Villager owner, long day) {
		Faction f = settlement(level.getServer(), owner);
		if (f == null || Quests.listening(owner)) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || player.distanceToSqr(owner) > GREET_RANGE * GREET_RANGE || !owner.hasLineOfSight(player)
				|| GREETED.getOrDefault(player.getUUID(), -1L) == day) {
				continue;
			}
			int rep = Reputation.get(player, f.id());
			if (rep <= Reputation.HOSTILE) {
				continue;
			}
			GREETED.put(player.getUUID(), day);
			boolean work = Quests.hasWork(level, owner, rep);
			boolean wine = kitchen();
			Component coin = Component.translatable(Currencies.of(level.getServer(), f).key());
			Component line = work ? Component.translatable(wine ? "villa.jaymoskingdoms.greet.work_wine" : "villa.jaymoskingdoms.greet.work_goods", coin)
				: Component.translatable(wine ? "villa.jaymoskingdoms.greet.idle_wine" : "villa.jaymoskingdoms.greet.idle_goods");
			Speech.tell(level, owner, player, line, Speech.GOLD);
			owner.getLookControl().setLookAt(player);
		}
	}
}
