package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Fronts for the old workplaces (Andy's Storefront pick, 2026-12-27: towns already in the world get "a front with a hatch
 * and shutters" on the smithy, the butcher's and the rest). A town's builders come to one workplace at a time, every
 * {@link #EVERY} ticks at most, with {@link #PLANKS} planks out of its stores. One with an open counter gets shutters over
 * it; one that's all wall and door gets a hatch cut beside the door. Either gets a board with its hours. From then on
 * whoever works there opens and shuts it by hand as a storefront's keeper does ({@link Storefronts}).
 *
 * <p>One with neither (an open forge) is left as it is, and so is any wall a player has built or changed. The hatch goes
 * by what stands there, not by the plan, so the borrowed designs get theirs too.
 */
final class Workfronts {
	/** The workplaces that get a front, and their hours by the clock. */
	private static final Map<String, Storefronts.Terms> WORKPLACES = Map.of(
		"smithy", new Storefronts.Terms("smithy", 8, 17, null), "mason", new Storefronts.Terms("mason", 8, 17, null),
		"cookhouse", new Storefronts.Terms("cookhouse", 7, 17, null), "butcher", new Storefronts.Terms("butcher", 7, 15, null),
		"fishery", new Storefronts.Terms("fishery", 6, 14, null), "tannery", new Storefronts.Terms("tannery", 9, 16, null),
		"hunting_lodge", new Storefronts.Terms("hunting_lodge", 9, 16, null), "studio", new Storefronts.Terms("studio", 10, 16, null));
	/** A settlement's builders see to a front this often at most (ticks), and what it takes. */
	static final int EVERY = 1200, PLANKS = 4;
	/** The widest hatch cut, the least worth cutting, and how deep into the plan the front wall may stand. */
	private static final int WIDEST = 3, LEAST = 2, DEEP = 4;

	/** Building's corner (packed) → its front, or an empty list where none fits. On the Overworld. */
	private static final AttachmentType<Map<String, List<Storefronts.Front>>> FRONTS = AttachmentRegistry.create(JaymosKingdoms.id("workfronts"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Storefronts.Front.CODEC.listOf())));
	/** When each settlement's builders last saw to one (game time). */
	private static final Map<Integer, Long> LAST = new HashMap<>();

	private Workfronts() {
	}

	/** (called as the game starts, so the attachment is known before a world loads) */
	static void register() {
		JaymosKingdoms.LOGGER.debug("fronts for {} workplaces: {}", WORKPLACES.size(), FRONTS);
	}

	static void clear() {
		LAST.clear();
	}

	static boolean is(String entry) {
		return WORKPLACES.containsKey(entry);
	}

	static Storefronts.Terms terms(String entry) {
		return WORKPLACES.get(entry);
	}

	/** Who works in {@code b}: the one who did last time, or whoever's job site is in it. */
	static @Nullable Villager keeper(ServerLevel level, Works.Built b, @Nullable UUID before) {
		if (before != null && level.getEntity(before) instanceof Villager v && v.isAlive() && worksIn(level, v, b)) {
			return v;
		}
		return level.getEntitiesOfClass(Villager.class, new AABB(b.min()).inflate(Economy.POPULATION_RANGE), v -> v.isAlive() && !v.isBaby() && worksIn(level, v, b))
			.stream().findFirst().orElse(null);
	}

	private static boolean worksIn(ServerLevel level, Villager v, Works.Built b) {
		var site = v.getBrain().getMemoryInternal(MemoryModuleType.JOB_SITE);
		if (site == null || site.isEmpty()) {
			return false;
		}
		GlobalPos at = site.get();
		BlockPos p = at.pos(), top = b.top();
		return at.dimension() == level.dimension() && p.getX() >= b.min().getX() && p.getX() <= top.getX() && p.getY() >= b.min().getY() && p.getY() <= top.getY()
			&& p.getZ() >= b.min().getZ() && p.getZ() <= top.getZ();
	}

	/** {@code b}'s front; if it hasn't one yet its town's builders may put one in now. Null while there's none. */
	static Storefronts.@Nullable Front front(ServerLevel level, Faction f, Works.Built b) {
		String key = Long.toString(b.min().asLong());
		Map<String, List<Storefronts.Front>> all = level.getAttachedOrElse(FRONTS, Map.of());
		List<Storefronts.Front> known = all.get(key);
		if (known != null) {
			if (known.isEmpty()) {
				return null;
			}
			Storefronts.Front at = known.getFirst();
			if (at.shutters().stream().anyMatch(p -> level.getBlockState(p).getBlock() instanceof TrapDoorBlock)) {
				return at;
			}
			// (put up again since, or its shutters are gone: it's looked at afresh)
			Storefronts.forget(b.min());
			save(level, key, null);
			return null;
		}
		long now = level.getGameTime();
		Long last = LAST.get(f.id());
		if (last != null && now - last < EVERY && now >= last || !Royals.daytime(level) || !Storage.loaded(level, f)) {
			return null;
		}
		LAST.put(f.id(), now);
		Storefronts.Front at = find(level, b);
		if (at == null) {
			save(level, key, List.of());
			return null;
		}
		if (Storage.count(level, f, s -> s.is(ItemTags.PLANKS)) < PLANKS || inTheWay(level, at)) {
			return null;
		}
		for (int left = PLANKS; left > 0;) {
			ItemStack some = Storage.take(level, f, s -> s.is(ItemTags.PLANKS), left);
			if (some.isEmpty()) {
				break;
			}
			left -= some.getCount();
		}
		cut(level, f, at);
		save(level, key, List.of(at));
		return at;
	}

	private static void save(ServerLevel level, String key, @Nullable List<Storefronts.Front> front) {
		Map<String, List<Storefronts.Front>> all = new HashMap<>(level.getAttachedOrElse(FRONTS, Map.of()));
		if (front == null) {
			all.remove(key);
		} else {
			all.put(key, front);
		}
		level.setAttached(FRONTS, Map.copyOf(all));
	}

	private static boolean inTheWay(ServerLevel level, Storefronts.Front at) {
		AABB box = new AABB(at.shutters().getFirst()).minmax(new AABB(at.shutters().getLast())).inflate(1.0);
		return !level.getEntitiesOfClass(ServerPlayer.class, box, p -> !p.isSpectator()).isEmpty();
	}

	// ---- where it goes ------------------------------------------------------------------------------------------------

	/** Where a front would go on {@code b} as it stands, or null if there's nowhere. */
	static Storefronts.@Nullable Front find(ServerLevel level, Works.Built b) {
		Direction way = b.rotation().orElse(Rotation.NONE).rotate(Direction.NORTH), across = way.getClockWise();
		BlockPos min = b.min(), top = b.top();
		// (the corner of the front row, and how far the row and the plan run)
		BlockPos corner = new BlockPos(way.getStepX() > 0 || across.getStepX() < 0 ? top.getX() : min.getX(), min.getY() + 1,
			way.getStepZ() > 0 || across.getStepZ() < 0 ? top.getZ() : min.getZ());
		int wide = across.getAxis() == Direction.Axis.X ? top.getX() - min.getX() + 1 : top.getZ() - min.getZ() + 1;
		int deep = way.getAxis() == Direction.Axis.X ? top.getX() - min.getX() + 1 : top.getZ() - min.getZ() + 1;
		for (int d = 0; d < Math.min(DEEP, deep - 1); d++) {
			BlockPos row = corner.relative(way.getOpposite(), d);
			List<BlockPos> counter = new ArrayList<>();
			BlockPos door = null;
			for (int i = 0; i < wide; i++) {
				BlockPos p = row.relative(across, i);
				BlockState s = level.getBlockState(p);
				if (s.is(BlockTags.WOODEN_DOORS) && s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
					door = p;
				} else if (counter(level, p, way)) {
					counter.add(p);
				}
			}
			if (door != null) {
				Storefronts.Front at = beside(level, door, way, across);
				if (at != null) {
					return at;
				}
			}
			if (counter.size() >= LEAST) {
				return front(level, door == null ? counter.getFirst() : door, counter, way, across);
			}
		}
		return null;
	}

	/** An open counter at {@code p}: something to lean on, nothing over it, a lintel over that, and room in front and behind. */
	private static boolean counter(ServerLevel level, BlockPos p, Direction way) {
		BlockState s = level.getBlockState(p);
		if (s.getBlock() instanceof FenceGateBlock || s.getBlock() instanceof DoorBlock || Placed.any(level, p) || Placed.any(level, p.above())) {
			return false;
		}
		var shape = s.getCollisionShape(level, p);
		return !shape.isEmpty() && shape.max(Direction.Axis.Y) >= 0.9 && shape.max(Direction.Axis.Y) <= 1.0 && level.getBlockState(p.above()).isAir()
			&& !level.getBlockState(p.above(2)).getCollisionShape(level, p.above(2)).isEmpty() && level.getBlockState(p.above().relative(way)).isAir()
			&& level.getBlockState(p.above().relative(way.getOpposite())).isAir();
	}

	/** A hatch in the wall beside {@code door}, on whichever side has more of it. */
	private static Storefronts.@Nullable Front beside(ServerLevel level, BlockPos door, Direction way, Direction across) {
		List<BlockPos> best = List.of();
		for (Direction side : new Direction[] {across, across.getOpposite()}) {
			List<BlockPos> cells = new ArrayList<>();
			for (int i = 1; i <= WIDEST; i++) {
				BlockPos p = door.relative(side, i);
				if (!wall(level, p, way)) {
					break;
				}
				cells.add(p);
			}
			if (cells.size() > best.size()) {
				best = cells;
			}
		}
		return best.size() < LEAST ? null : front(level, door, best, way, across);
	}

	/** A stretch of wall at {@code p} a hatch can be cut through at head height: whole above and below, open before and behind. */
	private static boolean wall(ServerLevel level, BlockPos p, Direction way) {
		BlockPos at = p.above();
		BlockState s = level.getBlockState(at);
		return full(level, p) && full(level, p.above(2)) && (full(level, at) || s.getBlock() instanceof IronBarsBlock) && level.getBlockEntity(at) == null
			&& level.getBlockState(at.relative(way)).isAir() && level.getBlockState(at.relative(way.getOpposite())).isAir()
			&& !Placed.any(level, at) && !Placed.any(level, p);
	}

	private static boolean full(ServerLevel level, BlockPos p) {
		return level.getBlockState(p).isCollisionShapeFullBlock(level, p);
	}

	private static Storefronts.Front front(ServerLevel level, BlockPos door, List<BlockPos> counter, Direction way, Direction across) {
		BlockPos middle = counter.get(counter.size() / 2);
		BlockPos board = null;
		for (int i = 1; i <= WIDEST + 1 && board == null; i++) {
			for (Direction side : new Direction[] {across, across.getOpposite()}) {
				// (on the wall or the post by the hatch, clear of the door)
				BlockPos wall = middle.relative(side, i).above(), at = wall.relative(way);
				if (board == null && !counter.contains(wall.below()) && !wall.below().equals(door) && full(level, wall) && level.getBlockState(at).isAir() && !Placed.any(level, wall)) {
					board = at;
				}
			}
		}
		// (with no wall for a board it goes without: this names a block that's no board)
		BlockPos sign = board == null ? middle.below() : board;
		return new Storefronts.Front(door, counter.stream().map(BlockPos::above).toList(), List.copyOf(counter), sign, middle.below(), middle.relative(way),
			middle.relative(way.getOpposite()), way);
	}

	/** Puts the shutters (down) and the board in. */
	private static void cut(ServerLevel level, Faction f, Storefronts.Front at) {
		String wood = BuiltInRegistries.BLOCK.getKey(level.getBlockState(at.door()).getBlock()).getPath();
		Block trapdoor = wood.endsWith("_door") ? Townscape.named(wood.replace("_door", "_trapdoor")) : Palette.at(level, f.seat()).trapdoor().getBlock();
		if (!(trapdoor instanceof TrapDoorBlock) || trapdoor == Blocks.IRON_TRAPDOOR) {
			trapdoor = Blocks.SPRUCE_TRAPDOOR;
		}
		BlockState shutter = trapdoor.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, at.way().getOpposite())
			.setValue(BlockStateProperties.HALF, Half.TOP).setValue(BlockStateProperties.OPEN, true);
		for (BlockPos p : at.shutters()) {
			level.setBlock(p, shutter, Block.UPDATE_ALL);
		}
		if (!at.board().equals(at.lantern())) {
			Block sign = Townscape.named(BuiltInRegistries.BLOCK.getKey(trapdoor).getPath().replace("_trapdoor", "_wall_sign"));
			level.setBlock(at.board(), (sign instanceof WallSignBlock ? sign : Blocks.OAK_WALL_SIGN).defaultBlockState().setValue(WallSignBlock.FACING, at.way()), Block.UPDATE_ALL);
		}
		level.playSound(null, at.shutters().getFirst(), SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1.0F, 0.9F);
	}
}
