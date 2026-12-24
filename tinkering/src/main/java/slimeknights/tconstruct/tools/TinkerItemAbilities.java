package slimeknights.tconstruct.tools;

import com.jaymostinkering.neo.common.ItemAbility;

/** Custom tool actions defined by the mod */
public class TinkerItemAbilities {
  /** Tinker tools that can disable shields on attack */
  public static final ItemAbility SHIELD_DISABLE = ItemAbility.get("shield_disable");
  /** Fishing rods that can act as a grappling hook */
  public static final ItemAbility GRAPPLE_HOOK = ItemAbility.get("grapple_hook");
  /** Makes the tool use the drill attack during its dash action */
  public static final ItemAbility DRILL_ATTACK = ItemAbility.get("drill_attack");
  /** Fishing rods that can collect items */
  public static final ItemAbility ITEM_HOOK = ItemAbility.get("item_hook");
  /** Generic ability returned by fire starting tinker tools to allow other mods to detect fire lighting */
  public static final ItemAbility LIGHT_FIRE = ItemAbility.get("light_fire");
  /** Generic ability returned by fire starting tinker tools to allow other mods to detect campfire lighting */
  public static final ItemAbility LIGHT_CAMPFIRE = ItemAbility.get("light_campfire");
}
