package com.jaymospowers.power.nanite.form;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;

/**
 * Where a grapple arm has hold: the exact spot on the block it grabbed, that block, the face it grabbed
 * (pointing back out toward where you were), and when it was fired (the world's clock, in ticks), so every
 * game shows the arm shooting out at the same moment.
 */
public record GrappleHold(Vec3 point, BlockPos block, Direction face, long start) {
	public static final StreamCodec<ByteBuf, GrappleHold> STREAM_CODEC = StreamCodec.composite(
		Vec3.STREAM_CODEC, GrappleHold::point,
		BlockPos.STREAM_CODEC, GrappleHold::block,
		Direction.STREAM_CODEC, GrappleHold::face,
		ByteBufCodecs.VAR_LONG, GrappleHold::start,
		GrappleHold::new
	);
}
