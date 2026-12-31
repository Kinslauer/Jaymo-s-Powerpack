package com.jaymoskingdoms;

import com.jaymoskingdoms.FieldBattles.Battle;
import com.jaymoskingdoms.FieldBattles.Host;
import com.jaymoskingdoms.WarData.War;
import com.jaymoskingdoms.fight.tactics.Formations;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * (Andy's field-battle pick o7, 2026-12-19) A lord's challenge: a lord or ruler plants a banner in their realm's colours in
 * the open (not within {@link FieldBattles#SETTLEMENT_CLEAR} of any settlement), and a herald of their realm comes to
 * carry it. They name the foe (a realm at war with theirs, or a camp near) and the day (tomorrow at first light, or in
 * three days), and the field is where the banner stands. The foe comes if it's half as strong as them or more; if it
 * won't, it loses face: the word goes round that it wouldn't come, a war counts it for the challenger, and the challenger
 * gains a little standing. Fought, it counts in their war as any battle does; outside a war the winner takes a share of
 * the loser's chest.
 */
final class FieldChallenges {
	/** The herald comes from this far, and asks this near; he gives up walking after this long (ticks). */
	static final double HERALD_FROM = 14.0, ASK_REACH = 3.5;
	static final long WALK_MOST = 600L, LINGER = 400L;
	/** One challenge a player per this long (ticks). */
	static final long AGAIN = 2400L;
	/** Foes offered: this many realms at war (nearest), and this many camps within {@link #CAMP_REACH}. */
	static final int REALMS_OFFERED = 3, CAMPS_OFFERED = 2;
	static final double CAMP_REACH = 600.0;
	/** The foe comes if its host is at least this part of the challenger's. */
	static final float COMES_AT = 0.5F;
	/** "In three days": the day's gathering starts this much later (ticks). */
	static final long LATER = 48000L;
	/** A foe that won't come: the challenger's standing gain, and (at war) the war's credit as of a won field. */
	static final int FACE_STANDING = 5;

	/** A herald walking to (or standing with) a player: his id, the banner, his realm, when he came, whether he's asked. */
	private static final class Herald {
		final UUID mob;
		final BlockPos banner;
		final int realm;
		final long since;
		boolean asked;
		long doneAt = Long.MAX_VALUE;

		Herald(UUID mob, BlockPos banner, int realm, long since) {
			this.mob = mob;
			this.banner = banner;
			this.realm = realm;
			this.since = since;
		}
	}

	private static final Map<UUID, Herald> HERALDS = new HashMap<>();
	private static final Map<UUID, Long> NOT_BEFORE = new HashMap<>();

	private FieldChallenges() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(FieldChallenges::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Herald h = HERALDS.remove(handler.getPlayer().getUUID());
			if (h != null) {
				gone(server, h);
			}
			NOT_BEFORE.remove(handler.getPlayer().getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HERALDS.clear();
			NOT_BEFORE.clear();
		});
	}

	/** (WarParties.villagerStep) {@code mob} is a challenge's herald: his brain waits while he's walked. */
	static boolean walking(PathfinderMob mob) {
		if (HERALDS.isEmpty()) {
			return false;
		}
		for (Herald h : HERALDS.values()) {
			if (h.mob.equals(mob.getUUID())) {
				return true;
			}
		}
		return false;
	}

	/** (Banners.placed) {@code player} planted a banner of {@code color} at {@code pos}, not for a war's claim: a lord's challenge? */
	static void planted(ServerLevel level, ServerPlayer player, Faction mine, BlockPos pos, DyeColor color) {
		MinecraftServer server = level.getServer();
		UUID id = player.getUUID();
		long now = level.getGameTime();
		if (level != Factions.level(server) || !(Crowns.rules(server, mine, id) || Wars.isLord(mine, id))
			|| color != mine.color() && color != mine.styleColor(server) || HERALDS.containsKey(id)
			|| now < NOT_BEFORE.getOrDefault(id, Long.MIN_VALUE) || FieldBattles.booked(server, FieldBattles.K_CHALLENGE, mine.id())) {
			return;
		}
		for (Faction f : Factions.all(server)) {
			if (!f.fallen() && Raids.horizontal(f.seat(), pos) < FieldBattles.SETTLEMENT_CLEAR * FieldBattles.SETTLEMENT_CLEAR) {
				// (in a settlement: just a banner)
				return;
			}
		}
		if (foes(server, mine, pos).isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.field.challenge.none").withStyle(ChatFormatting.GRAY));
			return;
		}
		// a herald of the realm rides up to carry it
		float yaw = level.getRandom().nextFloat() * 360.0F;
		Vec3 from = player.position().add(Formations.facing(yaw).scale(HERALD_FROM));
		BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(from));
		Worker w = WarParties.soldier(level, mine, at, yaw + 180.0F, player.blockPosition());
		if (w == null) {
			return;
		}
		NOT_BEFORE.put(id, now + AGAIN);
		HERALDS.put(id, new Herald(w.mob().getUUID(), pos.immutable(), mine.id(), now));
	}

	/** The foes {@code mine} may call out: the nearest realms at war with it, and the nearest standing camps. */
	private static List<Faction> foes(MinecraftServer server, Faction mine, BlockPos at) {
		List<Faction> realms = new ArrayList<>(), camps = new ArrayList<>();
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.id() == mine.id()) {
				continue;
			}
			if (f.type().isRealm() && Wars.enemies(server, mine.id(), f.id()) && Wars.activeBetween(server, mine.id(), f.id()) != null) {
				realms.add(f);
			} else if (f.type() == FactionType.BARBARIAN && standing(server, f) && Raids.horizontal(f.seat(), at) < CAMP_REACH * CAMP_REACH) {
				camps.add(f);
			}
		}
		realms.sort((x, y) -> Double.compare(Raids.horizontal(x.seat(), at), Raids.horizontal(y.seat(), at)));
		camps.sort((x, y) -> Double.compare(Raids.horizontal(x.seat(), at), Raids.horizontal(y.seat(), at)));
		List<Faction> out = new ArrayList<>(realms.subList(0, Math.min(REALMS_OFFERED, realms.size())));
		out.addAll(camps.subList(0, Math.min(CAMPS_OFFERED, camps.size())));
		return out;
	}

	private static boolean standing(MinecraftServer server, Faction camp) {
		Camps.CampData data = Camps.data(server, camp.id());
		return data != null && data.clearedAt() < 0;
	}

	private static void tick(MinecraftServer server) {
		if (HERALDS.isEmpty()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % 5 != 0) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Herald>> it = HERALDS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Herald> e = it.next();
			Herald h = e.getValue();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			Entity found = level.getEntity(h.mob);
			boolean late = now - h.since > WALK_MOST;
			if (p == null || p.level() != level || !(found instanceof PathfinderMob herald) || !herald.isAlive() || Downed.isDowned(herald)
				|| now > h.doneAt || late && !h.asked && herald.distanceTo(p) > ASK_REACH * 3.0) {
				it.remove();
				gone(server, h);
				continue;
			}
			if (h.asked) {
				// (he waits on the answer, then goes)
				herald.getLookControl().setLookAt(p, 30.0F, 30.0F);
				continue;
			}
			if (herald.distanceTo(p) > ASK_REACH) {
				if (herald.getNavigation().isDone() || now % 20 == 0) {
					herald.getNavigation().moveTo(p, herald instanceof Villager ? 0.7 : 1.0);
				}
				continue;
			}
			herald.getNavigation().stop();
			h.asked = true;
			h.doneAt = now + LINGER;
			whom(level, herald, p, h);
		}
	}

	/** The herald goes (with a puff, as soldiers going home do). */
	private static void gone(MinecraftServer server, Herald h) {
		Entity e = Factions.level(server).getEntity(h.mob);
		if (e != null && e.isAlive()) {
			McaCompat.vanish(e);
		}
	}

	/** First: whom to call out. */
	private static void whom(ServerLevel level, PathfinderMob herald, ServerPlayer p, Herald h) {
		MinecraftServer server = level.getServer();
		Faction mine = Factions.get(server, h.realm);
		if (mine == null) {
			return;
		}
		herald.getLookControl().setLookAt(p, 30.0F, 30.0F);
		Component words = Component.translatable("speech.jaymoskingdoms.field.challenge.whom." + level.getRandom().nextInt(3), mine.name());
		Speech.tell(level, herald, p, words, Speech.GOLD);
		List<Menus.Choice> choices = new ArrayList<>();
		for (Faction foe : foes(server, mine, h.banner)) {
			choices.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.field.challenge.call", foe.name()), sp -> when(level, herald, sp, h, foe.id())));
		}
		choices.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.field.challenge.never"), sp -> {
			Speech.tell(level, herald, sp, Component.translatable("speech.jaymoskingdoms.field.challenge.dismissed." + level.getRandom().nextInt(2)), Speech.WHITE);
			h.doneAt = level.getGameTime() + 40L;
		}));
		Menus.ask(p, herald, words, choices);
	}

	/** Then: the day. */
	private static void when(ServerLevel level, PathfinderMob herald, ServerPlayer p, Herald h, int foeId) {
		MinecraftServer server = level.getServer();
		Faction foe = Factions.get(server, foeId);
		if (foe == null) {
			return;
		}
		Component words = Component.translatable("speech.jaymoskingdoms.field.challenge.when." + level.getRandom().nextInt(2), foe.name());
		Speech.tell(level, herald, p, words, Speech.GOLD);
		h.doneAt = level.getGameTime() + LINGER;
		Menus.ask(p, herald, words, List.of(
			Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.field.challenge.tomorrow"), sp -> carry(level, herald, sp, h, foeId, false)),
			Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.field.challenge.three_days"), sp -> carry(level, herald, sp, h, foeId, true)),
			Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.field.challenge.never"), sp -> {
				Speech.tell(level, herald, sp, Component.translatable("speech.jaymoskingdoms.field.challenge.dismissed." + level.getRandom().nextInt(2)), Speech.WHITE);
				h.doneAt = level.getGameTime() + 40L;
			})));
	}

	/** The herald carries the challenge: the foe comes (booked), or won't and loses face. */
	private static void carry(ServerLevel level, PathfinderMob herald, ServerPlayer p, Herald h, int foeId, boolean later) {
		MinecraftServer server = level.getServer();
		h.doneAt = level.getGameTime() + 60L;
		Faction mine = Factions.get(server, h.realm), foe = Factions.get(server, foeId);
		if (mine == null || foe == null || mine.fallen() || foe.fallen() || FieldBattles.booked(server, FieldBattles.K_CHALLENGE, mine.id())) {
			return;
		}
		int army = mine.holdings().count(Folk.GUARD) + mine.holdings().count(Folk.ARCHER);
		Host a = FieldBattles.realmHost(server, 0, mine, Mth.clamp(FieldBattles.MEDIUM_MIN + army / 4, FieldBattles.MEDIUM_MIN, FieldBattles.MEDIUM_MAX), false);
		Host d;
		if (foe.type().isRealm()) {
			int theirs = foe.holdings().count(Folk.GUARD) + foe.holdings().count(Folk.ARCHER);
			d = FieldBattles.realmHost(server, 1, foe, Mth.clamp(FieldBattles.MEDIUM_MIN + theirs / 4, FieldBattles.MEDIUM_MIN, FieldBattles.MEDIUM_MAX), false);
		} else {
			int fighters = FieldMusters.fighters(server, foe);
			d = FieldMusters.campHost(server, 1, foe, Mth.clamp(FieldBattles.MEDIUM_MIN + fighters / 2, FieldBattles.MEDIUM_MIN, FieldBattles.LARGE_MAX));
		}
		if (d.start < a.start * COMES_AT) {
			refused(level, herald, p, mine, foe);
			return;
		}
		Vec3 ours = Vec3.atBottomCenterOf(mine.seat()), theirs = Vec3.atBottomCenterOf(foe.seat());
		Battle b = FieldBattles.call(level, FieldBattles.K_CHALLENGE, mine.id(), mine, foe, a, d, false, h.banner, Formations.yawTo(ours, theirs));
		if (b == null) {
			return;
		}
		if (later) {
			// (in three days: the gathering starts two days on)
			b.phaseAt = level.getGameTime() + LATER;
		}
		// (the challenger leads their own host: Andy's p3)
		b.players.put(p.getUUID().toString(), FieldHeralds.LEAD | FieldHeralds.ASKED_0);
		FieldBattles.save(level, FieldBattles.book(level));
		Speech.tell(level, herald, p, Component.translatable("speech.jaymoskingdoms.field.challenge.taken." + level.getRandom().nextInt(3), foe.name()), Speech.GOLD);
	}

	/** {@code foe} won't come: it loses face. */
	private static void refused(ServerLevel level, PathfinderMob herald, ServerPlayer p, Faction mine, Faction foe) {
		MinecraftServer server = level.getServer();
		Speech.tell(level, herald, p, Component.translatable("speech.jaymoskingdoms.field.challenge.refused." + level.getRandom().nextInt(3), foe.name()), Speech.GOLD);
		War war = foe.type().isRealm() ? Wars.activeBetween(server, mine.id(), foe.id()) : null;
		if (war != null) {
			int side = Wars.sideOf(server, war, mine.id());
			if (side >= 0) {
				Wars.credit(server, war.id(), side, FieldBattles.WIN_KILLS, 0, 0, 0);
			}
		}
		Faction.Member member = mine.member(p.getUUID());
		if (member != null) {
			KingdomEvents.standing(server, p, mine, member.standing() + FACE_STANDING);
		}
		RoadWord.word(level, "challenge_refused", "@" + foe.name(), "", "@" + mine.name(), "", herald.blockPosition(), 0);
	}

	/** (FieldMusters.decided) A challenge fought: in a war it counts as any battle; outside one the winner takes a share of the loser's chest. */
	static void decided(ServerLevel level, Battle b, int winner, long now) {
		MinecraftServer server = level.getServer();
		Faction from = Factions.get(server, b.from), target = Factions.get(server, b.target);
		if (from == null || target == null) {
			return;
		}
		Host won = b.host(winner), lost = b.host(1 - winner);
		War war = target.type().isRealm() ? Wars.activeBetween(server, from.id(), target.id()) : null;
		if (war != null) {
			int wonSide = Wars.sideOf(server, war, (winner == 0 ? from : target).id()), lostSide = Wars.otherSide(war, wonSide);
			if (wonSide >= 0) {
				Wars.credit(server, war.id(), wonSide, lost.fallen + FieldBattles.WIN_KILLS, lost.has(FieldBattles.H_COMMANDER_DOWN) ? 1 : 0, 0, 0);
				Wars.credit(server, war.id(), lostSide, won.fallen, won.has(FieldBattles.H_COMMANDER_DOWN) ? 1 : 0, 0, 0);
			}
		} else {
			FieldMusters.take(server, winner == 0 ? from : target, winner == 0 ? target : from, FieldMusters.CHALLENGE_TAKE);
		}
		if (!target.type().isRealm()) {
			FieldMusters.lose(server, target, b.host(1).fallen);
		}
	}
}
