package com.jaymoskingdoms.world.hunters;

import static com.jaymoskingdoms.OutlyingDesigns.b;

import com.jaymoskingdoms.Blueprint;
import com.jaymoskingdoms.Buildings;
import com.jaymoskingdoms.OutlyingDesigns;
import com.jaymoskingdoms.Palette;
import com.jaymoskingdoms.StyleBuildings.House;
import com.jaymoskingdoms.StyleBuildings.Roof;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;

/**
 * The drawings of Hunter's Road's places ({@link HunterPlaces}, {@link GuildHall}), all original and in the same plain
 * materials as the outlying buildings. Each faces north (front on z = 0) like every {@link Blueprint}.
 */
public final class HunterDesigns {
	/** In the alchemist's house: the chest that holds his journal, and the lectern beside it (offsets in {@link #alchemistHouse}). */
	static final int[] JOURNAL_CHEST = {1, 1, 5}, LECTERN = {3, 1, 5};
	/** In a mine's mouth: how deep it reaches (the tunnel is dug on from here), and where the tunnel starts across its width. */
	static final int MINE_DEPTH = 6, MINE_WIDTH = 7;
	/** In the guild hall: its size, and where the guildmaster stands. */
	static final int GUILD_W = 11, GUILD_D = 9, GUILD_WALL = 4;

	private HunterDesigns() {
	}

	/**
	 * The expelled alchemist's house (7 x 7): timber, a brewing stand by the door, a cauldron, a barrel, shelves of books at the
	 * back, a lectern and a chest (his journal), a chimney. A scholar's, not a hermit's: more books than beds.
	 */
	static Blueprint alchemistHouse() {
		return new House("hunter_alchemist_house", 7, 7, 3).roof(Roof.GABLE).chimney().fit((s, floor, front, back, w) -> {
			s.set(w - 2, floor + 1, front + 1, b(Blocks.BREWING_STAND));
			s.set(1, floor + 1, front + 1, b(Blocks.CAULDRON));
			s.set(JOURNAL_CHEST[0], floor + 1, back - 1, b(Blocks.CHEST));
			s.set(LECTERN[0], floor + 1, back - 1, b(Blocks.LECTERN));
			s.set(w - 2, floor + 1, back - 1, b(Blocks.BOOKSHELF));
			s.set(w - 2, floor + 2, back - 1, b(Blocks.BOOKSHELF));
			s.set(w - 2, floor + 1, back - 2, b(Blocks.BOOKSHELF));
			s.set(w - 2, floor + 1, front + 3, b(Blocks.BARREL));
		}).build(OutlyingDesigns.timber());
	}

	/**
	 * A mine's mouth ({@value #MINE_WIDTH} wide, {@value #MINE_DEPTH} deep, 5 high): a timber portal in a stone-brick face, a lantern
	 * inside, ore cart rails laid down the floor. The tunnel is dug on from its back ({@link HunterPlaces#mine}).
	 */
	static Blueprint mineMouth() {
		Buildings.Sketch s = new Buildings.Sketch("hunter_mine_mouth", MINE_WIDTH, MINE_DEPTH, 6);
		for (int x = 0; x < MINE_WIDTH; x++) {
			for (int z = 0; z < MINE_DEPTH; z++) {
				s.set(x, 0, z, b(Blocks.COBBLESTONE));
				boolean inside = x >= 2 && x <= 4 && z >= 1;
				if (inside) {
					s.set(x, 1, z, b(Blocks.AIR));
					s.set(x, 2, z, b(Blocks.AIR));
					s.set(x, 3, z, b(Blocks.AIR));
				} else if (z >= 1 || x == 0 || x == MINE_WIDTH - 1) {
					for (int y = 1; y <= 4; y++) {
						s.set(x, y, z, b(Blocks.STONE_BRICKS));
					}
				}
				if (z >= 1 && z < MINE_DEPTH && x >= 1 && x <= 5) {
					s.set(x, 4, z, b(Blocks.STONE_BRICKS));
				}
			}
		}
		for (int y = 1; y <= 3; y++) {
			s.set(1, y, 0, b(Blocks.OAK_LOG));
			s.set(5, y, 0, b(Blocks.OAK_LOG));
		}
		for (int x = 1; x <= 5; x++) {
			s.set(x, 4, 0, b(Blocks.OAK_PLANKS));
		}
		s.set(3, 3, 2, Buildings.Sketch.hanging(Blocks.LANTERN));
		s.set(3, 0, 1, b(Blocks.GRAVEL));
		return s.done();
	}

