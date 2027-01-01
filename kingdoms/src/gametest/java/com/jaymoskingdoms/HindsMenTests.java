package com.jaymoskingdoms;

import com.jaymoskingdoms.night.undead.DrownedCrews;
import com.jaymoskingdoms.seas.BosunAnchor;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** The Hind's men and their bosun's anchor ({@link HindsMen}, {@link BosunAnchor}), apart from everyone else's tests: nine armed drowned are bad neighbours. */
public final class HindsMenTests {
	private static void check(GameTestHelper helper, boolean ok, String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	private static void floor(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);
			}
		}
	}

	private static List<Mob> men(GameTestHelper helper, HindsMen.Crew c) {
		return c.men.stream().map(id -> (Mob)helper.getLevel().getEntity(id)).filter(java.util.Objects::nonNull).toList();
	}

	/** Nine come up, the captain, the bosun with his anchor and the rest in their clothes, and nobody starts on them. */
	@GameTest(environment = "jaymoskingdoms-test:hinds_men")
	public void theHindsMenComeUpNineStrong(final GameTestHelper helper) {
		floor(helper);
		ServerLevel level = helper.getLevel();
		BlockPos ground = helper.absolutePos(new BlockPos(4, 1, 4));
		HindsMen.Crew c = HindsMen.form(level, -9001, ground, ground);
		List<Mob> men = men(helper, c);
		check(helper, men.size() == HindsMen.MEN, "nine of them: " + men.size());
		check(helper, DrownedCrews.role(men.get(0).getAttached(DrownedCrews.WORE)) == DrownedCrews.Role.CAPTAIN, "a captain first");
		check(helper, BosunAnchor.carries(men.get(1)) && men.get(1).getScale() > 1.2F, "a big bosun with the anchor");
		Mob golem = helper.spawn(EntityTypes.IRON_GOLEM, new BlockPos(1, 1, 1));
		golem.setNoAi(true);
		check(helper, !golem.canAttack(men.get(3)), "a golem lets them by");
		HindsMen.clear(level, c);
		golem.discard();
		helper.succeed();
	}

	/** At the burying ground each stroke lays one down, the captain last, and the bosun's anchor is left lying. */
	@GameTest(environment = "jaymoskingdoms-test:hinds_men", maxTicks = 400)
	public void nineStrokesLayNineMenDown(final GameTestHelper helper) {
		floor(helper);
		ServerLevel level = helper.getLevel();
		BlockPos ground = helper.absolutePos(new BlockPos(4, 1, 4)), bell = new BlockPos(1, 1, 1);
		helper.setBlock(bell, Blocks.BELL);
		HindsMen.Crew c = HindsMen.form(level, -9002, ground, ground);
		List<Mob> men = men(helper, c);
		men.forEach(man -> man.setNoAi(true));
		c.noDawn = true;
		c.arrived = true;
		c.told = true;
		LivingEntity ringer = helper.spawn(EntityTypes.VILLAGER, new BlockPos(1, 1, 2));
		for (int i = 0; i < 8; i++) {
			((BellBlock)Blocks.BELL).attemptToRing(ringer, level, helper.absolutePos(bell), Direction.NORTH);
		}
		// (nobody's hand on it: a town's alarm is no stroke)
		((BellBlock)Blocks.BELL).attemptToRing(level, helper.absolutePos(bell), Direction.NORTH);
		check(helper, c.strokes == 8, "eight strokes heard: " + c.strokes);
		helper.runAfterDelay(200, () -> {
			check(helper, c.gone.size() == 8 && !c.gone.contains(c.men.get(0)), "eight down, the captain still up: " + c.gone.size());
			check(helper, !level.getEntitiesOfClass(ItemEntity.class, new AABB(ground).inflate(8.0), e -> e.getItem().is(BosunAnchor.ITEM)).isEmpty(), "the anchor's left");
			((BellBlock)Blocks.BELL).attemptToRing(ringer, level, helper.absolutePos(bell), Direction.NORTH);
		});
		helper.runAfterDelay(290, () -> {
			check(helper, c.gone.size() == HindsMen.MEN && men.stream().allMatch(Mob::isRemoved), "all nine at rest");
			level.getEntitiesOfClass(ItemEntity.class, new AABB(ground).inflate(8.0), e -> e.getItem().is(BosunAnchor.ITEM)).forEach(ItemEntity::discard);
			ringer.discard();
			helper.succeed();
		});
	}

	/** Thrown, the anchor bites who it meets, drags them to the thrower, and is whole in the hand again. */
	@GameTest(environment = "jaymoskingdoms-test:hinds_men", maxTicks = 200)
	public void theAnchorDragsItsCatchIn(final GameTestHelper helper) {
		floor(helper);
		Drowned thrower = helper.spawn(EntityTypes.DROWNED, new BlockPos(1, 1, 1));
		thrower.setNoAi(true);
		thrower.setBaby(false);
		thrower.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(BosunAnchor.ITEM));
		Mob prey = helper.spawn(EntityTypes.COW, new BlockPos(1, 1, 7));
		prey.getGoalSelector().removeAllGoals(goal -> true);
		double far = prey.distanceTo(thrower);
		// (from the eyes, down at a cow: level, it goes over its back)
		check(helper, BosunAnchor.cast(thrower, 9.0F, 0.0F) && BosunAnchor.hasOut(thrower), "it's thrown");
		check(helper, !BosunAnchor.cast(thrower, 9.0F, 0.0F), "and can't be thrown twice");
		helper.runAfterDelay(80, () -> {
			check(helper, prey.getHealth() < prey.getMaxHealth(), "the cow's hurt");
			check(helper, prey.distanceTo(thrower) < far - 2.0, "and dragged in: from " + far + " to " + prey.distanceTo(thrower));
			check(helper, !BosunAnchor.hasOut(thrower) && ItemStack.matches(thrower.getMainHandItem(), new ItemStack(BosunAnchor.ITEM)), "the anchor's back in hand, whole");
			thrower.discard();
			prey.discard();
			helper.succeed();
		});
	}
}
