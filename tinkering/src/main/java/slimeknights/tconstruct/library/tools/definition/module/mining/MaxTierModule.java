package slimeknights.tconstruct.library.tools.definition.module.mining;

import com.jaymostinkering.neo.common.Tier;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.json.TinkerLoadables;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.definition.module.ToolHooks;
import slimeknights.tconstruct.library.tools.definition.module.ToolModule;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.library.utils.HarvestTiers;

import java.util.List;

/**
 * Module that limits the tier to the given max
 */
public record MaxTierModule(Tier tier) implements MiningTierToolHook, ToolModule {
  public static final RecordLoadable<MaxTierModule> LOADER = RecordLoadable.create(TinkerLoadables.TIER.requiredField("tier", MaxTierModule::tier), MaxTierModule::new);
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<MaxTierModule>defaultHooks(ToolHooks.MINING_TIER);

  @Override
  public RecordLoadable<MaxTierModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Override
  public Tier modifyTier(ToolStackView tool, Tier tier) {
    return HarvestTiers.min(this.tier, tier);
  }
}
