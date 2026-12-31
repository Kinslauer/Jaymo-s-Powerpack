package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.Blueprint;
import com.jaymoskingdoms.Buildings;
import com.jaymoskingdoms.CampBuildings;
import com.jaymoskingdoms.Construction;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Outliers;
import com.jaymoskingdoms.OutlyingDesigns;
import com.jaymoskingdoms.VillageStyles;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;

/**
 * The lairs of the monster contracts ({@link Contracts}), each with its reason to be where it is, and the reason written
 * into what is built (and into the log when it is):
 * <ul>
 * <li><b>den</b>: a hollow dug into a bank above the common grazing, bones of stock and tufts of wool about it. Why: the
 * flock drifts to the wood's edge, and whatever hunts the wood is drawn to it.</li>
 * <li><b>churchyard</b>: old stones with the earth heaped and dug under one. Why: what eats the dead goes where the dead are laid.</li>
 * <li><b>mire</b>: a rotted landing at a pool, a net torn on its posts. Why: whatever lives in the water takes who works at its edge.</li>
 * <li><b>camp</b>: a hunter who went too far, camped ({@link HunterDesigns#camp}). Why: a changed hunter cannot go among people, and camps where the road does not pass.</li>
 * <li><b>cabin</b>: a woodsman's cabin gone quiet ({@link OutlyingDesigns#exileCabin}). Why: someone who must not be seen needs a roof the road does not pass.</li>
 * </ul>
 * Each faces the town it threatens. The troll holds (a later patch) add a design with {@link #design}.
 */
final class ContractLairs {
	/** The drawings by lair id; another patch's lair adds its own here. */
	private static final Map<String, Supplier<Blueprint>> DESIGNS = new HashMap<>();

	static {
		DESIGNS.put("den", ContractLairs::den);
		DESIGNS.put("churchyard", ContractLairs::churchyard);
		DESIGNS.put("mire", ContractLairs::mire);
		DESIGNS.put("cabin", OutlyingDesigns::exileCabin);
		DESIGNS.put("camp", HunterDesigns::camp);
	}

	private ContractLairs() {
	}

	/** A hook: the drawing of a lair another patch adds to {@link Contracts#addLair}. */
	static void design(String id, Supplier<Blueprint> drawing) {
		DESIGNS.put(id, drawing);
	}

	static boolean known(String id) {
		return DESIGNS.containsKey(id);
	}

	private static Direction facing(BlockPos at, BlockPos seat) {
		return Direction.getApproximateNearest(seat.getX() - at.getX(), 0, seat.getZ() - at.getZ());
	}

	/** Raises the lair {@code id} with its front at {@code at}, facing {@code seat}. */
	static void raise(ServerLevel level, String id, BlockPos at, BlockPos seat, RandomSource random) {
		Blueprint bp = DESIGNS.getOrDefault(id, ContractLairs::den).get();
		Outliers.stamp(level, bp, at, facing(at, seat));
		JaymosKingdoms.LOGGER.info("A {} lair rose at {} for a contract: {}", id, at, reason(id));
	}

	/** Where the quarry waits inside the lair {@code id} raised at {@code at}. */
	static BlockPos inside(ServerLevel level, String id, BlockPos at, BlockPos seat) {
		Blueprint bp = DESIGNS.getOrDefault(id, ContractLairs::den).get();
		BlockPos anchor = at.atY(VillageStyles.groundY(level, at.getX(), at.getZ()));
		CampBuildings.Placer placer = new CampBuildings.Placer(anchor, facing(at, seat), bp.width());
		return Construction.standable(level, placer.at(bp.width() / 2, 1, bp.depth() / 2), 3);
	}

	/** Why a lair is where it is (for the log). */
	static String reason(String id) {
		return switch (id) {
			case "den" -> "the flock drifts to the wood's edge, and what hunts the wood is drawn to it";
			case "churchyard" -> "what eats the dead goes where the dead are laid";
			case "mire" -> "what lives in the water takes who works at its edge";
			case "cabin" -> "someone who must not be seen needs a roof the road does not pass";
			case "camp" -> "a hunter who took the craft too far cannot go among people, and camps where the road does not pass";
			default -> "a hold chosen for what it keeps";
		};
	}

