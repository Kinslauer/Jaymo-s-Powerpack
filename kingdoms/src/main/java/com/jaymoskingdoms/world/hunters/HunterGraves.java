package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.Blueprint;
import com.jaymoskingdoms.Buildings;
import com.jaymoskingdoms.CampBuildings;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Graves;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Outliers;
import com.jaymoskingdoms.OutlyingDesigns;
import com.jaymoskingdoms.Raids;
import com.jaymoskingdoms.Roads;
import com.jaymoskingdoms.VillageStyles;
import com.jaymoskingdoms.world.hunters.HunterLodges.Lodge;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Hunters' graves and the lost lodges (RPG classes, patch 2, row W12): two small places out in the land, raised as Hunter's
 * Road's places are ({@link HunterPlaces}: one near a player now and then, {@link Outliers}' rising, remembered in its sites),
 * each with its reason, said in the log when it is made:
 * <ul>
 * <li><b>A hunter's grave</b>: a grave mound beside a road with a marker at its head, and the hunter's chest sunk at its foot.
 * Why: a hunter who fell on the road was buried where they fell, with their gear, by whoever came after.</li>
 * <li><b>A lost lodge hall</b>: the broken stone and timber hall of one of the old lodges ({@link HunterLodges}), out in the
 * wild, its roof fallen in, its chests left. Why: the lodges are gone, and their halls stood far from towns.</li>
 * </ul>
 * Their chests hold hunter gear (a lodge's journeyman piece, a hunter's coat, now and then a named hunter's blade), lodge
 * manuals, glyph stones and silver steel, and a lost lodge's sometimes its medallion ({@link #fill}); Jaymo's Powers' things
 * only when Powers is here.
 */
public final class HunterGraves {
	/** A grave: the chance when a road is found, how far off the road it lies, and the tries along a road. */
	static final float GRAVE_CHANCE = 0.5F;
	static final int GRAVE_BESIDE = 5, GRAVE_TRIES = 6;
	/** A lost lodge: the chance when the wild ground is found, no settlement's seat this near, and no other lodge this near (blocks). */
	static final float LODGE_CHANCE = 0.35F;
	static final int LODGE_CLEAR = 180;
	static final double LODGE_APART = 900.0;
	/** A lost lodge's walls: the share of their blocks still standing above the first course. */
	static final float WALL_LEFT = 0.6F;
	/** The chests: a manual's chance (a grave's, a hall's), a deep glyph stone's chance, a named blade's chance. */
	static final float GRAVE_MANUAL = 0.45F, HALL_MANUAL = 0.9F, DEEP_STONE = 0.2F, NAMED_BLADE = 0.08F;
	/** A lost lodge's chest: the chance its lodge's medallion is in it (the only place a medallion is found). */
	static final float HALL_MEDALLION = 0.25F;
	/** The grave chest and the hall's two chests, as offsets in their designs. */
	static final int[] GRAVE_CHEST = {1, 0, 4}, HALL_CHEST = {2, 1, 9}, HALL_CHEST_2 = {6, 1, 9};

	private HunterGraves() {
	}

	// ---- a hunter's grave ----------------------------------------------------------------------------------------------------------

	public static boolean grave(ServerLevel level, ServerPlayer player, RandomSource random) {
		if (random.nextFloat() >= GRAVE_CHANCE) {
			return false;
		}
		List<Roads.Road> roads = new ArrayList<>(Roads.network(level.getServer()).roads().stream().filter(r -> r.points().size() >= 2).toList());
		Collections.shuffle(roads, new java.util.Random(random.nextLong()));
		for (Roads.Road road : roads) {
			Roads.Line line = Roads.line(road);
			if (line.length() < 60.0) {
				continue;
			}
			for (int t = 0; t < GRAVE_TRIES; t++) {
				double s = 20.0 + random.nextDouble() * (line.length() - 40.0);
				Vec3 mid = line.at(s), next = line.at(s + 6.0);
				if (Math.hypot(mid.x - player.getX(), mid.z - player.getZ()) > Outliers.VILLAGE_REACH || !Loaded.made(level, BlockPos.containing(mid))) {
					continue;
				}
				double dx = next.x - mid.x, dz = next.z - mid.z, len = Math.max(1.0, Math.hypot(dx, dz));
				int side = random.nextBoolean() ? 1 : -1;
				BlockPos at = BlockPos.containing(mid.x - dz / len * GRAVE_BESIDE * side, mid.y, mid.z + dx / len * GRAVE_BESIDE * side);
				Direction facing = Direction.getApproximateNearest(mid.x - at.getX(), 0, mid.z - at.getZ());
				// (the grave runs five deep away from the road: its middle is two back from the marker)
				if (!Outliers.free(level, at, Outliers.Kind.HUNTER_GRAVE) || !Outliers.flat(level, at.relative(facing.getOpposite(), 2), 2, 1)) {
					continue;
				}
				CampBuildings.Placer placer = Outliers.stamp(level, graveDesign(), at, facing);
				if (level.getBlockEntity(placer.at(GRAVE_CHEST[0], GRAVE_CHEST[1], GRAVE_CHEST[2])) instanceof ChestBlockEntity chest) {
					fill(chest, random, false, Lodge.values()[random.nextInt(Lodge.values().length)]);
				}
				Outliers.mark(level, at, Outliers.Kind.HUNTER_GRAVE, road.a());
				JaymosKingdoms.LOGGER.info("A hunter's grave lies at {} beside a road: a hunter fell on the road and was buried where they fell, with their gear", at);
				return true;
			}
		}
		return false;
	}

	/** The grave (3 wide, 5 deep): a mound with a marker at its head, coarse earth round it, the chest sunk at its foot. */
	static Blueprint graveDesign() {
		Buildings.Sketch s = new Buildings.Sketch("hunter_grave", 3, 5, 3);
		BlockState air = OutlyingDesigns.b(Blocks.AIR);
		for (int x = 0; x < 3; x++) {
			for (int z = 0; z < 5; z++) {
				s.set(x, 0, z, OutlyingDesigns.b((x + z) % 2 == 0 ? Blocks.COARSE_DIRT : Blocks.PODZOL));
				s.set(x, 1, z, air);
				s.set(x, 2, z, air);
			}
		}
		// the marker: a mossy post at the head, a candle on it; the mound before it
		s.set(1, 1, 0, OutlyingDesigns.b(Blocks.MOSSY_COBBLESTONE_WALL));
		s.set(1, 2, 0, OutlyingDesigns.b(Blocks.CANDLE));
		BlockState mound = Graves.GRAVE != null ? Graves.GRAVE.defaultBlockState() : OutlyingDesigns.b(Blocks.ROOTED_DIRT);
		s.set(1, 1, 1, mound);
		s.set(1, 1, 2, mound);
		s.set(0, 1, 3, OutlyingDesigns.b(Blocks.FERN));
		s.set(GRAVE_CHEST[0], GRAVE_CHEST[1], GRAVE_CHEST[2], OutlyingDesigns.b(Blocks.CHEST));
		return s.done();
	}

	// ---- a lost lodge's hall --------------------------------------------------------------------------------------------------------

	public static boolean lodge(ServerLevel level, ServerPlayer player, RandomSource random) {
		if (random.nextFloat() >= LODGE_CHANCE) {
			return false;
		}
		BlockPos at = VillageStyles.ring(player, random);
		if (!Loaded.made(level, at) || !VillageStyles.has(VillageStyles.biome(level, at), "forest", "taiga", "grove", "hills", "meadow", "windswept")
			|| Outliers.near(level, at, Outliers.Kind.LOST_LODGE, LODGE_APART) > 0 || !Outliers.free(level, at, Outliers.Kind.LOST_LODGE)) {
			return false;
		}
		for (Faction f : Factions.all(level.getServer())) {
			if (!f.fallen() && Raids.horizontal(f.seat(), at) < (double) LODGE_CLEAR * LODGE_CLEAR) {
				return false;
			}
		}
		Direction facing = Direction.Plane.HORIZONTAL.getRandomDirection(random);
		if (!Outliers.flat(level, at.relative(facing.getOpposite(), 5), 5, 3)) {
			return false;
		}
		Lodge lodge = Lodge.values()[random.nextInt(Lodge.values().length)];
		CampBuildings.Placer placer = Outliers.stamp(level, hallDesign(random), at, facing);
		for (int[] c : new int[][] {HALL_CHEST, HALL_CHEST_2}) {
			if (level.getBlockEntity(placer.at(c[0], c[1], c[2])) instanceof ChestBlockEntity chest) {
				fill(chest, random, true, lodge);
			}
		}
		Outliers.mark(level, at, Outliers.Kind.LOST_LODGE, -1);
		JaymosKingdoms.LOGGER.info("A lost lodge hall stands at {}: the {} lodge built it far from the towns, and left it when the lodges failed", at, lodge.id);
		return true;
	}

	/** The hall (9 wide, 11 deep): a stone floor, broken walls of stone and timber, its roof fallen, a cold hearth, two chests at the back. */
	static Blueprint hallDesign(RandomSource random) {
		Buildings.Sketch s = new Buildings.Sketch("lost_lodge", 9, 11, 6);
		BlockState air = OutlyingDesigns.b(Blocks.AIR);
		for (int x = 0; x < 9; x++) {
			for (int z = 0; z < 11; z++) {
				int r = random.nextInt(4);
				s.set(x, 0, z, OutlyingDesigns.b(r == 0 ? Blocks.MOSSY_STONE_BRICKS : r == 1 ? Blocks.CRACKED_STONE_BRICKS : Blocks.STONE_BRICKS));
				boolean edge = x == 0 || x == 8 || z == 0 || z == 10;
				boolean corner = (x == 0 || x == 8) && (z == 0 || z == 10);
				boolean door = z == 0 && (x == 3 || x == 4 || x == 5);
				for (int y = 1; y <= 4; y++) {
					BlockState put = air;
					if (corner) {
						put = y <= 3 || random.nextFloat() < WALL_LEFT ? OutlyingDesigns.b(Blocks.STRIPPED_SPRUCE_LOG) : air;
					} else if (edge && !door) {
						boolean stands = y == 1 || random.nextFloat() < WALL_LEFT - 0.12F * (y - 1);
						put = !stands ? air : y <= 2 ? OutlyingDesigns.b(random.nextBoolean() ? Blocks.MOSSY_COBBLESTONE : Blocks.COBBLESTONE)
							: OutlyingDesigns.b(Blocks.SPRUCE_PLANKS);
					}
					s.set(x, y, z, put);
				}
			}
		}
		// what is left of the roof: a fallen beam or two across the floor, a beam still up at the back
		for (int x = 1; x < 8; x++) {
			if (random.nextFloat() < 0.7F) {
				s.set(x, 4, 9, OutlyingDesigns.b(Blocks.SPRUCE_SLAB));
			}
			if (random.nextFloat() < 0.4F) {
				s.set(x, 1, 5, OutlyingDesigns.b(Blocks.STRIPPED_SPRUCE_LOG));
			}
		}
		// the cold hearth, a weapon rack's bare posts, the chests at the back
		s.set(4, 1, 7, OutlyingDesigns.b(Blocks.CAMPFIRE).setValue(net.minecraft.world.level.block.CampfireBlock.LIT, false));
		s.set(1, 1, 3, OutlyingDesigns.b(Blocks.SPRUCE_FENCE));
		s.set(1, 2, 3, OutlyingDesigns.b(Blocks.SPRUCE_FENCE));
		s.set(7, 1, 3, OutlyingDesigns.b(Blocks.COBWEB));
		s.set(4, 1, 9, OutlyingDesigns.b(Blocks.LECTERN));
		s.set(HALL_CHEST[0], HALL_CHEST[1], HALL_CHEST[2], OutlyingDesigns.b(Blocks.CHEST));
		s.set(HALL_CHEST_2[0], HALL_CHEST_2[1], HALL_CHEST_2[2], OutlyingDesigns.b(Blocks.CHEST));
		return s.done();
	}

	// ---- the chests ------------------------------------------------------------------------------------------------------------------

	/** What a fallen hunter of {@code lodge}, or that lost lodge, left: hunter gear, the lodge's manual, glyph stones, silver steel. */
	static void fill(Container chest, RandomSource random, boolean hall, Lodge lodge) {
		List<ItemStack> in = new ArrayList<>();
		if (random.nextFloat() < (hall ? HALL_MANUAL : GRAVE_MANUAL) && HunterLodges.MANUALS[0] != null) {
			in.add(new ItemStack(HunterLodges.MANUALS[lodge.ordinal()]));
		}
		if (hall && HunterLodges.MEDALLIONS[0] != null && random.nextFloat() < HALL_MEDALLION) {
			in.add(new ItemStack(HunterLodges.MEDALLIONS[lodge.ordinal()]));
		}
		if (LodgeArmour.ITEMS[0][0][0] != null) {
			in.add(new ItemStack(LodgeArmour.ITEMS[lodge.ordinal()][LodgeArmour.Grade.JOURNEYMAN.ordinal()][random.nextInt(4)]));
		}
		if (GlyphStones.STONES[0][0] != null) {
			int stones = 1 + random.nextInt(hall ? 3 : 2);
			for (int i = 0; i < stones; i++) {
				in.add(new ItemStack(GlyphStones.STONES[random.nextFloat() < DEEP_STONE ? 1 : 0][random.nextInt(GlyphStones.NAMES.size())]));
			}
		}
		Item silver = powers("silver_steel_ingot"), nugget = powers("silver_steel_nugget");
		if (silver != null && random.nextBoolean()) {
			in.add(new ItemStack(silver, 1 + random.nextInt(hall ? 3 : 2)));
		} else if (nugget != null) {
			in.add(new ItemStack(nugget, 3 + random.nextInt(6)));
		}
		if (!hall && HunterKit.COAT != null && random.nextFloat() < 0.3F) {
			in.add(new ItemStack(HunterKit.COAT));
		}
		if (random.nextFloat() < NAMED_BLADE) {
			Item blade = BuiltInRegistries.ITEM.getOptional(Identifier.parse(HunterBlades.NAMED.get(random.nextInt(HunterBlades.NAMED.size())))).orElse(null);
			if (blade != null) {
				in.add(new ItemStack(blade));
			}
		}
		in.add(new ItemStack(Items.BONE, 1 + random.nextInt(3)));
		if (hall) {
			in.add(new ItemStack(Items.BOOK, 1 + random.nextInt(2)));
			in.add(new ItemStack(Items.ARROW, 4 + random.nextInt(9)));
		}
		List<Integer> slots = new ArrayList<>();
		for (int i = 0; i < chest.getContainerSize(); i++) {
			slots.add(i);
		}
		Collections.shuffle(slots, new java.util.Random(random.nextLong()));
		for (int i = 0; i < in.size() && i < slots.size(); i++) {
			chest.setItem(slots.get(i), in.get(i));
		}
		chest.setChanged();
	}

	private static @org.jspecify.annotations.Nullable Item powers(String path) {
		return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("jaymospowers", path)).orElse(null);
	}
}
