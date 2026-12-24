package slimeknights.tconstruct.library.tools.definition.module.material;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import net.minecraft.world.item.equipment.ArmorType;
import slimeknights.tconstruct.library.tools.helper.ArmorSlots;
import slimeknights.mantle.data.loadable.primitive.IntLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.materials.MaterialId;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.definition.module.ToolHooks;
import slimeknights.tconstruct.library.tools.definition.module.ToolModule;
import slimeknights.tconstruct.library.tools.helper.ToolBuildHandler;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.tools.modules.ArmorModuleBuilder;

import java.util.List;
import java.util.Set;

/** Module to repair a tool using materials which are not conventionally repair materials */
public record StatlessPartRepairModule(int partIndex, int repairAmount) implements MaterialRepairToolHook, ToolModule {
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<MaterialRepairModule>defaultHooks(ToolHooks.MATERIAL_REPAIR);
  public static final RecordLoadable<StatlessPartRepairModule> LOADER = RecordLoadable.create(
    IntLoadable.FROM_ZERO.requiredField("part_index", StatlessPartRepairModule::partIndex),
    IntLoadable.FROM_ONE.requiredField("repair_amount", StatlessPartRepairModule::repairAmount),
    StatlessPartRepairModule::new);

  /** Creates a builder for armor */
  public static ArmorBuilder armor(int partIndex) {
    return new ArmorBuilder(partIndex);
  }

  @Override
  public RecordLoadable<StatlessPartRepairModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Override
  public boolean isRepairMaterial(ToolStackView tool, MaterialId material) {
    return material.equals(tool.getMaterial(partIndex).material());
  }

  @Override
  public void addRepairMaterials(ToolStackView tool, Set<MaterialId> materials) {
    MaterialVariant material = tool.getMaterial(partIndex);
    if (material.isBound() && !material.is(ToolBuildHandler.RENDER_MATERIAL)) {
      materials.add(material.material());
    }
  }

  @Override
  public float getRepairAmount(ToolStackView tool, MaterialId material) {
    return isRepairMaterial(tool, material) ? repairAmount : 0;
  }

  /** Builder logic */
  @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
  public static class ArmorBuilder implements ArmorModuleBuilder<StatlessPartRepairModule> {
    private final int partIndex;
    private final int[] durability = new int[4];

    /** Sets the durability for the piece based on the given factor */
    public ArmorBuilder durabilityFactor(float maxDamageFactor) {
      for (ArmorType slotType : ArmorSlots.HUMANOID) {
        int index = slotType.ordinal();
        durability[index] = (int)(ArmorModuleBuilder.MAX_DAMAGE_ARRAY[index] * maxDamageFactor);
      }
      return this;
    }

    @Override
    public StatlessPartRepairModule build(ArmorType slot) {
      return new StatlessPartRepairModule(partIndex, durability[slot.ordinal()]);
    }
  }
}
