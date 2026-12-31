package com.jaymoskingdoms.creatures;

import com.jaymoskingdoms.fight.tactics.FindAWay;
import com.jaymoskingdoms.InBalming;
import com.jaymoskingdoms.OgreHolds;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.monsters.Ogre;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.Path;

/**
 * How trolls and ogres find a way (Find a Way, {@link FindAWay}): a troll with no way to its target gets down and crawls
 * through a gap two blocks high at half speed (squeeze), and a troll or ogre smashes the wall in front of it after a tell
 * (smash). The troll's smash is its yellow tell and its attack swing, the ogre's its roar and its two-fisted swing, so
 * it reads as a blow. Neither smashes toward one it is friends with.
 */
final class BruteWays {
	private BruteWays() {
	}

	static void register() {
		FindAWay.handler(FindAWay.Move.SQUEEZE, BruteWays::squeeze);
		FindAWay.handler(FindAWay.Move.SMASH, (level, mob, target, now) -> !friends(mob, target) && FindAWay.smash(level, mob, target, now));
		FindAWay.smashTell((level, mob, patch, ticks) -> {
			if (mob instanceof Troll troll) {
				troll.smashWindup(level, ticks);
			} else {
				PowersCompat.tellGlint(level, mob.getEyePosition(), false, ticks, mob);
				if (mob instanceof Ogre ogre) {
					ogre.wallWindup(ticks);
				}
			}
		});
	}

	/** It won't smash a way to this one: a troll's owner or a player it's at peace with, an ogre's keeper or one its hold spares. */
	private static boolean friends(Mob mob, LivingEntity target) {
		if (mob instanceof Troll troll) {
			return troll.friendlyTo(target);
		}
		return InBalming.spares(mob, target) || OgreHolds.spares(mob, target);
	}

	/**
	 * A standing troll with no path to its target gets down, and keeps crawling if the way is open to a crawler (a ceiling
	 * too low to stand under, a gap two blocks high); if it isn't, it stands again. It stands when there's head room.
	 */
	private static boolean squeeze(ServerLevel level, Mob mob, LivingEntity target, long now) {
		if (!(mob instanceof Troll troll) || troll.fallen() || troll.crawling()) {
			return false;
		}
		Path path = troll.getNavigation().getPath();
		if (path != null && path.canReach()) {
			return false;
		}
		troll.crawl(true);
		Path crawl = troll.getNavigation().createPath(target, 0);
		if (crawl != null && crawl.canReach()) {
			troll.getNavigation().moveTo(crawl, 1.0);
			return true;
		}
		troll.crawl(false);
		return false;
	}
}
