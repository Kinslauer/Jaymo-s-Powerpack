package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.power.zfighter.farwatch.hold.HoldPlan.Spot;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldWays.Place;
import java.util.ArrayList;
import java.util.List;

/**
 * Who works in the Farwatch's hold and where ({@link HoldCrowd} puts them there): clerks at the desks in the Long Hall and among the archive's shelves, the
 * Snuffers at the bottom of the Well, hands in the bay and the workshop, medics, and the Patrol about their hall. Some keep to one place; the rest go on
 * rounds, by the stairs. There's nothing of the game in here.
 */
public final class HoldPosts {
	/** What somebody there does, and whose clothes they wear: one of four of {@code clothes}, or the Patrol's uniform for {@code rank}. */
	public enum Role {
		CLERK("clerk", -1), SNUFFER("snuffer", -1), MEDIC("medic", -1), HAND("hand", -1), BENCH("bench", -1), ROOKIE("patrol", 0), OFFICER("patrol", 1);

		public final String clothes;
		public final int rank;

		Role(String clothes, int rank) {
			this.clothes = clothes;
			this.rank = rank;
		}

		/** Whether they go when the bells ring for a falling world, and aren't back till it's over: the Patrol, and the hands who see their ships off. */
		public boolean goes() {
			return this.rank >= 0 || this == HAND;
		}
	}

	/** How somebody passes the time at their place. */
	public enum Doing {
		STANDS, SITS, WORKS, SPARS
	}

	/** One of them: where they are, and where else they go ({@code round}: none for whoever stays put). */
	public record Post(Role role, Doing doing, Spot at, List<Spot> round) {
	}

	/** The clerk at the front desk is the first of them, the second walks round looking at the lamps, the next four have the desks {@link HoldDesks} speaks for, and the last two of these are the hearing room's ({@link HoldHearing}). */
	public static final int FRONT = 0, LAMPS = 1, FINDS = 2, WATCH = 3, WARRANTS = 4, FILES = 5, READER = 6, CHAIR = 7;
	private static final List<Post> ALL = all();

	private HoldPosts() {
	}

	/** Every one of them; which is which never changes while the game runs. */
	public static List<Post> posts() {
		return ALL;
	}

