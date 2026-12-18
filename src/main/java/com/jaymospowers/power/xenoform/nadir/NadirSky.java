package com.jaymospowers.power.xenoform.nadir;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.clock.ServerClockManager;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Nadir's hold on the sky (Andy, 2026-12-18: "hand of god isnt a power, it should be part of nadir's move set"): the
 * Celestial Hold and Celestial Turn that were the Hand of God power's, on R with sneak or sprint (plain R is the Beacon).
 * Both act on the Overworld's clock through its {@link ServerClockManager}: the sun's and moon's places in the sky are
 * worked out from the clock's ticks, so pausing the clock stills them and setting its ticks moves them.
 * <ul>
 * <li>Sneak + R, Celestial Hold: the Overworld's clock stands still for {@link #HOLD_TICKS} ticks, for everyone (the sky
 * is one per world). One hold at a time, whoever made it; {@link #HOLD_COOLDOWN} ticks between a player's holds.</li>
 * <li>Sprint + R, Celestial Turn: the clock jumps, within the day it is in, to the time the sun stands the way you face;
 * {@link #TURN_COOLDOWN} ticks between turns.</li>
 * </ul>
 * Nothing here is saved, so a server stop never leaves the sky stuck; a hold ends early if its maker stops being Nadir
 * ({@link #end}).
 */
public final class NadirSky {
	static final int HOLD_TICKS = 100;
	static final int HOLD_COOLDOWN = 1200;
	static final int TURN_COOLDOWN = 600;
	static final long DAY_TICKS = 24000L;

	/** The hold under way: who made it and the ticks it has left; null when the sky runs. */
	private static @Nullable Hold active;
	/** Each player's next hold and next turn (game time). */
	private static final Map<UUID, long[]> COOLDOWNS = new HashMap<>();

	private record Hold(UUID by, int ticksLeft) {}

	private NadirSky() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(NadirSky::serverTick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			active = null;
			COOLDOWNS.clear();
		});
	}

	private static void serverTick(MinecraftServer server) {
		Hold h = active;
		if (h == null) {
			return;
		}
		if (h.ticksLeft() <= 1) {
			active = null;
			unpause(server);
			return;
		}
		active = new Hold(h.by(), h.ticksLeft() - 1);
	}

	/**
	 * Sneak + R: the sky held still. The message key (under {@code message.jaymospowers.xenoform.nadir.}) to show when it
	 * can't be, else null.
	 */
	public static @Nullable String hold(ServerPlayer player) {
		if (active != null) {
			return "sky_held";
		}
		long[] cd = cooldowns(player);
		long now = player.level().getGameTime();
		if (now < cd[0]) {
			return "sky_hold_wait";
		}
		MinecraftServer server = player.level().getServer();
		Holder<WorldClock> clock = clock(server);
		if (server == null || clock == null) {
			return "sky_none";
		}
		server.overworld().clockManager().setPaused(clock, true);
		active = new Hold(player.getUUID(), HOLD_TICKS);
		cd[0] = now + HOLD_COOLDOWN;
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMBIENT_UNDERWATER_ENTER, SoundSource.PLAYERS, 0.8F, 1.2F);
		return null;
	}

	/** Sprint + R: the sky turned to put the sun the way you face. The message key to show when it can't be, else null. */
	public static @Nullable String turn(ServerPlayer player) {
		long[] cd = cooldowns(player);
		long now = player.level().getGameTime();
		if (now < cd[1]) {
			return "sky_turn_wait";
		}
		MinecraftServer server = player.level().getServer();
		Holder<WorldClock> clock = clock(server);
		if (server == null || clock == null) {
			return "sky_none";
		}
		ServerClockManager clocks = server.overworld().clockManager();
		Vec3 look = player.getLookAngle();
		float bearing = (float)Math.toDegrees(Math.atan2(look.x, look.z));
		float sunAngle = Mth.positiveModulo(90.0F - bearing, 360.0F);
		long target = (long)(sunAngle / 360.0F * DAY_TICKS);
		long dayStart = clocks.getInstance(clock).totalTicks() / DAY_TICKS * DAY_TICKS;
		clocks.setTotalTicks(clock, dayStart + target);
		cd[1] = now + TURN_COOLDOWN;
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.6F, 0.8F);
		return null;
	}

	/** {@code player} is no longer Nadir: a hold of theirs ends now (their waits stay, so turning back can't skip them). */
	public static void end(ServerPlayer player) {
		Hold h = active;
		if (h != null && h.by().equals(player.getUUID())) {
			active = null;
			unpause(player.level().getServer());
		}
	}

	private static long[] cooldowns(ServerPlayer player) {
		return COOLDOWNS.computeIfAbsent(player.getUUID(), k -> new long[2]);
	}

	private static @Nullable Holder<WorldClock> clock(@Nullable MinecraftServer server) {
		if (server == null) {
			return null;
		}
		Registry<WorldClock> registry = server.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK);
		return registry.getAny().orElse(null);
	}

	private static void unpause(@Nullable MinecraftServer server) {
		Holder<WorldClock> clock = clock(server);
		if (server != null && clock != null) {
			ServerLevel overworld = server.overworld();
			overworld.clockManager().setPaused(clock, false);
		}
	}
}
