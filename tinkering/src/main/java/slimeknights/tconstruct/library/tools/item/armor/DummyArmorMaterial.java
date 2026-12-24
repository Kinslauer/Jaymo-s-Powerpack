package slimeknights.tconstruct.library.tools.item.armor;

import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Holder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.equipment.ArmorType;
import slimeknights.mantle.registration.object.IdAwareObject;

/** Armour material for tinker armour: just a name and an equip sound, as the stats come from the tool definition */
@RequiredArgsConstructor
@Getter
public class DummyArmorMaterial implements IdAwareObject {
  private final Identifier id;
  private final SoundEvent equipSound;

  @Override
  public Identifier id() {
    return id;
  }

  public String getName() {
    return id.toString();
  }

  /** The equippable component for armour of this material in the given slot. No asset is set, tinker armour draws its own model. */
  public Equippable equippable(ArmorType type) {
    Holder<SoundEvent> sound = BuiltInRegistries.SOUND_EVENT.wrapAsHolder(equipSound);
    return Equippable.builder(type.getSlot()).setEquipSound(sound).build();
  }
}
