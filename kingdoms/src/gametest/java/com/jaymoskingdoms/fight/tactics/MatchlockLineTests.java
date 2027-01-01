package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.EarlyGuns;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** The firing line of Mohknee's matchlock men ({@link MatchlockLine}). */
public final class MatchlockLineTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Villager man(final GameTestHelper helper, final int x, final int z, final Mob foe) {
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(x, 1, z));
		v.setNoAi(true);
		v.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(EarlyGuns.Rung.ARQUEBUS.item));
		v.addTag(MatchlockLine.TAG);
		v.setTarget(foe);
		return v;
	}

	/** Two loaded men hold their fire for the third, then all may fire; a man without the tag never waits. */
	@GameTest
	public void theyFireTogether(final GameTestHelper helper) {
		final Mob foe = helper.spawn(EntityTypes.HUSK, new BlockPos(3, 1, 7));
		foe.setNoAi(true);
		final Villager a = man(helper, 2, 1, foe), b = man(helper, 4, 1, foe), c = man(helper, 6, 1, foe), lone = man(helper, 5, 2, foe);
		lone.removeTag(MatchlockLine.TAG);
		final long now = helper.getLevel().getGameTime();
		final Map<PathfinderMob, Long> loaded = new HashMap<>(Map.of(a, 0L, b, 0L, c, now + 30L, lone, 0L));
		// (the server's own look at its gunners would see none of these)
		MatchlockLine.muster(loaded);
		check(helper, MatchlockLine.waits(a, foe) && MatchlockLine.waits(b, foe), "the two who are loaded wait for the third");
		check(helper, !MatchlockLine.waits(lone, foe), "a man of no line doesn't");
		loaded.put(c, now);
		MatchlockLine.muster(loaded);
		check(helper, !MatchlockLine.waits(a, foe) && !MatchlockLine.waits(b, foe) && !MatchlockLine.waits(c, foe), "all three loaded, all three fire");
		loaded.keySet().retainAll(List.of(a));
		MatchlockLine.muster(loaded);
		check(helper, !MatchlockLine.waits(a, foe), "one alone waits for nobody");
		MatchlockLine.muster(Map.of());
		foe.discard();
		List.of(a, b, c, lone).forEach(Villager::discard);
		helper.succeed();
	}

	/** The row: abreast, facing the foe, evenly spaced, in the gun's band, and nobody crosses another. */
	@GameTest
	public void theyStandInARow(final GameTestHelper helper) {
		final Mob foe = helper.spawn(EntityTypes.HUSK, new BlockPos(3, 1, 7));
		final List<PathfinderMob> men = new ArrayList<>(List.of(man(helper, 6, 1, foe), man(helper, 1, 2, foe), man(helper, 4, 1, foe)));
		final Vec3 far = foe.position().add(0.0, 0.0, 30.0);
		final List<Vec3> places = MatchlockLine.places(men, far);
		final Vec3 middle = places.get(1), step = places.get(1).subtract(places.get(0));
		final double d = middle.subtract(far).horizontalDistance();
		check(helper, d >= MatchlockLine.LEAST - 0.01 && d <= MatchlockLine.MOST + 0.01, "in the gun's band, not %s off", d);
		check(helper, Math.abs(step.length() - MatchlockLine.SPACING) < 0.01 && places.get(2).subtract(middle).distanceTo(step) < 0.01, "evenly spaced");
		check(helper, Math.abs(step.dot(far.subtract(middle).multiply(1.0, 0.0, 1.0))) < 0.01, "square to the foe");
		for (int i = 1; i < men.size(); i++) {
			check(helper, men.get(i).position().subtract(men.get(i - 1).position()).dot(step) >= 0.0, "in the order they stood in");
		}
		foe.discard();
		men.forEach(PathfinderMob::discard);
		helper.succeed();
	}
}
