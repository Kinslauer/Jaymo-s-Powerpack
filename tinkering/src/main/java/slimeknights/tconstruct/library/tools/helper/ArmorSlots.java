package slimeknights.tconstruct.library.tools.helper;

import net.minecraft.world.item.equipment.ArmorType;

import java.util.List;

/** The armour pieces a person wears. Vanilla's {@link ArmorType} also has animal body armour, which tinker armour never uses. */
public final class ArmorSlots {
  private ArmorSlots() {}

  /** Helmet, chestplate, leggings and boots, in that order */
  public static final ArmorType[] HUMANOID = {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS};
  /** {@link #HUMANOID} as a list */
  public static final List<ArmorType> HUMANOID_LIST = List.of(HUMANOID);
}
