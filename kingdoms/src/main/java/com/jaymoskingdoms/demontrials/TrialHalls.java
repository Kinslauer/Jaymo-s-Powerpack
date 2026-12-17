package com.jaymoskingdoms.demontrials;

import com.jaymoskingdoms.soulslike.Souls;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;

/**
 * The demon master's trial chambers, dug by hand (no worldgen: they're only ever made for one of his trials, under his
 * hall, {@link NetherTrials}). A stair goes down from the hall's floor, {@link #DEPTH} blocks, to a chain of
 * <b>units</b> laid one after another along the stair's way, one unit a rung of his ladder:
 * <ul>
 * <li>a short way in, then the <b>waiting room</b>: two trial spawners on crimson nylium, a vault and an ominous vault by
 * the far door;</li>
 * <li>a short pass with the arena's <b>gate</b> (open until a fight shuts it), then the <b>arena</b>, wide and high
 * enough for the tallest of his champions, with a sealed gate in its far wall that opens onto the next unit once its
 * champion falls.</li>
 * </ul>
 * Everything is walled in two blocks of blackstone brick (so the lava sea round it stays out). A unit is only dug when
 * it's needed: the first with the stair, each next one when the champion before it falls.
 *
 * <p>Places along a unit are given as (a, y, b): {@code a} blocks along the chain's way from the unit's start,
 * {@code y} up from its floor, {@code b} to the right.
 */
final class TrialHalls {
	private TrialHalls() {
	}

	/** How far the stair goes down (blocks), and how long one unit is along the way. */
	static final int DEPTH = 22, UNIT = 57;
	/** Wall thickness. */
	static final int SHELL = 2;
	/** The rooms of a unit: from a0 to a1 (exclusive) along the way, half as wide as {@code half} each side, {@code height} high. */
	record Room(int a0, int a1, int half, int height) {
	}

	static final Room WAY_IN = new Room(0, 6, 1, 4);
	static final Room WAITING = new Room(6, 21, 7, 7);
	static final Room PASS = new Room(21, 26, 1, 4);
	static final Room ARENA = new Room(26, 55, 14, 14);
	static final Room[] ROOMS = {WAY_IN, WAITING, PASS, ARENA};
	/** The arena's gate (two thick, from the pass) and the far gate (two thick, out to the next unit). */
	static final int ENTRY_GATE = 24, EXIT_GATE = 55;
	/** Where a champion comes up: along the arena, far from its gate. */
	static final int RISE_A = 46;
	/** The trial spawners, the vaults (a, |b|). */
	static final int SPAWNER_A = 11, SPAWNER_B = 4, VAULT_A = 19, VAULT_B = 3;

	// ---- where things are ----

	static BlockPos at(BlockPos origin, Direction way, int a, int y, int b) {
		return origin.relative(way, a).relative(way.getClockWise(), b).above(y);
	}

	/** The start (floor level, middle) of unit {@code k}. */
	static BlockPos unit(NetherTrials.Chain chain, int k) {
		return chain.bottom().relative(chain.way(), 1 + k * UNIT);
	}

	/** The inside of unit {@code k}'s arena. */
	static AABB arena(NetherTrials.Chain chain, int k) {
		BlockPos o = unit(chain, k);
		BlockPos p = at(o, chain.way(), ARENA.a0(), 0, -ARENA.half()), q = at(o, chain.way(), ARENA.a1() - 1, ARENA.height() - 1, ARENA.half());
		return new AABB(Math.min(p.getX(), q.getX()), Math.min(p.getY(), q.getY()), Math.min(p.getZ(), q.getZ()),
			Math.max(p.getX(), q.getX()) + 1, Math.max(p.getY(), q.getY()) + 1, Math.max(p.getZ(), q.getZ()) + 1);
	}

	/** Where unit {@code k}'s champion comes up. */
	static Vec3 riseSpot(NetherTrials.Chain chain, int k) {
		return Vec3.atBottomCenterOf(at(unit(chain, k), chain.way(), RISE_A, 0, 0));
	}

