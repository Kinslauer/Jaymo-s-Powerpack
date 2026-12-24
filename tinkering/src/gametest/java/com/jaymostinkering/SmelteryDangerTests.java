package com.jaymostinkering;

import com.jaymostinkering.dangers.HotWalls;
import com.jaymostinkering.dangers.SmelteryDangers;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler.FluidAction;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import slimeknights.tconstruct.fluids.TinkerFluids;
import slimeknights.tconstruct.library.recipe.FluidValues;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;
import slimeknights.tconstruct.smeltery.block.controller.ControllerBlock;
import slimeknights.tconstruct.smeltery.block.entity.controller.HeatingStructureBlockEntity;

import static com.jaymostinkering.SmelteryTests.CONTROLLER;
import static com.jaymostinkering.SmelteryTests.TANK;
import static com.jaymostinkering.SmelteryTests.amount;
import static com.jaymostinkering.SmelteryTests.buildSmeltery;
import static com.jaymostinkering.SmelteryTests.check;
import static com.jaymostinkering.SmelteryTests.fluids;

/** Our dangers on Tinkers' smeltery: hot walls, rain, bricks that crack and leak, mending, and endermen held in. */
public final class SmelteryDangerTests {
  /** A brick of the south wall */
  private static final BlockPos BRICK = new BlockPos(3, 2, 5);
  /** Middle of the smeltery's floor */
  private static final BlockPos INSIDE = new BlockPos(3, 2, 3);

  private static HeatingStructureBlockEntity smeltery(GameTestHelper helper) {
    HeatingStructureBlockEntity smeltery = helper.getBlockEntity(CONTROLLER, HeatingStructureBlockEntity.class);
    check(helper, smeltery.getStructure() != null, "the smeltery formed");
    return smeltery;
  }

  /** Fills the fuel tank and puts in ore, so that the smeltery burns */
  private static void light(GameTestHelper helper) {
    fluids(helper, TANK, "the fuel tank").fill(new FluidStack(Fluids.LAVA, 4000), FluidAction.EXECUTE);
    for (int i = 0; i < 9; i++) {
      smeltery(helper).getMeltingInventory().insertItem(i, new ItemStack(Items.IRON_BLOCK), false);
    }
  }

  private static ServerPlayer survivor(GameTestHelper helper, Vec3 pos) {
    ServerPlayer player = helper.makeMockServerPlayerInLevel();
    player.setGameMode(GameType.SURVIVAL);
    Vec3 absolute = helper.absoluteVec(pos);
    player.snapTo(absolute.x, absolute.y, absolute.z);
    return player;
  }

  @GameTest(maxTicks = 200)
  public void wallsBurnWhileTheSmelteryWorks(GameTestHelper helper) {
    buildSmeltery(helper);
    helper.runAfterDelay(30, () -> {
      ServerPlayer leaning = survivor(helper, new Vec3(3.5, 2, 6.32));
      check(helper, !HotWalls.touch(leaning), "cold walls don't burn");
      light(helper);
      helper.runAfterDelay(60, () -> {
        check(helper, smeltery(helper).getFuelModule().hasFuel(), "the smeltery burns");
        check(helper, HotWalls.touch(leaning) || leaning.getHealth() < leaning.getMaxHealth(), "leaning on a hot wall burns");
        Vec3 away = helper.absoluteVec(new Vec3(3.5, 2, 6.6));
        leaning.snapTo(away.x, away.y, away.z);
        check(helper, !HotWalls.touch(leaning), "a step away from the wall doesn't burn");
        // the controller is part of the wall
        Vec3 controller = helper.absoluteVec(new Vec3(3.5, 2, 0.68));
        leaning.snapTo(controller.x, controller.y, controller.z);
        leaning.setHealth(leaning.getMaxHealth());
        helper.runAfterDelay(45, () -> {
          check(helper, HotWalls.touch(leaning) || leaning.getHealth() < leaning.getMaxHealth(), "leaning on the controller burns too");
          leaning.discard();
          helper.succeed();
        });
      });
    });
  }

