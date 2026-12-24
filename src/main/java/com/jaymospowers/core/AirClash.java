package com.jaymospowers.core;

import com.jaymospowers.compat.KitchenSnow;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Two big things thrown at each other lock in the air, and their throwers push them on W, A, S and D until one goes through
 * and flies on at whoever threw the other (Jaymo's Kitchen's clash of giant snowballs, {@link KitchenSnow}). One of the two
 * throwers has to be a Cryokinesis user (or Rime): their giant ball or Ice Throw against another's, a ki blast, a fireball, a
 * cannonball or a siege stone. Things that fly as entities Kitchen finds by itself; whatever Powers flies by hand (the Ice
 * Throw, ki, Ember's fireball) says where it's going each tick through {@link Shot#fly}. Without Kitchen nothing locks.
 */
public final class AirClash {
	/** Two shots this near each other's path (blocks), past their own halves, meet. */
	private static final double MEET = 0.3;

	/**
	 * One big thing flown by hand. Its owner keeps it for its whole flight, calls {@link #fly} before moving it each tick, and
	 * while {@link #held} is true draws it where it is and moves it no further.
	 */
	public abstract static class Shot {
		private final LivingEntity thrower;
		private final float size;
		private boolean held;
		private @Nullable Object thing;

		/** {@code size}: how big it is across (blocks). */
		protected Shot(LivingEntity thrower, double size) {
			this.thrower = thrower;
			this.size = (float)Math.clamp(size, 1.0, 8.0);
		}

		protected abstract Vec3 at();

		protected abstract void moveTo(Vec3 at);

		/** Whether its flight is over. */
		protected abstract boolean gone();

		/** Beaten: it goes to pieces where it is and does nothing more. */
		protected abstract void breaks();

		/** It won: from here it flies {@code dir} (length 1), at whoever threw the other. */
		protected abstract void sent(Vec3 dir);

		/** Locked against something, and not to move. */
		public final boolean held() {
			return this.held;
		}

		/** Crossing {@code from} to {@code to} this tick. True if it's held (it was already, or has just met something): don't move it. */
		public final boolean fly(ServerLevel level, Vec3 from, Vec3 to) {
			return this.held || meets(level, this, from, to);
		}

		private Object thing() {
			if (this.thing == null) {
				this.thing = KitchenSnow.clashThing(this.thrower, this.size, this::at, at -> {
					this.held = true;
					this.moveTo(at);
				}, this::gone, () -> {
					this.held = false;
					this.breaks();
				}, foe -> {
					this.held = false;
					this.sent(foe.getBoundingBox().getCenter().subtract(this.at()).normalize());
				});
			}
			return this.thing;
		}
	}

	private record Path(ServerLevel level, Shot shot, Vec3 from, Vec3 to, long at) {
	}

	/** Where each shot of ours went this tick or the last. */
	private static final List<Path> PATHS = new ArrayList<>();

	private AirClash() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> PATHS.clear());
	}

	private static boolean meets(ServerLevel level, Shot shot, Vec3 from, Vec3 to) {
		if (!KitchenSnow.clashes()) {
			return false;
		}
		if (KitchenSnow.clashMeets(level, shot.thing(), from, to)) {
			return true;
		}
		long now = level.getGameTime();
		PATHS.removeIf(p -> p.shot == shot || p.level == level && now - p.at > 1 || p.shot.gone());
		Vec3 way = to.subtract(from);
		for (Path p : PATHS) {
			if (p.level == level && !p.shot.held && p.shot.thrower != shot.thrower && (KitchenSnow.cryo(shot.thrower) || KitchenSnow.cryo(p.shot.thrower))
				&& p.to.subtract(p.from).dot(way) < 0.0
				&& BeamClash.segmentDistance(from, to, p.from, p.to) <= (shot.size + p.shot.size) * 0.5 + MEET
				&& KitchenSnow.clash(level, shot.thing(), p.shot.thing())) {
				return true;
			}
		}
		PATHS.add(new Path(level, shot, from, to, now));
		return false;
	}
}
