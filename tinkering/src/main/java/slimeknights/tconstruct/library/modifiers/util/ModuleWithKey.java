package slimeknights.tconstruct.library.modifiers.util;

import net.minecraft.resources.Identifier;
import slimeknights.mantle.data.loadable.field.LoadableField;
import slimeknights.mantle.data.loadable.primitive.ResourceLocationLoadable;
import slimeknights.mantle.registration.object.IdAwareObject;
import slimeknights.tconstruct.library.modifiers.Modifier;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHolder;

import javax.annotation.Nullable;

/**
 * Shared boilerplate for a module with a nullable key that can alternatively be the modifier ID
 */
public interface ModuleWithKey {
  /** Field for building loadables */
  LoadableField<Identifier,ModuleWithKey> KEY_FIELD = ResourceLocationLoadable.DEFAULT.nullableField("key", ModuleWithKey::key);

  /** Gets the key for the module */
  default Identifier getKey(Modifier modifier) {
    Identifier key = key();
    if (key != null) {
      return key;
    }
    return modifier.id().id();
  }

  /** Gets the key for the module */
  default Identifier getKey(ModifierEntry modifier) {
    Identifier key = key();
    if (key != null) {
      return key;
    }
    return modifier.id().id();
  }

  /** Gets the key for the module */
  default Identifier getKey(ModifierHolder modifier) {
    Identifier key = key();
    if (key != null) {
      return key;
    }
    return modifier.id().id();
  }

  /** Gets the key field from the record */
  @Nullable
  Identifier key();

  /** Builder helper */
  interface Builder<B> {
    /** Sets the key for this module. If unset, defaults to the modifier ID. */
    B key(@Nullable Identifier key);

    /** Sets the key for this module. If unset, defaults to the modifier ID. */
    default B key(IdAwareObject key) {
      return key(key.id());
    }
  }
}
