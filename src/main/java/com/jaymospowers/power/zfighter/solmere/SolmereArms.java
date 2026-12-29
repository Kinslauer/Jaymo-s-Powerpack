package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.brawl.Brawl;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The {@link Solmeri}'s golden arms, and their pride in them (Andy, 2026-12-24: "they comment on it often, the one source of
 * pride and ego among solmeri"). The power itself, Gravitas, is Kingdoms' ({@code Gravitas}: who has how much, what it is worth,
 * when it shows), reached here by reflection; without Kingdoms there are no Solmeri either.
 * <ul>
 * <li>Two who meet hold out their arms, and the lesser of them looks away or picks a quarrel ({@link #meet});</li>
 * <li>whoever has plates cracked off complains of it, all day ({@link #GRIPES});</li>
 * <li>children show theirs off to a visitor;</li>
 * <li>any grown one will measure arms with a player who has the gold too ({@link #measure});</li>
 * <li>a kind word about them makes the plates catch the light ({@link SolmereTalk}), as winning does.</li>
 * </ul>
 * A player who beat their ruler has it too (Kingdoms' {@code GravitasPlayers}): what it does to Powers' own things is asked here
 * ({@link #strong}, {@link #walls}, {@link #ki}).
 */
public final class SolmereArms {
	/** How near two have to pass to look at each other's arms, and how near a visitor must be for it to be worth doing. */
	static final double PASS = 4.5, SEEN = 16.0, CHILD_SHOWS = 6.0;
	/** Out of this many of their steps, one is a try at it; no two such meetings in the homeland within this many ticks. */
	static final int EVERY = 100, APART = 500;
	/** One with broken plates complains of it about once in this many of their steps, no two of them within so many ticks. */
	static final int GRIPES = 60, GRIPES_APART = 200;
	/** How long the arms stay out for it, and how long before the other one answers (ticks). */
	static final int OUT = 90, ANSWER = 45;
	/** How often the lesser one picks a quarrel instead of looking away. */
	static final float SOUR = 0.35F;

	private static @Nullable Method reach, show, glint, rules, cracked, steady, wake, won, welcome, kindWord, setBack, measured, ringward, flying, lodestone, failing,
		golden, gild, whole, wholeLeft, wholeSpent, wholeWait;

	static {
		if (FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
			try {
				Class<?> gravitas = Class.forName("com.jaymoskingdoms.Gravitas");
				rules = gravitas.getMethod("rules", LivingEntity.class, boolean.class);
				show = gravitas.getMethod("show", LivingEntity.class, int.class);
				glint = gravitas.getMethod("glint", LivingEntity.class);
				cracked = gravitas.getMethod("cracked", Entity.class);
				steady = gravitas.getMethod("steady", LivingEntity.class);
				lodestone = gravitas.getMethod("lodestone", Entity.class);
				Class<?> players = Class.forName("com.jaymoskingdoms.GravitasPlayers");
				wake = players.getMethod("wake", ServerPlayer.class);
				won = players.getMethod("won", ServerPlayer.class, LivingEntity.class);
				setBack = players.getMethod("setBack", ServerPlayer.class);
				measured = players.getMethod("measured", ServerPlayer.class);
				flying = players.getMethod("flying", LivingEntity.class);
				Class<?> kin = Class.forName("com.jaymoskingdoms.SolmeriKin");
				welcome = kin.getMethod("welcome", ServerPlayer.class, boolean.class);
				kindWord = kin.getMethod("kindWord", ServerPlayer.class, LivingEntity.class);
				ringward = kin.getMethod("ringward", Entity.class);
				reach = gravitas.getMethod("reach", LivingEntity.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosPowers.LOGGER.warn("The Solmeri's arms can't be reached", e);
			}
			try {
				Class<?> gravitas = Class.forName("com.jaymoskingdoms.Gravitas"), players = Class.forName("com.jaymoskingdoms.GravitasPlayers");
				golden = gravitas.getMethod("golden", LivingEntity.class);
				gild = gravitas.getMethod("golden", LivingEntity.class, int.class);
				whole = players.getMethod("whole", ServerPlayer.class, int.class);
				wholeLeft = players.getMethod("wholeLeft", ServerPlayer.class);
				wholeSpent = players.getMethod("wholeSpent", ServerPlayer.class);
				wholeWait = players.getMethod("wait", ServerPlayer.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosPowers.LOGGER.debug("The Solmeri's gold covers no whole body (older Kingdoms?)", e);
			}
			try {
				failing = Class.forName("com.jaymoskingdoms.Scourge").getMethod("failing", LivingEntity.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosPowers.LOGGER.debug("Kingdoms has no scourge (older Kingdoms?)", e);
			}
		}
	}

	/** Someone who has still to answer the one who held out their arms: who, what, when (game time). */
	private record Reply(PathfinderMob by, PathfinderMob to, String line, long at) {
	}

	private static @Nullable Reply reply;
	private static long next, nextGripe;

	private SolmereArms() {
	}

	/** The server stopped. */
	static void clear() {
		reply = null;
		next = 0L;
		nextGripe = 0L;
		LOCKS.clear();
	}

	/** How far up {@code e}'s arms the gold goes: 0 the hands to 4 over the shoulder, -1 none. Works on both sides. */
	public static int reach(LivingEntity e) {
		return call(reach, e) instanceof Integer i ? i : -1;
	}

	/** How many walls whoever a player with Gravitas throws goes through, by how far it reaches. */
	private static final int[] WALLS = {1, 2, 2, 3, 4};
	/** What ki costs a player with Gravitas, times. */
	static final float KI = 2.0F;

	/** Whether {@code e} has Gravitas: heavy ground doesn't slow them, and nobody they carry weighs anything. */
	public static boolean strong(@Nullable Entity e) {
		return e instanceof LivingEntity body && reach(body) >= 0;
	}

	/** Whether {@code e} was born a lodestone, dark red bands through the gold (Powers' {@code mortal.gravitas.Lodestones}). Works on both sides. */
	public static boolean lodestone(Entity e) {
		return Boolean.TRUE.equals(call(lodestone, e));
	}

	/**
	 * Whether {@code e}'s gold fails them now: Kingdoms' scourge (the plague that eats the Solmeri's strength) at one of its pulses,
	 * or having taken the gold for good. Their Gravitas moves fail with it ({@code mortal.gravitas.GravitasActs#use}).
	 */
	public static boolean failing(LivingEntity e) {
		return Boolean.TRUE.equals(call(failing, e));
	}

	/** Whether the gold covers {@code e}'s whole body now ({@code mortal.gravitas.WholeGold}). Works on both sides. */
	public static boolean golden(LivingEntity e) {
		return golden != null && Boolean.TRUE.equals(call(golden, e));
	}

	/** The gold covers one of the Solmeri's own for {@code ticks}; with 0 their arms are bare, with less they have their own again. */
	public static void golden(LivingEntity e, int ticks) {
		call(gild, e, ticks);
	}

	/** The gold covers {@code player}'s whole body for {@code ticks}; false if it can't now. */
	public static boolean whole(ServerPlayer player, int ticks) {
		return Boolean.TRUE.equals(call(whole, player, ticks));
	}

	/** Ticks of that left to {@code player} (0: it isn't on), and ticks till it can be again. */
	public static int wholeLeft(ServerPlayer player) {
		return call(wholeLeft, player) instanceof Integer i ? i : 0;
	}

	public static int wholeWait(ServerPlayer player) {
		return call(wholeWait, player) instanceof Integer i ? i : 0;
	}

	/** {@code player} put the rest of it into one blow: it's over. */
	public static void wholeSpent(ServerPlayer player) {
		call(wholeSpent, player);
	}

	/** Whether {@code e}, a player, is up in Gravitas flight now. Works on both sides. */
	public static boolean flying(LivingEntity e) {
		return Boolean.TRUE.equals(call(flying, e));
	}

	/** How many walls somebody {@code by}, a player, throws goes through. */
	public static int walls(@Nullable Entity by) {
		int step = by instanceof Player player && call(steady, player) instanceof Integer i ? i : -1;
		return step < 0 ? 0 : WALLS[Math.min(step, WALLS.length - 1)];
	}

	/** What ki costs {@code player}, times. */
	public static float ki(Player player) {
		return strong(player) ? KI : 1.0F;
	}

	/** Every second: the plates wake in whoever holds the throne, and the lines glow on them and nobody else. */
	static void throne(ServerPlayer player) {
		boolean holds = SolmereThrone.holds(player);
		if (holds) {
			call(wake, player);
		}
		call(rules, player, holds);
		call(welcome, player, SolmereVisitors.welcome(player));
	}

	/** {@code player} beat {@code foe} in a fight they agreed on. */
	static void won(ServerPlayer player, LivingEntity foe) {
		call(won, player, foe);
	}

	/** {@code player} had a kind word for {@code npc}'s arms: nothing goes to a Solmeri's heart faster. */
	static void kindWord(ServerPlayer player, LivingEntity npc) {
		call(kindWord, player, npc);
	}

	/** {@code player} lost to one who came to test them: a step back for a day. */
	static void setBack(ServerPlayer player) {
		call(setBack, player);
	}

	/** Whether {@code player} was born past the ring of sea, which the city thinks little of. */
	static boolean ringward(ServerPlayer player) {
		return Boolean.TRUE.equals(call(ringward, player));
	}

	// ---- measuring arms ---------------------------------------------------------------------------------------------------

	/** How long the two of them strain at it (ticks), and how far apart they may be. */
	static final int LOCK = 60;
	static final double LOCK_NEAR = 6.0;

	/** Two with their arms locked: who, and when one gives (game time). */
	private record Lock(UUID player, long until) {
	}

	private static final Map<PathfinderMob, Lock> LOCKS = new WeakHashMap<>();

	/** Whether {@code player} can measure arms with {@code npc}, a grown one, now. */
	static boolean mayMeasure(ServerPlayer player, PathfinderMob npc) {
		return strong(player) && reach(npc) >= 0 && !Solmeri.child(npc) && !LOCKS.containsKey(npc) && !SolmereDuel.dueling(npc);
	}

	/** Arms locked and no blood: {@code player} against {@code npc}. */
	static void measure(ServerPlayer player, PathfinderMob npc) {
		if (mayMeasure(player, npc)) {
			LOCKS.put(npc, new Lock(player.getUUID(), npc.level().getGameTime() + LOCK));
			show(player, LOCK + OUT);
			show(npc, LOCK + OUT);
			Solmeri.say(npc, Solmeri.line(npc, "measure.begin", 3));
			npc.level().playSound(null, npc.blockPosition(), SoundEvents.ARMOR_EQUIP_GOLD.value(), SoundSource.NEUTRAL, 1.0F, 0.6F);
		}
	}

	/** Whether {@code mob} has its arms locked with a player's; the further the gold goes, the likelier it holds. */
	static boolean locked(ServerLevel level, PathfinderMob mob, long now) {
		Lock lock = LOCKS.get(mob);
		if (lock == null) {
			return false;
		}
		mob.getNavigation().stop();
		if (!(level.getPlayerByUUID(lock.player()) instanceof ServerPlayer player) || !player.isAlive() || player.distanceTo(mob) > LOCK_NEAR) {
			LOCKS.remove(mob);
			Solmeri.say(mob, Solmeri.line(mob, "measure.left", 2));
			return true;
		}
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (now < lock.until()) {
			return true;
		}
		LOCKS.remove(mob);
		int mine = call(steady, player) instanceof Integer i ? i : 0, theirs = reach(mob);
		boolean won = mine > theirs || mine == theirs && mob.getRandom().nextBoolean();
		glint(won ? player : mob);
		Solmeri.say(mob, Solmeri.line(mob, won ? "measure.won" : "measure.lost", 4));
		// (win or lose: it is the straining that does it)
		call(measured, player);
		return true;
	}

	/** Whether {@code e} has plates cracked off today. */
	static boolean broken(LivingEntity e) {
		return call(cracked, e) instanceof Integer i && i > 0;
	}

	static void show(LivingEntity e, int ticks) {
		call(show, e, ticks);
	}

	public static void glint(LivingEntity e) {
		call(glint, e);
	}

	/** The ruler's lines glow while they rule, and go dark while a player holds the throne. */
	static void lines(ServerLevel level, PathfinderMob mob) {
		if (Solmeri.standing(mob) == Solmeri.RULER) {
			call(rules, mob, SolmereThrone.reign(level.getServer()).holder().isEmpty() && !mob.entityTags().contains(SolmereThrone.CALLED_TAG));
		} else {
			call(rules, mob, false);
		}
	}

	private static @Nullable Object call(@Nullable Method method, Object... with) {
		if (method == null) {
			return null;
		}
		try {
			return method.invoke(null, with);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.debug("The Solmeri's arms", e);
			return null;
		}
	}

	/** {@code mob}, with nothing else to do: now and then they hold their arms out to whoever is passing, and the other answers. */
	static void meet(ServerLevel level, PathfinderMob mob, long now) {
		Reply r = reply;
		if (r != null && (now > r.at() + APART || r.by().isRemoved())) {
			// (called away before they could answer)
			reply = null;
		} else if (r != null && r.by() == mob && now >= r.at()) {
			reply = null;
			if (r.to().isAlive() && r.to().level() == level) {
				Solmeri.say(mob, Solmeri.line(mob, r.line(), 4));
				if (r.line().equals("arms.away")) {
					// (they'd rather look at the ground)
					mob.getLookControl().setLookAt(mob.getX() * 2.0 - r.to().getX(), mob.getY(), mob.getZ() * 2.0 - r.to().getZ());
				} else {
					mob.getLookControl().setLookAt(r.to(), 30.0F, 30.0F);
				}
			}
			return;
		}
		if ((now >= nextGripe || nextGripe - now > GRIPES_APART) && mob.getRandom().nextInt(GRIPES) == 0 && broken(mob) && level.getNearestPlayer(mob, SEEN) != null) {
			nextGripe = now + GRIPES_APART;
			show(mob, OUT);
			Solmeri.say(mob, Solmeri.line(mob, "arms.broken", 8));
			return;
		}
		if (now < next && next - now <= APART || mob.getRandom().nextInt(EVERY) != 0 || Brawl.flying(mob) || mob.isSleeping()) {
			return;
		}
		Player seen = level.getNearestPlayer(mob, SEEN);
		int mine = reach(mob);
		if (seen == null || mine < 0) {
			return;
		}
		if (Solmeri.child(mob)) {
			if (mob.distanceTo(seen) <= CHILD_SHOWS) {
				next = now + APART;
				mob.getLookControl().setLookAt(seen, 30.0F, 30.0F);
				show(mob, OUT);
				Solmeri.say(mob, Solmeri.line(mob, "arms.child", 4));
			}
			return;
		}
		for (PathfinderMob other : Solmeri.in(level)) {
			if (other == mob || Solmeri.child(other) || other.isSleeping() || other.getTarget() != null || Brawl.flying(other) || other.distanceTo(mob) > PASS
				|| !other.hasLineOfSight(mob)) {
				continue;
			}
			int theirs = reach(other);
			// (the prouder one begins)
			PathfinderMob proud = theirs > mine ? other : mob, lesser = proud == mob ? other : mob;
			boolean even = theirs == mine;
			next = now + APART;
			for (PathfinderMob one : new PathfinderMob[] {proud, lesser}) {
				one.getNavigation().stop();
				one.getLookControl().setLookAt(one == proud ? lesser : proud, 30.0F, 30.0F);
				show(one, OUT);
			}
			Solmeri.say(proud, Solmeri.line(proud, even ? "arms.even" : "arms.proud", 4));
			reply = new Reply(lesser, proud, even ? "arms.evenly" : mob.getRandom().nextFloat() < SOUR ? "arms.sour" : "arms.away", now + ANSWER);
			return;
		}
	}
}