	private static List<Post> all() {
		List<Post> all = new ArrayList<>();
		all.add(stands(Role.CLERK, 4.5, 1, HoldPlan.HALL_FRONT + 9.6, 180.0F));
		all.add(walks(Role.CLERK, at(20.5, 1, -20.5, -135.0F), at(20.5, 1, 20.5, -45.0F), at(-20.5, 1, 20.5, 45.0F), at(-20.5, 1, -20.5, 135.0F)));
		// the Long Hall: at every other desk or so
		int first = HoldPlan.HALL_FRONT + 14;
		all.add(sits(Role.CLERK, 6, 1, first + 1, 180.0F));
		all.add(sits(Role.CLERK, -6, 1, first + 1, 180.0F));
		all.add(sits(Role.CLERK, 11, 1, first + 1, 180.0F));
		all.add(sits(Role.CLERK, -59, HoldPlan.ARCHIVE_FLOOR + 1, 0, 90.0F));
		// the hearing room: whoever reads out what you're there for, and three on the bench, the middle one first
		all.add(stands(Role.CLERK, 3.5, HoldPlan.HEARING_FLOOR + 1, HoldPlan.HEARING_Z - 3.5, 45.0F));
		for (int x : new int[] {0, -3, 3}) {
			all.add(sits(Role.BENCH, x, HoldPlan.HEARING_FLOOR + 4, HoldPlan.HEARING_Z - 17, 0.0F));
		}
		for (int row = 0; first + row * 4 <= HoldPlan.HALL_BACK - 6; row++) {
			for (int k = 0; k < 4; k++) {
				if ((row * 5 + k * 3) % 7 < 5 && (row > 0 || k == 3)) {
					all.add(sits(Role.CLERK, (k % 2 == 0 ? 1 : -1) * (k < 2 ? 6 : 11), 1, first + row * 4 + 1, 180.0F));
				}
			}
		}
		// and at the long desks down the archive
		for (int x = -76; x > HoldPlan.ARCHIVE_WEST + 4; x -= 16) {
			all.add(sits(Role.CLERK, x + 1, HoldPlan.ARCHIVE_FLOOR + 1, 0, 90.0F));
		}
		// carrying papers about
		Spot hall = at(0.5, 1, -78.5, 180.0F), west = at(-12.5, 1, -60.5, 90.0F), east = at(13.5, 1, -84.5, -90.0F), end = at(0.5, 1, -38.5, 0.0F);
		all.add(walks(Role.CLERK, hall, Place.CASES.spot(), Place.ARCHIVE.spot()));
		all.add(walks(Role.CLERK, west, east, end));
		all.add(walks(Role.CLERK, east, hall, Place.TABLE.spot()));
		all.add(walks(Role.CLERK, end, west, Place.BAY.spot()));
		all.add(walks(Role.CLERK, Place.ARCHIVE.spot(), hall, at(-70.5, HoldPlan.ARCHIVE_FLOOR + 1, 10.5, 0.0F)));
		all.add(walks(Role.CLERK, Place.TABLE.spot(), Place.DOORS.spot(), Place.PATROL.spot()));
		all.add(walks(Role.CLERK, at(-24.5, 1, 24.5, 0.0F), at(-24.5, HoldPlan.STOREY + 1, 18.5, 0.0F), Place.WORKSHOP.spot()));
		// among the shelves, up and down its floors
		for (int i = 0; i < 6; i++) {
			int side = i % 2 == 0 ? 1 : -1, tier = i / 2, walk = i < 3 ? 4 : 8;
			double y = HoldPlan.ARCHIVE_FLOOR + 1 + tier * HoldPlan.TIER;
			float north = side > 0 ? 0.0F : 180.0F;
			all.add(walks(Role.CLERK, at(-68.5 - i * 5, y, side * walk + 0.5, walk == 4 ? north : 180.0F - north), at(-92.5 + i * 3, y, side * 4 + 0.5, north),
				at(-60.5 - i * 2, HoldPlan.ARCHIVE_FLOOR + 1 + (tier + 1) % 3 * HoldPlan.TIER, side * 8 + 0.5, 180.0F - north)));
		}
		// the bay
		all.add(works(Role.HAND, -9.5, 1, -138.5, 90.0F));
		all.add(works(Role.HAND, 24.5, 1, -152.5, 180.0F));
		all.add(walks(Role.HAND, at(10.5, 1, -138.5, -90.0F), at(-10.5, 1, -158.5, 90.0F), at(25.5, 1, -128.5, 0.0F)));
		all.add(walks(Role.HAND, at(-25.5, 1, -148.5, 90.0F), at(9.5, 1, -160.5, -90.0F), Place.WORKSHOP.spot()));
		all.add(stands(Role.ROOKIE, 3.5, 1, -165.5, 180.0F));
		// the workshop
		all.add(works(Role.HAND, -48.5, HoldPlan.UPPER + 1, -8.5, 180.0F));
		all.add(works(Role.HAND, -60.5, HoldPlan.UPPER + 1, -8.5, 180.0F));
		all.add(works(Role.HAND, -51.5, HoldPlan.UPPER + 1, 2.5, 0.0F));
		// the sick bay
		all.add(walks(Role.MEDIC, at(50.5, HoldPlan.UPPER + 1, 4.5, 0.0F), at(65.5, HoldPlan.UPPER + 1, -4.5, 180.0F), at(70.5, HoldPlan.UPPER + 1, 0.5, -90.0F)));
		all.add(walks(Role.MEDIC, at(60.5, HoldPlan.UPPER + 1, 5.5, 0.0F), at(45.5, HoldPlan.UPPER + 1, -4.5, 180.0F)));
		// the Snuffers' floor: at their table, and round their candles
		all.add(sits(Role.SNUFFER, -2, HoldPlan.WELL_FLOOR + 1, -17, 0.0F));
		all.add(sits(Role.SNUFFER, 2, HoldPlan.WELL_FLOOR + 1, -15, 180.0F));
		all.add(sits(Role.SNUFFER, 4, HoldPlan.WELL_FLOOR + 1, -17, 0.0F));
		for (int i = 0; i < 3; i++) {
			double a = Math.PI * 2.0 * i / 3.0 + 0.3;
			Spot[] round = new Spot[3];
			for (int k = 0; k < 3; k++) {
				double b = a + k * Math.PI * 0.55;
				round[k] = at(Math.floor(Math.sin(b) * 23.0) + 0.5, HoldPlan.WELL_FLOOR + 1, Math.floor(-Math.cos(b) * 23.0) + 0.5, (float) Math.toDegrees(b));
			}
			all.add(walks(Role.SNUFFER, round));
		}
		// the Patrol: dinner, the hall, the cells and whoever's off to a door
		int seats = 0;
		for (int x = HoldPlan.PATROL_WEST + 16; x <= HoldPlan.PATROL_EAST - 10; x++) {
			if (Math.floorMod(x, 13) >= 9 || x % 2 != 0) {
				continue;
			}
			for (int s : new int[] {-1, 1}) {
				if ((seats++ * 5 + 1) % 7 < 2) {
					all.add(sits(seats % 3 == 0 ? Role.OFFICER : Role.ROOKIE, x, 1, s * 7, s > 0 ? 180.0F : 0.0F));
				}
			}
		}
		all.add(walks(Role.OFFICER, Place.PATROL.spot(), Place.DOORS.spot(), Place.BAY.spot()));
		all.add(walks(Role.ROOKIE, Place.CELLS.spot(), at(90.5, HoldPlan.CELLS_FLOOR + 1, 0.5, -90.0F)));
		all.add(walks(Role.ROOKIE, at(60.5, HoldPlan.CELLS_FLOOR + HoldPlan.TIER + 1, 6.5, 0.0F), at(84.5, HoldPlan.CELLS_FLOOR + HoldPlan.TIER + 1, -6.5, 180.0F)));
		all.add(stands(Role.OFFICER, 5.5, 1, HoldPlan.DOORS_FRONT + 2.5, 180.0F));
		all.add(stands(Role.OFFICER, -4.5, 1, HoldPlan.DOORS_FRONT + 2.5, 180.0F));
		all.add(walks(Role.OFFICER, HoldPlan.way(2), HoldPlan.way(5), Place.PATROL.spot()));
		all.add(walks(Role.ROOKIE, HoldPlan.way(7), HoldPlan.way(8), HoldPlan.way(11)));
		all.add(walks(Role.OFFICER, HoldPlan.way(12), HoldPlan.way(9), Place.TABLE.spot()));
		// training, clear of the ring
		for (int i = 0; i < 2; i++) {
			double z = i == 0 ? -9.5 : 9.5;
			all.add(new Post(Role.ROOKIE, Doing.SPARS, at(5.5, HoldPlan.TRAINING + 1, z, -90.0F), List.of()));
			all.add(new Post(i == 0 ? Role.OFFICER : Role.ROOKIE, Doing.SPARS, at(7.3, HoldPlan.TRAINING + 1, z, 90.0F), List.of()));
		}
		all.add(stands(Role.ROOKIE, 0.5, HoldPlan.TRAINING + 1, 14.5, 180.0F));
		// the garden, on their dinner hour, and the hearing room's own clerk
		Spot bell = at(0.5, HoldPlan.GARDEN_FLOOR + 1, HoldPlan.GARDEN_Z + 14.5, 180.0F);
		all.add(walks(Role.CLERK, at(14.5, HoldPlan.GARDEN_FLOOR + 1, HoldPlan.GARDEN_Z + 0.5, 90.0F), bell));
		all.add(walks(Role.MEDIC, bell, at(-13.5, HoldPlan.GARDEN_FLOOR + 1, HoldPlan.GARDEN_Z + 0.5, -90.0F), Place.GARDEN.spot()));
		all.add(stands(Role.CLERK, -3.5, HoldPlan.HEARING_FLOOR + 1, HoldPlan.HEARING_Z + 16.5, 180.0F));
		// and the keep, where they go when they're off
		all.add(sits(Role.CLERK, 12, HoldPlan.KEEP + 1, -4, -90.0F));
		all.add(sits(Role.HAND, 14, HoldPlan.KEEP + 1, -2, 90.0F));
		all.add(sits(Role.MEDIC, -12, HoldPlan.KEEP + 1, 4, 90.0F));
		all.add(works(Role.HAND, 1.5, HoldPlan.KEEP + 1, 34.5, 180.0F));
		all.add(walks(Role.CLERK, at(0.5, HoldPlan.KEEP + 1, 30.5, 0.0F), at(30.5, HoldPlan.KEEP + 1, 0.5, -90.0F), at(-29.5, HoldPlan.KEEP + 1, 0.5, 90.0F)));
		return List.copyOf(all);
	}

	private static Spot at(double x, double y, double z, float yaw) {
		return new Spot(x, y, z, yaw);
	}

	private static Post stands(Role role, double x, double y, double z, float yaw) {
		return new Post(role, Doing.STANDS, at(x, y, z, yaw), List.of());
	}

	private static Post works(Role role, double x, double y, double z, float yaw) {
		return new Post(role, Doing.WORKS, at(x, y, z, yaw), List.of());
	}

	/** On the seat in block (x, y, z). */
	private static Post sits(Role role, int x, int y, int z, float yaw) {
		return new Post(role, Doing.SITS, at(x + 0.5, y, z + 0.5, yaw), List.of());
	}

	private static Post walks(Role role, Spot... round) {
		return new Post(role, Doing.STANDS, round[0], List.of(round));
	}
}
