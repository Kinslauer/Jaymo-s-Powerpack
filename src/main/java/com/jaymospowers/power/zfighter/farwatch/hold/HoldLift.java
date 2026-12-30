package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.core.Shakes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The hold's two lifts (Andy's pick, 2026-12-30: "lifts"): step in and choose a floor. It hums a moment, and everyone in it is there; there's a floor between
 * one stop and the next, so nobody falls down a shaft.
 */
public final class HoldLift {
	/** How long it hums (ticks). */
	private static final int HUMS = 24;

	private record Ride(int lift, int from, int to, int due) {
	}

	/** Whoever's standing in one, and has been asked where to. */
	private static final Set<UUID> ASKED = new java.util.HashSet<>();
	/** The lifts under way, by which it is. */
	private static final Map<Integer, Ride> RIDES = new HashMap<>();

	private HoldLift() {
	}

	static void forget() {
		ASKED.clear();
		RIDES.clear();
	}

	/** {lift, floor} that {@code at} is in, or null. */
	static int @org.jspecify.annotations.Nullable [] booth(Vec3 at) {
		int lift = HoldWays.lift((int) Math.floor(at.x), (int) Math.floor(at.z));
		int floor = lift < 0 ? -1 : HoldWays.floor((int) Math.floor(at.y + 0.1) - HoldLand.BASE - 1);
		return floor < 0 ? null : new int[] {lift, floor};
	}

	/** What a floor is called. */
	private static Component name(int floor) {
		return Component.translatable("hold.jaymospowers.floor." + floor);
	}

	static void tick(ServerLevel hold, int now) {
		if (now % 4 == 0) {
			for (ServerPlayer player : hold.players()) {
				int[] in = player.isSpectator() ? null : booth(player.position());
				if (in == null) {
					ASKED.remove(player.getUUID());
				} else if (!RIDES.containsKey(in[0]) && ASKED.add(player.getUUID())) {
					List<Component> rows = new ArrayList<>();
					for (int i = HoldPlan.floors().length - 1; i >= 0; i--) {
						rows.add(name(i));
					}
					HoldMenu.send(player, HoldMenu.LIFT, Component.translatable("hold.jaymospowers.lift"), rows, rows.size() - 1 - in[1]);
				}
			}
		}
		RIDES.values().removeIf(ride -> now >= ride.due() && arrives(hold, ride));
	}

	/** {@code player}, in one, chose the {@code row}th floor from the top. */
	static void go(ServerPlayer player, int row) {
		int[] in = booth(player.position());
		int to = HoldPlan.floors().length - 1 - row;
		if (in == null || to < 0 || row < 0 || to == in[1] || RIDES.containsKey(in[0])) {
			return;
		}
		ServerLevel hold = player.level();
		RIDES.put(in[0], new Ride(in[0], in[1], to, hold.getServer().getTickCount() + HUMS));
		HoldPlan.Spot there = HoldWays.booth(in[0], HoldPlan.floors()[to]);
		FarwatchHold.ready(hold.getServer(), there);
		hold.playSound(null, player.blockPosition(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.7F, 0.8F);
		hold.playSound(null, player.blockPosition(), SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 1.6F, to > in[1] ? 1.5F : 1.1F);
		player.sendOverlayMessage(name(to));
	}

	private static boolean arrives(ServerLevel hold, Ride ride) {
		int[] floors = HoldPlan.floors();
		Vec3 from = FarwatchHold.at(HoldWays.booth(ride.lift(), floors[ride.from()])), to = FarwatchHold.at(HoldWays.booth(ride.lift(), floors[ride.to()]));
		double up = to.y - from.y;
		for (Entity entity : hold.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(from.add(0.0, 1.5, 0.0), 2.98, 3.4, 2.98))) {
			if (entity instanceof ServerPlayer player) {
				// (asked again only once they've stepped out)
				ASKED.add(player.getUUID());
				player.teleportTo(hold, player.getX(), player.getY() + up, player.getZ(), Set.of(), player.getYRot(), player.getXRot(), true);
				player.resetFallDistance();
				Shakes.send(player, 0.15F, to);
			} else if (!entity.isPassenger()) {
				entity.teleportTo(entity.getX(), entity.getY() + up, entity.getZ());
			}
		}
		hold.playSound(null, BlockPos.containing(to), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 0.8F, 1.4F);
		hold.playSound(null, BlockPos.containing(to), SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 0.7F, 0.9F);
		return true;
	}
}
