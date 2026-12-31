package com.jaymoskingdoms;

import com.jaymoskingdoms.monsters.corpse.CorpseEaters;
import com.jaymoskingdoms.monsters.corpse.GraveGnawer;
import com.jaymoskingdoms.night.vampires.Lairs;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallSkullBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The catacombs: under about one in {@link #ONE_IN} of The Graveyard's graveyards and old chapels, one level of bone-lined
 * passages cut a few blocks under the ground, about 60 by 60 blocks, and a stair to it hidden near the graveyard.
 * <p>
 * <b>Which places.</b> The Graveyard (ids {@value #GRAVEYARD}:*, folded into Kingdoms under {@code graveyard/}) is reached by structure id only: its
 * graveyards and chapels are the structures of that mod whose id has {@code graveyard} or {@code chapel} in it ({@link #places}),
 * and the pack's own old chapel, Jaymo's Powers' Darkened Chapel ({@code jaymospowers:darkened_chapel}). The ids of The Graveyard's
 * structures are not read from its files here, so the match is by those words; a structure it ships with neither word in
 * its id is not seen. Which of them have catacombs is decided by where the
 * structure starts and the world's seed ({@link #chosen}), so it is the same after a restart.
 * <p>
 * <b>When.</b> As land is loaded round a player, each such start in it that is one of the chosen is dug, once, when all the land
 * of its box is made and loaded. Each is written down ({@link #DUG}, with a flag for one that was looked at and found the
 * ground would not take it: no more is tried there).
 * <p>
 * <b>The level.</b> {@link #CELLS} by {@link #CELLS} cells of {@link MazeGen}'s perfect maze, a cell {@link #CELL} blocks across
 * and the walls between them {@link #WALL} thick, so the passages are three wide and three high, in the walls niches
 * two high holding bones (bone blocks, skulls, unlit candles, now and then a chest). A few dead ends are side vaults, shut with
 * cracked bricks and a chest inside. At the middle is the ossuary, a round room walled in bone blocks and skulls, with a chest on a
 * dais and an empty hook hung from the roof. The walls are stone bricks, mossy and cracked ones, deepslate and cobbled deepslate.
 * No light is set anywhere, and the candles are not lit.
 * <p>
 * <b>The way in.</b> A stair in the first cell winds down {@link #DROP} blocks round a pillar, from a hatch (a trapdoor, or a mossy
 * slab like a broken grave slab) in the ground a few blocks outside the structure, with a ladder up the last part of it.
 * <p>
 * <b>Who haunts it.</b> A few grave-gnawers with their leader, and The Graveyard's ghouls ({@code graveyard:ghoul}), are put in
 * when it is dug; and while a player is in it a few more come now and then ({@link #haunt}).
 * Their finds are {@code chests/catacomb_niche}, {@code catacomb_vault} and {@code catacomb_ossuary}, with an old weapon or a
 * bauble from Jaymo's Powers (when it is loaded) added to the last two ({@link #register}).
 */
public final class Catacombs {
	// ---- tuning ----
	/** About one graveyard or chapel in this many has catacombs. */
	static final int ONE_IN = 3;
	/** The maze: cells a side, blocks across a cell (the passage's width), blocks of wall between cells, blocks along a side of the box. */
	static final int CELLS = 12, CELL = 3, WALL = 2;
	static final int SIZE = (CELLS + 1) * WALL + CELLS * CELL;
	/** The ossuary's heart: first cell and cells across (a round room of this many cells, the maze round it). */
	static final int HEART_AT = 4, HEART_SIZE = 4;
	/** How far under the hatch the maze's floor lies, and the passages' height. */
	static final int DROP = 11, HIGH = 3;
	/** The ossuary's roof over its floor, and its radius. */
	static final int OSSUARY_HIGH = 5;
	static final double OSSUARY_RADIUS = 8.6;
	/** How often (ticks) the land round each player is looked at for graveyards, and how far (chunks). */
	static final int LOOK_EVERY = 100, LOOK_CHUNKS = 4;
	/** How far outside the structure's box the hatch is put (blocks). */
	static final int OUTSIDE = 4;
	/** The share of the box that may be air already, and the lowest the floor may be over the world's bottom. */
	static final float AIR_ALLOWED = 0.2F;
	static final int MIN_ABOVE_BOTTOM = 4;
	/** The ground over the passages' ceiling must be at least this thick, sampled this far apart (blocks). */
	static final int COVER = 3, SAMPLE = 4;
	/** Side vaults at most, chance a wall spot with a passage beside it has a niche, and that one of the niches holds a chest. */
	static final int VAULTS = 4;
	static final float NICHE = 0.10F, NICHE_CHEST = 0.08F;
	/** Who is put in when it is dug: gnawers in the passages, in the ossuary, and ghouls (when there are any). */
	static final int GNAWERS = 5, OSSUARY_GNAWERS = 2, GHOULS = 3;
	/** While a player is in it: how often (ticks) one more may come, how many of its dwellers there may be about, how near and far from the player. */
	static final int HAUNT_EVERY = 300, HAUNT_CAP = 8, HAUNT_NEAR = 10, HAUNT_FAR = 28;
	/** The chance a haunting newcomer is the leader, and (with ghouls) a ghoul. */
	static final float LEADER = 0.12F, GHOUL = 0.3F;
	/** Chance of an old weapon and of a bauble added to each kind of chest. */
	static final float WEAPON_VAULT = 0.25F, WEAPON_NICHE = 0.05F, BAUBLE_VAULT = 0.08F, BAUBLE_OSSUARY = 0.14F;

	public static final String GRAVEYARD = "graveyard";
	static final Identifier GHOUL_ID = Identifier.fromNamespaceAndPath(GRAVEYARD, "ghoul");
	/** The pack's own old chapel (Jaymo's Powers). */
	static final Identifier DARKENED_CHAPEL = Identifier.fromNamespaceAndPath("jaymospowers", "darkened_chapel");

	static final ResourceKey<LootTable> NICHE_LOOT = loot("catacomb_niche"), VAULT_LOOT = loot("catacomb_vault"), OSSUARY_LOOT = loot("catacomb_ossuary");
	/** The old weapons (Jaymo's Powers' Armory: plain things of bone, stone and iron) and the baubles that may turn up. */
	static final List<String> WEAPONS = List.of("bone_knife", "primitive_knife", "stone_cudgel", "hand_axe", "iron_quarterstaff");
	static final List<String> BAUBLES = List.of("heartstone_amulet", "rabbit_foot_charm", "brawlers_belt", "delvers_ring");

	/** The cells' corners, clockwise from the north-west, of the 3 by 3 the stair winds round (the middle one is its pillar). */
	private static final int[][] RING = {{0, 0}, {1, 0}, {2, 0}, {2, 1}, {2, 2}, {1, 2}, {0, 2}, {0, 1}};

	/** One graveyard's catacombs: its start chunk, the box's lowest corner at floor level, and whether they were made (false: the ground would not take them). */
	public record Dug(long key, BlockPos origin, boolean made) {
		static final Codec<Dug> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("key").forGetter(Dug::key),
				BlockPos.CODEC.fieldOf("origin").forGetter(Dug::origin),
				Codec.BOOL.fieldOf("made").forGetter(Dug::made))
			.apply(i, Dug::new));
	}

	static final AttachmentType<List<Dug>> DUG = AttachmentRegistry.create(JaymosKingdoms.id("catacombs"), b -> b.persistent(Dug.CODEC.listOf()));

	private Catacombs() {
	}

	private static ResourceKey<LootTable> loot(String name) {
		return ResourceKey.create(Registries.LOOT_TABLE, JaymosKingdoms.id("chests/" + name));
	}

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.dimension() != Level.OVERWORLD) {
				return;
			}
			long time = level.getGameTime();
			if (time % LOOK_EVERY == 0L) {
				look(level);
			}
			if (time % HAUNT_EVERY == 0L && level.getDifficulty() != Difficulty.PEACEFUL) {
				haunt(level);
			}
		});
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			ResourceKey<LootTable> key = table.unwrapKey().orElse(null);
			if (key == null) {
				return;
			}
			RandomSource random = context.getRandom();
			boolean niche = key.equals(NICHE_LOOT), vault = key.equals(VAULT_LOOT), ossuary = key.equals(OSSUARY_LOOT);
			if (!niche && !vault && !ossuary) {
				return;
			}
			if (random.nextFloat() < (niche ? WEAPON_NICHE : WEAPON_VAULT)) {
				ItemStack weapon = Spoils.powers(WEAPONS.get(random.nextInt(WEAPONS.size())));
				if (!weapon.isEmpty()) {
					weapon.setDamageValue((int)(weapon.getMaxDamage() * (0.3F + random.nextFloat() * 0.5F)));
					drops.add(weapon);
				}
			}
			if (random.nextFloat() < (vault ? BAUBLE_VAULT : ossuary ? BAUBLE_OSSUARY : 0.0F)) {
				ItemStack bauble = Spoils.powers(BAUBLES.get(random.nextInt(BAUBLES.size())));
				if (!bauble.isEmpty()) {
					drops.add(bauble);
				}
			}
		});
	}

	// ---- finding the graveyards ------------------------------------------------------------------------------------------

	/** Whether the structure with this id is a graveyard or an old chapel: The Graveyard's by the words in its id, and the Darkened Chapel. */
	public static boolean places(@Nullable Identifier id) {
		if (id == null) {
			return false;
		}
		if (id.equals(DARKENED_CHAPEL)) {
			return true;
		}
		return GRAVEYARD.equals(id.getNamespace()) && (id.getPath().contains("graveyard") || id.getPath().contains("chapel"));
	}

	/** Whether the graveyard starting in the chunk {@code key} has catacombs: one in {@link #ONE_IN}, by where it is and the seed. */
	static boolean chosen(ServerLevel level, long key) {
		long z = (level.getSeed() ^ key * 0xD1B54A32D192ED03L) + 0x9E3779B97F4A7C15L;
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		z ^= z >>> 31;
		return Long.remainderUnsigned(z, ONE_IN) == 0L;
	}

	private static void look(ServerLevel level) {
		List<Dug> dug = new ArrayList<>(level.getAttachedOrElse(DUG, List.<Dug>of()));
		Set<Long> known = new HashSet<>();
		for (Dug d : dug) {
			known.add(d.key());
		}
		var structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		Set<Long> seen = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			int px = player.blockPosition().getX() >> 4, pz = player.blockPosition().getZ() >> 4;
			for (int cx = px - LOOK_CHUNKS; cx <= px + LOOK_CHUNKS; cx++) {
				for (int cz = pz - LOOK_CHUNKS; cz <= pz + LOOK_CHUNKS; cz++) {
					for (StructureStart start : Loaded.startsForStructure(level, cx, cz, (Structure s) -> places(structures.getKey(s)))) {
						long key = start.getChunkPos().pack();
						if (!seen.add(key) || known.contains(key) || !chosen(level, key)) {
							continue;
						}
						Dug made = dig(level, start, key);
						if (made != null) {
							dug.add(made);
							known.add(key);
							level.setAttached(DUG, List.copyOf(dug));
							// (one a look: it is a lot of blocks)
							return;
						}
					}
				}
			}
		}
	}

	// ---- the grid ----------------------------------------------------------------------------------------------------------

	/** The first block of grid line {@code gi} (even: a wall, odd: a cell). */
	static int start(int gi) {
		return gi / 2 * (WALL + CELL) + (gi % 2 == 1 ? WALL : 0);
	}

	private static int span(int gi) {
		return gi % 2 == 0 ? WALL : CELL;
	}

	/** The grid line each block of a side lies in. */
	private static int[] lines() {
		int[] out = new int[SIZE];
		for (int gi = 0; gi <= 2 * CELLS; gi++) {
			for (int b = 0; b < span(gi); b++) {
				out[start(gi) + b] = gi;
			}
		}
		return out;
	}

	private static long seed(ServerLevel level, long key) {
		return level.getSeed() ^ Long.rotateLeft(key, 17) ^ 0x6361746163L;
	}

	// ---- digging ---------------------------------------------------------------------------------------------------------

	/** The catacombs of {@code start}, dug; their record, or null if the land is not all loaded yet (try again later). */
	private static @Nullable Dug dig(ServerLevel level, StructureStart start, long key) {
		BoundingBox box = start.getBoundingBox();
		BlockPos middle = box.getCenter();
		int ox = middle.getX() - SIZE / 2, oz = middle.getZ() - SIZE / 2;
		if (!Loaded.made(level, ox - 2, oz - 2, ox + SIZE + 1, oz + SIZE + 1)) {
			return null;
		}
		RandomSource random = RandomSource.create(seed(level, key));
		int[] line = lines();
		List<Direction> sides = new ArrayList<>(Direction.Plane.HORIZONTAL.stream().toList());
		Collections.shuffle(sides, new java.util.Random(random.nextLong()));
		for (Direction side : sides) {
			// the hatch goes a few blocks outside the structure's box, on this side, clamped inside the catacombs' box
			int hx = side.getAxis() == Direction.Axis.X ? (side.getStepX() > 0 ? box.maxX() + OUTSIDE : box.minX() - OUTSIDE) : middle.getX();
			int hz = side.getAxis() == Direction.Axis.Z ? (side.getStepZ() > 0 ? box.maxZ() + OUTSIDE : box.minZ() - OUTSIDE) : middle.getZ();
			int rcx = cellOf(hx - ox, line), rcz = cellOf(hz - oz, line);
			if (rcx >= HEART_AT - 1 && rcx <= HEART_AT + HEART_SIZE && rcz >= HEART_AT - 1 && rcz <= HEART_AT + HEART_SIZE) {
				continue;
			}
			Dug made = tryRoot(level, key, ox, oz, rcx, rcz, random, line);
			if (made != null) {
				return made;
			}
		}
		JaymosKingdoms.LOGGER.info("Catacombs: the ground at {} will not take them", middle);
		return new Dug(key, new BlockPos(ox, level.getMinY(), oz), false);
	}

	private static int cellOf(int offset, int[] line) {
		int b = Math.max(0, Math.min(SIZE - 1, offset));
		return Math.max(0, Math.min(CELLS - 1, (line[b] - 1) / 2));
	}

	/** The catacombs with the stair in cell ({@code rcx}, {@code rcz}); null if the ground there won't take them. */
	private static @Nullable Dug tryRoot(ServerLevel level, long key, int ox, int oz, int rcx, int rcz, RandomSource random, int[] line) {
		boolean[][] open = MazeGen.layout(CELLS, new MazeGen.Room(HEART_AT, HEART_AT, HEART_SIZE), null, seed(level, key), rcx, rcz);
		// the stair's cell and where its ring stands
		int rx0 = ox + start(2 * rcx + 1), rz0 = oz + start(2 * rcz + 1);
		Direction door = null;
		for (Direction d : Direction.Plane.HORIZONTAL.shuffledCopy(random)) {
			if (open[2 * rcx + 1 + d.getStepX()][2 * rcz + 1 + d.getStepZ()]) {
				door = d;
				break;
			}
		}
		if (door == null) {
			return null;
		}
		// the ring: its last step is a corner on the door's side (so you step off it into the passage), its first the next mid-edge
		int corner = switch (door) {
			case EAST -> 2;
			case SOUTH -> 4;
			case WEST -> 6;
			default -> 0;
		};
		int[][] ring = new int[8][];
		for (int k = 0; k < 8; k++) {
			ring[k] = RING[(corner + 1 + k) % 8];
		}
		int hatchX = rx0 + ring[0][0], hatchZ = rz0 + ring[0][1];
		BlockPos top = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(hatchX, 0, hatchZ));
		int g = VillageStyles.groundY(level, hatchX, hatchZ);
		if (!level.getFluidState(top.below()).isEmpty() || !level.getFluidState(top).isEmpty() || !Lairs.natural(level.getBlockState(new BlockPos(hatchX, g, hatchZ)))) {
			return null;
		}
		for (int[] c : RING) {
			if (VillageStyles.groundY(level, rx0 + c[0], rz0 + c[1]) < g) {
				return null;
			}
		}
		int floor = g - DROP;
		BlockPos origin = new BlockPos(ox, floor, oz);
		if (!room(level, origin)) {
			return null;
		}
		Plan plan = new Plan(level, origin, open, line, rcx, rcz, rx0, rz0, ring, g, random);
		plan.lay();
		plan.populate();
		JaymosKingdoms.LOGGER.info("Catacombs dug at {} (stair at {})", origin, new BlockPos(hatchX, g, hatchZ));
		return new Dug(key, origin, true);
	}

	/**
	 * Whether the ground will take the level: above the world's bottom, the cover over it thick enough everywhere it is
	 * sampled, and natural, dry and mostly solid all through the box.
	 */
	private static boolean room(ServerLevel level, BlockPos o) {
		if (o.getY() - 1 <= level.getMinY() + MIN_ABOVE_BOTTOM) {
			return false;
		}
		int top = o.getY() + HIGH + 1 + COVER;
		for (int x = 0; x < SIZE; x += SAMPLE) {
			for (int z = 0; z < SIZE; z += SAMPLE) {
				if (VillageStyles.groundY(level, o.getX() + x, o.getZ() + z) < top + 2) {
					return false;
				}
			}
		}
		int air = 0, all = 0;
		for (BlockPos p : BlockPos.betweenClosed(o.offset(0, -1, 0), o.offset(SIZE - 1, OSSUARY_HIGH + 2, SIZE - 1))) {
			BlockState s = level.getBlockState(p);
			all++;
			if (!s.getFluidState().isEmpty()) {
				return false;
			}
			if (s.isAir()) {
				air++;
			} else if (!Lairs.natural(s)) {
				return false;
			}
		}
		return air <= all * AIR_ALLOWED;
	}

	// ---- laying it ---------------------------------------------------------------------------------------------------------

	/** The level's stone, mossy and cracked here and there (the same block at the same spot every time). */
	static BlockState stone(int x, int y, int z) {
		int r = Math.floorMod(x * 31 + z * 17 + y * 7, 14);
		return (r < 2 ? Blocks.MOSSY_STONE_BRICKS : r < 4 ? Blocks.CRACKED_STONE_BRICKS : r < 6 ? Blocks.COBBLED_DEEPSLATE : r < 7 ? Blocks.CRACKED_DEEPSLATE_BRICKS
			: Blocks.STONE_BRICKS).defaultBlockState();
	}

	/** The horizontal direction of the step ({@code dx}, {@code dz}). */
	private static Direction delta(int dx, int unused, int dz) {
		return Direction.getApproximateNearest((double)dx, 0.0, (double)dz);
	}

	private static int rotationFacing(Direction d) {
		return switch (d) {
			case SOUTH -> 0;
			case WEST -> 4;
			case NORTH -> 8;
			default -> 12;
		};
	}

	/** One level being laid. */
	private static final class Plan {
		final ServerLevel level;
		final BlockPos o;
		final boolean[][] grid;
		final int[] line;
		final int rcx, rcz, rx0, rz0, g, floor;
		final int[][] ring;
		final RandomSource random;
		/** Passable blocks ({@code [x][z]}, box coordinates), the cracked-brick plugs, and the heart's blocks. */
		final boolean[][] pass = new boolean[SIZE][SIZE];
		final boolean[][] plug = new boolean[SIZE][SIZE];
		final List<int[]> vaults = new ArrayList<>();
		final int hlo = start(2 * HEART_AT + 1), hhi = start(2 * (HEART_AT + HEART_SIZE - 1) + 1) + CELL - 1;

		Plan(ServerLevel level, BlockPos origin, boolean[][] grid, int[] line, int rcx, int rcz, int rx0, int rz0, int[][] ring, int g, RandomSource random) {
			this.level = level;
			this.o = origin;
			this.grid = grid;
			this.line = line;
			this.rcx = rcx;
			this.rcz = rcz;
			this.rx0 = rx0;
			this.rz0 = rz0;
			this.ring = ring;
			this.g = g;
			this.floor = origin.getY();
			this.random = random;
		}

		boolean heart(int x, int z) {
			return x >= hlo && x <= hhi && z >= hlo && z <= hhi;
		}

		BlockPos at(int x, int y, int z) {
			return new BlockPos(o.getX() + x, y, o.getZ() + z);
		}

		void set(BlockPos p, BlockState s) {
			level.setBlock(p, s, Block.UPDATE_CLIENTS);
		}

		/** Works out which blocks are passage: the maze's, the vaults shut, the heart round. */
		void plan() {
			// the side vaults: dead ends with a single way in, shut with cracked bricks
			List<int[]> dead = new ArrayList<>();
			for (int cx = 0; cx < CELLS; cx++) {
				for (int cz = 0; cz < CELLS; cz++) {
					boolean inHeart = cx >= HEART_AT && cx < HEART_AT + HEART_SIZE && cz >= HEART_AT && cz < HEART_AT + HEART_SIZE;
					if (inHeart || cx == rcx && cz == rcz || Math.abs(cx - rcx) + Math.abs(cz - rcz) < 2) {
						continue;
					}
					int ways = 0, wx = 0, wz = 0, dx = 0, dz = 0;
					for (Direction d : Direction.Plane.HORIZONTAL) {
						if (grid[2 * cx + 1 + d.getStepX()][2 * cz + 1 + d.getStepZ()]) {
							ways++;
							wx = 2 * cx + 1 + d.getStepX();
							wz = 2 * cz + 1 + d.getStepZ();
							dx = cx + d.getStepX();
							dz = cz + d.getStepZ();
						}
					}
					boolean toHeart = dx >= HEART_AT && dx < HEART_AT + HEART_SIZE && dz >= HEART_AT && dz < HEART_AT + HEART_SIZE;
					if (ways == 1 && !toHeart) {
						dead.add(new int[] {cx, cz, wx, wz});
					}
				}
			}
			Collections.shuffle(dead, new java.util.Random(random.nextLong()));
			for (int i = 0; i < Math.min(VAULTS, dead.size()); i++) {
				int[] v = dead.get(i);
				grid[v[2]][v[3]] = false;
				vaults.add(v);
				for (int x = start(v[2]); x < start(v[2]) + span(v[2]); x++) {
					for (int z = start(v[3]); z < start(v[3]) + span(v[3]); z++) {
						plug[x][z] = true;
					}
				}
			}
			for (int x = 0; x < SIZE; x++) {
				for (int z = 0; z < SIZE; z++) {
					int gx = line[x], gz = line[z];
					pass[x][z] = !(gx % 2 == 0 && gz % 2 == 0) && grid[gx][gz];
				}
			}
			// the heart: a round room, with a way through to wherever the maze's one door to it was
			double mid = (hlo + hhi) / 2.0;
			for (int x = hlo; x <= hhi; x++) {
				for (int z = hlo; z <= hhi; z++) {
					pass[x][z] = (x - mid) * (x - mid) + (z - mid) * (z - mid) <= OSSUARY_RADIUS * OSSUARY_RADIUS;
				}
			}
			for (int a = hlo; a <= hhi; a++) {
				if (grid[line[hlo - 1]][line[a]] && pass[hlo - 1][a]) {
					strip(true, a, -1, mid);
				}
				if (grid[line[hhi + 1]][line[a]] && pass[hhi + 1][a]) {
					strip(true, a, 1, mid);
				}
				if (grid[line[a]][line[hlo - 1]] && pass[a][hlo - 1]) {
					strip(false, a, -1, mid);
				}
				if (grid[line[a]][line[hhi + 1]] && pass[a][hhi + 1]) {
					strip(false, a, 1, mid);
				}
			}
		}

		/** Opens the way from the maze's door across the heart's square to the round room: along x ({@code alongX}) at row {@code a}, from the side {@code dir}. */
		void strip(boolean alongX, int a, int dir, double mid) {
			for (int t = 0; t <= (int)(mid - hlo) + 1; t++) {
				int x = alongX ? (dir < 0 ? hlo + t : hhi - t) : a, z = alongX ? a : (dir < 0 ? hlo + t : hhi - t);
				pass[x][z] = true;
			}
		}

		void lay() {
			plan();
			BlockState air = Blocks.AIR.defaultBlockState();
			double mid = (hlo + hhi) / 2.0;
			for (int x = 0; x < SIZE; x++) {
				for (int z = 0; z < SIZE; z++) {
					boolean inHeart = heart(x, z);
					int roof = inHeart && pass[x][z] ? OSSUARY_HIGH + 1 : HIGH + 1;
					int clear = inHeart && pass[x][z] ? OSSUARY_HIGH : HIGH;
					int r = Math.floorMod(x * 13 + z * 7, 9);
					set(at(x, floor, z), (r < 3 ? Blocks.COBBLED_DEEPSLATE : r < 5 ? Blocks.DEEPSLATE_BRICKS : r < 6 ? Blocks.CRACKED_DEEPSLATE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState());
					for (int y = 1; y <= clear; y++) {
						BlockState s;
						if (pass[x][z]) {
							s = air;
						} else if (inHeart) {
							s = Blocks.BONE_BLOCK.defaultBlockState();
						} else if (plug[x][z]) {
							s = Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
						} else {
							s = stone(x, y, z);
						}
						set(at(x, floor + y, z), s);
					}
					set(at(x, floor + roof, z), inHeart && !pass[x][z] ? Blocks.BONE_BLOCK.defaultBlockState() : stone(x, roof, z));
					// the rock the round room cuts above the box's usual roof is bone block in the corners of its square, bricks above
					if (inHeart && !pass[x][z]) {
						for (int y = HIGH + 1; y <= OSSUARY_HIGH + 1; y++) {
							set(at(x, floor + y, z), Blocks.BONE_BLOCK.defaultBlockState());
						}
					}
				}
			}
			niches();
			ossuary(mid);
			vaults();
			stair();
		}

		/** Niches in the walls, two high, a block deep, beside a passage. */
		void niches() {
			boolean[][] taken = new boolean[SIZE][SIZE];
			for (int x = 2; x < SIZE - 2; x++) {
				for (int z = 2; z < SIZE - 2; z++) {
					if (pass[x][z] || plug[x][z] || taken[x][z] || heart(x, z) || x >= rx0 - o.getX() - 2 && x <= rx0 - o.getX() + 4 && z >= rz0 - o.getZ() - 2 && z <= rz0 - o.getZ() + 4
						|| random.nextFloat() >= NICHE) {
						continue;
					}
					for (Direction d : Direction.Plane.HORIZONTAL) {
						int px = x + d.getStepX(), pz = z + d.getStepZ(), bx = x - d.getStepX(), bz = z - d.getStepZ();
						if (!pass[px][pz] || heart(px, pz) || pass[bx][bz] || plug[bx][bz] || taken[bx][bz]) {
							continue;
						}
						boolean crowded = false;
						for (int dx = -1; dx <= 1; dx++) {
							for (int dz = -1; dz <= 1; dz++) {
								crowded |= taken[x + dx][z + dz];
							}
						}
						if (crowded) {
							continue;
						}
						taken[x][z] = true;
						taken[bx][bz] = true;
						niche(x, z, d);
						break;
					}
				}
			}
		}

		/** One niche at wall block ({@code x}, {@code z}), open toward {@code toward}. */
		void niche(int x, int z, Direction toward) {
			BlockPos low = at(x, floor + 1, z), high = low.above();
			set(low, Blocks.AIR.defaultBlockState());
			set(high, Blocks.AIR.defaultBlockState());
			float roll = random.nextFloat();
			if (roll < NICHE_CHEST) {
				set(low, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, toward));
				if (level.getBlockEntity(low) instanceof RandomizableContainerBlockEntity chest) {
					chest.setLootTable(NICHE_LOOT, random.nextLong());
				}
			} else if (roll < 0.45F) {
				set(low, Blocks.BONE_BLOCK.defaultBlockState());
				set(high, Blocks.SKELETON_SKULL.defaultBlockState().setValue(SkullBlock.ROTATION, rotationFacing(toward) + random.nextInt(3) - 1 & 15));
			} else if (roll < 0.65F) {
				set(low, Blocks.BONE_BLOCK.defaultBlockState());
				set(high, Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, 1 + random.nextInt(3)).setValue(CandleBlock.LIT, false));
			} else if (roll < 0.8F) {
				set(low, Blocks.BONE_BLOCK.defaultBlockState());
				set(high, Blocks.BONE_BLOCK.defaultBlockState());
			} else if (roll < 0.9F) {
				set(low, Blocks.COBWEB.defaultBlockState());
			}
		}

		/** The round room: skulls on its walls, bone pillars, a dais with the chest and an empty hook hung over it. */
		void ossuary(double mid) {
			int cx = (int)Math.floor(mid), cz = cx;
			for (int x = hlo; x <= hhi; x++) {
				for (int z = hlo; z <= hhi; z++) {
					if (!pass[x][z]) {
						continue;
					}
					double d = Math.sqrt((x - mid) * (x - mid) + (z - mid) * (z - mid));
					if (d <= 2.2) {
						set(at(x, floor, z), (d <= 1.2 ? Blocks.CRACKED_DEEPSLATE_BRICKS : Blocks.DEEPSLATE_BRICKS).defaultBlockState());
					}
					// skulls on the wall: the walls' own face, the floor cell beside it
					for (Direction side : Direction.Plane.HORIZONTAL) {
						if (!pass[x + side.getStepX()][z + side.getStepZ()] && heart(x + side.getStepX(), z + side.getStepZ()) && random.nextFloat() < 0.3F) {
							set(at(x, floor + 2 + random.nextInt(2), z), Blocks.SKELETON_WALL_SKULL.defaultBlockState().setValue(WallSkullBlock.FACING, side.getOpposite()));
							break;
						}
					}
					// bones on the floor round the middle, in a ring of four pillars of bone blocks
					if (Math.abs(d - 5.0) < 0.55 && ((x - cx) % 5 == 0 || (z - cz) % 5 == 0) && random.nextFloat() < 0.5F) {
						int h = 1 + random.nextInt(3);
						for (int y = 1; y <= h; y++) {
							set(at(x, floor + y, z), Blocks.BONE_BLOCK.defaultBlockState());
						}
						if (h < 3) {
							set(at(x, floor + h + 1, z), Blocks.SKELETON_SKULL.defaultBlockState().setValue(SkullBlock.ROTATION, random.nextInt(16)));
						}
					}
				}
			}
			BlockPos chest = at(cx, floor + 1, cz);
			set(chest, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.Plane.HORIZONTAL.getRandomDirection(random)));
			if (level.getBlockEntity(chest) instanceof RandomizableContainerBlockEntity box) {
				box.setLootTable(OSSUARY_LOOT, random.nextLong());
			}
			for (int[] d : new int[][] {{-1, -1}, {1, 1}, {-1, 1}, {1, -1}}) {
				set(at(cx + d[0], floor + 1, cz + d[1]), Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, 1 + random.nextInt(3)).setValue(CandleBlock.LIT, false));
			}
			// the hook: a chain hung from the roof, with nothing on it
			for (int y = OSSUARY_HIGH; y >= OSSUARY_HIGH - 1; y--) {
				set(at(cx, floor + y, cz), Blocks.IRON_CHAIN.defaultBlockState());
			}
		}

		/** The side vaults: their chest, candles, and a slab of bone blocks. */
		void vaults() {
			for (int[] v : vaults) {
				int x = start(2 * v[0] + 1) + CELL / 2, z = start(2 * v[1] + 1) + CELL / 2;
				Direction way = delta(v[2] - (2 * v[0] + 1), 0, v[3] - (2 * v[1] + 1));
				BlockPos chest = at(x, floor + 1, z);
				set(chest, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, way == null ? Direction.NORTH : way));
				if (level.getBlockEntity(chest) instanceof RandomizableContainerBlockEntity box) {
					box.setLootTable(VAULT_LOOT, random.nextLong());
				}
				for (Direction side : Direction.Plane.HORIZONTAL) {
					if (side == way) {
						continue;
					}
					BlockPos beside = chest.relative(side);
					set(beside, random.nextBoolean() ? Blocks.BONE_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState());
					if (level.getBlockState(beside).isAir() && random.nextFloat() < 0.6F) {
						set(beside, Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, 1 + random.nextInt(4)).setValue(CandleBlock.LIT, false));
					}
				}
			}
		}

		/** The stair: a ring of steps round a pillar from the hatch, each solid under, the first a ladder's climb from the hatch. */
		void stair() {
			BlockState air = Blocks.AIR.defaultBlockState(), brick = Blocks.STONE_BRICKS.defaultBlockState();
			for (int k = 0; k < 8; k++) {
				int bx = rx0 + ring[k][0], bz = rz0 + ring[k][1], step = g - 3 - k;
				Direction rise = k == 0 ? toward(ring[1], ring[0]) : toward(ring[k], ring[k - 1]);
				for (int y = floor + 1; y <= step + 3 && y < g; y++) {
					BlockState s = y == step ? Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, rise) : y < step ? brick : air;
					set(new BlockPos(bx, y, bz), s);
				}
			}
			// the pillar, and the ladder up its side from the first step to the hatch
			for (int y = floor + 1; y < g; y++) {
				set(new BlockPos(rx0 + 1, y, rz0 + 1), brick);
			}
			int[] first = ring[0];
			Direction out = delta(first[0] - 1, 0, first[1] - 1);
			BlockPos hatch = new BlockPos(rx0 + first[0], g, rz0 + first[1]);
			if (out != null) {
				for (int y = g - 2; y < g; y++) {
					set(new BlockPos(hatch.getX(), y, hatch.getZ()), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, out));
				}
			}
			// the hatch: a trapdoor flush with the ground, or a mossy slab like a broken grave slab
			if (random.nextBoolean()) {
				set(hatch, Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP).setValue(TrapDoorBlock.OPEN, false)
					.setValue(TrapDoorBlock.FACING, Direction.Plane.HORIZONTAL.getRandomDirection(random)));
			} else {
				set(hatch, Blocks.MOSSY_COBBLESTONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
			}
		}

		/** The way from ring cell {@code from} to {@code to} (neighbours on the ring). */
		Direction toward(int[] from, int[] to) {
			Direction d = delta(to[0] - from[0], 0, to[1] - from[1]);
			return d == null ? Direction.NORTH : d;
		}

		/** Puts in the first dwellers: gnawers and their leader in the passages, more in the ossuary, ghouls (if the mod is there) among them. */
		void populate() {
			List<BlockPos> spots = new ArrayList<>();
			for (int x = 0; x < SIZE; x++) {
				for (int z = 0; z < SIZE; z++) {
					boolean near = x >= rx0 - o.getX() - 2 && x <= rx0 - o.getX() + 4 && z >= rz0 - o.getZ() - 2 && z <= rz0 - o.getZ() + 4;
					if (pass[x][z] && !heart(x, z) && !near && level.getBlockState(at(x, floor + 1, z)).isAir()) {
						spots.add(at(x, floor + 1, z));
					}
				}
			}
			Collections.shuffle(spots, new java.util.Random(random.nextLong()));
			int at = 0;
			for (int i = 0; i < GNAWERS && at < spots.size(); i++) {
				spawn(CorpseEaters.GRAVE_GNAWER, spots.get(at++));
			}
			if (at < spots.size()) {
				spawn(CorpseEaters.GRAVE_GNAWER_LEADER, spots.get(at++));
			}
			EntityType<?> ghoul = BuiltInRegistries.ENTITY_TYPE.getOptional(GHOUL_ID).orElse(null);
			for (int i = 0; i < GHOULS && ghoul != null && at < spots.size(); i++) {
				spawn(ghoul, spots.get(at++));
			}
			double mid = (hlo + hhi) / 2.0;
			for (int i = 0; i < OSSUARY_GNAWERS; i++) {
				spawn(i == 0 ? CorpseEaters.GRAVE_GNAWER_LEADER : CorpseEaters.GRAVE_GNAWER, at((int)mid + (i == 0 ? 3 : -3), floor + 1, (int)mid + 2 * i - 1));
			}
		}

		void spawn(EntityType<?> type, BlockPos spot) {
			Catacombs.spawn(level, type, spot, true, this.o);
		}
	}

	/** The room a catacombs whose maze starts at {@code origin} takes up: its whole box, floor to over the ossuary's roof. */
	public static AABB box(BlockPos origin) {
		return new AABB(origin.getX(), origin.getY(), origin.getZ(), origin.getX() + SIZE, origin.getY() + OSSUARY_HIGH + 2, origin.getZ() + SIZE);
	}

	/**
	 * One of {@code type} at {@code spot} in the catacombs at {@code origin}; kept for good if {@code kept}. A gnawer is bound to
	 * it ({@link GraveGnawer#setCatacomb}): the catacombs are its hive, and it never leaves them (Andy, 2026-12-31).
	 */
	static void spawn(ServerLevel level, EntityType<?> type, BlockPos spot, boolean kept, BlockPos origin) {
		Entity e = type.create(level, EntitySpawnReason.EVENT);
		if (!(e instanceof Mob mob)) {
			return;
		}
		if (mob instanceof GraveGnawer gnawer) {
			gnawer.setCatacomb(origin);
		}
		mob.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		mob.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), EntitySpawnReason.EVENT, null);
		if (kept) {
			mob.setPersistenceRequired();
		}
		level.addFreshEntity(mob);
	}

	// ---- the haunting ------------------------------------------------------------------------------------------------------

	/** While a player is in a catacombs, one more dweller now and then (up to {@link #HAUNT_CAP} about), in the dark, out of sight of them. */
	private static void haunt(ServerLevel level) {
		List<Dug> dug = level.getAttachedOrElse(DUG, List.<Dug>of());
		if (dug.isEmpty()) {
			return;
		}
		RandomSource random = level.getRandom();
		EntityType<?> ghoul = BuiltInRegistries.ENTITY_TYPE.getOptional(GHOUL_ID).orElse(null);
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator()) {
				continue;
			}
			for (Dug d : dug) {
				BlockPos o = d.origin();
				AABB box = box(o);
				if (!d.made() || !box.contains(p.position())) {
					continue;
				}
				int about = level.getEntitiesOfClass(Mob.class, box, m -> m.isAlive() && (m.getType() == CorpseEaters.GRAVE_GNAWER || m.getType() == CorpseEaters.GRAVE_GNAWER_LEADER
					|| m.getType().equals(ghoul))).size();
				if (about >= HAUNT_CAP) {
					continue;
				}
				for (int tries = 0; tries < 12; tries++) {
					double a = random.nextDouble() * Math.PI * 2.0, dist = HAUNT_NEAR + random.nextDouble() * (HAUNT_FAR - HAUNT_NEAR);
					BlockPos spot = new BlockPos((int)(p.getX() + Math.cos(a) * dist), o.getY() + 1, (int)(p.getZ() + Math.sin(a) * dist));
					if (!box.contains(spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5) || !Loaded.made(level, spot) || !level.getBlockState(spot).isAir()
						|| !level.getBlockState(spot.above()).isAir() || !level.getBlockState(spot.below()).isSolid() || level.getBrightness(LightLayer.BLOCK, spot) > 7) {
						continue;
					}
					EntityType<?> type = ghoul != null && random.nextFloat() < GHOUL ? ghoul
						: random.nextFloat() < LEADER ? CorpseEaters.GRAVE_GNAWER_LEADER : CorpseEaters.GRAVE_GNAWER;
					spawn(level, type, spot, false, o);
					break;
				}
			}
		}
	}
}
