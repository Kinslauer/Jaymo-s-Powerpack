package slimeknights.mantle.registration.deferred;

import com.jaymostinkering.neo.attachment.AttachmentType;
import net.minecraft.resources.Identifier;
import slimeknights.mantle.registration.holder.DeferredAttachment;

import java.util.function.Supplier;

/**
 * Makes attachment types under a namespace. Fabric's attachments are not a registry, so each type is created as it is
 * declared; {@link #register(Object)} is kept so callers read the same as the other registers.
 */
public class AttachmentTypeDeferredRegister {
  private final String namespace;

  public AttachmentTypeDeferredRegister(String namespace) {
    this.namespace = namespace;
  }

  /** Nothing to queue; types exist as soon as they are declared */
  public void register(Object bus) {}

  /** Makes an attachment type from the builder */
  public <T> DeferredAttachment<T> registerType(String name, Supplier<AttachmentType.Builder<T>> supplier) {
    Identifier id = Identifier.fromNamespaceAndPath(namespace, name);
    return new DeferredAttachment<>(id, supplier.get().build().bind(id));
  }
}
