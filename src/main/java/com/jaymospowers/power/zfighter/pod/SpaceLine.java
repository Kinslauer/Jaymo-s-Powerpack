package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.FlightRoll;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterPodTrip;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Stepping out on a line (Andy's pick: "You can also step out on a line"). Go over the side of a ship or a trade stop's deck out in
 * deep space with a lead in your pack and you're on it: there's air down it, you drift the way you look, and sneak hauls you in. It
 * reaches across to a trade stop, a wreck or a raiders' ship lying near, and it holds: a ship that moves off takes you with her.
 */
public final class SpaceLine {
	// ---- tuning ----
	/** How long the line is, and past where whoever is on it is brought in over the rail (blocks). */
	static final double LONG = 60.0, SNAPS = 110.0;
	/** How soon after leaving a deck (ticks), the push of a kick and how much way is kept each tick, the fastest, and how fast sneak hauls in (blocks a tick). */
	static final int SOON = 12;
	static final double KICK = 0.022, KEEPS = 0.965, FASTEST = 0.5, HAULS = 0.45;

	private static final class Line {
		@Nullable Entity ship;
		Vec3 at = Vec3.ZERO;
		int deck;
		boolean out;
		Vec3 way = Vec3.ZERO;

		/** Where it is made fast. */
		Vec3 fast() {
			return this.ship == null || this.ship.isRemoved() ? this.at : this.ship.position().add(this.at);
		}
	}

	private static final Map<UUID, Line> LINES = new HashMap<>();

	private SpaceLine() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SpaceLine::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LINES.clear());
	}

	/** Whether {@code player} is out on a line, with the air that comes down it. */
	public static boolean on(ServerPlayer player) {
		Line line = LINES.get(player.getUUID());
		return line != null && line.out;
	}

	private static void tick(MinecraftServer server) {
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		if (space == null || space.players().isEmpty()) {
			LINES.clear();
			return;
		}
		int now = server.getTickCount();
		LINES.keySet().removeIf(id -> !(space.getPlayerByUUID(id) instanceof ServerPlayer));
		for (ServerPlayer player : space.players()) {
			if (!player.isAlive() || player.isSpectator() || player.isPassenger() || ZFighterPodTrip.flying(player)) {
				LINES.remove(player.getUUID());
				continue;
			}
			Line line = LINES.computeIfAbsent(player.getUUID(), id -> new Line());
			if (SpaceDecks.sheltered(player)) {
				Entity ship = Wayfarers.shipOf(player);
				line.ship = ship;
				line.at = ship == null ? player.position() : player.position().subtract(ship.position());
				line.deck = now;
				line.out = false;
				line.way = Vec3.ZERO;
				continue;
			}
			if (player.getAbilities().flying || FlightRoll.flying(player)) {
				// (whoever flies by themselves needs no line)
				line.out = false;
				line.deck = 0;
				continue;
			}
			if (!line.out) {
				if (line.deck == 0 || now - line.deck > SOON || !player.getInventory().contains(stack -> stack.is(Items.LEAD))) {
					continue;
				}
				line.out = true;
				line.way = player.getDeltaMovement();
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_line").withStyle(ChatFormatting.AQUA));
			}
			drift(space, player, line, now);
		}
	}

	private static void drift(ServerLevel space, ServerPlayer player, Line line, int now) {
		Input keys = player.getLastClientInput();
		Vec3 fast = line.fast(), mid = player.position().add(0.0, 0.9, 0.0), back = fast.subtract(player.position());
		double d = back.length();
		if (d > SNAPS && line.ship != null && !line.ship.isRemoved()) {
			// left far behind: hauled in over her rail
			KingdomsCompat.call("sailing.StarCrews", "board", new Class<?>[] {Entity.class, Vec3.class, List.class}, false, line.ship, player.position(), List.of((Entity) player));
			LINES.remove(player.getUUID());
			return;
		}
		Vec3 way = line.way.scale(KEEPS);
		Vec3 look = player.getLookAngle();
		if (keys.shift()) {
			way = d < 1.0 ? Vec3.ZERO : way.scale(0.6).add(back.scale(HAULS * 0.4 / d));
		} else if (keys.forward()) {
			way = way.add(look.scale(KICK));
		} else if (keys.backward()) {
			way = way.subtract(look.scale(KICK));
		}
		if (keys.jump()) {
			way = way.add(0.0, KICK * 0.8, 0.0);
		}
		way = way.length() > FASTEST ? way.normalize().scale(FASTEST) : way;
		Vec3 go = way;
		if (d > LONG) {
			// at the end of it: no further out, and along with whatever it's fast to
			Vec3 in = back.scale(1.0 / d);
			double out = -way.dot(in);
			way = out > 0.0 ? way.add(in.scale(out)) : way;
			go = way.add(in.scale(Math.min(4.0, (d - LONG) * 0.35)));
		}
		line.way = way;
		player.setDeltaMovement(go);
		player.syncVelocity = true;
		player.resetFallDistance();
		if (now % 3 == 0) {
			MagicFx.beam(space, fast.add(0.0, 0.9, 0.0), mid, 0.05F, 0xC8A878, 5);
		}
	}
}
