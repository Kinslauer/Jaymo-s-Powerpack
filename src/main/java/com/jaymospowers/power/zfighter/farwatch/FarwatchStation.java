package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.past.CaseRoom;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Where the {@link Farwatch} live when they're not hunting (Andy's pick: hidden, out in deep space): a lump of black rock high over
 * the sun, hollow, with air and weight of its own inside. A lit doorway is the only thing to see of it, the one light out there
 * that doesn't twinkle. There's a round table with a place for each, and on the wall behind each a lamp, which burns while whoever
 * has that place lives. Most of them are in when you call; some are out looking.
 * <p>
 * It's raised the first time somebody comes near, and never touched again but for its lamps, and to set a place for anybody new ({@link #reset}).
 */
public final class FarwatchStation {
	// ---- tuning ----
	/** How high it hangs (over every world's way round), and how far off the sun, least and most (blocks). */
	private static final int HIGH = 760, OFF_LEAST = 420, OFF_MOST = 900;
	/** The rock's half width and half height, and the hall's inside it. */
	private static final int ROCK = 22, ROCK_HIGH = 13, HALL = 14, HALL_HIGH = 8;
	/** The hall's floor, under the rock's middle, and the doorway's half width and height. */
	static final int FLOOR = -3;
	private static final int DOOR = 2, DOOR_HIGH = 4;
	/** It's raised with somebody this near, its light is seen from this far, and they're in with somebody this near (blocks). */
	private static final double RAISES = 220.0, SEEN = 500.0, IN = 56.0, OUT = 90.0;
	/** Whether one of them is away looking, each day. */
	private static final float AWAY = 0.3F;
	private static final int DAY = 24000, SEATS_OFF = 5;

	/** On deep space: whether it's there. */
	public static final AttachmentType<Boolean> RAISED = AttachmentRegistry.create(JaymosPowers.id("farwatch_station"), b -> b.persistent(Codec.BOOL));

	/** On deep space: how many places it has (the fourteen it began with, where it says nothing). */
	public static final AttachmentType<Integer> PLACES = AttachmentRegistry.create(JaymosPowers.id("farwatch_places"), b -> b.persistent(Codec.INT));
	private static final int BEGAN_WITH = 14;
	/** What the rock's made of. */
	private static final Set<Block> ROCKS = Set.of(Blocks.BASALT, Blocks.SMOOTH_BASALT, Blocks.TUFF, Blocks.COBBLED_DEEPSLATE, Blocks.BLACKSTONE);

	/** Those who are in just now. */
	private static final List<Farwatch.Who> HOME = new ArrayList<>();

	private FarwatchStation() {
	}

	static void forget() {
		HOME.clear();
	}

	/** The rock's middle: one place in each world, by its seed. */
	public static BlockPos centre(MinecraftServer server) {
		RandomSource random = RandomSource.create(server.overworld().getSeed() ^ 0x4641525741544348L);
		double a = random.nextDouble() * Math.PI * 2.0, r = Mth.lerp(random.nextDouble(), OFF_LEAST, OFF_MOST);
		return BlockPos.containing(SpaceFlight.SUN.x + Math.sin(a) * r, HIGH, SpaceFlight.SUN.z - Math.cos(a) * r);
	}

	/** Which way it is from the sun, in eighths from north round by east. */
	static int bearing(MinecraftServer server) {
		BlockPos at = centre(server);
		return Math.floorMod((int) Math.round(Math.atan2(at.getX() - SpaceFlight.SUN.x, SpaceFlight.SUN.z - at.getZ()) / (Math.PI / 4.0)), 8);
	}

	/** Whether {@code entity} is in it, where there's air to breathe and weight under them. */
	public static boolean inside(Entity entity) {
		if (!(entity.level() instanceof ServerLevel level) || level.dimension() != SpaceFlight.DEEP_SPACE || !level.getAttachedOrElse(RAISED, false)) {
			return false;
		}
		Vec3 off = entity.position().subtract(Vec3.atCenterOf(centre(level.getServer())));
		// (the hall, and the Patrol's floor under it)
		return in(off.x, off.y, off.z, ROCK, ROCK_HIGH) < 1.0 && off.y > PatrolQuarters.LOW;
	}

	/** How far out of an egg {@code wide} and {@code high} (x, y, z) from its middle is: under 1 is in it. */
	private static double in(double x, double y, double z, double wide, double high) {
		return (x * x + z * z) / (wide * wide) + y * y / (high * high);
	}

	/** Which way {@code who}'s place at the table looks out from the middle (radians); the doorway is between the first and the last. */
	private static double place(Farwatch.Who who) {
		return place(who.ordinal(), Farwatch.Who.values().length);
	}

