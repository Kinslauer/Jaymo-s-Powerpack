package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaymoskingdoms.Treaties.Kind;
import com.jaymoskingdoms.WarData.Side;
import com.jaymoskingdoms.WarData.War;
import com.jaymoskingdoms.money.Money;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.519) The sovereign's desk: seek an audience with your own steward and a screen lists the realms in reach (how they
 * stand with yours, their creed, the tension, the treaties in force and each kind's odds) from which you send an envoy or
 * renounce a treaty. (Andy's pick w1) War and peace are made here too: a lord of the realm (the sovereign, or a player of
 * lord rank sworn to it, at an audience with its ruler) declares war on a realm in the list, offers or accepts peace with
 * one its side is at war with (shown with the war's state, time and score, and what peace now would bring), and, while the
 * realm's creed is its lords' to choose, adopts another. Treaties stay the sovereign's. Server side: it builds what the
 * screen shows and checks every act again, through the same methods the operators' commands use ({@link Wars#declare},
 * {@link WarCommands#makePeace}, {@link WarCommands#adoptCreed}).
 */
final class RulersDesk {
	/** An act is accepted this long (ticks) after the desk was opened, and only this near (blocks) where it was. */
	static final long DESK_TICKS = 6000L;
	static final double DESK_RANGE = 16.0;
	/** The most realms listed (nearest first). */
	static final int ROWS_MOST = 24;

	/** Where and when a desk was opened, and for which realm. */
	private record Seat(int faction, ResourceKey<Level> dimension, BlockPos pos, long at) {
	}

	private static final Map<UUID, Seat> OPEN = new HashMap<>();

	private RulersDesk() {
	}

	/** Drops {@code player}'s open desk (they left the game). */
	static void forget(UUID player) {
		OPEN.remove(player);
	}

	/** {@code player} wears {@code f}'s crown, and {@code f} is a free kingdom: they send its envoys and keep its treaties. */
	private static boolean crown(MinecraftServer server, Faction f, UUID player) {
		return f.overlord() < 0 && f.type() == FactionType.KINGDOM && Crowns.rules(server, f, player);
	}

	/** {@code player} speaks for {@code f} in war (as the war commands always asked): sworn to it, a realm, at lord rank. */
	static boolean lord(MinecraftServer server, Faction f, UUID player) {
		Faction mine = Factions.of(server, player);
		return mine != null && mine.id() == f.id() && f.type().isRealm() && Wars.isLord(f, player);
	}

	/** Opens {@code f}'s desk for its sovereign or one of its lords, {@code p}. False if their game can't show it (the old audience stays). */
	static boolean open(ServerPlayer p, Faction f) {
		if (!ServerPlayNetworking.canSend(p, DiplomacyNet.Desk.TYPE)) {
			return false;
		}
		OPEN.put(p.getUUID(), new Seat(f.id(), p.level().dimension(), p.blockPosition(), p.level().getGameTime()));
		send(p, f, Component.empty());
		return true;
	}

	/** The war (declared or under way) in which {@code f}'s and {@code t}'s sides stand against each other. */
	private static @Nullable War warWith(MinecraftServer server, Faction f, Faction t) {
		for (War w : Wars.warsOf(server, f.id())) {
			int theirs = Wars.sideOf(server, w, t.id());
			if (theirs >= 0 && theirs != Wars.sideOf(server, w, f.id())) {
				return w;
			}
		}
		return null;
	}

	/** The realms the desk lists for {@code f}: the heads in reach of its seat, nearest first, then any its side is at war with. */
	private static List<Faction> listed(MinecraftServer server, Faction f) {
		List<Faction> near = new ArrayList<>();
		for (Faction t : Wars.heads(server)) {
			if (t.id() != f.id() && Raids.horizontal(f.seat(), t.seat()) <= Envoys.RANGE * Envoys.RANGE) {
				near.add(t);
			}
		}
		// ((walled-city pick c4) a realm at war may turn on a free city in reach too)
		if (!Wars.warsOf(server, f.id()).isEmpty()) {
			for (Faction t : Factions.all(server)) {
				if (t.id() != f.id() && FreeCities.free(server, t.id()) && Raids.horizontal(f.seat(), t.seat()) <= Envoys.RANGE * Envoys.RANGE) {
					near.add(t);
				}
			}
		}
		near.sort(Comparator.comparingDouble(t -> Raids.horizontal(f.seat(), t.seat())));
		List<Faction> out = new ArrayList<>(near.subList(0, Math.min(ROWS_MOST, near.size())));
		// the enemy at the head of each of its wars, so peace can always be made from here
		for (War w : Wars.warsOf(server, f.id())) {
			Faction enemy = Factions.get(server, Wars.otherSide(w, Wars.sideOf(server, w, f.id())));
			if (enemy != null && !enemy.fallen() && out.stream().noneMatch(x -> x.id() == enemy.id())) {
				out.add(enemy);
			}
		}
		return out;
	}

	private static void send(ServerPlayer p, Faction f, Component status) {
		MinecraftServer server = p.level().getServer();
		Faction now = Factions.get(server, f.id());
		if (now == null) {
			return;
		}
		boolean crown = crown(server, now, p.getUUID()), lord = lord(server, now, p.getUUID());
		boolean vassal = now.overlord() >= 0 || now.type() != FactionType.KINGDOM;
		List<DiplomacyNet.Row> rows = new ArrayList<>();
		// a vassal's sovereign has no treaties to keep (as before); its lords still speak for it in war
		if (crown || lord) {
			for (Faction t : listed(server, now)) {
				rows.add(row(server, now, t));
			}
		}
		boolean creedFree = lord && WarCommands.creedFree(server, now);
		List<String> creeds = new ArrayList<>();
		if (creedFree) {
			for (GreatWars.Creed c : GreatWars.Creed.values()) {
				creeds.add(c.key());
			}
		}
		ServerPlayNetworking.send(p, new DiplomacyNet.Desk(now.name(), Money.text(now, Money.worth(now.treasury())), Money.text(now, Money.worth(Envoys.ENVOY_COST)),
			status, List.copyOf(rows), crown, lord, vassal, now.type().isRealm() && !now.fallen() ? GreatWars.creed(server, now).key() : "", creedFree,
			List.copyOf(creeds)));
	}

	private static DiplomacyNet.Row row(MinecraftServer server, Faction f, Faction t) {
		List<String> kinds = new ArrayList<>();
		List<Integer> days = new ArrayList<>();
		List<Integer> odds = new ArrayList<>();
		for (Kind k : Kind.values()) {
			Treaties.Treaty held = Treaties.find(server, f, t, k);
			if (held != null && Treaties.has(server, f, t, k)) {
				kinds.add(k.key());
				days.add(Treaties.daysLeft(server, held));
			}
			odds.add(Envoys.odds(server, t, f, k));
		}
		// the war between their sides, as the war's status always told it: the warm-up's minutes, or the most left, and the scores
		War w = warWith(server, f, t);
		int state = DiplomacyNet.NO_WAR, minutes = 0, ours = 0, theirs = 0, offer = DiplomacyNet.NO_OFFER;
		Component terms = Component.empty();
		if (w != null) {
			long now = Factions.level(server).getGameTime();
			int mine = Wars.sideOf(server, w, f.id());
			Side us = w.side(mine), them = w.other(mine);
			state = w.active() ? DiplomacyNet.UNDER_WAY : DiplomacyNet.WARMUP;
			minutes = (int)((w.active() ? Math.max(0L, w.startsAt() + Wars.maxTicks(server, w) - now) : Math.max(0L, w.startsAt() - now)) / 1200L);
			ours = us == null ? 0 : us.score();
			theirs = them == null ? 0 : them.score();
			offer = w.offerFrom() < 0 ? DiplomacyNet.NO_OFFER : w.offerFrom() == mine ? DiplomacyNet.OUR_OFFER : DiplomacyNet.THEIR_OFFER;
			terms = Wars.preview(server, w);
		}
		return new DiplomacyNet.Row(t.id(), t.name(), f.relation(t.id()).id(), Math.round(GreatWars.tension(server, f.id(), t.id())),
			GreatWars.creed(server, t).key(), Crowns.sovereign(server, t) != null, Wars.between(server, f.id(), t.id()) != null,
			Envoys.between(server, f.id(), t.id()) != null, List.copyOf(kinds), List.copyOf(days), List.copyOf(odds), state, minutes, ours, theirs, offer, terms);
	}

	/** {@code p} did something at the desk. */
	static void act(ServerPlayer p, DiplomacyNet.DeskAct act) {
		MinecraftServer server = p.level().getServer();
		Seat seat = OPEN.get(p.getUUID());
		if (seat == null || p.level().getGameTime() - seat.at() > DESK_TICKS || seat.dimension() != p.level().dimension()
			|| p.blockPosition().distSqr(seat.pos()) > DESK_RANGE * DESK_RANGE) {
			OPEN.remove(p.getUUID());
			return;
		}
		Faction f = Factions.get(server, seat.faction());
		if (f == null) {
			return;
		}
		Component status = Component.empty();
		if (act.action() == DiplomacyNet.CREED) {
			if (!lord(server, f, p.getUUID()) || act.kind() < 0 || act.kind() >= GreatWars.Creed.values().length) {
				return;
			}
			GreatWars.Creed creed = GreatWars.Creed.values()[act.kind()];
			String refused = WarCommands.adoptCreed(server, f, creed);
			status = Component.translatable(refused != null ? refused : "gui.jaymoskingdoms.desk.creed_adopted", creed.named());
			send(p, f, status);
			return;
		}
		Faction t = Factions.get(server, act.realm());
		if (t == null || t.id() == f.id()) {
			return;
		}
		// only a realm the desk lists: in reach, or one its side is at war with
		boolean listed = false;
		for (Faction h : listed(server, f)) {
			if (h.id() == t.id()) {
				listed = true;
				break;
			}
		}
		if (!listed) {
			return;
		}
		if (act.action() == DiplomacyNet.SEND || act.action() == DiplomacyNet.RENOUNCE) {
			if (!crown(server, f, p.getUUID()) || act.kind() < 0 || act.kind() >= Kind.values().length) {
				return;
			}
			Kind kind = Kind.values()[act.kind()];
			if (act.action() == DiplomacyNet.SEND) {
				status = Component.translatable(sendEnvoy(p, server, f, t, kind));
			} else if (Treaties.has(server, f, t, kind)) {
				Treaties.renounced(server, f, t, kind);
				status = Component.translatable("gui.jaymoskingdoms.desk.renounced");
			}
		} else if (act.action() == DiplomacyNet.DECLARE || act.action() == DiplomacyNet.OFFER_PEACE || act.action() == DiplomacyNet.ACCEPT_PEACE) {
			if (!lord(server, f, p.getUUID())) {
				status = Component.translatable("message.jaymoskingdoms.war.lords_only");
			} else if (act.action() == DiplomacyNet.DECLARE) {
				String refused = Wars.declare(server, f, t, false);
				status = Component.translatable(refused != null ? refused : "gui.jaymoskingdoms.desk.declared", t.name());
			} else {
				boolean accept = act.action() == DiplomacyNet.ACCEPT_PEACE;
				String refused = WarCommands.makePeace(server, f, true, t, accept);
				status = Component.translatable(refused != null ? refused : accept ? "gui.jaymoskingdoms.desk.peace_made" : "gui.jaymoskingdoms.desk.peace_offered",
					t.name());
			}
		}
		send(p, f, status);
	}

	/** Sends an envoy to {@code t}; the status line it leaves. */
	private static String sendEnvoy(ServerPlayer p, MinecraftServer server, Faction f, Faction t, Kind kind) {
		if (SolmereConquests.held(server, f.id()) || SolmereConquests.held(server, t.id())) {
			return "gui.jaymoskingdoms.desk.solmeri";
		}
		if (Envoys.odds(server, t, f, kind) == -1) {
			return "gui.jaymoskingdoms.desk.envoy_closed";
		}
		if (Envoys.between(server, f.id(), t.id()) != null || Envoys.outgoing(server, f.id()) != null) {
			return "gui.jaymoskingdoms.desk.envoy_out";
		}
		if (Envoys.full(server)) {
			return "gui.jaymoskingdoms.desk.envoy_full";
		}
		// (0.7.519) the treasury holds whole silver; only the shortfall is turned to milli for the purse
		long cost = Envoys.ENVOY_COST;
		long fromTreasury = Math.max(0L, Math.min(f.treasury(), cost));
		long short_ = cost - fromTreasury;
		if (short_ > 0L && !Money.charge(p, f, Money.worth(short_))) {
			return "gui.jaymoskingdoms.desk.poor";
		}
		if (fromTreasury > 0L) {
			Factions.update(server, f.id(), x -> x.withTreasury(x.treasury() - fromTreasury));
		}
		Envoys.dispatch(server, f, t, kind, Treaties.find(server, f, t, kind) != null, p.getUUID());
		return "gui.jaymoskingdoms.desk.sent";
	}
}
