package com.jaymoskingdoms.mineshafts;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jspecify.annotations.Nullable;

/**
 * (medieval picks: Mineshafts) Moog's Mineshafts Reimagined's shafts (mod id {@value #MOD}, shipped unchanged) tied into
 * our world, through this compat class: settlements near one send miners into it ({@link ShaftMiners}), its chests and
 * barrels carry our goods ({@link ShaftLoot}), quakes bring its unshored ceilings down ({@link ShaftCollapse}), and its
 * dark keeps its own dwellers by depth and land ({@link ShaftDwellers}), and its own villagers are its miners or, in a held
 * shaft, captives, with now and then a prisoner in its cells ({@link ShaftFolk}). The shafts are the structures in
 * {@code #jaymoskingdoms:old_shafts}: its shafts where it is loaded (optional entries), and the game's own mineshafts,
 * which it replaces (so without it the game's own are worked, shored and haunted the same way).
 * <p>
 * One of its shafts in {@link #HELD_ONE_IN} is <b>held by diggers</b> ({@link #held}, {@link HeldMines}): never one a
 * settlement works, dressed with digger pits, webs and an elder's chamber, and lived in by diggers alone.
 */
public final class Mineshafts {
	public static final String MOD = "mmr";
	/** Whether Moog's Mineshafts Reimagined is loaded. */
	public static final boolean LOADED = FabricLoader.getInstance().isModLoaded(MOD);
	/** The mineshafts: its and the game's. */
	public static final TagKey<Structure> SHAFTS = TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("old_shafts"));

	/** One of its shafts in this many is held by diggers. */
	public static final int HELD_ONE_IN = 4;

	private Mineshafts() {
	}

	public static void register() {
		ShaftLoot.register();
		ShaftMiners.register();
		ShaftDwellers.register();
		HeldMines.register();
		ShaftFolk.register();
		JaymosKingdoms.LOGGER.debug("shaft attachments: {} {}", ShaftMiners.POST, ShaftMiners.MANNED);
	}

	/** The mineshaft with a piece at {@code pos}, or an invalid start. */
	static StructureStart at(ServerLevel level, BlockPos pos) {
		return com.jaymoskingdoms.Loaded.structureWithPieceAt(level, pos, h -> h.is(SHAFTS));
	}

	/** Whether {@code pos} is in one of a mineshaft's pieces. */
	public static boolean in(ServerLevel level, BlockPos pos) {
		return at(level, pos).isValid();
	}

	/** Whether {@code pos} is in a mineshaft's piece or is the rock just over one (its ceiling: a corridor's box stops under it). */
	static boolean inOrOver(ServerLevel level, BlockPos pos) {
		return in(level, pos) || in(level, pos.below());
	}

	/** The box of the mineshaft piece {@code pos} is in, or null. */
	static @Nullable BoundingBox piece(ServerLevel level, BlockPos pos) {
		StructureStart start = at(level, pos);
		if (start.isValid()) {
			for (StructurePiece p : start.getPieces()) {
				if (p.getBoundingBox().isInside(pos)) {
					return p.getBoundingBox();
				}
			}
		}
		return null;
	}

	/**
	 * Whether the shaft {@code start} is one held by diggers: one in {@link #HELD_ONE_IN} of Moog's shafts, picked by
	 * where the shaft starts and the world's seed (so it is the same every time it is asked and after a restart), and
	 * never one a settlement already works.
	 */
	public static boolean held(ServerLevel level, StructureStart start) {
		if (!LOADED || !start.isValid()) {
			return false;
		}
		Identifier id = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(start.getStructure());
		if (id == null || !MOD.equals(id.getNamespace())) {
			return false;
		}
		long key = start.getChunkPos().pack();
		if (level.getAttachedOrElse(ShaftMiners.MANNED, List.<Long>of()).contains(key)) {
			return false;
		}
		long z = (level.getSeed() ^ key * 0x9E3779B97F4A7C15L) + 0x9E3779B97F4A7C15L;
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		z ^= z >>> 31;
		return Long.remainderUnsigned(z, HELD_ONE_IN) == 0L;
	}

	/** Whether {@code pos} is in a shaft held by diggers. */
	public static boolean heldAt(ServerLevel level, BlockPos pos) {
		StructureStart start = at(level, pos);
		return start.isValid() && held(level, start);
	}
}
