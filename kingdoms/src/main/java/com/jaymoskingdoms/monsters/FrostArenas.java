package com.jaymoskingdoms.monsters;

import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Raids;
import com.jaymoskingdoms.Stacked;
import com.jaymoskingdoms.monsters.frost.FrostGiant;
import com.jaymoskingdoms.monsters.frost.FrostGiants;
import com.jaymoskingdoms.soulslike.RimeGiant;
import com.jaymoskingdoms.soulslike.RimeSpectre;
import com.jaymoskingdoms.soulslike.Souls;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The frost giant's ice cave (Hunter's Road 5, row C4). Why it is where it is: <b>the cave is the giant's hold over a frozen
 * pass</b>, so it is dug into the wall of a high mountain pass, in the snowy peaks, where the pass runs between two heights and
 * a way goes through at the bottom; the mouth looks out on the pass, and whoever goes by must go by the giant. One is raised
 * near a player now and then, the way {@link TrollHolds} raises a hold ({@link Loaded}, away from every realm's land, apart from
 * the others), and remembered in {@link #ARENAS}. The cave is a room of ice and stone cut into the rock with a way in from
 * the pass, pillars of ice, icicles, a heap of bones and barrels of what the giant has taken from those who went by; the giant
 * is in it, and does not leave its neighbourhood. While the giant lives, its hold keeps frost guards: a Rime Giant and two
 * Rime Spectres come out in the cave now and then, one at a time, while a player is near and none of them is left
 * ({@link #guard}). They come from nowhere else but their eggs.
 */
public final class FrostArenas {
	// ---- tuning ----
	/** How often (ticks) a cave is thought of near a player, and how often it comes of it. */
	static final int RISE_TICKS = 3600;
	static final float RISE_CHANCE = 0.2F;
	/** How far (blocks) from the player a pass is looked for, nearest and farthest, and how many places are tried. */
	static final int FIND_MIN = 50, FIND_MAX = 110, TRIES = 14;
	/** The pass is no lower than this (a height), its walls rise this much (blocks) above its floor, sampled this far (blocks) from it. */
	static final int MIN_HEIGHT = 100, PASS_WALLS = 10, PASS_SPAN = 8;
	/** The caves are this far (blocks) from one another and from a realm's seat, and nobody is within this of the spot. */
	static final int APART = 500, SEAT_CLEAR = 128, HIDE_RANGE = 40;
	/** The room: its radius, its height and how far into the wall its middle is (blocks); the way in is this wide and this high. */
	static final int ROOM = 9, ROOM_HEIGHT = 5, ROOM_DEPTH = 10, WAY_WIDTH = 5, WAY_HEIGHT = 4;
	/** At least this share of the room's cells must be rock for it to be cut (the rest may be air): the wall is a wall. */
	static final float SOLID_SHARE = 0.75F;
	/** The giant keeps within this (blocks) of the middle of its cave. */
	static final int HOME = 26;
	static final ResourceKey<LootTable> BARREL_LOOT = ResourceKey.create(Registries.LOOT_TABLE, JaymosKingdoms.id("chests/frost_giant_hold"));
	static final TagKey<Biome> HAS_FROST_GIANT = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_frost_giant"));
	/** How often (ticks) each hold's frost guards are seen to, and how many of each it keeps. */
	static final int GUARD_TICKS = 600, GUARD_GIANTS = 1, GUARD_SPECTRES = 2;
	/** The guards come out only with a player this near the hold (blocks), and never with one this near where they come out. */
	static final int GUARD_WAKE = 96, GUARD_HIDE = 16;
	/** How far round the hold's middle (blocks) its giant and its guards are counted. */
	static final int GUARD_COUNT = HOME + 8;
	/** The reason, for the log. */
	static final String REASON = "the cave is the giant's hold over a frozen pass, and whoever goes by must go by it";

	/** Where each cave's middle is (packed block positions). */
	public static final AttachmentType<List<Long>> ARENAS = AttachmentRegistry.create(JaymosKingdoms.id("frost_arenas"),
		builder -> builder.persistent(Codec.LONG.listOf()));

	private FrostArenas() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(FrostArenas::tick);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.getGameTime() % RISE_TICKS == 0 && level.getDifficulty() != Difficulty.PEACEFUL && level.getRandom().nextFloat() < RISE_CHANCE) {
			rise(level);
		}
		if (level.getGameTime() % GUARD_TICKS == 0 && level.getDifficulty() != Difficulty.PEACEFUL) {
			guard(level);
		}
	}

	/** Whether a frost giant's cave stands within {@code reach} of {@code at}. */
	public static boolean near(ServerLevel level, BlockPos at, double reach) {
		for (long held : level.getAttachedOrElse(ARENAS, List.<Long>of())) {
			if (Raids.horizontal(BlockPos.of(held), at) <= reach * reach) {
				return true;
			}
		}
		return false;
	}

	private static void rise(ServerLevel level) {
		List<ServerPlayer> players = level.players().stream().filter(p -> !p.isSpectator() && Stacked.at(level, p.blockPosition(), Level.OVERWORLD)).toList();
		if (players.isEmpty()) {
			return;
		}
		RandomSource random = level.getRandom();
		ServerPlayer player = players.get(random.nextInt(players.size()));
		for (int i = 0; i < TRIES; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int r = FIND_MIN + random.nextInt(FIND_MAX - FIND_MIN + 1);
			int x = player.getBlockX() + (int) Math.round(Math.cos(angle) * r), z = player.getBlockZ() + (int) Math.round(Math.sin(angle) * r);
			int reach = ROOM_DEPTH + ROOM + PASS_SPAN + 2;
			if (!Loaded.made(level, x - reach, z - reach, x + reach, z + reach)) {
				continue;
			}
			Site site = pass(level, x, z, random);
			if (site != null && free(level, site.floor) && build(level, site, random)) {
				return;
			}
		}
	}

	/**
	 * Each hold near a player keeps its frost guards: while its frost giant lives, a Rime Giant comes out in the cave if it has
	 * none, else a Rime Spectre if it has fewer than two. One at a time, so a cleared hold fills again slowly; a hold whose
	 * giant is dead keeps none.
	 */
	private static void guard(ServerLevel level) {
		RandomSource random = level.getRandom();
		for (long held : level.getAttachedOrElse(ARENAS, List.<Long>of())) {
			BlockPos middle = BlockPos.of(held);
			if (!level.isPositionEntityTicking(middle) || !Raids.playerNear(level, middle, GUARD_WAKE)) {
				continue;
			}
			AABB hold = new AABB(middle).inflate(GUARD_COUNT);
			if (level.getEntitiesOfClass(FrostGiant.class, hold, Entity::isAlive).isEmpty()) {
				continue;
			}
			if (level.getEntitiesOfClass(RimeGiant.class, hold, Entity::isAlive).size() < GUARD_GIANTS) {
				post(level, Souls.RIME_GIANT, middle, true, random);
			} else if (level.getEntitiesOfClass(RimeSpectre.class, hold, Entity::isAlive).size() < GUARD_SPECTRES) {
				// a spectre drifts through the rock after whoever it hunts, so it isn't kept: it fades once nobody is near
				post(level, Souls.RIME_SPECTRE, middle, false, random);
			}
		}
	}

	/** One guard of {@code type} on the cave's floor, on clear ice out of a player's sight, kept to the hold. */
	private static <T extends PathfinderMob> void post(ServerLevel level, EntityType<T> type, BlockPos middle, boolean kept, RandomSource random) {
		int spread = ROOM - 2;
		for (int i = 0; i < TRIES; i++) {
			BlockPos at = middle.offset(random.nextInt(spread * 2 + 1) - spread, 0, random.nextInt(spread * 2 + 1) - spread);
			if (!level.getBlockState(at).isAir() || !level.getBlockState(at.above()).isAir() || !level.getBlockState(at.above(2)).isAir()
				|| !level.getBlockState(at.below()).isSolid() || Raids.playerNear(level, at, GUARD_HIDE)) {
				continue;
			}
			T mob = type.create(level, EntitySpawnReason.EVENT);
			if (mob == null) {
				return;
			}
			mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
			// a ward rope or a Staff of Suppression near the cave keeps them away, as it keeps any monster
			if (com.jaymoskingdoms.blossomland.Wards.turnsAway(level, mob) || com.jaymoskingdoms.bomd.EndArena.wardTurnsAway(level, mob)) {
				mob.discard();
				return;
			}
			mob.setHomeTo(middle, HOME);
			if (kept) {
				mob.setPersistenceRequired();
			}
			level.addFreshEntity(mob);
			JaymosKingdoms.LOGGER.info("Frost guard {} at the hold at {}", BuiltInRegistries.ENTITY_TYPE.getKey(type), middle);
			return;
		}
	}

	/** A pass: the floor at its lowest, and the way the wall to cut into lies. */
	private record Site(BlockPos floor, Direction into) {
	}

	private static int top(ServerLevel level, int x, int z) {
		return level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
	}

	/** A pass at the column {@code x}, {@code z}: high, in the snowy peaks, walled on two opposite sides and open on the other two. */
	private static @Nullable Site pass(ServerLevel level, int x, int z, RandomSource random) {
		int y = top(level, x, z);
		BlockPos floor = new BlockPos(x, y + 1, z);
		if (y < MIN_HEIGHT || !level.getBiome(floor).is(HAS_FROST_GIANT) || !level.getFluidState(floor.below()).isEmpty()) {
			return null;
		}
		for (Direction wall : Direction.Plane.HORIZONTAL) {
			Direction other = wall.getClockWise();
			int wallA = top(level, x + wall.getStepX() * PASS_SPAN, z + wall.getStepZ() * PASS_SPAN);
			int wallB = top(level, x - wall.getStepX() * PASS_SPAN, z - wall.getStepZ() * PASS_SPAN);
			int openA = top(level, x + other.getStepX() * PASS_SPAN, z + other.getStepZ() * PASS_SPAN);
			int openB = top(level, x - other.getStepX() * PASS_SPAN, z - other.getStepZ() * PASS_SPAN);
			// walled to either side of the pass, open along it, and the open way not climbing out of reach
			if (wallA >= y + PASS_WALLS && wallB >= y + PASS_WALLS && Math.abs(openA - y) <= 6 && Math.abs(openB - y) <= 6) {
				return new Site(floor, random.nextBoolean() ? wall : wall.getOpposite());
			}
		}
		return null;
	}

	/** {@code at} is open: unwatched, entity-ticking, outside every realm's land, apart from other caves. */
	private static boolean free(ServerLevel level, BlockPos at) {
		MinecraftServer server = level.getServer();
		if (!level.isPositionEntityTicking(at) || Raids.playerNear(level, at, HIDE_RANGE)) {
			return false;
		}
		for (Faction f : Factions.all(server)) {
			if (!f.fallen() && Raids.horizontal(f.seat(), at) < SEAT_CLEAR * SEAT_CLEAR) {
				return false;
			}
		}
		return Factions.at(server, level, at) == null && !near(level, at, APART)
			&& level.getEntitiesOfClass(FrostGiant.class, new net.minecraft.world.phys.AABB(at).inflate(APART), net.minecraft.world.entity.Entity::isAlive).isEmpty();
	}

	// ---- building ------------------------------------------------------------------------------------------------------

	/** Whether {@code p} lies in the room: an ellipsoid round its middle, flat on the floor. */
	private static boolean inRoom(BlockPos p, BlockPos middle, Direction into) {
		int along = (p.getX() - middle.getX()) * into.getStepX() + (p.getZ() - middle.getZ()) * into.getStepZ();
		int across = (p.getX() - middle.getX()) * into.getClockWise().getStepX() + (p.getZ() - middle.getZ()) * into.getClockWise().getStepZ();
		int up = p.getY() - middle.getY();
		if (up < 0) {
			return false;
		}
		double d = (double) along * along / (ROOM * ROOM) + (double) across * across / (ROOM * ROOM) + (double) up * up / (ROOM_HEIGHT * ROOM_HEIGHT);
		return d <= 1.0;
	}

	private static BlockState ice(RandomSource random) {
		int roll = random.nextInt(100);
		return (roll < 55 ? Blocks.PACKED_ICE : roll < 80 ? Blocks.BLUE_ICE : Blocks.SNOW_BLOCK).defaultBlockState();
	}

	private static boolean build(ServerLevel level, Site site, RandomSource random) {
		BlockPos middle = site.floor.relative(site.into, ROOM_DEPTH).atY(site.floor.getY());
		// the wall must be a wall: rock and snow all through where the room goes, no water or lava beside it, and rock above it
		int cells = 0, solid = 0;
		for (int dx = -ROOM - 1; dx <= ROOM + 1; dx++) {
			for (int dz = -ROOM - 1; dz <= ROOM + 1; dz++) {
				for (int dy = 0; dy <= ROOM_HEIGHT + 1; dy++) {
					BlockPos p = middle.offset(dx, dy, dz);
					BlockState state = level.getBlockState(p);
					if (!state.getFluidState().isEmpty()) {
						return false;
					}
					if (inRoom(p, middle, site.into)) {
						cells++;
						if (state.isSolid()) {
							solid++;
						}
					}
				}
			}
		}
		if (cells == 0 || (float) solid / cells < SOLID_SHARE || top(level, middle.getX(), middle.getZ()) < middle.getY() + ROOM_HEIGHT + 3) {
			return false;
		}
		// the room, with the ice on its floor and its walls
		List<BlockPos> floorCells = new ArrayList<>();
		for (int dx = -ROOM - 1; dx <= ROOM + 1; dx++) {
			for (int dz = -ROOM - 1; dz <= ROOM + 1; dz++) {
				for (int dy = 0; dy <= ROOM_HEIGHT + 1; dy++) {
					BlockPos p = middle.offset(dx, dy, dz);
					if (inRoom(p, middle, site.into)) {
						level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
						if (dy == 0) {
							floorCells.add(p);
						}
					}
				}
			}
		}
		for (BlockPos p : floorCells) {
			level.setBlock(p.below(), ice(random), Block.UPDATE_ALL);
			BlockPos rim = p.relative(site.into);
			if (!inRoom(rim, middle, site.into) && random.nextInt(3) == 0) {
				level.setBlock(p, Blocks.PACKED_ICE.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
		way(level, site, middle);
		decorate(level, site, middle, floorCells, random);
		// the giant, in its cave, facing the way in
		FrostGiant giant = FrostGiants.FROST_GIANT.create(level, EntitySpawnReason.EVENT);
		if (giant == null) {
			return false;
		}
		giant.snapTo(middle.getX() + 0.5, middle.getY(), middle.getZ() + 0.5, site.into.getOpposite().toYRot(), 0.0F);
		giant.setPersistenceRequired();
		giant.setHomeTo(middle, HOME);
		level.addFreshEntity(giant);
		List<Long> held = new ArrayList<>(level.getAttachedOrElse(ARENAS, List.<Long>of()));
		held.add(middle.asLong());
		level.setAttached(ARENAS, List.copyOf(held));
		JaymosKingdoms.LOGGER.info("Frost giant cave at {}: {}", middle, REASON);
		return true;
	}

	/** The way in: from the pass floor to the room, as wide and high as the giant needs, floored with ice. */
	private static void way(ServerLevel level, Site site, BlockPos middle) {
		Direction side = site.into.getClockWise();
		int length = ROOM_DEPTH - ROOM + 4;
		for (int i = 0; i <= ROOM_DEPTH; i++) {
			BlockPos at = site.floor.relative(site.into, i);
			if (inRoom(at.atY(middle.getY()), middle, site.into) && i > length) {
				break;
			}
			for (int w = -WAY_WIDTH / 2; w <= WAY_WIDTH / 2; w++) {
				for (int h = 0; h < WAY_HEIGHT; h++) {
					BlockPos p = at.relative(side, w).atY(middle.getY() + h);
					if (level.getBlockEntity(p) == null) {
						level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
					}
				}
				BlockPos under = at.relative(side, w).atY(middle.getY() - 1);
				if (!level.getBlockState(under).isSolid()) {
					level.setBlock(under, Blocks.PACKED_ICE.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
		}
	}

	/** Pillars of ice up from the floor, icicles down from the roof, a heap of bones, and the barrels at the back. */
	private static void decorate(ServerLevel level, Site site, BlockPos middle, List<BlockPos> floorCells, RandomSource random) {
		for (BlockPos p : floorCells) {
			if (random.nextInt(18) == 0 && p.distSqr(middle) > 9) {
				int height = 1 + random.nextInt(3);
				for (int h = 0; h < height; h++) {
					if (level.getBlockState(p.above(h)).isAir()) {
						level.setBlock(p.above(h), (h == height - 1 ? Blocks.BLUE_ICE : Blocks.PACKED_ICE).defaultBlockState(), Block.UPDATE_ALL);
					}
				}
			}
			if (random.nextInt(14) == 0) {
				int ceiling = 0;
				while (ceiling < ROOM_HEIGHT + 2 && level.getBlockState(p.above(ceiling + 1)).isAir()) {
					ceiling++;
				}
				BlockPos roof = p.above(ceiling + 1);
				if (level.getBlockState(roof).isSolid() && ceiling > 2) {
					int drip = 1 + random.nextInt(2);
					for (int h = 1; h <= drip; h++) {
						level.setBlock(roof.below(h), Blocks.ICE.defaultBlockState(), Block.UPDATE_ALL);
					}
				}
			}
			if (random.nextInt(40) == 0 && level.getBlockState(p).isAir()) {
				level.setBlock(p, Blocks.BONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
		// the barrels against the back wall
		Direction side = site.into.getClockWise();
		for (int w = -1; w <= 1; w += 2) {
			BlockPos at = middle.relative(site.into, ROOM - 3).relative(side, w * 2);
			if (level.getBlockState(at).isAir() || level.getBlockState(at).canBeReplaced()) {
				level.setBlock(at, Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
				if (level.getBlockEntity(at) instanceof BarrelBlockEntity barrel) {
					barrel.setLootTable(BARREL_LOOT, random.nextLong());
				}
			}
		}
	}
}
