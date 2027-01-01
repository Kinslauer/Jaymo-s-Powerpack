package com.jaymoskingdoms;

import com.jaymoskingdoms.Temperaments.Temperament;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.world.hunters.Bestiary;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.424) Andy: "you can question downed humanoids, unlocked in the tree, holding [the execution] now has you select
 * either question or kill dragging either left or right. goblins, orcs and players count. different animations for each
 * weapon. and it opens the talk menu with the relevant options."
 *
 * <p>Jaymo's Powers' finisher hold asks {@link #questionable} and, once a player with {@link Skills.Perk#INTERROGATION}
 * turns to question, calls {@link #open} (MCA's talk screen on the one held down, showing only the questions) and
 * {@link #ended} when it's over: let go ({@link Recollections.Kind#SPARED}) or finished. Whether they talk depends on how
 * afraid they are against what their temperament can bear ({@link #FOLDS}); a threat frightens them, and the proud and
 * spiteful sometimes lie about where home is. Players held down get Powers' own answer screen, and their answers come from
 * {@link #playerAnswer}.
 * <p>Andy's picks f1-f4 (2026-12-23, after enRAGE's questioning): fear decides how much they say, built by threats,
 * blows, a shot past the head and their own falling near them, and each gives up only one or two big secrets
 * ({@link #BIG}); a lie about a camp, a strongbox, the stores or a boss's habit is a trap, with the liar's friends waiting
 * where you were sent ({@link #trap}; Interrogation still sees through it); before letting them go you can have their
 * purse, their word or a debt, and a scared one let go may leave his side ({@link Foes#deserts}); and five more questions
 * ({@link #HABIT}, {@link #COIN}, {@link #STORES}, {@link #KIN}, {@link #WHY}).
 * <p>(0.7.424) Andy: "it should be early on the tree, and available in stealth and strength as well". Any one of three
 * perks unlocks it, each with its own edge: Strength's {@link Skills.Perk#ROUGH_QUESTIONS} (threats bite: they frighten
 * more, one more try, and it hurts), Stealth's {@link Skills.Perk#QUIET_WORD} (Powers lets you take the unaware
 * from behind in a choke hold; they never see who held them, so they keep no memory of you; and "Who else is about?"),
 * and Will's {@link Skills.Perk#INTERROGATION} (no lie gets past you, a stare after the threats fail, and "Swear you'll
 * never raise a hand to me").
 */
public final class Questioning {
	// ================================================================================================================
	// Tuning
	/** Threats that fail before they won't be moved by any more. */
	static final int THREATS = 2;
	/** How likely the proud and the spiteful are to send you the wrong way when they do answer. */
	static final float LIE_CHANCE = 0.5F;
	/** Distances told are rounded to this many blocks. */
	static final int ROUND_TO = 50;
	/** Lines for each answer (lang {@code dialogue.chat.jaymoskingdoms.question.<what>.<n>}). */
	static final int LINES = 3;
	/** (Rough Questions) This many more threats may be tried (and each frightens more: {@link #FEAR_ROUGH}). */
	static final int ROUGH_THREATS = 1;
	/** (Interrogation) How likely a stare after the threats fail is to reach even one who'd never talk. */
	static final float STARE_BONUS = 0.35F;
	/** (Quiet Word) How far "who else is about?" counts their own (blocks). */
	static final double ABOUT_RANGE = 48.0;
	/**
	 * Fear decides how much they say (Andy's pick f1, after enRAGE): the fear at which one of each temperament folds. A
	 * coward folds early; the dutiful and the brave fold late, and half of them (by who they are) never do.
	 */
	static final Map<Temperament, Integer> FOLDS = Map.ofEntries(
		Map.entry(Temperament.TIMID, 20), Map.entry(Temperament.KINDHEARTED, 40), Map.entry(Temperament.CHEERFUL, 40),
		Map.entry(Temperament.GREEDY, 45), Map.entry(Temperament.GLOOMY, 50), Map.entry(Temperament.SUSPICIOUS, 60),
		Map.entry(Temperament.DEVOUT, 65), Map.entry(Temperament.HOTHEADED, 70), Map.entry(Temperament.SPITEFUL, 80),
		Map.entry(Temperament.DUTIFUL, 85), Map.entry(Temperament.PROUD, 90), Map.entry(Temperament.BRAVE, 95));
	static final int FOLDS_DEFAULT = 50, NEVER = 1000;
	/**
	 * What builds it: being held down at all (a coward starts afraid), each time you've hurt them before, each of their own
	 * lying beaten near them, a threat, a threat that bites (Rough Questions), your stare (Interrogation), a shot of yours past
	 * their head, and one of their own falling while they watch.
	 */
	static final int FEAR_HELD = 10, FEAR_TIMID = 30, FEAR_HURT = 5, FEAR_HURT_MOST = 20, FEAR_FALLEN = 15, FEAR_FALLEN_MOST = 45, FEAR_THREAT = 25,
		FEAR_ROUGH = 40, FEAR_STARE = 35, FEAR_SHOT = 30, FEAR_FRIEND_FALLS = 20;
	/** How near (blocks) their own must lie or fall to count, and a shot pass. */
	static final double FRIENDS_NEAR = 16.0, SHOT_NEAR = 2.5;
	static final String SHOT_TAG = "jaymoskingdoms.question_shot";
	/** How scared one must be to leave their side when let go, and to give their word without Interrogation (f3). */
	static final int SCARED = 70, OATH_AT = 60;
	/** A debt (f3): for this many days they won't come for you and send word of what's coming. */
	static final int DEBT_DAYS = 5;
	/** A lie's trap (f2): how near the place they sent you springs it, how many wait there, and how many days they wait. */
	static final double TRAP_NEAR = 70.0;
	static final int TRAP_BAND = 4, TRAP_DAYS = 3;
	// ================================================================================================================

	/** The questions on MCA's {@code main} menu (our dialogue data), shown only to the one questioning them. */
	public static final String LEADER = "jaymoskingdoms_q_leader", HOME = "jaymoskingdoms_q_home", THREATEN = "jaymoskingdoms_q_threaten",
		SPARE = "jaymoskingdoms_q_spare", FINISH = "jaymoskingdoms_q_finish", NEARBY = "jaymoskingdoms_q_nearby", STARE = "jaymoskingdoms_q_stare",
		SWEAR = "jaymoskingdoms_q_swear", MOOD = "jaymoskingdoms_q_mood", CAPTAIN = "jaymoskingdoms_q_captain",
		// (0.7.620) one of a Bane's band: the marks that end it (BaneMarks)
		BANE = "jaymoskingdoms_q_bane",
		// (Andy's pick f4) when their boss can be caught, where their side keeps its coin and its stores, who their kin are, why they ride with them
		HABIT = "jaymoskingdoms_q_habit", COIN = "jaymoskingdoms_q_coin", STORES = "jaymoskingdoms_q_stores", KIN = "jaymoskingdoms_q_kin",
		WHY = "jaymoskingdoms_q_why",
		// (d2) where one of their kin who is your foe or rival can be caught
		KIN_HABIT = "jaymoskingdoms_q_kinhabit",
		// (f3) what you can have of them before you let them go: their purse, or a debt
		PURSE = "jaymoskingdoms_q_purse", DEBT = "jaymoskingdoms_q_debt";
	public static final List<String> ANSWERS = List.of(BANE, LEADER, HOME, NEARBY, MOOD, CAPTAIN, HABIT, KIN_HABIT, COIN, STORES, KIN, WHY, THREATEN, STARE, SWEAR,
		PURSE, DEBT, SPARE, FINISH);
	/** The big secrets: each one questioned gives up only one or two of them (f1). */
	static final Set<String> BIG = Set.of(BANE, CAPTAIN, HABIT, KIN_HABIT, COIN, STORES);
	/** The perks that unlock questioning (any one), by key: Strength's, Stealth's, Will's. */
	public static final String ROUGH = "rough_questions", QUIET = "quiet_word", WILL = "interrogation";

	/** Who's questioning whom, and how it's going. */
	private static final class Session {
		final UUID target;
		/** How afraid they are, and the fear at which they fold ({@link #NEVER}: a loyal one who won't). */
		int fear;
		final int folds;
		/** The big secrets they'll still give up. */
		int secrets;
		/** (Quiet Word) Taken from behind: they never saw who held them. */
		final boolean unseen;
		boolean broken, stared;
		int threats;
		final Set<String> asked = new HashSet<>();
		/** Their opening line, once said: asked for again (the client's own ask for the talk), it's the same words. */
		@Nullable Component opening;
		/** Their talk menu has been open for you, and the game time it was last seen open. */
		boolean menuSeen;
		long menuAt;

		Session(UUID target, int fear, int folds, int secrets, boolean unseen) {
			this.target = target;
			this.fear = fear;
			this.folds = folds;
			this.secrets = secrets;
			this.unseen = unseen;
		}

		/** Afraid enough to answer. */
		boolean talks() {
			return fear >= folds;
		}
	}

	/** A lie's trap: who was sent, where, by whose side (its ladder and a camp of it), and the last day they wait. */
	private record Trap(UUID player, BlockPos at, String ladder, int camp, long until) {
	}

	private static final List<Trap> TRAPS = new java.util.ArrayList<>();

	private static final Map<UUID, Session> SESSIONS = new HashMap<>();

	/**
	 * How long (ticks) the talk menu may stay shut before the hold is let go. (2026-12-12 clip) the talk was left
	 * while held in the choke hold, and the hold went on with no talk to end it, leaving you rooted under the execution
	 * camera's bars for up to a minute. Shutting the talk (Esc, Leave, broken off) now lets them go, as use does.
	 */
	static final int MENU_GONE = 20;

	private Questioning() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Questioning::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SESSIONS.clear();
			TRAPS.clear();
		});
		// (f1) one of their own falls while they watch
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((dead, source) -> {
			if (SESSIONS.isEmpty() || !(dead.level() instanceof ServerLevel level)) {
				return;
			}
			for (Map.Entry<UUID, Session> e : SESSIONS.entrySet()) {
				Entity body = level.getEntity(e.getValue().target);
				ServerPlayer player = level.getServer().getPlayerList().getPlayer(e.getKey());
				if (body instanceof LivingEntity held && player != null && body != dead && body.distanceToSqr(dead) <= FRIENDS_NEAR * FRIENDS_NEAR && sameSide(held, dead)) {
					frighten(player, held, e.getValue(), FEAR_FRIEND_FALLS);
				}
			}
		});
	}

	/** Whether {@code a} and {@code b} are of one side: the same ladder, or the same settlement. */
	private static boolean sameSide(LivingEntity a, LivingEntity b) {
		String la = Rivals.of(a);
		if (la != null) {
			return la.equals(Rivals.of(b));
		}
		int fa = Rulers.faction(a);
		return fa >= 0 && fa == Rulers.faction(b);
	}

	/** {@code body} is {@code by} more afraid: if that's what folds them, they say so. */
	private static void frighten(ServerPlayer player, LivingEntity body, Session session, int by) {
		boolean talked = session.talks();
		session.fear += by;
		if (!talked && session.talks()) {
			session.broken = true;
			if (McaCompat.LOADED && active(player, body)) {
				McaBridge.questioningSay(player, body, line("threat.broken", body, player));
			}
		}
	}

	/** (f2) The lies that were traps: whoever was sent comes near the place, and the liar's friends are waiting. */
	private static void traps(MinecraftServer server) {
		if (TRAPS.isEmpty() || server.getTickCount() % 40 != 0) {
			return;
		}
		long today = Deeds.today(server);
		ServerLevel level = Factions.level(server);
		for (java.util.Iterator<Trap> it = TRAPS.iterator(); it.hasNext();) {
			Trap t = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(t.player());
			if (today > t.until()) {
				it.remove();
				continue;
			}
			Faction camp = Factions.get(server, t.camp());
			if (player == null || camp == null || player.level() != level || Raids.horizontal(player.blockPosition(), t.at()) > TRAP_NEAR * TRAP_NEAR) {
				continue;
			}
			it.remove();
			double angle = level.getRandom().nextDouble() * Math.PI * 2.0;
			BlockPos from = player.blockPosition().offset((int)(Math.cos(angle) * 24.0), 0, (int)(Math.sin(angle) * 24.0));
			if (!level.isLoaded(from)) {
				continue;
			}
			net.minecraft.world.entity.Mob first = null;
			for (int i = 0; i < TRAP_BAND; i++) {
				PathfinderMob mob = Sides.fighter(level, t.ladder(), camp, from, player.blockPosition(), 48);
				if (mob != null) {
					mob.addTag(Sides.HUNT_TAG);
					Comrades.aim(mob, player);
					first = first == null ? mob : first;
				}
			}
			if (first != null) {
				Speech.sayTo(level, first, player, Dialects.trShared(first, "dialogue.chat.jaymoskingdoms.question.trap." + level.getRandom().nextInt(LINES)), Speech.RED);
			}
		}
	}

	/** (f2) {@code body} lied to {@code player} about a place: their friends wait at {@code at} these next days. */
	private static void trap(ServerPlayer player, LivingEntity body, BlockPos at) {
		String ladder = Rivals.of(body);
		int camp = Rulers.faction(body);
		if (ladder != null && Rivals.side(ladder).camps && camp >= 0) {
			TRAPS.add(new Trap(player.getUUID(), at.immutable(), ladder, camp, Deeds.today(player.level().getServer()) + TRAP_DAYS));
		}
	}

	/** A questioning whose talk menu was open and has shut: the hold is over, and they're let go. */
	private static void tick(MinecraftServer server) {
		traps(server);
		if (SESSIONS.isEmpty() || !McaCompat.LOADED) {
			return;
		}
		List<ServerPlayer> done = new java.util.ArrayList<>();
		for (Map.Entry<UUID, Session> e : SESSIONS.entrySet()) {
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null) {
				continue;
			}
			Session session = e.getValue();
			Entity body = player.level().getEntity(session.target);
			long now = player.level().getGameTime();
			if (body instanceof LivingEntity held && !session.talks() && now % 5L == 0L) {
				// (f1) a shot of yours past their head
				for (net.minecraft.world.entity.projectile.Projectile shot : player.level().getEntitiesOfClass(net.minecraft.world.entity.projectile.Projectile.class,
					new AABB(held.getEyePosition(), held.getEyePosition()).inflate(SHOT_NEAR), s -> s.getOwner() == player && !s.entityTags().contains(SHOT_TAG))) {
					shot.addTag(SHOT_TAG);
					frighten(player, held, session, FEAR_SHOT);
				}
			}
			if (body != null && McaCompat.interactingWith(body, player)) {
				session.menuSeen = true;
				session.menuAt = now;
			} else if (session.menuSeen && now - session.menuAt > MENU_GONE) {
				done.add(player);
			}
		}
		for (ServerPlayer player : done) {
			// (Powers ends the hold, and calls #ended, which takes the session off)
			PowersCompat.questionDone(player, false);
			SESSIONS.remove(player.getUUID());
		}
	}

	/** {@code body} can be questioned (Powers asks; a player can too, but Powers handles that itself): one of MCA's grown villagers. */
	public static boolean questionable(LivingEntity body) {
		return McaCompat.LOADED && McaBridge.questionable(body);
	}

	/** {@code player}'s rank in the questioning perk {@code key}. */
	private static boolean has(ServerPlayer player, String key) {
		return Skills.rank(player, key) > 0;
	}

	/**
	 * {@code player} holds {@code body} down and turns to question them ({@code unseen}: taken from behind, Quiet Word):
	 * MCA's talk screen, with only the questions.
	 */
	public static void open(ServerPlayer player, LivingEntity body, boolean unseen) {
		Temperament t = Temperaments.of(body);
		long who = body.getUUID().getLeastSignificantBits();
		// (f1) a loyal one may never talk: half the dutiful and the brave, by who they are
		int folds = (t == Temperament.DUTIFUL || t == Temperament.BRAVE) && (who & 2L) == 0L ? NEVER : t == null ? FOLDS_DEFAULT : FOLDS.getOrDefault(t, FOLDS_DEFAULT);
		int fear = t == Temperament.TIMID ? FEAR_TIMID : t == Temperament.BRAVE ? 0 : FEAR_HELD;
		PeopleLedger.Tie tie = PeopleLedger.tie(body, player);
		fear += tie == null ? 0 : Math.min(FEAR_HURT_MOST, tie.hurts() * FEAR_HURT);
		int fallen = body.level().getEntitiesOfClass(LivingEntity.class, body.getBoundingBox().inflate(FRIENDS_NEAR),
			e -> e != body && Downed.isDowned(e) && sameSide(body, e)).size();
		fear += Math.min(FEAR_FALLEN_MOST, fallen * FEAR_FALLEN);
		SESSIONS.put(player.getUUID(), new Session(body.getUUID(), fear, folds, 1 + (int)(who & 1L), unseen));
		if (McaCompat.LOADED) {
			McaBridge.openQuestioning(player, body);
		}
	}

	/** The questioning of {@code body} by {@code player} is over: they were let go ({@code spared}) or finished. */
	public static void ended(ServerPlayer player, LivingEntity body, boolean spared) {
		Session session = SESSIONS.remove(player.getUUID());
		if (McaCompat.LOADED) {
			McaBridge.closeQuestioning(player, body);
		}
		if (session == null || !session.target.equals(body.getUUID()) || !body.isAlive()) {
			return;
		}
		if (session.unseen) {
			// (Quiet Word) they never saw who it was
			return;
		}
		if (!session.asked.isEmpty()) {
			Recollections.remember(body, player, Recollections.Kind.QUESTIONED, Component.empty());
		}
		if (spared) {
			// (0.7.431) a captain remembers being let go
			Captains.spared(player, body, !session.asked.isEmpty());
			Recollections.remember(body, player, Recollections.Kind.SPARED, Component.empty());
			SparedMemory.letGo(player, body);
			if (session.fear >= SCARED && session.talks()) {
				// (f3) a scared one let go may leave his side, and take a kinsman or a friend with him
				Foes.deserts(body, player);
			}
		}
	}

	/** {@code player} is questioning {@code body} now. */
	public static boolean active(ServerPlayer player, LivingEntity body) {
		Session session = SESSIONS.get(player.getUUID());
		return session != null && session.target.equals(body.getUUID());
	}

	/** {@code player} holds {@code body} from behind for questioning (Quiet Word's choke hold): they face away from you. */
	public static boolean heldFromBehind(ServerPlayer player, LivingEntity body) {
		Session session = SESSIONS.get(player.getUUID());
		return session != null && session.unseen && session.target.equals(body.getUUID());
	}

	/** {@code answer} is one of the questions, and {@code player} may still ask it of {@code body}. */
	public static boolean offers(ServerPlayer player, LivingEntity body, String answer) {
		Session session = SESSIONS.get(player.getUUID());
		if (session == null || !session.target.equals(body.getUUID())) {
			return false;
		}
		return switch (answer) {
			case THREATEN -> !session.talks() && session.threats < threats(player);
			case STARE -> has(player, WILL) && !session.talks() && !session.stared && session.threats >= threats(player);
			case NEARBY -> has(player, QUIET) && !session.asked.contains(answer);
			// (f3) their word: Interrogation's, or anyone's from one scared enough
			case SWEAR -> (has(player, WILL) || session.fear >= OATH_AT && session.talks()) && !session.asked.contains(answer);
			// (f4) of one of a side with camps
			case COIN, STORES -> !session.asked.contains(answer) && campSide(body) != null;
			case HABIT -> !session.asked.contains(answer) && boss(body) != null;
			case KIN_HABIT -> !session.asked.contains(answer) && kinFoe(player, body) != null;
			case KIN, WHY -> !session.asked.contains(answer);
			// (f3) what they'll give to be let go, once they're talking
			case PURSE, DEBT -> session.talks() && !session.unseen && !session.asked.contains(answer);
			// (0.7.425) one of a tribe's: what their king thinks of you (Tribes)
			case MOOD -> Tribes.of(body) != null && !session.asked.contains(answer);
			// (0.7.431) one of a tribe's: what their captain fears, while there's something you don't know (Captains)
			case CAPTAIN -> !session.asked.contains(answer) && Captains.asks(player, body);
			// (0.7.620) one of a Bane's band who knows one of its marks
			case BANE -> !session.asked.contains(answer) && BaneMarks.asks(body);
			default -> !session.asked.contains(answer);
		};
	}

	/** Threats {@code player} may try (Rough Questions: one more). */
	private static int threats(ServerPlayer player) {
		return THREATS + (has(player, ROUGH) ? ROUGH_THREATS : 0);
	}

	/** {@code body}'s side's ladder, if it's a side with camps (and so a strongbox and stores: {@link Sides}); else null. */
	private static @Nullable String campSide(LivingEntity body) {
		String ladder = Rivals.of(body);
		return ladder != null && Rivals.side(ladder).camps ? ladder : null;
	}

	/** The boss {@code body} could tell of: a captain of their side who is about in the world (not themselves), or their settlement's ruler; else null. */
	private static @Nullable LivingEntity boss(LivingEntity body) {
		if (!(body.level() instanceof ServerLevel level)) {
			return null;
		}
		String ladder = Rivals.of(body);
		if (ladder != null) {
			for (Captains.Captain c : Captains.of(level.getServer(), ladder)) {
				Entity e = c.body().isPresent() ? level.getEntity(c.body().get()) : null;
				if (e instanceof LivingEntity l && l != body && l.isAlive()) {
					return l;
				}
			}
			return null;
		}
		Faction f = Factions.get(level.getServer(), Rulers.faction(body));
		PathfinderMob ruler = f == null ? null : Rulers.of(level, f);
		return ruler != null && ruler != body && ruler.isAlive() ? ruler : null;
	}

	/** One of {@code body}'s kin who is {@code player}'s foe or rival and alive (d2): their id in the people ledger, or null. */
	private static @Nullable UUID kinFoe(ServerPlayer player, LivingEntity body) {
		PeopleLedger ledger = PeopleLedger.get(player.level().getServer());
		UUID life = Recollections.life(player);
		for (String[] kin : McaCompat.family(body)) {
			UUID id;
			try {
				id = UUID.fromString(kin[0]);
			} catch (IllegalArgumentException bad) {
				continue;
			}
			PeopleLedger.Person p = ledger.person(id);
			PeopleLedger.Tie t = p == null || p.dead() ? null : p.ties().get(life);
			if (t != null && (t.step() > 0 || p.is(PeopleLedger.RIVAL))) {
				return id;
			}
		}
		return null;
	}

	/** The opening line of the one held down: they beg, glare or spit, as their temperament has it. */
	public static Component opening(ServerPlayer player, LivingEntity body) {
		Session session = SESSIONS.get(player.getUUID());
		if (session != null && session.target.equals(body.getUUID()) && session.opening != null) {
			// (the same words: the talk box leaves a line said again as it is)
			return session.opening;
		}
		String mood = session != null && session.talks() ? "afraid" : "defiant";
		Component line = line("opening." + mood, body, player);
		if (session != null && session.target.equals(body.getUUID())) {
			session.opening = line;
		}
		return line;
	}

	/**
	 * {@code player} picked {@code answer} on {@code body}'s menu while questioning them: what they say, or null for
	 * nothing more (spared or finished: Powers ends the hold).
	 */
	static @Nullable Component answer(ServerPlayer player, LivingEntity body, String answer) {
		Session session = SESSIONS.get(player.getUUID());
		if (session == null || !session.target.equals(body.getUUID())) {
			return null;
		}
		switch (answer) {
			case SPARE -> {
				PowersCompat.questionDone(player, false);
				return null;
			}
			case FINISH -> {
				PowersCompat.questionDone(player, true);
				return null;
			}
			case THREATEN -> {
				session.threats++;
				boolean rough = has(player, ROUGH);
				if (rough && body.level() instanceof ServerLevel level) {
					// (Rough Questions) it bites: a cry, and the hurt shows (no harm done that could finish them)
					level.broadcastEntityEvent(body, (byte) 2);
					level.playSound(null, body.getX(), body.getY(), body.getZ(), net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_WEAK,
						net.minecraft.sounds.SoundSource.PLAYERS, 0.8F, 0.8F);
				}
				// (f1) each threat frightens them, one that bites the more; they fold when they're afraid enough
				session.fear += rough ? FEAR_ROUGH : FEAR_THREAT;
				if (session.talks()) {
					session.broken = true;
					return line(rough ? "threat.rough_broken" : "threat.broken", body, player);
				}
				return line(session.threats >= threats(player) ? "threat.never" : "threat.held", body, player);
			}
			case STARE -> {
				// (Interrogation) the threats failed; your eyes don't
				session.stared = true;
				session.fear += FEAR_STARE;
				if (session.talks() || session.folds == NEVER && body.getRandom().nextFloat() < STARE_BONUS) {
					// (it reaches even a loyal one, now and then)
					session.fear = Math.max(session.fear, session.folds);
					session.broken = true;
					return line("stare.broken", body, player);
				}
				return line("stare.held", body, player);
			}
			default -> {
			}
		}
		if (!session.talks()) {
			return line("refuse", body, player);
		}
		session.asked.add(answer);
		ServerLevel level = (ServerLevel) body.level();
		if (BIG.contains(answer)) {
			// (f1) each one gives up only one or two big secrets
			if (session.secrets <= 0) {
				return line("enough", body, player);
			}
			session.secrets--;
		}
		// (Interrogation) no lie gets past you
		Temperament temper = Temperaments.of(body);
		boolean lies = !has(player, WILL) && !Liars.honest(body) && (temper == Temperament.PROUD || temper == Temperament.SPITEFUL) && body.getRandom().nextFloat() < LIE_CHANCE;
		if (PURSE.equals(answer)) {
			// (f3) their purse for their life: the more afraid, the more of it (the greedy part with least)
			int coins = Math.clamp((8 + session.fear / 4) / (temper == Temperament.GREEDY ? 2 : 1), 4, 48);
			net.minecraft.world.item.ItemStack purse = new net.minecraft.world.item.ItemStack(com.jaymoskingdoms.money.MoneyItems.COPPER_BIT, coins);
			if (!player.getInventory().add(purse)) {
				player.drop(purse, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			level.playSound(null, body.getX(), body.getY(), body.getZ(), net.minecraft.sounds.SoundEvents.CHAIN_PLACE, net.minecraft.sounds.SoundSource.PLAYERS, 0.7F, 1.4F);
			PeopleLedger.dealt(body, player, Foes.PURSE);
			return line("purse", body, player, Component.literal(Integer.toString(coins)));
		}
		if (DEBT.equals(answer)) {
			// (f3) they owe you: for some days they won't come for you, and send word of what's coming
			long until = Deeds.today(level.getServer()) + DEBT_DAYS;
			PeopleLedger.change(body, player, Foes.OWES_YOU, t -> t.withTruce(Math.max(t.truce(), until)).marked(Foes.OWES));
			return line("debt", body, player);
		}
		if (KIN.equals(answer)) {
			// (f4) their family, by name (never a lie: they'd not think to)
			List<String[]> family = McaCompat.family(body);
			if (family.isEmpty()) {
				return line("kin.none", body, player);
			}
			StringBuilder names = new StringBuilder();
			for (int i = 0; i < Math.min(3, family.size()); i++) {
				names.append(i == 0 ? "" : ", ").append(family.get(i)[1]);
			}
			return line("kin.some", body, player, Component.literal(names.toString()));
		}
		if (WHY.equals(answer)) {
			// (f4) why they ride with them: what holds them there says what would make them leave
			return line("why." + (temper == null ? "born" : switch (temper) {
				case GREEDY -> "coin";
				case TIMID, GLOOMY -> "fear";
				case DUTIFUL, DEVOUT -> "oath";
				case PROUD, BRAVE, HOTHEADED -> "glory";
				case SPITEFUL, SUSPICIOUS -> "grudge";
				default -> "born";
			}), body, player);
		}
		if (COIN.equals(answer) || STORES.equals(answer)) {
			// (f4) where their side keeps its coin, or its stores: few of them know; a lie is a trap (f2)
			String ladder = campSide(body);
			Faction keeps = ladder == null ? null : Sides.keeps(level.getServer(), ladder, COIN.equals(answer));
			if (keeps == null || !Sides.knows(body) && !lies) {
				return line("keeps.unknown", body, player);
			}
			BlockPos at = keeps.seat();
			if (lies) {
				at = wrongPlace(level, body, ladder, keeps);
				trap(player, body, at);
			}
			return line(COIN.equals(answer) ? "keeps.coin" : "keeps.stores", body, player, distance(body, at), way(body, at, false));
		}
		if (HABIT.equals(answer)) {
			// (f4) when their boss can be caught: one of his habits, now on your People page; a lie is a place where his friends wait (f2)
			LivingEntity boss = boss(body);
			if (boss == null) {
				return line("habit.none", body, player);
			}
			if (lies) {
				String ladder = campSide(body);
				Faction camp = Factions.get(level.getServer(), Rulers.faction(body));
				BlockPos at = ladder == null || camp == null ? body.blockPosition() : wrongPlace(level, body, ladder, camp);
				trap(player, body, at);
				return line("habit.lie", body, player, boss.getName(), distance(body, at), way(body, at, false));
			}
			PeopleLedger.dealt(boss, player, Foes.HEARD_OF);
			return FoeHabits.tell(level, player, boss.getUUID()) ? line("habit.told", body, player, boss.getName()) : line("habit.none", body, player);
		}
		if (KIN_HABIT.equals(answer)) {
			// (d2) one of their kin is your foe or rival: where that one can be caught, now on your People page (a liar says they don't know)
			UUID kin = kinFoe(player, body);
			PeopleLedger.Person p = kin == null ? null : PeopleLedger.get(level.getServer()).person(kin);
			if (p == null) {
				return line("kin.none", body, player);
			}
			Component name = Component.literal(p.name());
			return !lies && FoeHabits.tell(level, player, kin) ? line("habit.told", body, player, name) : line("kinhabit.none", body, player, name);
		}
		if (SWEAR.equals(answer)) {
			Recollections.remember(body, player, Recollections.Kind.SWORE, Component.empty());
			return line("swear", body, player);
		}
		if (body instanceof Worker w) {
			// (0.7.425) what they let slip of their kind goes in your bestiary
			Bestiary.note(player, w.role(), Bestiary.TOLD);
		}
		if (BANE.equals(answer)) {
			// (0.7.620) each perk gets something of its own: Rough Questions and Interrogation its place, Quiet Word two that aren't
			return BaneMarks.questioned(player, body, lies, has(player, ROUGH), session.unseen || has(player, QUIET), has(player, WILL));
		}
		if (CAPTAIN.equals(answer)) {
			// (0.7.431) a fear or weakness of one of their captains, now in your journal (a lie isn't)
			return Captains.questioned(player, body, lies);
		}
		if (MOOD.equals(answer)) {
			// (0.7.425) the tribe's grudge, as they'd put it
			String tribe = Tribes.of(body);
			return tribe == null ? line("leader.none", body, player) : Tribes.mood(player, tribe, body);
		}
		Faction faction = Factions.get(level.getServer(), Rulers.faction(body));
		if (LEADER.equals(answer)) {
			if (faction == null) {
				return line("leader.none", body, player);
			}
			Component name = leaderName(level, faction);
			return name == null ? line("leader.empty", body, player, faction.name())
				: line(faction.type() == FactionType.BARBARIAN ? "leader.camp" : "leader.realm", body, player, name, faction.name());
		}
		if (HOME.equals(answer)) {
			if (faction == null) {
				return line("home.none", body, player);
			}
			if (lies && faction.type() == FactionType.BARBARIAN) {
				// (f2) a lie about a camp is a trap: the way they send you, their friends are waiting
				double dx = faction.seat().getX() - body.getX(), dz = faction.seat().getZ() - body.getZ();
				trap(player, body, BlockPos.containing(body.getX() - dx, body.getY(), body.getZ() - dz));
			}
			return line(faction.type() == FactionType.BARBARIAN ? "home.camp" : "home.realm", body, player, distance(body, faction.seat()),
				way(body, faction.seat(), lies), faction.name());
		}
		if (NEARBY.equals(answer)) {
			// (Quiet Word) their own within shouting distance, and how many of them guards
			int faction_ = Rulers.faction(body);
			int folk = 0, guards = 0;
			if (faction_ >= 0) {
				for (Entity e : level.getEntities(body, new AABB(body.blockPosition()).inflate(ABOUT_RANGE), e -> e instanceof Worker w && e.isAlive()
					&& w.factionId() == faction_)) {
					folk++;
					if (((Worker) e).role() == Folk.GUARD || ((Worker) e).role() == Folk.ARCHER) {
						guards++;
					}
				}
			}
			if (lies) {
				folk = folk * 3 + 4;
				guards = guards * 3 + 2;
			}
			return folk == 0 ? line("nearby.none", body, player)
				: line("nearby.some", body, player, Component.literal(Integer.toString(folk)), Component.literal(Integer.toString(guards)));
		}
		return null;
	}

	/** (f2) A place {@code body} would lie about: another of their side's camps than {@code real}, or with only one, as far off the other way. */
	private static BlockPos wrongPlace(ServerLevel level, LivingEntity body, String ladder, Faction real) {
		for (Faction f : Rivals.camps(level.getServer(), ladder)) {
			if (f.id() != real.id()) {
				return f.seat();
			}
		}
		double dx = real.seat().getX() - body.getX(), dz = real.seat().getZ() - body.getZ();
		if (dx * dx + dz * dz < 100.0 * 100.0) {
			// (they're standing in it: somewhere a way off, then)
			dx = 180.0;
			dz = 120.0;
		}
		return BlockPos.containing(body.getX() - dx, body.getY(), body.getZ() - dz);
	}

	/** About how far {@code to} is from {@code from}, rounded to {@link #ROUND_TO}. */
	private static Component distance(Entity from, BlockPos to) {
		double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
		return Component.literal(Integer.toString(Math.max(ROUND_TO, Math.round((float) Math.sqrt(dx * dx + dz * dz) / ROUND_TO) * ROUND_TO)));
	}

	/** The compass way from {@code from} to {@code to} ({@code lies}: the opposite way). */
	private static Component way(Entity from, BlockPos to, boolean lies) {
		double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
		int way = Math.floorMod(Math.round((float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) / 45.0F) + (lies ? 4 : 0), 8);
		return Component.translatable("dialogue.chat.jaymoskingdoms.question.way." + way);
	}

	/**
	 * (0.7.424) A player held down for questioning by {@code asker} answers {@code what} ("leader" or "home") from Powers'
	 * answer screen: the truth of their realm, or ({@code lie}) a likely lie. Null for anything else.
	 */
	public static @Nullable Component playerAnswer(ServerPlayer asker, ServerPlayer held, String what, boolean lie) {
		ServerLevel level = held.level();
		Faction faction = Factions.of(level.getServer(), held.getUUID());
		if (lie) {
			// (another realm's, or none at all)
			List<Faction> others = new java.util.ArrayList<>();
			for (Faction f : Factions.all(level.getServer())) {
				if (!f.fallen() && f.type() != FactionType.BARBARIAN && (faction == null || f.id() != faction.id())) {
					others.add(f);
				}
			}
			faction = others.isEmpty() ? null : others.get(held.getRandom().nextInt(others.size()));
		}
		String key = "dialogue.chat.jaymoskingdoms.question.player.";
		if ("leader".equals(what)) {
			if (faction == null) {
				return Component.translatable(key + "leader.none");
			}
			Component name = leaderName(level, faction);
			return name == null ? Component.translatable(key + "leader.empty", faction.name()) : Component.translatable(key + "leader.realm", name, faction.name());
		}
		if ("home".equals(what)) {
			if (faction == null) {
				return Component.translatable(key + "home.none");
			}
			return Component.translatable(key + "home.realm", distance(held, faction.seat()), way(held, faction.seat(), lie && held.getRandom().nextBoolean()),
				faction.name());
		}
		return null;
	}

	/** (From MCA's menu) {@code player} picked {@code answer} while questioning {@code body}: their reply on the screen. */
	public static void select(ServerPlayer player, LivingEntity body, String answer) {
		Component line = answer(player, body, answer);
		if (line != null && McaCompat.LOADED && active(player, body)) {
			McaBridge.questioningSay(player, body, line);
		}
	}

	/** Who rules {@code faction}: a player by the name they go by, or the ruler in the world, or null. */
	private static @Nullable Component leaderName(ServerLevel level, Faction faction) {
		if (faction.leader().isPresent()) {
			return Post.nameOf(level.getServer(), faction.leader().get());
		}
		PathfinderMob ruler = Rulers.of(level, faction);
		return ruler != null ? ruler.getDisplayName() : null;
	}

	private static Component line(String what, LivingEntity body, ServerPlayer player, Object... args) {
		Object[] all = new Object[args.length + 1];
		all[0] = Recollections.nameTo(player, body);
		System.arraycopy(args, 0, all, 1, args.length);
		// (0.7.490) an orc or a goblin answers in its own dialect
		return Dialects.trShared(body, "dialogue.chat.jaymoskingdoms.question." + what + "." + body.getRandom().nextInt(LINES), all);
	}
}
