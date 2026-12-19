package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.ButterfingersCompat;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The survivors' holdouts (docs/Butterfingers-Faction-Plan.md, patches 2 and 4; Andy: "the holdouts make bases inside the
 * buildings and have their own defended encampments with turrets and farms").
 * <p>
 * <b>Where.</b> The city is cut into {@link #CELL}-block squares; most of them ({@link #CHANCE}) have one holdout, near a
 * spot fixed by the square ({@link #anchor}), so a world's holdouts are always in the same places and old futures get
 * them too. When a player comes within {@link #BUILD_NEAR} of a square's spot and the ground round it is loaded and has
 * been ruined ({@link FutureRuins#done}), the holdout is raised once and remembered on the spot's chunk ({@link #HOLDOUT}):
 * <ul>
 * <li>its <b>core</b>: the ground floor of a building near the spot (a room at street level with a roof well over it),
 * where the survivors live and keep their stores;</li>
 * <li>its <b>encampment</b> out on the street before it: a fire, a barricade ring with a gap toward the building,
 * lanterns on posts, and two crop plots watered from the middle;</li>
 * <li>its people ({@link FutureSurvivors#make}), {@link #PEOPLE_MIN}-{@link #PEOPLE_MAX} of them;</li>
 * <li>with Butterfingers (patch 4), its defences on the survivors' side: Sentry Turrets on the ring, a Missile Battery on
 * the roof if it's flat, a camera over the camp with a monitor inside, a Servo Arm between the stores, a Crop Bot dock by
 * the crops and two Spider Quads on guard; and (patch 5, {@link FutureSurvivorMachines}) a crewed Cradle, a Nightjar, a
 * jacketed survivor and a train at a short siding.</li>
 * </ul>
 * <b>Keeping it.</b> A holdout down to {@link #FEW} people takes in {@link #NEWCOMERS} more, no more than once a day
 * ({@link #REFILL}). A stranger who walks into the core is turned back ({@link #KEEP_OUT}) until the survivors trust them.
 */
public final class FutureHoldouts {
	/** A built holdout: its core (inside), its camp (the fire), and when it last took people in (game time). */
	public record Holdout(BlockPos core, BlockPos camp, long refilled) {
		public static final Codec<Holdout> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("core").forGetter(Holdout::core),
			BlockPos.CODEC.fieldOf("camp").forGetter(Holdout::camp),
			Codec.LONG.fieldOf("refilled").forGetter(Holdout::refilled)).apply(i, Holdout::new));
	}

	/** On a square's spot chunk: its holdout once raised. */
	public static final AttachmentType<Holdout> HOLDOUT = AttachmentRegistry.create(JaymosPowers.id("future_holdout"),
		builder -> builder.persistent(Holdout.CODEC));
	/** On a square's spot chunk: looked at, and no building there would do (so it isn't looked at again). */
	public static final AttachmentType<Boolean> NONE_FIT = AttachmentRegistry.create(JaymosPowers.id("future_holdout_none_2"),
		builder -> builder.persistent(Codec.BOOL));
	/**
	 * The old mark of a square looked at and passed over, kept registered only so saved chunks still read. It was set
	 * wherever moss carpets on the street failed the camp's check ({@link #clear} took a carpet for a wall), which was most
	 * of the city: every square is looked at again under {@link #NONE_FIT}.
	 */
	public static final AttachmentType<Boolean> OLD_NONE_FIT = AttachmentRegistry.create(JaymosPowers.id("future_holdout_none"),
		builder -> builder.persistent(Codec.BOOL));
	/** Thinner than this (blocks) is walked over, not round: a carpet, a snow layer, a pressure plate. */
	static final double THIN = 0.2;

	/** The squares' size (blocks), and the share of them with a holdout. */
	static final int CELL = 256;
	static final float CHANCE = 0.75F;
	/** A square's spot sits this far in from its edges at least (blocks). */
	static final int MARGIN = 48;
	/** A holdout is raised once a player is this near its spot (blocks), and only with the ground this far round loaded (chunks). */
	static final double BUILD_NEAR = 96.0;
	static final int LOADED_ROUND = 2;
	/** How far round the spot it looks for a building and a street (blocks). */
	static final int SEARCH = 24;
	/** A core: a building is this much taller than the street over it, and its room has at least this many floor columns in a 5x5. */
	static final int ROOFED = 4, ROOM = 12;
	/** A camp: open street this far from the core (blocks), with this many open columns in a 9x9 round the fire. */
	static final int CAMP_MIN = 5, CAMP_MAX = 16, OPEN = 50;
	/** The barricade ring's radius, the gap toward the core (degrees either side), the lantern posts' radius. */
	static final double RING = 6.0, GATE = 30.0, POSTS = 4.0;
	/** The crop plots: their centres this far either side of the fire, across the line to the core. */
	static final int PLOT_OFF = 3;
	/** How many live there at first, and newcomers. */
	static final int PEOPLE_MIN = 4, PEOPLE_MAX = 6, FEW = 2, NEWCOMERS = 2;
	/** People are counted this far round the core; newcomers come no more than once in this long (ticks): a day. */
	static final double COUNT_RANGE = 40.0;
	static final long REFILL = 24000L;
	/** A stranger this near the core is turned back, with a word at most this often (ticks). */
	static final double KEEP_OUT = 6.0;
	static final int WARN_EVERY = 100;

	private static final Map<UUID, Long> WARNED = new HashMap<>();

	private FutureHoldouts() {
	}

	// ---------------------------------------------------------------- where

	/** The spot of the square holding block ({@code x}, {@code z}), or null if that square has no holdout. */
	static @Nullable BlockPos anchor(ServerLevel level, int cellX, int cellZ) {
		long h = level.getSeed() ^ cellX * 0x9E3779B97F4A7C15L ^ cellZ * 0xC2B2AE3D27D4EB4FL ^ 0x484F4C444F5554L;
		RandomSource random = RandomSource.create(h);
		if (random.nextFloat() >= CHANCE) {
			return null;
		}
		int x = cellX * CELL + MARGIN + random.nextInt(CELL - 2 * MARGIN);
		int z = cellZ * CELL + MARGIN + random.nextInt(CELL - 2 * MARGIN);
		return new BlockPos(x, 0, z);
	}

	/**
	 * With the hordes' check (every 2 s for each player in the future): raises the holdouts near {@code player} not yet
	 * raised, takes in newcomers where few are left, and keeps a stranger out of a core.
	 */
	static void check(ServerLevel level, ServerPlayer player) {
		int cx = Math.floorDiv(player.getBlockX(), CELL), cz = Math.floorDiv(player.getBlockZ(), CELL);
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				BlockPos spot = anchor(level, cx + dx, cz + dz);
				// (the Tinkerer's ruined workshop keeps its own street: no holdout beside it)
				if (spot == null || TinkererWorkshop.near(level, spot, TinkererWorkshop.KEEP_CLEAR) || Mth.square(spot.getX() + 0.5 - player.getX()) + Mth.square(spot.getZ() + 0.5 - player.getZ()) > BUILD_NEAR * BUILD_NEAR) {
					continue;
				}
				ChunkPos pos = ChunkPos.containing(spot);
				if (!(level.getChunkSource().getChunkNow(pos.x(), pos.z()) instanceof LevelChunk chunk)) {
					continue;
				}
				Holdout holdout = chunk.getAttached(HOLDOUT);
				if (holdout != null) {
					keep(level, chunk, holdout, player);
					// (the rooftops) its people have taken to the roof over it too
					FutureRoofs.overHoldout(level, chunk, holdout);
				} else if (!Boolean.TRUE.equals(chunk.getAttached(NONE_FIT)) && ready(level, pos)) {
					raise(level, chunk, spot);
				}
			}
		}
	}

	/** The ground round {@code pos} is loaded, and the ruins have had their way with it (so they won't undo the camp). */
	static boolean ready(ServerLevel level, ChunkPos pos) {
		if (!FutureCities.LOADED && !FutureRuins.onIsland(pos) && !FutureStrand.covers(pos)) {
			return false;
		}
		for (int dx = -LOADED_ROUND; dx <= LOADED_ROUND; dx++) {
			for (int dz = -LOADED_ROUND; dz <= LOADED_ROUND; dz++) {
				if (!(level.getChunkSource().getChunkNow(pos.x() + dx, pos.z() + dz) instanceof LevelChunk c) || !FutureRuins.done(c)) {
					return false;
				}
			}
		}
		return true;
	}

	// ---------------------------------------------------------------- keeping one

	private static void keep(ServerLevel level, LevelChunk chunk, Holdout holdout, ServerPlayer player) {
		BlockPos core = holdout.core();
		if (player.distanceToSqr(Vec3.atBottomCenterOf(core)) > COUNT_RANGE * COUNT_RANGE) {
			return;
		}
		List<Mob> people = FutureSurvivors.near(level, core, COUNT_RANGE);
		long now = level.getGameTime();
		if (people.size() <= FEW && now - holdout.refilled() >= REFILL) {
			for (int i = 0; i < NEWCOMERS; i++) {
				FutureSurvivors.make(level, Vec3.atBottomCenterOf(holdout.camp()).add(level.getRandom().nextInt(3) - 1, 0.0, level.getRandom().nextInt(3) - 1),
					level.getRandom().nextFloat() * 360.0F, core);
			}
			chunk.setAttached(HOLDOUT, new Holdout(core, holdout.camp(), now));
			chunk.markUnsaved();
		}
		// a stranger in the core is turned back (the trusted come and go)
		if (!people.isEmpty() && !FutureSurvivors.trusted(player) && !player.isCreative() && !player.isSpectator()
			&& player.distanceToSqr(Vec3.atBottomCenterOf(core)) < KEEP_OUT * KEEP_OUT) {
			Vec3 out = player.position().subtract(Vec3.atBottomCenterOf(core)).multiply(1.0, 0.0, 1.0);
			out = out.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : out.normalize();
			player.setDeltaMovement(out.x * 0.9, 0.3, out.z * 0.9);
			player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(player.getId(), player.getDeltaMovement()));
			if (now - WARNED.getOrDefault(player.getUUID(), -WARN_EVERY * 2L) >= WARN_EVERY) {
				WARNED.put(player.getUUID(), now);
				Mob nearest = people.get(0);
				for (Mob m : people) {
					if (m.distanceToSqr(player) < nearest.distanceToSqr(player)) {
						nearest = m;
					}
				}
				FutureSurvivors.say(level, player, nearest, "keep_out");
			}
		}
	}

	// ---------------------------------------------------------------- raising one

	/** Raises the holdout of the square whose spot is {@code spot}, or marks the square as having none that fits. */
	private static void raise(ServerLevel level, LevelChunk chunk, BlockPos spot) {
		RandomSource random = RandomSource.create(spot.asLong() ^ level.getSeed());
		int street = street(level, spot);
		BlockPos core = core(level, spot, street);
		BlockPos camp = core == null ? null : camp(level, core, street);
		if (core == null || camp == null) {
			chunk.setAttached(NONE_FIT, true);
			chunk.markUnsaved();
			return;
		}
		chunk.setAttached(HOLDOUT, new Holdout(core, camp, level.getGameTime()));
		chunk.markUnsaved();
		double gate = Math.atan2(core.getZ() - camp.getZ(), core.getX() - camp.getX());
		build(level, core, camp, gate, random);
		int people = PEOPLE_MIN + random.nextInt(PEOPLE_MAX - PEOPLE_MIN + 1);
		List<Mob> made = new ArrayList<>();
		for (int i = 0; i < people; i++) {
			BlockPos at = i % 2 == 0 ? camp.offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2) : core;
			if (!open(level, at.getX(), at.getZ(), street) && !inside(level, at.getX(), at.getZ(), street)) {
				at = camp;
			}
			Mob man = FutureSurvivors.make(level, Vec3.atBottomCenterOf(at), random.nextFloat() * 360.0F, core);
			if (man != null) {
				made.add(man);
			}
		}
		defences(level, core, camp, street, gate, random);
		FutureSurvivorMachines.outfit(level, core, camp, street, gate, made, random);
	}

	/** The street's height round {@code spot}: the commonest ground height (the top of the heightmap) in the search square. */
	static int street(ServerLevel level, BlockPos spot) {
		Map<Integer, Integer> counts = new HashMap<>();
		for (int x = -SEARCH; x <= SEARCH; x += 2) {
			for (int z = -SEARCH; z <= SEARCH; z += 2) {
				counts.merge(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spot.getX() + x, spot.getZ() + z), 1, Integer::sum);
			}
		}
		int best = level.getSeaLevel(), most = -1;
		for (Map.Entry<Integer, Integer> e : counts.entrySet()) {
			if (e.getValue() > most) {
				most = e.getValue();
				best = e.getKey();
			}
		}
		return best;
	}

	/** Standing room at street level here: firm floor, two clear blocks over it, no water. */
	private static boolean standing(ServerLevel level, int x, int z, int street) {
		BlockPos floor = new BlockPos(x, street - 1, z);
		return level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP) && clear(level, floor.above()) && clear(level, floor.above(2));
	}

	/** Room to stand in at {@code pos}: nothing to bump into (a carpet or other thin cover is stood on), and no water. */
	static boolean clear(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!state.getFluidState().isEmpty()) {
			return false;
		}
		net.minecraft.world.phys.shapes.VoxelShape shape = state.getCollisionShape(level, pos);
		return shape.isEmpty() || shape.max(Direction.Axis.Y) <= THIN;
	}

	/** A floor column inside a building at street level (a roof well over it). */
	static boolean inside(ServerLevel level, int x, int z, int street) {
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) > street + ROOFED && standing(level, x, z, street)
			&& clear(level, new BlockPos(x, street + 2, z));
	}

	/** An open street column (sky over it). */
	static boolean open(ServerLevel level, int x, int z, int street) {
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) == street && standing(level, x, z, street);
	}

	/** The core: the room at street level nearest the spot, big enough to live in. */
	static @Nullable BlockPos core(ServerLevel level, BlockPos spot, int street) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (int x = -SEARCH; x <= SEARCH; x++) {
			for (int z = -SEARCH; z <= SEARCH; z++) {
				int wx = spot.getX() + x, wz = spot.getZ() + z;
				double d = x * x + z * z;
				if (d >= bestD || !inside(level, wx, wz, street)) {
					continue;
				}
				int room = 0;
				for (int a = -2; a <= 2; a++) {
					for (int b = -2; b <= 2; b++) {
						if (inside(level, wx + a, wz + b, street)) {
							room++;
						}
					}
				}
				if (room >= ROOM) {
					bestD = d;
					best = new BlockPos(wx, street, wz);
				}
			}
		}
		return best;
	}

	/** The camp: the open stretch of street nearest the core with room for a fire, a ring and the crops. */
	private static @Nullable BlockPos camp(ServerLevel level, BlockPos core, int street) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (int x = -CAMP_MAX; x <= CAMP_MAX; x++) {
			for (int z = -CAMP_MAX; z <= CAMP_MAX; z++) {
				double d = x * x + z * z;
				if (d < CAMP_MIN * CAMP_MIN || d > CAMP_MAX * CAMP_MAX || d >= bestD) {
					continue;
				}
				int wx = core.getX() + x, wz = core.getZ() + z;
				if (!open(level, wx, wz, street)) {
					continue;
				}
				int room = 0;
				for (int a = -4; a <= 4; a++) {
					for (int b = -4; b <= 4; b++) {
						if (open(level, wx + a, wz + b, street)) {
							room++;
						}
					}
				}
				if (room >= OPEN) {
					bestD = d;
					best = new BlockPos(wx, street, wz);
				}
			}
		}
		return best;
	}

	/** The encampment: the fire, the ring, the lantern posts, the crops, the stores. */
	private static void build(ServerLevel level, BlockPos core, BlockPos camp, double gate, RandomSource random) {
		int street = camp.getY();
		set(level, camp, Blocks.CAMPFIRE.defaultBlockState());
		// the ring: walls, barrels and hay, with a gap toward the building
		Block[] ring = {Blocks.MOSSY_COBBLESTONE_WALL, Blocks.BARREL, Blocks.COBBLESTONE_WALL, Blocks.HAY_BLOCK};
		int r = Mth.ceil(RING) + 1;
		int n = 0;
		for (int x = -r; x <= r; x++) {
			for (int z = -r; z <= r; z++) {
				double d = Math.sqrt(x * x + z * z);
				if (Math.abs(d - RING) >= 0.5 || facing(x, z, gate) < GATE || !open(level, camp.getX() + x, camp.getZ() + z, street)) {
					continue;
				}
				set(level, camp.offset(x, 0, z), ring[(n++ / 2) % ring.length].defaultBlockState());
			}
		}
		// lantern posts
		for (int i = 0; i < 4; i++) {
			double a = gate + Math.PI / 4.0 + i * Math.PI / 2.0;
			int x = (int)Math.round(Math.cos(a) * POSTS), z = (int)Math.round(Math.sin(a) * POSTS);
			if (open(level, camp.getX() + x, camp.getZ() + z, street)) {
				set(level, camp.offset(x, 0, z), Blocks.OAK_FENCE.defaultBlockState());
				set(level, camp.offset(x, 1, z), Blocks.LANTERN.defaultBlockState());
			}
		}
		// two crop plots, across the line to the core, watered from the middle
		double across = gate + Math.PI / 2.0;
		for (int side = -1; side <= 1; side += 2) {
			BlockPos centre = camp.offset((int)Math.round(Math.cos(across) * PLOT_OFF * side), 0, (int)Math.round(Math.sin(across) * PLOT_OFF * side));
			plot(level, centre, street, random);
		}
		// the stores inside: two chests either side of the core (the Servo Arm stands between them with Butterfingers)
		stores(level, core.east(), random);
		stores(level, core.west(), random);
		set(level, core.north(), Blocks.CRAFTING_TABLE.defaultBlockState());
	}

	/** How far round from the gate's bearing ({@code gate}, radians) the offset ({@code x}, {@code z}) lies, in degrees. */
	private static double facing(int x, int z, double gate) {
		double a = Math.atan2(z, x) - gate;
		a = Math.atan2(Math.sin(a), Math.cos(a));
		return Math.abs(Math.toDegrees(a));
	}

	/** A 3x3 plot: water in the middle, farmland round it, crops part grown. */
	private static void plot(ServerLevel level, BlockPos centre, int street, RandomSource random) {
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				if (!open(level, centre.getX() + x, centre.getZ() + z, street)) {
					return;
				}
			}
		}
		CropBlock[] crops = {(CropBlock)Blocks.WHEAT, (CropBlock)Blocks.CARROTS, (CropBlock)Blocks.POTATOES, (CropBlock)Blocks.BEETROOTS};
		CropBlock crop = crops[random.nextInt(crops.length)];
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				BlockPos ground = new BlockPos(centre.getX() + x, street - 1, centre.getZ() + z);
				if (x == 0 && z == 0) {
					set(level, ground, Blocks.WATER.defaultBlockState());
					continue;
				}
				set(level, ground, Blocks.FARMLAND.defaultBlockState());
				set(level, ground.above(), crop.getStateForAge(random.nextInt(crop.getMaxAge() + 1)));
			}
		}
	}

	/** A chest of the holdout's stores, if there's floor for it. */
	private static void stores(ServerLevel level, BlockPos at, RandomSource random) {
		if (!standing(level, at.getX(), at.getZ(), at.getY())) {
			return;
		}
		set(level, at, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH));
		if (level.getBlockEntity(at) instanceof Container chest) {
			ItemStack[] stock = {new ItemStack(Items.BREAD, 2 + random.nextInt(5)), new ItemStack(Items.CARROT, 3 + random.nextInt(6)),
				new ItemStack(Items.WHEAT_SEEDS, 4 + random.nextInt(8)), new ItemStack(Items.TORCH, 4 + random.nextInt(8)),
				new ItemStack(Items.REDSTONE, 2 + random.nextInt(6)), new ItemStack(Items.IRON_NUGGET, 3 + random.nextInt(9))};
			for (int i = 0; i < stock.length; i++) {
				if (random.nextInt(3) != 0) {
					chest.setItem(random.nextInt(chest.getContainerSize()), stock[i]);
				}
			}
		}
	}

	private static void set(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_ALL);
	}

	// ---------------------------------------------------------------- the defences (patch 4, with Butterfingers)

	/**
	 * The holdout's own defences, set on the survivors' side (Butterfingers' machines shoot what {@code ButterfingersCompat}
	 * says): Sentry Turrets on the ring, a Missile Battery on the roof if there's a flat 3x3 for it, a camera on a post
	 * over the camp and its monitor inside, a Servo Arm between the stores, a Crop Bot dock by a plot, two Spider Quads.
	 */
	private static void defences(ServerLevel level, BlockPos core, BlockPos camp, int street, double gate, RandomSource random) {
		if (ButterfingersCompat.item("sentry_turret") == null) {
			return;
		}
		// turrets: three round the ring, away from the gate
		for (int i = 0; i < 3; i++) {
			double a = gate + Math.PI * (2.0 / 3.0) * (i + 0.5);
			BlockPos at = camp.offset((int)Math.round(Math.cos(a) * (RING - 1.0)), 0, (int)Math.round(Math.sin(a) * (RING - 1.0)));
			if (open(level, at.getX(), at.getZ(), street)) {
				ButterfingersCompat.place(level, "sentry_turret", at, Direction.fromYRot(Math.toDegrees(a) - 90.0));
			}
		}
		// a missile battery on the building's roof, where it's flat (its own placing checks the 3x3)
		int roof = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, core.getX(), core.getZ());
		battery:
		for (int x = -3; x <= 3; x++) {
			for (int z = -3; z <= 3; z++) {
				BlockPos top = new BlockPos(core.getX() + x, roof, core.getZ() + z);
				if (flat(level, top) && ButterfingersCompat.place(level, "missile_battery", top, Direction.NORTH)) {
					break battery;
				}
			}
		}
		// a camera on a post over the camp, its monitor inside by the stores
		BlockPos post = camp.offset((int)Math.round(Math.cos(gate + Math.PI) * 2.0), 0, (int)Math.round(Math.sin(gate + Math.PI) * 2.0));
		if (open(level, post.getX(), post.getZ(), street)) {
			set(level, post, Blocks.OAK_FENCE.defaultBlockState());
			set(level, post.above(), Blocks.OAK_FENCE.defaultBlockState());
			ButterfingersCompat.place(level, "security_camera", post.above(2), Direction.fromYRot(Math.toDegrees(gate)));
		}
		if (clear(level, core.south())) {
			ButterfingersCompat.place(level, "surveillance_monitor", core.south(), Direction.NORTH);
		}
		// the Servo Arm moves the stores between the two chests
		ButterfingersCompat.place(level, "servo_arm", core, Direction.NORTH);
		// a Crop Bot dock beside the fire, between the plots
		BlockPos dock = camp.offset((int)Math.round(Math.cos(gate + Math.PI) * 4.0), 0, (int)Math.round(Math.sin(gate + Math.PI) * 4.0));
		if (open(level, dock.getX(), dock.getZ(), street) && ButterfingersCompat.place(level, "field_hand_dock", dock, Direction.NORTH)) {
			ButterfingersCompat.spawn(level, "field_hand", dock.above(), 0.0F);
		}
		// two Spider Quads at the camp
		for (int i = 0; i < 2; i++) {
			BlockPos at = camp.offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2);
			if (open(level, at.getX(), at.getZ(), street)) {
				ButterfingersCompat.spawn(level, "spider_quad", at, random.nextFloat() * 360.0F);
			}
		}
	}

	/** A flat 3x3 of firm roof round {@code top} with room over it. */
	private static boolean flat(ServerLevel level, BlockPos top) {
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				int wx = top.getX() + x, wz = top.getZ() + z;
				if (level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, wx, wz) != top.getY() || !standing(level, wx, wz, top.getY())) {
					return false;
				}
			}
		}
		return true;
	}

	/** Whether {@code pos} is an open street column at {@code street} (for {@link FutureSurvivorMachines}). */
	static boolean openAt(ServerLevel level, int x, int z, int street) {
		return open(level, x, z, street);
	}
}
