package com.jaymostinkering;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import slimeknights.tconstruct.library.recipe.FluidValues;
import slimeknights.tconstruct.smeltery.block.ChannelBlock;
import slimeknights.tconstruct.smeltery.block.FaucetBlock;
import slimeknights.tconstruct.smeltery.block.entity.CastingBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.ChannelBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.FaucetBlockEntity;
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
  static final BlockPos CONTROLLER = new BlockPos(3, 2, 1);
  /** Fuel tank beside the controller */
  static final BlockPos TANK = new BlockPos(2, 2, 1);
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

  static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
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

  static void buildSmeltery(GameTestHelper helper) {
    build(helper, TinkerSmeltery.searedBricks.get(), TinkerSmeltery.smelteryController.get(),
          TinkerSmeltery.searedTank.get(TankType.FUEL_TANK), TinkerSmeltery.searedDrain.get());
  }

  static IFluidHandler fluids(GameTestHelper helper, BlockPos pos, String what) {
    IFluidHandler handler = Capabilities.FluidHandler.BLOCK.getCapability(helper.getLevel(), helper.absolutePos(pos), null);
    check(helper, handler != null, what + " has a fluid handler");
    return handler;
  }

  static int amount(HeatingStructureBlockEntity smeltery, Fluid fluid) {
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

  @GameTest(maxTicks = 300)
  public void smelteryAlloysWhatItHolds(GameTestHelper helper) {
    buildSmeltery(helper);
    helper.runAfterDelay(30, () -> {
      fluids(helper, TANK, "the fuel tank").fill(new FluidStack(Fluids.LAVA, 4000), FluidAction.EXECUTE);
      HeatingStructureBlockEntity smeltery = helper.getBlockEntity(CONTROLLER, HeatingStructureBlockEntity.class);
      smeltery.getTank().fill(new FluidStack(TinkerFluids.moltenCopper.get(), FluidValues.INGOT), FluidAction.EXECUTE);
      smeltery.getTank().fill(new FluidStack(TinkerFluids.moltenGold.get(), FluidValues.INGOT), FluidAction.EXECUTE);
      helper.succeedWhen(() -> {
        int alloy = amount(smeltery, TinkerFluids.moltenRoseGold.get());
        check(helper, alloy == FluidValues.INGOT * 2, "copper and gold make two ingots of rose gold, not %s", alloy);
        check(helper, smeltery.getTank().getFluids().size() == 1, "nothing else is left");
      });
    });
  }

  @GameTest(maxTicks = 400)
  public void faucetCastsAnIngot(GameTestHelper helper) {
    BlockPos tank = new BlockPos(2, 3, 2);
    BlockPos faucet = new BlockPos(2, 3, 1);
    BlockPos table = new BlockPos(2, 2, 1);
    helper.setBlock(tank, TinkerSmeltery.searedTank.get(TankType.FUEL_TANK));
    helper.setBlock(faucet, TinkerSmeltery.searedFaucet.get().defaultBlockState().setValue(FaucetBlock.FACING, Direction.NORTH));
    helper.setBlock(table, TinkerSmeltery.searedTable.get());
    helper.runAfterDelay(2, () -> {
      fluids(helper, tank, "the tank").fill(new FluidStack(TinkerFluids.moltenIron.get(), 1000), FluidAction.EXECUTE);
      CastingBlockEntity casting = helper.getBlockEntity(table, CastingBlockEntity.class);
      casting.setItem(CastingBlockEntity.INPUT, new ItemStack(TinkerSmeltery.ingotCast.get()));
      helper.getBlockEntity(faucet, FaucetBlockEntity.class).activate();
      helper.succeedWhen(() -> {
        check(helper, casting.getItem(CastingBlockEntity.OUTPUT).is(Items.IRON_INGOT), "an iron ingot is cast, not %s", casting.getItem(CastingBlockEntity.OUTPUT));
        check(helper, casting.getItem(CastingBlockEntity.INPUT).is(TinkerSmeltery.ingotCast.get()), "the gold cast is kept");
        int left = fluids(helper, tank, "the tank").getFluidInTank(0).getAmount();
        check(helper, left == 1000 - FluidValues.INGOT, "one ingot of iron was poured, %s is left", left);
      });
    });
  }

  @GameTest(maxTicks = 900)
  public void foundryKeepsTheByproducts(GameTestHelper helper) {
    // a foundry is a frame too, so its edges count
    for (int x = 1; x <= 5; x++) {
      for (int z = 1; z <= 5; z++) {
        helper.setBlock(new BlockPos(x, 1, z), TinkerSmeltery.scorchedBricks.get());
        if (x == 1 || x == 5 || z == 1 || z == 5) {
          helper.setBlock(new BlockPos(x, 2, z), TinkerSmeltery.scorchedBricks.get());
        }
      }
    }
    helper.setBlock(TANK, TinkerSmeltery.scorchedTank.get(TankType.FUEL_TANK));
    helper.setBlock(CONTROLLER, TinkerSmeltery.foundryController.get().defaultBlockState().setValue(ControllerBlock.FACING, Direction.NORTH));
    helper.runAfterDelay(30, () -> {
      HeatingStructureBlockEntity foundry = helper.getBlockEntity(CONTROLLER, HeatingStructureBlockEntity.class);
      check(helper, foundry.getStructure() != null, "the foundry formed (error at %s)", foundry.getErrorPos());
      fluids(helper, TANK, "the fuel tank").fill(new FluidStack(Fluids.LAVA, 4000), FluidAction.EXECUTE);
      foundry.getMeltingInventory().insertItem(0, new ItemStack(Items.RAW_GOLD), false);
      helper.succeedWhen(() -> {
        check(helper, amount(foundry, TinkerFluids.moltenGold.get()) > 0, "the foundry melts gold");
        check(helper, foundry.getTank().getFluids().size() == 2, "gold leaves a second metal behind, the foundry holds %s fluids", foundry.getTank().getFluids().size());
      });
    });
  }

  @GameTest(maxTicks = 200)
  public void skeletonsMeltIntoMilk(GameTestHelper helper) {
    IFluidHandler bucket = Capabilities.FluidHandler.ITEM.getCapability(new ItemStack(Items.MILK_BUCKET), null);
    check(helper, bucket != null && bucket.getFluidInTank(0).getFluid() == TinkerFluids.milk.get(), "a milk bucket holds milk");
    buildSmeltery(helper);
    helper.runAfterDelay(30, () -> {
      fluids(helper, TANK, "the fuel tank").fill(new FluidStack(Fluids.LAVA, 4000), FluidAction.EXECUTE);
      helper.spawnWithNoFreeWill(EntityTypes.SKELETON, new BlockPos(3, 2, 3));
      HeatingStructureBlockEntity smeltery = helper.getBlockEntity(CONTROLLER, HeatingStructureBlockEntity.class);
      helper.succeedWhen(() -> check(helper, amount(smeltery, TinkerFluids.milk.get()) >= 100, "the skeleton melts into milk"));
    });
  }

  @GameTest(maxTicks = 60)
  public void blazingBloodBurnsInAFurnace(GameTestHelper helper) {
    BlockPos pos = new BlockPos(1, 1, 1);
    helper.setBlock(pos, Blocks.FURNACE);
    FurnaceBlockEntity furnace = helper.getBlockEntity(pos, FurnaceBlockEntity.class);
    furnace.setItem(0, new ItemStack(Items.RAW_IRON));
    furnace.setItem(1, new ItemStack(TinkerFluids.blazingBlood));
    helper.succeedWhen(() -> {
      check(helper, helper.getBlockState(pos).getValue(BlockStateProperties.LIT), "the furnace burns blazing blood");
      check(helper, furnace.getItem(1).is(Items.BUCKET), "the bucket is left");
    });
  }

  /** What the channel at that place in the channel test holds, and the way it points */
  private static String carried(GameTestHelper helper, int x) {
    BlockPos pos = new BlockPos(x, 2, 2);
    return helper.getBlockEntity(pos, ChannelBlockEntity.class).getFluid().getAmount() + " " + helper.getBlockState(pos).getValues().toList();
  }

  @GameTest(maxTicks = 500)
  public void channelsCarryMetalToABasin(GameTestHelper helper) {
    BlockPos tank = new BlockPos(1, 3, 3);
    BlockPos basin = new BlockPos(3, 1, 2);
    helper.setBlock(tank, TinkerSmeltery.searedTank.get(TankType.FUEL_TANK));
    helper.setBlock(new BlockPos(1, 3, 2), TinkerSmeltery.searedFaucet.get().defaultBlockState().setValue(FaucetBlock.FACING, Direction.NORTH));
    helper.setBlock(basin, TinkerSmeltery.searedBasin.get());
    BlockState channel = TinkerSmeltery.searedChannel.get().defaultBlockState();
    helper.setBlock(new BlockPos(1, 2, 2), channel.setValue(ChannelBlock.EAST, ChannelBlock.ChannelConnection.OUT));
    helper.setBlock(new BlockPos(2, 2, 2), channel.setValue(ChannelBlock.WEST, ChannelBlock.ChannelConnection.IN).setValue(ChannelBlock.EAST, ChannelBlock.ChannelConnection.OUT));
    helper.setBlock(new BlockPos(3, 2, 2), channel.setValue(ChannelBlock.WEST, ChannelBlock.ChannelConnection.IN).setValue(ChannelBlock.DOWN, true));
    helper.runAfterDelay(2, () -> {
      fluids(helper, tank, "the tank").fill(new FluidStack(TinkerFluids.moltenIron.get(), 4000), FluidAction.EXECUTE);
      IFluidHandler into = Capabilities.FluidHandler.BLOCK.getCapability(helper.getLevel(), helper.absolutePos(basin), Direction.UP);
      check(helper, into != null, "the basin takes fluid from above");
      int takes = into.fill(new FluidStack(TinkerFluids.moltenIron.get(), 10), FluidAction.SIMULATE);
      check(helper, takes == 10, "the basin takes iron, 10 mB and not %s", takes);
      // redstone keeps the faucet open for as long as the channels have room
      helper.setBlock(new BlockPos(1, 4, 2), Blocks.REDSTONE_BLOCK);
      helper.succeedWhen(() -> {
        CastingBlockEntity casting = helper.getBlockEntity(basin, CastingBlockEntity.class);
        check(helper, casting.getItem(CastingBlockEntity.OUTPUT).is(Items.IRON_BLOCK), "a block of iron is cast (tank %s, channels %s/%s/%s, basin %s mB)",
              fluids(helper, tank, "the tank").getFluidInTank(0).getAmount(), carried(helper, 1), carried(helper, 2), carried(helper, 3),
              fluids(helper, basin, "the basin").getFluidInTank(0).getAmount());
      });
    });
  }

  @GameTest(maxTicks = 300)
  public void coolingCastsFinishAfterLoading(GameTestHelper helper) {
    BlockPos pos = new BlockPos(1, 1, 1);
    helper.setBlock(pos, TinkerSmeltery.searedBasin.get());
    helper.runAfterDelay(2, () -> {
      fluids(helper, pos, "the basin").fill(new FluidStack(TinkerFluids.moltenIron.get(), 810), FluidAction.EXECUTE);
      helper.runAfterDelay(20, () -> {
        CastingBlockEntity cooling = helper.getBlockEntity(pos, CastingBlockEntity.class);
        CompoundTag saved = cooling.saveWithFullMetadata(helper.getLevel().registryAccess());
        BlockPos at = helper.absolutePos(pos);
        BlockState state = helper.getBlockState(pos);
        helper.getLevel().removeBlockEntity(at);
        BlockEntity loaded = BlockEntity.loadStatic(at, state, saved, helper.getLevel().registryAccess());
        check(helper, loaded instanceof CastingBlockEntity, "the saved basin loads, not %s", loaded);
        helper.getLevel().setBlockEntity(loaded);
        helper.succeedWhen(() -> check(helper, helper.getBlockEntity(pos, CastingBlockEntity.class).getItem(CastingBlockEntity.OUTPUT).is(Items.IRON_BLOCK),
          "the loaded basin finishes its block"));
      });
    });
  }
}
