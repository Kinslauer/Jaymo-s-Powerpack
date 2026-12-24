package com.jaymostinkering;

import com.jaymostinkering.neo.capabilities.Capabilities;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler.FluidAction;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import slimeknights.tconstruct.fluids.TinkerFluids;
import slimeknights.tconstruct.library.recipe.casting.material.MaterialCastingLookup;
import slimeknights.tconstruct.library.recipe.casting.material.MaterialFluidRecipe;
import slimeknights.tconstruct.library.recipe.fuel.MeltingFuelLookup;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;
import slimeknights.tconstruct.smeltery.block.component.SearedTankBlock.TankType;
import slimeknights.tconstruct.smeltery.block.controller.ControllerBlock;
import slimeknights.tconstruct.smeltery.block.entity.component.TankBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.controller.HeatingStructureBlockEntity;

/**
 * Stage 3 of the Tinkers' Construct port (Andy, 2026-12-24 "Finish it all"): the smeltery forms from seared blocks,
 * burns lava from its tank, melts what is put in it and pours through a drain and faucet into a casting table.
 */
public final class SmelteryTests implements ModInitializer {
  /** Controller of the test smeltery, in the middle of its north wall */
  private static final BlockPos CONTROLLER = new BlockPos(3, 2, 1);
  /** Fuel tank beside the controller */
  private static final BlockPos TANK = new BlockPos(2, 2, 1);
  /** Drain on the controller's other side */
  private static final BlockPos DRAIN = new BlockPos(4, 2, 1);

  /** What the recipe caches held when the server had just started, before other tests read recipes again */
  private static boolean lavaBurnsAtStart = false;
  private static int castingFluidsAtStart = -1;
  private static int castingFluidRecipes = -2;

  @Override
  public void onInitialize() {
    ServerLifecycleEvents.SERVER_STARTED.register(server -> {
      lavaBurnsAtStart = MeltingFuelLookup.findFuel(Fluids.LAVA) != null;
      castingFluidsAtStart = MaterialCastingLookup.getAllCastingFluids().size();
      castingFluidRecipes = (int)server.getRecipeManager().getRecipes().stream()
        .filter(holder -> holder.value() instanceof MaterialFluidRecipe recipe && recipe.getInput() == null).count();
    });
  }

