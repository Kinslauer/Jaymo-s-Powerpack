package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Frostborn's dens under the ruins (Andy's grand castle pick m4, 2026-12-19: of PaleoTech's Fortress of Solitude map,
 * "only its plain ice-cave rooms, renamed, as a future hideout"; who keeps them, his answer: "A Frostborn den under the
 * ruins"). The rooms the map has under its crystal dome, made over as a cave in packed ice, the crystal gone
 * ({@code structure/frost_den.nbt}, cut by {@code tools/paleotech_steadings/ice_den.py}; credits in
 * {@code licenses/paleotech/CREDITS.md}).
 * <p>
 * <b>Where.</b> The city is cut into {@link #CELL}-block squares; some ({@link #CHANCE}) have a den under a spot fixed by
 * the square ({@link #anchor}). Once a player comes within {@link #BUILD_NEAR} of it and the ruins round it are done
 * ({@link FutureHoldouts#ready}), the den is dug once, its roof {@link #COVER} blocks under the street, and remembered on
 * the spot's chunk ({@link #DEN}). A spruce hatch in the street opens on a ladder down an ice shaft into it.
 * <p>
 * <b>Who.</b> {@link #TROOPS_MIN} to {@link #TROOPS_MAX} Frostborn troopers ({@link FutureTroopers#make}) round its soul
 * fire, kept to it; its chests hold a trooper outpost's stores ({@link FutureRoofs#stock}). Down to {@link #FEW}, more
 * come down once a day ({@link #REFILL}).
 */
public final class FrostDens {
	/** A dug den: its box, its soul fire, the hatch over its shaft, and when troopers last came down to it (game time). */
	public record Den(BlockPos min, BlockPos max, BlockPos fire, BlockPos hatch, long refilled) {
		public static final Codec<Den> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("min").forGetter(Den::min),
			BlockPos.CODEC.fieldOf("max").forGetter(Den::max),
			BlockPos.CODEC.fieldOf("fire").forGetter(Den::fire),
			BlockPos.CODEC.fieldOf("hatch").forGetter(Den::hatch),
			Codec.LONG.fieldOf("refilled").forGetter(Den::refilled)).apply(i, Den::new));
	}

	/** On a square's spot chunk: its den once dug. */
	public static final AttachmentType<Den> DEN = AttachmentRegistry.create(JaymosPowers.id("future_frost_den"),
		builder -> builder.persistent(Den.CODEC));
	/** On a square's spot chunk: looked at, and no den could be dug there (too near the world's floor, or no template). */
	public static final AttachmentType<Boolean> NONE_FIT = AttachmentRegistry.create(JaymosPowers.id("future_frost_den_none"),
		builder -> builder.persistent(Codec.BOOL));

	static final Identifier TEMPLATE = JaymosPowers.id("frost_den");
	/** The squares' size and the share with a den; a spot sits this far in from the square's edges. */
	static final int CELL = 384;
	static final float CHANCE = 0.35F;
	static final int MARGIN = 64;
	/** A den is dug once a player is this near its spot (blocks). */
	static final double BUILD_NEAR = 96.0;
	/** Ground between the street and the den's roof (blocks): under the city's cellars. */
	static final int COVER = 20;
	/** The template's shaft column and the floor one stands on at its foot (template blocks; printed by ice_den.py). */
	static final int SHAFT_X = 26, SHAFT_Z = 36, SHAFT_STAND = 7;
	/** How many troopers hold it at first, newcomers when it's down to {@link #FEW}, at most once in {@link #REFILL}. */
	static final int TROOPS_MIN = 3, TROOPS_MAX = 5, FEW = 1, NEWCOMERS = 2;
	static final long REFILL = 24000L;
	/** Troopers are counted this far round the fire (and this far up and down). */
	static final double COUNT_RANGE = 28.0, COUNT_HEIGHT = 14.0;

	private FrostDens() {
	}

	/** The spot of square ({@code cellX}, {@code cellZ}), or null if that square has no den. */
	static @Nullable BlockPos anchor(ServerLevel level, int cellX, int cellZ) {
		long h = level.getSeed() ^ cellX * 0x9E3779B97F4A7C15L ^ cellZ * 0xC2B2AE3D27D4EB4FL ^ 0x46524F5354L;
		RandomSource random = RandomSource.create(h);
		if (random.nextFloat() >= CHANCE) {
			return null;
		}
		int x = cellX * CELL + MARGIN + random.nextInt(CELL - 2 * MARGIN);
		int z = cellZ * CELL + MARGIN + random.nextInt(CELL - 2 * MARGIN);
		return new BlockPos(x, 0, z);
	}

	/** With the hordes' check (every 2 s for each player in the future): digs the dens near {@code player}, and keeps them. */
	static void check(ServerLevel level, ServerPlayer player) {
		int cx = Math.floorDiv(player.getBlockX(), CELL), cz = Math.floorDiv(player.getBlockZ(), CELL);
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				BlockPos spot = anchor(level, cx + dx, cz + dz);
				if (spot == null || TinkererWorkshop.near(level, spot, TinkererWorkshop.KEEP_CLEAR)
					|| Mth.square(spot.getX() + 0.5 - player.getX()) + Mth.square(spot.getZ() + 0.5 - player.getZ()) > BUILD_NEAR * BUILD_NEAR) {
					continue;
				}
				ChunkPos pos = ChunkPos.containing(spot);
				if (!(level.getChunkSource().getChunkNow(pos.x(), pos.z()) instanceof LevelChunk chunk)) {
					continue;
				}
				Den den = chunk.getAttached(DEN);
				if (den != null) {
					keep(level, chunk, den);
				} else if (!Boolean.TRUE.equals(chunk.getAttached(NONE_FIT)) && FutureHoldouts.ready(level, pos)) {
					if (dig(level, chunk, spot) == null) {
						chunk.setAttached(NONE_FIT, true);
						chunk.markUnsaved();
					}
				}
			}
		}
	}

	/** Digs the den under {@code spot}: the cave, its shaft and hatch, its stores and its troopers. Null if it can't be. */
	static @Nullable Den dig(ServerLevel level, LevelChunk chunk, BlockPos spot) {
		Optional<StructureTemplate> found = level.getStructureTemplateManager().get(TEMPLATE);
		if (found.isEmpty()) {
			JaymosPowers.LOGGER.warn("The Frostborn den's template {} is missing", TEMPLATE);
			return null;
		}
		StructureTemplate template = found.get();
		Vec3i size = template.getSize();
		int street = FutureHoldouts.street(level, spot);
		BlockPos origin = new BlockPos(spot.getX() - size.getX() / 2, street - COVER - size.getY(), spot.getZ() - size.getZ() / 2);
		if (origin.getY() < level.getMinY() + 4) {
			return null;
		}
		RandomSource random = RandomSource.create(spot.asLong() ^ level.getSeed() ^ 0x44454EL);
		template.placeInWorld(level, origin, origin, new StructurePlaceSettings().setKnownShape(true), random, Block.UPDATE_CLIENTS);
		BlockPos max = origin.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1);
		BlockPos hatch = shaft(level, origin.offset(SHAFT_X, SHAFT_STAND, SHAFT_Z), street);
		BlockPos fire = null;
		for (BlockPos p : BlockPos.betweenClosed(origin, max)) {
			BlockState state = level.getBlockState(p);
			if (state.is(Blocks.SOUL_CAMPFIRE)) {
				fire = p.immutable();
			} else if (state.is(Blocks.CHEST) && level.getBlockEntity(p) instanceof Container) {
				FutureRoofs.stock(level, p.immutable(), random, true);
			}
		}
		if (fire == null) {
			fire = origin.offset(SHAFT_X, SHAFT_STAND, SHAFT_Z);
		}
		long now = level.getGameTime();
		Den den = new Den(origin, max, fire, hatch, now);
		chunk.setAttached(DEN, den);
		chunk.markUnsaved();
		garrison(level, den, random, TROOPS_MIN + random.nextInt(TROOPS_MAX - TROOPS_MIN + 1));
		JaymosPowers.LOGGER.info("A Frostborn den was dug under the ruins at {}", fire);
		return den;
	}

	/**
	 * The way down: from the street's surface to the den's floor at {@code foot}, a ladder on an ice wall to its south, the
	 * shaft walled in ice where it runs through the ground (and any cellar it crosses), and a closed hatch in the street.
	 * Returns the hatch.
	 */
	static BlockPos shaft(ServerLevel level, BlockPos foot, int street) {
		BlockState ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH);
		BlockState ice = Blocks.PACKED_ICE.defaultBlockState();
		BlockPos hatch = new BlockPos(foot.getX(), street - 1, foot.getZ());
		for (int y = foot.getY(); y < hatch.getY(); y++) {
			BlockPos at = new BlockPos(foot.getX(), y, foot.getZ());
			BlockPos back = at.south();
			if (!level.getBlockState(back).isFaceSturdy(level, back, Direction.NORTH)) {
				level.setBlock(back, ice, Block.UPDATE_CLIENTS);
			}
			// over the den's room, the shaft through the ground: walled round so it doesn't open on a cellar or the dead
			if (!level.getBlockState(at).isAir() || y > foot.getY() + COVER) {
				for (Direction side : new Direction[] {Direction.NORTH, Direction.EAST, Direction.WEST}) {
					BlockPos wall = at.relative(side);
					if (level.getBlockState(wall).getCollisionShape(level, wall).isEmpty()) {
						level.setBlock(wall, ice, Block.UPDATE_CLIENTS);
					}
				}
			}
			level.setBlock(at, ladder, Block.UPDATE_CLIENTS);
		}
		level.setBlock(hatch, Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP)
			.setValue(TrapDoorBlock.FACING, Direction.NORTH).setValue(TrapDoorBlock.OPEN, false), Block.UPDATE_CLIENTS);
		return hatch;
	}

	/** {@code count} troopers round the den's fire, kept to it. */
	static void garrison(ServerLevel level, Den den, RandomSource random, int count) {
		BlockPos fire = den.fire();
		for (int i = 0; i < count; i++) {
			BlockPos at = fire.above();
			for (int tries = 0; tries < 12; tries++) {
				BlockPos p = fire.offset(random.nextInt(7) - 3, 0, random.nextInt(7) - 3);
				if (!p.equals(fire) && FutureHoldouts.clear(level, p) && FutureHoldouts.clear(level, p.above())
					&& level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) {
					at = p;
					break;
				}
			}
			Mob man = FutureTroopers.make(level, Vec3.atBottomCenterOf(at), random.nextFloat() * 360.0F);
			if (man != null) {
				man.setPersistenceRequired();
				man.setHomeTo(fire, (int)FutureSurvivors.LEASH);
			}
		}
	}

	/** The troopers alive in the den. */
	static int troopers(ServerLevel level, Den den) {
		return level.getEntitiesOfClass(Mob.class, new AABB(den.fire()).inflate(COUNT_RANGE, COUNT_HEIGHT, COUNT_RANGE),
			m -> m.isAlive() && FutureTroopers.is(m)).size();
	}

	/** A dug den near a player: newcomers once a day when it's nearly empty. */
	private static void keep(ServerLevel level, LevelChunk chunk, Den den) {
		long now = level.getGameTime();
		if (now - den.refilled() < REFILL || !level.isLoaded(den.fire()) || troopers(level, den) > FEW) {
			return;
		}
		garrison(level, den, level.getRandom(), NEWCOMERS);
		chunk.setAttached(DEN, new Den(den.min(), den.max(), den.fire(), den.hatch(), now));
		chunk.markUnsaved();
	}
}