	private static double place(int index, int places) {
		return Math.PI * 2.0 * (index + 0.5) / places;
	}

	// ---------------------------------------------------------------- its tick

	static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		if (now % 20 != 0 || space == null || space.players().isEmpty() && HOME.isEmpty() && !PatrolQuarters.in()) {
			return;
		}
		BlockPos centre = centre(server);
		Vec3 middle = Vec3.atCenterOf(centre);
		double near = Double.MAX_VALUE;
		for (ServerPlayer player : space.players()) {
			double far = player.position().distanceTo(middle);
			near = Math.min(near, far);
			if (far < SEEN && far > ROCK) {
				// the light in the doorway
				Vec3 door = middle.add(0.0, FLOOR + 3.0, -ROCK - 1.0);
				space.sendParticles(player, ParticleTypes.END_ROD, true, true, door.x, door.y, door.z, 3, 0.2, 0.2, 0.2, 0.0);
			}
		}
		if (near < RAISES && !space.getAttachedOrElse(RAISED, false)) {
			raise(space, centre);
			space.setAttached(RAISED, true);
			space.setAttached(PLACES, Farwatch.Who.values().length);
		} else if (near < RAISES && space.getAttachedOrElse(PLACES, BEGAN_WITH) != Farwatch.Who.values().length) {
			reset(space, centre, space.getAttachedOrElse(PLACES, BEGAN_WITH), Farwatch.Who.values().length);
			space.setAttached(PLACES, Farwatch.Who.values().length);
		}
		if (near < IN && !Incursion.falling(server)) {
			in(space, centre);
		} else if (near > OUT || Incursion.falling(server)) {
			empty();
		}
	}

	/** They go: everyone's away, or nobody's looking. */
	static void empty() {
		for (Farwatch.Who who : HOME) {
			PathfinderMob mob = Farwatch.ABOUT.get(who);
			if (mob != null) {
				mob.discard();
				Farwatch.ABOUT.remove(who);
			}
		}
		HOME.clear();
		PatrolQuarters.empty();
	}

	/** The rock's there, and all in it, for somebody about to be put down inside its door: where that is. */
	public static Vec3 ready(MinecraftServer server) {
		BlockPos centre = centre(server);
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		if (space != null) {
			if (!space.getAttachedOrElse(RAISED, false)) {
				raise(space, centre);
				space.setAttached(RAISED, true);
				space.setAttached(PLACES, Farwatch.Who.values().length);
			}
			PatrolQuarters.ready(space, centre);
		}
		return Vec3.atBottomCenterOf(centre.offset(0, FLOOR + 1, -ROCK + 8));
	}

	/** {@code who} has come in, and goes when the rest do. */
	static void home(Farwatch.Who who) {
		if (!HOME.contains(who)) {
			HOME.add(who);
		}
	}

	/** Whether {@code who} is out looking today. */
	private static boolean away(MinecraftServer server, Farwatch.Who who) {
		long day = server.overworld().getGameTime() / DAY;
		return RandomSource.create(day * 31L + who.ordinal() * 7919L).nextFloat() < AWAY;
	}

	/** Everyone who's in, each at their place, and the lamps of the living lit. */
	private static void in(ServerLevel space, BlockPos centre) {
		MinecraftServer server = space.getServer();
		HOME.removeIf(who -> !Farwatch.ABOUT.containsKey(who));
		CaseRoom.tick(space, centre.above(FLOOR));
		PatrolQuarters.tick(space, centre);
		for (Farwatch.Who who : Farwatch.Who.values()) {
			boolean gone = Farwatch.roll(server).gone(who);
			lamp(space, centre, who, !gone);
			if (gone || Farwatch.ABOUT.containsKey(who) || away(server, who) || PassTheBread.away(server, who)) {
				continue;
			}
			double a = place(who);
			// (some at the table, some off by the wall)
			double r = who.ordinal() % 3 == 0 ? HALL - 4.0 : SEATS_OFF + 1.5;
			Vec3 at = new Vec3(centre.getX() + 0.5 + Math.sin(a) * r, centre.getY() + FLOOR + 1.0, centre.getZ() + 0.5 - Math.cos(a) * r);
			PathfinderMob mob = Farwatch.come(space, who, at, (float) Math.toDegrees(a));
			if (mob != null) {
				HOME.add(who);
			}
		}
		for (Farwatch.Who who : HOME) {
			PathfinderMob mob = Farwatch.ABOUT.get(who);
			ServerPlayer near = mob == null ? null : space.getNearestPlayer(mob, 8.0) instanceof ServerPlayer p ? p : null;
			if (near != null) {
				mob.getLookControl().setLookAt(near, 30.0F, 30.0F);
				if (mob.addTag("jaymospowers_farwatch_hailed")) {
					Farwatch.meet(near, who);
				}
			}
		}
	}

	private static void lamp(ServerLevel space, BlockPos centre, Farwatch.Who who, boolean lit) {
		BlockPos at = pillar(centre, place(who), FLOOR + 4);
		BlockState now = space.getBlockState(at);
		// (only ever one of the two: whatever else somebody has put there stays)
		if (lit && now.is(Blocks.COAL_BLOCK) || !lit && now.is(Blocks.SHROOMLIGHT)) {
			space.setBlockAndUpdate(at, (lit ? Blocks.SHROOMLIGHT : Blocks.COAL_BLOCK).defaultBlockState());
		}
	}

	// ---------------------------------------------------------------- the rock

	/** Raises it round {@code c}, in air that's all empty. */
	static void raise(ServerLevel level, BlockPos c) {
		RandomSource random = RandomSource.create(c.asLong());
		BlockState floor = Blocks.POLISHED_DEEPSLATE.defaultBlockState(), ring = Blocks.DEEPSLATE_TILES.defaultBlockState();
		double lump = random.nextDouble() * 6.0;
		for (int x = -ROCK - 2; x <= ROCK + 2; x++) {
			for (int z = -ROCK - 2; z <= ROCK + 2; z++) {
				for (int y = -ROCK_HIGH - 2; y <= ROCK_HIGH + 2; y++) {
					// lumpy, not an egg
					double bumps = 0.09 * Math.sin(x * 0.45 + lump) + 0.09 * Math.sin(z * 0.38 - lump) + 0.08 * Math.sin(y * 0.6 + x * 0.2);
					if (in(x, y, z, ROCK, ROCK_HIGH) + bumps >= 1.0) {
						continue;
					}
					boolean hall = hall(x, y, z);
					boolean door = z < 0 && Math.abs(x) <= DOOR && y > FLOOR && y <= FLOOR + DOOR_HIGH;
					if (hall || door) {
						continue;
					}
					double middle = Math.sqrt(x * x + z * z);
					BlockState rock = switch (random.nextInt(9)) {
						case 0 -> Blocks.BASALT.defaultBlockState();
						case 1, 2 -> Blocks.SMOOTH_BASALT.defaultBlockState();
						case 3 -> Blocks.TUFF.defaultBlockState();
						case 4 -> Blocks.COBBLED_DEEPSLATE.defaultBlockState();
						default -> Blocks.BLACKSTONE.defaultBlockState();
					};
					boolean walked = y == FLOOR && (middle < HALL || Math.abs(x) <= DOOR && z < 0);
					set(level, c.offset(x, y, z), walked ? middle > 6.5 && middle < 7.6 ? ring : floor : rock);
				}
			}
		}
		// the round table, a star of glowing stone let into it, and lights over it
		for (int x = -3; x <= 3; x++) {
			for (int z = -3; z <= 3; z++) {
				if (x * x + z * z <= 10) {
					Block centerBlock = com.jaymospowers.wreaths.WreathBlocks.CITADEL_CORE != null ? com.jaymospowers.wreaths.WreathBlocks.CITADEL_CORE : Blocks.SEA_LANTERN;
					set(level, c.offset(x, FLOOR + 1, z), (x == 0 && z == 0 ? centerBlock : (x == 0 || z == 0) && Math.abs(x + z) < 3 ? Blocks.AMETHYST_BLOCK : Blocks.POLISHED_BLACKSTONE).defaultBlockState());
				}
			}
		}
		for (int y = FLOOR + 7; y < ROCK_HIGH && level.getBlockState(c.offset(0, y, 0)).isAir(); y++) {
			set(level, c.offset(0, y, 0), (y == FLOOR + 7 ? Blocks.SHROOMLIGHT : Blocks.POLISHED_BLACKSTONE_WALL).defaultBlockState());
		}
		places(level, c, Farwatch.Who.values().length);
		// what they've brought home: a forge, books, somewhere to sleep it off, and a garden for whoever wants the quiet
		thing(level, c, 9, 3, Blocks.BLAST_FURNACE.defaultBlockState());
		thing(level, c, 9, 4, Blocks.SMITHING_TABLE.defaultBlockState());
		thing(level, c, 9, 5, Blocks.ANVIL.defaultBlockState());
		for (int i = 0; i < 4; i++) {
			thing(level, c, -9, 2 + i, Blocks.BOOKSHELF.defaultBlockState());
			set(level, c.offset(-9, FLOOR + 2, 2 + i), Blocks.BOOKSHELF.defaultBlockState());
		}
		thing(level, c, -8, 6, Blocks.LECTERN.defaultBlockState());
		for (int x = -3; x <= 3; x++) {
			for (int z = 8; z <= 10; z++) {
				set(level, c.offset(x, FLOOR, z), Blocks.MOSS_BLOCK.defaultBlockState());
				if (random.nextInt(3) == 0) {
					thing(level, c, x, z, (random.nextBoolean() ? Blocks.AZALEA : Blocks.FLOWERING_AZALEA).defaultBlockState());
				}
			}
		}
		thing(level, c, 0, 9, Blocks.BELL.defaultBlockState());
		// the doorway, lit
		for (int y = FLOOR + 1; y <= FLOOR + DOOR_HIGH; y++) {
			for (int side : new int[] {-DOOR - 1, DOOR + 1}) {
				set(level, c.offset(side, y, -ROCK + 2), (y == FLOOR + 3 ? Blocks.SEA_LANTERN : Blocks.POLISHED_BLACKSTONE_BRICKS).defaultBlockState());
			}
		}
		for (int x = -DOOR; x <= DOOR; x++) {
			for (int z = -ROCK - 3; z <= -ROCK + 2; z++) {
				set(level, c.offset(x, FLOOR, z), floor);
			}
		}
	}

	/** Whether that's in the hollow of the hall. */
	private static boolean hall(int x, int y, int z) {
		return y > FLOOR && in(x, y - FLOOR, z, HALL, HALL_HIGH + 2) < 1.0;
	}

	private static BlockPos seat(BlockPos c, double a) {
		return c.offset(Mth.floor(Math.sin(a) * SEATS_OFF + 0.5), FLOOR + 1, Mth.floor(-Math.cos(a) * SEATS_OFF + 0.5));
	}

	private static BlockPos pillar(BlockPos c, double a, int y) {
		return c.offset(Mth.floor(Math.sin(a) * (HALL - 1.5) + 0.5), y, Mth.floor(-Math.cos(a) * (HALL - 1.5) + 0.5));
	}

	/** {@code many} seats round the table, each with its lamp in a pillar on the wall behind; what somebody else has put there stays. */
	private static void places(ServerLevel level, BlockPos c, int many) {
		for (int i = 0; i < many; i++) {
			double a = place(i, many);
			BlockPos seat = seat(c, a);
			if (level.getBlockState(seat).isAir()) {
				Direction out = Direction.getApproximateNearest(Math.sin(a), 0.0, -Math.cos(a));
				set(level, seat, Blocks.DEEPSLATE_TILE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, out));
			}
			for (int y = FLOOR + 1; y <= FLOOR + 5; y++) {
				BlockPos at = pillar(c, a, y);
				BlockState now = level.getBlockState(at);
				if (now.isAir() || ROCKS.contains(now.getBlock())) {
					set(level, at, (y == FLOOR + 4 ? Blocks.SHROOMLIGHT : Blocks.POLISHED_BLACKSTONE_BRICKS).defaultBlockState());
				}
			}
		}
	}

	/** There were {@code before} places, and now there are {@code many}: the old seats and pillars go, where they're still as they were, and everyone moves up. */
	static void reset(ServerLevel level, BlockPos c, int before, int many) {
		for (int i = 0; i < before; i++) {
			double a = place(i, before);
			if (level.getBlockState(seat(c, a)).is(Blocks.DEEPSLATE_TILE_STAIRS)) {
				set(level, seat(c, a), Blocks.AIR.defaultBlockState());
			}
			for (int y = FLOOR + 1; y <= FLOOR + 5; y++) {
				BlockPos at = pillar(c, a, y);
				BlockState now = level.getBlockState(at);
				if (now.is(Blocks.POLISHED_BLACKSTONE_BRICKS) || now.is(Blocks.SHROOMLIGHT) || now.is(Blocks.COAL_BLOCK)) {
					set(level, at, (hall(at.getX() - c.getX(), y, at.getZ() - c.getZ()) ? Blocks.AIR : Blocks.BLACKSTONE).defaultBlockState());
				}
			}
		}
		places(level, c, many);
	}

	/** {@code state} on the hall's floor. */
	private static void thing(ServerLevel level, BlockPos c, int x, int z, BlockState state) {
		set(level, c.offset(x, FLOOR + 1, z), state);
	}

	private static void set(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
	}
}
