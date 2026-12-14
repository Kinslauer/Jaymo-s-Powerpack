package com.jaymoskitchen.blood;

import com.jaymoskitchen.JaymosKitchen;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server to client: {@code count} drops of {@code color} blood (RGB) thrown from {@code x, y, z}, scattered over a box
 * {@code sx, sy, sz} each way, flying along {@code ax, ay, az} (blocks a tick; zero to fly every way) give or take
 * {@code speed}. The client flies them, and they stain whatever they land on ({@code client.splat.Drops}).
 */
public record Splat(double x, double y, double z, float sx, float sy, float sz, float ax, float ay, float az, float speed, int count, int color)
	implements CustomPacketPayload {
	public static final Type<Splat> TYPE = new Type<>(JaymosKitchen.id("blood_splat"));
	public static final StreamCodec<RegistryFriendlyByteBuf, Splat> CODEC = CustomPacketPayload.codec(
		(p, buf) -> {
			buf.writeDouble(p.x);
			buf.writeDouble(p.y);
			buf.writeDouble(p.z);
			buf.writeFloat(p.sx);
			buf.writeFloat(p.sy);
			buf.writeFloat(p.sz);
			buf.writeFloat(p.ax);
			buf.writeFloat(p.ay);
			buf.writeFloat(p.az);
			buf.writeFloat(p.speed);
			buf.writeVarInt(p.count);
			buf.writeInt(p.color);
		},
		buf -> new Splat(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
			buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readInt()));

	@Override
	public Type<Splat> type() {
		return TYPE;
	}
}
