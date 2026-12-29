package com.jaymospowers.power.zfighter.farshore.town;

import com.jaymospowers.power.zfighter.farshore.ShoreTown;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.jaymospowers.power.zfighter.incursion.Blows;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;

/**
 * When it's Halfday that a world is falling on, you're on the one that's struck with everyone who lives there (Andy's pick: "sometimes
 * you're on the one that falls... its people ask you to help them push"). As it closes in they go to the three great lights they made out
 * of the Works' leavings and throw them at it: each one with somebody at it pushes the falling world back a little, all the time. Stand
 * at one yourself and it throws five times as hard. What's sent down comes for them, and a light with nobody at it is dark.
 */
public final class ShoreThrowers {
	// ---- tuning ----
	/** How often each throws (ticks). */
	private static final int EVERY = 20;
	/** What a throw pushes ({@code Blows.PUSH} is the whole of it) with one of them at it, and with a player there as well or instead. */
	private static final float THROW = 0.2F, HELPED = 5.0F;
	/** How near it somebody has to stand (blocks). */
	private static final double AT = 4.2;
	/** How far up its light is drawn (blocks). */
	private static final int LIGHT = 60;

	private ShoreThrowers() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ShoreThrowers::tick);
	}

	/** Whether they've gone to the lights. */
	static boolean called(ServerLevel level) {
		return falling(level.getServer()).closing();
	}

	private static Incursion.State falling(MinecraftServer server) {
		return Incursion.state(server, ShoreWorld.HALFDAY.dest());
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		ServerLevel level = now % EVERY == 0 ? server.getLevel(ShoreWorld.HALFDAY.level()) : null;
		if (level == null || level.players().isEmpty() || !called(level)) {
			return;
		}
		Vec3 way = Incursion.sky(falling(server));
		List<ShoreFolk.Who> theirs = List.of(ShoreFolk.Who.THROWS_ORR, ShoreFolk.Who.THROWS_VETH, ShoreFolk.Who.THROWS_SARN);
		for (int i = 0; i < ShoreTown.THROWERS.size(); i++) {
			BlockPos mouth = ShoreTown.THROWERS.get(i);
			if (!level.isLoaded(mouth)) {
				continue;
			}
			Vec3 foot = new Vec3(mouth.getX() + 0.5, ShoreTown.Y + 1.0, mouth.getZ() + 0.5);
			PathfinderMob mob = ShoreFolk.about(theirs.get(i));
			boolean one = mob != null && mob.isAlive() && mob.position().distanceTo(foot) < AT;
			ServerPlayer by = null;
			for (ServerPlayer player : level.players()) {
				if (player.isAlive() && !player.isSpectator() && player.position().distanceTo(foot) < AT) {
					by = player;
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.shore.throwing"));
				}
			}
			if (!one && by == null) {
				continue;
			}
			Vec3 from = Vec3.atCenterOf(mouth);
			for (int n = 2; n < LIGHT; n += 2) {
				Vec3 p = from.add(way.scale(n));
				level.sendParticles(ParticleTypes.END_ROD, true, false, p.x, p.y, p.z, 1, 0.12, 0.12, 0.12, 0.0);
			}
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, from.x, from.y + 0.6, from.z, 12, 0.4, 0.3, 0.4, 0.1);
			if (now % (EVERY * 3) == 0) {
				level.playSound(null, mouth, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 1.6F, 0.5F + i * 0.12F);
			}
			if (by != null) {
				Blows.pushThrown(level, by, THROW * HELPED * (one ? 1.0F : 0.8F));
			} else {
				Blows.lend(server, ShoreWorld.HALFDAY.dest(), THROW);
			}
			if (!falling(server).on()) {
				return;
			}
		}
	}
}
