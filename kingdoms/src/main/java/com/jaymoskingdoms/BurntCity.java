package com.jaymoskingdoms;

import com.jaymoskingdoms.disasters.Disasters;
import com.jaymoskingdoms.world.woodland.CharredLog;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The city the Solmeri left (docs/Solmeri-Quests-Plan.md, "The Unanswered Letter"). They were asked for help by the nine towns
 * on the low river, and were already packed: they cleared their tables, set the fire themselves from inside the gate, and
 * flew. Nobody fought here and nobody died here. Only the gate and its two towers were spared, and the walls of the highest
 * tower at the far end, whose floor is a map of where they went. The three who had brought the letter camped on the hill
 * behind until there was only one of them.
 * <p>There is one in a world. Its ground is picked ({@link #choose}) when the first tale that needs it begins, somewhere nobody
 * lives, with a hill to one side; the land is made in the background and the city laid out on it a few rows a tick, with
 * the camp after it, long before anyone has walked there. Places of the tale ({@code "at": "burnt"}, {@code "mark"}) are read
 * off the same layout ({@link #mark}).
 */
public final class BurntCity {
	// ---- tuning ----
	/** How far from where the tale began it lies (blocks), and how many spots are looked at. */
	static final int NEAREST = 420, FURTHEST = 900, LOOKS = 36;
	/** Half the city's width, how far it reaches behind the gate and before it, and the strip round it eased into the land. */
	static final int HALF = 23, DEEP = 68, BEFORE = 5, EASE = 8;
	/** The most its ground may rise and fall, and how far apart the heights are read. */
	static final int ROUGH = 9, READ = 12;
	/** Rows laid a tick, and how far up a row is cleared. */
	static final int ROWS = 2, CLEAR = 26;
	/** Where the highest tower's middle is behind the gate, how wide its wall stands and how high. */
	static final int TOWER = 58, ROUND = 6, HIGH = 23;
	/** Ash still on the stone table when it counts as cleared. */
	static final int ASH_LEFT = 3;
	/** How near the table, and how near the camp, someone has to come; how far off is leaving it. */
	static final double AT_LINE = 2.6, AT_CAMP = 14.0, LEFT_CAMP = 48.0;
	/** Where Solmere lies from here, in degrees (Powers' {@code Solar.SOLMERE_RA} and {@code Solmere.DEC}). */
	static final double BEARING = 335.0, UP = 30.0;

	/** Keeps its land loaded (made, not run) while it is laid out. */
	private static final TicketType LAND = new TicketType(300L, TicketType.FLAG_LOADING);
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	/** The rider: still against the thorn tree, buried by someone, or left with the fire lit for them. */
	static final int SITS = 0, BURIED = 1, LIT = 2;

	/** Where it is: the gate's middle on its ground, which way it runs from there, the camp, what is built, and the last rider. */
	record City(BlockPos gate, Direction back, BlockPos camp, boolean built, boolean camped, int rider) {
		static final Codec<City> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("gate").forGetter(City::gate),
			Direction.CODEC.fieldOf("back").forGetter(City::back),
			BlockPos.CODEC.fieldOf("camp").forGetter(City::camp),
			Codec.BOOL.fieldOf("built").forGetter(City::built),
			Codec.BOOL.fieldOf("camped").forGetter(City::camped),
			Codec.INT.fieldOf("rider").forGetter(City::rider)).apply(i, City::new));

		City rider(int now) {
			return new City(gate, back, camp, built, camped, now);
		}
	}

	private static final AttachmentType<City> CITY = AttachmentRegistry.create(JaymosKingdoms.id("burnt_city"), builder -> builder.persistent(City.CODEC));

	/** The rows still to lay. */
	private static final Deque<Integer> TO_LAY = new ArrayDeque<>();
	private static boolean laying;

	private BurntCity() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BurntCity::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TO_LAY.clear();
			laying = false;
			search = null;
		});
		// (the last rider is buried or left, never broken up for bones)
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
			City c = level instanceof ServerLevel server ? of(server) : null;
			return c == null || !c.camped() || c.rider() == BURIED || !pos.equals(rider(c)) || player.isCreative();
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!(player instanceof ServerPlayer p) || !(level instanceof ServerLevel server) || hand != InteractionHand.MAIN_HAND) {
				return InteractionResult.PASS;
			}
			City c = of(server);
			if (c == null || !c.camped() || !Tales.atStep(p, GoldenHand.TALE, "rider")) {
				return InteractionResult.PASS;
			}
			if (hit.getBlockPos().equals(rider(c)) && c.rider() != BURIED) {
				bury(server, c);
				Tales.reached(p, GoldenHand.TALE, "letter_buried");
				return InteractionResult.SUCCESS;
			}
			if (hit.getBlockPos().equals(c.camp())) {
				light(server, c);
				Tales.reached(p, GoldenHand.TALE, "letter_fire");
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
	}

	// ---- where it is ------------------------------------------------------------------------------------------------------

	static @Nullable City of(ServerLevel level) {
		return Factions.level(level.getServer()).getAttached(CITY);
	}

	private static void set(ServerLevel level, City city) {
		Factions.level(level.getServer()).setAttached(CITY, city);
	}

	/** The city, or null while there is none; its ground is looked for from {@code from} then, a look a tick. */
	static @Nullable City wanted(ServerLevel level, BlockPos from) {
		City c = of(level);
		if (c == null && search == null) {
			search = new Search(from.immutable(), level.getRandom().nextDouble() * Math.PI * 2.0);
		}
		return c;
	}

	/** Ground being looked for. */
	private static final class Search {
		final BlockPos from;
		final double start;
		int looks, bestScore = Integer.MIN_VALUE;
		@Nullable City best;
		boolean good;

		Search(BlockPos from, double start) {
			this.from = from;
			this.start = start;
		}
	}

	private static @Nullable Search search;

	/**
	 * Ground for it: dry, nearly level, nobody's, and with higher land behind; heights are read from the land's shape, so nothing
	 * is made or loaded. The best of what is looked at if none is all of that. One look.
	 */
	private static void look(ServerLevel level, Search s) {
		Stacked.Ground ground = Stacked.overworldGround(level);
		int sea = ground.generator().getSeaLevel() + ground.shift();
		double a = s.start + s.looks * 2.4;
		double d = NEAREST + (FURTHEST - NEAREST) * (s.looks / (double)LOOKS);
		int x = s.from.getX() + (int)Math.round(Math.cos(a) * d), z = s.from.getZ() + (int)Math.round(Math.sin(a) * d);
		int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, sum = 0, n = 0;
		for (int dx = -36; dx <= 36; dx += READ) {
			for (int dz = -36; dz <= 36; dz += READ) {
				int y = height(ground, x + dx, z + dz);
				low = Math.min(low, y);
				high = Math.max(high, y);
				sum += y;
				n++;
			}
			if (high - low > ROUGH * 3) {
				break;
			}
		}
		int rough = high - low, floor = sum / n;
		boolean dry = low > sea;
		int score = -4 * rough - (dry ? 0 : 200);
		if (score + 20 <= s.bestScore) {
			return;
		}
		if (Factions.around(level.getServer(), level, new BlockPos(x, floor, z), 96.0) != null) {
			score -= 400;
		}
		Direction way = Direction.NORTH;
		BlockPos hill = null;
		for (Direction back : Direction.Plane.HORIZONTAL) {
			Direction side = back.getClockWise();
			for (int off = 50; off <= 82; off += 16) {
				for (int across = -16; across <= 16; across += 16) {
					int hx = x + back.getStepX() * off + side.getStepX() * across, hz = z + back.getStepZ() * off + side.getStepZ() * across;
					int hy = height(ground, hx, hz);
					if (hill == null || hy > hill.getY()) {
						hill = new BlockPos(hx, hy, hz);
						way = back;
					}
				}
			}
		}
		int rise = hill.getY() - floor;
		score += Math.min(rise, 20);
		if (score > s.bestScore) {
			s.bestScore = score;
			int half = (DEEP - BEFORE) / 2;
			s.best = new City(new BlockPos(x, floor, z).relative(way, -half), way, hill, false, false, SITS);
			s.good = dry && rough <= ROUGH && rise >= 5 && score > -100;
		}
	}

	private static int height(Stacked.Ground ground, int x, int z) {
		// (the ground's top block)
		return ground.generator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ground.heights(), ground.randomState()) + ground.shift() - 1;
	}

	/** The spot {@code across} (to the right, going in) and {@code in} from the gate, {@code up} from the ground. */
	private static BlockPos at(City c, int across, int up, int in) {
		return c.gate().relative(c.back(), in).relative(c.back().getClockWise(), across).above(up);
	}

	/** Where the last rider sits, where the third grave goes. */
	static BlockPos rider(City c) {
		return c.camp().relative(c.back().getClockWise(), 5);
	}

	private static BlockPos third(City c) {
		return c.camp().relative(c.back().getClockWise(), 6).relative(c.back(), 4);
	}

	/** The middle of the stone table. */
	static BlockPos table(City c) {
		return at(c, 0, 1, TOWER);
	}

	/** A tale's place in it ({@code "at": "burnt"}). */
	static BlockPos mark(City c, String key) {
		return switch (key) {
			case "hooks" -> at(c, -7, 1, 9);
			case "long_table" -> at(c, 10, 1, 32);
			case "rack" -> at(c, -9, 1, 23);
			case "bracket" -> at(c, 1, 1, 3);
			case "horse" -> at(c, 3, 2, 46);
			case "tower" -> at(c, 0, 1, TOWER - 4);
			case "camp" -> c.camp().relative(c.back(), -2);
			case "box" -> c.camp().relative(c.back().getCounterClockWise(), 3).relative(c.back(), -1);
			// (the middle of the street: every clue lies within a clue's range of it)
			default -> at(c, 0, 1, 24);
		};
	}

	/** Whether what is at {@code key} stands. */
	static boolean stands(City c, String key) {
		return key.equals("camp") || key.equals("box") ? c.camped() : c.built();
	}

	// ---- laying it out ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		City c = level.getAttached(CITY);
		if (c == null) {
			Search s = search;
			if (s != null) {
				look(level, s);
				if ((++s.looks >= LOOKS || s.good) && s.best != null) {
					set(level, s.best);
					search = null;
					JaymosKingdoms.LOGGER.info("The burnt city lies at {}, running {}, its hill at {}", s.best.gate(), s.best.back(), s.best.camp());
				}
			}
			return;
		}
		int tick = server.getTickCount();
		if (!c.built() || !c.camped()) {
			lay(level, c, tick);
		} else if (tick % 20 == 0) {
			watch(level, c);
		}
	}

	private static void lay(ServerLevel level, City c, int tick) {
		if (!c.built()) {
			BlockPos a = at(c, -HALF - EASE, 0, -BEFORE - EASE), b = at(c, HALF + EASE, 0, DEEP + EASE);
			if (!held(level, a, b, tick)) {
				return;
			}
			if (!laying) {
				laying = true;
				for (int v = -BEFORE - EASE; v <= DEEP + EASE; v++) {
					TO_LAY.add(v);
				}
			}
			for (int i = 0; i < ROWS && !TO_LAY.isEmpty(); i++) {
				ground(level, c, TO_LAY.poll());
			}
			if (TO_LAY.isEmpty()) {
				// (what stands on it goes up in one go: a few thousand blocks)
				new Builder(level, c).city();
				laying = false;
				set(level, new City(c.gate(), c.back(), c.camp(), true, c.camped(), c.rider()));
			}
			return;
		}
		BlockPos a = c.camp().offset(-12, 0, -12), b = c.camp().offset(12, 0, 12);
		if (held(level, a, b, tick)) {
			int y = natural(level, c.camp().getX(), c.camp().getZ());
			City now = new City(c.gate(), c.back(), c.camp().atY(y + 1), true, true, SITS);
			new Builder(level, now).camp();
			set(level, now);
		}
	}

	/** Holds the land between {@code a} and {@code b} loaded; whether all of it is made. */
	private static boolean held(ServerLevel level, BlockPos a, BlockPos b, int tick) {
		int x0 = Math.min(a.getX(), b.getX()) >> 4, x1 = Math.max(a.getX(), b.getX()) >> 4, z0 = Math.min(a.getZ(), b.getZ()) >> 4, z1 = Math.max(a.getZ(), b.getZ()) >> 4;
		if (tick % 100 == 0 || !laying && tick % 20 == 0) {
			level.getChunkSource().addTicketWithRadius(LAND, new ChunkPos((x0 + x1) / 2, (z0 + z1) / 2), Math.max(x1 - x0, z1 - z0) / 2 + 1);
		}
		return Loaded.made(level, a, b);
	}

	/** The top of the land itself at (x, z), under trees and water. */
	private static int natural(ServerLevel level, int x, int z) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
		while (at.getY() > level.getMinY() && !WaysideInns.natural(level.getBlockState(at))) {
			at.move(Direction.DOWN);
		}
		return at.getY();
	}

	/** Row {@code v} of its ground: level where the city stands, eased into the land round it. */
	private static void ground(ServerLevel level, City c, int v) {
		int floor = c.gate().getY();
		for (int u = -HALF - EASE; u <= HALF + EASE; u++) {
			BlockPos p = at(c, u, 0, v);
			int out = Math.max(Math.max(Math.abs(u) - HALF, 0), Math.max(-BEFORE - v, v - DEEP));
			int top = natural(level, p.getX(), p.getZ());
			int want = out <= 0 ? floor : Math.round(Mth.lerp(out / (EASE + 1.0F), (float)floor, (float)top));
			BlockState skin = level.getBlockState(p.atY(top));
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			for (int y = want + 1; y <= Math.max(top, want) + CLEAR; y++) {
				at.set(p.getX(), y, p.getZ());
				if (!level.getBlockState(at).isAir()) {
					level.setBlock(at, Blocks.AIR.defaultBlockState(), FLAGS);
				}
			}
			for (int y = top; y < want; y++) {
				level.setBlock(at.set(p.getX(), y, p.getZ()), Blocks.DIRT.defaultBlockState(), FLAGS);
			}
			if (want != top) {
				level.setBlock(at.set(p.getX(), want, p.getZ()), skin, FLAGS);
			}
		}
	}

	/** Puts the city and the camp up: what stands where, in the layout's own directions. */
	private static final class Builder {
		private final ServerLevel level;
		private final City c;
		private final RandomSource random;
		private final Direction in, out, right, left;

		Builder(ServerLevel level, City c) {
			this.level = level;
			this.c = c;
			this.random = RandomSource.create(c.gate().asLong());
			this.in = c.back();
			this.out = in.getOpposite();
			this.right = in.getClockWise();
			this.left = right.getOpposite();
		}

		private void put(int u, int y, int v, BlockState state) {
			level.setBlock(at(c, u, y, v), state, FLAGS);
		}

		private void put(int u, int y, int v, Block block) {
			put(u, y, v, block.defaultBlockState());
		}

		private void beside(BlockPos at, Block block) {
			level.setBlock(at, block.defaultBlockState(), FLAGS);
		}

		/** Their stone, worn by time. */
		private Block stone() {
			int n = random.nextInt(10);
			return n < 5 ? Blocks.STONE_BRICKS : n < 8 ? Blocks.CRACKED_STONE_BRICKS : Blocks.MOSSY_STONE_BRICKS;
		}

		/** The same where the fire was. */
		private Block burnt() {
			int n = random.nextInt(10);
			return n < 4 ? Blocks.CRACKED_STONE_BRICKS : n < 7 ? Blocks.BLACKSTONE : Blocks.COBBLED_DEEPSLATE;
		}

		private BlockState ash(int layers) {
			return Disasters.ASH_LAYER.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers);
		}

		private void ashes(int u, int v) {
			BlockPos at = at(c, u, 1, v);
			if (random.nextInt(3) == 0 && level.getBlockState(at).isAir()) {
				level.setBlock(at, ash(1 + random.nextInt(3)), FLAGS);
			}
		}

		void city() {
			street();
			walls();
			tower(-7, 1);
			tower(7, 1);
			gate();
			// (the house with the hooks, the armoury, the hall, and what is left of the rest)
			house(-13, 5, 9, 9, true);
			house(5, 5, 8, 8, false);
			house(-13, 19, 9, 9, true);
			house(5, 16, 7, 8, false);
			house(5, 27, 13, 11, false);
			house(-12, 32, 8, 9, true);
			house(4, 42, 9, 8, false);
			house(-14, 45, 10, 8, true);
			for (int side = -1; side <= 1; side += 2) {
				for (int v = 8; v < 50; v += 11) {
					footings(side < 0 ? -22 : 19, v);
				}
			}
			hooks();
			rack();
			longTable();
			bracket();
			well();
			// (the step the horse was set down on)
			put(3, 1, 46, Blocks.STONE_BRICK_SLAB);
			highest();
		}

		private void street() {
			for (int v = -4; v <= TOWER - ROUND; v++) {
				for (int u = -2; u <= 2; u++) {
					int n = random.nextInt(8);
					put(u, 0, v, n < 3 ? Blocks.COBBLESTONE : n < 5 ? Blocks.GRAVEL : n < 7 ? Blocks.ANDESITE : Blocks.COARSE_DIRT);
					if (v > 3) {
						ashes(u, v);
					}
				}
			}
		}

		/** The city wall to either side of the gate, fallen lower the further it is from it. */
		private void walls() {
			for (int u = -HALF; u <= HALF; u++) {
				int off = Math.abs(u);
				if (off <= 3) {
					continue;
				}
				int high = Math.max(1, 8 - off / 4 - random.nextInt(3));
				for (int y = 0; y <= high; y++) {
					put(u, y, 0, stone());
					put(u, y, 1, y == high && random.nextBoolean() ? Blocks.AIR : stone());
				}
			}
			for (int v = 2; v <= DEEP - 4; v++) {
				int high = random.nextInt(4) - (v > 40 ? 1 : 0);
				for (int side = -1; side <= 1; side += 2) {
					for (int y = 0; y <= high; y++) {
						put(side * HALF, y, v, stone());
					}
				}
			}
		}

		/** One of the two that the seal shows: whole, with its battlements. */
		private void tower(int u0, int v0) {
			for (int u = -3; u <= 3; u++) {
				for (int v = -3; v <= 3; v++) {
					boolean edge = Math.abs(u) == 3 || Math.abs(v) == 3;
					if (Math.abs(u) == 3 && Math.abs(v) == 3) {
						continue;
					}
					for (int y = 0; y <= 15; y++) {
						boolean slit = edge && (u == 0 || v == 0) && (y == 6 || y == 7 || y == 11 || y == 12);
						put(u0 + u, y, v0 + v, edge && !slit || y == 0 || y == 14 ? stone() : Blocks.AIR);
					}
					if (edge && (u + v & 1) == 0) {
						put(u0 + u, 16, v0 + v, stone());
					}
				}
			}
		}

		/** The way through between them, and the wall walk over it. */
		private void gate() {
			for (int v = 0; v <= 2; v++) {
				for (int u = -3; u <= 3; u++) {
					for (int y = 1; y <= 10; y++) {
						boolean way = Math.abs(u) <= 2 && (y <= 5 || y == 6 && Math.abs(u) <= 1);
						put(u, y, v, way ? Blocks.AIR.defaultBlockState() : y > 9 ? (u & 1) == 0 && v != 1 ? stone().defaultBlockState() : Blocks.AIR.defaultBlockState()
							: stone().defaultBlockState());
					}
				}
			}
		}

		/** A house's shell on the street's left ({@code west}) or right: its walls, the burnt posts at its corners, ash where people lived. */
		private void house(int u0, int v0, int wide, int deep, boolean west) {
			int door = v0 + deep / 2;
			for (int u = u0; u < u0 + wide; u++) {
				for (int v = v0; v < v0 + deep; v++) {
					boolean uEdge = u == u0 || u == u0 + wide - 1, vEdge = v == v0 || v == v0 + deep - 1;
					put(u, 0, v, random.nextInt(4) == 0 ? Blocks.COARSE_DIRT : Blocks.COBBLED_DEEPSLATE);
					if (uEdge && vEdge) {
						for (int y = 1; y <= 3 + random.nextInt(3); y++) {
							put(u, y, v, CharredLog.BLOCK);
						}
					} else if (uEdge || vEdge) {
						boolean front = u == (west ? u0 + wide - 1 : u0);
						int high = front && v == door ? 0 : 2 + random.nextInt(3);
						for (int y = 1; y <= high; y++) {
							boolean window = y == 2 && (u + v) % 4 == 0;
							if (!window) {
								put(u, y, v, random.nextInt(3) == 0 ? burnt() : stone());
							}
						}
					} else {
						ashes(u, v);
					}
				}
			}
			// (a roof beam that came down across it)
			int v = v0 + 2 + random.nextInt(deep - 4);
			for (int u = u0 + 1; u < u0 + wide - 2; u++) {
				if (random.nextInt(4) > 0) {
					put(u, 1, v, CharredLog.BLOCK);
				}
			}
		}

		/** Further from the street, only where houses were. */
		private void footings(int u0, int v0) {
			for (int u = 0; u < 4; u++) {
				for (int v = 0; v < 7; v++) {
					if ((u == 0 || u == 3 || v == 0 || v == 6) && random.nextInt(4) > 0) {
						put(u0 + u, 1, v0 + v, random.nextInt(3) == 0 ? Blocks.COBBLESTONE_SLAB : burnt());
					} else {
						ashes(u0 + u, v0 + v);
					}
				}
			}
		}

		/** A whole stretch of wall by the first house's door, a row of hooks along it, nothing on them. */
		private void hooks() {
			for (int u = -12; u <= -6; u++) {
				for (int y = 1; y <= 3; y++) {
					put(u, y, 13, stone());
					put(u, y, 12, Blocks.AIR);
				}
				put(u, 2, 12, Blocks.TRIPWIRE_HOOK.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, out));
			}
			clear(-7, 9);
		}

		private void clear(int u, int v) {
			for (int y = 1; y <= 2; y++) {
				put(u, y, v, Blocks.AIR);
			}
		}

		/** The armoury's rack: bars with nothing on them. */
		private void rack() {
			for (int u = -12; u <= -6; u++) {
				put(u, 1, 26, u % 3 == 0 ? CharredLog.BLOCK : Blocks.DARK_OAK_FENCE);
				put(u, 2, 26, Blocks.DARK_OAK_FENCE);
				for (int y = 1; y <= 3; y++) {
					put(u, y, 27, stone());
				}
			}
			clear(-9, 23);
		}

		/** The hall's long table, burnt through in the middle, and the benches pushed in under it. */
		private void longTable() {
			for (int u = 7; u <= 15; u++) {
				for (int v = 31; v <= 33; v++) {
					clear(u, v);
				}
				boolean through = u == 11 || u == 12;
				if (!through) {
					put(u, 1, 33, Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE,
						net.minecraft.world.level.block.state.properties.SlabType.TOP));
				} else {
					put(u, 1, 33, ash(2));
				}
				put(u, 1, 35, Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, in).setValue(BlockStateProperties.HALF, Half.BOTTOM));
			}
		}

		/** Just inside the gate, where it began: the bracket, and the wall black round it. */
		private void bracket() {
			for (int v = 1; v <= 2; v++) {
				for (int y = 1; y <= 5; y++) {
					put(3, y, v, y < 5 ? Blocks.BLACKSTONE : Blocks.COBBLED_DEEPSLATE);
				}
			}
			put(2, 3, 2, Torches.BURNT_WALL_TORCH.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, left));
			for (int v = 3; v <= 6; v++) {
				for (int u = -1; u <= 2; u++) {
					if (random.nextBoolean() && (u != 1 || v != 3)) {
						put(u, 1, v, ash(1 + random.nextInt(2)));
					}
				}
			}
		}

		/** The well the last one stood at, before the tower. */
		private void well() {
			for (int u = 0; u < 3; u++) {
				for (int v = 0; v < 3; v++) {
					boolean mid = u == 1 && v == 1;
					put(5 + u, 1, 52 + v, mid ? Blocks.AIR : stone());
					if (mid) {
						for (int y = 0; y >= -4; y--) {
							put(6, y, 53, y > -3 ? Blocks.AIR.defaultBlockState() : y > -4 ? Blocks.WATER.defaultBlockState() : Blocks.STONE_BRICKS.defaultBlockState());
						}
						for (Direction d : Direction.Plane.HORIZONTAL) {
							for (int y = 0; y >= -3; y--) {
								beside(at(c, 6, y, 53).relative(d), stone());
							}
						}
					}
				}
			}
		}

		/** The highest tower, open to the sky now, and the table on its floor. */
		private void highest() {
			for (int u = -ROUND; u <= ROUND; u++) {
				for (int v = -ROUND; v <= ROUND; v++) {
					double r = Math.sqrt(u * u + v * v);
					if (r > ROUND + 0.4) {
						continue;
					}
					boolean wall = r > ROUND - 0.7;
					put(u, 0, TOWER + v, wall ? stone() : random.nextInt(5) == 0 ? Blocks.CRACKED_STONE_BRICKS : Blocks.POLISHED_ANDESITE);
					// (broken off in a slope, highest at the back)
					int high = wall ? HIGH - (ROUND - v) - random.nextInt(3) : 0;
					for (int y = 1; y <= HIGH + 1; y++) {
						boolean door = v < 0 && Math.abs(u) <= 1 && y <= 3;
						boolean window = (u == 0 || v == 0) && (y % 7 == 5 || y % 7 == 6);
						put(u, y, TOWER + v, wall && y <= high && !door && !window ? y < 9 && random.nextInt(3) > 0 ? burnt() : stone() : Blocks.AIR);
					}
					if (!wall && r > 3.0 && !(v < 0 && Math.abs(u) <= 1)) {
						put(u, 1, TOWER + v, ash(1 + random.nextInt(4)));
					}
				}
			}
			BlockPos mid = table(c);
			for (int u = -2; u <= 2; u++) {
				for (int v = -2; v <= 2; v++) {
					int ring = u * u + v * v;
					if (ring > 5) {
						continue;
					}
					beside(mid.offset(u, 0, v), ring == 0 ? Blocks.CHISELED_STONE_BRICKS : ring <= 2 ? Blocks.SMOOTH_STONE : Blocks.POLISHED_DIORITE);
				}
			}
			// (the one line, from the middle over the edge and across the floor, toward where they went)
			for (BlockPos p : line(mid, ROUND + 1)) {
				boolean table = p.distSqr(mid) <= 5.0;
				BlockPos on = table ? p : p.below();
				if (table || !level.getBlockState(p).isSolidRender()) {
					beside(on, Blocks.CALCITE);
				}
			}
			// (what is cut round the rim)
			rim(mid, in, "Here is where", "we are going.");
			rim(mid, out, "Here is where", "we are going.");
			rim(mid, left, "Whoever reads", "this was", "not asked.");
			rim(mid, right, "Whoever reads", "this was", "not asked.");
			for (BlockPos p : top(mid)) {
				level.setBlock(p, ash(3 + random.nextInt(3)), FLAGS);
			}
		}

		private void rim(BlockPos mid, Direction side, String... words) {
			BlockPos at = mid.relative(side, 3);
			level.setBlock(at, Blocks.PALE_OAK_WALL_SIGN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, side), FLAGS);
			if (level.getBlockEntity(at) instanceof SignBlockEntity sign) {
				List<Component> lines = new ArrayList<>();
				for (int i = 0; i < 4; i++) {
					lines.add(i > 0 && i <= words.length ? Component.literal(words[i - 1]) : Component.empty());
				}
				sign.setText(new SignText(lines, lines, DyeColor.BLACK, false), SignTextSlot.FRONT);
				sign.setWaxed(true);
			}
		}

		// ---- the riders' camp

		private BlockPos ground(BlockPos near) {
			return near.atY(natural(level, near.getX(), near.getZ()) + 1);
		}

		/** Sets the camp's own ground level: seven blocks round its fire. */
		void camp() {
			BlockPos fire = c.camp();
			for (BlockPos p : BlockPos.betweenClosed(fire.offset(-8, 0, -8), fire.offset(8, 0, 8))) {
				if (p.distSqr(fire) > 64.0) {
					continue;
				}
				int top = natural(level, p.getX(), p.getZ());
				BlockState skin = level.getBlockState(p.atY(top));
				for (int y = fire.getY(); y <= Math.max(top, fire.getY()) + 8; y++) {
					if (!level.getBlockState(p.atY(y)).isAir()) {
						level.setBlock(p.atY(y), Blocks.AIR.defaultBlockState(), FLAGS);
					}
				}
				for (int y = top; y < fire.getY(); y++) {
					level.setBlock(p.atY(y), y == fire.getY() - 1 ? skin : Blocks.DIRT.defaultBlockState(), FLAGS);
				}
				if (top >= fire.getY()) {
					level.setBlock(p.atY(fire.getY() - 1), skin, FLAGS);
				}
			}
			level.setBlock(fire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false), FLAGS);
			for (int x = -1; x <= 1; x++) {
				for (int z = -1; z <= 1; z++) {
					if (x != 0 || z != 0) {
						beside(fire.offset(x, -1, z), Blocks.BLACKSTONE);
						if (x == 0 || z == 0) {
							beside(fire.offset(x, 0, z), Blocks.BLACKSTONE_SLAB);
						}
					}
				}
			}
			// (three beds, one of them slept in long after the others)
			for (int i = 0; i < 3; i++) {
				BlockPos bed = fire.relative(left, 3 + i).relative(in, 2);
				beside(bed, i == 0 ? Blocks.CARPET.pick(net.minecraft.world.item.DyeColor.BROWN) : Blocks.MOSS_CARPET);
				beside(bed.relative(in), i == 0 ? Blocks.CARPET.pick(net.minecraft.world.item.DyeColor.BROWN) : Blocks.MOSS_CARPET);
			}
			BlockPos box = mark(c, "box");
			level.setBlock(box.relative(left), Blocks.IRON_TRAPDOOR.defaultBlockState(), FLAGS);
			// (the thorn tree)
			BlockPos tree = rider(c).relative(right);
			for (int y = 0; y < 4; y++) {
				beside(tree.above(y), Blocks.DARK_OAK_LOG);
			}
			for (Direction d : Direction.Plane.HORIZONTAL) {
				boolean long_ = d == in || d == right;
				beside(tree.above(long_ ? 3 : 2).relative(d), Blocks.DARK_OAK_FENCE);
				beside(tree.above(4).relative(d), Blocks.DARK_OAK_FENCE);
				if (long_) {
					beside(tree.above(3).relative(d, 2), Blocks.DARK_OAK_FENCE);
				}
			}
			beside(tree.above(4), Blocks.DARK_OAK_FENCE);
			sits();
			for (int i = 0; i < 2; i++) {
				BlockPos wood = rider(c).relative(out).relative(left, i);
				level.setBlock(wood, Blocks.SPRUCE_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, right.getAxis()), FLAGS);
			}
			beside(rider(c).relative(out).above(), Blocks.SPRUCE_LOG);
			// (Hob, and Perrin next to the tree)
			for (int i = 1; i <= 2; i++) {
				grave(third(c).relative(left, i * 2));
			}
		}

		/** The last rider, back against the thorn tree. */
		void sits() {
			level.setBlock(rider(c), BuiltInRegistries.BLOCK.getValue(JaymosKingdoms.id("old_skeleton")).defaultBlockState()
				.setValue(BlockStateProperties.HORIZONTAL_FACING, left), FLAGS);
		}

		void grave(BlockPos at) {
			beside(at, BuiltInRegistries.BLOCK.getValue(JaymosKingdoms.id("grave_mound")));
			beside(at.relative(in), Blocks.COBBLESTONE_WALL);
		}
	}

	/** The blocks of the table's line, from its middle {@code mid} out to {@code far}, at the table's height. */
	static List<BlockPos> line(BlockPos mid, int far) {
		double a = Math.toRadians(BEARING);
		List<BlockPos> line = new ArrayList<>();
		for (double r = 0.0; r <= far; r += 0.5) {
			BlockPos p = mid.offset((int)Math.round(Math.sin(a) * r), 0, (int)Math.round(Math.cos(a) * r));
			if (line.isEmpty() || !line.getLast().equals(p)) {
				line.add(p);
			}
		}
		return line;
	}

	/** What lies on the table: the spots over it. */
	static List<BlockPos> top(BlockPos mid) {
		List<BlockPos> top = new ArrayList<>();
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				if (x * x + z * z <= 5) {
					top.add(mid.offset(x, 1, z));
				}
			}
		}
		return top;
	}

	// ---- what is done there -----------------------------------------------------------------------------------------------

	/** The last rider is laid beside the other two, facing the same way. */
	private static void bury(ServerLevel level, City c) {
		level.setBlock(rider(c), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		new Builder(level, c).grave(third(c));
		level.playSound(null, third(c), SoundEvents.SHOVEL_FLATTEN.value(), SoundSource.BLOCKS, 1.0F, 0.8F);
		level.sendParticles(ParticleTypes.POOF, third(c).getX() + 0.5, third(c).getY() + 0.4, third(c).getZ() + 0.5, 10, 0.4, 0.1, 0.4, 0.01);
		set(level, c.rider(BURIED));
	}

	private static void light(ServerLevel level, City c) {
		level.setBlock(c.camp(), Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true), Block.UPDATE_ALL);
		level.playSound(null, c.camp(), SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
		set(level, c.rider(LIT));
	}

	/** Someone else comes to the camp for the first time: the last rider is as they were found, and the ash is back on the table. */
	private static void asFound(ServerLevel level) {
		City c = of(level);
		if (c == null || !c.camped() || !level.isLoaded(c.camp()) || !level.isLoaded(table(c)) || level.hasNearbyAlivePlayer(c.camp().getX(), c.camp().getY(), c.camp().getZ(), 40.0)) {
			return;
		}
		Builder b = new Builder(level, c);
		if (c.rider() == BURIED) {
			level.setBlock(third(c), Blocks.AIR.defaultBlockState(), FLAGS);
			level.setBlock(third(c).relative(c.back()), Blocks.AIR.defaultBlockState(), FLAGS);
			b.sits();
		}
		level.setBlock(c.camp(), Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false), FLAGS);
		for (BlockPos p : top(table(c))) {
			level.setBlock(p, b.ash(4), FLAGS);
		}
		set(level, c.rider(SITS));
	}

	/** Each second: whoever is at a step of the tale that is about this place, and what they have done about it. */
	private static void watch(ServerLevel level, City c) {
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			if (c.rider() != SITS && Tales.atStep(player, GoldenHand.TALE, "riders")) {
				asFound(level);
			} else if (Tales.atStep(player, GoldenHand.TALE, "rider")) {
				if (player.blockPosition().distSqr(c.camp()) > LEFT_CAMP * LEFT_CAMP) {
					Tales.reached(player, GoldenHand.TALE, "letter_left");
				} else if (level.getBlockState(c.camp()).is(Blocks.CAMPFIRE) && level.getBlockState(c.camp()).getValue(CampfireBlock.LIT)) {
					// (lit with their own flint and steel)
					set(level, c.rider(LIT));
					Tales.reached(player, GoldenHand.TALE, "letter_fire");
				}
			} else if (Tales.atStep(player, GoldenHand.TALE, "ash")) {
				BlockPos mid = table(c);
				if (player.blockPosition().distSqr(mid) < 100.0 && top(mid).stream().filter(p -> level.getBlockState(p).is(Disasters.ASH_LAYER)).count() <= ASH_LEFT) {
					Tales.reached(player, GoldenHand.TALE, "letter_ash");
				}
			} else if (Tales.atStep(player, GoldenHand.TALE, "line")) {
				BlockPos mid = table(c);
				if (level.isDarkOutside() && !level.isRaining() && player.position().distanceTo(Vec3.atBottomCenterOf(mid.above())) < AT_LINE) {
					point(level, player, Vec3.atCenterOf(mid.above()));
					Tales.reached(player, GoldenHand.TALE, "letter_line");
				}
			}
		}
	}

	/** Motes along the line and off its end into the sky, for {@code player} alone. */
	private static void point(ServerLevel level, ServerPlayer player, Vec3 from) {
		double a = Math.toRadians(BEARING), up = Math.toRadians(UP);
		Vec3 way = new Vec3(Math.sin(a) * Math.cos(up), Math.sin(up), Math.cos(a) * Math.cos(up));
		for (int i = 2; i < 60; i++) {
			Vec3 p = from.add(way.scale(i * 0.9));
			level.sendParticles(player, ParticleTypes.END_ROD, true, false, p.x, p.y, p.z, 1, 0.03, 0.03, 0.03, 0.0);
		}
		level.playSound(null, from.x, from.y, from.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, 0.6F);
	}
}