	/**
	 * A hunter who went too far, camped: a bedroll of hay and a fire pit, a cauldron of something that should not be brewed, barrels,
	 * and a fence of stakes with what was caught hung from them (9 x 8). The lair of a changed hunter ({@link ChangedHunters}).
	 */
	static Blueprint camp() {
		Buildings.Sketch s = new Buildings.Sketch("hunter_camp", 9, 8, 4);
		for (int x = 0; x < 9; x++) {
			for (int z = 0; z < 8; z++) {
				s.set(x, 0, z, b(Blocks.COARSE_DIRT));
				if ((x == 0 || x == 8 || z == 7) && (x + z) % 2 == 0) {
					s.set(x, 1, z, b(Blocks.OAK_FENCE));
					s.set(x, 2, z, b(Blocks.OAK_FENCE));
				}
			}
		}
		s.set(4, 1, 3, b(Blocks.CAMPFIRE));
		s.set(2, 1, 5, b(Blocks.CAULDRON));
		s.set(6, 1, 5, b(Blocks.BARREL));
		s.set(6, 1, 4, b(Blocks.BARREL));
		s.set(2, 1, 2, b(Blocks.HAY_BLOCK));
		s.set(3, 1, 2, b(Blocks.HAY_BLOCK));
		s.set(6, 1, 1, b(Blocks.BONE_BLOCK));
		s.set(1, 1, 6, b(Blocks.COBWEB));
		return s.done();
	}

	/**
	 * The old hunters' guild hall (11 x 9, 4 high): a stone hall under a slab roof with a hearth, a long table, a lectern for the
	 * contracts, bookshelves and barrels, and lanterns. Its guildmaster stands at the middle.
	 */
	public static Blueprint guildHall(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch(GuildHall.ID, GUILD_W, GUILD_D, GUILD_WALL + 3);
		Palette p = k.p;
		for (int x = 0; x < GUILD_W; x++) {
			for (int z = 0; z < GUILD_D; z++) {
				boolean edge = x == 0 || x == GUILD_W - 1 || z == 0 || z == GUILD_D - 1;
				boolean corner = (x == 0 || x == GUILD_W - 1) && (z == 0 || z == GUILD_D - 1);
				s.set(x, 0, z, p.floor());
				if (edge) {
					for (int y = 1; y <= GUILD_WALL; y++) {
						s.set(x, y, z, corner ? p.log() : Buildings.Sketch.weathered(p, x, y, z, k.salt));
					}
				}
				s.set(x, GUILD_WALL + 1, z, edge ? p.wall() : p.slab());
			}
		}
		s.door(GUILD_W / 2, 1, 0, Direction.NORTH, k.door);
		// windows high up, either side of the door and down the sides
		for (int x : new int[] {2, GUILD_W - 3}) {
			s.set(x, 3, 0, b(Blocks.IRON_BARS));
		}
		for (int z : new int[] {3, 5}) {
			s.set(0, 3, z, b(Blocks.IRON_BARS));
			s.set(GUILD_W - 1, 3, z, b(Blocks.IRON_BARS));
		}
		// the long table down the middle, benches either side
		for (int x = 3; x <= GUILD_W - 4; x++) {
			s.set(x, 1, 4, p.woodSlab());
			s.set(x, 1, 3, Buildings.Sketch.facing(Blocks.OAK_STAIRS, Direction.SOUTH));
			s.set(x, 1, 5, Buildings.Sketch.facing(Blocks.OAK_STAIRS, Direction.NORTH));
		}
		// the hearth at the back, the contracts' lectern and the shelves
		s.set(GUILD_W / 2, 1, GUILD_D - 2, b(Blocks.FURNACE));
		s.set(GUILD_W / 2, 2, GUILD_D - 2, b(Blocks.CAMPFIRE).setValue(net.minecraft.world.level.block.CampfireBlock.LIT, false));
		s.set(2, 1, GUILD_D - 2, b(Blocks.LECTERN));
		for (int x = GUILD_W - 4; x <= GUILD_W - 2; x++) {
			s.set(x, 1, GUILD_D - 2, b(Blocks.BOOKSHELF));
			s.set(x, 2, GUILD_D - 2, b(Blocks.BOOKSHELF));
		}
		s.set(1, 1, 1, b(Blocks.BARREL));
		s.set(GUILD_W - 2, 1, 1, b(Blocks.BARREL));
		s.set(GUILD_W / 2, GUILD_WALL, 4, Buildings.Sketch.hanging(Blocks.LANTERN));
		s.set(GUILD_W / 2 - 1, 2, 0, Buildings.Sketch.facing(Blocks.WALL_TORCH, Direction.NORTH));
		s.set(GUILD_W / 2 + 1, 2, 0, Buildings.Sketch.facing(Blocks.WALL_TORCH, Direction.NORTH));
		return s.done();
	}
}
