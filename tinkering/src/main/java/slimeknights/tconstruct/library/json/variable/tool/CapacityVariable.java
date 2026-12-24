package slimeknights.tconstruct.library.json.variable.tool;

import net.minecraft.resources.Identifier;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.registration.object.IdAwareObject;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.tools.component.ResourceMap;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

/** Variable that fetches a number a resource map component */
public record CapacityVariable(Identifier key) implements ToolVariable {
  public static final RecordLoadable<CapacityVariable> LOADER = RecordLoadable.create(
    Loadables.RESOURCE_LOCATION.requiredField("key", CapacityVariable::key),
    CapacityVariable::new);

  public CapacityVariable(IdAwareObject key) {
    this(key.id());
  }

  @Override
  public float getValue(ToolStackView tool) {
    return ResourceMap.get(tool, TinkerData.MODIFIER_CAPACITY).getOrDefault(key, 0);
  }

  @Override
  public RecordLoadable<CapacityVariable> getLoader() {
    return LOADER;
  }
}
