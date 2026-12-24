package slimeknights.tconstruct.library.json.variable.power;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import com.jaymostinkering.neo.attachment.AttachmentType;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.data.loadable.primitive.FloatLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.json.AttachmentTypeLoadable;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.function.Supplier;

/** Variable that fetches a number from a projectile data attachment */
public record AttachmentPowerVariable(Optional<AttachmentType<?>> attachment, float fallback) implements PowerVariable {
  public static final RecordLoadable<AttachmentPowerVariable> LOADER = RecordLoadable.create(
    AttachmentTypeLoadable.OPTIONAL.requiredField("attachment", AttachmentPowerVariable::attachment),
    FloatLoadable.ANY.requiredField("fallback", AttachmentPowerVariable::fallback),
    AttachmentPowerVariable::new);

  /** @apiNote use {@link #AttachmentPowerVariable(AttachmentType,float)} */
  @Internal
  public AttachmentPowerVariable {}

  public AttachmentPowerVariable(AttachmentType<?> attachment, float fallback) {
    this(Optional.of(attachment), fallback);
  }

  public AttachmentPowerVariable(Supplier<? extends AttachmentType<?>> attachment, float fallback) {
    this(attachment.get(), fallback);
  }

  @Override
  public float getValue(ModifierEntries modifiers, ModifierEntry modifier, @Nullable Projectile projectile, @Nullable EntityHitResult hit, @Nullable LivingEntity attacker, @Nullable LivingEntity target) {
    if (projectile != null && attachment.isPresent()) {
      Object value = attachment.get().getData(projectile);
      if (value instanceof Number number) {
        return number.floatValue();
      }
    }
    return fallback;
  }

  @Override
  public RecordLoadable<AttachmentPowerVariable> getLoader() {
    return LOADER;
  }

}
