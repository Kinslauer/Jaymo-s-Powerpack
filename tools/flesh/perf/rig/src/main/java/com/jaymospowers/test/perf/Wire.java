package com.jaymospowers.test.perf;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.server.level.ServerPlayer;

/** Test-only: what the server sends one player, counted by kind and by the bytes each packet takes on the wire (before the game's own squeezing). */
public final class Wire extends ChannelOutboundHandlerAdapter {
	private final ProtocolInfo<ClientGamePacketListener> protocol;
	/** A player with nobody behind it: nothing goes any further, and it says it's still there. */
	private final boolean nobody;
	public ServerPlayer player;
	public volatile boolean counting;
	/** By kind: how many, and their bytes. */
	public final Map<String, long[]> sent = new TreeMap<>();

	public Wire(final RegistryAccess registries, final boolean nobody) {
		this.protocol = GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(registries));
		this.nobody = nobody;
	}

	@Override
	public void write(final ChannelHandlerContext context, final Object message, final ChannelPromise promise) throws Exception {
		if (this.counting && message instanceof Packet<?> packet) {
			this.count(packet);
		}
		if (!this.nobody) {
			super.write(context, message, promise);
			return;
		}
		if (message instanceof ClientboundKeepAlivePacket alive && this.player != null) {
			this.player.connection.handleKeepAlive(new ServerboundKeepAlivePacket(alive.getId()));
		}
		promise.setSuccess();
	}

	@SuppressWarnings("unchecked")
	private void count(final Packet<?> packet) {
		if (packet instanceof BundlePacket<?> bundle) {
			for (Packet<?> each : bundle.subPackets()) {
				this.count(each);
			}
			return;
		}
		final String kind = packet instanceof ClientboundCustomPayloadPacket custom ? custom.payload().type().id().toString() : packet.type().id().toString();
		final ByteBuf bytes = Unpooled.buffer();
		try {
			this.protocol.codec().encode(bytes, (Packet<? super ClientGamePacketListener>) packet);
		} finally {
			synchronized (this.sent) {
				final long[] sum = this.sent.computeIfAbsent(kind, k -> new long[2]);
				sum[0]++;
				sum[1] += bytes.readableBytes();
			}
			bytes.release();
		}
	}

	public Map<String, long[]> take() {
		synchronized (this.sent) {
			final Map<String, long[]> all = new TreeMap<>(this.sent);
			this.sent.clear();
			return all;
		}
	}
}
