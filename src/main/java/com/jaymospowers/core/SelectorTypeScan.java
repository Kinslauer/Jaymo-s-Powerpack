package com.jaymospowers.core;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.entity.EntityTypeTest;

/**
 * Tells a level's entity lookup that the scan it is about to run comes from an {@code @e[type=X]} command selector, so
 * it may answer from its per-type index ({@code EntityTypeIndexMixin}) instead of walking every loaded entity.
 * <p>
 * Only selector scans are let through: their consumer just tests the selector's options and collects the entity, so it
 * never adds or removes entities mid-scan. Other callers keep the vanilla walk, since a consumer that removed entities
 * while the scan ran would see a different (and in vanilla, already unreliable) sequence from the index.
 * <p>
 * The mark belongs to one thread and one entity type, and is used up by the first lookup scan that claims it, so a scan
 * started from inside the selector's own checks never sees it.
 */
public final class SelectorTypeScan {
	private record Armed(Thread thread, EntityType<?> type) {
	}

	/** Set only between {@link #arm} and {@link #disarm} on the thread that armed it. */
	private static Armed armed;

	private SelectorTypeScan() {
	}

	/**
	 * Marks the next lookup scan on this thread for {@code test}. Only a plain single {@link EntityType} qualifies (a
	 * subclass could match more than its own type). Returns whether it was marked.
	 */
	public static boolean arm(EntityTypeTest<?, ?> test) {
		if (test == null || test.getClass() != EntityType.class) {
			return false;
		}
		armed = new Armed(Thread.currentThread(), (EntityType<?>) test);
		return true;
	}

	/** Clears this thread's mark if it is still there. */
	public static void disarm() {
		Armed current = armed;
		if (current != null && current.thread == Thread.currentThread()) {
			armed = null;
		}
	}

	/** True, and the mark used up, when this thread marked a scan for exactly {@code test}. */
	public static boolean claim(Object test) {
		Armed current = armed;
		if (current == null || current.type != test || current.thread != Thread.currentThread()) {
			return false;
		}
		armed = null;
		return true;
	}
}
