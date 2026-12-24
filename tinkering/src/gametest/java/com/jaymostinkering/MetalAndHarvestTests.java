package com.jaymostinkering;

import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler.FluidAction;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.BrewingInput;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.phys.Vec3;
import slimeknights.mantle.registration.deferred.PotionDeferredRegister.PotionType;
import slimeknights.tconstruct.fluids.TinkerFluids;
import slimeknights.tconstruct.library.TinkerEffects;
import slimeknights.tconstruct.library.materials.MaterialRegistry;
import slimeknights.tconstruct.library.materials.MaterialId;
import slimeknights.tconstruct.library.recipe.FluidValues;
import slimeknights.tconstruct.library.tools.helper.ToolBuildHandler;
import slimeknights.tconstruct.library.tools.helper.ToolDamageUtil;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stat.ToolStats;
import slimeknights.tconstruct.shared.TinkerMaterials;
import slimeknights.tconstruct.shared.block.SlimeType;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;
import slimeknights.tconstruct.smeltery.block.FaucetBlock;
import slimeknights.tconstruct.smeltery.block.component.SearedTankBlock.TankType;
import slimeknights.tconstruct.smeltery.block.entity.CastingBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.FaucetBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.controller.HeatingStructureBlockEntity;
import slimeknights.tconstruct.tools.TinkerTools;
import slimeknights.tconstruct.tools.data.ModifierIds;
import slimeknights.tconstruct.tools.data.material.MaterialIds;
import slimeknights.tconstruct.world.TinkerHeadType;
import slimeknights.tconstruct.world.TinkerWorld;
import slimeknights.tconstruct.world.logic.AncientToolItemListing;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static com.jaymostinkering.SmelteryTests.check;

/** Ardite, alumite, steel from blazing blood, blocks broken by tools, brewing and the wandering trader's tools */
public final class MetalAndHarvestTests implements ModInitializer {
  /** Blocks each player broke, as other mods hear of it */
  private static final java.util.Map<UUID,Integer> BROKEN = new ConcurrentHashMap<>();

