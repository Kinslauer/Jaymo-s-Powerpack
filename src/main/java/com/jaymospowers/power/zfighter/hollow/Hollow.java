package com.jaymospowers.power.zfighter.hollow;

import com.jaymospowers.core.Solar;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.web.ReefWorld;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.dimmet.Dimmet;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Hollow (Andy's picks, 2026-12-29): the black hole out past the last of our orbits is a way through. Fly into it and you come out
 * of another like it, in a galaxy with no star, where there's nothing but the Black Reef ({@link #REEF}, {@link ReefWorld}), which ate
 * the one it had. The hole on that side brings you home. It keeps out whoever the Reef doesn't know: only somebody who was there when a
 * hive's red one was beaten ({@link ReefWorld#charted}) goes through, and it throws anyone else back.
 * <p>
 * Like the Far Shore ({@code farshore.FarShore}), the Reef's galaxy lies in the same deep space as ours, much too far out to fly to.
 */
public final class Hollow {
	// ---- tuning ----
	/** The Reef's middle, and how big it is (blocks). Its galaxy is all that lies past {@link #EDGE} that way. */
	public static final Vec3 REEF = new Vec3(0.0, 0.0, 120000.0);
	public static final double REEF_RADIUS = 900.0;
	private static final double EDGE = 60000.0;
	/** There's no sun there: this is where one is said to be, so far off that nothing is lit, warmed or burnt by it. */
	public static final Vec3 NO_SUN = REEF.add(0.0, 4.0E6, 0.0);
	/** How far under the way the worlds go round it hangs (blocks). */
	private static final double UNDER = 160.0;
	/** The Hollow itself, where the star map has it, and the other end of it, off to one side of the Reef. */
	public static final Vec3 NEAR = near(), FAR = REEF.add(-2600.0, 160.0, 0.0);
	/** How near its middle takes you through, and how far off it is felt (blocks). */
	public static final double MOUTH = 70.0, PULL = 320.0;
	/** How hard it draws at the edge of that and close in (blocks a tick, a tick): never harder than anything that flies can fly against. */
	private static final double PULL_FAR = 0.004, PULL_NEAR = 0.05;
	/** How far past the other end's middle you come out, and how fast at the least (blocks, blocks a tick): clear of its pull. */
	private static final double OUT = PULL + 20.0, SLOWEST = 1.2;
	/** The other end is made ready with somebody this near one. */
	private static final double READY = 420.0;
	private static final int READY_EVERY = 20;
	private static final int RED = 0xFF3A22, PALE = 0xBFD8FF;

	private Hollow() {
	}

	private static Vec3 near() {
		double[] p = Solar.mapPlace(Solar.HOLLOW, 0L);
		return new Vec3(p[0] * Solar.SCALE, -UNDER, p[1] * Solar.SCALE);
	}

	/** Whether {@code at} (in deep space) is in the Reef's galaxy. */
	public static boolean over(Vec3 at) {
		return at.z > EDGE;
	}

	/** Whether {@code entity} is there: out in its dark, on the Reef, or on Dimmet. */
	public static boolean there(net.minecraft.world.entity.Entity entity) {
		return ReefWorld.is(entity.level()) || Dimmet.is(entity.level()) || entity.level().dimension() == SpaceFlight.DEEP_SPACE && over(entity.position());
	}

	/** The end of it on {@code at}'s side. */
	public static Vec3 end(Vec3 at) {
		return over(at) ? FAR : NEAR;
	}

	/** Whether it lets {@code player}, at {@code at}, through: one the Reef knows, and always on the way home. */
	public static boolean lets(ServerPlayer player, Vec3 at) {
		return player.isCreative() || over(at) || ReefWorld.charted(player);
	}

	/** Whether something at {@code at} is in it. */
	public static boolean in(Vec3 at) {
		return at.distanceToSqr(end(at)) < MOUTH * MOUTH;
	}

	/** Where something at {@code at}, going {@code motion}, comes out: past the other end, the same way on, or null when it isn't in it. Into the Reef's dark it's toward the Reef. */
	public static @Nullable Vec3 through(Vec3 at, Vec3 motion) {
		if (!in(at)) {
			return null;
		}
		return over(at) ? NEAR.add(onward(at, motion).normalize().scale(OUT)) : FAR.add(onward(at, motion).normalize().scale(OUT));
	}

	/** How it goes on from there: facing what there is to see, and never so slowly that it's drawn back in. */
	public static Vec3 onward(Vec3 at, Vec3 motion) {
		Vec3 way = over(at) ? SpaceFlight.homeCentre().subtract(NEAR) : REEF.subtract(FAR);
		return way.normalize().scale(Math.max(SLOWEST, motion.length()));
	}

	/** How it draws something at {@code at} (blocks a tick, a tick). */
	public static Vec3 pull(Vec3 at) {
		Vec3 to = end(at).subtract(at);
		double far = to.length();
		if (far >= PULL || far < 1.0) {
			return Vec3.ZERO;
		}
		double share = 1.0 - far / PULL;
		return to.scale((PULL_FAR + (PULL_NEAR - PULL_FAR) * share * share) / far);
	}

	/** The far end's chunks made ready for somebody nearing this one, now and then. */
	public static void ready(ServerLevel space, Vec3 at, int now) {
		if (now % READY_EVERY == 0 && at.distanceToSqr(end(at)) < READY * READY) {
			Vec3 out = over(at) ? NEAR.add(onward(at, Vec3.ZERO).normalize().scale(OUT)) : FAR.add(onward(at, Vec3.ZERO).normalize().scale(OUT));
			space.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, ChunkPos.containing(BlockPos.containing(out)), 3);
		}
	}

	/** What somebody it won't have is told. */
	public static Component refused() {
		return Component.translatable("message.jaymospowers.hollow.refused");
	}

	/** {@code player} has gone through and is at {@code at}: the sound of it, a ring of light, and where they are now. */
	public static void came(ServerPlayer player, Vec3 at) {
		ServerLevel space = player.level();
		boolean over = over(at);
		space.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.AMBIENT, 1.2F, 0.35F);
		space.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 2.0F, 0.5F);
		MagicFx.ring(space, at, at.subtract(end(at)).normalize(), 14.0F, over ? RED : PALE, 24);
		player.sendOverlayMessage(Component.translatable(over ? "message.jaymospowers.hollow.there" : "message.jaymospowers.hollow.back")
			.withStyle(over ? ChatFormatting.DARK_RED : ChatFormatting.AQUA));
	}
}
