package com.jaymoskingdoms.fight.pathing;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.behavior.PositionTracker;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.pathfinder.Path;
import org.jspecify.annotations.Nullable;

/**
 * How often a villager (MCA's too) may have a walk searched for where the game walks it ({@code MoveToTargetSink}, through
 * {@code WalkSearchSinkMixin}). Many things set a villager's walk again and again whatever became of the last one: the
 * brave going at a monster every half second ({@link TakeCover}), the brave sent to where an attack was cried every two
 * seconds ({@link Frights}), a parent following a running child, MCA's own tasks. Each new walk was a whole search, and one
 * that finds no way is the dearest there is: the Deck at night, a big town with its risen dead walking, fell 5 to 14
 * seconds behind on these.
 * <ul>
 * <li>A walk to a block, or after someone, whose search just failed isn't searched again for {@link #FAILED_TICKS}: it
 * fails at once, as the failed search did (the walk is dropped and the game's note that it can't be reached stays), and the
 * game's fallback search for somewhere on the way there isn't made either. Someone followed is known by who they are, not
 * the block they stand on, so a monster out of reach that keeps moving isn't searched for again at each step. The last
 * {@link #KEPT} failures are kept per villager, each with its own time, so two walks it can't make, set by turns, are both
 * held back. A search that found a way part of the way (not none) is only held back while the villager is still about
 * where that search began ({@link #MOVED}): one that walked that part and got nearer is searched for again from there.</li>
 * <li>A walk after someone (a monster, a child) is searched at most once every {@link #FOLLOW_TICKS}, starting or
 * following them as they move; in between it keeps the way it has, or waits.</li>
 * </ul>
 * Only walks to a block or after someone are held back: MCA's own many-spot walks are its own business. Kept per villager,
 * weakly (gone with the villager), and forgotten when the server stops.
 */
public final class WalkSearches {
	/** A failed walk isn't searched again for this long (ticks); someone followed is searched for at most this often. */
	public static final long FAILED_TICKS = 60L, FOLLOW_TICKS = 20L;
	/** How many failed walks are kept per villager. */
	private static final int KEPT = 4;
	/** How far (squared, blocks) a villager must have gone from where a search that found part of the way began. */
	private static final double MOVED = 4.0;

	/** What may be done with a walk the game would search for now. */
	public enum Ask {
		/** Search as ever. */
		SEARCH,
		/** The same walk failed just now: it fails again without a search. */
		FAILED,
		/** Someone followed, searched for too lately: the way it has is kept, or the walk waits. */
		WAIT
	}

	/**
	 * A walk whose search failed: to block {@code at}, or after the entity {@code entity} (its id; -1 for a block), searched
	 * from {@code from} on tick {@code time}; {@code none}: no way at all was found (not part of the way).
	 */
	private record Failed(BlockPos at, int entity, BlockPos from, boolean none, long time) {
	}

	/** The walks whose search failed lately, and when someone was last searched for. */
	private static final class Last {
		final List<Failed> failed = new ArrayList<>(KEPT);
		long followed;
		boolean everFollowed;
	}

	private static final Map<Mob, Last> LAST = new WeakHashMap<>();

	private WalkSearches() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST.clear());
	}

	/** {@code mob}'s searches are held back: a villager's, walking to a block or after someone. */
	private static boolean held(Mob mob, WalkTarget walk) {
		if (!(mob instanceof Villager) || mob.level().isClientSide()) {
			return false;
		}
		Class<? extends PositionTracker> kind = walk.getTarget().getClass();
		return kind == BlockPosTracker.class || kind == EntityTracker.class;
	}

	/** Who {@code walk} is after (its id), or -1 for a walk to a block. */
	private static int entityOf(WalkTarget walk) {
		return walk.getTarget() instanceof EntityTracker t ? t.getEntity().getId() : -1;
	}

	/** {@code f} is a failure of the walk to {@code at} (a block: {@code entity} -1) or after {@code entity}. */
	private static boolean same(Failed f, @Nullable BlockPos at, int entity) {
		return entity >= 0 ? f.entity() == entity : f.entity() < 0 && f.at().equals(at);
	}

	/**
	 * The failure of {@code mob}'s walk to {@code at} (a block: {@code entity} -1) or after {@code entity} that still holds
	 * on tick {@code now}: within {@link #FAILED_TICKS}, and for one that found part of the way, with {@code mob} still about
	 * where that search began. Null if none does.
	 */
	private static @Nullable Failed holding(Mob mob, @Nullable BlockPos at, int entity, long now) {
		if (mob.level().isClientSide()) {
			return null;
		}
		Last last = LAST.get(mob);
		if (last == null) {
			return null;
		}
		for (Failed f : last.failed) {
			if (same(f, at, entity) && now >= f.time() && now - f.time() < FAILED_TICKS
				&& (f.none() || mob.blockPosition().distSqr(f.from()) <= MOVED)) {
				return f;
			}
		}
		return null;
	}

	/** What may be done with {@code mob}'s walk {@code walk} on tick {@code now}, which would be searched for now. */
	public static Ask ask(Mob mob, WalkTarget walk, long now) {
		if (!held(mob, walk)) {
			return Ask.SEARCH;
		}
		Last last = LAST.get(mob);
		if (last == null) {
			return Ask.SEARCH;
		}
		int entity = entityOf(walk);
		if (holding(mob, entity < 0 ? walk.getTarget().currentBlockPosition() : null, entity, now) != null) {
			return Ask.FAILED;
		}
		if (entity >= 0 && last.everFollowed && now >= last.followed && now - last.followed < FOLLOW_TICKS) {
			return Ask.WAIT;
		}
		return Ask.SEARCH;
	}

	/** When the search for {@code mob}'s walk {@code walk} failed, if it's one {@link #ask} turns away; else {@code now}. */
	public static long failedSince(Mob mob, WalkTarget walk, long now) {
		int entity = entityOf(walk);
		Failed f = holding(mob, entity < 0 ? walk.getTarget().currentBlockPosition() : null, entity, now);
		return f != null ? f.time() : now;
	}

	/** {@code mob}'s last walk after {@code who} failed lately: a walk after them now would be turned away ({@link #ask}). */
	public static boolean failedLately(Mob mob, Entity who, long now) {
		return holding(mob, null, who.getId(), now) != null;
	}

	/** {@code mob}'s last walk to {@code at} failed lately: a walk there now would be turned away ({@link #ask}). */
	public static boolean failedLately(Mob mob, BlockPos at, long now) {
		return holding(mob, at, -1, now) != null;
	}

	/** {@code mob}'s walk {@code walk} was searched for to {@code to} on tick {@code now}, and {@code path} found. */
	public static void searched(Mob mob, WalkTarget walk, BlockPos to, @Nullable Path path, long now) {
		if (!held(mob, walk)) {
			return;
		}
		Last last = LAST.computeIfAbsent(mob, k -> new Last());
		int entity = entityOf(walk);
		if (entity >= 0) {
			last.followed = now;
			last.everFollowed = true;
		}
		BlockPos at = to.immutable();
		// (this walk's old failure goes, found or failed again; so do the stale ones)
		last.failed.removeIf(f -> same(f, at, entity) || now < f.time() || now - f.time() >= FAILED_TICKS);
		if (path == null || !path.canReach()) {
			if (last.failed.size() >= KEPT) {
				last.failed.remove(0);
			}
			last.failed.add(new Failed(at, entity, mob.blockPosition(), path == null, now));
		}
	}
}
