package slimeknights.tconstruct.library.modifiers.modules.behavior;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import slimeknights.mantle.data.loadable.field.LoadableField;
import slimeknights.mantle.data.loadable.mapping.DispatchLoadable;
import slimeknights.mantle.data.loadable.primitive.IntLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.materials.MaterialId;
import slimeknights.tconstruct.library.materials.stats.MaterialStatsId;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.behavior.MaterialRepairModifierHook;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition.ConditionalModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ModuleBuilder;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.List;
import java.util.Set;

import static slimeknights.tconstruct.library.tools.definition.module.material.MaterialRepairModule.getDurability;

/** Collection of modules for different repair options */
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public sealed class MaterialRepairModule implements ModifierModule, MaterialRepairModifierHook, ConditionalModule<ToolStackView> permits MaterialRepairModule.StatType {
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<MaterialRepairModule>defaultHooks(ModifierHooks.MATERIAL_REPAIR);
  private static final LoadableField<MaterialId, MaterialRepairModule> MATERIAL_FIELD = MaterialId.LOADABLE.requiredField("material", m -> m.material);
  private static final RecordLoadable<MaterialRepairModule> CONSTANT = RecordLoadable.create(MATERIAL_FIELD, IntLoadable.FROM_ONE.requiredField("durability", m -> m.repairAmount), ModifierCondition.TOOL_FIELD, MaterialRepairModule::new);
  private static final RecordLoadable<StatType> STAT_TYPE = RecordLoadable.create(MATERIAL_FIELD, MaterialStatsId.LOADABLE.requiredField("stat_type", m -> m.statType), ModifierCondition.TOOL_FIELD, StatType::new);
  public static final RecordLoadable<MaterialRepairModule> LOADER = DispatchLoadable.<MaterialRepairModule>builder().nested("durability", CONSTANT).nested("stat_type", STAT_TYPE).network(CONSTANT).build((module, json, context) -> {
    if (module instanceof StatType statType) {
      STAT_TYPE.serializeInto(statType, json, context);
    } else {
      CONSTANT.serializeInto(module, json, context);
    }
  });

  /** Material used for repairing */
  protected final MaterialId material;
  /** Amount to repair */
  protected int repairAmount;
  /** Conditions to apply this module */
  @Getter
  @Accessors(fluent = true)
  private final ModifierCondition<ToolStackView> condition;

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Override
  public RecordLoadable<? extends MaterialRepairModule> getLoader() {
    return LOADER;
  }

  @Override
  public boolean isRepairMaterial(ToolStackView tool, ModifierEntry modifier, MaterialId material) {
    return this.material.equals(material) && condition().matches(tool, modifier);
  }

  @Override
  public void addRepairMaterials(ToolStackView tool, ModifierEntry modifier, Set<MaterialId> materials) {
    materials.add(material);
  }

  /** Gets the repair amount for the given tool after validating conditions */
  protected int getRepairAmount(ToolStackView tool) {
    return repairAmount;
  }

  @Override
  public float getRepairAmount(ToolStackView tool, ModifierEntry modifier, MaterialId material) {
    return isRepairMaterial(tool, modifier, material) ? getRepairAmount(tool) * modifier.getLevel(): 0;
  }

  /** Repair method that does a lookup for a stat type to determine repair amount */
  static final class StatType extends MaterialRepairModule {
    private final MaterialStatsId statType;
    public StatType(MaterialId material, MaterialStatsId statType, ModifierCondition<ToolStackView> condition) {
      super(material, -1, condition);
      this.statType = statType;
    }

    @Override
    public int getRepairAmount(ToolStackView tool) {
      if (repairAmount == -1) {
        repairAmount = getDurability(tool.getDefinition().id(), material, statType);
      }
      return repairAmount;
    }
  }


  /* Builder */

  public static Builder material(MaterialId material) {
    return new Builder(material);
  }

  @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
  public static class Builder extends ModuleBuilder.Stack<Builder> {
    private final MaterialId material;

    /** Creates a module with a constant repair amount */
    public MaterialRepairModule constant(int repairAmount) {
      return new MaterialRepairModule(material, repairAmount, condition);
    }

    /** Creates a module with a stat type driven repair amount */
    public MaterialRepairModule statType(MaterialStatsId statType) {
      return new StatType(material, statType, condition);
    }
  }
}
