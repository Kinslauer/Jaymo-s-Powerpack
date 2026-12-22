package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A building a builder crew can put up: its footprint and every block in the order it's laid (bottom up), offsets from
 * the plot's lowest north-west corner. Blueprints are drawn in code from the faction's {@link Palette} (or a camp's own
 * materials), like {@link Castle}. The construction code places a blueprint block by block from real items in storage;
 * each faction type's growth order is the list registered here.
 */
public record Blueprint(String id, int width, int depth, int height, List<Placement> blocks, List<Spot> spots) {
	/** One block of the building: where (relative to the plot's corner) and what. */
	public record Placement(BlockPos offset, BlockState state) {
	}

	/**
	 * A place in the building kept for someone ({@link Spots}): where they stand (relative to the plot's corner, the block their
	 * feet are in), who it's for ({@link Spots#ROLES}: a cook at the stove, a courtier in the hall, a seat by the hearth), and
	 * which way they face (null: any).
	 */
	public record Spot(BlockPos offset, String role, @Nullable Direction facing) {
	}

	/**
	 * Every cooking fire under the building's roof gets a chimney over it ({@link Flues#fit}; Andy, 2026-12-20: "every
	 * generated and built cooking instrument built indoors needs to have a chimney above"), however the blueprint was drawn.
	 */
	public Blueprint {
		Flues.Fitted fitted = Flues.fit(blocks, width, depth, height);
		blocks = fitted.blocks();
		height = fitted.height();
	}

	/** A building with no spots marked (the people in it find their places from what's inside, {@link Spots}). */
	public Blueprint(String id, int width, int depth, int height, List<Placement> blocks) {
		this(id, width, depth, height, blocks, List.of());
	}

	/** This building's blocks swapped for {@code blocks}, its spots kept. */
	public Blueprint withBlocks(List<Placement> blocks) {
		return new Blueprint(this.id, this.width, this.depth, this.height, blocks, this.spots);
	}

	/** Makes a blueprint for a faction at a site (its level, for materials or the lie of the land). */
	@FunctionalInterface
	public interface Maker {
		Blueprint make(ServerLevel level, Faction faction);
	}

	/**
	 * (0.5.7) Makes one variant of a building: the same {@code variant} always draws the same building, so a project
	 * keeps its look once staked. Variant 0 is the building as first designed (projects saved before variants).
	 */
	@FunctionalInterface
	public interface Varied {
		Blueprint make(ServerLevel level, Faction faction, long variant);
	}

	/** One entry in a faction type's growth order: a building, how many of it at most, and from what settlement size. */
	public record Entry(String id, Varied maker, int max, int minPopulation) {
		/** A building that's always drawn the same way (camps, ruins). */
		public Entry(String id, Maker maker, int max, int minPopulation) {
			this(id, (level, faction, variant) -> maker.make(level, faction), max, minPopulation);
		}
	}

	private static final Map<FactionType, List<Entry>> CATALOGUE = new EnumMap<>(FactionType.class);

	/** Adds a building to a faction type's growth order (in the order they're registered). */
	public static void register(FactionType type, Entry entry) {
		// (a pattern book may stand in for it: {@link Library})
		CATALOGUE.computeIfAbsent(type, t -> new ArrayList<>()).add(TradeSigns.hung(type, Library.wrap(entry)));
	}

	/** A faction type's growth order. */
	public static List<Entry> catalogue(FactionType type) {
		return Collections.unmodifiableList(CATALOGUE.getOrDefault(type, List.of()));
	}

	/**
	 * Reads a saved structure template (a structure block's file, as {@code StructureTemplate.save} writes it) into a
	 * blueprint: every block but air, structure voids, jigsaws and structure blocks, trimmed to what's there, its lowest
	 * layer laid in place of the ground. Containers come empty (a blueprint has no contents). Null if it holds no blocks.
	 */
	public static @Nullable Blueprint fromTemplate(String id, CompoundTag tag) {
		ListTag palette = tag.getList("palette").orElseGet(() -> tag.getListOrEmpty("palettes").getListOrEmpty(0));
		List<BlockState> states = new ArrayList<>();
		for (int i = 0; i < palette.size(); i++) {
			states.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK, palette.getCompoundOrEmpty(i)));
		}
		List<Placement> raw = new ArrayList<>();
		List<Spot> marks = new ArrayList<>();
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE,
			maxZ = Integer.MIN_VALUE;
		ListTag blocks = tag.getListOrEmpty("blocks");
		for (int i = 0; i < blocks.size(); i++) {
			CompoundTag b = blocks.getCompoundOrEmpty(i);
			int s = b.getIntOr("state", -1);
			if (s < 0 || s >= states.size()) {
				continue;
			}
			BlockState state = states.get(s);
			ListTag pos = b.getListOrEmpty("pos");
			BlockPos at = new BlockPos(pos.getIntOr(0, 0), pos.getIntOr(1, 0), pos.getIntOr(2, 0));
			if (state.is(Blocks.STRUCTURE_BLOCK)) {
				// (a DATA structure block marked "spot:<role>" or "spot:<role>:<facing>" is a spot: Spots)
				Spot spot = Spots.mark(at, b.getCompoundOrEmpty("nbt"));
				if (spot != null) {
					marks.add(spot);
				}
				continue;
			}
			if (state.isAir() || state.is(Blocks.STRUCTURE_VOID) || state.is(Blocks.JIGSAW)) {
				continue;
			}
			raw.add(new Placement(at, state));
			minX = Math.min(minX, at.getX());
			minY = Math.min(minY, at.getY());
			minZ = Math.min(minZ, at.getZ());
			maxX = Math.max(maxX, at.getX());
			maxY = Math.max(maxY, at.getY());
			maxZ = Math.max(maxZ, at.getZ());
		}
		if (raw.isEmpty()) {
			return null;
		}
		List<Placement> placed = new ArrayList<>();
		for (Placement pl : raw) {
			placed.add(new Placement(pl.offset().offset(-minX, -minY, -minZ), pl.state()));
		}
		int w = maxX - minX + 1, d = maxZ - minZ + 1, h = maxY - minY + 1;
		List<Spot> spots = new ArrayList<>();
		for (Spot m : marks) {
			BlockPos o = m.offset().offset(-minX, -minY, -minZ);
			if (o.getX() >= 0 && o.getX() < w && o.getZ() >= 0 && o.getZ() < d && o.getY() >= 0 && o.getY() <= h) {
				spots.add(new Spot(o, m.role(), m.facing()));
			}
		}
		return new Blueprint(id, w, d, h, List.copyOf(placed), List.copyOf(spots));
	}
}
