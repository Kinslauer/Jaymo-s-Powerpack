package slimeknights.tconstruct.library.tools.capability;

import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import com.jaymostinkering.neo.capabilities.ICapabilityProvider;
import com.jaymostinkering.neo.energy.IEnergyStorage;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.modifiers.modules.build.ModifierTraitModule;
import slimeknights.tconstruct.library.tools.component.StatValues;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.library.tools.stat.CapacityStat;
import slimeknights.tconstruct.tools.TinkerModifiers;

/** Standard implementation of energy capability on a tool. Not currently used in the mod directly, but should help addons have more unity. */
public record ToolEnergyCapability(ToolStackView tool) implements IEnergyStorage {
  /** Format string to display energy amounts, used internally by the stat */
  public static final String ENERGY_FORMAT = TConstruct.makeDescriptionId("tool_stat", "energy");
  /** Stat marking the max capacity */
  public static final CapacityStat MAX_STAT = new CapacityStat(TConstruct.resourceId("max_energy"), 0xa00000, ENERGY_FORMAT);
  /** Include this module in a modifier adding energy capacity or functionality to ensure capacity changes are properly cleaned up */
  public static final ModifierModule ENERGY_HANDLER = new ModifierTraitModule(TinkerModifiers.energyHandler.id(), 1, true);

  /** Capability provider instance to assign to item stacks. */
  public static final ICapabilityProvider<ItemStack, Void, IEnergyStorage> PROVIDER = (stack, context) -> {
    if (stack.getOrDefault(TinkerData.TOOL_STATS, StatValues.EMPTY).getInt(MAX_STAT) > 0) {
      return new ToolEnergyCapability(ToolStack.from(stack));
    }
    return null;
  };

  /** Gets the energy capacity for the given tool */
  public static int getMaxEnergy(ToolStackView tool) {
    return tool.getStats().getInt(MAX_STAT);
  }

  /** Gets the current energy on a tool */
  public static int getEnergy(ToolStackView tool) {
    return tool.getOrDefault(TinkerData.ENERGY, 0);
  }

  /** Internal method to set energy, skips a capacity check */
  private static void setEnergyRaw(ToolStackView tool, int energy) {
    if (energy == 0) {
      tool.remove(TinkerData.ENERGY);
    } else {
      tool.set(TinkerData.ENERGY, energy);
    }
  }

  /** Sets the energy on the tool */
  public static void setEnergy(ToolStackView tool, int energy) {
    setEnergyRaw(tool, Mth.clamp(energy, 0, getMaxEnergy(tool)));
  }

  /** Adds the given amount of energy to the tool. Can use negative to subtract energy. */
  public static void addEnergy(ToolStackView tool, int energy) {
    if (energy != 0) {
      setEnergy(tool, getEnergy(tool) + energy);
    }
  }

  /** Ensures the tool's energy is within the cap. Generally not necessary to call this directly as it's called by {@link #ENERGY_HANDLER} on tool change. */
  public static void checkEnergy(ToolStackView tool) {
    int energy = ToolEnergyCapability.getEnergy(tool);
    if (energy < 0) {
      ToolEnergyCapability.setEnergyRaw(tool, 0);
    } else {
      int capacity = ToolEnergyCapability.getMaxEnergy(tool);
      if (energy > capacity) {
        ToolEnergyCapability.setEnergyRaw(tool, capacity);
      }
    }
  }

  @Override
  public int receiveEnergy(int maxReceive, boolean simulate) {
    if (maxReceive <= 0) {
      return 0;
    }
    int current = getEnergy(tool);
    int filled = Math.min(getMaxEnergy(tool) - current, maxReceive);
    if (!simulate) {
      setEnergyRaw(tool, current + filled);
    }
    return filled;
  }

  @Override
  public int extractEnergy(int maxExtract, boolean simulate) {
    if (maxExtract <= 0) {
      return 0;
    }
    int current = getEnergy(tool);
    if (current <= 0) {
      return 0;
    }
    int drained = maxExtract;
    if (current < drained) {
      drained = current;
    }
    if (!simulate) {
      setEnergyRaw(tool, current - drained);
    }
    return drained;
  }

  @Override
  public int getEnergyStored() {
    return getEnergy(tool);
  }

  @Override
  public int getMaxEnergyStored() {
    return getMaxEnergy(tool);
  }

  @Override
  public boolean canExtract() {
    return true;
  }

  @Override
  public boolean canReceive() {
    return true;
  }
}