	/** The middle of unit {@code k}'s arena, on its floor. */
	static Vec3 arenaMiddle(NetherTrials.Chain chain, int k) {
		return Vec3.atBottomCenterOf(at(unit(chain, k), chain.way(), (ARENA.a0() + ARENA.a1()) / 2, 0, 0));
	}

	/** Just inside unit {@code k}'s arena gate. */
	static BlockPos gateInside(NetherTrials.Chain chain, int k) {
		return at(unit(chain, k), chain.way(), ARENA.a0() + 1, 0, 0);
	}

	/** Unit {@code k}'s way in, where the stair below the hall brings someone down to it. */
	static BlockPos wayIn(NetherTrials.Chain chain, int k) {
		return at(unit(chain, k), chain.way(), 1, 0, 0);
	}

	// ---- digging ----

	/** Where to start the stair: a clear stretch of the hall's floor near {@code hall}, away from where the master stands. */
	static NetherTrials.Chain plan(ServerLevel level, BlockPos hall) {
		BlockPos best = null;
		Direction bestWay = null;
		double bestDist = Double.MAX_VALUE;
		BlockPos master = hall.east(2);
		for (int dy = -1; dy <= 1; dy++) {
			for (int dx = -10; dx <= 10; dx++) {
				for (int dz = -10; dz <= 10; dz++) {
					BlockPos e = hall.offset(dx, dy, dz);
					double dist = e.distSqr(hall);
					if (dist >= bestDist || dist < 9) {
						continue;
					}
					for (Direction way : Direction.Plane.HORIZONTAL) {
						// the stair runs away from him
						if (dx * way.getStepX() + dz * way.getStepZ() < 0 || !clearFloor(level, e, way, hall, master)) {
							continue;
						}
						best = e;
						bestWay = way;
						bestDist = dist;
						break;
					}
				}
			}
		}
		if (best == null) {
			bestWay = Direction.NORTH;
			best = hall.relative(bestWay, 5);
		}
		int depth = Math.max(4, Math.min(DEPTH, best.getY() - (level.getMinY() + 8)));
		return new NetherTrials.Chain(hall, bestWay, best, depth, 0);
	}

	/** A 3-wide, 5-long stretch of floor with room above it, no lava under or beside it, and not where he stands. */
	private static boolean clearFloor(ServerLevel level, BlockPos e, Direction way, BlockPos hall, BlockPos master) {
		for (int i = 0; i <= 4; i++) {
			for (int b = -1; b <= 1; b++) {
				BlockPos c = at(e, way, i, 0, b);
				if (horizontal(c, hall) < 3 || horizontal(c, master) < 3) {
					return false;
				}
				if (level.getBlockState(c.below()).getCollisionShape(level, c.below()).isEmpty()) {
					return false;
				}
				for (int y = 0; y <= 2; y++) {
					BlockPos up = c.above(y);
					if (!level.getBlockState(up).getCollisionShape(level, up).isEmpty() || !level.getFluidState(up).isEmpty()) {
						return false;
					}
				}
			}
		}
		for (int i = -1; i <= 5; i++) {
			for (int b = -3; b <= 3; b++) {
				for (int y = -3; y <= 0; y++) {
					if (level.getFluidState(at(e, way, i, y, b)).is(FluidTags.LAVA)) {
						return false;
					}
				}
			}
		}
		return true;
	}

	private static double horizontal(BlockPos a, BlockPos b) {
		double dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
		return Math.sqrt(dx * dx + dz * dz);
	}