  @GameTest(maxTicks = 200)
  public void rainWastesFuelAndStormsPutItOut(GameTestHelper helper) {
    buildSmeltery(helper);
    helper.runAfterDelay(30, () -> light(helper));
    helper.runAfterDelay(60, () -> {
      ServerLevel level = helper.getLevel();
      HeatingStructureBlockEntity smeltery = smeltery(helper);
      SmelteryDangers dangers = smeltery.getDangers();
      check(helper, smeltery.getFuelModule().hasFuel(), "the smeltery burns");
      int before = smeltery.getFuelModule().getFuel();
      dangers.weather(level, smeltery.getStructure(), true, false);
      check(helper, smeltery.getFuelModule().getFuel() < before, "rain burns fuel away");
      check(helper, !dangers.isQuenched(), "rain alone doesn't put the fire out");
      dangers.weather(level, smeltery.getStructure(), true, true);
      check(helper, !smeltery.getFuelModule().hasFuel() && dangers.isQuenched(), "a storm puts the fire out");
      check(helper, crackedBricks(helper) == 1, "the storm cracked a brick, not %s", crackedBricks(helper));
      dangers.weather(level, smeltery.getStructure(), true, true);
      check(helper, crackedBricks(helper) == 1, "a storm cracks only one brick");
      helper.runAfterDelay(4, () -> check(helper, !helper.getBlockState(CONTROLLER).getValue(ControllerBlock.ACTIVE), "the controller goes dark"));
    });
    // the sky is clear here, so the next check lets it burn again
    helper.runAfterDelay(120, () -> {
      check(helper, smeltery(helper).getFuelModule().hasFuel(), "the smeltery lights again after the storm");
      helper.succeed();
    });
  }

  private static int crackedBricks(GameTestHelper helper) {
    int[] found = {0};
    smeltery(helper).getStructure().forEachContained(pos -> {
      if (helper.getLevel().getBlockState(pos).is(TinkerSmeltery.searedCrackedBricks.get())) {
        found[0]++;
      }
    });
    return found[0];
  }

  @GameTest(maxTicks = 1200)
  public void crackedBricksStillFormAndLeak(GameTestHelper helper) {
    buildSmeltery(helper);
    helper.runAfterDelay(30, () -> {
      HeatingStructureBlockEntity smeltery = smeltery(helper);
      while (smeltery.getDangers().crack(helper.getLevel(), smeltery.getStructure())) {
        // crack them all
      }
      check(helper, crackedBricks(helper) == 30, "all 30 bricks cracked, not %s", crackedBricks(helper));
      smeltery.getTank().fill(new FluidStack(TinkerFluids.moltenIron.get(), FluidValues.INGOT), FluidAction.EXECUTE);
    });
    helper.runAfterDelay(31, () -> helper.succeedWhen(() -> {
      int left = amount(smeltery(helper), TinkerFluids.moltenIron.get());
      check(helper, left < FluidValues.INGOT, "the cracks leak");
      check(helper, left % FluidValues.NUGGET == 0, "it leaks nuggets at a time, but %s is left", left);
    }));
  }

  @GameTest(maxTicks = 20)
  public void hammerAndGroutMendCracks(GameTestHelper helper) {
    helper.setBlock(BRICK, TinkerSmeltery.searedCrackedBricks.get());
    ServerPlayer player = survivor(helper, new Vec3(3.5, 2, 7));
    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.MACE));
    BlockPos brick = helper.absolutePos(BRICK);
    BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(brick), Direction.SOUTH, brick, false);
    player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
    check(helper, helper.getBlockState(BRICK).is(TinkerSmeltery.searedCrackedBricks.get()), "a hammer without grout mends nothing");
    player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(TinkerSmeltery.grout, 2));
    InteractionResult result = player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
    check(helper, result.consumesAction() && helper.getBlockState(BRICK).is(TinkerSmeltery.searedBricks.get()), "a hammer and grout mend the brick");
    check(helper, player.getOffhandItem().getCount() == 1, "it takes one grout");
    check(helper, player.getMainHandItem().getDamageValue() == 1, "it wears the hammer");
    player.discard();
    helper.succeed();
  }

  @GameTest(maxTicks = 700)
  public void endermenCookInsteadOfTeleporting(GameTestHelper helper) {
    buildSmeltery(helper);
    helper.runAfterDelay(30, () -> {
      light(helper);
      Enderman enderman = helper.spawn(EntityTypes.ENDERMAN, INSIDE);
      helper.succeedWhen(() -> {
        check(helper, amount(smeltery(helper), TinkerFluids.moltenEnder.get()) > 0, "the enderman melts");
        check(helper, !enderman.isAlive(), "it can't get away (health %s)", enderman.getHealth());
        check(helper, smeltery(helper).getStructure().getBounds().inflate(0.5).contains(enderman.position()), "it died in the smeltery");
      });
    });
  }
}
