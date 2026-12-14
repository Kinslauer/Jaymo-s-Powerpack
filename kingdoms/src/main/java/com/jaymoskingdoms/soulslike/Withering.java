package com.jaymoskingdoms.soulslike;

import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Soulslike Weaponry's corrupt ground ({@code CorruptGround}), rewritten: the Monarch of Chaos withers the grass and dirt he
 * walks on and the plants on it. Withered ground ({@link WitheredGroundBlock}) ages in the light and turns back, its plants
 * with it; while he stands near, it stays fresh. Withered ground and flowers wear down the armour of a player on them, as the
 * old mod's Decay did.
 */
public final class Withering {
	/** How far round him the ground withers (blocks), and how often he looks (ticks). */
	static final int RANGE = 6, EVERY = 5;
	/** How long withered ground waits before its first look at the light (ticks). */
	static final int FIRST_LOOK_MIN = 50, FIRST_LOOK_MAX = 90;
	/** How often withered ground or a withered flower wears a player's armour (ticks), and by how much. */
	static final int WEAR_EVERY = 10, WEAR = 1;
	/** The vanilla flowers a withered flower may have been and turns back into. */
	static final List<Block> SMALL = List.of(Blocks.DANDELION, Blocks.POPPY, Blocks.BLUE_ORCHID, Blocks.ALLIUM, Blocks.AZURE_BLUET, Blocks.RED_TULIP,
		Blocks.ORANGE_TULIP, Blocks.WHITE_TULIP, Blocks.PINK_TULIP, Blocks.OXEYE_DAISY, Blocks.CORNFLOWER, Blocks.LILY_OF_THE_VALLEY);
	static final List<Block> TALL = List.of(Blocks.SUNFLOWER, Blocks.LILAC, Blocks.ROSE_BUSH, Blocks.PEONY);

	private Withering() {
	}

	private static Map<Block, Block> ground() {
		return Map.of(Blocks.GRASS_BLOCK, Souls.WITHERED_GRASS_BLOCK, Blocks.DIRT, Souls.WITHERED_DIRT);
	}

	private static Map<Block, Block> plants() {
		return Map.of(Blocks.SHORT_GRASS, Souls.WITHERED_GRASS, Blocks.FERN, Souls.WITHERED_FERN, Blocks.SWEET_BERRY_BUSH, Souls.WITHERED_BERRY_BUSH);
	}

	private static Map<Block, Block> tall() {
		return Map.of(Blocks.TALL_GRASS, Souls.WITHERED_TALL_GRASS, Blocks.LARGE_FERN, Souls.WITHERED_LARGE_FERN);
	}

	/** Withers the grass and dirt in a ring round where he stands (and what grows on it), and keeps withered ground fresh. */
	public static void spread(LivingEntity by, ServerLevel level, int range) {
		if (!by.onGround()) {
			return;
		}
		BlockPos center = by.blockPosition();
		Map<Block, Block> ground = ground(), plants = plants(), tall = tall();
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-range, -1, -range), center.offset(range, -1, range))) {
			if (!pos.closerToCenterThan(by.position(), range)) {
				continue;
			}
			BlockState state = level.getBlockState(pos);
			if (state.getBlock() instanceof WitheredGroundBlock withered) {
				withered.freshen(state, level, pos);
				continue;
			}
			Block into = ground.get(state.getBlock());
			if (into == null) {
				continue;
			}
			BlockPos up = pos.above();
			BlockState above = level.getBlockState(up);
			if (SMALL.contains(above.getBlock())) {
				level.setBlock(up, Souls.HYDRANGEA.defaultBlockState(), Block.UPDATE_ALL);
			} else if (plants.containsKey(above.getBlock())) {
				level.setBlock(up, plants.get(above.getBlock()).defaultBlockState(), Block.UPDATE_ALL);
			} else if (tall.containsKey(above.getBlock()) || TALL.contains(above.getBlock())) {
				Block plant = tall.getOrDefault(above.getBlock(), Souls.OLEANDER);
				level.removeBlock(up, false);
				DoublePlantBlock.placeAt(level, plant.defaultBlockState(), up, Block.UPDATE_CLIENTS);
			}
			level.setBlock(pos.immutable(), into.defaultBlockState(), Block.UPDATE_ALL);
			level.scheduleTick(pos.immutable(), into, Mth.nextInt(by.getRandom(), FIRST_LOOK_MIN, FIRST_LOOK_MAX));
		}
	}

	/** A random vanilla flower, small or tall. */
	static Block flower(boolean tall, RandomSource random) {
		List<Block> from = tall ? TALL : SMALL;
		return from.get(random.nextInt(from.size()));
	}

	/** Wears down a player's armour while they're on withered ground or in a withered flower. */
	static void wear(Level level, LivingEntity entity) {
		if (level.isClientSide() || !(entity instanceof Player player) || level.getGameTime() % WEAR_EVERY != 0) {
			return;
		}
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			ItemStack worn = player.getItemBySlot(slot);
			if (!worn.isEmpty()) {
				worn.hurtAndBreak(WEAR, player, slot);
			}
		}
	}
}
