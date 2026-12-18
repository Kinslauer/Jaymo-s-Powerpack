package com.jaymospowers.combat;

import com.jaymospowers.core.LockOn;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The lunge and the spacing (Andy's KingdomCome: Combat - Continue pick a3, 2026-12-18: "each blow steps you up to 1.5
 * blocks toward the foe, and you can't walk closer than about 1.5 blocks", both as that mod has them). Locked on, a string
 * blow carries you toward the one locked over its first {@link #TICKS} ticks, up to {@link #DISTANCE} blocks at no more
 * than {@link #MAX_SPEED} a tick, and never closer than {@link #standOff} (about {@link #SPACING} blocks between you, more
 * for someone broad). The client holds you there too as you walk ({@code FightInputMixin}). It takes the place of the
 * steering keys' short step ({@code StringEngine#steerStep}) while locked.
 *
 * <p>Costs: one map lookup a server tick while anyone lunges (four ticks a blow), nothing otherwise.
 */
public final class BlowLunge {
	/** How far a blow carries you at most (blocks), over how many ticks, at most how fast (blocks a tick). */
	public static final double DISTANCE = 1.5;
	public static final int TICKS = 4;
	public static final double MAX_SPEED = 0.65;
	/** The space kept between you and the one locked (blocks, centre to centre, for someone your width). */
	public static final double SPACING = 1.5;
	/** No lunge at anyone further than this (blocks). */
	static final double FARTHEST = 6.0;

	private static final class Lunge {
		final LivingEntity target;
		int left = TICKS;

		Lunge(LivingEntity target) {
			this.target = target;
		}
	}

	private static final Map<UUID, Lunge> LUNGES = new HashMap<>();

	private BlowLunge() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(BlowLunge::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LUNGES.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LUNGES.clear());
	}

	/** How near {@code player} may come to {@code target}, centre to centre along the ground: {@link #SPACING}, more for someone broader. */
	public static double standOff(Player player, LivingEntity target) {
		return SPACING + Math.max(0.0, (target.getBbWidth() - player.getBbWidth()) / 2.0);
	}

	/** The way along the ground from {@code from} to {@code to}, and how far (as the vector's length). */
	public static Vec3 across(Player from, LivingEntity to) {
		return new Vec3(to.getX() - from.getX(), 0.0, to.getZ() - from.getZ());
	}

	/** ({@code StringEngine}) {@code player}'s string blow starts: locked on, it carries them in. True if locked (no steering step then). */
	public static boolean start(ServerPlayer player) {
		LivingEntity target = LockOn.target(player);
		if (target == null || !target.isAlive() || target.level() != player.level()) {
			return false;
		}
		if (player.isPassenger() || !player.onGround() || across(player, target).length() > FARTHEST) {
			return true;
		}
		LUNGES.put(player.getUUID(), new Lunge(target));
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (LUNGES.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<UUID, Lunge>> it = LUNGES.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Lunge> entry = it.next();
			Lunge lunge = entry.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || !player.isAlive() || !lunge.target.isAlive() || lunge.target.level() != player.level() || lunge.left-- <= 0) {
				it.remove();
				continue;
			}
			Vec3 way = across(player, lunge.target);
			double room = way.length() - standOff(player, lunge.target);
			double speed = Math.min(Math.min(DISTANCE / TICKS, MAX_SPEED), room);
			if (speed <= 0.01) {
				it.remove();
				continue;
			}
			Vec3 step = way.normalize().scale(speed);
			Vec3 now = player.getDeltaMovement();
			player.setDeltaMovement(step.x, now.y, step.z);
			player.syncVelocity = true;
		}
	}
}
