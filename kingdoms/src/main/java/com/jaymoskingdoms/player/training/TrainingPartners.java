package com.jaymoskingdoms.player.training;

import com.jaymoskingdoms.BetterCombatBridge;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Hails;
import com.jaymoskingdoms.IllagerSites;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.Worker;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.fight.tactics.WeaponSense;
import com.jaymoskingdoms.forms.Duels;
import com.jaymoskingdoms.forms.GuardDrills;
import com.jaymoskingdoms.forms.LessonLadder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's Within picks, 2026-12-14) <b>Training partners</b>: a realm's guard, or a monastery's monk, prior or recluse, will
 * train with you when asked by hail (the Training topic, {@link Hails.Topic#TRAIN}). Three ways, changed by hail at any time:
 * <ul>
 * <li><b>Spar</b> ({@link Hails.Act#TRAIN_SPAR}): they fight you with their own blows ({@link MobCombat}: their weapon's
 * moves, tells, wind-ups and reds, as in any fight, at a real fight's pace with no rest between blows: Andy, 2026-12-17),
 * light at first; "Harder" and "Go easier" change how hard (how much a blow takes).</li>
 * <li><b>Repeat an attack</b> ({@link Hails.Act#TRAIN_REPEAT}): the same blow on the same line, never red and never a
 * feint, at a real fight's pace and lightly, for you to practise stopping it. Asked to
 * ({@link Hails.Act#TRAIN_RIPOSTE}), they riposte each time you parry it, for you to practise parrying that back.</li>
 * <li><b>Just block</b> ({@link Hails.Act#TRAIN_BLOCK}): they stand with their guard up and throw nothing; your blows land
 * soft on their guard, for practising strings.</li>
 * </ul>
 * "That's enough" ({@link Hails.Act#TRAIN_STOP}) ends it, and so does kneeling (crouched and still a second, {@code forms.KneelCall}). Nobody is hurt past {@link #FLOOR} of their health: a blow that
 * would take you there ends the session ("you're spent"), one that would take them there ends it too ("you've the better
 * of me"). Blows between you are no crime ({@link GuardDrills#sparring}), and keep them busy ({@link GuardDrills#busy}).
 * With Jaymo's Powers they train you on its fight whatever its switch for armed people says ({@link DrillBridge}), and coach
 * you as you go ({@code forms.Coaches}); the Within's dummies can fight like them after ({@link #fighterKind}).
 */
public final class TrainingPartners {
	// ---- tuning ----
	/** How far a partner may be when asked (blocks), and how far apart the two of you may get before it's called off. */
	static final double TALK_RANGE = 8.0, LEAVE = 16.0;
	/** Within this (blocks, between you) they throw; further, they close in at this speed. */
	static final double REACH = 2.6, CLOSE_SPEED = 1.0;
	/** Light, steady, hard. */
	static final int LIGHT = 0, STEADY = 1, HARD = 2;
	/** The share of a spar's blow that's taken, by how hard. Every way they fight goes at a real fight's pace, with no rest. */
	static final float[] SPAR_SHARE = {0.25F, 0.5F, 1.0F};
	/** The share of a blow that's taken, either way, while they repeat one attack or take you through a lesson. */
	static final float REPEAT_SHARE = 0.25F;
	/** Just blocking: the share of your blow that comes through their guard. */
	static final float BLOCK_SHARE = 0.1F;
	/** Nobody is taken under this share of their health. */
	static final float FLOOR = 0.3F;
	/** With wasters: their share of a blow's health (Powers' Wasters.SHARE), and the health at which you're beaten. */
	static final float WASTER_SHARE = 0.5F, BEATEN = 2.0F;
	/** The first blow waits this long after they agree (ticks): long enough to see them ready. */
	static final int FIRST_BLOW = 10;
	/** They coach you for this long after each time it's said (ticks). */
	static final int WATCH = 100;
	/** After a session, blows between the two of you land on nothing for this long (ticks). */
	public static final int GRACE = 60;
	/** (Andy's riposte chains pick n3) After a riposte asked for, their next repeated blow waits at least this long (ticks). */
	static final int RIPOSTE_REST = 30;
	/** No line in particular. */
	private static final int ANY_LINE = 2;
	/** How many lines each thing they say has. */
	static final int LINES = 3;

	enum Mode {
		SPAR, REPEAT, BLOCK,
		/** (Andy's Kingdom Come picks t2-t4) the lesson ladder: a veteran or a master takes you up its steps ({@link LessonLadder}). */
		LADDER
	}

	private static final class Session {
		final Mob partner;
		Mode mode;
		int intensity = LIGHT;
		/** The line a repeated attack comes on (-1 low, 0 the middle, 1 high). */
		int line;
		long nextBlow;
		/** Set from the hurt chain, acted on in the tick: you're spent, or they've had enough. */
		boolean spent, yielded;
		/** The ladder: the step being trained ({@link LessonLadder.Step} ordinal), and whether the red blow under way is counted. */
		int step;
		boolean redCounted;
		/** A steered blow has landed since the last finisher: the next finisher closes a steered string. */
		boolean steered;
		/** (Andy's riposte chains pick n3) repeating one attack, they riposte each time you parry it. */
		boolean ripostes;
		/** (Andy's Kingdom Come pick m4) fighting with wasters: what the partner held before they took theirs up (null: not). */
		net.minecraft.world.item.@Nullable ItemStack kept;
		/** They've drawn the blade they carry for it ({@link #armed}). */
		boolean drew;

		Session(Mob partner, Mode mode) {
			this.partner = partner;
			this.mode = mode;
		}
	}

	/** By player. */
	private static final Map<UUID, Session> SESSIONS = new HashMap<>();
	/**
	 * (Andy's pick for the guided first hour, 2026-12-30) The players a tale's lesson is going slower for, once they've been
	 * shown it ({@link LessonSteps}): blows come at {@link #SLOW_PACE} of the pace, with {@link #SLOW_GAP} more between them.
	 */
	private static final java.util.Set<UUID> SLOWED = new java.util.HashSet<>();
	static final float SLOW_PACE = 0.6F;
	static final int SLOW_GAP = 30;
	/** A session just over: the player, their partner, and when the grace ends. */
	private record Ended(UUID partner, long until) {
	}

	private static final Map<UUID, Ended> ENDED = new HashMap<>();

	private TrainingPartners() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TrainingPartners::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Session s = SESSIONS.remove(handler.getPlayer().getUUID());
			if (s != null) {
				standDown(handler.getPlayer(), s);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			SESSIONS.clear();
			ENDED.clear();
			SLOWED.clear();
		});
		// what you did: on the ladder, counted toward its step
		DrillBridge.onLesson((player, e) -> lessonEvent(player, e.getKey(), e.getValue()));
		// a blow still falling as the session ended lands on nothing
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> source.getEntity() == null || !justEnded(entity, source.getEntity()));
	}

	// ---- Jaymo's Powers ----------------------------------------------------------------------------------------------

	/** Tells the partner, on Powers' fight, how to train {@code player} as the session stands. */
	private static void order(ServerPlayer player, Session s) {
		LessonLadder.Step step = s.mode == Mode.LADDER ? LessonLadder.step(s.step) : null;
		String way = switch (s.mode) {
			case SPAR -> "SPAR";
			case REPEAT -> "LINE";
			case BLOCK -> "GIVE";
			case LADDER -> switch (step.way) {
				case GUARD -> "GIVE";
				case FIRM -> "FIRM";
				case CALLED, WHITE -> "LINE";
				case ANY -> "ANY";
				case RED -> "RED";
			};
		};
		float pace = step == null ? 1.0F : step.pace;
		DrillBridge.order(s.partner, player, way, s.line, SLOWED.contains(player.getUUID()) ? pace * SLOW_PACE : pace, s.mode == Mode.REPEAT && s.ripostes);
	}

	// ---- who -------------------------------------------------------------------------------------------------------

	/**
	 * (For Jaymo's Powers' {@code SeenFighting}, by reflection) the kind of fighter {@code e} is, as the Within's dummies
	 * name it: {@code "guard"} (a guard or an archer), {@code "monk"} (a monastery's monk, prior or recluse),
	 * {@code "barbarian"} (a barbarian or their chief); empty for anyone else.
	 */
	public static String fighterKind(Entity e) {
		if (!(e instanceof LivingEntity who)) {
			return "";
		}
		if (Downed.isGuard(who)) {
			return "guard";
		}
		if (monk(who)) {
			return "monk";
		}
		if (who instanceof Worker w && (w.role() == Folk.BARBARIAN || w.role() == Folk.CHIEF)) {
			return "barbarian";
		}
		return "";
	}

	private static boolean monk(LivingEntity who) {
		if (who instanceof Worker w) {
			int role = w.role();
			return role == IllagerSites.MONK || role == IllagerSites.PRIOR || role == IllagerSites.RECLUSE;
		}
		return false;
	}

	/** Whether {@code who} will train with someone who asks: a grown guard or monk, up and about. */
	static boolean partner(LivingEntity who) {
		return who instanceof Mob && who.isAlive() && !who.isBaby() && !Downed.isDowned(who) && (Downed.isGuard(who) || monk(who));
	}

	/** Whether {@code id} (a player, or a partner) is training just now. */
	public static boolean busy(UUID id) {
		if (SESSIONS.isEmpty()) {
			return false;
		}
		if (SESSIONS.containsKey(id)) {
			return true;
		}
		for (Session s : SESSIONS.values()) {
			if (s.partner.getUUID().equals(id)) {
				return true;
			}
		}
		return false;
	}

	/** Whether a blow between {@code a} and {@code b} is training (no crime): a session, or one just over. */
	public static boolean training(Entity a, Entity b) {
		return sessionOf(a, b) != null || justEnded(a, b);
	}

	/** Whether {@code mob} is repeating one attack for someone ({@link MobCombat}: the same move, never red). */
	public static boolean repeating(Mob mob) {
		Session s = sessionOf(mob);
		if (s == null) {
			return false;
		}
		if (s.mode == Mode.LADDER) {
			LessonLadder.Way way = LessonLadder.step(s.step).way;
			return way == LessonLadder.Way.CALLED || way == LessonLadder.Way.WHITE;
		}
		return s.mode == Mode.REPEAT;
	}

	/** The session {@code mob} is training someone in, or null. */
	private static @Nullable Session sessionOf(Mob mob) {
		if (SESSIONS.isEmpty()) {
			return null;
		}
		for (Session s : SESSIONS.values()) {
			if (s.partner == mob) {
				return s;
			}
		}
		return null;
	}

	/** ({@link MobCombat}) Whether {@code mob}'s swing is red: as {@code rolled}, unless a ladder step wants every one red or none. */
	public static boolean red(Mob mob, boolean rolled) {
		Session s = sessionOf(mob);
		if (s == null || s.mode != Mode.LADDER) {
			return rolled;
		}
		return LessonLadder.step(s.step).way == LessonLadder.Way.RED;
	}

	/** ({@link MobCombat#swingTicks}) How much slower than a real fight {@code mob} swings: a ladder step's pace, else 1. */
	public static float pace(Mob mob) {
		Session s = sessionOf(mob);
		return s == null || s.mode != Mode.LADDER ? 1.0F : LessonLadder.step(s.step).pace;
	}

	/** ({@link MobCombat}) {@code mob}'s red swing hit nobody: on the ladder's last step, you stepped out of it. */
	public static void redMissed(Mob mob) {
		if (SESSIONS.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, Session> e : SESSIONS.entrySet()) {
			if (e.getValue().partner == mob && mob.level() instanceof ServerLevel level) {
				ServerPlayer player = level.getServer().getPlayerList().getPlayer(e.getKey());
				if (player != null) {
					lessonEvent(player, mob, "red_missed");
				}
				return;
			}
		}
	}

	/** Whether the session's partner just guards (throws nothing): Just block, or a ladder step for your blows. */
	private static boolean guards(Session s) {
		return s.mode == Mode.BLOCK || s.mode == Mode.LADDER && (LessonLadder.step(s.step).way == LessonLadder.Way.GUARD || LessonLadder.step(s.step).way == LessonLadder.Way.FIRM);
	}

	private static @Nullable Session sessionOf(Entity a, Entity b) {
		if (SESSIONS.isEmpty()) {
			return null;
		}
		Session s = SESSIONS.get(a.getUUID());
		if (s != null && s.partner == b) {
			return s;
		}
		s = SESSIONS.get(b.getUUID());
		return s != null && s.partner == a ? s : null;
	}

	public static boolean active(Entity a, Entity b) {
		return sessionOf(a, b) != null;
	}

	private static boolean justEnded(Entity a, Entity b) {
		if (ENDED.isEmpty()) {
			return false;
		}
		Ended e = ENDED.get(a.getUUID());
		UUID other = b.getUUID();
		if (e == null) {
			e = ENDED.get(b.getUUID());
			other = a.getUUID();
		}
		return e != null && e.partner.equals(other) && a.level().getGameTime() < e.until;
	}

	// ---- hails -----------------------------------------------------------------------------------------------------

	/** The training acts ({@link Hails.Act#hiBit}s) {@code player} can say to {@code who} just now. */
	public static long offered(ServerPlayer player, LivingEntity who) {
		if (!(who instanceof Mob mob)) {
			return 0L;
		}
		Session mine = SESSIONS.get(player.getUUID());
		if (mine != null) {
			if (mine.partner != mob) {
				return 0L;
			}
			long acts = Hails.Act.TRAIN_STOP.hiBit();
			if (partner(mob)) {
				acts |= mine.mode != Mode.SPAR ? Hails.Act.TRAIN_SPAR.hiBit() : 0L;
				acts |= mine.mode != Mode.REPEAT ? Hails.Act.TRAIN_REPEAT.hiBit() : 0L;
				acts |= mine.mode != Mode.BLOCK ? Hails.Act.TRAIN_BLOCK.hiBit() : 0L;
			}
			acts |= mine.mode != Mode.LADDER && LessonLadder.teaches(mob) ? Hails.Act.TRAIN_LADDER.hiBit() : 0L;
			acts |= mine.kept == null && partner(mob) ? Hails.Act.TRAIN_WASTER.hiBit() : 0L;
			if (mine.mode == Mode.REPEAT && partner(mob) && DrillBridge.ripostes()) {
				acts |= mine.ripostes ? Hails.Act.TRAIN_NO_RIPOSTE.hiBit() : Hails.Act.TRAIN_RIPOSTE.hiBit();
			}
			if (mine.mode == Mode.SPAR) {
				acts |= mine.intensity < HARD ? Hails.Act.TRAIN_HARDER.hiBit() : 0L;
				acts |= mine.intensity > LIGHT ? Hails.Act.TRAIN_LIGHTER.hiBit() : 0L;
			}
			return acts;
		}
		boolean partner = partner(mob), teaches = LessonLadder.teaches(mob);
		if (!partner && !teaches || Hails.foe(mob, player) || occupied(player, mob)) {
			return 0L;
		}
		return (partner ? Hails.Act.TRAIN_SPAR.hiBit() | Hails.Act.TRAIN_REPEAT.hiBit() | Hails.Act.TRAIN_BLOCK.hiBit()
			| Hails.Act.TRAIN_WASTER.hiBit() : 0L)
			| (teaches ? Hails.Act.TRAIN_LADDER.hiBit() : 0L);
	}

	/** Whether {@code mob} or {@code player} is caught up in something else: a drill, a duel, a fight, someone else's training. */
	private static boolean occupied(ServerPlayer player, Mob mob) {
		return busy(mob.getUUID()) || GuardDrills.busy(mob.getUUID()) || GuardDrills.busy(player.getUUID()) || Duels.busy(mob.getUUID())
			|| Duels.busy(player.getUUID()) || mob.getTarget() != null && mob.getTarget() != player;
	}

	/** {@code mob} answers training act {@code act} from {@code player}; false if {@code act} isn't one. */
	public static boolean hailed(ServerLevel level, ServerPlayer player, Mob mob, Hails.Act act) {
		if (act.topic != Hails.Topic.TRAIN) {
			return false;
		}
		Session s = SESSIONS.get(player.getUUID());
		if (s != null && s.partner != mob) {
			return true;
		}
		if (act == Hails.Act.TRAIN_LADDER) {
			// (the ladder) only a veteran or a master teaches it, in the yard's hours, and once it's climbed it's done
			if (!LessonLadder.teaches(mob) || mob.distanceTo(player) > TALK_RANGE || Hails.foe(mob, player)) {
				return true;
			}
			String closed = LessonLadder.closed(level);
			if (closed != null) {
				say(level, mob, player, "ladder_" + closed);
				return true;
			}
			if (LessonLadder.place(player, mob) == null) {
				say(level, mob, player, "ladder_climbed");
				return true;
			}
		}
		if (s == null) {
			if (act == Hails.Act.TRAIN_STOP || act == Hails.Act.TRAIN_HARDER || act == Hails.Act.TRAIN_LIGHTER
				|| act == Hails.Act.TRAIN_RIPOSTE || act == Hails.Act.TRAIN_NO_RIPOSTE) {
				return true;
			}
			if (mob.distanceTo(player) > TALK_RANGE || !(act == Hails.Act.TRAIN_LADDER || partner(mob)) || Hails.foe(mob, player)) {
				return true;
			}
			if (occupied(player, mob)) {
				say(level, mob, player, "busy");
				return true;
			}
			s = new Session(mob, Mode.SPAR);
			s.nextBlow = level.getGameTime() + FIRST_BLOW;
			ENDED.remove(player.getUUID());
			SESSIONS.put(player.getUUID(), s);
			armed(level, s);
		}
		switch (act) {
			case TRAIN_SPAR -> into(level, player, s, Mode.SPAR);
			case TRAIN_REPEAT -> into(level, player, s, Mode.REPEAT);
			case TRAIN_BLOCK -> into(level, player, s, Mode.BLOCK);
			case TRAIN_LADDER -> into(level, player, s, Mode.LADDER);
			case TRAIN_WASTER -> wasters(level, player, s);
			case TRAIN_HARDER -> {
				if (s.mode == Mode.SPAR && s.intensity < HARD) {
					s.intensity++;
					say(level, mob, player, "harder." + s.intensity);
				}
			}
			case TRAIN_LIGHTER -> {
				if (s.mode == Mode.SPAR && s.intensity > LIGHT) {
					s.intensity--;
					say(level, mob, player, "lighter." + s.intensity);
				}
			}
			case TRAIN_STOP -> end(level, player, s, "stop");
			case TRAIN_RIPOSTE, TRAIN_NO_RIPOSTE -> {
				if (s.mode == Mode.REPEAT) {
					s.ripostes = act == Hails.Act.TRAIN_RIPOSTE;
					order(player, s);
					say(level, mob, player, s.ripostes ? "riposte_on" : "riposte_off");
				}
			}
			default -> {
			}
		}
		return true;
	}

	/**
	 * (The guided first hour) {@code mob}, one of a tale's people teaching {@code player}, throws one blow over and over, light
	 * and never red, for them to stop: nobody has to ask for it, and it's begun again if it was broken off.
	 */
	static void teach(ServerLevel level, ServerPlayer player, Mob mob) {
		if (SESSIONS.containsKey(player.getUUID()) || !mob.isAlive() || Downed.isDowned(mob) || Downed.isDowned(player) || occupied(player, mob)) {
			return;
		}
		Session s = new Session(mob, Mode.SPAR);
		s.nextBlow = level.getGameTime() + FIRST_BLOW * 4;
		ENDED.remove(player.getUUID());
		SESSIONS.put(player.getUUID(), s);
		armed(level, s);
		into(level, player, s, Mode.REPEAT);
	}

	/** {@code mob} goes slower with {@code player} from now till this lesson of theirs is over ({@link #SLOWED}). */
	static void slow(ServerPlayer player, Mob mob) {
		SLOWED.add(player.getUUID());
		Session s = SESSIONS.get(player.getUUID());
		if (s != null && s.partner == mob) {
			order(player, s);
		}
	}

	/** {@code mob}'s lesson for {@code player} is over: they lower their weapon, without a word (the tale has its own). */
	public static void taught(ServerLevel level, ServerPlayer player, Mob mob) {
		SLOWED.remove(player.getUUID());
		Session s = SESSIONS.get(player.getUUID());
		if (s != null && s.partner == mob) {
			SESSIONS.remove(player.getUUID());
			ENDED.put(player.getUUID(), new Ended(mob.getUUID(), level.getGameTime() + GRACE));
			standDown(player, s);
		}
	}

	/** The session goes over to {@code mode} (or starts in it), and they say so. */
	private static void into(ServerLevel level, ServerPlayer player, Session s, Mode mode) {
		Mob mob = s.partner;
		if (s.mode == Mode.LADDER) {
			uncard(player);
		}
		if (s.mode == Mode.BLOCK || s.mode == Mode.LADDER) {
			PowersCompat.fieryGuarding(mob, false);
		}
		s.mode = mode;
		s.ripostes = false;
		s.nextBlow = Math.max(s.nextBlow, level.getGameTime() + FIRST_BLOW / 2);
		switch (mode) {
			case SPAR -> {
				s.intensity = LIGHT;
				say(level, mob, player, "spar");
			}
			case REPEAT -> {
				s.line = DrillBridge.line(mob, player, ANY_LINE);
				Speech.tell(level, mob, player, Component.translatable("training.jaymoskingdoms.repeat." + mob.getRandom().nextInt(LINES),
					Component.translatable("training.jaymoskingdoms.line." + (s.line > 0 ? "high" : s.line < 0 ? "low" : "middle"))), Speech.GOLD);
			}
			case BLOCK -> {
				mob.setAggressive(false);
				MobCombat.checkBlow(mob);
				PowersCompat.fieryGuarding(mob, true);
				say(level, mob, player, "block");
			}
			case LADDER -> {
				int[] at = LessonLadder.place(player, mob);
				s.step = at == null ? 0 : at[0];
				say(level, mob, player, "ladder_start");
				stepUp(level, player, s, at == null ? 0 : at[1]);
			}
		}
		order(player, s);
	}

	// ---- the ladder ----------------------------------------------------------------------------------------------------

	/** The ladder's step {@link Session#step} begins (or goes on at {@code count}): they set up for it and say what to do. */
	private static void stepUp(ServerLevel level, ServerPlayer player, Session s, int count) {
		Mob mob = s.partner;
		LessonLadder.Step step = LessonLadder.step(s.step);
		PowersCompat.fieryGuarding(mob, false);
		switch (step.way) {
			case GUARD, FIRM -> {
				mob.setAggressive(false);
				MobCombat.checkBlow(mob);
				PowersCompat.fieryGuarding(mob, true);
			}
			case CALLED, WHITE -> {
				s.line = DrillBridge.line(mob, player, ANY_LINE);
			}
			default -> {
			}
		}
		order(player, s);
		say(level, mob, player, "ladder." + step.key());
		if (step.way == LessonLadder.Way.CALLED) {
			callLine(level, player, s);
		}
		LessonLadder.card(player, s.step, count);
		// (a moment to read what's asked before the first blow)
		s.nextBlow = Math.max(s.nextBlow, level.getGameTime() + FIRST_BLOW * 3);
	}

	/** The line they're about to come on, called out: "High!" */
	private static void callLine(ServerLevel level, ServerPlayer player, Session s) {
		say(level, s.partner, player, "call_" + (s.line > 0 ? "high" : s.line < 0 ? "low" : "middle"));
	}

	/** (Powers' {@code Coaching.EVENTS}) {@code player} did {@code what} with {@code who}: on the ladder, a count toward its step, maybe. */
	private static void lessonEvent(ServerPlayer player, LivingEntity who, String what) {
		Session s = SESSIONS.get(player.getUUID());
		if (s == null || who != s.partner || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		if (what.equals("met.block")) {
			// (a tale's parry lesson: only blocked is a miss)
			LessonSteps.blocked(player, who);
		}
		if (s.mode == Mode.REPEAT && s.ripostes && what.equals("met.parry")) {
			// (their next repeated blow waits for the riposte, and a moment to answer it)
			s.nextBlow = Math.max(s.nextBlow, level.getGameTime() + RIPOSTE_REST);
		}
		if (s.mode != Mode.LADDER) {
			return;
		}
		LessonLadder.Step step = LessonLadder.step(s.step);
		boolean red = step.way == LessonLadder.Way.RED;
		if (what.startsWith("steer.")) {
			s.steered = true;
		} else if (what.equals("finisher")) {
			// (a finished string counts only if it was steered)
			boolean steered = s.steered;
			s.steered = false;
			if (!steered) {
				return;
			}
		}
		if (red && s.redCounted || !step.counts(what, s.line)) {
			return;
		}
		s.redCounted = red;
		boolean moved = LessonLadder.count(level, player, s.partner);
		int[] at = LessonLadder.place(player, s.partner);
		if (at == null) {
			end(level, player, s, "ladder_done");
			return;
		}
		if (moved) {
			s.step = at[0];
			stepUp(level, player, s, 0);
		} else if (step.way == LessonLadder.Way.CALLED) {
			// another line each time, called as it changes
			s.line = DrillBridge.line(s.partner, player, s.line);
			order(player, s);
			callLine(level, player, s);
		} else if (step.way == LessonLadder.Way.FIRM) {
			// (a guard can be held on any of the three, whatever they could strike with)
			s.line = Math.floorMod(s.line + 2 + s.partner.getRandom().nextInt(2), 3) - 1;
			order(player, s);
		}
	}

	/** The session is over: they stand down and say {@code line}. */
	private static void end(ServerLevel level, ServerPlayer player, Session s, String line) {
		SESSIONS.remove(player.getUUID());
		ENDED.put(player.getUUID(), new Ended(s.partner.getUUID(), level.getGameTime() + GRACE));
		standDown(player, s);
		if (s.partner.isAlive()) {
			say(level, s.partner, player, line);
		}
	}

	/**
	 * (Andy's Kingdom Come pick m4) "Spar with wasters": the partner hands you one fit for what you hold, if you carry none,
	 * and takes one up themselves till the session ends.
	 */
	private static void wasters(ServerLevel level, ServerPlayer player, Session s) {
		Mob mob = s.partner;
		if (s.kept != null) {
			return;
		}
		boolean seasoned = GuardDrills.isVeteran(mob) || com.jaymoskingdoms.forms.Schools.isMaster(mob);
		ItemStack theirs = com.jaymoskingdoms.forms.Wasters.forHeld(player, seasoned);
		if (!com.jaymoskingdoms.forms.Wasters.carries(player)) {
			ItemStack yours = theirs.copy();
			if (player.getMainHandItem().isEmpty()) {
				player.setItemInHand(InteractionHand.MAIN_HAND, yours);
			} else if (!player.getInventory().add(yours)) {
				player.drop(yours, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.4F, 1.0F);
		}
		s.kept = mob.getMainHandItem().copy();
		mob.setItemInHand(InteractionHand.MAIN_HAND, theirs);
		MobCombat.checkBlow(mob);
		say(level, mob, player, "waster");
		if (s.mode != Mode.SPAR) {
			into(level, player, s, Mode.SPAR);
		}
	}

	private static void standDown(ServerPlayer player, Session s) {
		Mob mob = s.partner;
		if (s.kept != null) {
			// (the waster goes back on the rack: their own weapon in hand again)
			mob.setItemInHand(InteractionHand.MAIN_HAND, s.kept);
			s.kept = null;
		}
		DrillBridge.end(mob);
		DrillBridge.done(player);
		if (s.mode == Mode.LADDER) {
			uncard(player);
		}
		PowersCompat.fieryGuarding(mob, false);
		MobCombat.checkBlow(mob);
		if (mob.getTarget() == player) {
			mob.setTarget(null);
		}
		mob.setAggressive(false);
		mob.getNavigation().stop();
	}

	/** The lesson box goes back to what it had. */
	private static void uncard(ServerPlayer player) {
		DrillBridge.card(player, Component.empty(), Component.empty(), 0, 0);
	}

	private static void say(ServerLevel level, Mob mob, ServerPlayer player, String key) {
		Speech.tell(level, mob, player, Component.translatable("training.jaymoskingdoms." + key + "." + mob.getRandom().nextInt(LINES)), Speech.GOLD);
	}

	// ---- every tick ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!ENDED.isEmpty()) {
			long now = server.overworld().getGameTime();
			ENDED.values().removeIf(e -> now >= e.until);
		}
		if (SESSIONS.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, Session> e : new ArrayList<>(SESSIONS.entrySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Session s = e.getValue();
			Mob mob = s.partner;
			if (player == null) {
				SESSIONS.remove(e.getKey());
				continue;
			}
			ServerLevel level = player.level();
			if (mob.isRemoved() || !mob.isAlive() || mob.level() != level || Downed.isDowned(mob) || !player.isAlive()
				|| Downed.isDowned(player) || mob.distanceTo(player) > LEAVE) {
				end(level, player, s, "called_off");
				continue;
			}
			if (s.spent) {
				end(level, player, s, "spent");
				continue;
			}
			if (s.yielded) {
				end(level, player, s, "yield");
				continue;
			}
			String closed = s.mode == Mode.LADDER ? LessonLadder.closed(level) : null;
			if (closed != null) {
				// (the yard keeps its hours: off to eat, or done for the day; your place on the ladder is kept)
				end(level, player, s, "ladder_" + closed);
				continue;
			}
			if (com.jaymoskingdoms.forms.KneelCall.held(player)) {
				// (Andy, 2026-12-17: "call off spars ... by crouching and kneeling") as "That's enough" does
				end(level, player, s, "stop");
				continue;
			}
			step(level, player, s);
		}
	}

	/**
	 * Whether the partner is ready to go on: a guard off their watch (their hands empty), or an archer, first draws the blade
	 * they carry, so they train you on Powers' strokes. A monk's bare hands stay as they are, and fight as they always did.
	 */
	private static boolean armed(ServerLevel level, Session s) {
		Mob mob = s.partner;
		if (s.kept != null || !DrillBridge.trains() || !Downed.isGuard(mob) || BetterCombatBridge.styled(mob.getMainHandItem())) {
			return true;
		}
		if (WeaponSense.swapping(mob)) {
			return false;
		}
		if (s.drew && !mob.getMainHandItem().isEmpty()) {
			return true; // (it's the best they had)
		}
		s.drew = true;
		return !WeaponSense.drawBlade(level, mob, level.getGameTime()) || BetterCombatBridge.styled(mob.getMainHandItem());
	}

	private static void step(ServerLevel level, ServerPlayer player, Session s) {
		Mob mob = s.partner;
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (!armed(level, s)) {
			return;
		}
		if (level.getGameTime() % 20L == 0L) {
			// (Andy's Kingdom Come pick t1) kept watching the whole session, so they coach your blows too, even just blocking
			DrillBridge.coach(player, mob, WATCH);
		}
		boolean swinging = MobCombat.swinging(mob) || PowersCompat.striking(mob);
		if (mob.distanceTo(player) > REACH) {
			if (!swinging) {
				mob.getNavigation().moveTo(player, CLOSE_SPEED);
			}
			return;
		}
		mob.getNavigation().stop();
		if (guards(s)) {
			mob.setAggressive(false);
			// (with Powers' strokes, their guard is a real one: it has to be kept up)
			BetterCombatBridge.fight(mob, player, false);
			return;
		}
		mob.setAggressive(true);
		long now = level.getGameTime();
		if (swinging || now < s.nextBlow) {
			// (with Powers' strokes, stepping in and guarding between two)
			BetterCombatBridge.fight(mob, player, false);
			return;
		}
		DrillBridge.coach(player, mob, WATCH);
		s.redCounted = false;
		blow(level, mob, player);
		if (MobCombat.swinging(mob) || PowersCompat.striking(mob)) {
			s.nextBlow = now + MobCombat.swingTicks(mob) + (SLOWED.contains(player.getUUID()) ? SLOW_GAP : 0);
		}
	}

	/** {@code mob} throws one of its own blows at {@code player}: its weapon's move, else a plain blow (as any fight has it). */
	private static void blow(ServerLevel level, Mob mob, ServerPlayer player) {
		if (com.jaymoskingdoms.BetterCombatBridge.fight(mob, player, true)) {
			return;
		}
		if (MobCombat.ENABLED) {
			if (MobCombat.handles(mob)) {
				MobCombat.attackTick(mob, player);
			}
			if (!MobCombat.swinging(mob)) {
				MobCombat.plainBlow(mob, player);
			}
			return;
		}
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		mob.doHurtTarget(level, player);
	}

	// ---- damage --------------------------------------------------------------------------------------------------------

	/**
	 * Last of the hurt chain ({@code LivingEntityHurtMixin}): a partner's blow on you lands at the session's share; your blow
	 * on one just blocking mostly meets their guard; and nobody is taken under {@link #FLOOR} (the blow that would ends it).
	 */
	public static float dealt(LivingEntity target, DamageSource source, float amount) {
		if (SESSIONS.isEmpty() || amount <= 0.0F || source.getEntity() == null) {
			return amount;
		}
		Session s = sessionOf(target, source.getEntity());
		if (s == null) {
			return amount;
		}
		if (target == s.partner) {
			if (guards(s) && target.level() instanceof ServerLevel level) {
				if (!BetterCombatBridge.nearby(s.partner)) {
					// (on Powers' strokes a blow that met the guard never gets here: this one went round it)
					PowersCompat.reflexBlock(s.partner, false);
					level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.NEUTRAL, 0.7F, 1.1F);
				}
				amount *= BLOCK_SHARE;
			} else if (s.mode == Mode.REPEAT || s.mode == Mode.LADDER) {
				// (a drill's blows are light both ways, or your third riposte would find them beaten by the first two)
				amount *= REPEAT_SHARE;
			}
		} else {
			amount *= s.mode == Mode.REPEAT || s.mode == Mode.LADDER ? REPEAT_SHARE : SPAR_SHARE[s.intensity];
			if (target instanceof ServerPlayer player) {
				// (a blow that got through: a miss at a tale's lesson they're teaching)
				LessonSteps.missed(player, s.partner);
			}
		}
		if (com.jaymoskingdoms.forms.Wasters.blow(source)) {
			// (Andy's Kingdom Come pick m4) a waster can't take the last of anyone's health (Powers' Wasters): no floor, and the
			// one beaten down to their last bruised heart has lost
			if (target.getHealth() - amount * WASTER_SHARE <= BEATEN) {
				if (target == s.partner) {
					s.yielded = true;
				} else {
					s.spent = true;
				}
			}
			return amount;
		}
		float floor = target.getMaxHealth() * FLOOR;
		if (target.getHealth() - amount > floor) {
			return amount;
		}
		if (target == s.partner) {
			s.yielded = true;
		} else {
			s.spent = true;
		}
		return Math.max(0.0F, target.getHealth() - floor);
	}
}
