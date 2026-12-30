package com.jaymospowers.ground;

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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Kindling makes the first strike catch, and a stick left on a fire turns into a torch ({@link Kindling}). */
public final class KindlingTests {
	private static final BlockPos FIRE = new BlockPos(3, 2, 3);

	private static InteractionResult use(ServerPlayer player, BlockPos at) {
		return UseBlockCallback.EVENT.invoker().interact(player, player.level(), InteractionHand.MAIN_HAND,
			new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
	}

	/** With kindling in, two rocks (which catch one time in eleven) light it at the first strike, ten fires running. */
	@GameTest(maxTicks = 60)
	public void theFirstStrikeCatches(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerLevel level = helper.getLevel();
		ServerPlayer player = PowerFightTests.holder(helper, "web", ItemStack.EMPTY);
		BlockPos at = helper.absolutePos(FIRE);
		Item rock = GroundRocks.ROCKS.values().iterator().next().asItem();
		BlockState[] fires = {GroundSticks.FIREPIT.defaultBlockState().setValue(FirepitBlock.FUEL, 0), Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false)};
		for (int i = 0; i < 10; i++) {
			level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			level.setBlock(at, fires[i % 2], Block.UPDATE_ALL);
			player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Kindling.KINDLING, 2));
			helper.assertTrue(use(player, at).consumesAction() && player.getMainHandItem().getCount() == 1, "it goes in: " + i);
			helper.assertTrue(Kindling.catches(level, at), "and lies there");
			use(player, at);
			helper.assertTrue(player.getMainHandItem().getCount() == 1, "one is enough");
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(rock));
			player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(rock));
			use(player, at);
			helper.assertTrue(level.getBlockState(at).getValue(CampfireBlock.LIT), "the first strike catches: " + i);
		}
		helper.runAfterDelay(5, () -> {
			helper.assertTrue(level.getBlockEntity(at) != null && !level.getBlockEntity(at).hasAttached(Kindling.KINDLED), "and the kindling's burnt");
			level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			PowerFightTests.gone(helper, player);
			helper.succeed();
		});
	}

	/** Two sticks dropped on a lit firepit: half a minute later one's a torch, and the other's still lying there. */
	@GameTest(maxTicks = 1100)
	public void aStickLeftOnAFireIsATorch(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos at = helper.absolutePos(FIRE);
		level.setBlock(at.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(at, GroundSticks.FIREPIT.defaultBlockState().setValue(FirepitBlock.FUEL, FirepitBlock.MAX_FUEL).setValue(CampfireBlock.LIT, true), Block.UPDATE_ALL);
		ItemEntity sticks = new ItemEntity(level, at.getX() + 0.5, at.getY() + 0.3, at.getZ() + 0.5, new ItemStack(Items.STICK, 2), 0.0, 0.0, 0.0);
		sticks.setNeverPickUp();
		level.addFreshEntity(sticks);
		long from = level.getGameTime();
		helper.succeedWhen(() -> {
			boolean torch = !level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(3.0), e -> e.getItem().is(Items.TORCH)).isEmpty();
			helper.assertTrue(torch && sticks.getItem().getCount() == 1, "no torch yet");
			helper.assertTrue(level.getGameTime() - from >= Kindling.TORCH_TICKS, "too soon");
			level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			sticks.discard();
		});
	}
}
