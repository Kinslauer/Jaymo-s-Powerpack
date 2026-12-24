package slimeknights.tconstruct.library.tools.component;

import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.tools.IndestructibleItemEntity;

import static slimeknights.tconstruct.TConstruct.getResource;

/**
 * Contains resource locations for {@link TinkerData#VOLATILE_FLAGS} used in various tool behaviors.
 * Volatile flags do not need to be registered anywhere to be used; simply check for the flag in relevant code.
 * TODO: consider replacing with unit components for each flag.
 * @see slimeknights.tconstruct.library.modifiers.hook.build.VolatileDataModifierHook
 * @see slimeknights.tconstruct.library.tools.definition.module.build.VolatileDataToolHook
 * @see slimeknights.tconstruct.library.tools.stack.BuilderKeys#FLAGS
 */
public interface VolatileFlags {
  /**
   * General flag making the dropped item invulnerable and not despawn.
   * @see IndestructibleItemEntity
   */
  Identifier INDESTRUCTIBLE_ENTITY = getResource("indestructible");
  /**
   * Applies the enchantment glint to the tool as an item and as armor.
   * @see net.minecraft.world.item.Item#isFoil(ItemStack)
   */
  Identifier SHINY = getResource("shiny");
  /** If set, the tool will only be able to use its right click interactions when the offhand is empty. */
  Identifier DEFER_OFFHAND = getResource("defer_offhand");
  /** If set, the tool's offhand interactions will be fully disabled. */
  Identifier NO_INTERACTION = getResource("no_interaction");
  /** If set, the tool will remain in the inventory after death. */
  Identifier SOULBOUND = getResource("soulbound");

  // melee
  /** Disables melee attacks against monsters */
  Identifier NO_MELEE = getResource("no_melee");

  // ranged
  /** Volatile flag activating the ballista functionality on {@link slimeknights.tconstruct.library.tools.item.ranged.ModifiableBowItem}. */
  Identifier BALLISTA = getResource("ballista");
  /** If set, the bow will not use ammo from the inventory. */
  Identifier SKIP_INVENTORY_AMMO = getResource("skip_inventory_ammo");

  // armor
  /**
   * Chestplate flag to grant elytra flying.
   * @see net.minecraft.world.item.Item#canElytraFly(ItemStack, LivingEntity)
   */
  Identifier ELYTRA = getResource("elyta");
  /**
   * Armor flag to make piglins neutral.
   * @see net.minecraft.world.item.Item#makesPiglinsNeutral(ItemStack, LivingEntity)
   */
  Identifier PIGLIN_NEUTRAL = getResource("piglin_neutral");
  /**
   * Boots flag to allow walking on powder snow. Cold immunity is handled through a tag.
   * @see net.minecraft.world.item.Item#canWalkOnPowderedSnow(ItemStack, LivingEntity)
   */
  Identifier SNOW_BOOTS = getResource("snow_boots");
  /**
   * Helmet flag to make endermen not get angry when stared at.
   * @see net.minecraft.world.item.Item#isEnderMask(ItemStack, Player, Enderman)
   */
  Identifier ENDERMASK = getResource("endermask");

  // inventory
  /** Causes the offhand slot to show in the tool inventory */
  Identifier INCLUDE_OFFHAND = getResource("inventory_show_offhand");
  /** Enables the 3x3 crafting table in the tool inventory */
  Identifier CRAFTING_TABLE = getResource("crafting_table");
  /** Enables the 2x2 crafting table in the tool inventory. Only shows if {@link #CRAFTING_TABLE} is not enabled. */
  Identifier INVENTORY_CRAFTING = getResource("inventory_crafting");
  /** Makes a tool always melt items regardless of tank space */
  Identifier FORCE_MELTING = getResource("force_melting");

  /** Checks if the given flag is set on the given tool. */
  static boolean hasFlag(DataComponentHolder holder, Identifier flag) {
    return SetComponent.get(holder, TinkerData.VOLATILE_FLAGS).contains(flag);
  }
}
