package com.jaymospowers.power.zfighter.wroth;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * How a hold of the {@link Wroth} lives, worked out once a day in numbers whether or not anybody's near (Andy's picks: "as far as
 * blood and food carry them. No fixed top"). Everybody needs a day's drink and a day's food. Each hold has ways of its own to come
 * by them ({@link Way}; Andy: "they can choose from any of those, so not everyone eats the dead or lives by night"). With enough
 * put by it takes more people in, then puts up more ({@link WrothBuilds}); with nothing left it loses them, one by one, until it
 * stands empty.
 */
final class WrothLife {
	// ---- tuning ----
	/** How many live at each step before it has to put up more, for a camp; a village has room for a few besides. */
	private static final int ROOM = 6, MORE_ROOM = 5, HOUSES = 4;
	/** The most of a hold who are ever out and about; the rest are only counted. */
	static final int BODIES = 20;
	/** Days' worth put by that one more needs, that putting up more needs, and that it can keep. */
	private static final float TAKE_IN = 2.0F, PUT_UP = 4.0F, KEEPS = 7.0F;
	/** What a day's hunting monsters brings a hold, at most, and what each step up adds to all it gets (a share). */
	private static final int KILLS = 5;
	private static final float HANDS = 0.4F;
	/** Living by night, they need this much less to drink. */
	private static final float COOL = 0.3F;
	/** What a beast in the pen gives a day, and a captive. */
	private static final float BEAST_DRINK = 1.4F, BEAST_FOOD = 0.4F, CAPTIVE = 1.5F;
	/** A captive lasts about this many days. */
	private static final int DRAINS = 9;
	/** One village in so many has a deep well. */
	private static final int WELLS = 5;

	/** How a hold comes by its food and drink. */
	enum Way {
		WELL(16.0F, 0.0F), CELLAR(2.5F, 6.0F), JERKY(0.0F, 6.5F), NETS(5.0F, 0.0F), NIGHT(0.0F, 0.0F), ICE(6.0F, 0.0F), ROOTS(3.0F, 1.0F), DEAD(0.0F, 4.0F);

		/** What it brings in a day at the first step. */
		final float drink, food;

		Way(float drink, float food) {
			this.drink = drink;
			this.food = food;
		}

		String key() {
			return this.name().toLowerCase(Locale.ROOT);
		}
	}

	/** What came of a day. */
	record Day(WrothHolds.Life life, int people, int leaving) {
	}

	private WrothLife() {
	}

	/** A new hold's ways: something to drink and something to eat, and as often as not another. */
	static List<String> ways(boolean camp, RandomSource random) {
		List<Way> has = new ArrayList<>();
		if (!camp && random.nextInt(WELLS) == 0) {
			has.add(Way.WELL);
		} else {
			// (a camp lives on its mist nets)
			has.add(camp ? Way.NETS : pick(random, Way.NETS, Way.NETS, Way.ICE, Way.ROOTS));
		}
		has.add(camp ? pick(random, Way.JERKY, Way.JERKY, Way.DEAD, Way.ROOTS) : pick(random, Way.CELLAR, Way.CELLAR, Way.JERKY, Way.JERKY, Way.DEAD));
		for (int more = random.nextInt(camp ? 2 : 3); more > 0; more--) {
			has.add(pick(random, Way.CELLAR, Way.JERKY, Way.NETS, Way.NIGHT, Way.ICE, Way.ROOTS, Way.DEAD));
		}
		return has.stream().distinct().map(Way::key).toList();
	}

	private static Way pick(RandomSource random, Way... from) {
		return from[random.nextInt(from.length)];
	}

	/** How many there's room for. */
	static int room(WrothHolds.Life life) {
		return ROOM + MORE_ROOM * life.step() + (life.camp() ? 0 : HOUSES);
	}

	/** What {@code people} there drink in a day. */
	static float thirst(WrothHolds.Life life, int people) {
		return people * (life.has(Way.NIGHT) ? 1.0F - COOL : 1.0F);
	}

	/** What a day brings in to drink and to eat, but for what's hunted. */
	static float[] brings(WrothHolds.Life life) {
		float drink = life.herd() * BEAST_DRINK + life.captives() * CAPTIVE, food = life.herd() * BEAST_FOOD;
		float hands = 1.0F + HANDS * life.step();
		for (Way way : Way.values()) {
			if (life.has(way)) {
				drink += way.drink * hands;
				food += way.food * hands;
			}
		}
		return new float[] {drink, food};
	}

	/** The most {@code people} can put by of either. */
	static float keeps(int people) {
		return KEEPS * Math.max(people, 4);
	}

	/** How many beasts a hold of that step keeps. */
	static int pens(WrothHolds.Life life) {
		return life.camp() && life.step() == 0 ? 1 : 2 + life.step();
	}

	/** One day of {@code life} with {@code people} in it. */
	static Day day(WrothHolds.Life life, int people, RandomSource random) {
		if (people <= 0) {
			return new Day(life, 0, 0);
		}
		float[] in = brings(life);
		int kills = random.nextInt(KILLS + 1);
		float need = thirst(life, people), keeps = keeps(people);
		float drink = life.drink() + in[0] + kills - need, food = life.food() + in[1] + kills * 0.5F - people;
		int leaving = 0, step = life.step(), herd = life.herd();
		if (drink < 0.0F || food < 0.0F) {
			// (nobody dies the first dry day, and it's worse with nothing of either)
			people -= random.nextInt(drink < 0.0F && food < 0.0F ? 1 : 2) == 0 ? 1 + people / 10 : 0;
			if (food < 0.0F && herd > 0) {
				herd--;
				food += 4.0F;
			}
		} else if (people < room(life)) {
			if (drink > need * TAKE_IN && food > people * TAKE_IN) {
				people = Math.min(room(life), people + 1 + step / 2);
			}
		} else if (drink > need * PUT_UP && food > people * PUT_UP) {
			if (step >= 2 && random.nextInt(3) == 0) {
				// (too full: some go off to find their own place)
				leaving = 3 + random.nextInt(3);
				people -= leaving;
			} else {
				step++;
				drink *= 0.5F;
				food *= 0.5F;
			}
		}
		if (herd < pens(life) && drink > need && food > people && random.nextInt(3) == 0) {
			herd++;
		}
		int captives = life.captives();
		if (captives > 0 && random.nextInt(DRAINS) == 0) {
			// (bled dry at last)
			captives--;
			food += life.has(Way.DEAD) ? 4.0F : 0.0F;
		}
		people = Math.max(0, people);
		return new Day(life.day(step, Mth.clamp(drink, 0.0F, keeps), Mth.clamp(food, 0.0F, keeps), herd).captives(captives), people, leaving);
	}

	/** How many days it could go on with nothing more coming in: by its drink or its food, whichever's shorter. */
	static float days(WrothHolds.Life life, int people) {
		return people <= 0 ? 0.0F : Math.min(life.drink() / thirst(life, people), life.food() / people);
	}
}