  @Override
  public void onInitialize() {
    PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> BROKEN.merge(player.getUUID(), 1, Integer::sum));
  }

  private static ItemStack build(IModifiable item, MaterialId material) {
    return ToolBuildHandler.createSingleMaterial(item, MaterialRegistry.getHolder(material));
  }

  /** Ardite ore is laid under the Nether's roof and needs more than an iron pickaxe */
  @GameTest
  public void arditeOreIsLaidAndMined(GameTestHelper helper) {
    ServerLevel level = helper.getLevel();
    BlockPos centre = helper.absolutePos(new BlockPos(3, 20, 3));
    for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-5, -5, -5), centre.offset(5, 5, 5))) {
      level.setBlock(pos, Blocks.NETHERRACK.defaultBlockState(), 2);
    }
    for (String name : List.of("ardite_ore_small", "ardite_ore_large")) {
      Feature ore = level.registryAccess().lookupOrThrow(Registries.FEATURE).getOrThrow(ResourceKey.create(Registries.FEATURE, Identifier.fromNamespaceAndPath("tconstruct", name))).value();
      for (int i = 0; i < 10; i++) {
        ore.place(level, level.getChunkSource().getGenerator(), RandomSource.create(i), centre);
      }
    }
    int found = 0;
    for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-5, -5, -5), centre.offset(5, 5, 5))) {
      if (level.getBlockState(pos).is(TinkerWorld.arditeOre.get())) {
        found++;
      }
    }
    check(helper, found > 0, "no ardite ore in netherrack");
    List<ItemStack> drops = Block.getDrops(TinkerWorld.arditeOre.get().defaultBlockState(), level, centre, null, null, new ItemStack(Items.DIAMOND_PICKAXE));
    check(helper, drops.size() == 1 && drops.getFirst().is(TinkerWorld.rawArdite.get()), "ardite ore drops raw ardite, not %s", drops);
    helper.succeed();
  }

  /** Iron, clay and obsidian make alumite */
  @GameTest(maxTicks = 300)
  public void smelteryMakesAlumite(GameTestHelper helper) {
    SmelteryTests.buildSmeltery(helper);
    helper.runAfterDelay(30, () -> {
      SmelteryTests.fluids(helper, SmelteryTests.TANK, "the fuel tank").fill(new FluidStack(net.minecraft.world.level.material.Fluids.LAVA, 4000), FluidAction.EXECUTE);
      HeatingStructureBlockEntity smeltery = helper.getBlockEntity(SmelteryTests.CONTROLLER, HeatingStructureBlockEntity.class);
      smeltery.getTank().fill(new FluidStack(TinkerFluids.moltenIron.get(), FluidValues.INGOT), FluidAction.EXECUTE);
      smeltery.getTank().fill(new FluidStack(TinkerFluids.moltenClay.get(), FluidValues.BRICK * 2), FluidAction.EXECUTE);
      smeltery.getTank().fill(new FluidStack(TinkerFluids.moltenObsidian.get(), FluidValues.GLASS_PANE), FluidAction.EXECUTE);
      helper.succeedWhen(() -> {
        int alloy = SmelteryTests.amount(smeltery, TinkerFluids.moltenAlumite.get());
        check(helper, alloy == FluidValues.INGOT * 2, "two ingots of alumite, not %s mB", alloy);
        check(helper, smeltery.getTank().getFluids().size() == 1, "nothing else is left");
      });
    });
  }

  /** Blazing blood poured over iron makes steel, using the iron up */
  @GameTest(maxTicks = 700)
  public void blazingBloodMakesSteel(GameTestHelper helper) {
    BlockPos[] tables = {new BlockPos(2, 2, 1), new BlockPos(5, 2, 1)};
    for (int i = 0; i < tables.length; i++) {
      BlockPos table = tables[i];
      helper.setBlock(table.above().south(), TinkerSmeltery.searedTank.get(TankType.FUEL_TANK));
      helper.setBlock(table.above(), TinkerSmeltery.searedFaucet.get().defaultBlockState().setValue(FaucetBlock.FACING, Direction.NORTH));
      helper.setBlock(table, i == 0 ? TinkerSmeltery.searedTable.get() : TinkerSmeltery.searedBasin.get());
    }
    helper.runAfterDelay(2, () -> {
      CastingBlockEntity[] casting = new CastingBlockEntity[2];
      for (int i = 0; i < 2; i++) {
        SmelteryTests.fluids(helper, tables[i].above().south(), "the tank").fill(new FluidStack(TinkerFluids.blazingBlood.get(), 1000), FluidAction.EXECUTE);
        casting[i] = helper.getBlockEntity(tables[i], CastingBlockEntity.class);
        casting[i].setItem(CastingBlockEntity.INPUT, new ItemStack(i == 0 ? Items.IRON_INGOT : Items.IRON_BLOCK));
        helper.getBlockEntity(tables[i].above(), FaucetBlockEntity.class).activate();
      }
      helper.succeedWhen(() -> {
        Item[] steel = {TinkerMaterials.steel.getIngot(), TinkerMaterials.steel.asItem()};
        int[] cost = {100, 900};
        for (int i = 0; i < 2; i++) {
          check(helper, casting[i].getItem(CastingBlockEntity.OUTPUT).is(steel[i]), "steel is cast, not %s", casting[i].getItem(CastingBlockEntity.OUTPUT));
          check(helper, casting[i].getItem(CastingBlockEntity.INPUT).isEmpty(), "the iron is used up");
          int left = SmelteryTests.fluids(helper, tables[i].above().south(), "the tank").getFluidInTank(0).getAmount();
          check(helper, left == 1000 - cost[i], "%s mB of blazing blood is used, but %s is left of 1000", cost[i], left);
        }
      });
    });
  }

  /** An ardite pickaxe mends itself on stone, and never on dirt */
  @GameTest
  public void arditeMendsOnRock(GameTestHelper helper) {
    ServerPlayer player = GearAndGadgetTests.survivor(helper, new Vec3(1.5, 1, 1.5));
    ItemStack stack = build(TinkerTools.pickaxe.get(), MaterialIds.ardite);
    check(helper, ToolStack.from(stack).getModifierLevel(ModifierIds.stonefed) > 0, "an ardite pickaxe is stonefed");
    player.setItemInHand(InteractionHand.MAIN_HAND, stack);
    int dirt = wear(helper, player, Blocks.DIRT, 100);
    int stone = wear(helper, player, Blocks.STONE, 200);
    check(helper, dirt == 100, "100 blocks of dirt wear it by 100, not %s", dirt);
    // three heads and handles at 15 percent a level: far from none, and far from never wearing
    check(helper, stone < 190 && stone > 60, "200 stone should wear it by less than that, not %s", stone);
    player.discard();
    helper.succeed();
  }

  /** How much durability breaking that many of the block costs */
  private static int wear(GameTestHelper helper, ServerPlayer player, Block block, int count) {
    BlockPos pos = new BlockPos(3, 1, 3);
    int before = ToolStack.from(player.getMainHandItem()).getDamage();
    for (int i = 0; i < count; i++) {
      helper.setBlock(pos, block);
      player.gameMode.destroyBlock(helper.absolutePos(pos));
    }
    return ToolStack.from(player.getMainHandItem()).getDamage() - before;
  }

  /** Alumite wears less the more worn it is */
  @GameTest
  public void alumiteHardensWithWear(GameTestHelper helper) {
    ItemStack stack = build(TinkerTools.pickaxe.get(), MaterialIds.alumite);
    ToolStack tool = ToolStack.from(stack);
    check(helper, tool.getModifierLevel(ModifierIds.kilnhard) > 0, "an alumite pickaxe is kiln-hard");
    int max = tool.getStats().getInt(ToolStats.DURABILITY);
    int fresh = 0;
    int worn = 0;
    for (int i = 0; i < 400; i++) {
      tool.setDamage(0);
      ToolDamageUtil.damage(tool, 1, null, stack);
      fresh += tool.getDamage();
      tool.setDamage(max - 10);
      ToolDamageUtil.damage(tool, 1, null, stack);
      worn += tool.getDamage() - (max - 10);
    }
    check(helper, fresh == 400, "a new tool wears as any other, not %s of 400", fresh);
    check(helper, worn < 340 && worn > 80, "a tool about to break wears less, not %s of 400", worn);
    helper.succeed();
  }

  /** A sledge hammer breaks the face it hit, tells other mods of each block and gives experience once */
  @GameTest(maxTicks = 40)
  public void sledgeHammerBreaksTheFace(GameTestHelper helper) {
    ServerPlayer player = GearAndGadgetTests.survivor(helper, new Vec3(3.5, 2, 1.5));
    player.setItemInHand(InteractionHand.MAIN_HAND, build(TinkerTools.sledgeHammer.get(), MaterialIds.cobalt));
    for (int x = 1; x <= 5; x++) {
      for (int y = 1; y <= 5; y++) {
        for (int z = 4; z <= 5; z++) {
          helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        }
      }
    }
    BlockPos centre = helper.absolutePos(new BlockPos(3, 3, 4));
    net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.invoker().interact(player, helper.getLevel(), InteractionHand.MAIN_HAND, centre, Direction.NORTH);
    player.gameMode.destroyBlock(centre);
    int front = 0;
    int back = 0;
    for (int x = 1; x <= 5; x++) {
      for (int y = 1; y <= 5; y++) {
        front += helper.getBlockState(new BlockPos(x, y, 4)).isAir() ? 1 : 0;
        back += helper.getBlockState(new BlockPos(x, y, 5)).isAir() ? 1 : 0;
      }
    }
    check(helper, front == 9 && back == 0, "a north face breaks 3 by 3 and nothing behind, not %s and %s", front, back);
    check(helper, BROKEN.getOrDefault(player.getUUID(), 0) == 9, "other mods hear of 9 blocks, not %s", BROKEN.get(player.getUUID()));

    // experience comes from the ore, and not again from the stone after it
    player.setItemInHand(InteractionHand.MAIN_HAND, build(TinkerTools.pickaxe.get(), MaterialIds.cobalt));
    BlockPos ore = new BlockPos(3, 1, 7);
    helper.setBlock(ore, Blocks.EMERALD_ORE);
    player.gameMode.destroyBlock(helper.absolutePos(ore));
    int first = experience(helper);
    check(helper, first >= 3 && first <= 7, "emerald ore gives 3 to 7 experience, not %s", first);
    helper.setBlock(ore, Blocks.STONE);
    player.gameMode.destroyBlock(helper.absolutePos(ore));
    check(helper, experience(helper) == first, "stone gives none, but there is %s after %s", experience(helper), first);
    player.discard();
    helper.succeed();
  }

  private static int experience(GameTestHelper helper) {
    return helper.getLevel().getEntitiesOfClass(ExperienceOrb.class, new net.minecraft.world.phys.AABB(helper.absolutePos(new BlockPos(3, 1, 7))).inflate(4)).stream().mapToInt(orb -> orb.getValue()).sum();
  }

  private static ItemStack brew(GameTestHelper helper, ItemStack bottle, ItemStack reagent) {
    BrewingInput input = new BrewingInput(bottle, reagent);
    return helper.getLevel().getServer().getRecipeManager().getRecipeFor(RecipeType.BREWING, input, helper.getLevel())
      .map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
  }

  private static ItemStack brew(GameTestHelper helper, ItemStack bottle, net.minecraft.world.level.ItemLike reagent) {
    return brew(helper, bottle, new ItemStack(reagent));
  }

  private static boolean holds(ItemStack stack, Item bottle, Holder<Potion> potion) {
    return stack.is(bottle) && stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(potion);
  }

  /** Slime brews into its effect's potions, and glass bottles into the others */
  @GameTest
  public void slimeBrews(GameTestHelper helper) {
    ItemStack potion = brew(helper, PotionContents.createItemStack(Items.POTION, Potions.AWKWARD), TinkerWorld.congealedSlime.get(SlimeType.SKY));
    check(helper, holds(potion, Items.POTION, TinkerEffects.ricochetPotion.getHolder(PotionType.NORMAL)), "sky slime brews ricochet, not %s", potion);
    ItemStack strong = brew(helper, potion, Items.GLOWSTONE_DUST);
    check(helper, holds(strong, Items.POTION, TinkerEffects.ricochetPotion.getHolder(PotionType.STRONG)), "glowstone makes it stronger, not %s", strong);
    ItemStack splash = brew(helper, strong, Items.GUNPOWDER);
    check(helper, holds(splash, Items.SPLASH_POTION, TinkerEffects.ricochetPotion.getHolder(PotionType.STRONG)), "gunpowder makes it splash, not %s", splash);
    ItemStack lingering = brew(helper, splash, Items.DRAGON_BREATH);
    check(helper, holds(lingering, Items.LINGERING_POTION, TinkerEffects.ricochetPotion.getHolder(PotionType.STRONG)), "dragon's breath makes it linger, not %s", lingering);

    ItemStack glass = new ItemStack(Items.GLASS_BOTTLE);
    ItemStack bottle = brew(helper, glass, Items.GUNPOWDER);
    check(helper, bottle.is(TinkerFluids.splashBottle.get()), "glass and gunpowder make a splash bottle, not %s", bottle);
    check(helper, brew(helper, bottle, Items.DRAGON_BREATH).is(TinkerFluids.lingeringBottle.get()), "a splash bottle and dragon's breath make a lingering bottle");
    check(helper, brew(helper, glass, TinkerWorld.congealedSlime.get(SlimeType.ENDER)).is(TinkerFluids.slimeBottle.get(SlimeType.ENDER)), "ender slime goes into a bottle");
    check(helper, brew(helper, glass, Items.MAGMA_BLOCK).is(TinkerFluids.magmaBottle.get()), "magma goes into a bottle");
    helper.succeed();
  }

  /** Tinkers' heads make creeper shaped fireworks, as the game's own heads do */
  @GameTest
  public void headsShapeFireworks(GameTestHelper helper) {
    CraftingInput input = CraftingInput.of(3, 1, List.of(new ItemStack(Items.GUNPOWDER), new ItemStack(Items.DYE.pick(net.minecraft.world.item.DyeColor.RED)), new ItemStack(TinkerWorld.heads.get(TinkerHeadType.BLAZE))));
    ItemStack star = helper.getLevel().getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel()).map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
    check(helper, star.is(Items.FIREWORK_STAR) && star.get(DataComponents.FIREWORK_EXPLOSION).shape() == net.minecraft.world.item.component.FireworkExplosion.Shape.CREEPER, "a blaze head makes a creeper star, not %s", star);
    helper.succeed();
  }

  /** About half of all wandering traders sell an ancient tool */
  @GameTest
  public void tradersSellAncientTools(GameTestHelper helper) {
    int sold = 0;
    for (int i = 0; i < 60; i++) {
      net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader trader = EntityTypes.WANDERING_TRADER.create(helper.getLevel(), net.minecraft.world.entity.EntitySpawnReason.EVENT);
      for (MerchantOffer offer : trader.getOffers()) {
        if (offer.getResult().getItem() instanceof IModifiable) {
          sold++;
          check(helper, !ToolStack.from(offer.getResult()).getMaterials().isEmpty() && offer.getCostA().is(Items.EMERALD), "an ancient tool has materials and costs emeralds");
        }
      }
    }
    check(helper, sold >= 12 && sold <= 48, "about half of 60 traders sell a tool, not %s", sold);
    MerchantOffers offers = new MerchantOffers();
    for (int i = 0; i < 20; i++) {
      AncientToolItemListing.addOffer(RandomSource.create(i), offers);
    }
    check(helper, offers.stream().allMatch(offer -> offer.getMaxUses() == 1), "each tool is sold once");
    helper.succeed();
  }
}
