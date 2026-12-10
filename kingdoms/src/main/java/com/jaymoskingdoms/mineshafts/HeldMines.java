package com.jaymoskingdoms.mineshafts;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.creatures.Creatures;
import com.jaymoskingdoms.creatures.Digger;
import com.jaymoskingdoms.creatures.Warrens;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * A shaft the diggers hold ({@link Mineshafts#held}, one of Moog's in {@link Mineshafts#HELD_ONE_IN}): its pieces are dressed
 * as the land round a player comes to be loaded, once each. Every piece has some {@link #WEB} cobwebs hung from its
 * ceiling and, now and then, a lidded pit with stakes at the bottom and a digger waiting in a nook ({@link Warrens#pitAt}),
 * dug into the corridor's floor. The deepest piece is the elder's chamber: the warren chest ({@code chests/digger_mine}, their
 * haul of ore, gems and old miners' gear), an elder and two of its keepers. Who else lives there is
 * {@link ShaftDwellers}' to keep up, diggers only. A shaft's pieces are only touched when their land is made and loaded, and
 * each is written down ({@link #DRESSED}) so it is dressed once.
 */
final class HeldMines {
	// ---- tuning ----
	/** How often (ticks) the land round each player is looked at, how far (chunks), and how many pieces are dressed in one look. */
	static final int EVERY = 200, LOOK_CHUNKS = 3, PIECES_PER_LOOK = 4;
	/** The cobwebs tried for per this many blocks of a piece's floor area, and the chance of a pit in a piece, and how many it may have. */
	static final int WEB_PER_AREA = 14;
	static final float PIT_CHANCE = 0.6F;
	static final int PITS_MOST = 2, PIT_TRIES = 24;
	/** What the elder's chest holds. */
	static final ResourceKey<LootTable> CHEST_LOOT = ResourceKey.create(Registries.LOOT_TABLE, JaymosKingdoms.id("chests/digger_mine"));

	/** The pieces dressed (a held shaft's start chunk and the piece's place in it, mixed into one number). */
	static final AttachmentType<List<Long>> DRESSED = AttachmentRegistry.create(JaymosKingdoms.id("held_mines_dressed"),
		builder -> builder.persistent(Codec.LONG.listOf()));

	private HeldMines() {
	}

	static void register() {
		if (!Mineshafts.LOADED) {
			return;
		}
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.dimension() == Level.OVERWORLD && level.getGameTime() % EVERY == 0L) {
				look(level);
			}
		});
	}

	private static long mark(StructureStart start, int piece) {
		return Long.rotateLeft(start.getChunkPos().pack(), 8) ^ piece;
	}

	private static void look(ServerLevel level) {
		Set<Long> done = new HashSet<>(level.getAttachedOrElse(DRESSED, List.<Long>of()));
		List<Long> added = new ArrayList<>();
		Set<Long> seen = new HashSet<>();
		var structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		int budget = PIECES_PER_LOOK;
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			int px = player.blockPosition().getX() >> 4, pz = player.blockPosition().getZ() >> 4;
			for (int cx = px - LOOK_CHUNKS; cx <= px + LOOK_CHUNKS && budget > 0; cx++) {
				for (int cz = pz - LOOK_CHUNKS; cz <= pz + LOOK_CHUNKS && budget > 0; cz++) {
					for (StructureStart start : Loaded.startsForStructure(level, cx, cz, (Structure s) -> structures.wrapAsHolder(s).is(Mineshafts.SHAFTS))) {
						if (seen.add(start.getChunkPos().pack()) && Mineshafts.held(level, start)) {
							budget -= dress(level, start, done, added, budget);
						}
					}
				}
			}
		}
		if (!added.isEmpty()) {
			List<Long> all = new ArrayList<>(level.getAttachedOrElse(DRESSED, List.<Long>of()));
			all.addAll(added);
			level.setAttached(DRESSED, List.copyOf(all));
		}
	}

	/** Dresses up to {@code budget} of the shaft's pieces whose land is made and not yet done; how many were. */
	private static int dress(ServerLevel level, StructureStart start, Set<Long> done, List<Long> added, int budget) {
		List<StructurePiece> pieces = start.getPieces();
		int deepest = deepest(pieces);
		int count = 0;
		for (int i = 0; i < pieces.size() && count < budget; i++) {
			long mark = mark(start, i);
			BoundingBox box = pieces.get(i).getBoundingBox();
			if (done.contains(mark) || !Loaded.made(level, box.minX() - 2, box.minZ() - 2, box.maxX() + 2, box.maxZ() + 2)) {
				continue;
			}
			RandomSource random = RandomSource.create(mark * 0x9E3779B97F4A7C15L ^ level.getSeed());
			webs(level, box, random);
			if (i == deepest) {
				chamber(level, box, random);
			} else if (random.nextFloat() < PIT_CHANCE) {
				pits(level, box, random);
			}
			done.add(mark);
			added.add(mark);
			count++;
		}
		return count;
	}

	/** The lowest piece, the biggest of those level with it: the elder's chamber. */
	private static int deepest(List<StructurePiece> pieces) {
		int best = 0;
		for (int i = 1; i < pieces.size(); i++) {
			BoundingBox a = pieces.get(i).getBoundingBox(), b = pieces.get(best).getBoundingBox();
			if (a.minY() < b.minY() || a.minY() == b.minY() && (long)a.getXSpan() * a.getZSpan() * a.getYSpan() > (long)b.getXSpan() * b.getZSpan() * b.getYSpan()) {
				best = i;
			}
		}
		return best;
	}

	/** A random column inside {@code box}. */
	private static BlockPos column(BoundingBox box, RandomSource random) {
		return new BlockPos(box.minX() + random.nextInt(box.getXSpan()), box.maxY(), box.minZ() + random.nextInt(box.getZSpan()));
	}

	/** Cobwebs in the open under the ceiling, here and there. */
	private static void webs(ServerLevel level, BoundingBox box, RandomSource random) {
		int tries = Math.max(2, box.getXSpan() * box.getZSpan() / WEB_PER_AREA);
		for (int t = 0; t < tries; t++) {
			BlockPos top = column(box, random);
			for (int y = box.maxY(); y >= box.minY(); y--) {
				BlockPos at = top.atY(y);
				if (level.getBlockState(at).isAir() && level.getBlockState(at.above()).isSolid() && level.getFluidState(at).isEmpty()) {
					level.setBlock(at, Blocks.COBWEB.defaultBlockState(), Block.UPDATE_CLIENTS);
					break;
				}
			}
		}
	}

	/** Up to {@link #PITS_MOST} pits, with their lids, in open corridor floor. */
	private static void pits(ServerLevel level, BoundingBox box, RandomSource random) {
		int made = 0;
		for (int t = 0; t < PIT_TRIES && made < PITS_MOST; t++) {
			BlockPos at = floor(level, box, random);
			if (at == null) {
				continue;
			}
			Warrens.pitAt(level, at.below());
			if (level.getBlockState(at.below()).is(Creatures.TRAP_COVER)) {
				made++;
			}
		}
	}

	/** An open cell with a solid floor and head room in {@code box}, or null. Rails, torches and the like are not air, so are left alone. */
	private static BlockPos floor(ServerLevel level, BoundingBox box, RandomSource random) {
		BlockPos top = column(box, random);
		for (int y = box.maxY(); y >= box.minY(); y--) {
			BlockPos at = top.atY(y);
			if (level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir() && level.getBlockState(at.below()).isSolid()
				&& level.getBlockState(at.below()).getFluidState().isEmpty() && !level.canSeeSky(at)) {
				return at;
			}
		}
		return null;
	}

	/** The elder's chamber in {@code box}: the chest on a floor, the elder and two keepers beside it. */
	private static void chamber(ServerLevel level, BoundingBox box, RandomSource random) {
		BlockPos spot = ShaftMiners.floor(level, box);
		if (spot == null) {
			return;
		}
		BlockPos chest = null;
		for (Direction side : Direction.Plane.HORIZONTAL.shuffledCopy(random)) {
			BlockPos n = spot.relative(side);
			if (level.getBlockState(n).isAir() && level.getBlockState(n.above()).isAir() && level.getBlockState(n.below()).isSolid()) {
				chest = n;
				break;
			}
		}
		if (chest == null) {
			return;
		}
		level.setBlock(chest, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
		if (level.getBlockEntity(chest) instanceof RandomizableContainerBlockEntity chestBox) {
			chestBox.setLootTable(CHEST_LOOT, random.nextLong());
		}
		Warrens.digger(level, spot, spot, Digger.ELDER, true);
		Warrens.digger(level, spot, spot, Digger.HAULER, true);
		Warrens.digger(level, spot, spot, Digger.COMMON, true);
	}
}
