package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.compat.Stacked;
import com.jaymospowers.power.zfighter.incursion.Upfall.Pull;
import com.jaymospowers.power.zfighter.incursion.Upfall.Stage;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Two worlds, two pulls, and a line between them (Andy: "gravity reversing to enter the approaching planet to beat it back once it
 * is close enough"). From {@link Stage#FOLK} on there's a height over the world being fallen on where the other one's pull wins.
 * <ul>
 * <li>It hangs high up at first and comes down as the other world does, to a little over the hills as they touch.</li>
 * <li>Get over it, by a tower, a hill or whatever carries you, and you fall up ({@link Footing} turns your weight over).
 * Holding on works there as it does in a surge.</li>
 * <li>{@link #GOES} blocks past it you're in the other world's air, coming down softly over its city ({@link Landing}), and a
 * Patrol pod there brings you back ({@link Lifts}).</li>
 * </ul>
 * Whoever can fly or keeps their own weight isn't taken: they have their own way up.
 */
final class Crossing {
	// ---- tuning ----
	/** How high over the sea the line is as it first shows and as the worlds touch (blocks). */
	static final double HIGH = 200.0, LOW = 45.0;
	/** This far over it you've gone across, or this near the top of the world's own sky (blocks). */
	private static final double GOES = 64.0, TOP = 6.0;
	/** The weight you have over it, turned upward (of your own). */
	static final double TURNED = 0.55;
	/** The motes along it: how often (ticks), how many, how far round you and how near its height you must be (blocks). */
	private static final int MOTES_EVERY = 4, MOTES = 14;
	private static final double ROUND = 18.0, SEEN = 40.0;

	private Crossing() {
	}

	/** How high the line is over the sea with the other world this {@code near} (0-1). */
	static double over(float near) {
		return Mth.lerp(Mth.clamp((near - Stage.FOLK.from()) / (1.0 - Stage.FOLK.from()), 0.0, 1.0), HIGH, LOW);
	}

	/** The line's height in {@code level}; higher than anything while there's none. */
	static double line(ServerLevel level, Pull pull) {
		return pull.has(Stage.FOLK) && pull.left() >= 1.0F ? Math.min(Stacked.seaLevel(level) + over(pull.near()), top(level) - TOP * 2.0) : Double.MAX_VALUE;
	}

	/** Where the sky the pull reaches ends. */
	private static double top(ServerLevel level) {
		return level.dimension() == Level.OVERWORLD ? Stacked.maxY(level.getServer(), Level.OVERWORLD) : level.getMaxY();
	}

	/** Every tick: whoever has fallen far enough up is across, and the line is seen by anyone near it. {@code turned}: whose weight is turned over. */
	static void tick(MinecraftServer server, Predicate<ServerPlayer> turned) {
		for (Incursion.State state : Incursion.all(server)) {
			ServerLevel level = Incursion.level(server, state.target());
			if (level != null) {
				tick(server, level, turned);
			}
		}
	}

	private static void tick(MinecraftServer server, ServerLevel level, Predicate<ServerPlayer> turned) {
		Pull pull = Upfall.on(level);
		if (pull == null || !pull.has(Stage.FOLK)) {
			return;
		}
		double line = line(level, pull);
		for (ServerPlayer player : List.copyOf(level.players())) {
			double past = player.getY() - line;
			if (player.isSpectator() || !Upfall.reaches(level, player.getY())) {
				continue;
			}
			if ((past > GOES || past > 0.0 && player.getY() > top(level) - TOP) && turned.test(player)) {
				Lifts.across(player);
			} else if (Math.abs(past) < SEEN && server.getTickCount() % MOTES_EVERY == 0) {
				motes(level, player, line);
			}
		}
	}

	/** A thin sheet of light at the line, drops hanging in it that can't tell which way is down. */
	private static void motes(ServerLevel level, ServerPlayer player, double line) {
		level.sendParticles(player, ParticleTypes.END_ROD, true, false, player.getX(), line, player.getZ(), MOTES, ROUND * 0.6, 0.15, ROUND * 0.6, 0.004);
		level.sendParticles(player, Upfall.DROP, true, false, player.getX(), line - 3.0, player.getZ(), MOTES / 2, ROUND * 0.5, 2.0, ROUND * 0.5, 0.0);
	}

	/** Their weight has just turned over. */
	static void turns(ServerPlayer player) {
		Vec3 at = player.position();
		player.level().playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_INHALE, SoundSource.AMBIENT, 1.6F, 0.5F);
	}
}
