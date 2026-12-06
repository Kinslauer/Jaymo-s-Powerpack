package com.jaymoskingdoms;

/**
 * Registers the TownTopia-inspired villager daily life systems: thought bubbles, food variety and meal fatigue,
 * evening routines, town campfire gatherings, children's school/homework/play routine, and villager personal diaries.
 */
final class DailyLife {
	private DailyLife() {
	}

	static void register() {
		ThoughtBubbles.register();
		FoodVariety.register();
		TownFiresides.register();
		EveningRoutines.register();
		ChildLife.register();
		VillagerDiary.register();
	}
}
