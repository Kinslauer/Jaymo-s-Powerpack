package slimeknights.tconstruct.library;

import net.minecraft.world.item.ItemDisplayContext;

/**
 * Transforms used for Tinkers' item rendering. NeoForge let Tinkers add its own display contexts (melter, table,
 * casting, cannon, thrown); 26.3's are a fixed enum, so each uses the vanilla context it fell back to, the item frame
 * one.
 */
public class TinkerItemDisplays {
  private TinkerItemDisplays() {}

  public static void init() {}

  /** Used by the melter and smeltery for display of items its melting */
  public static final ItemDisplayContext MELTER = ItemDisplayContext.FIXED;
  /** Used by the part builder, crafting station, tinkers station, and tinker anvil */
  public static final ItemDisplayContext TABLE = ItemDisplayContext.FIXED;
  /** Used by the casting table for item rendering */
  public static final ItemDisplayContext CASTING_TABLE = ItemDisplayContext.FIXED;
  /** Used by the casting basin for item rendering */
  public static final ItemDisplayContext CASTING_BASIN = ItemDisplayContext.FIXED;
  /** Used by the fluid cannon for display of the item in front */
  public static final ItemDisplayContext FLUID_CANNON = ItemDisplayContext.FIXED;
  /** Used by throwing to allow adjusting the tool position */
  public static final ItemDisplayContext THROWN = ItemDisplayContext.FIXED;
}
