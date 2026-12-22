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
 * <p>
 * Or a mob too big to move (an iron golem, a warden, a happy ghast): {@code entity} is its number (-1: a
 * block), and the strand hangs from wherever the mob is now; {@code point} and {@code block} are where it was grabbed.
 */
public record GrappleHold(Vec3 point, BlockPos block, Direction face, long start, int entity) {
	public static final StreamCodec<ByteBuf, GrappleHold> STREAM_CODEC = StreamCodec.composite(
		Vec3.STREAM_CODEC, GrappleHold::point,
		BlockPos.STREAM_CODEC, GrappleHold::block,
		Direction.STREAM_CODEC, GrappleHold::face,
		ByteBufCodecs.VAR_LONG, GrappleHold::start,
		ByteBufCodecs.VAR_INT, GrappleHold::entity,
		GrappleHold::new
	);

	/** A hold on a block. */
	public GrappleHold(final Vec3 point, final BlockPos block, final Direction face, final long start) {
		this(point, block, face, start, -1);
	}

	/** Has it hold of a mob (not a block)? */
	public boolean onMob() {
		return this.entity >= 0;
	}
}