	// ---- the drawings ----------------------------------------------------------------------------------------------------

	/** A den (9 x 8): a hollow of coarse dirt under an earth bank, a rim of stones, bones and wool about it. */
	static Blueprint den() {
		Buildings.Sketch s = new Buildings.Sketch("contract_den", 9, 8, 4);
		for (int x = 0; x < 9; x++) {
			for (int z = 0; z < 8; z++) {
				s.set(x, 0, z, Blocks.COARSE_DIRT.defaultBlockState());
				boolean rim = x == 0 || x == 8 || z == 7;
				if (rim) {
					s.set(x, 1, z, Blocks.DIRT.defaultBlockState());
					if (z >= 5) {
						s.set(x, 2, z, Blocks.DIRT.defaultBlockState());
					}
				}
			}
		}
		s.set(2, 1, 2, Blocks.BONE_BLOCK.defaultBlockState());
		s.set(6, 1, 3, Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState());
		s.set(4, 1, 5, Blocks.BONE_BLOCK.defaultBlockState());
		s.set(3, 1, 4, Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState());
		s.set(7, 1, 1, Blocks.COBBLESTONE.defaultBlockState());
		s.set(1, 1, 1, Blocks.COBBLESTONE.defaultBlockState());
		return s.done();
	}

	/** A churchyard (11 x 9): a low wall, rows of stones, and one grave dug under and heaped. */
	static Blueprint churchyard() {
		Buildings.Sketch s = new Buildings.Sketch("contract_churchyard", 11, 9, 4);
		for (int x = 0; x < 11; x++) {
			for (int z = 0; z < 9; z++) {
				s.set(x, 0, z, Blocks.PODZOL.defaultBlockState());
				if ((x == 0 || x == 10 || z == 8) || (z == 0 && x != 5)) {
					s.set(x, 1, z, Blocks.COBBLESTONE_WALL.defaultBlockState());
				}
			}
		}
		for (int x = 2; x <= 8; x += 3) {
			for (int z = 2; z <= 6; z += 2) {
				s.set(x, 1, z, Blocks.COBBLESTONE_WALL.defaultBlockState());
				s.set(x, 2, z, Blocks.STONE_BRICK_SLAB.defaultBlockState());
			}
		}
		s.set(5, 0, 4, Blocks.AIR.defaultBlockState());
		s.set(5, 0, 5, Blocks.COARSE_DIRT.defaultBlockState());
		s.set(4, 1, 4, Blocks.COARSE_DIRT.defaultBlockState());
		s.set(6, 1, 4, Blocks.COARSE_DIRT.defaultBlockState());
		s.set(5, 1, 3, Blocks.BONE_BLOCK.defaultBlockState());
		return s.done();
	}

	/** A mire landing (9 x 9): a pool with a rotted plank landing, posts with a net torn between them, mud about. */
	static Blueprint mire() {
		Buildings.Sketch s = new Buildings.Sketch("contract_mire", 9, 9, 4);
		for (int x = 0; x < 9; x++) {
			for (int z = 0; z < 9; z++) {
				boolean pool = x >= 2 && x <= 6 && z >= 3 && z <= 7;
				s.set(x, 0, z, pool ? Blocks.MUD.defaultBlockState() : Blocks.MUD.defaultBlockState());
				if (pool) {
					s.set(x, 0, z, Blocks.WATER.defaultBlockState());
				}
			}
		}
		for (int z = 0; z <= 4; z++) {
			s.set(4, 1, z, Blocks.OAK_PLANKS.defaultBlockState());
		}
		s.set(3, 1, 1, Blocks.OAK_FENCE.defaultBlockState());
		s.set(3, 2, 1, Blocks.OAK_FENCE.defaultBlockState());
		s.set(5, 1, 1, Blocks.OAK_FENCE.defaultBlockState());
		s.set(5, 2, 1, Blocks.OAK_FENCE.defaultBlockState());
		s.set(4, 2, 1, Blocks.COBWEB.defaultBlockState());
		s.set(1, 1, 1, Blocks.BARREL.defaultBlockState());
		s.set(7, 1, 5, Blocks.BONE_BLOCK.defaultBlockState());
		return s.done();
	}
}
