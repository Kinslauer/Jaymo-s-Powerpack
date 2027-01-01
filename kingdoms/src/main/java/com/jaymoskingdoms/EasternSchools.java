package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.FightSkill;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.jspecify.annotations.Nullable;

/**
 * Whose sword school is whose (Andy's pick k8, theblackchimera's attack animations): a levy cuts plainly, a bandit wildly, a
 * ronin his own way, a clan's samurai as he was taught, and a lord with all of it. Jaymo's Powers asks as someone with a
 * katana in both hands begins a string ({@code fight/School}); a great sword and a spear have schools of their own there.
 */
public final class EasternSchools {
	private EasternSchools() {
	}

	/** (Powers, reflected) The school {@code e} fights in with a sword, by Powers' name for it. */
	public static String of(@Nullable Entity e) {
		if (e == null) {
			return "samurai";
		}
		var tags = e.entityTags();
		if (tags.contains(OutlawLords.TAG)) {
			return "daimyo";
		}
		if (tags.contains(RoadRonin.TAG)) {
			return "ronin";
		}
		if (tags.contains(Highwaymen.TAG) || tags.contains(MohkneeGang.TAG)) {
			return "bandit";
		}
		int skill = FightSkill.of(e);
		return skill == FightSkill.GREEN ? "ashigaru" : skill == FightSkill.MASTER ? "daimyo" : "samurai";
	}

	/** (Powers, reflected) Whether the two are in a bout, whose strokes are asked for one at a time. */
	public static boolean bout(Mob mob, LivingEntity foe) {
		return BetterCombatBridge.bout(mob, foe);
	}
}
