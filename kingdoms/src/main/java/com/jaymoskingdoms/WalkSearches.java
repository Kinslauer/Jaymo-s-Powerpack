package com.jaymoskingdoms;

import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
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
 * <li>A walk to the block whose search just failed (no way, or one that doesn't get there) isn't searched again for
 * {@link #FAILED_TICKS}: it fails at once, as the failed search did (the walk is dropped and the game's note that it
 * can't be reached stays), and the game's fallback search for somewhere on the way there isn't made either.</li>
 * <li>A walk after someone (a monster, a child) is searched at most once every {@link #FOLLOW_TICKS}, starting or
 * following them as they move; in between it keeps the way it has, or waits.</li>
 * </ul>
 * Only walks to a block or after someone are held back: MCA's own many-spot walks are its own business. Kept per villager,
 * weakly (gone with the villager), and forgotten when the server stops.
 */
public final class WalkSearches {
	/** A failed block isn't searched again for this long (ticks); someone followed is searched for at most this often. */
	public static final long FAILED_TICKS = 60L, FOLLOW_TICKS = 20L;

	/** What may be done with a walk the game would search for now. */
	public enum Ask {
		/** Search as ever. */
		SEARCH,
		/** The same block failed just now: it fails again without a search. */
		FAILED,
		/** Someone followed, searched for too lately: the way it has is kept, or the walk waits. */
		WAIT
	}

	/** The block whose search last failed and when, and when someone was last searched for. */
	private static final class Last {
		@Nullable BlockPos failedAt;
		long failedTime;
		long followed;
		boolean everFollowed;
	}

	private static final Map<Mob, Last> LAST = new WeakHashMap<>();

	private WalkSearches() {
	}

	static void register() {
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

	/** What may be done with {@code mob}'s walk {@code walk} on tick {@code now}, which would be searched for now. */
	public static Ask ask(Mob mob, WalkTarget walk, long now) {
		if (!held(mob, walk)) {
			return Ask.SEARCH;
		}
		Last last = LAST.get(mob);
		if (last == null) {
			return Ask.SEARCH;
		}
		if (last.failedAt != null && now >= last.failedTime && now - last.failedTime < FAILED_TICKS
			&& last.failedAt.equals(walk.getTarget().currentBlockPosition())) {
			return Ask.FAILED;
		}
		if (walk.getTarget() instanceof EntityTracker && last.everFollowed && now >= last.followed && now - last.followed < FOLLOW_TICKS) {
			return Ask.WAIT;
		}
		return Ask.SEARCH;
	}

	/** When the search for the block {@code mob} last failed at, if it's the one {@link #ask} turned away; else {@code now}. */
	public static long failedSince(Mob mob, long now) {
		Last last = LAST.get(mob);
		return last != null && last.failedAt != null ? last.failedTime : now;
	}

	/** {@code mob}'s walk {@code walk} was searched for to {@code to} on tick {@code now}, and {@code path} found. */
	public static void searched(Mob mob, WalkTarget walk, BlockPos to, @Nullable Path path, long now) {
		if (!held(mob, walk)) {
			return;
		}
		Last last = LAST.computeIfAbsent(mob, k -> new Last());
		if (walk.getTarget() instanceof EntityTracker) {
			last.followed = now;
			last.everFollowed = true;
		}
		if (path == null || !path.canReach()) {
			last.failedAt = to.immutable();
			last.failedTime = now;
		} else {
			last.failedAt = null;
		}
	}
}
