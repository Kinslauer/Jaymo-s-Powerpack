package slimeknights.tconstruct.tables.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import com.jaymostinkering.neo.network.handling.IPayloadContext;
import slimeknights.mantle.network.ISimplePacket;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerClientHooks;

/** Packet sent to update the screen on a table. */
public enum UpdateStationScreenPacket implements ISimplePacket {
  INSTANCE;

  public static final Type<UpdateStationScreenPacket> TYPE = new Type<>(TConstruct.getResource("update_station_screen"));
  public static final StreamCodec<ByteBuf,UpdateStationScreenPacket> CODEC = StreamCodec.unit(INSTANCE);

  @Override
  public Type<UpdateStationScreenPacket> type() {
    return TYPE;
  }

  @Override
  public void handle(IPayloadContext context) {
    TinkerClientHooks.client().updateStationScreen();
  }

  /** Helper to update the screen client side. Only call if on the client side. */
  public static void updateScreen() {
    TinkerClientHooks.client().updateStationScreen();
  }
}