	/** Dig the stair down from the hall's floor to where the first unit starts. */
	static void stair(ServerLevel level, NetherTrials.Chain chain) {
		BlockPos e = chain.entrance();
		Direction way = chain.way();
		int top = e.getY();
		RandomSource random = RandomSource.create(e.asLong());
		// the walls first, then the hollow (so neither the lava sea nor a neighbour's wall gets back in)
		for (int i = 1; i <= chain.depth() + 1; i++) {
			BlockPos column = at(e, way, i, -Math.min(i, chain.depth()), 0);
			for (int b = -1 - SHELL; b <= 1 + SHELL; b++) {
				for (int y = -1 - SHELL; y < 4 + SHELL; y++) {
					BlockPos p = at(column, way, 0, y, b);
					if (p.getY() < top) {
						wall(level, p, random);
					}
				}
			}
		}
		for (int i = 1; i <= chain.depth() + 1; i++) {
			int down = Math.min(i, chain.depth());
			BlockPos column = at(e, way, i, -down, 0);
			for (int b = -1; b <= 1; b++) {
				for (int y = 0; y < 4; y++) {
					clear(level, at(column, way, 0, y, b));
				}
				BlockPos step = at(column, way, 0, -1, b);
				if (i < chain.depth()) {
					put(level, step, Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, way.getOpposite()));
				} else {
					put(level, step, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
				}
			}
			if (i % 4 == 2 && column.getY() + 2 < top) {
				put(level, at(column, way, 0, 2, -2), Blocks.SHROOMLIGHT.defaultBlockState());
				put(level, at(column, way, 0, 2, 2), Blocks.SHROOMLIGHT.defaultBlockState());
			}
		}
	}

