package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.spared.SparedBook.Standing;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** The Fall Line: crates cost what they cost and are bought on the other side only, and a machine with its arm tied shoots itself. */
public final class SparedLineTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static SparedMachine machine(final GameTestHelper helper) {
		final SparedMachine machine = new SparedMachine(SparedGate.MACHINE_TYPE, helper.getLevel());
		final Vec3 at = helper.absoluteVec(new Vec3(1.5, 1.0, 1.5));
		machine.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		machine.setPersistenceRequired();
		// (something to stand on: the test's plot has no floor)
		helper.getLevel().setBlockAndUpdate(machine.blockPosition().below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
		helper.getLevel().addFreshEntity(machine);
		return machine;
	}

	@GameTest
	public void aTiedArmShootsItself(final GameTestHelper helper) {
		final SparedMachine machine = machine(helper);
		machine.shoot(helper.getLevel());
		check(helper, machine.getHealth() == machine.getMaxHealth(), "a free arm shouldn't hurt it");
		machine.tie();
		machine.shoot(helper.getLevel());
		check(helper, machine.tied() && machine.getHealth() < machine.getMaxHealth(), "a tied one should: %s", machine.getHealth());
		machine.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void aCobwebHoldsIt(final GameTestHelper helper) {
		final SparedMachine machine = machine(helper);
		helper.getLevel().setBlockAndUpdate(machine.blockPosition().above(), net.minecraft.world.level.block.Blocks.COBWEB.defaultBlockState());
		helper.succeedWhen(() -> {
			check(helper, machine.tied(), "it should be held");
			machine.discard();
		});
	}

	@GameTest
	public void cratesSellOnTheOtherSide(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		// (in creative everything's free)
		player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		player.getInventory().clearContent();
		check(helper, !SparedRoad.buy(helper.getLevel(), player, Spared.Side.EAST), "no money, no crate");
		Money.pay(player, Money.worth(SparedRoad.COST * (SparedRoad.A_DAY + 2)));
		for (int i = 0; i < SparedRoad.A_DAY; i++) {
			check(helper, SparedRoad.buy(helper.getLevel(), player, Spared.Side.EAST), "crate %s should be sold", i);
		}
		check(helper, !SparedRoad.buy(helper.getLevel(), player, Spared.Side.EAST), "that's enough for one day");
		check(helper, SparedRoad.sell(player, Spared.Side.EAST) == 0, "the east has its own already");
		check(helper, SparedRoad.sell(player, Spared.Side.WEST) == SparedRoad.A_DAY && !SparedRoad.carries(player), "the west should take them all");
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void theSeerWanders(final GameTestHelper helper) {
		for (int i = 0; i < SparedGate.WANDERS; i++) {
			check(helper, Language.getInstance().has("talk.jaymoskingdoms.spared.seer.wanders." + i), "nothing for the seer to say: %s", i);
		}
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Standing now = SparedBook.of(player);
		now.side = Spared.Side.WEST;
		now.save(player);
		SparedGate.look(helper.getLevel(), player, player);
		check(helper, SparedBook.of(player).wanted, "the seer should see whose side they're on");
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void aFalseNameHoldsOnlyAtTheFoundry(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Standing now = SparedBook.of(player);
		now.wanted = true;
		now.save(player);
		SparedFoundry.hire(player);
		check(helper, SparedFoundry.named(player, SparedBook.of(player)), "they should have a name");
		check(helper, SparedLaw.wants(Spared.Side.EAST, player), "and it should do them no good anywhere else");
		check(helper, SparedFoundry.loads(SparedBook.of(player)) == 0, "with the day's work before them");
		SparedFoundry.wage(player);
		check(helper, SparedFoundry.loads(SparedBook.of(player)) < 0, "and one day's work a day");
		SparedFoundry.blown(helper.getLevel(), player);
		check(helper, !SparedFoundry.named(player, SparedBook.of(player)), "found out, it's gone");
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void theArmsSwingAtWhoeversInFront(final GameTestHelper helper) {
		final SparedArms arms = new SparedArms(SparedFoundry.ARMS_TYPE, helper.getLevel());
		final Vec3 at = helper.absoluteVec(new Vec3(4.5, 1.0, 2.5));
		arms.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		arms.setYBodyRot(0.0F);
		helper.getLevel().addFreshEntity(arms);
		final var front = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.PIG, new net.minecraft.world.phys.Vec3(4.5, 1.0, 5.0));
		final var behind = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.PIG, new net.minecraft.world.phys.Vec3(4.5, 1.0, 0.5));
		arms.setYBodyRot(net.minecraft.util.Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-(front.getX() - arms.getX()), front.getZ() - arms.getZ()))));
		arms.swing(helper.getLevel());
		check(helper, front.getHealth() < front.getMaxHealth(), "whoever's in front should be hit");
		check(helper, behind.getHealth() == behind.getMaxHealth(), "and nobody behind");
		arms.discard();
		helper.succeed();
	}

	@GameTest
	public void somebodyInTheWayOfTheShotIsHit(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		final Vec3 to = helper.absoluteVec(new Vec3(3.5, 2.0, 3.5)), from = to.add(-90.0, 12.0, -70.0);
		final Vec3 between = to.add(from.subtract(to).normalize().scale(1.4));
		player.snapTo(between.x, between.y - 1.1, between.z);
		check(helper, SparedParley.between(java.util.List.of(player), from, to) == player, "whoever stands between should be hit");
		player.snapTo(to.x + 2.5, to.y - 1.0, to.z - 2.5);
		check(helper, SparedParley.between(java.util.List.of(player), from, to) == null, "and whoever stands aside shouldn't");
		for (int i = 0; i < 5; i++) {
			check(helper, Language.getInstance().has("speech.jaymoskingdoms.spared.talks." + i), "nothing said at the table: %s", i);
		}
		final Standing now = SparedBook.of(player);
		now.east = SparedParley.TRUST;
		check(helper, !SparedParley.may(helper.getLevel(), now), "one side's trust isn't enough");
		now.west = 1;
		check(helper, SparedParley.may(helper.getLevel(), now), "both sides' is");
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void aCallCanBeTurnedDownOnce(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		SparedLaw.sign(player);
		check(helper, !SparedRoll.gone(helper.getLevel(), SparedBook.of(player)), "their name should be on the list there is");
		SparedRoll.goes(player);
		check(helper, SparedBook.of(player).job.equals("road"), "called up, they have the road to clear");
		check(helper, !SparedRoll.refuses(player) && SparedBook.of(player).signed, "once is let go");
		check(helper, SparedRoll.refuses(player) && !SparedBook.of(player).signed && SparedBook.of(player).wanted, "twice isn't");
		player.discard();
		helper.succeed();
	}
}
