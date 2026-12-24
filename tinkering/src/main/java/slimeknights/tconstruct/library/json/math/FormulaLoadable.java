package slimeknights.tconstruct.library.json.math;

import net.minecraft.network.RegistryFriendlyByteBuf;
import com.google.gson.JsonObject;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.util.typed.TypedMap;
import slimeknights.tconstruct.library.json.math.ModifierFormula.FallbackFormula;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.function.BiFunction;

/** Loadable for a modifier formula */
public record FormulaLoadable(FallbackFormula fallback, String... variables) implements RecordLoadable<ModifierFormula> {
  @Override
  public ModifierFormula deserialize(JsonObject json, TypedMap context) {
    return ModifierFormula.deserialize(json, variables, fallback);
  }

  @Override
  public void serializeInto(ModifierFormula object, JsonObject json, TypedMap context) {
    object.serialize(json, variables);
  }

  @Override
  public ModifierFormula decode(RegistryFriendlyByteBuf buffer, TypedMap context) throws DecoderException {
    return ModifierFormula.fromNetwork(buffer, variables.length, fallback);
  }

  @Override
  public void encode(RegistryFriendlyByteBuf buffer, ModifierFormula object, TypedMap context) throws EncoderException {
    object.toNetwork(buffer);
  }

  /** Creates a builder instance */
  public <T> Builder<T> builder(BiFunction<ModifierFormula,ModifierCondition<ToolStackView>,T> constructor) {
    return new Builder<>(constructor, variables);
  }

  /** Builder for this module */
  public static class Builder<T> extends ModifierFormula.Builder<Builder<T>,T> {
    private final BiFunction<ModifierFormula,ModifierCondition<ToolStackView>,T> constructor;
    private Builder(BiFunction<ModifierFormula,ModifierCondition<ToolStackView>,T> constructor, String[] variableNames) {
      super(variableNames);
      this.constructor = constructor;
    }

    @Override
    protected T build(ModifierFormula formula) {
      return constructor.apply(formula, condition);
    }
  }
}
