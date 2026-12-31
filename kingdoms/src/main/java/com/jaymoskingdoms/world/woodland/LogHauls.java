package com.jaymoskingdoms.world.woodland;

import com.jaymoskingdoms.Aliens;
import com.jaymoskingdoms.Captives;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.Construction;
import com.jaymoskingdoms.Currency;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Followers;
import com.jaymoskingdoms.Gatherers;
import com.jaymoskingdoms.HomesteadTrades;
import com.jaymoskingdoms.Lumberjacks;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.NpcPockets;
import com.jaymoskingdoms.Professions;
import com.jaymoskingdoms.Recollections;
import com.jaymoskingdoms.Routines;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.WaterAsks;
import com.jaymoskingdoms.Worker;
import com.jaymoskingdoms.Workers;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.money.PurseContents;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Folk carrying felled logs (Andy's log-carry picks n1 and n2, 2026-12-22), by {@link LogCarry}'s own limits:
 * <ul>
 * <li><b>Home whole</b> (n1): a town's woodcutter ({@link Gatherers}) and a farmstead's lumberjack ({@link Lumberjacks}) no
 * longer break the tree they fell into an armful. It lies where it fell; they take it up (on the shoulder if it's light
 * enough for them, else by the end nearer home) and carry it home: to the town's stores ({@link Builders#depot}), to the
 * lumberjack's woodpile. Too long for one, they call a free neighbour to take its other end ({@link #HELP_RANGE}) and wait
 * a little for them; with none, they drag it. Home, they set it down and saw it up into the logs they always brought.
 * Stuck on the way ({@link #STUCK_TICKS}), or losing hold of it too often, they saw it up where it lies and carry the
 * armful home as before. Woodcutters, guards and builders carry as Might 40, other grown folk as Might 20 ({@link #folkSteps}).</li>
 * <li><b>"Give me a hand"</b> (n2, {@link Hails.Act#GIVE_HAND}): hailed by a player holding a log, or standing by one that
 * lies there, a grown townsperson takes its other end and follows the player's lead until it's set down. A companion
 * always helps ({@link Followers#takesOrders}); one who likes you ({@link #LIKE_HEARTS}) and isn't busy helps for nothing;
 * anyone else wants a coin ({@link #COIN_BITS}, a bit, into their purse).</li>
 * </ul>
 * A hauler's or helper's brain waits while they're at it ({@link #brainStep}); their main hand is emptied for the log and
 * given back after.
 */
public final class LogHauls {
	/** How a haul ended: still going; sawn up at home; sawn up where it lay (the armful still to go home); the log lost. */
	public enum End {
		GOING, HOME, AWAY, LOST
	}

	/** A felled tree has this long (ticks) to come to rest lying before it's sawn up where it is (caught leaning, say). */
	static final int SETTLE_MOST = 200;
	/** Close enough (blocks across) to where they'd hold it to take hold. */
	static final double TAKE_REACH = 1.6;
	/** And no further above or below the ground it lies on than this (blocks). */
	static final double TAKE_RISE = 1.5;
	/** A neighbour this near (blocks) is asked to take the other end; waited for this long (ticks) before it's dragged alone. */
	static final double HELP_RANGE = 24.0;
	static final int HELP_WAIT = 300;
	/** Home: within this (blocks across) of where it goes. */
	public static final double HOME_REACH = 3.0;
	/** No nearer for this long (ticks) and they give up and saw it up where it lies; or after losing hold this many times. */
	static final int STUCK_TICKS = 400, REGRIPS = 3;
	/** Sawing it up: ticks to start, per log, at most; a stroke this often. */
	static final int SAW_BASE = 20, SAW_PER_LOG = 3, SAW_MOST = 200, SAW_STROKE = 8;
	/** Set down: this long (ticks) at most for it to reach the ground before it's sawn anyway. */
	static final int LOWER_MOST = 40;
	/** Walking speed (of their own: the log slows it), and a helper's catching up. */
	static final double WALK = 0.6, CATCH_UP = 0.9;
	/** The lead stops for a helper this far (blocks) off where they should be, and walks on once they're this close. */
	static final double WAIT_GAP = 0.8, GO_GAP = 0.35;
	/** A helper within this of where they should be stands; further than {@link #PATH_GAP}, they find a way round. */
	static final double STAND_GAP = 0.2, PATH_GAP = 2.5;
	/** A hailed helper waits this long (ticks) at the log for you to take it up. A coin's worth (bits) for one who wants paying. */
	public static final int READY_WAIT = 600, COIN_BITS = 1;
	/** MCA hearts at which a townsperson likes you enough to lend a hand for nothing (as to spare you water). */
	public static final int LIKE_HEARTS = WaterAsks.SPARE_HEARTS;
	/** A tree to lend a hand with lies this near you (blocks). */
	static final double ASK_REACH = 6.0;
	public static final int LINES = 3;

	private static final int SETTLE = 0, FETCH = 1, WAIT_HELP = 2, HOMEWARD = 3, SAW = 4;

	/** A folk's log on its way home. */
	public static final class Haul {
		final PathfinderMob mob;
		final FallingTree tree;
		final Supplier<BlockPos> home;
		final Consumer<ItemStack> into;
		public int phase = SETTLE;
		public long since, sawFrom, sawUntil, improvedAt;
		public double best = Double.MAX_VALUE;
		int regrips;
		boolean away;
		@Nullable public Help help;
		ItemStack kept = ItemStack.EMPTY;
		End end = End.GOING;

		Haul(PathfinderMob mob, FallingTree tree, Supplier<BlockPos> home, Consumer<ItemStack> into, long now) {
			this.mob = mob;
			this.tree = tree;
			this.home = home;
			this.into = into;
			this.since = now;
			this.improvedAt = now;
		}

		public End end() {
			return this.end;
		}
	}

	/** Someone lending a hand: walking to the log's other end, then holding it and following their lead's. */
	public static final class Help {
		public final PathfinderMob mob;
		final LivingEntity lead;
		final FallingTree tree;
		final long since;
		boolean held;
		int regrips;
		ItemStack kept = ItemStack.EMPTY;
		boolean over;

		Help(PathfinderMob mob, LivingEntity lead, FallingTree tree, long now) {
			this.mob = mob;
			this.lead = lead;
			this.tree = tree;
			this.since = now;
		}
	}

	private static final Map<PathfinderMob, Haul> HAULS = new IdentityHashMap<>();
	private static final Map<PathfinderMob, Help> HELPS = new IdentityHashMap<>();

	private LogHauls() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (HAULS.isEmpty() && HELPS.isEmpty()) {
				return;
			}
			for (Haul h : List.copyOf(HAULS.values())) {
				if (h.mob.level() instanceof ServerLevel level) {
					haulTick(level, h);
				} else {
					finish(h, End.LOST);
				}
			}
			for (Help h : List.copyOf(HELPS.values())) {
				if (h.mob.level() instanceof ServerLevel level) {
					helpTick(level, h);
				} else {
					stop(h);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Haul h : List.copyOf(HAULS.values())) {
				finish(h, End.LOST);
			}
			for (Help h : List.copyOf(HELPS.values())) {
				stop(h);
			}
		});
	}

	// ---- who carries what ------------------------------------------------------------------------------------------

	/** Strength steps for folk (no Might of their own): woodcutters, guards and builders 2 (Might 40), other grown folk 1 (Might 20), children none. */
	static int folkSteps(LivingEntity who) {
		if (who.isBaby()) {
			return 0;
		}
		return strongTrade(who) ? 2 : 1;
	}

	/** A woodcutter (a town's, or a farmstead's lumberjack), a guard or a builder. */
	public static boolean strongTrade(LivingEntity who) {
		if (who instanceof Worker w) {
			int role = w.role();
			if (role == Folk.WOODCUTTER || role == Folk.GUARD || Folk.isBuilder(role)) {
				return true;
			}
		}
		if (who instanceof PathfinderMob pm && McaCompat.isGuard(pm)) {
			return true;
		}
		if (who instanceof Villager v) {
			int role = Professions.role(v.getVillagerData().profession());
			return role == Folk.WOODCUTTER || Folk.isBuilder(role) || HomesteadTrades.of(v) == HomesteadTrades.LUMBERJACK;
		}
		return false;
	}

	/** {@code mob} is carrying a log home or lending someone a hand with one: its brain waits (from {@code Workers.step} and the folk's own step). */
	public static boolean brainStep(Mob mob) {
		return mob instanceof PathfinderMob pm && (HAULS.containsKey(pm) || HELPS.containsKey(pm));
	}

	/** Whether {@code mob} is at a haul or a hand. */
	public static boolean busy(Entity mob) {
		return mob instanceof PathfinderMob pm && (HAULS.containsKey(pm) || HELPS.containsKey(pm));
	}

	/** Whether {@code h} is still being carried out (false once it's over, or forgotten: the server stopped). */
	public static boolean going(Haul h) {
		return h.end == End.GOING && HAULS.get(h.mob) == h;
	}

	/** Free to lend a neighbour a hand: grown, awake, on their feet, not fighting, hurt or about anything else. */
	public static boolean free(PathfinderMob m) {
		if (!m.isAlive() || m.isBaby() || m.isSleeping() || m.isPassenger() || m.isNoAi() || m.hurtTime > 0 || Downed.isDowned(m)
			|| Captives.bound(m) || busy(m) || LogCarry.holds(m) || Comrades.target(m) != null || McaCompat.busy(m)) {
			return false;
		}
		if (m instanceof Worker w && w.role() >= 0 && !Workers.IDLE.contains(w.task())) {
			return false;
		}
		if (m instanceof Villager v) {
			return Routines.idle(v) && !Routines.busy(v) && !Lumberjacks.busy(v);
		}
		return m instanceof Folk folk && Worker.isWork(folk.role());
	}

	// ---- a woodcutter's tree, home whole ---------------------------------------------------------------------------

	/** The tree {@code cutter} has just brought down at {@code cut} (chopped with no bag to break it into), or null. */
	public static @Nullable FallingTree felled(ServerLevel level, BlockPos cut, LivingEntity cutter) {
		FallingTree found = null;
		for (FallingTree t : level.getEntitiesOfClass(FallingTree.class, new AABB(cut).inflate(2.0), t -> t.isAlive() && t.cutter() == cutter)) {
			if (found == null || t.tickCount < found.tickCount) {
				found = t;
			}
		}
		if (found != null) {
			found.spareCutter();
		}
		return found;
	}

	/**
	 * {@code mob} carries {@code tree} (which they felled) {@code home}, where it's sawn up into {@code into}; see the class
	 * notes. Follow it with {@link #going}; its {@link Haul#end} says how it went.
	 */
	public static Haul haul(ServerLevel level, PathfinderMob mob, FallingTree tree, Supplier<BlockPos> home, Consumer<ItemStack> into) {
		Haul was = HAULS.get(mob);
		if (was != null) {
			finish(was, End.LOST);
		}
		Haul h = new Haul(mob, tree, home, into, level.getGameTime());
		HAULS.put(mob, h);
		return h;
	}

	/** The haul given up (its folk called away): the log set down where it is, left lying. */
	public static void cancel(@Nullable Haul h) {
		if (h != null && HAULS.get(h.mob) == h) {
			finish(h, End.LOST);
		}
	}

	private static void haulTick(ServerLevel level, Haul h) {
		PathfinderMob mob = h.mob;
		long now = level.getGameTime();
		if (!mob.isAlive() || mob.isRemoved() || Downed.isDowned(mob) || mob.isSleeping() || Captives.bound(mob)) {
			finish(h, End.LOST);
			return;
		}
		if (mob.hurtTime > 0 && mob.getLastHurtByMob() != null) {
			// (attacked: they drop it and see to themselves)
			finish(h, End.LOST);
			return;
		}
		FallingTree tree = h.tree;
		if (!tree.isAlive()) {
			finish(h, End.LOST);
			return;
		}
		switch (h.phase) {
			case SETTLE -> {
				if (tree.liftable()) {
					h.phase = FETCH;
					h.since = now;
					h.best = Double.MAX_VALUE;
					h.improvedAt = now;
				} else if (now - h.since > SETTLE_MOST) {
					// (caught leaning, or never came to rest: it's sawn up as it is)
					saw(level, h, true, now);
				}
			}
			case FETCH -> fetch(level, h, now);
			case WAIT_HELP -> {
				LogCarry.Load load = tree.load;
				if (load == null || load.of(mob) == null) {
					lostHold(level, h, now);
					return;
				}
				mob.getNavigation().stop();
				if (load.hands.size() >= 2 || h.help == null || h.help.over || now - h.since > HELP_WAIT) {
					if (load.hands.size() < 2 && h.help != null) {
						// (no one came: they drag it alone)
						stop(h.help);
						h.help = null;
					}
					homeward(h, now);
				}
			}
			case HOMEWARD -> walkHome(level, h, now);
			case SAW -> sawing(level, h, now);
			default -> finish(h, End.LOST);
		}
	}

	/** To the log, and take hold: on the shoulder at its middle if it's light enough, else by the end nearer home. */
	private static void fetch(ServerLevel level, Haul h, long now) {
		PathfinderMob mob = h.mob;
		FallingTree tree = h.tree;
		if (!tree.liftable()) {
			if (tree.load != null && tree.load.of(mob) == null) {
				// (someone else has taken it up: left to them)
				finish(h, End.LOST);
			} else if (now - h.since > SETTLE_MOST) {
				saw(level, h, true, now);
			}
			return;
		}
		float[] span = LogCarry.span(tree.pieces());
		LogCarry.Place lying = new LogCarry.Place(tree.position(), tree.lean(), tree.heading());
		float t;
		if ((int)span[3] <= LogCarry.limit(mob)) {
			t = span[2];
		} else {
			Vec3 home = Vec3.atBottomCenterOf(h.home.get());
			t = LogCarry.pointAt(lying, span[0]).distanceToSqr(home) <= LogCarry.pointAt(lying, span[1]).distanceToSqr(home) ? span[0] : span[1];
		}
		Vec3 hold = LogCarry.pointAt(lying, t);
		double across = across(mob.position(), hold);
		if (across <= TAKE_REACH && Math.abs(mob.getY() - (tree.getY() - 0.5)) <= TAKE_RISE) {
			mob.getNavigation().stop();
			h.kept = emptyHand(mob);
			if (!LogCarry.take(level, tree, mob)) {
				giveHand(mob, h.kept);
				h.kept = ItemStack.EMPTY;
				if (++h.regrips > REGRIPS) {
					saw(level, h, true, now);
				}
				return;
			}
			LogCarry.Load load = tree.load;
			if (load != null && load.far != null) {
				// too long for one: a free neighbour's asked to take its other end
				PathfinderMob helper = neighbour(level, mob);
				if (helper != null) {
					h.help = startHelp(level, helper, mob, tree);
				}
				if (h.help != null) {
					h.phase = WAIT_HELP;
					h.since = now;
					return;
				}
			}
			homeward(h, now);
			return;
		}
		if (progress(h, across, now)) {
			// (no way to it)
			saw(level, h, true, now);
			return;
		}
		if (mob.getNavigation().isDone() || now % 20 == 0) {
			mob.getNavigation().moveTo(hold.x, tree.getY() - 0.5, hold.z, WALK);
		}
	}

	private static void homeward(Haul h, long now) {
		h.phase = HOMEWARD;
		h.since = now;
		h.best = Double.MAX_VALUE;
		h.improvedAt = now;
	}

	/** Carried home, waiting for a helper who falls behind; home, it's set down to be sawn up. */
	private static void walkHome(ServerLevel level, Haul h, long now) {
		PathfinderMob mob = h.mob;
		LogCarry.Load load = h.tree.load;
		if (load == null || load.of(mob) == null) {
			lostHold(level, h, now);
			return;
		}
		BlockPos home = h.home.get();
		Vec3 goal = Vec3.atBottomCenterOf(home);
		double across = across(mob.position(), goal);
		if (across <= HOME_REACH && Math.abs(mob.getY() - goal.y) <= Gatherers.VERTICAL_SLACK) {
			mob.getNavigation().stop();
			LogCarry.letGo(level, h.tree, mob);
			saw(level, h, false, now);
			return;
		}
		if (progress(h, across, now)) {
			// (no way home with it: it's sawn up here, and the armful goes home as it used to)
			LogCarry.letGo(level, h.tree, mob);
			saw(level, h, true, now);
			return;
		}
		Help help = h.help;
		if (help != null && help.held && load.hands.size() >= 2) {
			double gap = gap(load, help.mob, mob);
			if (gap > WAIT_GAP || mob.getNavigation().isDone() && gap > GO_GAP) {
				// (their helper's fallen behind: they wait for them)
				mob.getNavigation().stop();
				h.improvedAt = Math.max(h.improvedAt, now - STUCK_TICKS / 2);
				return;
			}
		}
		if (mob.getNavigation().isDone() || now % 20 == 0) {
			BlockPos leg = Construction.leg(level, mob, home);
			mob.getNavigation().moveTo(leg.getX() + 0.5, leg.getY(), leg.getZ() + 0.5, WALK);
		}
	}

	/** The log's out of their hands on the way: back to it to take it up again (a few times at most). */
	private static void lostHold(ServerLevel level, Haul h, long now) {
		if (h.help != null) {
			stop(h.help);
			h.help = null;
		}
		giveHand(h.mob, h.kept);
		h.kept = ItemStack.EMPTY;
		if (++h.regrips > REGRIPS) {
			saw(level, h, true, now);
			return;
		}
		h.phase = SETTLE;
		h.since = now;
	}

	/** It's set down (or left as it lies) to be sawn up, home or {@code away}. */
	private static void saw(ServerLevel level, Haul h, boolean away, long now) {
		if (h.help != null) {
			stop(h.help);
			h.help = null;
		}
		if (h.tree.load != null && h.tree.load.of(h.mob) != null) {
			LogCarry.letGo(level, h.tree, h.mob);
		}
		h.away = away;
		h.phase = SAW;
		h.sawFrom = now;
		h.sawUntil = 0L;
	}

	private static void sawing(ServerLevel level, Haul h, long now) {
		FallingTree tree = h.tree;
		PathfinderMob mob = h.mob;
		mob.getNavigation().stop();
		if (h.sawUntil == 0L) {
			// (lowered to the ground first)
			if (tree.load != null && now - h.sawFrom < LOWER_MOST) {
				return;
			}
			int logs = FallingTree.logs(tree);
			h.sawUntil = now + Math.min(SAW_MOST, SAW_BASE + SAW_PER_LOG * logs);
		}
		Vec3 at = nearestLog(tree, mob.position());
		mob.getLookControl().setLookAt(at.x, at.y, at.z);
		if (now < h.sawUntil) {
			if ((h.sawUntil - now) % SAW_STROKE == 0) {
				mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.AXE_STRIP, SoundSource.NEUTRAL, 0.7F, 0.8F + level.getRandom().nextFloat() * 0.3F);
			}
			return;
		}
		tree.sawUp(level, h.into);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WOOD_BREAK, SoundSource.NEUTRAL, 0.9F, 0.9F);
		finish(h, h.away ? End.AWAY : End.HOME);
	}

	private static void finish(Haul h, End end) {
		if (HAULS.get(h.mob) == h) {
			HAULS.remove(h.mob);
		}
		if (h.help != null) {
			stop(h.help);
			h.help = null;
		}
		if (h.tree.load != null && h.tree.load.of(h.mob) != null && h.mob.level() instanceof ServerLevel level) {
			LogCarry.letGo(level, h.tree, h.mob);
		}
		giveHand(h.mob, h.kept);
		h.kept = ItemStack.EMPTY;
		h.mob.getNavigation().stop();
		h.end = end;
	}

	/** No nearer {@code across} for {@link #STUCK_TICKS}: true (they're stuck). */
	private static boolean progress(Haul h, double across, long now) {
		if (across < h.best - 0.5) {
			h.best = across;
			h.improvedAt = now;
		}
		return now - h.improvedAt > STUCK_TICKS;
	}

	/** The nearest free neighbour to {@code mob} who'll take the other end. */
	private static @Nullable PathfinderMob neighbour(ServerLevel level, PathfinderMob mob) {
		PathfinderMob best = null;
		double bestD = HELP_RANGE * HELP_RANGE;
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, mob.getBoundingBox().inflate(HELP_RANGE),
			m -> m != mob && (m instanceof Villager || m instanceof Folk) && !McaCompat.isGuard(m) && free(m))) {
			if (m instanceof Folk folk && mob instanceof Worker w && folk.factionId() != w.factionId()) {
				continue;
			}
			double d = m.distanceToSqr(mob);
			if (d < bestD) {
				bestD = d;
				best = m;
			}
		}
		return best;
	}

	// ---- lending a hand ----------------------------------------------------------------------------------------------

	/** {@code helper} goes to take the other end of {@code tree}, which {@code lead} holds (or is about to). Null if they're busy already. */
	public static @Nullable Help startHelp(ServerLevel level, PathfinderMob helper, LivingEntity lead, FallingTree tree) {
		if (HELPS.containsKey(helper) || HAULS.containsKey(helper) || LogCarry.holds(helper)) {
			return null;
		}
		Help h = new Help(helper, lead, tree, level.getGameTime());
		HELPS.put(helper, h);
		return h;
	}

	/** Whether {@code helper} is lending a hand now. */
	public static boolean helping(Entity helper) {
		return helper instanceof PathfinderMob pm && HELPS.containsKey(pm);
	}

	private static void helpTick(ServerLevel level, Help h) {
		PathfinderMob mob = h.mob;
		LivingEntity lead = h.lead;
		FallingTree tree = h.tree;
		long now = level.getGameTime();
		if (!mob.isAlive() || mob.isRemoved() || Downed.isDowned(mob) || mob.isSleeping() || Captives.bound(mob)
			|| mob.hurtTime > 0 && mob.getLastHurtByMob() != null || !lead.isAlive() || lead.isRemoved() || lead.level() != level
			|| !tree.isAlive() || mob.distanceToSqr(lead) > 48.0 * 48.0) {
			stop(h);
			return;
		}
		LogCarry.Load load = tree.load;
		boolean leadHolds = load != null && load.of(lead) != null;
		if (h.held) {
			LogCarry.Hand mine = load == null ? null : load.of(mob);
			if (mine == null) {
				// (it was pulled out of their grip: back to it, a few times at most)
				h.held = false;
				giveHand(mob, h.kept);
				h.kept = ItemStack.EMPTY;
				if (++h.regrips > REGRIPS || !leadHolds) {
					stop(h);
				}
				return;
			}
			if (!leadHolds) {
				// (set down: their part's done)
				stop(h);
				return;
			}
			follow(level, h, load, mine, load.of(lead));
			return;
		}
		// to the end of it furthest from their lead, and take hold once the lead has it
		if (now - h.since > READY_WAIT && !leadHolds) {
			stop(h);
			return;
		}
		LogCarry.Place place = load != null && load.last != null ? load.last : new LogCarry.Place(tree.position(), tree.lean(), tree.heading());
		float[] span = LogCarry.span(tree.pieces());
		Vec3 lo = LogCarry.pointAt(place, span[0]), hi = LogCarry.pointAt(place, span[1]);
		Vec3 end = lo.distanceToSqr(lead.position()) >= hi.distanceToSqr(lead.position()) ? lo : hi;
		double across = across(mob.position(), end);
		if (across <= TAKE_REACH && Math.abs(mob.getY() - (end.y - 0.5)) <= TAKE_RISE + 1.5) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(lead);
			if (!leadHolds) {
				return;
			}
			h.kept = emptyHand(mob);
			if (LogCarry.take(level, tree, mob)) {
				h.held = true;
				return;
			}
			giveHand(mob, h.kept);
			h.kept = ItemStack.EMPTY;
			if (++h.regrips > REGRIPS) {
				stop(h);
			}
			return;
		}
		if (across <= PATH_GAP && mob.getNavigation().isDone()) {
			// (a path counts as walked a block short of where it goes, which can be just out of reach: the last step straight to it)
			mob.getMoveControl().setWantedPosition(end.x, mob.getY(), end.z, CATCH_UP);
		} else if (mob.getNavigation().isDone() || now % 10 == 0) {
			mob.getNavigation().moveTo(end.x, place.pos().y - 0.5, end.z, CATCH_UP);
		}
	}

	/**
	 * Holding their end, they keep it the log's length from their lead's grip, along the way it runs now (like a cart behind
	 * a horse): stepping after them, or back from them when they come on.
	 */
	private static void follow(ServerLevel level, Help h, LogCarry.Load load, LogCarry.Hand mine, LogCarry.Hand lead) {
		PathfinderMob mob = h.mob;
		Vec3 gl = LogCarry.grip(lead.who, lead.hold, lead.who.position(), lead.who.getYRot());
		Vec3 gm = LogCarry.grip(mob, mine.hold, mob.position(), mob.getYRot());
		double length = Math.abs(mine.target - lead.target);
		double dx = gm.x - gl.x, dz = gm.z - gl.z;
		double d = Math.sqrt(dx * dx + dz * dz);
		if (d < 1.0E-3) {
			return;
		}
		double wantX = gl.x + dx / d * length, wantZ = gl.z + dz / d * length;
		double tx = mob.getX() + (wantX - gm.x), tz = mob.getZ() + (wantZ - gm.z);
		double off = Math.abs(d - length);
		if (off <= STAND_GAP) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(gl.x, gl.y, gl.z);
		} else if (off <= PATH_GAP) {
			mob.getNavigation().stop();
			mob.getMoveControl().setWantedPosition(tx, mob.getY(), tz, CATCH_UP);
		} else if (mob.getNavigation().isDone() || level.getGameTime() % 10 == 0) {
			mob.getNavigation().moveTo(tx, mob.getY(), tz, CATCH_UP);
		}
	}

	/** How far {@code helper}'s grip is off the log's length from {@code lead}'s (blocks). */
	static double gap(LogCarry.Load load, LivingEntity helper, LivingEntity lead) {
		LogCarry.Hand a = load.of(helper), b = load.of(lead);
		if (a == null || b == null) {
			return 0.0;
		}
		Vec3 ga = LogCarry.grip(a.who, a.hold, a.who.position(), a.who.getYRot());
		Vec3 gb = LogCarry.grip(b.who, b.hold, b.who.position(), b.who.getYRot());
		double dx = ga.x - gb.x, dz = ga.z - gb.z;
		return Math.abs(Math.sqrt(dx * dx + dz * dz) - Math.abs(a.target - b.target));
	}

	private static void stop(Help h) {
		if (HELPS.get(h.mob) == h) {
			HELPS.remove(h.mob);
		}
		h.over = true;
		FallingTree tree = h.tree;
		if (tree.load != null && tree.load.of(h.mob) != null && h.mob.level() instanceof ServerLevel level) {
			LogCarry.letGo(level, tree, h.mob);
		}
		giveHand(h.mob, h.kept);
		h.kept = ItemStack.EMPTY;
		h.mob.getNavigation().stop();
	}

	// ---- "Give me a hand" ----------------------------------------------------------------------------------------------

	/** The log {@code player} wants a hand with: the one they hold, else the nearest that lies there to be taken up. */
	public static @Nullable FallingTree logFor(ServerPlayer player) {
		FallingTree held = LogCarry.held(player);
		if (held != null) {
			return held;
		}
		if (!(player.level() instanceof ServerLevel level)) {
			return null;
		}
		FallingTree best = null;
		double bestD = ASK_REACH * ASK_REACH;
		for (FallingTree t : FallingTree.lyingNear(level, player.position(), ASK_REACH)) {
			if (!t.liftable()) {
				continue;
			}
			float[] span = LogCarry.span(t.pieces());
			LogCarry.Place lying = new LogCarry.Place(t.position(), t.lean(), t.heading());
			double along = Mth.clamp(LogCarry.project(lying, player.position()), span[0], span[1]);
			double d = LogCarry.pointAt(lying, (float)along).distanceToSqr(player.position());
			if (d < bestD) {
				bestD = d;
				best = t;
			}
		}
		return best;
	}

	/** {@code player} can ask {@code mob} for a hand: a grown townsperson, about, with a log by {@code player} that has room for them. */
	public static boolean handOffered(ServerPlayer player, LivingEntity mob) {
		if (!(mob instanceof Villager v) || !v.isAlive() || v.isBaby() || v.isSleeping() || Downed.isDowned(v) || Captives.bound(v) || busy(v)
			|| LogCarry.holds(v)) {
			return false;
		}
		FallingTree tree = logFor(player);
		if (tree == null) {
			return false;
		}
		float[] span = LogCarry.span(tree.pieces());
		if (span[1] - span[0] < LogCarry.APART) {
			// (too short for two)
			return false;
		}
		LogCarry.Load load = tree.load;
		return load == null || load.hands.size() < LogCarry.MOST_HANDS && !load.lowering && load.of(player) != null;
	}

	/** {@code player} asked {@code mob} to give them a hand with a log. */
	public static void askHand(ServerLevel level, ServerPlayer player, Mob mob) {
		if (!(mob instanceof Villager v) || !handOffered(player, v)) {
			return;
		}
		FallingTree tree = logFor(player);
		if (tree == null) {
			return;
		}
		boolean companion = Followers.takesOrders(v, player);
		boolean likes = McaCompat.isMca(v) ? McaCompat.heartsOf(v, player) >= LIKE_HEARTS
			: !(Recollections.rememberer(v) && Recollections.refuses(v, player));
		String answer;
		if (companion || likes && free(v)) {
			answer = "yes";
		} else {
			// (busy, or no friend of yours: a coin, and they will)
			Faction f = Aliens.factionOf(level.getServer(), v);
			if (!Money.charge(player, f, (long)COIN_BITS * Currency.BIT.base)) {
				say(level, player, v, "poor");
				return;
			}
			NpcPockets.receive(level, v, PurseContents.EMPTY.with(Currency.BIT, COIN_BITS));
			answer = "paid";
		}
		if (startHelp(level, v, player, tree) == null) {
			say(level, player, v, "no");
			return;
		}
		say(level, player, v, answer);
	}

	private static void say(ServerLevel level, ServerPlayer player, Villager v, String answer) {
		Speech.sayTo(level, v, player, Component.translatable("loghand.jaymoskingdoms." + answer + "." + level.getRandom().nextInt(LINES)),
			answer.equals("poor") || answer.equals("no") ? Speech.YELLOW : Speech.WHITE);
	}

	// ---- bits ------------------------------------------------------------------------------------------------------------

	private static double across(Vec3 a, Vec3 b) {
		double dx = a.x - b.x, dz = a.z - b.z;
		return Math.sqrt(dx * dx + dz * dz);
	}

	private static Vec3 nearestLog(FallingTree tree, Vec3 from) {
		Vec3 best = tree.position();
		double bestD = Double.MAX_VALUE;
		LogCarry.Place place = new LogCarry.Place(tree.position(), tree.lean(), tree.heading());
		for (Vec3 at : LogCarry.logsAt(tree, place)) {
			double d = at.distanceToSqr(from);
			if (d < bestD) {
				bestD = d;
				best = at;
			}
		}
		return best;
	}

	/** The main hand emptied for the log, as a player's must be: what was in it, to give back. */
	private static ItemStack emptyHand(PathfinderMob mob) {
		ItemStack held = mob.getMainHandItem();
		if (held.isEmpty()) {
			return ItemStack.EMPTY;
		}
		mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		return held.copy();
	}

	private static void giveHand(PathfinderMob mob, ItemStack kept) {
		if (!kept.isEmpty() && mob.getMainHandItem().isEmpty()) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, kept);
		}
	}

	/** (tests) Everything forgotten. */
	static void clear() {
		HAULS.clear();
		HELPS.clear();
	}

	/** (tests) The hauls going now. */
	static List<Haul> hauls() {
		return new ArrayList<>(HAULS.values());
	}
}
