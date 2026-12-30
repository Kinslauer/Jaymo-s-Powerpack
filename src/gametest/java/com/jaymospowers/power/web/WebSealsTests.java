package com.jaymospowers.power.web;

import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Things webbed shut ({@link WebSeals}): they stay as they were, and the web comes off. */
public final class WebSealsTests {
	private static BlockPos door(GameTestHelper helper, BlockPos at) {
		helper.setBlock(at.below(), Blocks.STONE);
		BlockState door = Blocks.OAK_DOOR.defaultBlockState();
		helper.setBlock(at, door);
		helper.setBlock(at.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
		return helper.absolutePos(at);
	}

	@GameTest
	public void aWebbedDoorStaysShutTillItsCut(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerLevel level = helper.getLevel();
		BlockPos at = door(helper, new BlockPos(3, 1, 5));
		ServerPlayer player = PowerFightTests.holder(helper, "wind", ItemStack.EMPTY);
		BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false);
		helper.assertTrue(UseBlockCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, hit) != InteractionResult.FAIL, "a plain door may be used");
		helper.assertTrue(WebSeals.stick(level, at.above(), Direction.NORTH, false, null), "the shot sticks the door, by either half");
		helper.assertTrue(!WebSeals.stick(level, at, Direction.NORTH, false, null), "once is enough");
		helper.assertTrue(UseBlockCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, hit) == InteractionResult.FAIL, "and it can't be used");
		BlockState state = level.getBlockState(at);
		((DoorBlock)state.getBlock()).setOpen(null, level, state, at, true);
		helper.assertTrue(!level.getBlockState(at).getValue(DoorBlock.OPEN), "nor by a villager");
		helper.assertTrue(WebSeals.cut(level, Vec3.atCenterOf(at)), "the web comes off");
		helper.assertTrue(WebSeals.at(level, at) == null, "off both halves");
		((DoorBlock)state.getBlock()).setOpen(null, level, state, at, true);
		helper.assertTrue(level.getBlockState(at).getValue(DoorBlock.OPEN), "and it opens again");
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}

	@GameTest(maxTicks = 40)
	public void aWebbedLeverStaysAsItWas(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerLevel level = helper.getLevel();
		BlockPos spot = new BlockPos(6, 1, 6);
		helper.setBlock(spot, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
		BlockPos at = helper.absolutePos(spot);
		helper.assertTrue(WebSeals.stick(level, at, Direction.UP, false, null), "stuck");
		level.setBlock(at, level.getBlockState(at).setValue(LeverBlock.POWERED, true), Block.UPDATE_ALL);
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(!level.getBlockState(at).getValue(LeverBlock.POWERED), "whatever pulled it, it goes back");
			WebSeals.cut(level, Vec3.atCenterOf(at));
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60)
	public void aShotItemHangsOnTheWallBehind(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerLevel level = helper.getLevel();
		for (int x = 2; x <= 6; x++) {
			for (int y = 1; y <= 5; y++) {
				helper.setBlock(new BlockPos(x, y, 7), Blocks.STONE);
			}
		}
		Vec3 at = helper.absoluteVec(new Vec3(4.5, 1.0, 3.5)), behind = helper.absoluteVec(new Vec3(4.5, 1.0, 5.5));
		ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.DIAMOND));
		item.setDeltaMovement(Vec3.ZERO);
		level.addFreshEntity(item);
		helper.assertTrue(WebSeals.snatch(level, item.getBoundingBox().inflate(0.1), behind.subtract(at).scale(0.5), false), "the shot takes it");
		Vec3 hung = item.position();
		helper.assertTrue(hung.distanceTo(at) > 2.0 && hung.y > at.y + 0.3, "carried back and up: " + hung.subtract(at));
		helper.runAfterDelay(20, () -> {
			helper.assertTrue(item.isAlive() && item.position().distanceTo(hung) < 0.1, "and it hangs there");
			level.getEntitiesOfClass(ItemEntity.class, item.getBoundingBox().inflate(0.5)).forEach(e -> WebSeals.cut(level, hung.add(0.0, 0.2, 0.0)));
			helper.assertTrue(!item.isNoGravity(), "till the web's cut");
			item.discard();
			helper.succeed();
		});
	}
}
