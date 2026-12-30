package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.farwatch.Farwatch;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldWays.Place;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldWays.Step;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The light on the floor (Andy's pick, 2026-12-30: "a light on the floor from the front desk"): ask at the front desk where something is, and a line of
 * lamplight runs along the floor ahead of you to it, and only you see it. It goes by the lifts when that's quicker, and finds a new way if you leave it.
 */
public final class HoldGuide {
	/** How often it runs on (ticks), how far ahead of you it shows (places on the way), and how far off it you can be before it looks again (blocks). */
	private static final int EVERY = 3, AHEAD = 22;
	private static final double LOST = 9.0, THERE = 3.5;
	/** It gives up after this long (ticks). */
	private static final int LASTS = 20 * 60 * 6;
	private static final ParticleOptions LIGHT = new DustParticleOptions(0xFFC860, 1.1F), HEAD = new DustParticleOptions(0xFFF3C8, 1.6F);
	private static final double DESK_REACH = 8.0;

	private static final class Lit {
		final Place to;
		final int until;
		List<Step> way = List.of();
		@Nullable CompletableFuture<List<Step>> asked;

		Lit(Place to, int until) {
			this.to = to;
			this.until = until;
		}
	}

	private static final Map<UUID, Lit> LIT = new HashMap<>();

	private HoldGuide() {
	}

	static void forget() {
		LIT.clear();
	}

	// ---------------------------------------------------------------- the front desk

	/** Whether {@code pos} is the desk you come to first in the Long Hall. */
	static boolean desk(BlockPos pos) {
		int x = Math.abs(pos.getX()), y = pos.getY() - HoldLand.BASE;
		return pos.getZ() == HoldPlan.HALL_FRONT + 8 && x >= 2 && x <= 7 && y >= 1 && y <= 2;
	}

	/** {@code player} is asked where to. */
	public static void ask(ServerPlayer player) {
		HoldMenu.send(player, HoldMenu.DESK, Component.translatable("hold.jaymospowers.desk"), Arrays.stream(Place.values()).map(HoldGuide::name).toList(), -1);
	}

	private static Component name(Place place) {
		return Component.translatable("hold.jaymospowers.place." + place.key());
	}

	static void pick(ServerPlayer player, int row) {
		Place place = Place.of(row);
		Vec3 desk = FarwatchHold.at(new HoldPlan.Spot(0.5, 1.0, HoldPlan.HALL_FRONT + 8.5, 0.0F));
		if (place != null && player.position().distanceTo(desk) < DESK_REACH + 4.0) {
			show(player, place);
		}
	}

	/** {@code player} is shown the way to {@code place}. */
	public static void show(ServerPlayer player, Place place) {
		Lit lit = new Lit(place, player.level().getServer().getTickCount() + LASTS);
		LIT.put(player.getUUID(), lit);
		find(player, lit);
		player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8F, 1.3F);
		player.sendOverlayMessage(Component.translatable("hold.jaymospowers.follow", name(place)).withStyle(ChatFormatting.GOLD));
	}

	// ---------------------------------------------------------------- the light

	private static void find(ServerPlayer player, Lit lit) {
		HoldPlan.Spot from = new HoldPlan.Spot(player.getX(), player.getY() - HoldLand.BASE, player.getZ(), 0.0F), to = lit.to == Place.ROOMS ? HoldRooms.spot(player) : lit.to.spot();
		int places = Farwatch.Who.values().length;
		lit.asked = CompletableFuture.supplyAsync(() -> HoldWays.way(HoldPlan.of(places), from, to, true), Util.backgroundExecutor());
	}

	static void tick(ServerLevel hold, int now) {
		if (LIT.isEmpty() || now % EVERY != 0) {
			return;
		}
		LIT.entrySet().removeIf(entry -> !(hold.getServer().getPlayerList().getPlayer(entry.getKey()) instanceof ServerPlayer player) || player.level() != hold || !player.isAlive()
			|| now > entry.getValue().until || !runs(hold, player, entry.getValue(), now / EVERY));
	}

	/** Whether there's more of it to go. */
	private static boolean runs(ServerLevel hold, ServerPlayer player, Lit lit, int beat) {
		if (lit.asked != null) {
			if (!lit.asked.isDone()) {
				return true;
			}
			try {
				lit.way = lit.asked.join();
			} catch (RuntimeException e) {
				JaymosPowers.LOGGER.warn("No way found through the hold", e);
				lit.way = List.of();
			}
			lit.asked = null;
			if (lit.way.isEmpty()) {
				return false;
			}
		}
		double y = player.getY() - HoldLand.BASE, least = Double.MAX_VALUE;
		int at = 0;
		for (int i = 0; i < lit.way.size(); i++) {
			double off = lit.way.get(i).off(player.getX(), y, player.getZ());
			if (off <= least) {
				least = off;
				at = i;
			}
		}
		if (lit.way.getLast().off(player.getX(), y, player.getZ()) < THERE * THERE) {
			hold.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8F, 1.6F);
			return false;
		}
		if (least > LOST * LOST) {
			if (player.onGround()) {
				find(player, lit);
			}
			return true;
		}
		int head = beat % AHEAD;
		for (int i = 1; i <= AHEAD && at + i < lit.way.size(); i++) {
			Step step = lit.way.get(at + i), last = lit.way.get(at + i - 1);
			if (Math.abs(step.y() - last.y()) > 2.0) {
				// (the lift: it stops there, and lights the booth)
				for (int h = 0; h < 4; h++) {
					mote(hold, player, HEAD, last.x() + 0.5, last.y() + 0.4 + h * 0.6, last.z() + 0.5, 0.25);
				}
				break;
			}
			if (i % AHEAD == head || (at + i) % 2 == beat % 2) {
				mote(hold, player, i % AHEAD == head ? HEAD : LIGHT, step.x() + 0.5, step.y() + 0.06, step.z() + 0.5, 0.06);
			}
		}
		return true;
	}

	private static void mote(ServerLevel hold, ServerPlayer player, ParticleOptions what, double x, double y, double z, double spread) {
		hold.sendParticles(player, what, true, false, x, y + HoldLand.BASE, z, 1, spread, 0.0, spread, 0.0);
	}
}
