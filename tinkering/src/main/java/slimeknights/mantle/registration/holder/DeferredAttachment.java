package slimeknights.mantle.registration.holder;

import com.jaymostinkering.neo.attachment.AttachmentType;
import net.minecraft.resources.Identifier;

import java.util.function.Supplier;

/** Holds an attachment type made by {@link slimeknights.mantle.registration.deferred.AttachmentTypeDeferredRegister} */
public class DeferredAttachment<T> implements Supplier<AttachmentType<T>> {
  private final Identifier id;
  private final AttachmentType<T> type;

  public DeferredAttachment(Identifier id, AttachmentType<T> type) {
    this.id = id;
    this.type = type;
  }

  @Override
  public AttachmentType<T> get() {
    return type;
  }

  /** Same as {@link #get()} */
  public AttachmentType<T> value() {
    return type;
  }

  public Identifier getId() {
    return id;
  }
}
