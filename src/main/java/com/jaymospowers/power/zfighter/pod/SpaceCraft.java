package com.jaymospowers.power.zfighter.pod;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

/** Whatever is flown through deep space by {@link PodSpace}: a pod, a Dart or a Mule ({@link PodCraft}), or a ship of blocks you walk about in ({@link Wayfarers}). */
interface SpaceCraft {
	ShipHull hull();

	ServerLevel level();

	/** Whether it has what a module of {@code kind} gives. */
	boolean fitted(PodModules.Kind kind);

	/** How fine it is built (0 for C to 3 for S). */
	int grade();

	/** The most its tank holds. */
	double tank();

	/** How big it is, for what it bumps into (blocks, from its middle). */
	default double size() {
		return PodSpace.SHIP_R;
	}

	/** Whether it's one you walk about in: sneak leaves its wheel, so nothing is asked of that key, and with nobody at the wheel it brakes unless the autopilot has it. */
	default boolean walked() {
		return false;
	}

	/** The ship of blocks herself, when it's one of those. */
	default net.minecraft.world.entity.@org.jspecify.annotations.Nullable Entity built() {
		return null;
	}

	/** Whether {@code player} is at its controls. */
	default boolean steered(ServerPlayer player) {
		return true;
	}

	/** Has {@code ship} fly as what is left of it would. */
	default void maim(ShipHandling ship) {
	}

	/** The share of its boost its engine still gives. */
	default double bell() {
		return 1.0;
	}

	/** How much a blow does to it against a whole one. */
	default double open() {
		return 1.0;
	}

	/** A blow got through to its hull: which piece tore off (its bit) or bent (less than 0), or 0. */
	default int blow(RandomSource random, int torn) {
		return 0;
	}

	/** A pod, or a small ship built from the same parts. */
	record PodCraft(PodEntity pod) implements SpaceCraft {
		@Override
		public ShipHull hull() {
			return this.pod.hull();
		}

		@Override
		public ServerLevel level() {
			return (ServerLevel) this.pod.level();
		}

		@Override
		public boolean fitted(PodModules.Kind kind) {
			return PodModules.has(this.pod, kind);
		}

		@Override
		public int grade() {
			return PodClass.of(this.pod).ordinal();
		}

		@Override
		public double tank() {
			return this.pod.maxFuel();
		}

		@Override
		public void maim(ShipHandling ship) {
			ShipDamage.maim(ship, this.pod);
		}

		@Override
		public double bell() {
			return ShipDamage.bell(this.pod);
		}

		@Override
		public double open() {
			return ShipDamage.open(this.pod);
		}

		@Override
		public int blow(RandomSource random, int torn) {
			return ShipDamage.blow(level(), this.pod, random, torn);
		}
	}
}
