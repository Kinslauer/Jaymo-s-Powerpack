package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.money.PurseContents;
import com.jaymoskingdoms.world.woodland.LogCarry;
import com.jaymoskingdoms.world.woodland.LogHauls;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * "Give me a hand" ({@link Hails.Act#GIVE_HAND}) said with a big ball of snow in your arms: as with a log ({@link LogHauls}),
 * a friend comes for nothing, anyone else for a coin. They stand by you with their arms up under it, up to {@link #MOST},
 * and while they do your throw goes farther and harder ({@link Followers#lifters}, which Kitchen asks); once it's gone they
 * go back to what they were at.
 */
public final class SnowHands {
	static final int MOST = 3, HELP_TICKS = 20 * 60, STEP = 5;
	/** How long after the ball is gone they stay (ticks). */
	static final int AFTER = 30;
	static final double REACH = 4.0, LOST = 24.0;

	private static final class Hand {
		final Villager who;
		final long until;

		Hand(Villager who, long until) {
			this.who = who;
			this.until = until;
		}
	}

	private static final Map<UUID, List<Hand>> HANDS = new HashMap<>();
	/** When each player last had a big ball up (game time). */
	private static final Map<UUID, Long> LIFTED = new HashMap<>();

	private SnowHands() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SnowHands::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HANDS.clear();
			LIFTED.clear();
		});
	}

	/** {@code player} has a big ball up and can ask {@code who} to lend a hand: a grown townsperson who isn't already, with room for one more. */
	static boolean offered(ServerPlayer player, LivingEntity who) {
		return who instanceof Villager v && v.isAlive() && !v.isBaby() && !v.isSleeping() && !Downed.isDowned(v) && !Captives.bound(v) && !LogHauls.busy(v)
			&& !LogCarry.holds(v) && !lends(v, player) && HANDS.getOrDefault(player.getUUID(), List.of()).size() < MOST && LogHauls.logFor(player) == null
			&& SnowBridge.lifting(player);
	}

	/** {@code player} asked {@code mob} for a hand with a ball of snow; false if that isn't what they meant. */
	static boolean ask(ServerLevel level, ServerPlayer player, Mob mob) {
		if (!(mob instanceof Villager v) || !offered(player, v)) {
			return false;
		}
		String answer = "yes";
		if (!Followers.takesOrders(v, player)) {
			boolean likes = v.getRandom().nextInt(2) == 0 && SnowFights.good(v) && !SnowFights.sore(v, player)
				|| (McaCompat.isMca(v) ? McaCompat.heartsOf(v, player) >= LogHauls.LIKE_HEARTS : !(Recollections.rememberer(v) && Recollections.refuses(v, player)));
			if (!StreetFolk.aware(v, null) || StreetFolk.held(v)) {
				say(level, player, v, "no");
				return true;
			}
			if (!likes || !LogHauls.free(v)) {
				Faction f = Aliens.factionOf(level.getServer(), v);
				if (!Money.charge(player, f, (long)LogHauls.COIN_BITS * Currency.BIT.base)) {
					say(level, player, v, "poor");
					return true;
				}
				NpcPockets.receive(level, v, PurseContents.EMPTY.with(Currency.BIT, LogHauls.COIN_BITS));
				answer = "paid";
			}
		}
		HANDS.computeIfAbsent(player.getUUID(), k -> new ArrayList<>()).add(new Hand(v, level.getGameTime() + HELP_TICKS));
		LIFTED.put(player.getUUID(), level.getGameTime());
		StreetFolk.hold(v, HELP_TICKS);
		StreetFolk.walk(v, player.blockPosition(), 0.75F, 1);
		say(level, player, v, answer);
		return true;
	}

	/** Whether {@code who} was asked by {@code player} and is lending a hand. */
	static boolean lends(Entity who, ServerPlayer player) {
		for (Hand h : HANDS.getOrDefault(player.getUUID(), List.of())) {
			if (h.who == who) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		if (HANDS.isEmpty() || server.getTickCount() % STEP != 0) {
			return;
		}
		for (Iterator<Map.Entry<UUID, List<Hand>>> it = HANDS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, List<Hand>> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			long now = player == null ? 0L : player.level().getGameTime();
			if (player != null && SnowBridge.lifting(player)) {
				LIFTED.put(e.getKey(), now);
			}
			boolean done = player == null || !player.isAlive() || now - LIFTED.getOrDefault(e.getKey(), 0L) > AFTER;
			e.getValue().removeIf(h -> {
				Villager v = h.who;
				boolean over = done || now >= h.until || v.level() != player.level() || !StreetFolk.aware(v, null) && !Conversations.busy(v) || v.distanceTo(player) > LOST;
				if (over) {
					StreetFolk.release(v);
					return true;
				}
				if (v.distanceTo(player) > 2.0F) {
					StreetFolk.walk(v, player.blockPosition(), 0.75F, 1);
				} else {
					StreetFolk.stop(v);
					StreetFolk.face(v, player, 20);
				}
				if (v.distanceTo(player) <= REACH && (now + v.getId()) % 40L < STEP) {
					Chats.emote((ServerLevel)v.level(), v, Chats.Emote.LIFT);
				}
				return false;
			});
			if (e.getValue().isEmpty()) {
				it.remove();
				LIFTED.remove(e.getKey());
			}
		}
	}

	private static void say(ServerLevel level, ServerPlayer player, Villager v, String answer) {
		Speech.sayTo(level, v, player, Component.translatable("snowhand.jaymoskingdoms." + answer + "." + level.getRandom().nextInt(LogHauls.LINES)),
			answer.equals("poor") || answer.equals("no") ? Speech.YELLOW : Speech.WHITE);
	}
}
