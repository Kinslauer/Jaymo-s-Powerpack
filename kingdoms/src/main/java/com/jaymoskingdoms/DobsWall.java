package com.jaymoskingdoms;

import com.mojang.math.Transformation;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Where Dob works (docs/Solmeri-Quests-Plan.md, "The One Who Came Down"): a small barn on open ground near the farm of whoever
 * tells the tale, the wall he is building beside it, and the cart he carries about on his shoulder.
 * <p>The wall is a man's height and a half, of stones nobody from here could lift: begun when the tale opens, whole the evening
 * after, and lower by a course if he takes the top off to hide whose it is ({@link #stage}). A change is made while nobody is
 * looking, or after a minute all the same. It stays when the tale is over. Places of the tale ({@code "at": "wall"}, {@code "mark"})
 * are read off the layout ({@link #mark}).
 */
final class DobsWall {
	static final String TALE = "the_one_who_came_down";

	// ---- tuning ----
	/** How far from the asker the ground is looked for (blocks), and the most it may rise and fall. */
	static final int NEAREST = 24, FURTHEST = 72, ROUGH = 3;
	/** The ground it takes, from its middle: {@code x} and {@code z}. */
	static final int X0 = -10, X1 = 12, Z0 = -5, Z1 = 5, CLEAR = 9;
	/** The wall: from here to here, this far back, this high. */
	static final int WALL_X0 = -9, WALL_X1 = 3, WALL_Z = -3, HIGH = 3;
	/** The barn: its corners. */
	static final int BARN_X0 = 5, BARN_X1 = 11, BARN_Z = 3;
	/** The wall's stages: begun, whole, its top taken off. */
	static final int BEGUN = 0, WHOLE = 1, LOWERED = 2;
	/** Nobody this near sees it change; after this long (ticks) it does anyway. */
	static final double UNSEEN = 28.0;
	static final int WAITS = 1200;
	/** How many such farms are remembered. */
	static final int MOST = 60;
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
	private static final List<Block> STONES = List.of(Blocks.STONE, Blocks.COBBLESTONE, Blocks.ANDESITE, Blocks.POLISHED_ANDESITE, Blocks.MOSSY_COBBLESTONE);

	/** One: whose tale ({@code home}, where the asker stood), its middle, whether it stands (no ground for it: only a spot), how the wall is and is to be, since when. */
	record Farm(BlockPos home, BlockPos at, boolean stands, int stage, int wants, long since) {
		static final Codec<Farm> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("home").forGetter(Farm::home),
			BlockPos.CODEC.fieldOf("at").forGetter(Farm::at),
			Codec.BOOL.fieldOf("stands").forGetter(Farm::stands),
			Codec.INT.fieldOf("stage").forGetter(Farm::stage),
			Codec.INT.fieldOf("wants").forGetter(Farm::wants),
			Codec.LONG.fieldOf("since").forGetter(Farm::since)).apply(i, Farm::new));
	}

	private static final AttachmentType<List<Farm>> FARMS = AttachmentRegistry.create(JaymosKingdoms.id("dobs_walls"),
		builder -> builder.persistent(Farm.CODEC.listOf()));

	private DobsWall() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(DobsWall::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// (a piece of a cart left from before a restart)
			if (entity instanceof Display.BlockDisplay && entity.entityTags().contains(CART_TAG) && !PIECES.contains(entity.getUUID())) {
				entity.discard();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CARTS.clear();
			PIECES.clear();
		});
	}

	// ---- where it is -------------------------------------------------------------------------------------------------------

	/** The one near {@code home}, or null while there is none. */
	static @Nullable Farm of(ServerLevel level, BlockPos home) {
		for (Farm f : level.getAttachedOrElse(FARMS, List.of())) {
			if (f.home().equals(home)) {
				return f;
			}
		}
		return null;
	}

	/** The one near {@code home}: found and built now, if there is none and its land is there. */
	static @Nullable Farm wanted(ServerLevel level, BlockPos home) {
		Farm had = of(level, home);
		if (had != null || !level.isLoaded(home)) {
			return had;
		}
		BlockPos at = choose(level, home);
		Farm farm = new Farm(home, at == null ? spot(level, home) : at, at != null, BEGUN, BEGUN, level.getGameTime());
		if (at != null) {
			build(level, at);
		}
		keep(level, farm);
		return farm;
	}

	private static void keep(ServerLevel level, Farm farm) {
		List<Farm> all = new ArrayList<>(level.getAttachedOrElse(FARMS, List.of()));
		all.removeIf(f -> f.home().equals(farm.home()));
		all.add(farm);
		while (all.size() > MOST) {
			all.removeFirst();
		}
		level.setAttached(FARMS, List.copyOf(all));
	}

	/** A spot of {@code farm}'s: {@code wall}, in front of it, or {@code top}, on it. */
	static BlockPos mark(Farm farm, String mark) {
		return mark.equals("top") && farm.stands() ? farm.at().offset(-3, HIGH, WALL_Z) : farm.at();
	}

	/** With no ground for it: somewhere to stand a little way off. */
	static BlockPos spot(ServerLevel level, BlockPos home) {
		BlockPos off = home.offset(NEAREST, 0, 0);
		return Loaded.made(level, off) ? Construction.standable(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, off), 6) : home;
	}

	/** The evenest open ground near {@code home} nobody has built on, not too far off; null if there is none. */
	static @Nullable BlockPos choose(ServerLevel level, BlockPos home) {
		record Try(BlockPos at, int score) {
		}
		List<Try> tries = new ArrayList<>();
		for (int far = NEAREST; far <= FURTHEST; far += 8) {
			for (int turn = 0; turn < 24; turn++) {
				double a = turn * Math.PI / 12.0;
				int x = home.getX() + (int)Math.round(Math.cos(a) * far), z = home.getZ() + (int)Math.round(Math.sin(a) * far);
				if (!Loaded.made(level, x + X0, z + Z0, x + X1, z + Z1)) {
					continue;
				}
				int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, sum = 0, n = 0;
				for (int dx = X0; dx <= X1; dx += 4) {
					for (int dz = Z0; dz <= Z1; dz += 5) {
						int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + dx, z + dz);
						low = Math.min(low, y);
						high = Math.max(high, y);
						sum += y;
						n++;
					}
				}
				if (high - low <= ROUGH && Math.abs(low - home.getY()) <= 16) {
					tries.add(new Try(new BlockPos(x, Math.round((float)sum / n), z), (high - low) * 24 + far));
				}
			}
		}
		tries.sort(Comparator.comparingInt(Try::score));
		for (Try t : tries) {
			if (open(level, t.at())) {
				return t.at();
			}
		}
		return null;
	}

	/** Whether all of the ground at {@code at} is wild and dry: earth, sand or stone, with nothing standing on it. */
	private static boolean open(ServerLevel level, BlockPos at) {
		for (int dx = X0; dx <= X1; dx++) {
			for (int dz = Z0; dz <= Z1; dz++) {
				int x = at.getX() + dx, z = at.getZ() + dz;
				BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
				BlockState under = level.getBlockState(top.below());
				if (Math.abs(top.getY() - at.getY()) > ROUGH || !level.getFluidState(top).isEmpty() || !level.getFluidState(top.below()).isEmpty()
					|| !(under.is(BlockTags.DIRT) || under.is(BlockTags.SAND) || under.is(BlockTags.BASE_STONE_OVERWORLD) || under.is(Blocks.GRASS_BLOCK) || under.is(Blocks.GRAVEL)
						|| under.is(Blocks.SNOW_BLOCK))
					|| level.getBlockState(top.above()).is(BlockTags.LEAVES)) {
					return false;
				}
			}
		}
		return true;
	}

	// ---- laid out -----------------------------------------------------------------------------------------------------------

	static void set(ServerLevel level, BlockPos at, int x, int y, int z, BlockState state) {
		level.setBlock(at.offset(x, y, z), state, FLAGS);
	}

	/** The ground evened, the barn put up and the wall begun, with {@code at} its middle. */
	static void build(ServerLevel level, BlockPos at) {
		even(level, at);
		barn(level, at);
		wall(level, at, BEGUN);
	}

	/** The ground of one with {@code at} its middle, cleared and level. */
	static void even(ServerLevel level, BlockPos at) {
		for (int x = X0; x <= X1; x++) {
			for (int z = Z0; z <= Z1; z++) {
				BlockPos column = at.offset(x, 0, z);
				for (int y = CLEAR; y >= 0; y--) {
					BlockPos p = column.above(y);
					if (!level.getBlockState(p).isAir()) {
						level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
					}
				}
				boolean grass = level.getBlockState(column.below()).isAir() || !level.getBlockState(column.below()).getFluidState().isEmpty();
				for (int y = 1; y <= ROUGH + 2; y++) {
					BlockPos p = column.below(y);
					if (level.getBlockState(p).isCollisionShapeFullBlock(level, p)) {
						break;
					}
					level.setBlock(p, (y == 1 && grass ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), FLAGS);
				}
			}
		}
	}

	static void barn(ServerLevel level, BlockPos at) {
		BlockState boards = Blocks.SPRUCE_PLANKS.defaultBlockState(), post = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
		BlockState slope = Blocks.DARK_OAK_STAIRS.defaultBlockState();
		for (int x = BARN_X0; x <= BARN_X1; x++) {
			for (int z = -BARN_Z; z <= BARN_Z; z++) {
				boolean end = x == BARN_X0 || x == BARN_X1, side = Math.abs(z) == BARN_Z;
				set(level, at, x, -1, z, (Math.floorMod(x * 7 + z * 3, 4) == 0 ? Blocks.COARSE_DIRT : Blocks.PACKED_MUD).defaultBlockState());
				// (open to the yard; the boards of either end go up under the roof)
				int top = 3 + BARN_Z - Math.abs(z);
				for (int y = 0; y <= top; y++) {
					if (end && side && y <= 3) {
						set(level, at, x, y, z, post);
					} else if (side && y <= 3 || x == BARN_X1 || end && y >= 4) {
						set(level, at, x, y, z, boards);
					}
				}
			}
		}
		for (int x = BARN_X0 - 1; x <= BARN_X1 + 1; x++) {
			for (int out = BARN_Z + 1; out >= 1; out--) {
				int y = 3 + BARN_Z + 1 - out;
				set(level, at, x, y, -out, slope.setValue(StairBlock.FACING, Direction.SOUTH));
				set(level, at, x, y, out, slope.setValue(StairBlock.FACING, Direction.NORTH));
			}
			set(level, at, x, 4 + BARN_Z, 0, Blocks.DARK_OAK_SLAB.defaultBlockState());
		}
		set(level, at, 8, 3 + BARN_Z, 0, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
		for (int[] hay : new int[][] {{10, 0, -2}, {10, 0, -1}, {10, 1, -2}, {9, 0, -2}, {10, 0, 2}}) {
			set(level, at, hay[0], hay[1], hay[2], Blocks.HAY_BLOCK.defaultBlockState());
		}
		set(level, at, 6, 0, 2, Blocks.CAULDRON.defaultBlockState());
	}

	/** Whether the wall has a stone {@code x} along and {@code y} up at {@code stage}. */
	static boolean stone(int x, int y, int stage) {
		return switch (stage) {
			case WHOLE -> true;
			case LOWERED -> y < HIGH - 1;
			default -> y == 0 || x <= -4 || x <= -1 && y < 2;
		};
	}

	/** The stones of the wall as {@code stage} has them; only its own are taken away, and nothing else is built over. */
	static void wall(ServerLevel level, BlockPos at, int stage) {
		for (int x = WALL_X0; x <= WALL_X1; x++) {
			for (int y = 0; y < HIGH; y++) {
				BlockPos p = at.offset(x, y, WALL_Z);
				BlockState there = level.getBlockState(p);
				if (stone(x, y, stage)) {
					if (there.canBeReplaced()) {
						level.setBlock(p, STONES.get(Math.floorMod(x * 31 + y * 17 + x * y * 5, STONES.size())).defaultBlockState(), FLAGS);
					}
				} else if (STONES.contains(there.getBlock())) {
					level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
				}
			}
		}
		// (what isn't up yet, or has come down, lies by the end of it)
		for (int[] by : new int[][] {{4, 0, -2}, {3, 0, -1}, {4, 0, -1}}) {
			BlockPos p = at.offset(by[0], by[1], by[2]);
			boolean lies = stage != WHOLE;
			if (lies && level.getBlockState(p).canBeReplaced()) {
				level.setBlock(p, STONES.get(by[0] - by[2] - 4).defaultBlockState(), FLAGS);
			} else if (!lies && STONES.contains(level.getBlockState(p).getBlock())) {
				level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
			}
		}
	}

	/** The wall near {@code home} is to be at {@code stage}. */
	static void stage(ServerLevel level, BlockPos home, int stage) {
		Farm f = wanted(level, home);
		if (f != null && f.wants() != stage) {
			keep(level, new Farm(f.home(), f.at(), f.stands(), f.stage(), stage, level.getGameTime()));
		}
	}

	private static void tick(MinecraftServer server) {
		carts();
		if (server.getTickCount() % 20 != 9) {
			return;
		}
		ServerLevel level = Factions.level(server);
		for (Farm f : level.getAttachedOrElse(FARMS, List.of())) {
			if (f.stage() == f.wants() || !Loaded.made(level, f.at().offset(X0, 0, Z0), f.at().offset(X1, 0, Z1))) {
				continue;
			}
			Vec3 at = Vec3.atCenterOf(f.at());
			if (level.getGameTime() - f.since() < WAITS && level.getNearestPlayer(at.x, at.y, at.z, UNSEEN, false) != null) {
				continue;
			}
			if (f.stands()) {
				wall(level, f.at(), f.wants());
			}
			keep(level, new Farm(f.home(), f.at(), f.stands(), f.wants(), f.wants(), f.since()));
		}
		for (ServerPlayer player : level.players()) {
			// (he has the cart up for as long as he is looking for its wheel)
			Mob dob = Tales.atStep(player, TALE, "cart") ? CameDown.who(player, TALE, "dob") : null;
			if (dob != null && dob.distanceToSqr(player) < 64.0 * 64.0) {
				lift(level, dob);
			}
		}
	}

	// ---- the cart ----------------------------------------------------------------------------------------------------------

	static final String CART_TAG = "jaymoskingdoms_dobs_cart";
	/** On the shoulder: this high over his feet, this far to the side. Set down: this far to the side; gone after this long (ticks). */
	static final double UP = 1.62, SIDE = 0.35, BESIDE = 1.6;
	static final int LEFT = 20 * 60 * 10;

	/** One piece: its block, its middle in the cart (across, up, along), its size, and how far it is turned about the axle (degrees). */
	record Piece(BlockState state, Vector3f at, Vector3f size, float turn) {
	}

	private static final List<Piece> CART = List.of(
		new Piece(Blocks.SPRUCE_PLANKS.defaultBlockState(), new Vector3f(0.0F, 0.30F, 0.0F), new Vector3f(0.9F, 0.08F, 1.5F), 0.0F),
		new Piece(Blocks.SPRUCE_PLANKS.defaultBlockState(), new Vector3f(-0.42F, 0.50F, 0.0F), new Vector3f(0.06F, 0.34F, 1.5F), 0.0F),
		new Piece(Blocks.SPRUCE_PLANKS.defaultBlockState(), new Vector3f(0.42F, 0.50F, 0.0F), new Vector3f(0.06F, 0.34F, 1.5F), 0.0F),
		new Piece(Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), new Vector3f(-0.36F, 0.30F, 1.1F), new Vector3f(0.07F, 0.07F, 0.9F), 0.0F),
		new Piece(Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), new Vector3f(0.36F, 0.30F, 1.1F), new Vector3f(0.07F, 0.07F, 0.9F), 0.0F),
		// (its one wheel)
		new Piece(Blocks.DARK_OAK_PLANKS.defaultBlockState(), new Vector3f(0.52F, 0.32F, 0.0F), new Vector3f(0.08F, 0.6F, 0.6F), 0.0F),
		new Piece(Blocks.DARK_OAK_PLANKS.defaultBlockState(), new Vector3f(0.52F, 0.32F, 0.0F), new Vector3f(0.09F, 0.6F, 0.6F), 45.0F),
		new Piece(Blocks.HAY_BLOCK.defaultBlockState(), new Vector3f(0.0F, 0.64F, -0.35F), new Vector3f(0.7F, 0.6F, 0.7F), 0.0F),
		new Piece(Blocks.BARREL.defaultBlockState(), new Vector3f(-0.1F, 0.62F, 0.4F), new Vector3f(0.5F, 0.56F, 0.5F), 0.0F));

	private static final class Cart {
		final List<Display.BlockDisplay> pieces = new ArrayList<>();
		/** When it is taken away, once it has been set down; 0 while he has it up. */
		long until;
	}

	private static final Map<Mob, Cart> CARTS = new IdentityHashMap<>();
	private static final Set<UUID> PIECES = new HashSet<>();

	/** {@code dob} has the cart on his shoulder. */
	static void lift(ServerLevel level, Mob dob) {
		if (CARTS.containsKey(dob)) {
			return;
		}
		Cart cart = new Cart();
		CARTS.put(dob, cart);
		cart.pieces.addAll(made(level, CART));
		follow(dob, cart);
		cart.pieces.forEach(level::addFreshEntity);
	}

	/** The pieces of a cart, not in the world yet; never kept with it. */
	static List<Display.BlockDisplay> made(ServerLevel level, List<Piece> of) {
		List<Display.BlockDisplay> out = new ArrayList<>();
		for (Piece p : of) {
			Display.BlockDisplay d = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
			d.setBlockState(p.state());
			d.addTag(CART_TAG);
			d.setPosRotInterpolationDuration(2);
			Quaternionf turn = new Quaternionf().rotateX((float)Math.toRadians(p.turn()));
			Vector3f corner = new Vector3f(p.size()).mul(-0.5F).rotate(turn).add(p.at());
			d.setTransformation(new Transformation(corner, turn, new Vector3f(p.size()), new Quaternionf()));
			PIECES.add(d.getUUID());
			out.add(d);
		}
		return out;
	}

	static void gone(List<Display.BlockDisplay> pieces) {
		for (Display.BlockDisplay d : pieces) {
			PIECES.remove(d.getUUID());
			d.discard();
		}
	}

	private static void follow(Mob dob, Cart cart) {
		Vec3 at = side(dob, SIDE).add(0.0, UP, 0.0);
		for (Display.BlockDisplay d : cart.pieces) {
			d.snapTo(at.x, at.y, at.z, dob.yBodyRot, 0.0F);
		}
	}

	private static Vec3 side(Mob dob, double far) {
		float yaw = dob.yBodyRot * Mth.DEG_TO_RAD;
		return dob.position().add(-Mth.cos(yaw) * far, 0.0, -Mth.sin(yaw) * far);
	}

	private static void carts() {
		for (Iterator<Map.Entry<Mob, Cart>> it = CARTS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Mob, Cart> e = it.next();
			Mob dob = e.getKey();
			Cart cart = e.getValue();
			if (!(dob.level() instanceof ServerLevel level)) {
				continue;
			}
			long now = level.getGameTime();
			if (dob.isRemoved() || cart.until != 0L && now > cart.until || cart.pieces.stream().anyMatch(Display.BlockDisplay::isRemoved)) {
				gone(cart.pieces);
				it.remove();
			} else if (cart.until == 0L) {
				follow(dob, cart);
				if (dob.tickCount % 10 == 0 && level.players().stream().noneMatch(p -> Tales.atStep(p, TALE, "cart"))) {
					setDown(level, dob, cart, now);
				}
			}
		}
	}

	/** Put down beside him, slowly, on the wheel it has. */
	private static void setDown(ServerLevel level, Mob dob, Cart cart, long now) {
		cart.until = now + LEFT;
		Vec3 at = side(dob, BESIDE);
		BlockPos ground = Construction.standable(level, BlockPos.containing(at.x, dob.getY(), at.z), 2);
		for (Display.BlockDisplay d : cart.pieces) {
			d.setPosRotInterpolationDuration(30);
			d.snapTo(at.x, ground.getY(), at.z, dob.yBodyRot, 0.0F);
		}
		level.playSound(null, at.x, ground.getY(), at.z, SoundEvents.WOOD_PLACE, SoundSource.NEUTRAL, 1.0F, 0.6F);
	}
}
