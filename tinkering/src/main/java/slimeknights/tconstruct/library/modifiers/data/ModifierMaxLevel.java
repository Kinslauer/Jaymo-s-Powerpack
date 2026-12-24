package slimeknights.tconstruct.library.modifiers.data;

import slimeknights.tconstruct.library.tools.context.EquipmentContext;
import lombok.Getter;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.tools.definition.ModifiableArmorMaterial;

import javax.annotation.Nullable;
import java.util.function.Function;

/** Helper class to keep track the max modifier level in a modifier, floats, keeps track of max slot, and tracks all 6 slots */
public class ModifierMaxLevel {
  /** Cached constructor instance for {@link #get(LivingEntity, Identifier)} */
  private static final Function<Identifier, ModifierMaxLevel> CONSTRUCTOR = id -> new ModifierMaxLevel();

  /** Level for each slot */
  private final float[] levels = new float[EquipmentContext.SLOTS];
  /** Max level across all slots */
  @Getter
  private float max = 0;
  /** Slot containing the max level */
  @Getter @Nullable
  private EquipmentSlot maxSlot;

  /** Sets the given value in the structure */
  public void set(EquipmentSlot slot, float level) {
    float oldLevel = levels[slot.getId()];
    if (level != oldLevel) {
      // first, update level
      levels[slot.getId()] = level;
      // if larger than max, new max
      if (level >= max) {
        max = level;
        maxSlot = slot;
      } else if (slot == maxSlot) {
        // if the old level was max, find new max
        max = 0;
        for (EquipmentSlot armorSlot : ModifiableArmorMaterial.ARMOR_SLOTS) {
          float value = levels[armorSlot.getId()];
          if (value > max) {
            max = value;
            maxSlot = armorSlot;
          }
        }
      }
    }
  }

  /** Gets the instance for the given modifier. */
  public static ModifierMaxLevel get(LivingEntity entity, Identifier modifier) {
    return entity.getData(TinkerData.MODIFIER_MAX_LEVEL).computeIfAbsent(modifier, CONSTRUCTOR);
  }

  /** Gets the instance for the given modifier. */
  public static ModifierMaxLevel get(LivingEntity entity, ModifierId modifier) {
    return get(entity, modifier.id());
  }

  /** Updates the level for the given modifier. */
  public static void set(LivingEntity entity, Identifier modifier, EquipmentSlot slot, float level) {
    get(entity, modifier).set(slot, level);
  }

  /** Updates the level for the given modifier. */
  public static void set(LivingEntity entity, ModifierId modifier, EquipmentSlot slot, float level) {
    set(entity, modifier.id(), slot, level);
  }

  /** Gets the max level for the given entity. */
  public static float getLevel(LivingEntity entity, Identifier modifier) {
    ModifierMaxLevel instance = entity.getData(TinkerData.MODIFIER_MAX_LEVEL).get(modifier);
    return instance == null ? 0 : instance.max;
  }

  /** Gets the max level for the given entity. */
  public static float getLevel(LivingEntity entity, ModifierId modifier) {
    return getLevel(entity, modifier.id());
  }
}
