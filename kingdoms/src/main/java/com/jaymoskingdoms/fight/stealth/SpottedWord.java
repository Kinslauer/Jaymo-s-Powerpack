package com.jaymoskingdoms.fight.stealth;

import com.jaymoskingdoms.Barbarians;
import com.jaymoskingdoms.CampAlarm;
import com.jaymoskingdoms.CampPosts;
import com.jaymoskingdoms.CaptiveConduct;
import com.jaymoskingdoms.Castle;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.GuardWatch;
import com.jaymoskingdoms.Reputation;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.StoryHard;
import com.jaymoskingdoms.Theft;
import com.jaymoskingdoms.Trespass;
import com.jaymoskingdoms.Worker;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayList;
import java.util.HashMap;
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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Andy's stealth pick h1 (2026-12-17, from the Assassin's Creed AI video): being spotted where you shouldn't be brings
 * friends. A person who fights ({@link GuardWatch#person}) who sees you properly ({@link GuardWatch}) where you shouldn't be:
 * <ul>
 * <li><b>In a camp</b>: on the ground of a camp that sounds the horn ({@link CampAlarm}), not welcome there (no rank in it,
 * and reputation with it under {@link Trespass#FRIEND_REP}): it blows the horn at once ({@link CampAlarm#raise}), not only on
 * a strike.</li>
 * <li><b>In a keep at night, or trespassing</b>: in a realm's keep after dark ({@link #inKeep}), or watched in someone's house
 * ({@link Trespass#trespassing}), not welcome in the realm: it shouts, and a moment later ({@link #PASS_MIN} to
 * {@link #PASS_MAX}) everyone of its side within {@link #SHOUT} who hadn't heard shouts it on in turn, person to person, as the
 * word of a body runs ({@link DeadWord}). Each who hears knows where you were and goes to look ({@link Senses#lure}).</li>
 * </ul>
 * One shout per side and player each {@link #AGAIN} ticks. Not saved.
 */
public final class SpottedWord {
	/** How far (blocks) a shout is heard; how long before one who heard it shouts it on (ticks, at least and at most). */
	static final double SHOUT = 20.0;
	static final int PASS_MIN = 15, PASS_MAX = 40;
	/** The most told each round; how long (ticks) the word stands; how long before the same side shouts about the same one again. */
	static final int MOST = 24;
	static final long STANDS = 20L * 60, AGAIN = 20L * 60;
	/** Those told know where you were for this long (ticks). */
	static final long TOLD_TICKS = 20L * 20;
	/** A keep: within this of its hall across (blocks), this far below and above it. */
	static final double KEEP_ACROSS = Castle.KEEP_DEPTH * 0.5 + 2.0, KEEP_BELOW = 6.0, KEEP_ABOVE = Castle.KEEP_WALL + 4.0;
	/** Lines each (lang {@code wary.jaymoskingdoms.<shout|pass>.<n>}). */
	static final int SHOUT_LINES = 10, PASS_LINES = 8;

	/** The word one person has: about whom, where they were, their side, when they pass it on and till when it stands. */
	private record Word(UUID player, Vec3 at, String side, long passAt, long until, boolean shouted) {
	}

	private static final Map<UUID, Word> HEARD = new HashMap<>();
	/** When each side last shouted about each player ({@code side|player}). */
	private static final Map<String, Long> SHOUTED = new HashMap<>();

	private SpottedWord() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SpottedWord::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HEARD.clear();
			SHOUTED.clear();
		});
	}

	/** From {@link GuardWatch}: {@code mob} sees {@code player} properly. Where they shouldn't be, the horn or a shout. */
	public static void seen(ServerLevel level, Mob mob, ServerPlayer player) {
		if (!GuardWatch.person(mob) || player.isCreative() || player.isSpectator() || StoryHard.shackled(player)) {
			// ((Andy, 2026-12-18) a captive in chains is right where they're kept, not anywhere they shouldn't be)
			return;
		}
		Faction camp = CampAlarm.camp(mob);
		if (camp != null) {
			if (CampPosts.posted(mob) && !welcome(player, camp) && Barbarians.prey(camp.id(), player) && !CampAlarm.alert(camp.id())) {
				// (Andy's camp posts pick p5) one at a post (a lookout, the gate, a picket, the walk) shouts on a stranger wherever they
				// are, and a lookout blows the horn; those of its side near hear and go to look
				long now = level.getGameTime();
				String key = Comrades.side(mob) + "|" + player.getUUID();
				Long last = SHOUTED.get(key);
				if (last == null || now - last >= AGAIN) {
					SHOUTED.put(key, now);
					Looks.remember(mob, player);
					CampPosts.spotted(level, mob, player);
					hear(level, mob, new Word(player.getUUID(), player.position(), Comrades.side(mob), 0L, now + STANDS, true), now);
				}
			}
			if (!welcome(player, camp) && CampAlarm.onGround(level.getServer(), camp, player) && !CampAlarm.alert(camp.id())) {
				Looks.remember(mob, player);
				CampAlarm.raise(level, mob, player);
			}
			return;
		}
		Faction f = mob instanceof Worker w && w.factionId() >= 0 ? Factions.get(level.getServer(), w.factionId()) : Theft.lawAt(level, mob.blockPosition());
		if (f == null || f.fallen() || !f.type().isRealm() || welcome(player, f)) {
			return;
		}
		if (!Trespass.trespassing(player) && !(level.isDarkOutside() && inKeep(level, f, player))) {
			return;
		}
		String side = Comrades.side(mob);
		long now = level.getGameTime();
		Long last = SHOUTED.get(side + "|" + player.getUUID());
		if (last != null && now - last < AGAIN) {
			return;
		}
		SHOUTED.put(side + "|" + player.getUUID(), now);
		Looks.remember(mob, player);
		Speech.say(level, mob, Component.translatable("wary.jaymoskingdoms.shout." + mob.getRandom().nextInt(SHOUT_LINES)), Speech.RED, SHOUT * 2.0);
		hear(level, mob, new Word(player.getUUID(), player.position(), side, 0L, now + STANDS, true), now);
	}

	/** From {@link Looks}: {@code mob} is set on {@code player}. One of a camp, on its ground, blows the horn if it hasn't gone. */
	static void targeting(ServerLevel level, Mob mob, ServerPlayer player) {
		Faction camp = CampAlarm.camp(mob);
		if (camp != null && !CampAlarm.alert(camp.id()) && !welcome(player, camp) && !CaptiveConduct.heldBy(player, camp.id())
			&& CampAlarm.onGround(level.getServer(), camp, player)) {
			CampAlarm.raise(level, mob, player);
		}
	}

	/** Welcome there: of rank enough in it ({@link Theft#exempt}), or well thought of. */
	private static boolean welcome(ServerPlayer player, Faction f) {
		return Theft.exempt(player, f) || Reputation.get(player, f.id()) >= Trespass.FRIEND_REP;
	}

	/** Whether {@code player} is in realm {@code f}'s keep. */
	static boolean inKeep(ServerLevel level, Faction f, ServerPlayer player) {
		Castle.Keep keep = Factions.keep(level.getServer(), f.id());
		if (keep == null) {
			return false;
		}
		Vec3 hall = Vec3.atBottomCenterOf(keep.hall());
		double dx = player.getX() - hall.x, dz = player.getZ() - hall.z, dy = player.getY() - hall.y;
		return dx * dx + dz * dz <= KEEP_ACROSS * KEEP_ACROSS && dy >= -KEEP_BELOW && dy <= KEEP_ABOVE;
	}

	/** {@code who} has the word: it knows where they were, goes to look, and passes it on in a moment. */
	private static void hear(ServerLevel level, Mob who, Word word, long now) {
		HEARD.put(who.getUUID(), new Word(word.player(), word.at(), word.side(), now + PASS_MIN + level.getRandom().nextInt(PASS_MAX - PASS_MIN + 1), word.until(),
			word.shouted()));
		Senses.Track t = Senses.track(who);
		if (t == null) {
			return;
		}
		t.toldWho = word.player();
		t.toldAt = word.at();
		t.toldUntil = now + TOLD_TICKS;
		if (Senses.foeOf(who) == null && !Comrades.busy(who)) {
			Senses.lure(who, word.at(), word.player(), Senses.LOST_LURE);
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 5 != 0 || HEARD.isEmpty() && SHOUTED.isEmpty()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		SHOUTED.values().removeIf(at -> now - at >= AGAIN);
		HEARD.values().removeIf(w -> w.until() <= now);
		List<Map.Entry<UUID, Word>> due = new ArrayList<>();
		for (Map.Entry<UUID, Word> e : HEARD.entrySet()) {
			if (e.getValue().passAt() <= now) {
				due.add(e);
			}
		}
		int told = 0;
		for (Map.Entry<UUID, Word> e : due) {
			Word word = e.getValue();
			e.setValue(new Word(word.player(), word.at(), word.side(), Long.MAX_VALUE, word.until(), true));
			Entity crier = level.getEntity(e.getKey());
			if (!(crier instanceof Mob m) || !m.isAlive() || Downed.isDowned(m)) {
				continue;
			}
			// (the one who spotted them shouted already)
			boolean said = word.shouted();
			for (Mob heard : level.getEntitiesOfClass(Mob.class, new AABB(m.blockPosition()).inflate(SHOUT),
				h -> h != m && h.isAlive() && !Downed.isDowned(h) && !HEARD.containsKey(h.getUUID()) && h.distanceToSqr(m) <= SHOUT * SHOUT
					&& GuardWatch.person(h) && Comrades.side(h).equals(word.side()))) {
				if (told >= MOST) {
					return;
				}
				if (!said) {
					said = true;
					Speech.say(level, m, Component.translatable("wary.jaymoskingdoms.pass." + m.getRandom().nextInt(PASS_LINES)), Speech.RED, SHOUT * 2.0);
				}
				hear(level, heard, new Word(word.player(), word.at(), word.side(), 0L, word.until(), false), now);
				told++;
			}
		}
	}
}
