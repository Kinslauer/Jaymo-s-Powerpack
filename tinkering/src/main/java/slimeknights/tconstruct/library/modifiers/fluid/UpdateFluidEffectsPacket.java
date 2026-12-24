package slimeknights.tconstruct.library.modifiers.fluid;

import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import com.jaymostinkering.neo.network.handling.IPayloadContext;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.network.ISimplePacket;
import slimeknights.tconstruct.TConstruct;

import java.util.ArrayList;
import java.util.List;

/** Packet to sync fluid predicates to the client */
@Internal
public record UpdateFluidEffectsPacket(List<FluidEffects.Entry> fluids) implements ISimplePacket {
  public static final Type<UpdateFluidEffectsPacket> TYPE = new Type<>(TConstruct.getResource("update_fluid_effects"));
  public static final StreamCodec<RegistryFriendlyByteBuf,UpdateFluidEffectsPacket> CODEC = new StreamCodec<>() {
    @Override
    public UpdateFluidEffectsPacket decode(RegistryFriendlyByteBuf buffer) {
      int size = buffer.readVarInt();
      List<FluidEffects.Entry> entries = new ArrayList<>(size);
      RegistryAccess registries = buffer.registryAccess();
      for (int i = 0; i < size; i++) {
        Identifier key = buffer.readResourceLocation();
        try {
          FluidEffects effects = FluidEffects.LOADABLE.decode(buffer, FluidEffectManager.contextBuilder(registries, key).build());
          entries.add(new FluidEffects.Entry(key, effects));
        } catch (RuntimeException e) {
          // put exception in the log with a bit more info
          TConstruct.LOG.error("Failed to decode fluid effects with ID {}", key, e);
          throw e;
        }
      }
      return new UpdateFluidEffectsPacket(List.copyOf(entries));
    }

    @Override
    public void encode(RegistryFriendlyByteBuf buffer, UpdateFluidEffectsPacket packet) {
      buffer.writeVarInt(packet.fluids.size());
      for (FluidEffects.Entry entry : packet.fluids) {
        Identifier key = entry.name();
        buffer.writeResourceLocation(key);
        try {
          FluidEffects.LOADABLE.encode(buffer, entry.effects());
        } catch (RuntimeException e) {
          TConstruct.LOG.error("Failed to encode fluid effects with ID {}", key, e);
          throw e;
        }
      }
    }
  };

  @Override
  public Type<UpdateFluidEffectsPacket> type() {
    return TYPE;
  }

  @Override
  public void handle(IPayloadContext context) {
    FluidEffectManager.INSTANCE.updateFromServer(fluids);
  }
}
