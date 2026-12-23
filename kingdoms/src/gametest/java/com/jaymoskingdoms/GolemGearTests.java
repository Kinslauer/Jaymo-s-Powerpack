package com.jaymoskingdoms;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A town golem's gear ({@link GolemGear}): fitted in order, a third off a blow, shots stopped by a raised shield, pieces lost with its health. */
public final class GolemGearTests {
	private static void check(GameTestHelper helper, boolean ok, String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	@GameTest
	public void piecesComeOneAtATime(final GameTestHelper helper) {
		final GolemGear.Kind noble = GolemGear.Kind.NOBLE, tyrant = GolemGear.Kind.TYRANT;
		check(helper, GolemGear.next(noble, null, 0, true) == 0, "a poor town's golem stays bare");
		GolemGear.Worn worn = null;
		for (int i = 0; i < 3; i++) {
			worn = new GolemGear.Worn("noble", (worn == null ? 0 : worn.pieces()) | GolemGear.next(noble, worn, 3, true), 0);
		}
		check(helper, Integer.bitCount(worn.pieces()) == 3 && GolemGear.next(noble, worn, 3, true) == 0, "a prosperous town's golem stops at three pieces");
		final GolemGear.Worn full = new GolemGear.Worn("noble", GolemGear.FULL, 0);
		check(helper, GolemGear.next(noble, full, 6, true) == 0, "a noble's golem gets no gun");
		check(helper, GolemGear.next(tyrant, full, 6, true) == full.pieces(), "a new lord's smiths work the suit over");
		check(helper, GolemGear.next(tyrant, new GolemGear.Worn("tyrant", GolemGear.FULL, 0), 6, true) == GolemGear.CANNON, "a tyrant's golem gets the gun last");
		check(helper, Math.abs(GolemGear.plate(full) - 1.0F / 3.0F) < 0.01F, "a full suit takes a third off a blow");
		helper.succeed();
	}

	@GameTest
	public void piecesFallAwayWithItsHealth(final GameTestHelper helper) {
		check(helper, GolemGear.fallen(GolemGear.FULL, 1.0F, 0.8F) == GolemGear.FULL, "nothing falls above three quarters");
		check(helper, Integer.bitCount(GolemGear.fallen(GolemGear.FULL, 1.0F, 0.2F)) == 3, "three pieces are gone at a fifth");
		check(helper, GolemGear.fallen(GolemGear.WEAPON, 1.0F, 0.1F) == GolemGear.WEAPON, "it keeps its weapon");
		helper.succeed();
	}

	@GameTest
	public void plateAndShieldTakeTheirShare(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final IronGolem golem = helper.spawn(EntityTypes.IRON_GOLEM, new BlockPos(1, 2, 1));
		golem.setNoAi(true);
		golem.setYBodyRot(0.0F);
		final Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 4));
		zombie.setNoAi(true);
		golem.setAttached(GolemGear.WORN, new GolemGear.Worn("noble", GolemGear.FULL, 0));
		final DamageSource light = level.damageSources().mobAttack(zombie);
		check(helper, Math.abs(GolemGear.taken(golem, light, 3.0F) - 2.0F) < 0.05F, "a light blow loses a third");
		check(helper, !golem.hasAttached(GolemGear.RAISED), "no shield raised for a light blow");
		final Arrow arrow = new Arrow(level, zombie, new ItemStack(Items.ARROW), null);
		final float before = golem.getHealth();
		check(helper, !golem.hurtServer(level, level.damageSources().arrow(arrow, zombie), 5.0F) && golem.getHealth() == before, "an arrow from the front is stopped");
		check(helper, golem.hasAttached(GolemGear.RAISED), "with the shield up");
		golem.setYBodyRot(180.0F);
		check(helper, golem.hurtServer(level, level.damageSources().arrow(arrow, zombie), 5.0F), "one from behind is not");
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void aBuiltGolemHoldsItsSpot(final GameTestHelper helper) {
		final IronGolem golem = helper.spawn(EntityTypes.IRON_GOLEM, new BlockPos(1, 2, 1));
		check(helper, GolemGear.townsOwn(golem) && !GolemOrders.built(golem), "a village golem is the town's");
		golem.setPlayerCreated(true);
		check(helper, !GolemGear.townsOwn(golem) && GolemOrders.built(golem), "a built golem is its maker's");
		golem.setAttached(Followers.ORDER, new Followers.Order(Followers.HOLD, java.util.UUID.randomUUID(), golem.blockPosition().asLong()));
		helper.runAfterDelay(30, () -> {
			check(helper, golem.hasHome() && golem.getHomeRadius() == GolemOrders.HOLD_GUARD, "it minds the spot it was given");
			final LivingEntity foe = golem.getTarget();
			check(helper, foe == null || golem.isWithinHome(foe.blockPosition()), "and goes after nobody beyond it");
			helper.succeed();
		});
	}
}
