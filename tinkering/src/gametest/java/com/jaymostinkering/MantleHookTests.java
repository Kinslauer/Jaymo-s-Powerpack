package com.jaymostinkering;

import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.event.AddReloadListenerEvent;
import com.jaymostinkering.neo.event.entity.living.LivingDropsEvent;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.recipe.v1.ingredient.CustomIngredientSerializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import slimeknights.mantle.fluid.transfer.FluidContainerTransferManager;
import slimeknights.mantle.registration.MantleAttributes;

import java.util.Collection;
import java.util.List;

/**
 * Stage 1 of the Tinkers' Construct port (Andy, 2026-12-23): Mantle's hooks that Fabric has no callback for, posted by
 * our mixins. Mantle's attributes reach every living thing, its knockback multiplier scales knockback, a death's drops
 * pass through the drops event before they land, a block's experience through the block drops event, and Mantle's
 * custom ingredients load in recipes.
 */
public final class MantleHookTests {
  /** Tag that makes the test listener throw away everything a death drops */
  private static final String NO_DROPS = "jaymostinkering_test_no_drops";

  static {
    NeoForge.EVENT_BUS.addListener(LivingDropsEvent.class, event -> {
      if (event.getEntity().entityTags().contains(NO_DROPS)) {
        event.getDrops().clear();
      }
    });
  }

  private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
    if (!ok) {
      throw helper.assertionException(what, args);
    }
  }

  private static void floor(GameTestHelper helper) {
    for (int x = 0; x < 7; x++) {
      for (int z = 0; z < 7; z++) {
        helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
      }
    }
  }

  @GameTest(maxTicks = 20)
  public void attributesReachEveryLivingThing(GameTestHelper helper) {
    floor(helper);
    Cow cow = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(2, 1, 2));
    check(helper, cow.getAttribute(MantleAttributes.KNOCKBACK_MULTIPLIER) != null, "a cow has the knockback multiplier");
    check(helper, cow.getAttribute(MantleAttributes.LOOTING_BOOST) != null, "a cow has the looting boost");
    check(helper, cow.getAttribute(MantleAttributes.FORTUNE_BOOST) != null, "a cow has the fortune boost");
    check(helper, cow.getAttribute(MantleAttributes.EXPERIENCE_MULTIPLIER) != null, "a cow has the experience multiplier");
    ServerPlayer player = helper.makeMockServerPlayerInLevel();
    check(helper, player.getAttribute(MantleAttributes.EQUIPMENT_DROP_CHANCE_BOOST) != null, "a player has the equipment drop boost");
    check(helper, player.getAttribute(MantleAttributes.KNOCKBACK_MULTIPLIER) != null, "a player has the knockback multiplier");
    helper.succeed();
  }

  @GameTest(maxTicks = 20)
  public void knockbackMultiplierScalesKnockback(GameTestHelper helper) {
    floor(helper);
    Cow plain = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(1, 1, 1));
    Cow doubled = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(3, 1, 3));
    doubled.getAttribute(MantleAttributes.KNOCKBACK_MULTIPLIER).setBaseValue(2);
    for (LivingEntity cow : List.of(plain, doubled)) {
      cow.setDeltaMovement(Vec3.ZERO);
      cow.knockback(0.4, 1.0, 0.0, helper.getLevel().damageSources().generic(), 1.0F);
    }
    double plainX = plain.getDeltaMovement().x;
    double doubledX = doubled.getDeltaMovement().x;
    check(helper, Math.abs(plainX + 0.4) < 1.0E-6, "plain knockback pushes 0.4 (got %s)", plainX);
    check(helper, Math.abs(doubledX + 0.8) < 1.0E-6, "a multiplier of 2 pushes 0.8 (got %s)", doubledX);
    helper.succeed();
  }

  /** A zombie holding a diamond it always drops, at the given spot */
  private static Zombie zombieWithDiamond(GameTestHelper helper, BlockPos pos) {
    Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, pos);
    zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND));
    zombie.setGuaranteedDrop(EquipmentSlot.MAINHAND);
    return zombie;
  }

  private static List<ItemEntity> diamondsNear(GameTestHelper helper, BlockPos pos) {
    AABB box = new AABB(helper.absolutePos(pos)).inflate(1.5);
    return helper.getLevel().getEntitiesOfClass(ItemEntity.class, box, item -> item.getItem().is(Items.DIAMOND));
  }

  @GameTest(maxTicks = 20)
  public void deathDropsPassThroughTheEvent(GameTestHelper helper) {
    floor(helper);
    BlockPos keeps = new BlockPos(1, 1, 1);
    BlockPos loses = new BlockPos(5, 1, 5);
    zombieWithDiamond(helper, keeps).kill(helper.getLevel());
    Zombie dropless = zombieWithDiamond(helper, loses);
    dropless.addTag(NO_DROPS);
    dropless.kill(helper.getLevel());
    check(helper, diamondsNear(helper, keeps).size() == 1, "the zombie's diamond reached the world (found %s)", diamondsNear(helper, keeps).size());
    check(helper, diamondsNear(helper, loses).isEmpty(), "a listener that clears the drops keeps the diamond out of the world");
    helper.succeed();
  }

  @GameTest(maxTicks = 20)
  public void experienceMultiplierScalesBlockExperience(GameTestHelper helper) {
    floor(helper);
    BlockPos pos = new BlockPos(2, 1, 2);
    helper.setBlock(pos, Blocks.SCULK);
    ServerPlayer player = helper.makeMockServerPlayerInLevel();
    player.getAttribute(MantleAttributes.EXPERIENCE_MULTIPLIER).setBaseValue(3);
    BlockPos absolute = helper.absolutePos(pos);
    Block.dropResources(helper.getLevel().getBlockState(absolute), helper.getLevel(), absolute, null, player, ItemStack.EMPTY);
    int experience = helper.getLevel().getEntitiesOfClass(ExperienceOrb.class, new AABB(absolute).inflate(2)).stream().mapToInt(ExperienceOrb::getValue).sum();
    check(helper, experience == 3, "sculk's 1 experience times 3 drops 3 (got %s)", experience);
    helper.succeed();
  }

  /**
   * Minecraft 26.3 binds the tags of its own registries and the items' components only after every data listener has
   * run: Mantle's tag conditions read the tags the reload loaded, and its item outputs become stacks when first used.
   */
  @GameTest(maxTicks = 5)
  public void dataLoadsBeforeTagsAndComponentsAreBound(GameTestHelper helper) {
    Collection<Holder<Fluid>> water = AddReloadListenerEvent.currentConditionContext.getTag(FluidTags.WATER);
    check(helper, water.stream().anyMatch(holder -> holder.value() == Fluids.WATER), "tag conditions see the water tag (got %s)", water);
    boolean sponge = FluidContainerTransferManager.INSTANCE.getTransfers().stream()
      .anyMatch(transfer -> transfer.id().equals(Identifier.fromNamespaceAndPath("mantle", "wet_sponge")));
    check(helper, sponge, "the sponge's fluid transfer (an item output) loaded");
    helper.succeed();
  }

  @GameTest(maxTicks = 5)
  public void mantleIngredientsLoadInRecipes(GameTestHelper helper) {
    for (String name : List.of("potion", "potion_display", "fluid_container")) {
      Identifier id = Identifier.fromNamespaceAndPath("mantle", name);
      check(helper, CustomIngredientSerializer.get(id) != null, "Fabric knows the ingredient %s", id);
    }
    helper.succeed();
  }
}