	/** Dig unit {@code k}: its rooms, its spawners and vaults for rung {@code k}, and its far gate, shut. */
	static void unit(ServerLevel level, NetherTrials.Chain chain, int k) {
		BlockPos o = unit(chain, k);
		Direction way = chain.way();
		int top = chain.entrance().getY();
		RandomSource random = RandomSource.create(o.asLong() * 31L + k);
		for (Room r : ROOMS) {
			for (int a = r.a0() - SHELL; a < r.a1() + SHELL; a++) {
				for (int b = -r.half() - SHELL; b <= r.half() + SHELL; b++) {
					for (int y = -SHELL; y < r.height() + SHELL; y++) {
						BlockPos p = at(o, way, a, y, b);
						if (p.getY() < top && !inside(a, y, b)) {
							wall(level, p, random);
						}
					}
				}
			}
		}
		for (Room r : ROOMS) {
			for (int a = r.a0(); a < r.a1(); a++) {
				for (int b = -r.half(); b <= r.half(); b++) {
					for (int y = 0; y < r.height(); y++) {
						clear(level, at(o, way, a, y, b));
					}
					put(level, at(o, way, a, -1, b), Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
				}
			}
		}
		// the far gate, shut till this rung's champion falls
		gate(level, chain, k, EXIT_GATE, true);
		lights(level, o, way);
		waitingRoom(level, chain, k, o, way);
		arena(level, o, way, random);
	}

	/** Whether (a, y, b) is inside one of a unit's rooms. */
	private static boolean inside(int a, int y, int b) {
		for (Room r : ROOMS) {
			if (a >= r.a0() && a < r.a1() && Math.abs(b) <= r.half() && y >= 0 && y < r.height()) {
				return true;
			}
		}
		return false;
	}

	/** Shut or open one of unit {@code k}'s gates ({@link #ENTRY_GATE} or {@link #EXIT_GATE}): crimson obsidian, two thick. */
	static void gate(ServerLevel level, NetherTrials.Chain chain, int k, int gateA, boolean shut) {
		BlockPos o = unit(chain, k);
		BlockState state = shut ? Souls.CRIMSON_OBSIDIAN.defaultBlockState() : Blocks.AIR.defaultBlockState();
		for (int a = gateA; a < gateA + 2; a++) {
			for (int b = -1; b <= 1; b++) {
				for (int y = 0; y < 4; y++) {
					BlockPos p = at(o, chain.way(), a, y, b);
					if (!level.getBlockState(p).is(Blocks.BEDROCK)) {
						level.setBlock(p, state, Block.UPDATE_ALL);
					}
				}
			}
		}
	}

	/** Whether unit {@code k}'s gate at {@code gateA} is shut. */
	static boolean shut(ServerLevel level, NetherTrials.Chain chain, int k, int gateA) {
		return level.getBlockState(at(unit(chain, k), chain.way(), gateA, 1, 0)).is(Souls.CRIMSON_OBSIDIAN);
	}

	private static void lights(ServerLevel level, BlockPos o, Direction way) {
		BlockState light = Blocks.SHROOMLIGHT.defaultBlockState();
		for (Room r : new Room[] {WAITING, ARENA}) {
			for (int a = r.a0() + 2; a < r.a1() - 1; a += 5) {
				for (int b = -r.half() + 2; b <= r.half() - 2; b += 5) {
					put(level, at(o, way, a, r.height(), b), light);
				}
			}
		}
		for (Room r : new Room[] {WAY_IN, PASS}) {
			int a = (r.a0() + r.a1()) / 2;
			put(level, at(o, way, a, 2, -r.half() - 1), light);
			put(level, at(o, way, a, 2, r.half() + 1), light);
		}
	}

	private static void waitingRoom(ServerLevel level, NetherTrials.Chain chain, int k, BlockPos o, Direction way) {
		// crimson nylium round each spawner (his withered demons' home ground)
		for (int side : new int[] {-1, 1}) {
			for (int a = SPAWNER_A - 2; a <= SPAWNER_A + 2; a++) {
				for (int b = SPAWNER_B - 2; b <= SPAWNER_B + 2; b++) {
					put(level, at(o, way, a, -1, side * b), Blocks.CRIMSON_NYLIUM.defaultBlockState());
				}
			}
			BlockPos spawner = at(o, way, SPAWNER_A, 0, side * SPAWNER_B);
			spawner(level, spawner, TrialMobs.spawner(k, side < 0 ? 0 : 1));
			vault(level, at(o, way, VAULT_A, 0, side * VAULT_B), way.getOpposite(), side > 0);
		}
	}

	private static void arena(ServerLevel level, BlockPos o, Direction way, RandomSource random) {
		// four pillars to hide behind
		int[] as = {ARENA.a0() + 4, ARENA.a1() - 6};
		for (int pa : as) {
			for (int side : new int[] {-1, 1}) {
				for (int a = pa; a < pa + 2; a++) {
					for (int b = 9; b < 11; b++) {
						for (int y = 0; y < ARENA.height(); y++) {
							BlockState s = y == 5 ? Souls.CRIMSON_OBSIDIAN.defaultBlockState() : Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
							put(level, at(o, way, a, y, side * b), s);
						}
					}
				}
			}
		}
		// a ring of infused blackstone in the floor round the middle
		int ma = (ARENA.a0() + ARENA.a1()) / 2;
		for (int a = ARENA.a0(); a < ARENA.a1(); a++) {
			for (int b = -ARENA.half(); b <= ARENA.half(); b++) {
				double d = Math.sqrt((a - ma) * (a - ma) + b * b);
				if (d >= 8.5 && d < 9.5) {
					put(level, at(o, way, a, -1, b), Souls.INFUSED_BLACKSTONE.defaultBlockState());
				} else if (d < 1.5) {
					put(level, at(o, way, a, -1, b), Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState());
				}
			}
		}
	}

	// ---- spawners and vaults ----

	private static void spawner(ServerLevel level, BlockPos pos, TrialMobs.Spawner config) {
		level.setBlock(pos, Blocks.TRIAL_SPAWNER.defaultBlockState(), Block.UPDATE_ALL);
		BlockEntity be = level.getBlockEntity(pos);
		if (!(be instanceof TrialSpawnerBlockEntity spawner)) {
			return;
		}
		CompoundTag tag = new CompoundTag();
		tag.put("normal_config", config(config, false));
		tag.put("ominous_config", config(config, true));
		tag.putInt("required_player_range", 14);
		tag.putInt("target_cooldown_length", 36000);
		spawner.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
		// if this game's trial spawner reads its settings another way, it still gets the first of its foes
		CompoundTag saved = spawner.saveWithoutMetadata(level.registryAccess());
		if (saved.getCompoundOrEmpty("normal_config").getListOrEmpty("spawn_potentials").isEmpty()) {
			EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(config.mobs()[0].id()));
			spawner.setEntityId(type, level.getRandom());
		}
		spawner.setChanged();
	}

