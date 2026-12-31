package com.jaymoskingdoms.world.animals;

import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Locks;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.phys.AABB;

/** Keepers build on bare turf. Drovers need headroom, the orchard needs light and
 * the cat keepers watch the trail from above. Old yards survive a change of trade. */
final class AnimalYards {
	private static final AttachmentType<Map<String, BlockPos>> SITES = AttachmentRegistry.create(
		JaymosKingdoms.id("animal_yards"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, BlockPos.CODEC)));

	static void register() {}

	static BlockPos site(ServerLevel level, Faction f, String trade) {
		return level.getAttachedOrElse(SITES, Map.of()).get(f.id() + "/" + trade);
	}

	static void establish(ServerLevel level, Faction f, String trade) {
		if (trade.isEmpty() || trade.equals("crab") || site(level, f, trade) != null) return;
		for (int attempt = 0; attempt < 8; attempt++) {
			BlockPos trial = f.seat().offset(level.getRandom().nextInt(57) - 28, 0, level.getRandom().nextInt(57) - 28);
			if (!level.isPositionEntityTicking(trial) || trial.distSqr(f.seat()) < 100) continue;
			BlockPos p = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, trial);
			if (!clear(level, f, p)) continue;
			build(level, p, trade);
			var sites = new HashMap<>(level.getAttachedOrElse(SITES, Map.of()));
			sites.put(f.id() + "/" + trade, p);
			level.setAttached(SITES, Map.copyOf(sites));
			return;
		}
	}

	private static boolean clear(ServerLevel level, Faction f, BlockPos p) {
		for (int x = -2; x <= 2; x++) {
			for (int z = -1; z <= 2; z++) {
				BlockPos q = p.offset(x, 0, z);
				if (!level.isPositionEntityTicking(q) || Locks.barredTo(level, q, f)) return false;
				var ground = level.getBlockState(q.below());
				if (!ground.is(Blocks.GRASS_BLOCK) && !ground.is(Blocks.DIRT) && !ground.is(Blocks.SAND)) return false;
				Faction land = Factions.at(level.getServer(), level, q);
				if (land != null && land.id() != f.id()) return false;
				for (int h = 0; h <= 5; h++) if (!level.isEmptyBlock(q.above(h))) return false;
			}
		}
		return level.getEntities(null, new AABB(p).inflate(2, 2.5, 2).move(0, 2.5, 0)).isEmpty();
	}

	private static void put(ServerLevel level, BlockPos pos, Block block) {
		level.setBlockAndUpdate(pos, block.defaultBlockState());
	}

	private static void build(ServerLevel level, BlockPos p, String trade) {
		boolean shrine = trade.equals("lion");
		boolean arch = trade.equals("elephant") || trade.equals("giraffe");
		boolean orchard = trade.equals("butterfly");
		int height = arch ? 5 : 3;
		for (int x = -2; x <= 2; x++) {
			for (int z = -1; z <= 1; z++) {
				BlockPos q = p.offset(x, 0, z);
				if (Math.abs(x) == 2 && z != 0) {
					for (int h = 0; h < height; h++)
						put(level, q.above(h), shrine ? Blocks.CUT_SANDSTONE : Blocks.STRIPPED_ACACIA_LOG);
				}
				if (!arch || z != 0) put(level, q.above(height), shrine ? Blocks.RED_SANDSTONE_SLAB
					: orchard ? Blocks.STAINED_GLASS.pick(DyeColor.YELLOW) : trade.equals("tiger") ? Blocks.JUNGLE_PLANKS : Blocks.ACACIA_SLAB);
			}
		}
		switch (trade) {
			case "giraffe" -> {
				for (int x = -1; x <= 1; x++) put(level, p.offset(x, 0, -1), Blocks.OAK_STAIRS);
				put(level, p.offset(-2, 4, 2), Blocks.WOOL.pick(DyeColor.YELLOW));
				put(level, p.offset(2, 4, 2), Blocks.WOOL.pick(DyeColor.BLACK));
			}
			case "elephant" -> {
				put(level, p.offset(1, 0, -1), Blocks.BARREL);
				put(level, p.east(2), Blocks.HAY_BLOCK);
				put(level, p.offset(2, 1, 0), Blocks.HAY_BLOCK);
			}
			case "tiger" -> {
				for (int h = 0; h < height; h++)
					level.setBlockAndUpdate(p.offset(2, h, 2), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
				for (int x = -2; x <= 2; x++) put(level, p.offset(x, 4, -1), Blocks.JUNGLE_FENCE);
			}
			case "rat" -> {
				put(level, p.north(), Blocks.CHEST);
				put(level, p.north().west(), Blocks.HAY_BLOCK);
				put(level, p.north().east(), Blocks.COMPOSTER);
			}
			case "butterfly" -> {
				for (int x = -1; x <= 1; x++) {
					put(level, p.offset(x, 0, -1), Blocks.DIRT);
					put(level, p.offset(x, 1, -1), x == 0 ? Blocks.CORNFLOWER : Blocks.OXEYE_DAISY);
				}
			}
			case "lion" -> {
				put(level, p.north(), Blocks.CHISELED_SANDSTONE);
				put(level, p.north().above(), Blocks.LANTERN);
				put(level, p.west(), Blocks.SANDSTONE_SLAB);
				put(level, p.east(), Blocks.SANDSTONE_SLAB);
			}
		}
		put(level, p.offset(-2, 0, 0), Blocks.BARREL);
		put(level, p.offset(-2, 1, 0), Blocks.LANTERN);
		level.setBlockAndUpdate(p.offset(-2, 2, 2), Blocks.ACACIA_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.SOUTH));
	}

	static void board(ServerLevel level, Faction f, Component event, Component rider, Component animal, Component score) {
		BlockPos site = site(level, f, AnimalTowns.kind(level, f));
		if (site == null) return;
		BlockPos pos = site.offset(-2, 2, 2);
		if (level.isPositionEntityTicking(pos) && level.getBlockState(pos).is(Blocks.ACACIA_WALL_SIGN)
			&& level.getBlockEntity(pos) instanceof SignBlockEntity sign && !sign.isWaxed()) {
			var lines = List.of(event, rider, animal, score);
			sign.setText(new SignText(lines, lines, DyeColor.BLACK, false), SignTextSlot.FRONT);
			level.sendBlockUpdated(pos, sign.getBlockState(), sign.getBlockState(), Block.UPDATE_CLIENTS);
		}
	}
}
