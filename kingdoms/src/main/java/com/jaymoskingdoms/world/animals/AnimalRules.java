package com.jaymoskingdoms.world.animals;

import java.util.Collection;
import java.util.Map;

/** Rules shared by the race book, the bond roster and wild spawn checks. */
final class AnimalRules {
	private AnimalRules() {}

	static boolean fits(Collection<Integer> pack, int cost) {
		return cost > 0 && (pack.size() + 1) * cost <= 4 && pack.stream().allMatch(size -> size == cost);
	}

	static String win(Map<String, Integer> cups, int realm, String species, int team, int course) {
		String qualification = "qualify/" + realm + "/" + species + "/" + team;
		String title = "trial";
		if (course == 0) {
			title = "town";
			cups.put(qualification, 1);
		} else if (course == 1 && cups.remove(qualification) != null) {
			title = "realm";
		}
		cups.merge("score/" + team + "/" + species + "/" + title, 1, Integer::sum);
		return title;
	}

	static void pressure(Map<String, Long> map, String key, long day, int delta) {
		map.values().removeIf(until -> until <= day);
		long until = Math.min(day + 8, map.getOrDefault(key, day) + delta);
		if (until > day) map.put(key, until);
		else map.remove(key);
	}

	static int blockedRolls(long days) {
		return days < 2 ? 0 : (int)Math.min(7, days);
	}
}
