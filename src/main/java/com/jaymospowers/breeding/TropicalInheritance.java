package com.jaymospowers.breeding;

import com.jaymospowers.breeding.TraitHandler.Spec;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.fish.TropicalFish;
import net.minecraft.world.item.DyeColor;

final class TropicalInheritance {
	private static final TropicalFish.Pattern[] PATTERNS = TropicalFish.Pattern.values();

	static boolean valid(Spec spec) {
		if (!List.of("first", "second", "mix").contains(spec.inherit())) return false;
		for (String name : spec.mutationTable()) if (DyeColor.byName(name, null) == null) return false;
		for (var hybrid : spec.hybrids().entrySet()) {
			String[] pair = hybrid.getKey().split("\\+", -1);
			if (pair.length != 2 || DyeColor.byName(pair[0], null) == null || DyeColor.byName(pair[1], null) == null
				|| DyeColor.byName(hybrid.getValue(), null) == null) return false;
		}
		return true;
	}

	static void inherit(ServerLevel level, Mob first, Mob second, Mob child, Spec spec) {
		if (!(first instanceof TropicalFish a && second instanceof TropicalFish b && child instanceof TropicalFish fish)) return;
		RandomSource random = fish.getRandom();
		fish.setComponent(DataComponents.TROPICAL_FISH_BASE_COLOR, colour(level, a.getBaseColor(), b.getBaseColor(), spec, random));
		fish.setComponent(DataComponents.TROPICAL_FISH_PATTERN_COLOR, colour(level, a.getPatternColor(), b.getPatternColor(), spec, random));
		var pattern = chooseFirst(spec, random) ? a.getPattern() : b.getPattern();
		if (random.nextFloat() < spec.mutationChance()) {
			pattern = PATTERNS[(pattern.ordinal() + 1 + random.nextInt(PATTERNS.length - 1)) % PATTERNS.length];
		}
		fish.setComponent(DataComponents.TROPICAL_FISH_PATTERN, pattern);
	}

	private static boolean chooseFirst(Spec spec, RandomSource random) {
		return switch (spec.inherit()) {
			case "first" -> true;
			case "second" -> false;
			default -> random.nextBoolean();
		};
	}

	private static DyeColor colour(ServerLevel level, DyeColor a, DyeColor b, Spec spec, RandomSource random) {
		DyeColor inherited = chooseFirst(spec, random) ? a : b;
		if (random.nextFloat() >= spec.mutationChance()) return inherited;
		String hybrid = spec.hybrids().get(a.getName() + "+" + b.getName());
		if (hybrid == null) hybrid = spec.hybrids().get(b.getName() + "+" + a.getName());
		if (hybrid != null) return DyeColor.byName(hybrid, inherited);
		List<String> table = spec.mutationTable();
		if (!table.isEmpty()) return DyeColor.byName(table.get(random.nextInt(table.size())), inherited);
		DyeColor mixed = DyeColor.getMixedColor(level, a, b);
		if (mixed != a && mixed != b) return mixed;
		return DyeColor.byId((inherited.getId() + 1 + random.nextInt(DyeColor.VALUES.size() - 1)) % DyeColor.VALUES.size());
	}
}
