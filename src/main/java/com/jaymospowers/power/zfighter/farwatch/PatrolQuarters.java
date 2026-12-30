package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.power.zfighter.PatrolPost;
import com.jaymospowers.power.zfighter.farwatch.hold.FarwatchHold;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPlan;
import java.util.List;
import net.minecraft.server.level.ServerLevel;

/**
 * The Farwatch's Patrol at home (Andy's picks, 2026-12-29: "bunks, a canteen, a duty desk and guards on the door", and cells for the crooks): a hall of
 * their own in the hold ({@link HoldPlan}), with the cells ({@link PatrolCells}) under it. Whoever's posted there ({@link PatrolPost}) is in while
 * somebody's near.
 */
public final class PatrolQuarters {
	private PatrolQuarters() {
	}

	/** With somebody in the hold (now and then): everyone near them is at their post. */
	static void tick(ServerLevel hold) {
		PatrolPost.keep(hold, posts());
		PatrolCells.keep(hold);
	}

	/** Whether anybody's at their post, or in a cell. */
	static boolean in() {
		return PatrolPost.any() || PatrolCells.any();
	}

	/** Nobody's looking: they go. */
	static void empty() {
		PatrolPost.empty();
		PatrolCells.empty();
	}

	/** Everyone's place: two on the door from the bay, one at the desk, the Commander by the board, some at the tables, some in their rooms, and two on the cells. */
	static List<PatrolPost.Post> posts() {
		return List.of(post("desk", 2, 46.5, 1, 10.5, 180.0F),
			post("door_right", 1, 11.5, 1, -121.5, 180.0F),
			post("door_left", 1, -10.5, 1, -121.5, 180.0F),
			post("commander", 4, 50.5, 1, 10.5, 180.0F),
			post("canteen_0", 0, 58.5, 1, 8.5, 180.0F),
			post("canteen_1", 1, 62.5, 1, -8.5, 0.0F),
			post("canteen_2", 0, 82.5, 1, 8.5, 180.0F),
			post("bunk", 0, 67.5, 1, -22.5, 0.0F),
			post("window", 3, 103.5, 1, 3.5, -90.0F),
			post("cells_door", 1, 41.5, HoldPlan.CELLS_FLOOR + 1, 3.5, 90.0F),
			post("cells_walk", 0, 70.5, HoldPlan.CELLS_FLOOR + 1, 0.5, -90.0F));
	}

	private static PatrolPost.Post post(String key, int rank, double x, double y, double z, float yaw) {
		return new PatrolPost.Post(key, rank, FarwatchHold.at(new HoldPlan.Spot(x, y, z, yaw)), yaw);
	}
}
