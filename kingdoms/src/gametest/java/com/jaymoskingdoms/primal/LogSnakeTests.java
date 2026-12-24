package com.jaymoskingdoms.primal;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** The log snake ({@link LogSnake}): the hollow log, its bite, its owner's neck and how it goes. */
public final class LogSnakeTests {
	private static final BlockPos MIDDLE = new BlockPos(4, 2, 4);

	private static List<LogSnake> about(GameTestHelper helper) {
		return helper.getLevel().getEntitiesOfClass(LogSnake.class, new AABB(helper.absolutePos(MIDDLE)).inflate(6.0));
	}

	private static HollowLogEntity log(GameTestHelper helper, Direction hole) {
		helper.setBlock(MIDDLE, PrimalSnake.HOLLOWS.get(Blocks.OAK_LOG).defaultBlockState().setValue(HollowLog.FACING, hole));
		return (HollowLogEntity) helper.getLevel().getBlockEntity(helper.absolutePos(MIDDLE));
	}

	/** One goes into a log, and is the same snake when the log's cut down. */
	@GameTest
	public void sleepsInALog(GameTestHelper helper) {
		CassowaryTests.floor(helper, Blocks.STONE);
		HollowLogEntity log = log(helper, Direction.EAST);
		LogSnake snake = CassowaryTests.put(helper, helper.spawn(PrimalSnake.SNAKE, new BlockPos(6, 2, 4)), new BlockPos(6, 2, 4));
		snake.colour(SnakeColour.APOSEMATIC);
		snake.setHealth(7.0F);
		log.enter(helper.getLevel(), snake);
		if (log.sleepers() != 1 || !about(helper).isEmpty()) {
			throw helper.assertionException("it should be in the log: %s in it, %s about", log.sleepers(), about(helper));
		}
		helper.getLevel().destroyBlock(helper.absolutePos(MIDDLE), true);
		List<LogSnake> out = about(helper);
		if (out.size() != 1 || out.get(0).colour() != SnakeColour.APOSEMATIC || out.get(0).getHealth() != 7.0F) {
			throw helper.assertionException("the same snake should have come out: %s", out);
		}
		helper.succeed();
	}

	/** Its hole is where its model shows it, however the log lies, and turning a log turns the hole with it. */
	@GameTest
	public void theHoleTurns(GameTestHelper helper) {
		var log = PrimalSnake.HOLLOWS.get(Blocks.OAK_LOG).defaultBlockState();
		for (Direction.Axis axis : Direction.Axis.values()) {
			for (Direction facing : Direction.Plane.HORIZONTAL) {
				var state = log.setValue(HollowLog.AXIS, axis).setValue(HollowLog.FACING, facing);
				if (HollowLog.hole(state).getAxis() == axis) {
					throw helper.assertionException("the hole of %s should be in its side, not its end", state);
				}
				var turned = state.rotate(net.minecraft.world.level.block.Rotation.CLOCKWISE_90);
				Direction was = HollowLog.hole(state), wants = was.getAxis() == Direction.Axis.Y ? was : was.getClockWise();
				if (HollowLog.hole(turned) != wants) {
					throw helper.assertionException("%s turned should have its hole %s, not %s", state, wants, HollowLog.hole(turned));
				}
			}
		}
		helper.succeed();
	}

	/** A tree is hollowed near its foot, and nothing else is. */
	@GameTest
	public void treesAreHollowed(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		helper.setBlock(4, 1, 4, Blocks.DIRT);
		for (int y = 2; y <= 6; y++) {
			helper.setBlock(4, y, 4, Blocks.BIRCH_LOG);
		}
		if (!HollowTrees.hollow(level, helper.absolutePos(new BlockPos(4, 6, 4)), RandomSource.create(1L))) {
			throw helper.assertionException("the birch should be hollow");
		}
		Block birch = PrimalSnake.HOLLOWS.get(Blocks.BIRCH_LOG);
		if (!level.getBlockState(helper.absolutePos(new BlockPos(4, 2, 4))).is(birch) && !level.getBlockState(helper.absolutePos(new BlockPos(4, 3, 4))).is(birch)) {
			throw helper.assertionException("one of the two lowest logs should be hollow");
		}
		if (HollowTrees.hollow(level, helper.absolutePos(new BlockPos(4, 1, 4)), RandomSource.create(1L))) {
			throw helper.assertionException("dirt is no tree");
		}
		helper.succeed();
	}

	/** It rears at somebody beside it, and bites. */
	@GameTest(maxTicks = 400)
	public void bitesWhoStays(GameTestHelper helper) {
		CassowaryTests.floor(helper, Blocks.STONE);
		LivingEntity villager = CassowaryTests.put(helper, helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, MIDDLE), MIDDLE);
		LogSnake snake = CassowaryTests.put(helper, helper.spawn(PrimalSnake.SNAKE, new BlockPos(4, 2, 1)), new BlockPos(4, 2, 1));
		boolean[] reared = {false};
		helper.onEachTick(() -> reared[0] |= snake.reared());
		helper.succeedWhen(() -> {
			if (!reared[0] || villager.getActiveEffects().isEmpty()) {
				throw helper.assertionException("it should have reared (%s) and bitten; it's after %s, at %s", reared[0], snake.getTarget(), snake.position());
			}
		});
	}

	/** A tame one takes its marks, rides its owner's neck, bites whom they strike and comes down when they crouch. */
	@GameTest
	public void ridesItsOwnersNeck(GameTestHelper helper) {
		CassowaryTests.floor(helper, Blocks.STONE);
		ServerPlayer owner = helper.makeMockServerPlayerInLevel();
		owner.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		BlockPos at = helper.absolutePos(MIDDLE);
		owner.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		LogSnake snake = CassowaryTests.put(helper, helper.spawn(PrimalSnake.SNAKE, MIDDLE), MIDDLE);
		snake.tame(owner);
		snake.colour(SnakeColour.VERDANT);
		owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DYE.pick(DyeColor.RED)));
		snake.mobInteract(owner, InteractionHand.MAIN_HAND);
		if (snake.marks() != DyeColor.RED.getId()) {
			throw helper.assertionException("it should have red marks");
		}
		NeckSnake.up(owner, snake);
		NeckSnake.Look look = NeckSnake.on(owner);
		if (look == null || look.colour() != SnakeColour.VERDANT || look.dye() != DyeColor.RED.getId() || !about(helper).isEmpty()) {
			throw helper.assertionException("it should be round their neck: %s", look);
		}
		LivingEntity cow = CassowaryTests.put(helper, helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(6, 2, 6)), new BlockPos(6, 2, 6));
		cow.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(owner), 1.0F);
		if (cow.getActiveEffects().isEmpty()) {
			throw helper.assertionException("it should have bitten the cow");
		}
		NeckSnake.down(owner);
		List<LogSnake> down = about(helper);
		boolean same = down.size() == 1 && down.get(0).isOwnedBy(owner) && down.get(0).marks() == DyeColor.RED.getId();
		boolean off = NeckSnake.on(owner) == null;
		helper.getLevel().getServer().getPlayerList().remove(owner);
		if (!same || !off) {
			throw helper.assertionException("the same snake should be at their feet: %s", down);
		}
		helper.succeed();
	}
}