	private static CompoundTag config(TrialMobs.Spawner s, boolean ominous) {
		CompoundTag c = new CompoundTag();
		c.putInt("spawn_range", 4);
		c.putFloat("total_mobs", ominous ? s.total() + 3 : s.total());
		c.putFloat("simultaneous_mobs", ominous ? s.together() + 1 : s.together());
		c.putFloat("total_mobs_added_per_player", 2.0F);
		c.putFloat("simultaneous_mobs_added_per_player", 1.0F);
		c.putInt("ticks_between_spawn", ominous ? 20 : 40);
		ListTag potentials = new ListTag();
		for (TrialMobs.Mob m : s.mobs()) {
			CompoundTag entity = new CompoundTag();
			entity.putString("id", m.id());
			CompoundTag data = new CompoundTag();
			data.put("entity", entity);
			// any light, any floor: they're called, not born
			data.put("custom_spawn_rules", new CompoundTag());
			CompoundTag weighted = new CompoundTag();
			weighted.put("data", data);
			weighted.putInt("weight", m.weight());
			potentials.add(weighted);
		}
		c.put("spawn_potentials", potentials);
		ListTag loot = new ListTag();
		loot.add(weighted(TrialMobs.loot(ominous ? "ominous_spawner_key" : "spawner_key"), 3));
		loot.add(weighted(TrialMobs.loot(ominous ? "ominous_spawner_consumables" : "spawner_consumables"), 7));
		c.put("loot_tables_to_eject", loot);
		c.putString("items_to_drop_when_ominous", "minecraft:spawners/trial_chamber/items_to_drop_when_ominous");
		return c;
	}

	private static CompoundTag weighted(String key, int weight) {
		CompoundTag t = new CompoundTag();
		t.putString("data", key);
		t.putInt("weight", weight);
		return t;
	}

	private static void vault(ServerLevel level, BlockPos pos, Direction facing, boolean ominous) {
		BlockState state = with(with(Blocks.VAULT.defaultBlockState(), "ominous", ominous), facing);
		level.setBlock(pos, state, Block.UPDATE_ALL);
		BlockEntity be = level.getBlockEntity(pos);
		if (be == null) {
			return;
		}
		CompoundTag key = new CompoundTag();
		key.putString("id", ominous ? "minecraft:ominous_trial_key" : "minecraft:trial_key");
		key.putInt("count", 1);
		CompoundTag config = new CompoundTag();
		config.putString("loot_table", TrialMobs.loot(ominous ? "ominous_vault" : "vault"));
		config.put("key_item", key);
		CompoundTag tag = new CompoundTag();
		tag.put("config", config);
		be.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
		be.setChanged();
	}

	private static BlockState with(BlockState state, String name, boolean value) {
		return state.getBlock().getStateDefinition().getProperty(name) instanceof BooleanProperty p ? state.setValue(p, value) : state;
	}

	@SuppressWarnings("unchecked")
	private static BlockState with(BlockState state, Direction facing) {
		Property<?> p = state.getBlock().getStateDefinition().getProperty("facing");
		if (p instanceof EnumProperty<?> e && e.getValueClass() == Direction.class && ((EnumProperty<Direction>) e).getPossibleValues().contains(facing)) {
			return state.setValue((EnumProperty<Direction>) e, facing);
		}
		return state;
	}

	// ---- blocks ----

	private static void wall(ServerLevel level, BlockPos p, RandomSource random) {
		int roll = random.nextInt(10);
		BlockState s = roll < 7 ? Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState()
			: roll < 9 ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState() : Souls.INFUSED_BLACKSTONE.defaultBlockState();
		put(level, p, s);
	}

	private static void clear(ServerLevel level, BlockPos p) {
		put(level, p, Blocks.AIR.defaultBlockState());
	}

	private static void put(ServerLevel level, BlockPos p, BlockState s) {
		if (!level.getBlockState(p).is(Blocks.BEDROCK)) {
			level.setBlock(p, s, Block.UPDATE_CLIENTS);
		}
	}
}
