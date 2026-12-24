package slimeknights.tconstruct.library.advancement;

import net.minecraft.advancements.triggers.CriterionTrigger;
import net.minecraft.core.component.predicates.DataComponentPredicate;
import net.minecraft.core.registries.Registries;
import com.jaymostinkering.neo.bus.IEventBus;
import com.jaymostinkering.neo.registries.DeferredHolder;
import com.jaymostinkering.neo.registries.DeferredRegister;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.tconstruct.TConstruct;

/** Handles advancement related registrations */
public class TinkerAdvancements {
  private static final DeferredRegister<DataComponentPredicate.Type<?>> ITEM_PREDICATES = DeferredRegister.create(Registries.DATA_COMPONENT_PREDICATE_TYPE, TConstruct.MOD_ID);
  private static final DeferredRegister<CriterionTrigger<?>> CRITERIA_TRIGGERS = DeferredRegister.create(Registries.TRIGGER_TYPE, TConstruct.MOD_ID);

  private TinkerAdvancements() {}

  /** Registers this to the bus */
  @Internal
  public static void register(IEventBus bus) {
    ITEM_PREDICATES.register(bus);
    CRITERIA_TRIGGERS.register(bus);
  }

  /** Predicate matching a tool condition */
  public static final DeferredHolder<DataComponentPredicate.Type<?>,DataComponentPredicate.Type<ToolSubPredicate>> toolPredicate = ITEM_PREDICATES.register("tool", () -> new DataComponentPredicate.ConcreteType<>(ToolSubPredicate.CODEC));
  /** Predicate matching a tool condition */
  public static final DeferredHolder<DataComponentPredicate.Type<?>,DataComponentPredicate.Type<FluidFullSubPredicate>> fluidPredicate = ITEM_PREDICATES.register("fluid_full", () -> new DataComponentPredicate.ConcreteType<>(FluidFullSubPredicate.CODEC));

  /** Trigger when opening a container menu */
  public static final DeferredHolder<CriterionTrigger<?>, BlockContainerOpenedTrigger> blockContainerOpened = CRITERIA_TRIGGERS.register("block_container_opened", BlockContainerOpenedTrigger::new);
}
