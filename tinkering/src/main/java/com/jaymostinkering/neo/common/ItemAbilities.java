package com.jaymostinkering.neo.common;

import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The common item abilities, as NeoForge's ItemAbilities, with what vanilla items can do */
public final class ItemAbilities {
  private ItemAbilities() {}

  public static final ItemAbility AXE_DIG = ItemAbility.get("axe_dig");
  public static final ItemAbility PICKAXE_DIG = ItemAbility.get("pickaxe_dig");
  public static final ItemAbility SHOVEL_DIG = ItemAbility.get("shovel_dig");
  public static final ItemAbility HOE_DIG = ItemAbility.get("hoe_dig");
  public static final ItemAbility SWORD_DIG = ItemAbility.get("sword_dig");
  public static final ItemAbility SHEARS_DIG = ItemAbility.get("shears_dig");
  public static final ItemAbility AXE_STRIP = ItemAbility.get("axe_strip");
  public static final ItemAbility AXE_SCRAPE = ItemAbility.get("axe_scrape");
  public static final ItemAbility AXE_WAX_OFF = ItemAbility.get("axe_wax_off");
  public static final ItemAbility SHOVEL_FLATTEN = ItemAbility.get("shovel_flatten");
  public static final ItemAbility SHOVEL_DOUSE = ItemAbility.get("shovel_douse");
  public static final ItemAbility SWORD_SWEEP = ItemAbility.get("sword_sweep");
  public static final ItemAbility SHEARS_HARVEST = ItemAbility.get("shears_harvest");
  public static final ItemAbility SHEARS_CARVE = ItemAbility.get("shears_carve");
  public static final ItemAbility SHEARS_DISARM = ItemAbility.get("shears_disarm");
  public static final ItemAbility SHEARS_REMOVE_ARMOR = ItemAbility.get("shears_remove_armor");
  public static final ItemAbility SHEARS_TRIM = ItemAbility.get("shears_trim");
  public static final ItemAbility HOE_TILL = ItemAbility.get("till");
  public static final ItemAbility SHIELD_BLOCK = ItemAbility.get("shield_block");
  public static final ItemAbility FISHING_ROD_CAST = ItemAbility.get("fishing_rod_cast");
  public static final ItemAbility TRIDENT_THROW = ItemAbility.get("trident_throw");
  public static final ItemAbility BRUSH_BRUSH = ItemAbility.get("brush_brush");

  /** What a vanilla (or other) item can do, by its tags and kind */
  public static boolean defaultCan(ItemStack stack, ItemAbility ability) {
    if (ability == AXE_DIG || ability == AXE_STRIP || ability == AXE_SCRAPE || ability == AXE_WAX_OFF) {
      return stack.is(ItemTags.AXES);
    }
    if (ability == PICKAXE_DIG) {
      return stack.is(ItemTags.PICKAXES);
    }
    if (ability == SHOVEL_DIG || ability == SHOVEL_FLATTEN || ability == SHOVEL_DOUSE) {
      return stack.is(ItemTags.SHOVELS);
    }
    if (ability == HOE_DIG || ability == HOE_TILL) {
      return stack.is(ItemTags.HOES);
    }
    if (ability == SWORD_DIG || ability == SWORD_SWEEP) {
      return stack.is(ItemTags.SWORDS);
    }
    if (ability == SHEARS_DIG || ability == SHEARS_HARVEST || ability == SHEARS_CARVE || ability == SHEARS_DISARM
        || ability == SHEARS_REMOVE_ARMOR || ability == SHEARS_TRIM) {
      return stack.is(Items.SHEARS);
    }
    if (ability == SHIELD_BLOCK) {
      return stack.is(Items.SHIELD);
    }
    if (ability == FISHING_ROD_CAST) {
      return stack.is(Items.FISHING_ROD);
    }
    if (ability == TRIDENT_THROW) {
      return stack.is(Items.TRIDENT);
    }
    if (ability == BRUSH_BRUSH) {
      return stack.is(Items.BRUSH);
    }
    return false;
  }
}
