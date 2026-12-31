package com.jaymoskingdoms.fight.stealth;

import com.jaymoskingdoms.CaptiveConduct;
import com.jaymoskingdoms.GuardWatch;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's stealth picks m1 and m2 (2026-12-17, from the Assassin's Creed AI video): people search like people.
 * <ul>
 * <li><b>Where they look</b> (m1): a person who fights ({@link GuardWatch#person}) who lost you, or goes to look into you, goes
 * to where you were seen, then to two or three likely hiding places near it ({@link #NEAR} to {@link #FAR} blocks) in the
 * direction you went ({@link #WEDGE} either side; all round a body, which has no direction): tall grass, bushes and leaves
 * ({@link #COVER}), by a door ({@link #DOOR}), round a corner, out of sight of where you were ({@link #CORNER}), and up on a low
 * roof ({@link #ROOF}, which they look up at, {@link LookUps}). The best of them, by how good a hiding place each is. The whole
 * search lasts {@link #TOTAL_LEAST} to {@link #TOTAL_MOST} ticks (15 to 25 s, longer the higher your world tier and the more
 * watchful they are). At a bush they prod it with their weapon; anyone within {@link #FOUND} of them, or of the bush they
 * prod, is found.</li>
 * <li><b>Together</b> (m2): several of one side searching for the same one near the same spot share one plan: the first takes
 * the last-seen spot, the rest each a different hiding place first, then the others no one has looked in yet. After their
 * first spot one calls to another ("Anything?") and is answered ("Nothing here.").</li>
 * </ul>
 * A search that ends finding no one leaves them on edge ({@link OnEdge}). Not saved.
 */
public final class SearchPlans {
	/** Hiding places are looked for this near and far from the last-seen spot (blocks), this wide either side of the way you went. */
	static final double NEAR = 4.0, FAR = 12.0;
	static final double WEDGE = Math.toRadians(60.0);
	/** How many places are tried, and how many hiding places a plan has at most; they lie at least this far apart (blocks). */
	static final int SAMPLES = 40, MOST = 3;
	static final double SPACING = 3.0;
	/** What a hiding place is (bits). */
	static final int COVER = 1, DOOR = 2, CORNER = 4, ROOF = 8;
	/** How good a hiding place each makes. */
	static final int COVER_SCORE = 3, DOOR_SCORE = 2, CORNER_SCORE = 2, ROOF_SCORE = 2;
	/** A low roof: this high over the last-seen spot, at least and at most (blocks). */
	static final double ROOF_LOW = 2.0, ROOF_HIGH = 5.0;
	/** How long (ticks) the whole search lasts, before the world tier and watchfulness; how long they look at each hiding place. */
	static final int TOTAL_LEAST = 300, TOTAL_MOST = 500, SPOT_LOOK = 50;
	/** Anyone this near (blocks) the searcher, or the bush it prods, is found; a bush is prodded this often (ticks). */
	static final double FOUND = 1.6;
	static final int PROD_EVERY = 15;
	/** A shared plan is joined by searchers sent this near its last-seen spot (blocks), and lasts this long after the last joins. */
	static final double SHARE_NEAR = 12.0;
	static final int SHARE_TICKS = 20 * 30;
	/** A searcher calls to another of its plan this near (blocks); the answer comes this long after (ticks). */
	static final double CALL_RANGE = 24.0;
	static final int ANSWER_DELAY = 30;
	/** Lines each (lang {@code wary.jaymoskingdoms.<call|answer|found>.<n>}). */
	static final int CALL_LINES = 8, ANSWER_LINES = 8, FOUND_LINES = 8;

	/** A place to look, and what makes it a hiding place (0: where they were seen). */
	record Spot(Vec3 at, int kind) {
	}

	/** One search shared by a side: whom it's for, where they were seen, the hiding places, and those already taken. */
	private static final class Shared {
		final @Nullable UUID who;
		final String side;
		final Vec3 seen;
		final List<Spot> spots;
		final Set<Spot> taken = new HashSet<>();
		long until;

		Shared(@Nullable UUID who, String side, Vec3 seen, List<Spot> spots) {
			this.who = who;
			this.side = side;
			this.seen = seen;
			this.spots = spots;
		}
	}

	/** One searcher's plan: the places left, whom it's for, whether they were set on them (a hunt), and until when. */
	private static final class Plan {
		final Deque<Spot> left = new ArrayDeque<>();
		final @Nullable UUID who;
		final boolean hunt;
		final long until;
		final Shared shared;
		@Nullable Spot at;
		boolean lookedUp, called;

		Plan(@Nullable UUID who, boolean hunt, long until, Shared shared) {
			this.who = who;
			this.hunt = hunt;
			this.until = until;
			this.shared = shared;
		}
	}

	private record Answer(Mob by, long at) {
	}

	private static final Map<Mob, Plan> PLANS = new WeakHashMap<>();
	private static final List<Shared> SHARED = new ArrayList<>();
	private static final List<Answer> ANSWERS = new ArrayList<>();

	private SearchPlans() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SearchPlans::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PLANS.clear();
			SHARED.clear();
			ANSWERS.clear();
		});
	}

	// ---- making a plan -------------------------------------------------------------------------------------------------

	/**
	 * {@code mob} sets off to look at {@code seen} ({@link Senses#lose}, {@link Senses#lure}, {@link BodyFound}): if it's a
	 * person, the plan of where else to look after. {@code heading} is the way the one sought went (null: all round);
	 * {@code hunt}, whether it was set on them (found, it goes for them) or only suspicious (found, it looks them over).
	 */
	public static void plan(Mob mob, Senses.Track t, Vec3 seen, @Nullable Vec3 heading, @Nullable UUID who, boolean hunt) {
		if (!GuardWatch.person(mob) || !(mob.level() instanceof ServerLevel level)) {
			PLANS.remove(mob);
			return;
		}
		long now = level.getGameTime();
		String side = Comrades.side(mob);
		Shared shared = null;
		for (Shared s : SHARED) {
			if (s.until > now && Objects.equals(s.who, who) && s.side.equals(side) && s.seen.distanceToSqr(seen) < SHARE_NEAR * SHARE_NEAR) {
				shared = s;
				break;
			}
		}
		boolean first = shared == null || noneOn(shared, mob);
		if (shared == null) {
			shared = new Shared(who, side, seen, hiding(level, mob, seen, heading));
			SHARED.add(shared);
		}
		shared.until = now + SHARE_TICKS;
		ServerPlayer sought = who == null || level.getServer() == null ? null : level.getServer().getPlayerList().getPlayer(who);
		double longer = StealthTiers.sharp(sought) * Watchfulness.search(mob);
		long total = Math.round(Mth.lerp(level.getRandom().nextDouble(), TOTAL_LEAST, TOTAL_MOST) * longer);
		Plan plan = new Plan(who, hunt, now + total, shared);
		plan.left.addAll(shared.spots);
		PLANS.put(mob, plan);
		if (first) {
			plan.at = new Spot(seen, 0);
			return;
		}
		// (another is at the last-seen spot already: this one takes a hiding place of its own first)
		if (!take(mob, t, plan)) {
			plan.at = new Spot(seen, 0);
		}
	}

	/** Nobody else is on {@code shared} just now. */
	private static boolean noneOn(Shared shared, Mob mob) {
		for (Map.Entry<Mob, Plan> e : PLANS.entrySet()) {
			if (e.getKey() != mob && e.getValue().shared == shared && e.getKey().isAlive()) {
				return false;
			}
		}
		return true;
	}

	/** {@code mob} was sent to look at {@code spot} for something else (a plain noise): its plan, if any, is dropped. */
	static void drop(Mob mob) {
		PLANS.remove(mob);
	}

	/** Whether {@code mob}'s plan is for {@code who} near {@code spot} (word of them there again needn't start it over). */
	static boolean on(Mob mob, @Nullable UUID who, Vec3 spot) {
		Plan p = PLANS.get(mob);
		return p != null && Objects.equals(p.who, who) && p.shared.seen.distanceToSqr(spot) < SHARE_NEAR * SHARE_NEAR;
	}

	/** The best hiding places round {@code seen}, toward {@code heading} (null: all round). */
	private static List<Spot> hiding(ServerLevel level, Mob mob, Vec3 seen, @Nullable Vec3 heading) {
		RandomSource random = level.getRandom();
		double toward = heading != null && heading.horizontalDistanceSqr() > 1.0E-4 ? Math.atan2(heading.z, heading.x) : Double.NaN;
		Vec3 from = seen.add(0.0, 1.5, 0.0);
		record Found(Spot spot, int score) {
		}
		List<Found> found = new ArrayList<>();
		for (int i = 0; i < SAMPLES; i++) {
			double a = Double.isNaN(toward) ? random.nextDouble() * Mth.TWO_PI : toward + (random.nextDouble() * 2.0 - 1.0) * WEDGE;
			double d = NEAR + random.nextDouble() * (FAR - NEAR);
			BlockPos column = BlockPos.containing(seen.x + Math.cos(a) * d, seen.y, seen.z + Math.sin(a) * d);
			if (!Loaded.made(level, column)) {
				continue;
			}
			for (int dy = (int) ROOF_HIGH; dy >= -3; dy--) {
				BlockPos p = column.above(dy);
				if (!stand(level, p)) {
					continue;
				}
				int kind = 0, score = 0;
				if (BodySight.covered(level, p)) {
					kind |= COVER;
					score += COVER_SCORE;
				}
				if (doorBy(level, p)) {
					kind |= DOOR;
					score += DOOR_SCORE;
				}
				double rise = p.getY() - seen.y;
				if (rise >= ROOF_LOW && rise <= ROOF_HIGH && LookUps.built(level.getBlockState(p.below()))) {
					kind |= ROOF;
					score += ROOF_SCORE;
				}
				Vec3 at = Vec3.atBottomCenterOf(p);
				if (level.clip(new ClipContext(from, at.add(0.0, 1.0, 0.0), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mob)).getType() != HitResult.Type.MISS) {
					kind |= CORNER;
					score += CORNER_SCORE;
				}
				if (score > 0) {
					found.add(new Found(new Spot(at, kind), score));
				}
			}
		}
		found.sort(Comparator.comparingInt(Found::score).reversed());
		List<Spot> out = new ArrayList<>();
		for (Found f : found) {
			if (out.size() >= MOST) {
				break;
			}
			boolean apart = f.spot().at().distanceToSqr(seen) >= 4.0;
			for (Spot s : out) {
				apart &= s.at().distanceToSqr(f.spot().at()) >= SPACING * SPACING;
			}
			if (apart) {
				out.add(f.spot());
			}
		}
		return out;
	}

	private static boolean stand(ServerLevel level, BlockPos p) {
		return level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
			&& level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP) && level.getFluidState(p).isEmpty();
	}

	private static boolean doorBy(ServerLevel level, BlockPos p) {
		for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, 0, -1), p.offset(1, 1, 1))) {
			if (level.getBlockState(q).getBlock() instanceof DoorBlock) {
				return true;
			}
		}
		return false;
	}

	// ---- carrying it out (from Senses.SearchGoal) ---------------------------------------------------------------------

	/**
	 * {@code mob} has looked about one place and found nothing: on to the next of its plan. True if it set off (the search goes
	 * on); false once the plan is done or the time is up.
	 */
	static boolean next(Mob mob, Senses.Track t) {
		Plan p = PLANS.get(mob);
		if (p == null || !(mob.level() instanceof ServerLevel level)) {
			return false;
		}
		if (level.getGameTime() >= p.until) {
			PLANS.remove(mob);
			return false;
		}
		call(level, mob, p);
		if (!take(mob, t, p)) {
			PLANS.remove(mob);
			return false;
		}
		return true;
	}

	/** {@code mob} sets off for the next place of its plan no one else has taken; false if none is left. */
	private static boolean take(Mob mob, Senses.Track t, Plan p) {
		Spot s;
		do {
			s = p.left.poll();
		} while (s != null && p.shared.taken.contains(s));
		if (s == null) {
			return false;
		}
		p.shared.taken.add(s);
		p.at = s;
		p.lookedUp = false;
		t.spot = s.at();
		t.started = true;
		t.walkLeft = Senses.WALK_TICKS;
		t.lookLeft = -1;
		mob.getNavigation().moveTo(s.at().x, s.at().y, s.at().z, Senses.searchSpeed(mob));
		return true;
	}

	/** The search ended and found no one: the plan goes, and {@code mob} is on edge a while ({@link OnEdge}). */
	static void ended(Mob mob) {
		PLANS.remove(mob);
		OnEdge.start(mob);
	}

	/** How long (ticks) {@code mob} looks about where it got to: a hiding place of its plan, {@link #SPOT_LOOK}; else {@code base}. */
	static int lookTicks(Mob mob, int base) {
		Plan p = PLANS.get(mob);
		return p != null && p.at != null && p.at.kind() != 0 ? (int) Math.round(SPOT_LOOK * Watchfulness.search(mob)) : base;
	}

	/**
	 * Looking about a hiding place (each tick from {@link Senses.SearchGoal}): up at a low roof, or prodding a bush with its
	 * weapon. True if it has the look in hand (the usual looking round is left be).
	 */
	static boolean looking(Mob mob) {
		Plan p = PLANS.get(mob);
		if (p == null || p.at == null || !(mob.level() instanceof ServerLevel level)) {
			return false;
		}
		Spot s = p.at;
		if ((s.kind() & ROOF) != 0 && !p.lookedUp) {
			p.lookedUp = true;
			LookUps.lookTo(mob, s.at().add(0.0, 1.0, 0.0));
		}
		if ((s.kind() & COVER) == 0) {
			return false;
		}
		mob.getLookControl().setLookAt(s.at().x, s.at().y + 0.4, s.at().z);
		if (mob.tickCount % PROD_EVERY == 0) {
			mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, BlockPos.containing(s.at()), SoundEvents.SWEET_BERRY_BUSH_BREAK, SoundSource.NEUTRAL, 0.5F, 0.8F + mob.getRandom().nextFloat() * 0.3F);
		}
		return true;
	}

	/** Whether the one {@code mob} is searching for is right by it, or by the bush it is prodding: found, and it acts on it. */
	static boolean check(Mob mob, Senses.Track t) {
		Plan p = PLANS.get(mob);
		if (p == null || p.who == null || mob.tickCount % 5 != 0 || !(mob.level() instanceof ServerLevel level) || level.getServer() == null) {
			return false;
		}
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(p.who);
		if (player == null || player.level() != level || !player.isAlive() || player.isCreative() || player.isSpectator()) {
			return false;
		}
		if (CaptiveConduct.spares(mob, player)) {
			// (Andy, 2026-12-18) a search begun before they were taken, for one now in their chains: given up, quietly
			PLANS.remove(mob);
			t.searching = false;
			t.spot = null;
			return true;
		}
		boolean prodding = p.at != null && (p.at.kind() & COVER) != 0 && t.lookLeft >= 0 && player.position().distanceTo(p.at.at()) <= FOUND;
		if (!prodding && player.distanceTo(mob) > FOUND) {
			return false;
		}
		PLANS.remove(mob);
		t.searching = false;
		t.spot = null;
		Speech.say(level, mob, Component.translatable("wary.jaymoskingdoms.found." + mob.getRandom().nextInt(FOUND_LINES)), Speech.WHITE, Wariness.RANGE);
		if (p.hunt) {
			Comrades.aim(mob, player);
		} else {
			GuardWatch.see(mob, player);
		}
		return true;
	}

	// ---- calling to each other ----------------------------------------------------------------------------------------

	/** Once a plan, after a place found empty: {@code mob} calls to the nearest other searcher of its plan, who answers. */
	private static void call(ServerLevel level, Mob mob, Plan p) {
		if (p.called) {
			return;
		}
		Mob other = null;
		double best = CALL_RANGE * CALL_RANGE;
		for (Map.Entry<Mob, Plan> e : PLANS.entrySet()) {
			Mob m = e.getKey();
			if (m != mob && e.getValue().shared == p.shared && m.isAlive() && m.distanceToSqr(mob) < best) {
				best = m.distanceToSqr(mob);
				other = m;
			}
		}
		if (other == null) {
			return;
		}
		p.called = true;
		Plan theirs = PLANS.get(other);
		if (theirs != null) {
			theirs.called = true;
		}
		Speech.say(level, mob, Component.translatable("wary.jaymoskingdoms.call." + mob.getRandom().nextInt(CALL_LINES)), Speech.WHITE, CALL_RANGE + 8.0);
		ANSWERS.add(new Answer(other, level.getGameTime() + ANSWER_DELAY + mob.getRandom().nextInt(20)));
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 5 != 0) {
			return;
		}
		ServerLevel level = server.overworld();
		long now = level.getGameTime();
		for (Iterator<Answer> it = ANSWERS.iterator(); it.hasNext();) {
			Answer a = it.next();
			Mob by = a.by();
			if (!(by.level() instanceof ServerLevel there) || there.getGameTime() < a.at()) {
				continue;
			}
			it.remove();
			if (by.isAlive() && PLANS.containsKey(by)) {
				Speech.say(there, by, Component.translatable("wary.jaymoskingdoms.answer." + by.getRandom().nextInt(ANSWER_LINES)), Speech.WHITE, CALL_RANGE + 8.0);
			}
		}
		SHARED.removeIf(s -> s.until <= now);
	}
}
