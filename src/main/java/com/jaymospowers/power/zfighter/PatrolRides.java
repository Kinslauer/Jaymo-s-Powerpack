package com.jaymospowers.power.zfighter;

import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.arsenal.ArsenalStanding;
import com.jaymospowers.power.zfighter.farwatch.hold.FarwatchHold;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPlan;
import com.jaymospowers.power.zfighter.others.WayOut;
import com.jaymospowers.power.zfighter.others.WorldDoors;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A lift in one of the Patrol's pods, for one of theirs: down from the Farwatch's rock to where they last stood on the Overworld ({@link #down}),
 * asked for at the duty desk; and up to the rock from wherever they are under a sky ({@link #up}), by crouching with their warrant card. (Andy's pick,
 * 2026-12-29: "pods between worlds".)
 */
public final class PatrolRides {
	// ---- tuning ----
	/** How long the land below may take to be there, how long a pod is waited for, how long it climbs before it's out of sight, and how often one comes (ticks). */
	private static final int LATEST = 1200, WAITS = 1200, CLIMBS = 70, AGAIN = 1200;
	/** How far from the pod they may be when it's down for them (blocks), and how many places are looked at for it. */
	private static final double NEAR = 24.0;
	private static final int LOOKS = 24;

	/** One going on: which way, where to, since when; and the pod, once they're in it. */
	private static final class Ride {
		final boolean up;
		final @Nullable ResourceKey<Level> to;
		final @Nullable Vec3 want;
		final @Nullable Runnable landed;
		int began;
		@Nullable PodEntity pod;

		Ride(boolean up, @Nullable ResourceKey<Level> to, @Nullable Vec3 want, @Nullable Runnable landed, int began) {
			this.up = up;
			this.to = to;
			this.want = want;
			this.landed = landed;
			this.began = began;
		}
	}

	private static final Map<UUID, Ride> RIDES = new HashMap<>();
	private static final Map<UUID, Integer> LAST = new HashMap<>();

	private PatrolRides() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(PatrolRides::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RIDES.clear();
			LAST.clear();
		});
	}

	/** Whether {@code player} is on one, or waiting for it. */
	public static boolean riding(ServerPlayer player) {
		return RIDES.containsKey(player.getUUID());
	}

	/** {@code player} is run down to where they last stood on the Overworld. */
	static void down(ServerPlayer player) {
		down(player, WorldDoors.stood(player, Level.OVERWORLD), null);
	}

	/** {@code player} is run down to the Overworld by {@code want}; {@code landed}, if any, is done once they've stepped out. */
	public static void down(ServerPlayer player, Vec3 want, @Nullable Runnable landed) {
		if (!riding(player)) {
			RIDES.put(player.getUUID(), new Ride(false, Level.OVERWORLD, want, landed, player.level().getServer().getTickCount()));
			say(player, "warms");
		}
	}

	/** {@code player} holds up their card: a pod comes down for them, and takes them to the rock. */
	static void up(ServerPlayer player) {
		int now = player.level().getServer().getTickCount();
		if (riding(player) || player.level().dimension() == SpaceFlight.DEEP_SPACE || FarwatchHold.inside(player)) {
			return;
		}
		if (now - LAST.getOrDefault(player.getUUID(), -AGAIN) < AGAIN) {
			say(player, "wait");
			return;
		}
		BlockPos ground = null;
		for (int i = 0; i < LOOKS && ground == null && player.level().canSeeSky(player.blockPosition().above()); i++) {
			double a = player.getRandom().nextDouble() * Math.PI * 2.0, r = 6.0 + player.getRandom().nextDouble() * 8.0;
			ground = ZFighterSpace.surface(player.level(), Mth.floor(player.getX() + Math.cos(a) * r), Mth.floor(player.getZ() + Math.sin(a) * r));
			if (ground != null && Math.abs(ground.getY() - player.getY()) > 6.0) {
				ground = null;
			}
		}
		if (ground == null) {
			say(player, "no_room");
			return;
		}
		Ride ride = new Ride(true, null, null, null, now);
		RIDES.put(player.getUUID(), ride);
		LAST.put(player.getUUID(), now);
		say(player, "coming");
		ServerLevel level = player.level();
		ZFighterPatrol.dropPod(level, ground, pod -> {
			if (RIDES.get(player.getUUID()) == ride && player.isAlive() && player.level() == level && player.distanceTo(pod) < NEAR) {
				ride.pod = pod;
				ride.began = level.getServer().getTickCount();
				player.startRiding(pod, true, true);
				// (the hold's bay is there by the time they are)
				FarwatchHold.ready(level.getServer(), HoldPlan.door());
			} else {
				RIDES.remove(player.getUUID(), ride);
			}
			ZFighterPatrol.takeOff(level, pod);
		});
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		for (Map.Entry<UUID, Ride> one : List.copyOf(RIDES.entrySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(one.getKey());
			Ride ride = one.getValue();
			boolean goes = player != null && player.isAlive() && !player.isSpectator() && (ride.up ? climbs(player, ride, now) : falls(player, ride, now));
			if (!goes) {
				RIDES.remove(one.getKey(), ride);
			}
		}
	}

	/** Up: once the pod's out of sight, they're in the hold's bay. False when it's over. */
	private static boolean climbs(ServerPlayer player, Ride ride, int now) {
		if (ride.pod == null) {
			return now - ride.began < WAITS;
		}
		if (player.getVehicle() != ride.pod) {
			// (they jumped)
			return false;
		}
		if (now - ride.began < CLIMBS) {
			return true;
		}
		player.stopRiding();
		if (FarwatchHold.put(player, HoldPlan.door())) {
			player.setDeltaMovement(Vec3.ZERO);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.NEUTRAL, 1.0F, 0.6F);
		}
		return false;
	}

	/** Down: the land's fetched, then they come down onto it in a pod. False when it's over. */
	private static boolean falls(ServerPlayer player, Ride ride, int now) {
		if (ride.pod != null) {
			// (its landing sees them out; if they've left it, that's that)
			return player.getVehicle() == ride.pod && now - ride.began < WAITS;
		}
		MinecraftServer server = player.level().getServer();
		ServerLevel level = Stacked.level(server, ride.to);
		if (level == null || now - ride.began > LATEST) {
			say(player, "no_way");
			return false;
		}
		int x = Mth.floor(ride.want.x), z = Mth.floor(ride.want.z), round = 34;
		if ((now - ride.began) % 20 == 0) {
			level.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, ChunkPos.containing(BlockPos.containing(ride.want)), 3);
		}
		if (now - ride.began < 40 || !Loaded.made(level, x - round, z - round, x + round, z + round)) {
			return true;
		}
		ArsenalStanding.End end = WayOut.find(level, Stacked.minY(server, ride.to), Stacked.maxY(server, ride.to) + 1, false, ride.want, player.getYRot());
		if (end == null) {
			say(player, "no_way");
			return false;
		}
		BlockPos ground = BlockPos.containing(end.pos());
		ride.began = now;
		ride.pod = ZFighterPatrol.dropPod(level, ground, pod -> {
			if (player.getVehicle() == pod) {
				player.stopRiding();
				Vec3 out = ZFighterPatrol.beside(level, pod, 0, 1);
				player.teleportTo(level, out.x, out.y, out.z, Set.of(), player.getYRot(), player.getXRot(), true);
				player.resetFallDistance();
				PatrolLaw.arrived(player);
				if (ride.landed != null) {
					ride.landed.run();
				}
			}
			ZFighterPatrol.takeOff(level, pod);
		});
		player.stopRiding();
		player.teleportTo(level, ride.pod.getX(), ride.pod.getY() + 0.5, ride.pod.getZ(), Set.of(), ride.pod.getYRot(), 30.0F, true);
		player.startRiding(ride.pod, true, true);
		return true;
	}

	private static void say(ServerPlayer player, String what) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.patrol.ride." + what).withStyle(ChatFormatting.GOLD));
	}
}
