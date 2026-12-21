package com.jaymoskingdoms;

/**
 * Registers the TownTopia-inspired villager daily life systems: thought bubbles, food variety and meal fatigue,
 * evening routines, town campfire gatherings, sitting about the town, the shared pot and the square's benches,
 * children's school/homework/play routine, and villager personal diaries.
 */
final class DailyLife {
	private DailyLife() {
	}

	static void register() {
		ThoughtBubbles.register();
		FoodVariety.register();
		TownFiresides.register();
		EveningRoutines.register();
		SeatLife.register();
		SharedPot.register();
		SquareSeats.register();
		ChildLife.register();
		VillagerDiary.register();
	}
}