  private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
    if (!ok) {
      throw helper.assertionException(what, args);
    }
  }

  /** Builds a smeltery with a three by three floor and walls two high, around (3, 1..3, 3) */
  static void build(GameTestHelper helper, Block wall, Block controller, Block tank, Block drain) {
    for (int x = 2; x <= 4; x++) {
      for (int z = 2; z <= 4; z++) {
        helper.setBlock(new BlockPos(x, 1, z), wall);
      }
    }
    for (int y = 2; y <= 3; y++) {
      for (int i = 2; i <= 4; i++) {
        helper.setBlock(new BlockPos(i, y, 1), wall);
        helper.setBlock(new BlockPos(i, y, 5), wall);
        helper.setBlock(new BlockPos(1, y, i), wall);
        helper.setBlock(new BlockPos(5, y, i), wall);
      }
    }
    helper.setBlock(TANK, tank);
    helper.setBlock(DRAIN, drain.defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.NORTH));
    helper.setBlock(CONTROLLER, controller.defaultBlockState().setValue(ControllerBlock.FACING, Direction.NORTH));
  }

  private static void buildSmeltery(GameTestHelper helper) {
    build(helper, TinkerSmeltery.searedBricks.get(), TinkerSmeltery.smelteryController.get(),
          TinkerSmeltery.searedTank.get(TankType.FUEL_TANK), TinkerSmeltery.searedDrain.get());
  }

  private static IFluidHandler fluids(GameTestHelper helper, BlockPos pos, String what) {
    IFluidHandler handler = Capabilities.FluidHandler.BLOCK.getCapability(helper.getLevel(), helper.absolutePos(pos), null);
    check(helper, handler != null, what + " has a fluid handler");
    return handler;
  }

  private static int amount(HeatingStructureBlockEntity smeltery, Fluid fluid) {
    int total = 0;
    for (int i = 0; i < smeltery.getTank().getTanks(); i++) {
      FluidStack stack = smeltery.getTank().getFluidInTank(i);
      if (stack.getFluid() == fluid) {
        total += stack.getAmount();
      }
    }
    return total;
  }

  @GameTest
  public void recipeCachesAreFullAfterLoading(GameTestHelper helper) {
    check(helper, lavaBurnsAtStart, "lava is a known fuel once the server has started");
    check(helper, castingFluidRecipes > 0, "there are material casting fluid recipes");
    check(helper, castingFluidsAtStart == castingFluidRecipes, "the casting cache holds all %s material fluids, not %s", castingFluidRecipes, castingFluidsAtStart);
    helper.succeed();
  }

  /** Tank that counts how often it is told that it loaded */
  private static class CountingTank extends TankBlockEntity {
    private int loads = 0;

    private CountingTank(BlockPos pos, BlockState state) {
      super(pos, state);
    }

    @Override
    public void onLoad() {
      loads++;
      super.onLoad();
    }
  }

  /** A block entity looks at its neighbours as it loads, which freezes the server if its chunk isn't done loading. */
  @GameTest(maxTicks = 20)
  public void blockEntitiesLoadOnceTheirChunkHas(GameTestHelper helper) {
    BlockPos pos = new BlockPos(1, 1, 1);
    helper.setBlock(pos, TinkerSmeltery.searedTank.get(TankType.FUEL_TANK));
    CountingTank tank = new CountingTank(helper.absolutePos(pos), helper.getBlockState(pos));
    helper.getLevel().setBlockEntity(tank);
    check(helper, tank.loads == 0, "The tank was told it loaded while it was being added");
    helper.runAfterDelay(3, () -> {
      check(helper, tank.loads == 1, "The tank should be told once that it loaded, but was told %s times", tank.loads);
      helper.succeed();
    });
  }

  @GameTest(maxTicks = 100)
  public void smelteryForms(GameTestHelper helper) {
    buildSmeltery(helper);
    helper.succeedWhen(() -> {
      BlockState state = helper.getBlockState(CONTROLLER);
      check(helper, state.getValue(ControllerBlock.IN_STRUCTURE), "the controller found its structure");
      HeatingStructureBlockEntity smeltery = helper.getBlockEntity(CONTROLLER, HeatingStructureBlockEntity.class);
      check(helper, smeltery.getStructure() != null, "the smeltery knows its structure");
      check(helper, smeltery.getMeltingInventory().getSlots() == 18, "a three by three smeltery two high melts 18 items, not %s", smeltery.getMeltingInventory().getSlots());
      check(helper, smeltery.getStructure().hasTanks(), "the smeltery found its fuel tank");
    });
  }

  @GameTest(maxTicks = 600)
  public void smelteryMeltsOreOnLava(GameTestHelper helper) {
    buildSmeltery(helper);
    helper.runAfterDelay(30, () -> {
      HeatingStructureBlockEntity smeltery = helper.getBlockEntity(CONTROLLER, HeatingStructureBlockEntity.class);
      check(helper, smeltery.getStructure() != null, "the smeltery formed");
      int filled = fluids(helper, TANK, "the fuel tank").fill(new FluidStack(Fluids.LAVA, 4000), FluidAction.EXECUTE);
      check(helper, filled == 4000, "the fuel tank took 4000 mB of lava, not %s", filled);
      check(helper, smeltery.getMeltingInventory().insertItem(0, new ItemStack(Items.RAW_IRON), false).isEmpty(), "raw iron goes into the smeltery");
    });
    helper.runAfterDelay(31, () -> helper.succeedWhen(() -> {
      HeatingStructureBlockEntity smeltery = helper.getBlockEntity(CONTROLLER, HeatingStructureBlockEntity.class);
      int iron = amount(smeltery, TinkerFluids.moltenIron.get());
      check(helper, iron > 0, "the smeltery holds molten iron (fuel %s, temperature %s, slot 0 at %s of %s)",
            smeltery.getFuelModule().hasFuel(), smeltery.getFuelModule().getTemperature(),
            smeltery.getMeltingInventory().getCurrentTime(0), smeltery.getMeltingInventory().getRequiredTime(0));
      check(helper, smeltery.getMeltingInventory().getStackInSlot(0).isEmpty(), "the melted item is gone");
    }));
  }
}
