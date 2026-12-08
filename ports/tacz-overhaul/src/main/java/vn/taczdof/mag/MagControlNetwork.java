package vn.taczdof.mag;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public final class MagControlNetwork {
   public static void init() {
      PayloadTypeRegistry.serverboundPlay().register(Request.TYPE, Request.CODEC);
      ServerPlayNetworking.registerGlobalReceiver(Request.TYPE, (request, context) -> {
         if (request.slot() >= -2 && request.slot() < 36
               && request.gunSlot() >= 0 && request.gunSlot() < 9
               && request.rounds() >= 0 && request.rounds() <= 4096) {
            MagControls.request(context.player(), request.slot(), request.gunSlot(), request.gunHash(), request.rounds());
         }
      });
   }

   public record Request(int slot, int gunSlot, int gunHash, int rounds) implements CustomPacketPayload {
      public static final Type<Request> TYPE = new Type<>(Identifier.parse("taczoverhaul:magcontrol"));
      public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = CustomPacketPayload.codec(
         (request, buffer) -> {
            buffer.writeInt(request.slot());
            buffer.writeInt(request.gunSlot());
            buffer.writeInt(request.gunHash());
            buffer.writeInt(request.rounds());
         }, buffer -> new Request(buffer.readInt(), buffer.readInt(), buffer.readInt(), buffer.readInt()));

      @Override
      public Type<Request> type() { return TYPE; }
   }
}
