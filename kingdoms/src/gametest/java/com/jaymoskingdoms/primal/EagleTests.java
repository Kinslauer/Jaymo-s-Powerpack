package com.jaymoskingdoms.primal;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** The harpy and Philippine eagles ({@link WildEagle}) and their nests: the snatch, the way home, the theft and the hatching. */
public final class EagleTests {
	private static final BlockPos FLOOR = new BlockPos(4, 1, 4), ON = FLOOR.above();

	/** A nest at {@link #ON} with {@code eggs} in it, on a stone. */
	private static BlockPos nest(GameTestHelper helper, int eggs) {
		helper.setBlock(FLOOR, Blocks.STONE);
		helper.setBlock(ON, PrimalEagles.NEST.defaultBlockState().setValue(EagleNest.EGGS, eggs).setValue(EagleNest.BIRD, EagleBreed.PHILIPPINE));
		return helper.absolutePos(ON);
	}

	/** It stoops on a rabbit, lifts it well up and the fall (or the next blow) kills it. */
	@GameTest(maxTicks = 1200, skyAccess = true)
	public void snatchesAndDropsARabbit(GameTestHelper helper) {
		helper.setBlock(FLOOR, Blocks.STONE);
		Rabbit rabbit = helper.spawnWithNoFreeWill(EntityTypes.RABBIT, ON);
		WildEagle eagle = helper.spawn(PrimalEagles.type(EagleBreed.HARPY), new BlockPos(1, 2, 1));
		eagle.setTarget(rabbit);
		double from = rabbit.getY();
		double[] high = {from};
		helper.onEachTick(() -> high[0] = Math.max(high[0], rabbit.getY()));
		helper.succeedWhen(() -> {
			if (high[0] < from + 15.0) {
				throw helper.assertionException("the rabbit has been up only %s blocks", high[0] - from);
			}
			if (rabbit.isAlive()) {
				throw helper.assertionException("the rabbit should be dead");
			}
		});
	}

	/** Flown up, it comes back down onto its own nest. */
	@GameTest(maxTicks = 3000, skyAccess = true)
	public void comesHomeToItsNest(GameTestHelper helper) {
		BlockPos nest = nest(helper, 0);
		WildEagle eagle = helper.spawn(PrimalEagles.type(EagleBreed.HARPY), new BlockPos(1, 2, 1));
		eagle.mind.nest(nest);
		eagle.mind.takeOff();
		boolean[] flown = {false};
		helper.onEachTick(() -> flown[0] |= eagle.getY() > nest.getY() + 4.0);
		helper.succeedWhen(() -> {
			if (!flown[0] || eagle.way().aloft() || !eagle.blockPosition().closerThan(nest, 1.5)) {
				throw helper.assertionException("it should have flown (%s) and be sitting at %s, not %s at %s", flown[0], nest, eagle.way(),
					eagle.blockPosition());
			}
		});
	}

	/** An egg taken comes to hand, and the nest's birds go for the thief. */
	@GameTest
	public void robbedParentsAttack(GameTestHelper helper) {
		BlockPos nest = nest(helper, 2);
		WildEagle eagle = helper.spawn(PrimalEagles.type(EagleBreed.PHILIPPINE), new BlockPos(2, 2, 2));
		eagle.mind.nest(nest);
		Player thief = helper.makeMockPlayer(GameType.SURVIVAL);
		thief.setPos(nest.getX() + 2.5, nest.getY(), nest.getZ() + 0.5);
		thief.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		helper.useBlock(ON, thief);
		helper.assertBlockProperty(ON, EagleNest.EGGS, 1);
		if (!thief.getInventory().contains(new ItemStack(PrimalEagles.egg(EagleBreed.PHILIPPINE)))) {
			throw helper.assertionException("the egg should be in the thief's hands");
		}
		if (eagle.getTarget() != thief || !eagle.mind.holdsAgainst(thief)) {
			throw helper.assertionException("the eagle should be after the thief, not %s", eagle.getTarget());
		}
		helper.succeed();
	}

	/** Two eggs in a nest hatch into two chicks that know it for theirs. */
	@GameTest
	public void eggsHatchInTheNest(GameTestHelper helper) {
		BlockPos nest = nest(helper, 2);
		ServerLevel level = helper.getLevel();
		for (int i = 0; i < 2000 && level.getBlockState(nest).getValue(EagleNest.EGGS) > 0; i++) {
			level.getBlockState(nest).randomTick(level, nest, level.getRandom());
		}
		List<Mob> chicks = EagleNests.chicks(level, nest);
		if (chicks.size() != 2 || !chicks.stream().allMatch(c -> c.getType() == PrimalEagles.type(EagleBreed.PHILIPPINE)
			&& nest.equals(c.getAttached(EagleMind.NEST)))) {
			throw helper.assertionException("two Philippine chicks should have hatched, each with this nest, not %s", chicks);
		}
		helper.succeed();
	}

	/** Broken by hand, a nest gives sticks and its eggs; with shears, itself. */
	@GameTest
	public void nestDrops(GameTestHelper helper) {
		BlockPos nest = nest(helper, 2);
		ServerLevel level = helper.getLevel();
		BlockState state = level.getBlockState(nest);
		List<ItemStack> hand = Block.getDrops(state, level, nest, null);
		List<ItemStack> shears = Block.getDrops(state, level, nest, null, helper.makeMockPlayer(GameType.SURVIVAL), new ItemStack(Items.SHEARS));
		if (hand.stream().noneMatch(s -> s.is(Items.STICK)) || eggs(hand) != 2 || hand.stream().anyMatch(s -> s.is(PrimalEagles.NEST.asItem()))) {
			throw helper.assertionException("by hand a nest should give sticks and two eggs, not %s", hand);
		}
		if (shears.stream().noneMatch(s -> s.is(PrimalEagles.NEST.asItem())) || eggs(shears) != 2 || shears.stream().anyMatch(s -> s.is(Items.STICK))) {
			throw helper.assertionException("shears should take a nest whole with two eggs, not %s", shears);
		}
		helper.succeed();
	}

	private static int eggs(List<ItemStack> drops) {
		return drops.stream().filter(s -> PrimalEagles.breedOf(s) == EagleBreed.PHILIPPINE).mapToInt(ItemStack::getCount).sum();
	}
}
