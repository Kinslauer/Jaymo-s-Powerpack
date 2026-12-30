package com.jaymospowers.power.zfighter.pod;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Outlaws in ships of their own round some trouble ({@code outer.OuterTroubles}): the raiders' hunters, keeping to one place till somebody comes for them. */
public final class OutlawShips {
	/** So many of them, together. */
	public static final class Band {
		private final List<SpaceBody> ships = new ArrayList<>();

		/** Whether every one of them has been shot down. */
		public boolean beaten() {
			return this.ships.stream().allMatch(b -> b.beaten);
		}

		/** Whether any that hasn't been is no longer out there (everybody went, and they were forgotten). */
		public boolean lost() {
			return this.ships.stream().anyMatch(b -> !b.beaten && (b.done || !SpaceField.FIELD.bodies.contains(b)));
		}

		public void go() {
			this.ships.forEach(b -> b.done = true);
		}
	}

	private OutlawShips() {
	}

	/** {@code many} of them round {@code at}, the first a chief. */
	public static Band at(Vec3 at, int many) {
		Band band = new Band();
		for (int i = 0; i < many; i++) {
			double a = Math.PI * 2.0 * i / many;
			SpaceBody raider = SpaceField.FIELD.raider(at.add(Math.cos(a) * 70.0, 12.0 * (i % 2 == 0 ? 1.0 : -1.0), Math.sin(a) * 70.0), i == 0);
			raider.keeps = at;
			band.ships.add(raider);
		}
		return band;
	}

	/** Whether {@code player} is out there where the ships fight, at the helm of one or on a wreath. */
	public static boolean fights(ServerPlayer player) {
		return flies(player) || SpaceSolo.fights(player);
	}

	/** Whether {@code player} is out there at the helm of a ship. */
	public static boolean flies(ServerPlayer player) {
		return PodSpace.flownBy(player) != null;
	}
}
