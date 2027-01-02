package com.jaymospowers.power.darktide;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The Maelstrom's dome as water (Andy's pick, 2027-01-01: "It counts as water: you swim fast, they swim slowly and run out of
 * breath"). No block is placed: whoever's body is in the ball is told it's in water, as deep as the ball's skin is above them
 * ({@code DarktideWaterFluidMixin}), and the game does the rest on both sides, swimming, breath, splashes, what floats and what
 * burns out. Each ball is kept on its caster ({@link #BALL}, synced to everyone who sees them); each side keeps its own list.
 */
public final class DarktideWater {
	/** How far below its middle the water still counts, so a cave under the dome stays dry (blocks, from the feet). */
	static final double FOOT = 2.5;

	/** One dome: its middle, how far its skin is once it's swelled up, and when it was called. */
	public record Ball(Vec3 center, float radius, long start) {
		static final StreamCodec<ByteBuf, Ball> STREAM_CODEC = StreamCodec.composite(Vec3.STREAM_CODEC, Ball::center, ByteBufCodecs.FLOAT, Ball::radius,
			ByteBufCodecs.VAR_LONG, Ball::start, Ball::new);

		double radius(long now) {
			double left = 1.0 - Math.clamp((now - this.start + 1) / (double) DarktideMaelstrom.SWELL_TICKS, 0.0, 1.0);
			return this.radius * (1.0 - left * left);
		}
	}

	private record In(ResourceKey<Level> dimension, Ball ball) {
	}

	public static final AttachmentType<Ball> BALL = AttachmentRegistry.create(JaymosPowers.id("darktide_dome"),
		builder -> builder.syncWith(Ball.STREAM_CODEC, AttachmentSyncPredicate.all()));

	private static volatile List<In> server = List.of(), client = List.of();

	private DarktideWater() {
	}

	/** This side's domes, read off the players in {@code levels} who have one. */
	public static void gather(Iterable<? extends Level> levels, boolean clientSide) {
		List<In> found = new ArrayList<>();
		for (Level level : levels) {
			for (Player player : level.players()) {
				Ball ball = player.getAttached(BALL);
				if (ball != null) {
					found.add(new In(level.dimension(), ball));
				}
			}
		}
		if (clientSide) {
			client = List.copyOf(found);
		} else {
			server = List.copyOf(found);
		}
	}

	static void clear() {
		server = List.of();
	}

	/** How deep under a dome's skin this point is (blocks), or -1 if it's in none. Costs nothing while no dome stands. */
	public static double depth(Level level, double x, double y, double z) {
		List<In> balls = level.isClientSide() ? client : server;
		if (balls.isEmpty()) {
			return -1.0;
		}
		double deep = -1.0;
		for (In in : balls) {
			if (in.dimension != level.dimension()) {
				continue;
			}
			Vec3 c = in.ball.center;
			double r = in.ball.radius(level.getGameTime()), dx = x - c.x, dz = z - c.z, up = r * r - dx * dx - dz * dz;
			if (up > 0.0 && y >= c.y - FOOT) {
				deep = Math.max(deep, c.y + Math.sqrt(up) - y);
			}
		}
		return deep;
	}

	public static boolean in(Level level, Vec3 at) {
		return depth(level, at.x, at.y, at.z) > 0.0;
	}

	/** Whether {@code entity}'s eyes are under. */
	public static boolean under(Entity entity) {
		return depth(entity.level(), entity.getX(), entity.getEyeY(), entity.getZ()) > 0.0;
	}
}
